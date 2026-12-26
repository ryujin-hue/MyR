# MyR Android App — AI Agent Development Prompt

Act as a senior Android engineer, Kotlin architect, security engineer, and QA engineer. Work directly in this repository:

- Repository: https://github.com/ryujin-hue/MyR
- Target branch: `main`
- App name: **MyR**
- Application ID: `app.myr.reader`

## Mission

Audit the existing repository first, then continue and complete the independent native Android reader application. Preserve existing working code and architecture; do not replace the project with a fresh scaffold.

## Product and UX

- Native Android app using Kotlin and Jetpack Compose.
- Clean, modern, phone-first interface with a white background and restrained neutral colours.
- Main destinations: Home, Explore, Library, Extensions, Settings.
- Provide usable navigation, loading, empty, error, and offline states.
- Support search, source details, chapter lists, reading progress, bookmarks, and history as supported by the implemented API.
- Use Room or another existing project-approved local persistence layer where appropriate.
- Do not add decorative dashboard cards, neon/purple gradients, glow effects, or fake content.

## Extension integration

Integrate with the separate official repository:

https://github.com/ryujin-hue/MyR-Extensions

Follow the extension API and manifest contract in this repository's `docs/EXTENSION_SPEC.md` and the extension repository's schemas. The first version uses declarative JSON configuration only. Do not load or execute arbitrary APK, DEX, JAR, JavaScript, scripts, or dynamically supplied classes.

Required capabilities, when implemented by a valid extension:
- `search`
- `details`
- `chapters`
- `pages`
- `latest`

Implement actual end-to-end parsing and UI integration; do not mark a capability complete merely because a model or screen exists.

## Security requirements

- HTTPS only.
- Enforce exact host allowlists and revalidate every redirect.
- Use bounded connection/read timeouts and response-size limits.
- Validate manifest and source configuration against schemas before use.
- Verify extension content with SHA-256 and verify the repository index using Ed25519 before trusting it.
- Fail closed on invalid signatures, hashes, URLs, permissions, or schemas.
- Keep network access least-privilege and do not expose secrets in logs.
- Do not bypass DRM, paywalls, authentication controls, or other access restrictions.
- Only support sources that are owned, licensed, public-domain, or explicitly authorized.

## Releases and updates

Preserve the application ID and release signing identity. Maintain automated versionCode/versionName handling, Android CI, GitHub Releases, and an update flow that downloads the release APK and asks the user to approve Android package installation. Android installation must never be silent.

Use GitHub Actions secrets only:
- `MYR_KEYSTORE_BASE64`
- `MYR_STORE_PASSWORD`
- `MYR_KEY_ALIAS`
- `MYR_KEY_PASSWORD`

Never ask the user to paste passwords, keystores, or Base64 signing material into chat or commit them to the repository. Debug builds must remain possible without release secrets. A release must fail clearly if required signing secrets are absent.

## Engineering rules

1. Inspect the complete relevant code and workflows before editing.
2. Check existing issues and current implementation; avoid duplicate implementations.
3. Keep changes scoped, maintainable, and compatible with the current Gradle/Kotlin setup.
4. Do not introduce unnecessary dependencies.
5. Do not use `any`-style unsafe shortcuts, fake data, TODOs, stubs, or placeholder success states.
6. Add or update tests for parsing, validation, networking, persistence, and update logic.
7. Update documentation when contracts or setup steps change.
8. Commit directly to `main`; do not create a pull request.

## Required verification

Run the checks supported by the repository, including:
- `./gradlew assembleDebug`
- `./gradlew test`
- `./gradlew lint`

Also validate relevant GitHub Actions workflows. Fix failures introduced by your changes. If a check cannot run, state exactly why; never claim it passed without evidence.

## Completion report

Report:
- What was implemented and what remains incomplete.
- Files changed.
- Commit SHA on `main`.
- Exact test/build/lint results.
- GitHub Actions status.
- Release/APK URL only if a real release artifact exists.
- Any security limitations or required user-side setup.

Do not claim a feature, test, deployment, or release is complete unless it was actually verified.