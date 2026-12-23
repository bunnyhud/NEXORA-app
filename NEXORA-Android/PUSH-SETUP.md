# NEXORA Android push login setup

The Android 0.4.6 build contains the Firebase Messaging receiver and a push-OTP login path. Push delivery is enabled only when the build is configured with a Firebase project and a deployed NEXORA Cloud URL.

## Android build properties

Set these Gradle project properties in the build environment (do not hard-code service-account credentials in the APK):

- `NEXORA_FIREBASE_APP_ID`
- `NEXORA_FIREBASE_API_KEY`
- `NEXORA_FIREBASE_PROJECT_ID`
- `NEXORA_FIREBASE_SENDER_ID`
- `NEXORA_CLOUD_URL` (HTTPS base URL of the deployed NEXORA Cloud API)

The Firebase values are from the Firebase project where the Android package `com.nexora.app` is registered. The Firebase service-account JSON is server-side only and must be configured as `FIREBASE_SERVICE_ACCOUNT_JSON` in the Cloud host's secret manager. Also configure a random `NEXORA_OTP_PEPPER` of at least 32 characters.

## Login behavior

When both Firebase and the Cloud URL are present, the first-login screen registers the device's FCM token, requests a six-digit push code and verifies it against the Cloud API. The code is single-use, expires after 30 minutes and has a five-attempt limit. The server limits code requests to three per hour per phone and one per minute.

If the Cloud URL is blank, the app remains in its clearly labelled local demo mode. This is intentional: it must never pretend a real push or SMS was sent when no delivery provider is configured.
