package app.myr.extension

import java.net.URI

class SafeUrlPolicy(allowedHosts: Set<String>) {
    private val hosts = allowedHosts.map { it.lowercase() }.toSet()
    fun permits(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", true) && uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) && host in hosts
    }
}
