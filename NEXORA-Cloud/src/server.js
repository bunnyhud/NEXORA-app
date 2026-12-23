import http from "node:http";
import crypto from "node:crypto";
import { DatabaseSync } from "node:sqlite";
import { fileURLToPath } from "node:url";
import path from "node:path";
import { readFile } from "node:fs/promises";
import { initializeApp, cert, getApps } from "firebase-admin/app";
import { getMessaging } from "firebase-admin/messaging";

const here = path.dirname(fileURLToPath(import.meta.url));
const dbPath = process.env.NEXORA_DB_PATH || path.join(here, "..", "data", "nexora.sqlite");
const port = Number(process.env.PORT || 8080);
const maxBodyBytes = Number(process.env.MAX_BODY_BYTES || 65536);
const maxPendingPerDevice = Number(process.env.MAX_PENDING_PER_DEVICE || 1000);
if (!Number.isInteger(maxBodyBytes) || maxBodyBytes < 1024 || maxBodyBytes > 1_048_576) throw new Error("MAX_BODY_BYTES must be 1024..1048576");
if (!Number.isInteger(maxPendingPerDevice) || maxPendingPerDevice < 1 || maxPendingPerDevice > 100_000) throw new Error("MAX_PENDING_PER_DEVICE must be 1..100000");
const rateWindowMs = 60_000;
const rateLimit = 60;
const windows = new Map();
let rateSweepCounter = 0;

if (!Number.isInteger(port) || port < 0 || port > 65535) throw new Error("PORT must be 0..65535");
if (dbPath !== ":memory:") await import("node:fs/promises").then(fs => fs.mkdir(path.dirname(dbPath), { recursive: true }));

const db = new DatabaseSync(dbPath);
db.exec(`
  PRAGMA journal_mode = WAL;
  PRAGMA synchronous = FULL;
  PRAGMA busy_timeout = 5000;
  PRAGMA foreign_keys = ON;
  CREATE TABLE IF NOT EXISTS devices (
    id TEXT PRIMARY KEY,
    token_hash TEXT NOT NULL UNIQUE,
    created_at INTEGER NOT NULL,
    last_seen_at INTEGER NOT NULL
  );
  CREATE TABLE IF NOT EXISTS pairing_codes (
    code_hash TEXT PRIMARY KEY,
    expires_at INTEGER NOT NULL,
    max_uses INTEGER NOT NULL,
    used_count INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
  );
  CREATE TABLE IF NOT EXISTS messages (
    id TEXT PRIMARY KEY,
    sender_device_id TEXT NOT NULL REFERENCES devices(id),
    recipient_device_id TEXT NOT NULL REFERENCES devices(id),
    ciphertext TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    delivered_at INTEGER,
    UNIQUE(sender_device_id, id)
  );
  CREATE INDEX IF NOT EXISTS idx_messages_inbox
    ON messages(recipient_device_id, delivered_at, created_at);
  CREATE TABLE IF NOT EXISTS app_config (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL,
    updated_at INTEGER NOT NULL
  );
  CREATE TABLE IF NOT EXISTS beta_testers (
    user_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    verified INTEGER NOT NULL DEFAULT 1,
    updated_at INTEGER NOT NULL
  );
  CREATE TABLE IF NOT EXISTS entitlements (
    user_id TEXT PRIMARY KEY,
    premium_until INTEGER,
    updated_at INTEGER NOT NULL
  );
  CREATE TABLE IF NOT EXISTS auth_push_devices (
    phone_hash TEXT NOT NULL,
    device_id TEXT NOT NULL,
    push_token TEXT NOT NULL,
    updated_at INTEGER NOT NULL,
    PRIMARY KEY(phone_hash, device_id)
  );
  CREATE TABLE IF NOT EXISTS login_codes (
    id TEXT PRIMARY KEY,
    phone_hash TEXT NOT NULL,
    code_hash TEXT NOT NULL,
    expires_at INTEGER NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    consumed_at INTEGER,
    created_at INTEGER NOT NULL
  );
  CREATE INDEX IF NOT EXISTS idx_login_codes_phone ON login_codes(phone_hash, created_at);
`);

const firebaseCredentialJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON || "";
let firebaseMessaging = null;
if (firebaseCredentialJson) {
  const serviceAccount = JSON.parse(firebaseCredentialJson);
  serviceAccount.private_key = serviceAccount.private_key?.replace(/\\n/g, "\n");
  const app = getApps()[0] || initializeApp({ credential: cert(serviceAccount) });
  firebaseMessaging = getMessaging(app);
}
const otpPepper = process.env.NEXORA_OTP_PEPPER || process.env.NEXORA_ADMIN_TOKEN || "";
const statements = {
  pushDevice: db.prepare("INSERT INTO auth_push_devices(phone_hash, device_id, push_token, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(phone_hash, device_id) DO UPDATE SET push_token=excluded.push_token, updated_at=excluded.updated_at"),
  findPushDevice: db.prepare("SELECT push_token AS pushToken FROM auth_push_devices WHERE phone_hash = ? AND device_id = ?"),
  recentOtp: db.prepare("SELECT COUNT(*) AS count FROM login_codes WHERE phone_hash = ? AND created_at > ?"),
  insertOtp: db.prepare("INSERT INTO login_codes(id, phone_hash, code_hash, expires_at, attempts, created_at) VALUES (?, ?, ?, ?, 0, ?)"),
  findOtp: db.prepare("SELECT id, code_hash AS codeHash, expires_at AS expiresAt, attempts, consumed_at AS consumedAt FROM login_codes WHERE id = ? AND phone_hash = ?"),
  failOtp: db.prepare("UPDATE login_codes SET attempts = attempts + 1 WHERE id = ? AND consumed_at IS NULL"),
  consumeOtp: db.prepare("UPDATE login_codes SET consumed_at = ? WHERE id = ? AND consumed_at IS NULL AND expires_at > ? AND attempts < 5"),
  deleteOtp: db.prepare("DELETE FROM login_codes WHERE id = ?"),
  invalidateOtp: db.prepare("UPDATE login_codes SET consumed_at = ? WHERE phone_hash = ? AND consumed_at IS NULL"),
  device: db.prepare("SELECT id FROM devices WHERE id = ? AND token_hash = ?"),
  insertDevice: db.prepare("INSERT INTO devices(id, token_hash, created_at, last_seen_at) VALUES (?, ?, ?, ?)"),
  touchDevice: db.prepare("UPDATE devices SET last_seen_at = ? WHERE id = ?"),
  pendingCount: db.prepare("SELECT COUNT(*) AS count FROM messages WHERE recipient_device_id = ? AND delivered_at IS NULL AND expires_at > ?"),
  insertMessage: db.prepare("INSERT INTO messages(id, sender_device_id, recipient_device_id, ciphertext, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)"),
  inbox: db.prepare("SELECT id, sender_device_id AS senderDeviceId, ciphertext, created_at AS createdAt FROM messages WHERE recipient_device_id = ? AND delivered_at IS NULL AND expires_at > ? ORDER BY created_at LIMIT ?"),
  ack: db.prepare("UPDATE messages SET delivered_at = ? WHERE id = ? AND recipient_device_id = ? AND delivered_at IS NULL"),
  cleanup: db.prepare("DELETE FROM messages WHERE expires_at <= ?")
};

function json(res, status, value) {
  const body = JSON.stringify(value);
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "content-length": Buffer.byteLength(body), "cache-control": "no-store", "x-content-type-options": "nosniff" });
  res.end(body);
}
function rateAllowed(ip) {
  const now = Date.now();
  let item = windows.get(ip);
  if (!item || now - item.start >= rateWindowMs) item = { start: now, count: 0 };
  item.count += 1;
  windows.set(ip, item);
  // Periodically discard stale addresses so the limiter map cannot grow forever.
  rateSweepCounter += 1;
  if (rateSweepCounter % 1024 === 0) {
    for (const [key, value] of windows) if (now - value.start >= rateWindowMs) windows.delete(key);
  }
  return item.count <= rateLimit;
}
async function readJson(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > maxBodyBytes) throw Object.assign(new Error("Request body too large"), { status: 413 });
    chunks.push(chunk);
  }
  try { return JSON.parse(Buffer.concat(chunks).toString("utf8")); }
  catch { throw Object.assign(new Error("Invalid JSON"), { status: 400 }); }
}
function authenticate(req, res) {
  const match = /^Bearer ([A-Za-z0-9_-]{32,})$/.exec(req.headers.authorization || "");
  const deviceId = req.headers["x-nexora-device"];
  if (!match || typeof deviceId !== "string" || deviceId.length > 80) {
    json(res, 401, { error: "unauthorized" }); return null;
  }
  const tokenHash = crypto.createHash("sha256").update(match[1]).digest("hex");
  const device = statements.device.get(deviceId, tokenHash);
  if (!device) { json(res, 401, { error: "unauthorized" }); return null; }
  statements.touchDevice.run(Date.now(), deviceId);
  return deviceId;
}
function validId(value) { return typeof value === "string" && /^[A-Za-z0-9_-]{8,80}$/.test(value); }

const server = http.createServer(async (req, res) => {
  const ip = req.socket.remoteAddress || "unknown";
  if (!rateAllowed(ip)) return json(res, 429, { error: "rate_limited" });
  const url = new URL(req.url || "/", "http://localhost");
  try {
    if (req.method === "GET" && url.pathname === "/health") {
      statements.cleanup.run(Date.now());
      return json(res, 200, { service: "nexora-cloud-relay", status: "ok", version: "0.1.0", timestamp: Date.now() });
    }
    if (req.method === "POST" && url.pathname === "/v1/auth/push-token") {
      const body = await readJson(req);
      if (!body || typeof body.phone !== "string" || !/^\+[1-9]\d{7,14}$/.test(body.phone) ||
          !validId(body.deviceId) || typeof body.pushToken !== "string" || body.pushToken.length < 20 || body.pushToken.length > 4096) {
        return json(res, 400, { error: "invalid_push_registration" });
      }
      const phoneHash = crypto.createHash("sha256").update(body.phone).digest("hex");
      statements.pushDevice.run(phoneHash, body.deviceId, body.pushToken, Date.now());
      return json(res, 200, { registered: true });
    }
    if (req.method === "POST" && url.pathname === "/v1/auth/code/request") {
      const body = await readJson(req);
      if (!body || typeof body.phone !== "string" || !/^\+[1-9]\d{7,14}$/.test(body.phone) || !validId(body.deviceId)) {
        return json(res, 400, { error: "invalid_auth_request" });
      }
      const phoneHash = crypto.createHash("sha256").update(body.phone).digest("hex");
      const device = statements.findPushDevice.get(phoneHash, body.deviceId);
      if (!device) return json(res, 409, { error: "push_device_not_registered" });
      const now = Date.now();
      if (statements.recentOtp.get(phoneHash, now - 60 * 60 * 1000).count >= 3 ||
          db.prepare("SELECT COUNT(*) AS count FROM login_codes WHERE phone_hash = ? AND created_at > ?").get(phoneHash, now - 60_000).count > 0) {
        return json(res, 429, { error: "otp_rate_limited" });
      }
      if (!otpPepper || otpPepper.length < 32) return json(res, 503, { error: "otp_service_not_configured" });
      if (!firebaseMessaging && process.env.NEXORA_TEST_PUSH_MODE !== "1") return json(res, 503, { error: "push_delivery_not_configured" });
      statements.invalidateOtp.run(now, phoneHash);
      db.prepare("DELETE FROM login_codes WHERE expires_at <= ? OR (consumed_at IS NOT NULL AND consumed_at < ?)").run(now, now - 24 * 60 * 60 * 1000);
      const challengeId = crypto.randomBytes(24).toString("base64url");
      const code = process.env.NEXORA_TEST_PUSH_MODE === "1" && process.env.NEXORA_TEST_OTP_CODE
        ? process.env.NEXORA_TEST_OTP_CODE
        : String(crypto.randomInt(0, 1_000_000)).padStart(6, "0");
      const codeHash = crypto.createHmac("sha256", otpPepper).update(body.phone + ":" + challengeId + ":" + code).digest("hex");
      const expiresAt = now + 30 * 60 * 1000;
      statements.insertOtp.run(challengeId, phoneHash, codeHash, expiresAt, now);
      try {
        if (firebaseMessaging) await firebaseMessaging.send({
          token: device.pushToken,
          notification: { title: "NEXORA · Код входа", body: "Код: " + code + ". Действует 30 минут. Никому его не сообщай." },
          data: { type: "nexora_login_code", code, challengeId, expiresAt: String(expiresAt) },
          android: { priority: "high", ttl: 30 * 60 * 1000 }
        });
      } catch {
        statements.deleteOtp.run(challengeId);
        return json(res, 502, { error: "push_delivery_failed" });
      }
      return json(res, 202, { accepted: true, challengeId, expiresAt, delivery: "push" });
    }
    if (req.method === "POST" && url.pathname === "/v1/auth/code/verify") {
      const body = await readJson(req);
      if (!body || typeof body.phone !== "string" || !/^\+[1-9]\d{7,14}$/.test(body.phone) ||
          typeof body.challengeId !== "string" || !/^[A-Za-z0-9_-]{20,80}$/.test(body.challengeId) ||
          typeof body.code !== "string" || !/^\d{6}$/.test(body.code)) {
        return json(res, 400, { error: "invalid_code_request" });
      }
      const phoneHash = crypto.createHash("sha256").update(body.phone).digest("hex");
      const challenge = statements.findOtp.get(body.challengeId, phoneHash);
      if (!challenge || challenge.consumedAt !== null || challenge.expiresAt <= Date.now() || challenge.attempts >= 5) {
        return json(res, 401, { error: "code_invalid_or_expired" });
      }
      const supplied = crypto.createHmac("sha256", otpPepper).update(body.phone + ":" + body.challengeId + ":" + body.code).digest();
      const expected = Buffer.from(challenge.codeHash, "hex");
      if (supplied.length !== expected.length || !crypto.timingSafeEqual(supplied, expected)) {
        statements.failOtp.run(body.challengeId);
        return json(res, 401, { error: "code_invalid_or_expired" });
      }
      const consumed = statements.consumeOtp.run(Date.now(), body.challengeId, Date.now());
      if (!consumed.changes) return json(res, 401, { error: "code_invalid_or_expired" });
      return json(res, 200, { verified: true, phone: body.phone });
    }
    if (req.method === "GET" && url.pathname === "/admin") {
      const html = await readFile(path.join(here, "..", "admin", "index.html"));
      res.writeHead(200, { "content-type": "text/html; charset=utf-8", "content-length": Buffer.byteLength(html), "cache-control": "no-store", "x-content-type-options": "nosniff", "content-security-policy": "default-src 'self'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'" });
      return res.end(html);
    }
    const defaultFeatures = {
      gifts: true, premium: true, premiumThemes: true, animatedAvatars: true,
      profileBadges: true, betaBadge: true, verifiedBadge: true, customEmoji: true,
      stickers: true, animatedStickers: true, reactions: true, messageEffects: true,
      scheduledMessages: true, editMessages: true, pinMessages: true, folders: true,
      chatThemes: true, largeFiles: true, voiceMessages: true, videoMessages: true,
      channels: true, groups: true, polls: true, stories: false, usernames: true,
      privacyControls: true, cloudBackup: false, multiDevice: false
    };
    const defaultGifts = [
      { id: "star", title: "Звезда", emoji: "⭐", priceStars: 10, enabled: true },
      { id: "heart", title: "Сердце", emoji: "💜", priceStars: 25, enabled: true },
      { id: "rocket", title: "Ракета", emoji: "🚀", priceStars: 50, enabled: true },
      { id: "crown", title: "Корона", emoji: "👑", priceStars: 100, enabled: true },
      { id: "diamond", title: "Алмаз", emoji: "💎", priceStars: 250, enabled: true },
      { id: "trophy", title: "Кубок", emoji: "🏆", priceStars: 500, enabled: true }
    ];
    const readConfig = () => {
      const rows = db.prepare("SELECT key, value FROM app_config").all();
      return Object.fromEntries(rows.map(row => [row.key, JSON.parse(row.value)]));
    };
    const entitlementPublicMatch = /^\/v1\/public\/entitlements\/([A-Za-z0-9_.@-]{3,80})$/.exec(url.pathname);
    if (req.method === "GET" && entitlementPublicMatch) {
      const row = db.prepare("SELECT premium_until AS premiumUntil FROM entitlements WHERE user_id = ?").get(entitlementPublicMatch[1]);
      const until = row?.premiumUntil ?? null;
      return json(res, 200, { premium: until !== null && until > Date.now(), premiumUntil: until });
    }
    const badgeMatch = /^\/v1\/public\/badges\/([A-Za-z0-9_.@-]{3,80})$/.exec(url.pathname);
    if (req.method === "GET" && badgeMatch) {
      const tester = db.prepare("SELECT verified FROM beta_testers WHERE user_id = ?").get(badgeMatch[1]);
      return json(res, 200, { betaTester: !!tester, verified: !!tester && tester.verified === 1 });
    }
    if (req.method === "GET" && url.pathname === "/v1/public/config") {
      const config = readConfig();
      return json(res, 200, {
        features: { ...defaultFeatures, ...(config.features || {}) },
        gifts: config.gifts || defaultGifts,
        payment: { method: "Сбербанк · перевод вручную", phone: process.env.NEXORA_PAYMENT_PHONE || config.paymentPhone || "" }
      });
    }
    if (url.pathname.startsWith("/v1/admin/")) {
      const adminSecret = process.env.NEXORA_ADMIN_TOKEN || "";
      const supplied = /^Bearer (.+)$/.exec(req.headers.authorization || "")?.[1] || "";
      const expected = Buffer.from(adminSecret);
      const actual = Buffer.from(supplied);
      if (!adminSecret || expected.length !== actual.length || !crypto.timingSafeEqual(expected, actual)) {
        return json(res, 401, { error: "admin_unauthorized" });
      }
      if (req.method === "POST" && url.pathname === "/v1/admin/pairing-codes") {
        const body = await readJson(req);
        const maxUses = body?.maxUses ?? 1;
        const expiresInHours = body?.expiresInHours ?? 24;
        if (!Number.isInteger(maxUses) || maxUses < 1 || maxUses > 100 ||
            !Number.isInteger(expiresInHours) || expiresInHours < 1 || expiresInHours > 720) {
          return json(res, 400, { error: "invalid_pairing_code_options" });
        }
        const code = crypto.randomBytes(24).toString("base64url");
        const codeHash = crypto.createHash("sha256").update(code).digest("hex");
        const now = Date.now();
        db.prepare("INSERT INTO pairing_codes(code_hash, expires_at, max_uses, used_count, created_at) VALUES (?, ?, ?, 0, ?)")
          .run(codeHash, now + expiresInHours * 60 * 60 * 1000, maxUses, now);
        return json(res, 201, { code, expiresAt: now + expiresInHours * 60 * 60 * 1000, maxUses });
      }
      if (req.method === "DELETE" && url.pathname === "/v1/admin/pairing-codes") {
        const body = await readJson(req);
        if (typeof body?.code !== "string" || body.code.length < 20 || body.code.length > 100) {
          return json(res, 400, { error: "invalid_pairing_code" });
        }
        const codeHash = crypto.createHash("sha256").update(body.code).digest("hex");
        const result = db.prepare("DELETE FROM pairing_codes WHERE code_hash = ?").run(codeHash);
        return json(res, result.changes ? 200 : 404,
          result.changes ? { revoked: true } : { error: "pairing_code_not_found" });
      }
      if (req.method === "GET" && url.pathname === "/v1/admin/config") {
        const config = readConfig();
        return json(res, 200, {
          features: { ...defaultFeatures, ...(config.features || {}) },
          gifts: config.gifts || defaultGifts,
          paymentPhone: config.paymentPhone || process.env.NEXORA_PAYMENT_PHONE || "",
          betaTesters: db.prepare("SELECT user_id AS userId, display_name AS displayName, verified FROM beta_testers ORDER BY display_name").all(),
          entitlements: db.prepare("SELECT user_id AS userId, premium_until AS premiumUntil FROM entitlements ORDER BY user_id").all()
        });
      }
      if (req.method === "PUT" && url.pathname === "/v1/admin/config") {
        const body = await readJson(req);
        if (!body || typeof body !== "object" || Array.isArray(body)) return json(res, 400, { error: "invalid_config" });
        if (body.features !== undefined && (!body.features || typeof body.features !== "object" || Array.isArray(body.features) ||
            Object.keys(body.features).some(key => !Object.hasOwn(defaultFeatures, key)) || Object.values(body.features).some(value => typeof value !== "boolean"))) {
          return json(res, 400, { error: "invalid_features" });
        }
        if (body.paymentPhone !== undefined && (typeof body.paymentPhone !== "string" || body.paymentPhone.length > 40 || !/^[+0-9 ()-]*$/.test(body.paymentPhone))) return json(res, 400, { error: "invalid_payment_phone" });
        if (body.gifts !== undefined && (!Array.isArray(body.gifts) || body.gifts.length > 30 ||
            body.gifts.some(g => !g || typeof g.id !== "string" || !/^[a-z0-9_-]{1,32}$/.test(g.id) ||
              typeof g.title !== "string" || !g.title.trim() || g.title.length > 40 || typeof g.emoji !== "string" || g.emoji.length > 8 ||
              (g.priceStars !== undefined && (!Number.isSafeInteger(g.priceStars) || g.priceStars < 0 || g.priceStars > 1000000)) || typeof g.enabled !== "boolean") ||
            new Set(body.gifts.map(g => g.id)).size !== body.gifts.length)) {
          return json(res, 400, { error: "invalid_gifts" });
        }
        const now = Date.now();
        const save = db.prepare("INSERT INTO app_config(key, value, updated_at) VALUES (?, ?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at");
        for (const key of ["features", "paymentPhone", "gifts"]) if (body[key] !== undefined) save.run(key, JSON.stringify(body[key]), now);
        return json(res, 200, { saved: true });
      }
      if (req.method === "PUT" && url.pathname === "/v1/admin/beta-testers") {
        const body = await readJson(req);
        if (!body || typeof body.userId !== "string" || !/^[A-Za-z0-9_.@-]{3,80}$/.test(body.userId) ||
            typeof body.displayName !== "string" || !body.displayName.trim() || body.displayName.length > 60 ||
            typeof body.verified !== "boolean") return json(res, 400, { error: "invalid_beta_tester" });
        db.prepare("INSERT INTO beta_testers(user_id, display_name, verified, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET display_name=excluded.display_name, verified=excluded.verified, updated_at=excluded.updated_at")
          .run(body.userId, body.displayName.trim(), body.verified ? 1 : 0, Date.now());
        return json(res, 200, { saved: true });
      }
      if (req.method === "PUT" && url.pathname.startsWith("/v1/admin/entitlements/")) {
        const userId = decodeURIComponent(url.pathname.substring("/v1/admin/entitlements/".length));
        const body = await readJson(req);
        if (!/^[A-Za-z0-9_.@-]{3,80}$/.test(userId) || !body || (body.premiumUntil !== null && (!Number.isSafeInteger(body.premiumUntil) || body.premiumUntil <= 0))) {
          return json(res, 400, { error: "invalid_entitlement" });
        }
        db.prepare("INSERT INTO entitlements(user_id, premium_until, updated_at) VALUES (?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET premium_until=excluded.premium_until, updated_at=excluded.updated_at")
          .run(userId, body.premiumUntil, Date.now());
        return json(res, 200, { saved: true });
      }
      if (req.method === "DELETE" && url.pathname.startsWith("/v1/admin/entitlements/")) {
        const userId = decodeURIComponent(url.pathname.substring("/v1/admin/entitlements/".length));
        const result = db.prepare("DELETE FROM entitlements WHERE user_id = ?").run(userId);
        return json(res, result.changes ? 200 : 404, result.changes ? { deleted: true } : { error: "not_found" });
      }
      if (req.method === "DELETE" && url.pathname.startsWith("/v1/admin/beta-testers/")) {
        const userId = decodeURIComponent(url.pathname.substring("/v1/admin/beta-testers/".length));
        const result = db.prepare("DELETE FROM beta_testers WHERE user_id = ?").run(userId);
        return json(res, result.changes ? 200 : 404, result.changes ? { deleted: true } : { error: "not_found" });
      }
      return json(res, 404, { error: "not_found" });
    }
    if (req.method === "POST" && url.pathname === "/v1/devices/register") {
      const body = await readJson(req);
      const id = body?.deviceId;
      if (!validId(id)) return json(res, 400, { error: "invalid_device_id" });
      if (db.prepare("SELECT id FROM devices WHERE id = ?").get(id)) return json(res, 409, { error: "device_already_registered" });
      const pairingRequired = process.env.NEXORA_REQUIRE_PAIRING === "1";
      if (pairingRequired && (typeof body.pairingCode !== "string" || body.pairingCode.length < 20 || body.pairingCode.length > 100)) {
        return json(res, 403, { error: "pairing_code_required" });
      }
      const token = crypto.randomBytes(32).toString("base64url");
      const hash = crypto.createHash("sha256").update(token).digest("hex");
      const now = Date.now();
      try {
        db.exec("BEGIN IMMEDIATE");
        if (pairingRequired) {
          const codeHash = crypto.createHash("sha256").update(body.pairingCode).digest("hex");
          const consumed = db.prepare("UPDATE pairing_codes SET used_count = used_count + 1 WHERE code_hash = ? AND expires_at > ? AND used_count < max_uses").run(codeHash, now);
          if (!consumed.changes) {
            db.exec("ROLLBACK");
            return json(res, 403, { error: "pairing_code_invalid_or_expired" });
          }
        }
        statements.insertDevice.run(id, hash, now, now);
        db.exec("COMMIT");
      } catch {
        try { db.exec("ROLLBACK"); } catch {}
        return json(res, 409, { error: "device_registration_failed" });
      }
      return json(res, 201, { deviceId: id, token, warning: "Store this token securely. It cannot be retrieved again." });
    }
    if (req.method === "POST" && url.pathname === "/v1/messages") {
      const sender = authenticate(req, res); if (!sender) return;
      const body = await readJson(req);
      if (!validId(body.id) || !validId(body.recipientDeviceId) || typeof body.ciphertext !== "string" || body.ciphertext.length < 1 || body.ciphertext.length > 48_000) {
        return json(res, 400, { error: "invalid_message" });
      }
      if (!db.prepare("SELECT id FROM devices WHERE id = ?").get(body.recipientDeviceId)) return json(res, 404, { error: "recipient_not_found" });
      const now = Date.now();
      if (statements.pendingCount.get(body.recipientDeviceId, now).count >= maxPendingPerDevice) return json(res, 429, { error: "recipient_queue_full" });
      try { statements.insertMessage.run(body.id, sender, body.recipientDeviceId, body.ciphertext, now, now + 30 * 24 * 60 * 60 * 1000); }
      catch { return json(res, 409, { error: "duplicate_message_id" }); }
      return json(res, 202, { accepted: true, id: body.id, expiresAt: now + 30 * 24 * 60 * 60 * 1000 });
    }
    if (req.method === "GET" && url.pathname === "/v1/inbox") {
      const deviceId = authenticate(req, res); if (!deviceId) return;
      const limit = Math.min(100, Math.max(1, Number(url.searchParams.get("limit") || 50)));
      return json(res, 200, { messages: statements.inbox.all(deviceId, Date.now(), limit) });
    }
    const ackMatch = /^\/v1\/messages\/([A-Za-z0-9_-]{8,80})\/ack$/.exec(url.pathname);
    if (req.method === "POST" && ackMatch) {
      const deviceId = authenticate(req, res); if (!deviceId) return;
      const result = statements.ack.run(Date.now(), ackMatch[1], deviceId);
      return json(res, result.changes ? 200 : 404, result.changes ? { acknowledged: true } : { error: "message_not_found" });
    }
    return json(res, 404, { error: "not_found" });
  } catch (error) {
    return json(res, error.status || 500, { error: error.status ? error.message : "internal_error" });
  }
});

server.headersTimeout = 10_000;
server.requestTimeout = 30_000;
server.keepAliveTimeout = 5_000;
server.listen(port, "0.0.0.0", () => {
  const address = server.address();
  console.log(`NEXORA Cloud Relay listening on ${typeof address === "object" ? address.port : port}`);
});
function shutdown() {
  server.close(() => { db.close(); process.exit(0); });
  setTimeout(() => process.exit(1), 10_000).unref();
}
process.on("SIGTERM", shutdown);
process.on("SIGINT", shutdown);
