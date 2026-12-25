# Security model

- HTTPS only; reject URL user information and unexpected ports.
- Exact host allowlists; revalidate every redirect destination.
- Enforce connect/read timeouts and strict response-size limits.
- Never execute extension-supplied code.
- Bound JSON input size and nesting.
- Verify SHA-256 artifact hashes; require signed Ed25519 repository indexes in production.
- DNS resolution/private-IP protections belong in the eventual HTTP client; URL parsing alone is insufficient.
- Use only sources that are owned, licensed, public-domain, or explicitly authorized. Do not bypass DRM, paywalls, or access controls.
