package app.myr.reader

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ApkUpdate(val versionCode: Long, val versionName: String, val downloadUrl: String)

class ApkUpdateManager(private val context: Context) {
    fun findUpdate(currentVersionCode: Long): ApkUpdate? {
        val connection = URL("https://api.github.com/repos/ryujin-hue/MyR/releases/latest")
            .openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "MyR-Android")
        try {
            require(connection.responseCode in 200..299) { "Unable to check GitHub Releases" }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            require(body.length <= 512_000) { "Release metadata too large" }
            val release = JSONObject(body)
            val assets = release.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                val match = Regex("MyR-([0-9]+)\\.apk").matchEntire(name) ?: continue
                val code = match.groupValues[1].toLongOrNull() ?: continue
                val url = asset.optString("browser_download_url")
                if (code > currentVersionCode && Uri.parse(url).host == "github.com") {
                    return ApkUpdate(code, release.optString("tag_name"), url)
                }
            }
            return null
        } finally {
            connection.disconnect()
        }
    }

    fun download(update: ApkUpdate): Long {
        val request = DownloadManager.Request(Uri.parse(update.downloadUrl))
            .setTitle("MyR update ${update.versionName}")
            .setDescription("Downloading the latest MyR APK")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "MyR-${update.versionCode}.apk")
        return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
    }
}
