package com.beatly.app

import android.app.PendingIntent
import android.app.job.*
import android.media.AudioManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.*
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val REPO = "JohanCarrion1/Mellow_11"
private const val HOUR = 3600000L
private val http by lazy { OkHttpClient.Builder().callTimeout(3, TimeUnit.MINUTES).followSslRedirects(false).build() }
private val installLock = Mutex()
private val pending = MutableStateFlow<Intent?>(null)
private val status = MutableStateFlow("")
private data class Release(val code: Int, val name: String, val digest: String, val size: Long)

private fun latest(): Release? {
    val request = Request.Builder().url("https://api.github.com/repos/$REPO/releases?per_page=20").build()
    val releases = http.newCall(request).execute().use { response ->
        check(response.isSuccessful)
        JSONArray(response.body!!.string())
    }
    return (0 until releases.length()).mapNotNull { index ->
        val release = releases.getJSONObject(index)
        val tag = release.optString("tag_name")
        if (release.optBoolean("draft") || !Regex("""v\d+\.\d+\.\d+""").matches(tag)) return@mapNotNull null
        val name = tag.drop(1)
        val assets = release.getJSONArray("assets")
        val files = (0 until assets.length()).map { assets.getJSONObject(it) }
        val code = files.firstNotNullOfOrNull {
            Regex("""android-(\d+)\.properties""").matchEntire(it.optString("name"))?.groupValues?.get(1)?.toIntOrNull()
        } ?: return@mapNotNull null
        val apk = files.singleOrNull { it.optString("name") == "Mellow-$name.apk" } ?: return@mapNotNull null
        val digest = apk.optString("digest")
        val size = apk.optLong("size")
        if (code <= BuildConfig.VERSION_CODE || !digest.matches(Regex("sha256:[0-9a-f]{64}")) || size !in 1..150000000L)
            return@mapNotNull null
        Release(code, name, digest.removePrefix("sha256:"), size)
    }.maxByOrNull { it.code }
}

@Suppress("DEPRECATION")
private fun Context.fetch(release: Release): File {
    val file = File.createTempFile("mellow-", ".apk", cacheDir)
    try {
    val sha = MessageDigest.getInstance("SHA-256")
    val request = Request.Builder().url("https://github.com/$REPO/releases/download/v${release.name}/Mellow-${release.name}.apk").build()
    http.newCall(request).execute().use { response ->
        check(response.isSuccessful)
        val input = response.body!!.byteStream()
        file.outputStream().use { out ->
            var size = 0L
            val bytes = ByteArray(65536)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                size += n
                check(size <= release.size)
                out.write(bytes, 0, n)
                sha.update(bytes, 0, n)
            }
            check(size == release.size)
        }
    }
    check(sha.digest().joinToString("") { "%02x".format(it) } == release.digest)
    val apk = checkNotNull(packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES))
    val installed = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
    check(apk.packageName == packageName && apk.versionCode == release.code && apk.versionName == release.name)
    check(!apk.signatures.isNullOrEmpty() && apk.signatures.contentEquals(installed.signatures))
    return file
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

private fun Context.install(file: File) {
    val installer = packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(packageName)
    if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    val id = installer.createSession(params)
    try {
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val result = PendingIntent.getBroadcast(this, id, Intent(this, UpdateResult::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            session.commit(result.intentSender)
        }
    } catch (e: Exception) {
        installer.abandonSession(id)
        throw e
    }
}

class UpdateResult : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> pending.value = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            PackageInstaller.STATUS_SUCCESS -> status.value = ""
            else -> status.value = "Android no completó la actualización."
        }
    }
}

@Composable
internal fun ReleaseUpdates(playing: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val busy by rememberUpdatedState(playing)
    val confirmation by pending.collectAsState()
    val message by status.collectAsState()
    var permission by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("updates", Context.MODE_PRIVATE) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = System.currentTimeMillis()
                if (now - prefs.getLong("last", 0) >= 6 * HOUR && pending.value == null) {
                    try {
                        val release = withContext(Dispatchers.IO) { latest() }
                        if (release == null) prefs.edit().putLong("last", now).apply()
                        else if (!context.packageManager.canRequestPackageInstalls()) {
                            if (now - prefs.getLong("prompt", 0) >= 24 * HOUR) {
                                prefs.edit().putLong("prompt", now).apply()
                                permission = true
                            }
                        } else if (context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false) {
                            context.applyUpdate(release) { busy }
                        }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { android.util.Log.w("Mellow", "Actualización pendiente. Se reintentará.") }

                }
                delay(15 * 60000L)
            }
        }
    }
    fun dismiss() { pending.value = null; permission = false; status.value = "" }
    if (!playing && (permission || confirmation != null || message.isNotEmpty())) {
        AlertDialog(onDismissRequest = ::dismiss, title = { Text("Actualizar Mellow") },
            text = { Text(when {
                permission -> "Hay una versión nueva. Autoriza a Mellow a instalar actualizaciones desde GitHub por Wi-Fi."
                confirmation != null -> "Android necesita tu confirmación para instalar la nueva versión."
                else -> message
            }) },
            confirmButton = { TextButton({
                val action = if (permission) Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")) else confirmation
                dismiss()
                if (action != null) runCatching { context.startActivity(action) }.onFailure { status.value = "No se pudo abrir el instalador." }
            }) { Text(if (permission) "Autorizar" else if (confirmation != null) "Instalar" else "Cerrar") } },
            dismissButton = { TextButton(::dismiss) { Text("Más tarde") } })
    }
}

private suspend fun Context.applyUpdate(release: Release, playing: () -> Boolean) = installLock.withLock {
    val prefs = getSharedPreferences("updates", Context.MODE_PRIVATE)
    if (pending.value != null || System.currentTimeMillis() - prefs.getLong("last", 0) < 6 * HOUR) return@withLock
    withContext(Dispatchers.IO) {
        val file = fetch(release)
        try {
            while (playing()) delay(5000)
            ensureActive()
            install(file)
            prefs.edit().putLong("last", System.currentTimeMillis()).apply()
        } finally { file.delete() }
    }
}

internal fun scheduleUpdates(context: Context) {
    val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
    if (scheduler.getPendingJob(9059) == null) {
        scheduler.schedule(JobInfo.Builder(9059, ComponentName(context, UpdateJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPeriodic(6 * HOUR).setPersisted(true).build())
    }
}

class UpdateJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!packageManager.canRequestPackageInstalls()) return false
        val audio = getSystemService(AudioManager::class.java)
        work = CoroutineScope(Dispatchers.IO).launch {
            try {
                if (audio?.isMusicActive == false) latest()?.let { applyUpdate(it) { audio.isMusicActive } }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { android.util.Log.w("Mellow", "No se pudo actualizar en segundo plano") }
            if (isActive) jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
