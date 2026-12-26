package app.myr.reader

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import app.myr.extension.UrlPolicy
import app.myr.reader.net.Fetcher
import app.myr.reader.net.HttpsFetcher

class ApkUpdateManager(
    private val context: Context,
    private val fetcher: Fetcher = HttpsFetcher()
) {
    fun findUpdate(currentVersionCode: Long): ApkUpdate? {
        val bytes = fetcher.get(RELEASES_URL, setOf("api.github.com"), UpdatePolicy.MAX_RELEASE_BYTES)
        return UpdatePolicy.parseLatestRelease(bytes.toString(Charsets.UTF_8), currentVersionCode)
    }

    fun download(update: ApkUpdate): Long {
        val validated = UrlPolicy.requireAllowedHttps(update.downloadUrl, setOf("github.com"))
        require(UpdatePolicy.isAllowedDownloadUrl(validated.toString())) { "Download URL is not permitted" }
        val request = DownloadManager.Request(Uri.parse(validated.toString()))
            .setTitle("MyR update ${update.versionName}")
            .setDescription("Downloading the latest MyR APK")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "MyR-${update.versionCode}.apk")
        return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
    }

    companion object {
        private const val RELEASES_URL = "https://api.github.com/repos/ryujin-hue/MyR/releases/latest"
    }
}
