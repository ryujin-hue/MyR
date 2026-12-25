# MyR Native Extension Specification v1

Extensions are declarative JSON data, never executable packages.

## Manifest
Required: schemaVersion, id, name, version, apiVersion, language, description, baseUrl, capabilities, permissions, entry.
- schemaVersion and apiVersion: 1
- entry: source.json
- capabilities: search, details, chapters, pages, latest
- permissions: network only

## Source definitions
Version 1 permits HTTPS GET requests only. Endpoint paths must be relative to the declared base URL. No scripts, arbitrary expressions, dynamic class loading, APK, or DEX content.

## Repository integrity
Production index must carry artifact SHA-256 hashes and an Ed25519 signature. Signature verification and release key pinning are not implemented in this scaffold.
