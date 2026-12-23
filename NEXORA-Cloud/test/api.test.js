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
    env: { ...process.env, PORT: "0", NEXORA_DB_PATH: path.join(dir, "test.sqlite") },
    stdio: ["ignore", "pipe", "pipe"]
  });
  let output = "";
  child.stdout.on("data", chunk => output += chunk.toString());
  t.after(async () => { child.kill("SIGTERM"); await once(child, "exit").catch(() => {}); await rm(dir, { recursive: true, force: true }); });
  for (let i = 0; i < 80 && !output.includes("listening on"); i++) await new Promise(r => setTimeout(r, 100));
  const port = Number(output.match(/listening on (\d+)/)?.[1]);
  assert.ok(port > 0, "server should start on an ephemeral port");
  const base = `http://127.0.0.1:${port}`;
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
