import test from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { mkdtemp, rm } from "node:fs/promises";
import os from "node:os";
import path from "node:path";

test("device registration, durable inbox delivery and acknowledgement", async (t) => {
  const dir = await mkdtemp(path.join(os.tmpdir(), "nexora-cloud-"));
  const child = spawn(process.execPath, ["src/server.js"], {
    cwd: process.cwd(),
    env: { ...process.env, PORT: "0", NEXORA_DB_PATH: path.join(dir, "test.sqlite"), NEXORA_ADMIN_TOKEN: "test_admin_token_12345678901234567890" },
    stdio: ["ignore", "pipe", "pipe"]
  });
  let output = "";
  child.stdout.on("data", chunk => output += chunk.toString());
  t.after(async () => { child.kill("SIGTERM"); await once(child, "exit").catch(() => {}); await rm(dir, { recursive: true, force: true }); });
  for (let i = 0; i < 80 && !output.includes("listening on"); i++) await new Promise(r => setTimeout(r, 100));
  const port = Number(output.match(/listening on (\d+)/)?.[1]);
  assert.ok(port > 0, "server should start on an ephemeral port");
  const base = `http://127.0.0.1:${port}`;
  const adminPage = await fetch(base + "/admin");
  assert.equal(adminPage.status, 200);
  assert.match(await adminPage.text(), /NEXORA/);
  const publicConfig = await fetch(base + "/v1/public/config");
  assert.equal(publicConfig.status, 200);
  const publicData = await publicConfig.json();
  assert.equal(publicData.features.gifts, true);
  assert.ok(publicData.features.verifiedBadge !== undefined);
  assert.ok(publicData.gifts.some(gift => gift.id === "star"));
  const deniedAdmin = await fetch(base + "/v1/admin/config");
  assert.equal(deniedAdmin.status, 401);
  const adminHeaders = { authorization: "Bearer test_admin_token_12345678901234567890", "content-type": "application/json" };
  const adminConfig = await fetch(base + "/v1/admin/config", { headers: adminHeaders });
  assert.equal(adminConfig.status, 200);
  const changed = await fetch(base + "/v1/admin/config", {
    method: "PUT", headers: adminHeaders,
    body: JSON.stringify({ features: { premium: false, verifiedBadge: true }, paymentPhone: "+7 900 000-00-00" })
  });
  assert.equal(changed.status, 200);
  const configAfter = await (await fetch(base + "/v1/public/config")).json();
  assert.equal(configAfter.features.premium, false);
  assert.equal(configAfter.features.verifiedBadge, true);
  assert.equal(configAfter.payment.phone, "+7 900 000-00-00");
  const giftCatalogSaved = await fetch(base + "/v1/admin/config", {
    method: "PUT", headers: adminHeaders,
    body: JSON.stringify({ gifts: [{ id: "star", title: "Звезда", emoji: "⭐", priceStars: 15, enabled: true }] })
  });
  assert.equal(giftCatalogSaved.status, 200);
  const updatedGift = (await (await fetch(base + "/v1/public/config")).json()).gifts[0];
  assert.equal(updatedGift.priceStars, 15);
  const invalidGift = await fetch(base + "/v1/admin/config", {
    method: "PUT", headers: adminHeaders,
    body: JSON.stringify({ gifts: [{ id: "star", title: "Звезда", emoji: "⭐", priceStars: -1, enabled: true }] })
  });
  assert.equal(invalidGift.status, 400);
  const invalidFeature = await fetch(base + "/v1/admin/config", {
    method: "PUT", headers: adminHeaders, body: JSON.stringify({ features: { executeArbitraryCode: true } })
  });
  assert.equal(invalidFeature.status, 400);
  const entitlementSaved = await fetch(base + "/v1/admin/entitlements/premium_user_01", {
    method: "PUT", headers: adminHeaders,
    body: JSON.stringify({ premiumUntil: Date.now() + 86400000 })
  });
  assert.equal(entitlementSaved.status, 200);
  const premiumState = await (await fetch(base + "/v1/public/entitlements/premium_user_01")).json();
  assert.equal(premiumState.premium, true);
  const entitlementRemoved = await fetch(base + "/v1/admin/entitlements/premium_user_01", { method: "DELETE", headers: adminHeaders });
  assert.equal(entitlementRemoved.status, 200);
  const testerSaved = await fetch(base + "/v1/admin/beta-testers", {
    method: "PUT", headers: adminHeaders,
    body: JSON.stringify({ userId: "beta_brother_01", displayName: "Бета-тестер", verified: true })
  });
  assert.equal(testerSaved.status, 200);
  const publicBadge = await (await fetch(base + "/v1/public/badges/beta_brother_01")).json();
  assert.equal(publicBadge.betaTester, true);
  assert.equal(publicBadge.verified, true);
  const testers = await (await fetch(base + "/v1/admin/config", { headers: adminHeaders })).json();
  assert.equal(testers.betaTesters[0].verified, 1);
  const testerRemoved = await fetch(base + "/v1/admin/beta-testers/beta_brother_01", { method: "DELETE", headers: adminHeaders });
  assert.equal(testerRemoved.status, 200);
  const pushRegistered = await fetch(base + "/v1/auth/push-token", {
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ phone: "+12025550123", deviceId: "otp_device_0001", pushToken: "fake-fcm-token-for-integration-tests-only" })
  });
  assert.equal(pushRegistered.status, 200);
  const otpUnavailable = await fetch(base + "/v1/auth/code/request", {
    method: "POST", headers: { "content-type": "application/json" },
    body: JSON.stringify({ phone: "+12025550123", deviceId: "otp_device_0001" })
  });
  assert.equal(otpUnavailable.status, 503);

  const register = async deviceId => {
    const response = await fetch(base + "/v1/devices/register", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ deviceId }) });
    assert.equal(response.status, 201);
    return response.json();
  };
  const sender = await register("sender_device_01");
  const receiver = await register("receiver_device_01");
  const auth = { authorization: `Bearer ${receiver.token}`, "x-nexora-device": receiver.deviceId };
  const sent = await fetch(base + "/v1/messages", { method: "POST", headers: { "content-type": "application/json", authorization: `Bearer ${sender.token}`, "x-nexora-device": sender.deviceId }, body: JSON.stringify({ id: "message_0001", recipientDeviceId: receiver.deviceId, ciphertext: "opaque-encrypted-payload" }) });
  assert.equal(sent.status, 202);

  // The relay must reject a replayed message ID and never expose an inbox without device auth.
  const duplicate = await fetch(base + "/v1/messages", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${sender.token}`, "x-nexora-device": sender.deviceId },
    body: JSON.stringify({ id: "message_0001", recipientDeviceId: receiver.deviceId, ciphertext: "replayed-payload" })
  });
  assert.equal(duplicate.status, 409);
  const unauthenticated = await fetch(base + "/v1/inbox");
  assert.equal(unauthenticated.status, 401);

  const inbox = await fetch(base + "/v1/inbox", { headers: auth });
  assert.equal(inbox.status, 200);
  assert.equal((await inbox.json()).messages[0].id, "message_0001");
  const ack = await fetch(base + "/v1/messages/message_0001/ack", { method: "POST", headers: auth });
  assert.equal(ack.status, 200);
  const empty = await fetch(base + "/v1/inbox", { headers: auth });
  assert.equal((await empty.json()).messages.length, 0);
});
