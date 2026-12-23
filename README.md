# NEXORA — starter project

A dark, customizable local-messenger UI starter for Android (Kotlin + Jetpack Compose) and iOS (SwiftUI). The included PNG is the visual design reference.

## What's implemented
- Matching NEXORA dark/neon visual direction
- Chats, contacts, groups and settings screens
- Conversation screen with locally held demo messages
- Accent-color selection
- Search field visual, unread badges, message composer

## Important status
This is a **UI prototype / starter**, not yet a working device-to-device messenger. Messages currently live in app memory and are not delivered to another phone. Local discovery, Wi-Fi Direct / Nearby Connections transport, persistence, encryption, permissions, QR pairing, media transfer, push notifications and production testing still need implementation.

## Android
Open `NEXORA-Android` in Android Studio (JDK 17; Android SDK 35). Sync Gradle, then Run on an Android device or emulator. To make an APK: **Build → Build Bundle(s) / APK(s) → Build APK(s)**. Output is normally `app/build/outputs/apk/debug/app-debug.apk`.

## iOS
Open `NEXORA-iOS` in Xcode on macOS, create/select an iOS App target named `NEXORA`, add `NEXORAApp.swift`, and include `design_reference.png` in the asset catalog if desired. Build and run on an iPhone simulator/device. A signed installable IPA requires an Apple developer signing setup.

## Next engineering milestone
Implement encrypted peer discovery and message transport. Android and iOS have different platform APIs, so a shared protocol and a tested cross-platform transport layer should be designed before claiming Android ↔ iPhone interoperability.


<!-- NEXORA 0.3.0 build trigger -->

<!-- winter icon rebuild -->
