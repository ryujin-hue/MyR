# MyR

Independent Android reader app built with Kotlin and Jetpack Compose.

## Architecture

- Native Android app; not a Mihon fork.
- White, clean, phone-first UI with neutral colours.
- Destinations: Home, Explore, Library, Extensions, Settings.
- Native declarative JSON extensions only; extension code is never executed.
- HTTPS GET-only source requests with exact host allowlists, redirect revalidation, bounded timeouts/sizes, and non-public IP rejection.
- Local library, reading progress, bookmarks, and history stored in an app-private versioned JSON file.
- APK update checks use GitHub Releases and Android's package installer.

## Build

Requires JDK 17 and Android SDK 35 with build-tools 35.0.0. Gradle wrapper 8.11.1 is included.

`./gradlew :app:assembleDebug`
`./gradlew :app:testDebugUnitTest`
`./gradlew :app:lintDebug`

Optional build variable:
- `MYR_EXTENSION_PUBLIC_KEY`: base64-encoded 32-byte Ed25519 public key that pins the extension catalog signing key. In GitHub Actions, set it as a repository variable (not a secret). If unset, extension catalog verification and installation are disabled with a clear error.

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

The app validates manifests and declarative sources, verifies the repository index with Ed25519, verifies extension files with SHA-256, installs verified extensions, and runs search/details/chapters/pages/latest through declarative request and response mappings. See `docs/EXTENSION_SPEC.md`.

The upstream MyR-Extensions index is currently empty and unsigned (`signature: null`), and its schemas do not yet include the optional response mapping and hash fields. Therefore no extension can be installed from the current upstream catalog, and extension signing fails closed until the repository publishes a signed index with hashes. No fake extension or fake content is bundled.

## Status

Implemented and unit-tested: extension validation, URL/redirect/IP policy, Ed25519 verification, catalog integrity, response parsing, local persistence, and update asset selection. See `docs/EXTENSION_SPEC.md` and `docs/SECURITY.md`.
