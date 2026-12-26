# MyR Native Extension Specification v1

Extensions are declarative JSON data, never executable packages.

## Manifest

Schema: `extensions/<extension-id>/manifest.json`.

Required fields (no additional fields are accepted):
- `schemaVersion`: `1`
- `id`: stable id matching `^[a-z0-9][a-z0-9._-]{2,63}$`
- `name`: 1-80 characters
- `version`: 1-40 characters (`[A-Za-z0-9][A-Za-z0-9._+-]{0,39}` in the catalog)
- `apiVersion`: `1`
- `language`: 2-35 characters
- `description`: 0-500 characters
- `baseUrl`: `https://` URL, no user info, port 443 or default, no fragment
- `capabilities`: unique non-empty subset of `search`, `details`, `chapters`, `pages`, `latest`
- `permissions`: exactly `["network"]`
- `entry`: exactly `"source.json"`

The app rejects a manifest if any field is missing, unknown, or invalid.

## Source definitions

Schema: `extensions/<extension-id>/source.json`.

Top-level fields: `id`, `baseUrl`, `requests`.
- `id` must equal the manifest id.
- `baseUrl` must equal the manifest `baseUrl` (ignoring one trailing slash).
- `requests` keys must equal the manifest `capabilities` exactly.

Each request supports only:
- `method`: exactly `"GET"`
- `path`: relative endpoint, matching `^(?!/|.*://)[A-Za-z0-9._~/{}-]+$`, with no `..` segment
- `query`: optional object of string values
- `response`: optional response mapping (see below)

### Request parameters

Placeholders use `{name}` with `[A-Za-z0-9_-]{1,40}`. Standard parameter names:
- `search`: `{query}` (the user's search text)
- `details`: `{id}` (manga id)
- `chapters`: `{id}` (manga id)
- `pages`: `{id}` (chapter id)
- `latest`: no required parameters

Placeholders may appear in `path` and in `query` values. Every placeholder must have a value at request time. Values are arbitrary strings (max 512 characters) and are URL-encoded. Resolved URLs must stay on the exact `baseUrl` host over HTTPS with no user info, no fragment, and no path escape.

### Response mapping

The extension repository's v1 `source.schema.json` does not yet list an optional `response` property. Until that schema is updated, the app cannot use a source that needs response parsing. The mapping below is additive and backward-compatible; existing fixtures without `response` remain valid.

`response` is an object with:
- `list`: path to the array in the JSON body (required for `pages`; optional otherwise, where an omitted `list` means the body itself is the item object or the array). For `pages`, `list` may be `"."` only if the body is an array.
- `fields`: object mapping logical field names to paths inside each item.

Paths are `.` (the item itself) or dot-separated keys/array indexes, e.g. `data.results`, `items.0.title`. No expressions or scripts.

Allowed field names per capability:
- `search`, `latest`: `id` (required), `title` (required), `cover`, `description`, `author`
- `details`: `id` (optional; falls back to the requested id), `title` (required), `cover`, `description`, `author`
- `chapters`: `id` (required), `title` (required), `number`, `date`
- `pages`: `url` (required for object items; a list element that is already a string is used directly as the page URL)

Rules enforced by the app:
- Response bodies must be JSON under 1 MiB with nesting depth at most 32.
- Result lists are capped (search/latest 500, chapters 1000, pages 1-500).
- `cover` and page `url` values must be HTTPS URLs on the exact `baseUrl` host. Off-host, HTTP, user-info, non-443-port, and non-URL values are rejected.
- Missing required fields, wrong types, or unknown response field names fail the request.

Example request with a mapping:

```json
{
  "method": "GET",
  "path": "search",
  "query": {"q": "{query}"},
  "response": {
    "list": "data.results",
    "fields": {"id": "id", "title": "title", "cover": "cover", "author": "author"}
  }
}
```

## Repository index and integrity

The app fetches the fixed index:
`https://raw.githubusercontent.com/ryujin-hue/MyR-Extensions/main/index.json`

Index requirements:
- `schemaVersion` is `1`.
- `signature` is a base64 Ed25519 signature (64 bytes) over the canonical JSON of the index with the `signature` field removed.
- Canonical JSON is compact UTF-8 with object keys sorted lexicographically, arrays in order, and `null` for null values.
- `extensions` is an array (max 200) of objects with exactly: `id`, `name`, `version`, `manifestUrl`, `manifestSha256`, `sourceSha256`.
- `id` is unique and valid; `name` is 1-80 characters; `version` matches `[A-Za-z0-9][A-Za-z0-9._+-]{0,39}`.
- `manifestSha256` and `sourceSha256` are lowercase hex SHA-256 digests.
- `manifestUrl` is HTTPS on `raw.githubusercontent.com`, inside `/ryujin-hue/MyR-Extensions/`, and ends with `/extensions/<id>/manifest.json`.
- The source URL is resolved as `source.json` next to the manifest URL and must stay under the same extension directory.

Installation flow (fail closed):
1. Fetch the index over HTTPS to the allowlisted host.
2. Verify the Ed25519 signature with the app's pinned public key.
3. Fetch the manifest and verify SHA-256 against the signed index.
4. Validate the manifest fields and check that id, name, and version match the index entry.
5. Fetch the source file and verify SHA-256.
6. Validate the source against the manifest and request contract.
7. Store only the verified files under the app's private `files/extensions/<id>/` directory.

Any failure stops installation and leaves installed files unchanged.

### Public key pinning and rotation

- The pinned public key is a 32-byte Ed25519 public key, supplied to the app build as base64 in `MYR_EXTENSION_PUBLIC_KEY` (repository variable in CI, optional local build variable).
- If the key is absent, the app reports that signing is not configured and disables catalog trust and extension installation. It never accepts an unsigned index.
- The private signing key must stay in CI secrets and never in the repository.
- To rotate the key, publish a new app release that pins the new public key. The app trusts one key per build; there is no unsigned fallback.

## What the app implements

- Manifest and source parsing/validation, URL building, and response parsing for all five capabilities.
- Catalog signature verification and artifact SHA-256 verification, with local installation and removal.
- UI flows for source search/latest, details, chapter lists, page reading, reading progress, bookmarks, history, and library entries.

## Current repository status

The MyR-Extensions index is empty and unsigned (`"signature": null`), and its schemas do not yet include `response` or hash fields. As a result, no extension can be installed or used with the current upstream repository until the extension repository publishes a signed index and updated schemas. The app does not fabricate content or trust unsigned data.
