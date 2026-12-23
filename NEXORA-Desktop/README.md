# NEXORA Desktop

Initial desktop application foundation built with Kotlin/JVM and Compose Desktop.

## Supported packaging targets

- Windows: MSI
- macOS: DMG
- Linux: DEB

## Build

Requires JDK 17 and Gradle 8.9.

```bash
cd NEXORA-Desktop
gradle :app:test
gradle :app:run
gradle :app:createDistributable
```

The current server exposes only `GET /health`. It is not a messaging protocol and must not
be exposed to untrusted networks as a production service. LAN discovery, TLS identity,
message transport, storage and native notifications are tracked in [the desktop roadmap](../docs/DESKTOP-ROADMAP.md).
