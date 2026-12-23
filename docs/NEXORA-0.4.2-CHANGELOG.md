# NEXORA Android 0.4.2

## Changes
- Added a clear-conversation action to the dialog header.
- Added a confirmation step before deleting the local messages for the open conversation.
- Clearing one conversation only removes queued local messages matching that conversation; other conversations remain untouched.
- Updated the visible app version to 0.4.2.
- Clarified in the dialog that locally stored messages have not been delivered to other users.

## Important limitations
- Conversation history and the outbox are stored locally on this device.
- The current LAN endpoint is a health check, not a messaging API.
- Phone verification remains a local demo code; no SMS is sent.
- No public backend, account sync, real-time delivery, or push notification pipeline is included in this release.

## Build
The Android APK is produced by the repository's GitHub Actions workflow for branch `release/0.2.0`.
