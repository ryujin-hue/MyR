package app.myr.reader

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import app.myr.reader.ui.AppController
import app.myr.reader.ui.MyRApp
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var controller: AppController
    @Volatile
    private var pendingDownloadId: Long = -1L

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -2L)
            if (id == -1L || id != pendingDownloadId) return
            pendingDownloadId = -1L
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val status = downloadStatus(manager, id)
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                controller.updateStatus = "Update download failed. Try again."
                return
            }
            val apkUri = manager.getUriForDownloadedFile(id)
            if (apkUri == null) {
                controller.updateStatus = "Downloaded update file is not available."
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                controller.updateStatus = "Allow MyR to install unknown apps, then check for updates again."
                val settings = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                )
                startActivity(settings)
                return
            }
            val install = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            controller.updateStatus = "Android is asking you to approve the installation."
            startActivity(install)
        }
    }

    private fun downloadStatus(manager: DownloadManager, id: Long): Int {
        val cursor: Cursor = manager.query(DownloadManager.Query().setFilterById(id))
        cursor.use {
            if (!it.moveToFirst()) return DownloadManager.STATUS_FAILED
            val index = it.getColumnIndex(DownloadManager.COLUMN_STATUS)
            return if (index >= 0) it.getInt(index) else DownloadManager.STATUS_FAILED
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = AppController(applicationContext)
        ContextCompat.registerReceiver(
            this,
            downloadReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        setContent {
            MyRApp(controller = controller, onCheckUpdate = { startUpdateCheck() })
        }
    }

    private fun startUpdateCheck() {
        if (controller.updateBusy) return
        controller.updateBusy = true
        controller.updateStatus = "Checking GitHub Releases..."
        executor.execute {
            val result = runCatching {
                val manager = ApkUpdateManager(applicationContext)
                val versionCode = PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0))
                manager.findUpdate(versionCode)
            }
            runOnUiThread {
                controller.updateBusy = false
                result.onSuccess { update ->
                    if (update == null) {
                        controller.updateStatus = "MyR is up to date."
                    } else {
                        runCatching { ApkUpdateManager(applicationContext).download(update) }
                            .onSuccess { id ->
                                pendingDownloadId = id
                                controller.updateStatus =
                                    "Downloading ${update.versionName}. Android will ask you to approve installation."
                            }
                            .onFailure { controller.updateStatus = "Update download failed: ${it.message}" }
                    }
                }.onFailure {
                    controller.updateStatus = "Update check failed: ${it.message ?: it.javaClass.simpleName}"
                }
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(downloadReceiver) }
        executor.shutdown()
        super.onDestroy()
    }
}
