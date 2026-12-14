package com.focuslock.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.focuslock.app.UpdateCache.newer
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

class UpdateFileProvider : FileProvider()

private const val repository = "jichoi33/Focus-Lock"
private val versionPattern = UpdateCache.VERSION.toRegex()
private val cacheLock = Mutex()

// Save only the expected release metadata. Rebuild the path and verify the bytes on every restore.
internal data class Release(val version: String, val size: Long, val digest: String) {
    init {
        require(versionPattern.matches(version) && size in 1L..128L * 1024 * 1024)
        require(digest.matches(Regex("[0-9a-f]{64}")))
    }
    val name get() = "Focus-Lock-$version.apk"
    val url get() = "https://github.com/$repository/releases/download/v$version/$name"
}

private val releaseSaver = listSaver<Release?, String>(
    save = { if (it == null) emptyList() else listOf(it.version, it.size.toString(), it.digest) },
    restore = { values ->
        runCatching { Release(values[0], values[1].toLong(), values[2]) }.getOrNull()
    }
)

private fun installedVersion(context: Context) =
    requireNotNull(context.packageManager.getPackageInfo(context.packageName, 0).versionName)

// This directory is private to the updater. Never delete a live transfer during rotation.
internal fun cleanupUpdateCache(context: Context, pending: BroadcastReceiver.PendingResult? = null) {
    val app = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
        try {
            // A fresh transfer may already hold the lock. Leave it alone and retry next launch.
            withTimeoutOrNull(4000) {
                cacheLock.withLock {
                    UpdateCache.prune(File(app.cacheDir, "updates"), installedVersion(app))
                }
            }
        } catch (_: PackageManager.NameNotFoundException) {
            // Android may still be refreshing the package record.
        } finally {
            pending?.finish()
        }
    }
}

private fun connection(url: String) = (URL(url).openConnection() as HttpsURLConnection).apply {
    connectTimeout = 15_000
    readTimeout = 30_000
    setRequestProperty("User-Agent", "Focus-Lock-Updater")
}

internal data class UpdateInfo(val update: Release?, val notes: String)

private fun latestRelease(installed: String): UpdateInfo {
    val api = connection("https://api.github.com/repos/$repository/releases/latest")
    val json = try {
        JSONObject(api.inputStream.bufferedReader().use { it.readText() })
    } finally {
        api.disconnect()
    }
    return readUpdate(json, installed)
}

internal fun readUpdate(json: JSONObject, installed: String): UpdateInfo {
    val tag = json.getString("tag_name")
    val version = tag.removePrefix("v")
    require(tag == "v$version" && versionPattern.matches(version) && versionPattern.matches(installed))
    // Display bounded plain text only. Asset URLs and signatures are checked separately.
    val body = if (json.isNull("body")) "" else json.optString("body").trim()
    val notes = body.take(4000).lineSequence().joinToString("\n") {
        val line = it.trimStart('#', ' ').replace("**", "").replace("`", "")
        if (line.startsWith("- ")) "• " + line.drop(2) else line
    } + if (body.length > 4000) "…" else ""
    if (!newer(version, installed)) return UpdateInfo(null, if (installed == version) notes else "")
    val assets = json.getJSONArray("assets")
    for (i in 0 until assets.length()) {
        val asset = assets.getJSONObject(i)
        if (asset.getString("name") != "Focus-Lock-$version.apk") continue
        val digest = asset.getString("digest")
        val size = asset.getLong("size")
        require(digest.startsWith("sha256:"))
        val release = Release(version, size, digest.removePrefix("sha256:"))
        require(asset.getString("browser_download_url") == release.url)
        return UpdateInfo(release, notes)
    }
    throw IOException("Missing release APK")
}

@Suppress("DEPRECATION")
private fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28) {
    signingInfo?.apkContentsSigners?.toSet().orEmpty()
} else signatures?.toSet().orEmpty()

@Suppress("DEPRECATION")
private fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

@Suppress("DEPRECATION")
private suspend fun verified(context: Context, release: Release, file: File): Boolean {
    if (!file.isFile || file.length() != release.size) return false
    val hash = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            hash.update(buffer, 0, n)
        }
    }
    if (hash.digest().joinToString("") { "%02x".format(it) } != release.digest) return false
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val pm = context.packageManager
    val installed = pm.getPackageInfo(context.packageName, flags)
    val apk = pm.getPackageArchiveInfo(file.path, flags) ?: return false
    val signers = apk.signers()
    return apk.packageName == context.packageName && apk.versionName == release.version &&
        apk.code() > installed.code() && signers.isNotEmpty() && signers == installed.signers()
}

private suspend fun updateFile(context: Context, release: Release, download: Boolean): File? = cacheLock.withLock {
    require(newer(release.version, installedVersion(context)))
    val dir = File(context.cacheDir, "updates")
    val ready = File(dir, release.name)
    if (verified(context, release, ready)) return@withLock ready
    ready.delete()
    if (!download) return@withLock null

    dir.mkdirs()
    val partial = File.createTempFile("release-", ".apk", dir)
    try {
        val request = connection(release.url)
        try {
            request.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var count = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= release.size)
                        output.write(buffer, 0, n)
                    }
                }
            }
        } finally {
            request.disconnect()
        }
        require(verified(context, release, partial))
        currentCoroutineContext().ensureActive()
        if (!partial.renameTo(ready)) throw IOException("Could not save APK")
        ready
    } finally {
        partial.delete()
    }
}

@Composable
internal fun UpdateDialog(activity: MainActivity, close: () -> Unit) {
    val app = activity.applicationContext
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var fetchApk by rememberSaveable { mutableStateOf(false) }
    var release by rememberSaveable(stateSaver = releaseSaver) { mutableStateOf<Release?>(null) }
    var installed by remember { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("Checking for updates…") }
    var retry by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        busy = true
        retry = false
        ready = false
        try {
            installed = withContext(Dispatchers.IO) { installedVersion(app) }
            val restored = release?.takeIf { newer(it.version, installed) }
            if (restored == null) {
                release = null
                fetchApk = false
            }
            val update = restored ?: run {
                notes = ""
                val info = withContext(Dispatchers.IO) { latestRelease(installed) }
                notes = info.notes
                info.update
            }
            release = update
            if (update == null) {
                status = "Focus Lock is up to date."
                return@LaunchedEffect
            }
            val download = fetchApk
            status = if (download) "Downloading Focus Lock ${update.version}…" else "Checking the update…"
            ready = withContext(Dispatchers.IO) { updateFile(app, update, download) } != null
            fetchApk = false
            status = if (ready) "Focus Lock ${update.version} is ready to install."
                else "Focus Lock ${update.version} is available."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            status = if (release != null) "Couldn’t download or verify the update." else "Couldn’t check GitHub for updates."
            retry = true
        } finally {
            busy = false
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Returning from settings or restoring the activity never launches the installer.
        attempt++
    }

    fun install(update: Release) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                status = "Verifying the update…"
                val apk = withContext(Dispatchers.IO) { updateFile(app, update, download = false) }
                if (apk == null) {
                    ready = false
                    status = "Download the update again to continue."
                    return@launch
                }
                status = "Focus Lock ${update.version} is ready to install."
                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    !activity.packageManager.canRequestPackageInstalls()) return@launch
                val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", apk)
                activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                status = "Android couldn’t verify or open the installer."
            } finally {
                busy = false
            }
        }
    }

    FocusDialog("App updates", close) {
        val update = release
        UpdateSummary(installed, update?.version, status, notes)
        if (!busy) when {
            retry -> PrimaryButton("Try again", { attempt++ })
            ready && update != null -> {
                if (activity.packageManager.canRequestPackageInstalls()) {
                    PrimaryButton("Install", { install(update) })
                } else PrimaryButton("Allow installation", {
                    try {
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
                    } catch (failure: RuntimeException) {
                        status = "Open Android settings and allow Focus Lock to install apps."
                    }
                })
            }
            update != null -> PrimaryButton("Download", { fetchApk = true; attempt++ })
        }
    }
}

@Composable
internal fun ColumnScope.UpdateSummary(installed: String, available: String?, status: String, notes: String) {
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = dialogBodyHeight())
        .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (installed.isNotBlank()) Caption("Installed version  $installed")
        Text(status, style = MaterialTheme.typography.bodyLarge)
        if (notes.isNotBlank()) {
            InsetDivider()
            Text("What’s new in ${available ?: installed}", style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(notes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
