# NEXORA Cloud Relay 0.1.0

A small self-hostable relay for NEXORA. It stores opaque encrypted payloads and delivers them through a durable SQLite inbox when recipients reconnect.

## Current scope

- HTTP health endpoint.
- Device registration with a random 256-bit bearer token (returned once).
- Authenticated message submission, inbox polling and acknowledgement.
- SQLite persistence, WAL mode, 30-day message expiry, queue limits and basic per-IP rate limiting.
- Container image for free-tier or self-hosted deployment.

## Important security boundary

This is an early relay foundation, **not production-ready identity or end-to-end encryption**. The server treats `ciphertext` as opaque and does not encrypt messages itself. The client must implement authenticated E2E encryption and key verification before real private conversations. Registration is currently open and device IDs are not proof of identity; do not expose this prototype to untrusted public traffic without adding account/pairing authorization, abuse controls and TLS at a trusted reverse proxy.

The server requires HTTPS in deployment. Never send bearer tokens over plain public HTTP. Store client tokens in OS secure storage. Do not log request bodies or tokens.

## Run locally

Requires Node.js 22.13+.

```sh
npm install
npm test
PORT=8080 NEXORA_DB_PATH=./data/nexora.sqlite npm start
```

Health: `GET /health`.

## API

- `POST /v1/devices/register` JSON: `{"deviceId":"stable_device_id"}` -> device ID and one-time bearer token.
- Authenticated requests use `Authorization: Bearer <token>` and `X-Nexora-Device: <deviceId>`.
- `POST /v1/messages` JSON: `{"id":"unique_message_id","recipientDeviceId":"...","ciphertext":"base64_or_encoded_ciphertext"}`.
- `GET /v1/inbox?limit=50` returns pending messages.
- `POST /v1/messages/{id}/ack` acknowledges delivery.

Message IDs are idempotent per sender. A message remains queued until acknowledged or expired (30 days). Delivery is at-least-once; clients must deduplicate by message ID.

## Deploying on a free host

Build and run the Dockerfile with a persistent volume mounted at `/app/data`. A host that sleeps can still run this service, but the first request after sleep may be delayed. If the host's free tier does not provide persistent disk, SQLite data may be lost on redeploy/restart. Never treat ephemeral container storage as durable message storage.

For Oracle Cloud Always Free, deploy a VM only within the published Always Free quotas and place the database on persistent block storage. Oracle may reclaim idle compute; free capacity is not guaranteed. Keep backups outside the VM and monitor uptime/queue depth.

## Roadmap

1. Authenticated account and device pairing.
2. E2E key exchange and device trust.
3. WebSocket wake-up channel (polling remains the durable fallback).
4. Abuse prevention, quotas, metrics and backup/restore.
5. Client integration for Android and Desktop.

## Admin control panel (beta)

Set a long random secret before starting the server:

```sh
NEXORA_ADMIN_TOKEN='replace-with-a-long-random-secret' NEXORA_PAYMENT_PHONE='+7...' npm start
```

Open `/admin` over HTTPS and enter the admin token. The token is held in the page memory only and is not saved to local storage. The panel can edit the server-side feature-flag catalog, gift catalog, manual Sberbank transfer contact and beta-tester verification records.

Protected endpoints:
- `GET /v1/admin/config`
- `PUT /v1/admin/config`
- `PUT /v1/admin/beta-testers`
- `DELETE /v1/admin/beta-testers/{userId}`
- `PUT /v1/admin/entitlements/{userId}` JSON: `{"premiumUntil":<unix-milliseconds>}`
- `DELETE /v1/admin/entitlements/{userId}`

Public clients can read `GET /v1/public/config`, `GET /v1/public/badges/{userId}` and `GET /v1/public/entitlements/{userId}`. Feature flags are configuration switches; they do not mean every listed client feature is already implemented. Gift sending, premium feature enforcement in clients and payment verification still require client integration and additional server-side business logic. Premium grants are manual: an administrator should verify a transfer before granting an entitlement. The server stores an expiry timestamp and exposes the current entitlement to clients. Manual transfers must be checked by an administrator; never ask users for card PINs, passwords or SMS codes. Do not commit the admin token or payment contact into source control.
