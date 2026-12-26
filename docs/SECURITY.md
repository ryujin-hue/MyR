# Security model

## Network access

- HTTPS only. Cleartext traffic is disabled in the Android manifest.
- Exact host allowlists: `raw.githubusercontent.com` for the extension index and extension files, `api.github.com` for release metadata, `github.com` for release APK downloads, and the extension manifest `baseUrl` host for source requests and images.
- User info, non-default ports, URL fragments, relative path escapes (`..`), and protocol-relative or absolute paths in endpoints are rejected.
- Every redirect is revalidated against the same HTTPS and host policy (max 3 redirects).
- Connect timeout 8 s, read timeout 12 s, bounded response sizes (1 MiB for JSON, 8 MiB for images, 512 KiB for release metadata/index).
- Before each connection, the host is resolved and every returned address must be globally routable. Loopback, private (RFC 1918), link-local, CGNAT, multicast, unspecified, unique-local IPv6, and documentation ranges are rejected.

### Residual network limitation

`HttpsFetcher` validates resolved addresses before opening `HttpURLConnection`, but Android's connection setup resolves the hostname again. A DNS-rebinding attacker controlling a hostname could return a public address for the check and a private address for the connection. Source hosts are also constrained by extension manifests and catalog signatures. A future version should connect to the validated IP with a pinned TLS hostname (`SSLSocketFactory` and `HostnameVerifier`).

## Extensions

- Extensions are declarative JSON only. The app never loads APK, DEX, JAR, JavaScript, scripts, expressions, native code, or dynamically supplied classes.
- Manifest and source fields are strictly validated; unknown fields and mismatched capabilities/requests are rejected.
- The repository index must carry a valid Ed25519 signature from the pinned public key, and every manifest/source file must match the SHA-256 hash in the signed index.
- Invalid signatures, hashes, URLs, permissions, or schemas fail closed.
- JSON input is size- and nesting-bounded before parsing.
- Cover image and page URLs must stay on the extension's declared `baseUrl` host.
- The Ed25519 verifier is implemented in Kotlin (RFC 8032) to support Android API 26+ without extra dependencies and is tested against RFC 8032 vectors.

## Local data

- Library entries, history, reading progress, and bookmarks are stored in the app's private files directory as a versioned JSON file.
- Writes use a temporary file and rename. File size and entry counts are bounded.
- Corrupt or unsupported data fails closed: the app shows an error and disables changes instead of overwriting or trusting it.
- Android backup is disabled (`android:allowBackup="false"`).

## Updates

- Update metadata comes from the GitHub Releases API on `api.github.com`; only `MyR-N.apk` assets on `https://github.com/ryujin-hue/MyR/releases/download/...` are accepted, with `N` greater than the installed version code.
- Downloads go through Android `DownloadManager`. Installation uses the system package installer with explicit user approval. Installation is never silent.
- Android verifies that an update APK has the same package name and signing certificate as the installed app.
- Release builds fail clearly when the four signing secrets are absent.

## Secrets and logging

- The app does not log request bodies, extension content, or credentials. It holds no API secrets.
- Release keystore secrets exist only as GitHub Actions secrets; the extension signing private key must also stay in CI secrets.
- Do not send keystores, passwords, or signing material in chat or commit them to the repository.

## Content policy

Use only sources that are owned, licensed, public-domain, or explicitly authorized. Do not bypass DRM, paywalls, authentication controls, or other access restrictions.
