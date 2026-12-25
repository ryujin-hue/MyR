# MyR

Independent Android reader app built with Kotlin and Jetpack Compose.

## Architecture
- Native Android app; not a Mihon fork.
- White, clean UI direction.
- Kotlin + Compose foundation.
- Native declarative JSON extensions only; extension code is never executed.
- HTTPS GET-only source requests with host and response-size checks.
- APK update checks use GitHub Releases and Android's package installer.

## Build
Requires JDK 17 and Gradle 8.11.1.
`gradle :app:assembleDebug`
`gradle :app:testDebugUnitTest`

CI assigns an automatic version code from the Android CI workflow run number and uploads a versioned debug APK artifact. Debug APKs are not intended for upgrade installation over signed releases.

## Signed releases and in-app updates
Create a persistent Android release keystore and configure these GitHub Actions repository secrets before publishing the first release:
- `MYR_KEYSTORE_BASE64`: base64-encoded keystore file
- `MYR_STORE_PASSWORD`: keystore password
- `MYR_KEY_ALIAS`: signing key alias
- `MYR_KEY_PASSWORD`: signing key password

Never rotate or lose this keystore after distributing the first release. Android only permits in-place APK updates when application ID and signing certificate remain compatible. Tag a release as `vX.Y.Z`; the Android Release workflow signs and publishes `MyR-N.apk`. In the app, open Settings and choose Check for updates. Android will still ask the user to approve installation.

Do not send keystore files or passwords in chat or commit them to the repository. See [release and update guide](docs/RELEASES_AND_UPDATES.md).

## Extension runtime status
The app can read the public extension catalog and validate basic manifest/source constraints. The current repository index is intentionally empty. Extension installation/use is not enabled until the catalog format, SHA-256 pinning, Ed25519 signature verification, and DNS/private-network protections are completed. Never treat an unsigned catalog as trusted.

## Status
Foundation and first runtime integration are under CI verification. See `docs/EXTENSION_SPEC.md` and `docs/SECURITY.md`.
