# NEXORA architecture

## Platform strategy

NEXORA is developed in parallel for Android and desktop. The existing Android app remains in
`NEXORA-Android`. The new desktop client is an independent Compose Desktop application in
`NEXORA-Desktop`, targeting Windows (MSI), macOS (DMG), and Linux (DEB).

This first desktop foundation is intentionally isolated: it does not change the Android build
or claim that LAN chat delivery is implemented.

## Target module boundaries

- `domain`: platform-neutral identities, conversations, messages, delivery states and use cases.
- `transport`: protocol framing, TCP/TLS and WebSocket adapters.
- `discovery`: mDNS service advertisement and discovery, peer expiry and deduplication.
- `security`: device identity, trust store, certificate pinning and key lifecycle.
- `storage`: SQLite/Room-compatible repositories, migrations and backup.
- `desktop`: Compose Desktop UI, system tray and OS notifications.
- `android`: Compose UI, Android NSD adapter and Foreground Service notifications.

## Network rules

1. LAN is preferred only after a trusted peer connection is established.
2. External relay is a fallback; never silently downgrade an untrusted TLS connection.
3. Message IDs are globally unique and retries must be idempotent.
4. A peer is offline after its lease expires; duplicate service events update the same peer.
5. File transfer uses bounded streaming, generated storage names and explicit user consent.

## Security

Discovery metadata is untrusted input. It may be used to display a candidate device but never
to authenticate it. First connection requires explicit trust approval and fingerprint verification.
TLS protects each transport hop; end-to-end encryption across a relay requires a separate
message-key protocol and is not provided by TLS alone.

## Current implementation status

- Desktop Compose application shell: implemented.
- Desktop local HTTP health endpoint: implemented.
- Port fallback to an ephemeral port: implemented.
- mDNS discovery, authenticated peer transport, message delivery, file transfer, persistent
  desktop notifications/tray, database and external relay: planned, not implemented.
