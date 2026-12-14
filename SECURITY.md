# Security Policy

## Cryptographic & Hardening Guarantees

TeleDrive is built as a local-first, zero-knowledge Android client over Telegram's TDLib:

- **Client-side file encryption:** Seekable Chunked AES-256-GCM (`ChunkedCrypto.kt`) with 1 MiB chunks, unique 96-bit random IV per chunk, per-file derived 256-bit keys (`HMAC-SHA256`), and AAD binding (`fileId || chunkIndex`) to prevent tampering or chunk reordering.
- **Key management:** Master vault keys, TDLib SQLite database encryption keys, and user Telegram API credentials (`api_id`, `api_hash`) are wrapped using hardware-backed `AndroidKeyStore` (`AES/GCM/NoPadding`) in `KeystoreVault.kt`. Optional custom passphrases use `PBKDF2WithHmacSHA256` (210,000 iterations).
- **App & network hardening:**
  - `android:usesCleartextTraffic="false"` with TLS-only `network_security_config.xml`.
  - `android:allowBackup="false"` and strict `data_extraction_rules.xml` excluding databases, files, and encrypted preferences from ADB/cloud backups.
  - Biometric / device credential lock (`BiometricPrompt`) and optional `FLAG_SECURE` screenshot/screen-recording protection.
  - Minimal scoped permissions (no `MANAGE_EXTERNAL_STORAGE`, `REQUEST_INSTALL_PACKAGES`, or accessibility permissions).

## Signing Keys & Secrets

- Never commit `.jks`, `.keystore`, `.p12`, `keystore.properties`, `local.properties`, or personal Telegram `api_id` / `api_hash` values.
- For automated GitHub Releases, configure repository secrets:
  - `KEYSTORE_BASE64`
  - `KEYSTORE_STORE_PASS`
  - `KEYSTORE_KEY_ALIAS`
  - `KEYSTORE_KEY_PASS`

## Reporting a Vulnerability

If you discover a security vulnerability, please open a private GitHub Security Advisory on the repository rather than posting exploit details in a public issue.
