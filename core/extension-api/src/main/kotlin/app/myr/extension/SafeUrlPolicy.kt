package app.myr.extension

import java.net.URI

class SafeUrlPolicy(allowedHosts: Set<String>) {
    private val hosts = allowedHosts.map { it.lowercase() }.toSet()

    fun permits(raw: String): Boolean = UrlPolicy.isAllowedHttps(raw, hosts)
}

object UrlPolicy {
    fun isAllowedHttps(raw: String, allowedHosts: Set<String>): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        return isAllowed(uri, allowedHosts)
    }

    fun requireAllowedHttps(raw: String, allowedHosts: Set<String>): URI {
        val uri = runCatching { URI(raw) }.getOrElse { throw IllegalArgumentException("Invalid URL") }
        require(isAllowed(uri, allowedHosts)) { "URL is not permitted by the HTTPS host policy" }
        return uri
    }

    fun isAllowed(uri: URI, allowedHosts: Set<String>): Boolean {
        val scheme = uri.scheme ?: return false
        val host = uri.host?.lowercase() ?: return false
        val allowed = allowedHosts.map { it.lowercase() }.toSet()
        return scheme.equals("https", ignoreCase = true) &&
            host in allowed &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            uri.rawFragment == null
    }

    fun resolveRedirect(current: URI, location: String, allowedHosts: Set<String>): URI {
        require(location.isNotBlank()) { "Missing redirect location" }
        val next = runCatching { current.resolve(location.trim()) }
            .getOrElse { throw IllegalArgumentException("Invalid redirect location") }
        require(isAllowed(next, allowedHosts)) { "Redirect target is not permitted by the HTTPS host policy" }
        return next
    }
}
