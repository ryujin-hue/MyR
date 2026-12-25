package app.myr.reader

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private var pendingDownloadId: Long = -1L
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -2L) != pendingDownloadId) return
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val apkUri = manager.getUriForDownloadedFile(pendingDownloadId) ?: return
            val install = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(install)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerReceiver(downloadReceiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), RECEIVER_NOT_EXPORTED)
        setContent {
            MyRApp(
                onDiscover = { callback ->
                    executor.execute {
                        val result = runCatching { ExtensionRuntime().discover() }
                        runOnUiThread { callback(result.fold({ items ->
                            if (items.isEmpty()) "Katalog berjaya dibaca. Belum ada extension diterbitkan."
                            else "Ditemui ${items.size} extension: " + items.joinToString { "${it.name} v${it.version}" }
                        }, { "Gagal membaca katalog: ${it.message}" })) }
                    }
                },
                onUpdate = { callback ->
                    executor.execute {
                        val result = runCatching {
                            ApkUpdateManager(this).findUpdate(packageManager.getPackageInfo(packageName, 0).longVersionCode)
                        }
                        runOnUiThread {
                            result.onSuccess { update ->
                                if (update == null) callback("MyR sudah versi terkini.")
                                else {
                                    pendingDownloadId = ApkUpdateManager(this).download(update)
                                    callback("Kemas kini ${update.versionName} sedang dimuat turun. Android akan meminta pengesahan pemasangan.")
                                }
                            }.onFailure { callback("Semakan kemas kini gagal: ${it.message}") }
                        }
                    }
                }
            )
        }
    }

    override fun onDestroy() {
        unregisterReceiver(downloadReceiver)
        executor.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun MyRApp(onDiscover: ((String) -> Unit) -> Unit, onUpdate: ((String) -> Unit) -> Unit) {
    val tabs = listOf("Home", "Explore", "Library", "Extensions", "Settings")
    var selected by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("MyR foundation · ready") }
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, label ->
                        NavigationBarItem(selected = selected == index, onClick = { selected = index },
                            icon = {}, label = { Text(label) })
                    }
                }
            }) { padding ->
                Column(modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("MyR", style = MaterialTheme.typography.headlineMedium)
                    Text(listOf("Your reading space", "Explore available sources", "Your library",
                        "Manage native extensions", "Application settings")[selected],
                        style = MaterialTheme.typography.titleMedium)
                    if (selected == 3) Button(onClick = { status = "Membaca katalog..."; onDiscover { status = it } }) {
                        Text("Refresh extensions")
                    }
                    if (selected == 4) Button(onClick = { status = "Menyemak GitHub Releases..."; onUpdate { status = it } }) {
                        Text("Check for updates")
                    }
                    Text(status)
                }
            }
        }
    }
}
