# MyR release signing and updates

## One-time signing setup

Use a secure machine or trusted Android build environment to create an Android upload/release keystore. Keep a private backup. Do not commit it, upload it to public storage, or share its passwords in chat.

Add the following repository Actions secrets in GitHub: Settings -> Secrets and variables -> Actions -> New repository secret.

| Secret | Value |
|---|---|
| MYR_KEYSTORE_BASE64 | Base64 encoding of the keystore file |
| MYR_STORE_PASSWORD | Keystore password |
| MYR_KEY_ALIAS | Key alias |
| MYR_KEY_PASSWORD | Key password |

The release workflow expects these exact names. If any are absent, the signed release job intentionally fails rather than publishing an unsigned APK.

## Publish a release

Push a tag in the form `vX.Y.Z`, for example `v0.1.1`. The Android Release workflow uses its monotonically increasing workflow run number as Android `versionCode`, and the tag as `versionName`. It creates a signed APK asset named `MyR-N.apk` on the GitHub Release.

Do not delete/recreate release workflow history or reset its run counter. Android requires each update's versionCode to be higher than the installed versionCode.

The signed release build also passes the optional repository variable `MYR_EXTENSION_PUBLIC_KEY` (base64 Ed25519 public key for the extension catalog) into the app. It is public data, not a secret. If it is unset, the release still builds but extension installation is disabled.

## In-app update behavior

Settings -> Check for updates reads the latest public GitHub Release, finds a `MyR-N.apk` asset with a higher version code, and downloads it. Only assets on `https://github.com/ryujin-hue/MyR/releases/download/...` are accepted. Android's package installer handles the final install and displays its normal confirmation UI. The installer will reject an APK whose application ID or signing certificate is incompatible with the installed app.

Download completion is checked before installation starts. If MyR is not allowed to install unknown apps, the app opens the Android setting for that permission and asks the user to retry.

The app cannot silently install APKs. The user must approve installation and may need to allow MyR to request package installation in Android settings.

## Important compatibility rule

The application ID is fixed as `app.myr.reader`. Keep it unchanged. Keep using the exact same keystore and signing key for every public release. If the original key is lost or replaced, users may need to uninstall the old app before installing a newly signed build, and app-private data may be lost.

Debug APKs from CI use Android's debug signing and are not upgrade-compatible with release APKs. Distribute signed release APKs only for normal users.
