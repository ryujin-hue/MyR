package app.myr.reader

import app.myr.extension.JsonGuard
import app.myr.extension.UrlPolicy
import org.json.JSONObject

data class ApkUpdate(val versionCode: Long, val versionName: String, val downloadUrl: String)

object UpdatePolicy {
    const val MAX_RELEASE_BYTES = 512 * 1024
    private val ASSET_NAME = Regex("MyR-([0-9]{1,9})\\.apk")
    private const val DOWNLOAD_PATH_PREFIX = "/ryujin-hue/MyR/releases/download/"

    fun parseLatestRelease(body: String, currentVersionCode: Long, allowedHosts: Set<String> = setOf("github.com")): ApkUpdate? {
        require(body.toByteArray(Charsets.UTF_8).size <= MAX_RELEASE_BYTES) { "Release metadata too large" }
        JsonGuard.requireBoundedJson(body, MAX_RELEASE_BYTES)
        val release = runCatching { JSONObject(body) }
            .getOrElse { throw IllegalArgumentException("Release metadata is not valid JSON") }
        require(!release.optBoolean("draft", false)) { "Unexpected draft release metadata" }
        val assets = release.optJSONArray("assets") ?: return null
        require(assets.length() <= 100) { "Release asset limit exceeded" }
        val tag = release.optString("tag_name").takeIf { it.isNotBlank() } ?: "unknown"
        var best: ApkUpdate? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            val match = ASSET_NAME.matchEntire(name) ?: continue
            val code = match.groupValues[1].toLongOrNull() ?: continue
            if (code <= currentVersionCode) continue
            val url = asset.optString("browser_download_url")
            if (!isAllowedDownloadUrl(url, allowedHosts)) continue
            if (best == null || code > best.versionCode) {
                best = ApkUpdate(code, tag, url)
            }
        }
        return best
    }

    fun isAllowedDownloadUrl(raw: String, allowedHosts: Set<String> = setOf("github.com")): Boolean {
        if (raw.length > 1024 || !UrlPolicy.isAllowedHttps(raw, allowedHosts)) return false
        val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return false
        val path = uri.path ?: return false
        return path.startsWith(DOWNLOAD_PATH_PREFIX) && ".." !in path.split("/")
    }
}
