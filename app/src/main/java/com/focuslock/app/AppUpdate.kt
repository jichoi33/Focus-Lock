package com.focuslock.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

class UpdateFileProvider : FileProvider()

private const val repository = "jichoi33/Focus-Lock"
private val versionPattern = Regex("""\d+\.\d+\.\d+""")
private data class Release(val version: String, val url: String, val size: Long, val digest: String)

private fun connection(url: String) = (URL(url).openConnection() as HttpsURLConnection).apply {
    connectTimeout = 15_000
    readTimeout = 30_000
    setRequestProperty("User-Agent", "Focus-Lock-Updater")
}

private fun latestRelease(installed: String): Release? {
    val api = connection("https://api.github.com/repos/$repository/releases/latest")
    val json = try {
        JSONObject(api.inputStream.bufferedReader().use { it.readText() })
    } finally {
        api.disconnect()
    }
    val tag = json.getString("tag_name")
    val version = tag.removePrefix("v")
    require(tag == "v$version" && versionPattern.matches(version) && versionPattern.matches(installed))
    val current = installed.split('.').map(String::toInt)
    val available = version.split('.').map(String::toInt)
    val difference = available.indices.firstOrNull { available[it] != current[it] } ?: return null
    if (available[difference] < current[difference]) return null
    val name = "Focus-Lock-$version.apk"
    val url = "https://github.com/$repository/releases/download/$tag/$name"
    val assets = json.getJSONArray("assets")
    for (i in 0 until assets.length()) {
        val asset = assets.getJSONObject(i)
        if (asset.getString("name") != name || asset.getString("browser_download_url") != url) continue
        val digest = asset.getString("digest")
        val size = asset.getLong("size")
        require(digest.matches(Regex("sha256:[0-9a-f]{64}")) && size in 1..128L * 1024 * 1024)
        return Release(version, url, size, digest.removePrefix("sha256:"))
    }
    throw IOException("Missing release APK")
}

@Suppress("DEPRECATION")
private suspend fun download(context: Context, release: Release): File {
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    val partial = File.createTempFile("release-", ".apk", dir)
    val request = connection(release.url)
    try {
        val hash = MessageDigest.getInstance("SHA-256")
        var count = 0L
        request.inputStream.use { input ->
            partial.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    count += n
                    require(count <= release.size)
                    hash.update(buffer, 0, n)
                    output.write(buffer, 0, n)
                }
            }
        }
        require(count == release.size && hash.digest().joinToString("") { "%02x".format(it) } == release.digest)
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        val apk = pm.getPackageArchiveInfo(partial.path, PackageManager.GET_SIGNATURES)
        val signers = apk?.signatures?.toSet().orEmpty()
        require(apk != null && apk.packageName == context.packageName && apk.versionName == release.version &&
                apk.versionCode > installed.versionCode && signers.isNotEmpty() &&
                signers == installed.signatures?.toSet())
        val ready = File(dir, "Focus-Lock-${release.version}.apk")
        if (!partial.renameTo(ready)) throw IOException("Could not save APK")
        return ready
    } finally {
        request.disconnect()
        partial.delete()
    }
}

@Composable
internal fun UpdateDialog(activity: MainActivity, close: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var fetchApk by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<Release?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var status by remember { mutableStateOf("Checking for updates…") }
    var retry by remember { mutableStateOf(false) }
    LaunchedEffect(attempt, fetchApk) {
        retry = false
        try {
            if (fetchApk) {
                val update = requireNotNull(release)
                status = "Downloading Focus Lock ${update.version}…"
                file = withContext(Dispatchers.IO) { download(activity, update) }
                status = "Focus Lock ${update.version} is ready to install."
            } else {
                status = "Checking for updates…"
                val update = withContext(Dispatchers.IO) {
                    latestRelease(requireNotNull(activity.packageManager.getPackageInfo(activity.packageName, 0).versionName))
                }
                release = update
                status = update?.let { "Focus Lock ${it.version} is available." } ?: "Focus Lock is up to date."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            status = if (fetchApk) "Couldn’t download or verify the update." else "Couldn’t check GitHub for updates."
            retry = true
        }
    }

    fun install() {
        val apk = file ?: return
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", apk)
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (failure: RuntimeException) {
            status = "Android couldn’t open the installer."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (activity.packageManager.canRequestPackageInstalls()) install()
        else status = "Allow Focus Lock to install apps to continue."
    }
    FocusDialog("App updates", close) {
        Text(status)
        when {
            retry -> PrimaryButton("Try again", { attempt++ })
            file != null -> PrimaryButton("Install", {
                if (activity.packageManager.canRequestPackageInstalls()) install()
                else try {
                    permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
                } catch (failure: RuntimeException) {
                    status = "Open Android settings and allow Focus Lock to install apps."
                }
            })
            release != null && !fetchApk -> PrimaryButton("Download", { fetchApk = true })
        }
    }
}
