# TeleDrive

**TeleDrive** is an open-source, zero-knowledge encrypted Android cloud drive built on top of Telegram's official **TDLib** client library. It turns a private Telegram channel (`TeleDrive Cloud`) into a fast, navigable OneDrive / Google Drive-style file vault with hierarchical parent-child folders, seekable AES-256-GCM encryption, and instant media streaming.

---

## Download Release APK

Download the latest versioned Android APK (and SHA-256 checksum) directly from the GitHub Releases page:

- **[Latest Release Downloads](https://github.com/ex0skeleton/telegram-drive-project/releases/latest)**
- **[All Releases & Changelogs](https://github.com/ex0skeleton/telegram-drive-project/releases)**

> **Note on Google Play Protect:** Sideloaded APKs signed outside Google Play Console may trigger Play Protect's standard *"Unrecognized app developer"* scan prompt on first install. TeleDrive requests minimal scoped permissions only (`INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `USE_BIOMETRIC`) and uses Storage Access Framework (`OpenDocument` / `CreateDocument` / `PickVisualMedia`) instead of `MANAGE_EXTERNAL_STORAGE`.

---

## Key Features

- **Cloud-First Storage:** Uploaded files live in your private `"TeleDrive Cloud"` Telegram channel (`t.me/c/...`), not on your phone. Temporary upload staging files are deleted immediately after upload; files are downloaded only on demand when opened, streamed, or saved.
- **Maximum Allowed Transfer Speed:** Uses TDLib directly at **priority 32** with zero client-side bandwidth throttling (2 GiB per file on free Telegram accounts, 4 GiB on Telegram Premium, with automatic multi-part splitting for larger files).
- **Navigable Parent-Child Folder Tree:** Breadcrumb navigation (`My Drive > Folder > Subfolder`), list/grid view toggle, multi-field sorting, recursive search across all folders, starred items, move-to-folder picker with cycle prevention, and Trash with restore & remote purge.
- **Zero-Wait Photo & Video Viewing:**
  - **Videos & Audio:** Media3 `ExoPlayer` backed by a custom TDLib byte-range `DataSource` (`TdlibVideoDataSource`) with a 4 MiB read-ahead window.
  - **Encrypted Video Seeking:** Seekable Chunked **AES-256-GCM** (1 MiB chunks) decrypts only the target chunk on seek—no waiting to download or decrypt the entire file.
  - **Photos:** Pinch-to-zoom and double-tap zoom gallery via Coil 3.
- **Public & Private Link Sharing:**
  - **Private Link:** Generates `t.me/c/...` links inside your private Drive channel.
  - **Public Link:** Optionally forwards/copies a file to your configured public `@username` channel (`t.me/<channel>/<msg_id>`) with one-tap revocation.
  - **Per-File Share Passkey:** Generates an `HMAC-SHA256` derived per-file decryption token (`teledrive://key/...`) without exposing your master vault passphrase.
- **Security & Hardening:**
  - Hardware-backed `AndroidKeyStore` AES-256-GCM secret wrapping.
  - Optional `PBKDF2WithHmacSHA256` (210,000 iterations) master vault passphrase.
  - Biometric / Device PIN app lock (`BiometricPrompt`) and dynamic `FLAG_SECURE` screenshot protection.
  - Strict TLS-only network policy (`usesCleartextTraffic="false"`), `allowBackup="false"`, and Storage Access Framework `DocumentsProvider` integration.
- **Offline Local Vault Preview:** Explore the folder tree, encryption, sharing sheets, and media streaming locally before connecting a Telegram account.

---

## Quick Start (Users)

1. Download `TeleDrive-vX.Y.Z-release.apk` from [Releases](https://github.com/ex0skeleton/telegram-drive-project/releases/latest) and install it on Android 8.0+ (API 26+).
2. Create your own personal Telegram **API ID** and **API Hash** at [my.telegram.org/apps](https://my.telegram.org/apps).
3. Open **TeleDrive**, enter your `api_id` and `api_hash` (stored locally inside `AndroidKeyStore`), and sign in with your Telegram phone number and OTP code.
4. Or tap **Explore Local Vault Preview (No Login Required)** to test the app offline.

---

## Building from Source

### Requirements
- JDK 17
- Android SDK (`compileSdk = 36`, `minSdk = 26`, `build-tools 36.0.0`)

### Build Commands
```bash
git clone https://github.com/ex0skeleton/telegram-drive-project.git
cd telegram-drive-project

# Run JVM unit tests & lint
./gradlew testDebugUnitTest lintDebug

# Build debug APK
./gradlew assembleDebug

# Build release APK (configure keystore.properties or TELEDRIVE_* env vars to sign)
./gradlew assembleRelease
```

---

## Automated GitHub Releases

This repository includes GitHub Actions workflows:
- [android-ci.yml](.github/workflows/android-ci.yml): Runs unit tests, Android Lint, and debug APK build on every push/PR to `main`.
- [android-release.yml](.github/workflows/android-release.yml): Triggered when pushing a version tag (e.g. `git tag v1.0.2 && git push origin v1.0.2`) or via manual workflow dispatch. It builds the release APK, attaches `TeleDrive-v<version>-release.apk` and its `.sha256` checksum to a GitHub Release automatically.

To sign CI releases with your own consistent certificate, add these repository secrets under **Settings > Secrets and variables > Actions**:
- `KEYSTORE_BASE64`: Base64-encoded `.jks` / `.p12` keystore (`base64 -w 0 your-keystore.jks`)
- `KEYSTORE_STORE_PASS`: Keystore password
- `KEYSTORE_KEY_ALIAS`: Key alias
- `KEYSTORE_KEY_PASS`: Key password

---

## Architecture Overview

| Module | Purpose |
| :--- | :--- |
| `security/` | `ChunkedCrypto` (seekable AES-256-GCM), `PassphraseKdf`, `KeystoreVault`, `AppLockManager` |
| `telegram/` | `TelegramGateway`, `RealTdlibGateway` (`io.github.tdlib-android` v0.1.6), `LocalDemoGateway` |
| `data/` | `DriveDatabase` (parent-child SQLite tree), `DriveRepository`, `DriveNode` / `DriveManifest` |
| `media/` | `TdlibVideoDataSource` (Media3 byte-range progressive & encrypted streaming) |
| `provider/` | `TeleDriveDocumentsProvider` (Android Storage Access Framework root) |
| `worker/` | `UploadWorker` (`WorkManager` foreground dataSync service) |
| `ui/` | Jetpack Compose Material 3 screens (`OnboardingAuthScreen`, `DriveScreen`, `MediaViewerScreens`) |

---

## Disclaimer

TeleDrive is an independent open-source project and is not affiliated with Telegram FZ-LLC. Users must provide their own `api_id` and `api_hash` from `my.telegram.org` and comply with [Telegram's Terms of Service](https://telegram.org/tos) and [API Terms of Service](https://core.telegram.org/api/terms). **Never rely on any single cloud account as the sole backup for critical data.**

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
