package app.myr.reader.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.myr.extension.IpAddressPolicy
import app.myr.extension.UrlPolicy
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL

interface Fetcher {
    fun get(url: String, allowedHosts: Set<String>, maxBytes: Int = DEFAULT_MAX_BYTES): ByteArray

    companion object {
        const val DEFAULT_MAX_BYTES = 1_048_576
    }
}

/**
 * HTTPS-only GET client with exact host allowlists, redirect revalidation, bounded timeouts,
 * bounded response size, and a pre-connection check that rejects non-public DNS answers.
 */
class HttpsFetcher(
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 12_000,
    private val resolveHost: (String) -> List<ByteArray> = ::resolveHostAddresses
) : Fetcher {
    override fun get(url: String, allowedHosts: Set<String>, maxBytes: Int): ByteArray {
        require(maxBytes > 0) { "Invalid response size limit" }
        var current: URI = UrlPolicy.requireAllowedHttps(url, allowedHosts)
        for (hop in 0..MAX_REDIRECTS) {
            requirePublicHost(current.host, resolveHost)
            val connection = URL(current.toString()).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.setRequestProperty("User-Agent", "MyR-Android")
            connection.setRequestProperty("Accept", "application/json, */*;q=0.5")
            try {
                val code = connection.responseCode
                if (code in REDIRECT_CODES) {
                    require(hop < MAX_REDIRECTS) { "Too many redirects" }
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirect is missing a Location header")
                    current = UrlPolicy.resolveRedirect(current, location, allowedHosts)
                    continue
                }
                require(code in 200..299) { "HTTP $code" }
                val declared = connection.contentLengthLong
                require(declared <= maxBytes) { "Response exceeds size limit" }
                return readBounded(connection, maxBytes)
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun readBounded(connection: HttpURLConnection, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= maxBytes) { "Response exceeds size limit" }
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray()
    }

    private fun requirePublicHost(host: String?, resolve: (String) -> List<ByteArray>) {
        require(!host.isNullOrBlank()) { "Missing host" }
        val addresses = resolve(host)
        require(addresses.isNotEmpty()) { "Host did not resolve" }
        for (address in addresses) {
            require(IpAddressPolicy.isPublicAddress(address)) { "Host resolves to a non-public address" }
        }
    }

    private companion object {
        const val MAX_REDIRECTS = 3
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        fun resolveHostAddresses(host: String): List<ByteArray> =
            InetAddress.getAllByName(host).map { it.address }
    }
}

class ImageLoader(
    private val fetcher: Fetcher = HttpsFetcher(),
    private val maxBytes: Int = 8 * 1024 * 1024
) {
    fun load(url: String, allowedHosts: Set<String>): Bitmap? {
        val bytes = runCatching { fetcher.get(url, allowedHosts, maxBytes) }.getOrNull() ?: return null
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }
}
