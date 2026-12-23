# NEXORA Desktop roadmap

## Milestone D0 — foundation
- [x] Independent Compose Desktop module.
- [x] Windows, macOS and Linux packaging targets.
- [x] Local health server with bounded request handling.
- [x] Preferred-port fallback when the port is occupied.
- [ ] CI build and packaging verification on all three operating systems.

## Milestone D1 — service lifecycle
- [ ] Application-level server manager and graceful shutdown.
- [ ] Native system tray adapters per OS.
- [ ] Persistent status notification where supported by OS policy.
- [ ] Restart policy with capped exponential backoff.

## Milestone D2 — LAN
- [ ] mDNS advertisement and discovery.
- [ ] Peer lease/heartbeat and stale peer expiry.
- [ ] Device identity and explicit TOFU approval.
- [ ] TLS transport and certificate fingerprint pinning.
- [ ] LAN-first route selection and relay fallback.

## Milestone D3 — messaging
- [ ] Versioned protocol and message IDs.
- [ ] Durable SQLite outbox/inbox.
- [ ] Idempotent delivery and acknowledgements.
- [ ] Streaming file transfer with path traversal protection.
- [ ] Integration tests with multiple local peers.

No roadmap item is considered complete until its implementation and automated test are present.
