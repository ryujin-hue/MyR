# MyR

Independent Android reader app built with Kotlin and Jetpack Compose.

## Architecture
- Native Android app; not a Mihon fork.
- White, clean UI direction.
- Kotlin + Compose; modular MVVM foundation.
- Native declarative JSON extensions only.
- No APK/DEX loading, JavaScript, or arbitrary extension code execution.

## Build
Requires JDK 17 and Gradle 8.11.1.
`gradle :app:assembleDebug`
`gradle :app:testDebugUnitTest`

## Status
Foundation scaffold only. Extension discovery, installation, network runtime, persistence, and production signing remain future implementation work. See `docs/EXTENSION_SPEC.md` and `docs/SECURITY.md`.
