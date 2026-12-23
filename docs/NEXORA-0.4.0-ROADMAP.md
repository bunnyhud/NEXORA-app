# NEXORA 0.4.0 — implementation plan

## Current Android foundation
- Android app version 0.4.0 (versionCode 6).
- Profile avatar can be selected from the device document picker and its URI is persisted locally.
- Existing profile, chat list, local conversation storage and offline outbox remain local-device features.
- The current LAN endpoint is a health check only. It is not a message transport and must not be presented as one.
- Phone verification is still a local demo code, not SMS or server authentication.

## Backend work required before real multi-device messaging
1. Create a separately deployed HTTPS backend with persistent database storage.
2. Implement account registration and login with a real OTP provider, expiry, attempt limits and rate limits.
3. Issue revocable access/refresh tokens; never trust a phone number supplied by a client as identity.
4. Implement contacts lookup with privacy controls and abuse protection.
5. Implement conversations, membership/roles, messages, delivery acknowledgements, read receipts and pagination.
6. Add WebSocket delivery plus reconnect/sync and idempotent outbox reconciliation.
7. Add push notifications (FCM) and attachment upload/download with access control.
8. Add automated API tests, migration tests, TLS-only deployment and operational monitoring.

## Proposed API contract (to implement with the backend)
- POST /v1/auth/otp/request
- POST /v1/auth/otp/verify
- GET /v1/me
- GET /v1/contacts/lookup?phone=...
- GET /v1/conversations
- POST /v1/conversations
- GET /v1/conversations/{id}/messages?before=...
- POST /v1/conversations/{id}/messages
- POST /v1/messages/{id}/ack
- WS /v1/realtime

All endpoints except OTP request/verify require authenticated access tokens. The client must use HTTPS in production. This document is a plan, not a claim that these endpoints already exist.
