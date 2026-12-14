# Contributing to TeleDrive

Contributions, bug reports, and pull requests are welcome!

## Prerequisites

- **JDK 17** (Eclipse Temurin or equivalent)
- **Android SDK** (`compileSdk = 36`, `minSdk = 26`, `build-tools 36.0.0`)
- Personal Telegram `api_id` and `api_hash` from [my.telegram.org/apps](https://my.telegram.org/apps) for testing live Telegram sync (or use **Explore Local Vault Preview** inside the app for offline UI/media/encryption testing)

## Local Setup

1. Clone the repository:
   ```bash
   git clone https://github.com/ex0skeleton/telegram-drive-project.git
   cd telegram-drive-project
   ```
2. Ensure `ANDROID_HOME` is set (or `local.properties` points `sdk.dir` to your Android SDK).
3. Run unit tests and lint before submitting a PR:
   ```bash
   ./gradlew testDebugUnitTest lintDebug assembleDebug
   ```

## Signing Local Release Builds

1. Generate your own keystore (never commit it):
   ```bash
   keytool -genkeypair -v -keystore keystore/my-release.jks -storetype PKCS12 -alias teledrive -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Copy `keystore.properties.example` to `keystore.properties` and fill in your credentials, or export `TELEDRIVE_STORE_FILE`, `TELEDRIVE_STORE_PASS`, `TELEDRIVE_KEY_ALIAS`, and `TELEDRIVE_KEY_PASS`.
3. Build:
   ```bash
   ./gradlew assembleRelease
   ```
