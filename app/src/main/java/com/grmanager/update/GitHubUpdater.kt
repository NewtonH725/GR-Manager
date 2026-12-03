package com.grmanager.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.grmanager.BuildConfig
import com.grmanager.diagnostics.SessionLogBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseNotes: String,
        val apkUrl: String,
        val assetSizeBytes: Long,
        val htmlUrl: String
    ) : UpdateState

    data class Downloading(
        val latestVersion: String,
        val bytesRead: Long,
        val totalBytes: Long,
        val progress: Float?
    ) : UpdateState

    data class ReadyToInstall(
        val latestVersion: String,
        val apkFile: File
    ) : UpdateState

    data class Error(
        val message: String,
        val retryableUpdate: UpdateAvailable? = null
    ) : UpdateState
}

data class ReleaseCheckResult(
    val latestTag: String,
    val htmlUrl: String,
    val isUpdateAvailable: Boolean
)

object GitHubUpdater {
    private const val RELEASES_URL =
        "https://api.github.com/repos/NewtonH725/GR-Manager/releases/latest"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Dedicated OkHttpClient on default Internet network (never bound to camera Wi-Fi)
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var downloadJob: Job? = null
    private var activeCall: Call? = null
    private var hasCheckedOnStartup = false

    fun checkOnStartupOnce() {
        if (hasCheckedOnStartup) return
        hasCheckedOnStartup = true
        scope.launch { checkForUpdates(isManual = false) }
    }

    suspend fun checkForUpdates(isManual: Boolean = false) {
        if (isManual) _state.value = UpdateState.Checking
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(RELEASES_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "GR-Manager")
                    .get()
                    .build()

                val body = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("GitHub API HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }

                val obj = json.parseToJsonElement(body).jsonObject
                val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
                val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull
                    ?: "https://github.com/NewtonH725/GR-Manager/releases"
                val notes = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()

                val assets = obj["assets"]?.jsonArray
                val apkAsset = assets?.firstOrNull { el ->
                    val name = el.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    name.endsWith(".apk", ignoreCase = true)
                }?.jsonObject

                val apkUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
                val assetSize = apkAsset?.get("size")?.jsonPrimitive?.longOrNull ?: -1L
                val cleanLatest = tag.removePrefix("v").trim()

                if (isNewerVersion(cleanLatest, BuildConfig.VERSION_NAME) && !apkUrl.isNullOrBlank()) {
                    SessionLogBuffer.info("UPDATE", "Update available: v$cleanLatest (current v${BuildConfig.VERSION_NAME})")
                    _state.value = UpdateState.UpdateAvailable(
                        currentVersion = BuildConfig.VERSION_NAME,
                        latestVersion = cleanLatest,
                        releaseNotes = notes,
                        apkUrl = apkUrl,
                        assetSizeBytes = assetSize,
                        htmlUrl = htmlUrl
                    )
                } else {
                    SessionLogBuffer.info("UPDATE", "App is up to date (v${BuildConfig.VERSION_NAME})")
                    _state.value = UpdateState.Idle
                }
            }.onFailure { t ->
                SessionLogBuffer.warn("UPDATE", "Release check failed: ${t.message}")
                if (isManual) {
                    _state.value = UpdateState.Error("Controllo aggiornamenti fallito: ${t.message}")
                } else {
                    _state.value = UpdateState.Idle
                }
            }
        }
    }

    fun startDownload(context: Context, update: UpdateState.UpdateAvailable) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }

            val partFile = File(updatesDir, "GR-Manager-${update.latestVersion}.apk.part")
            val finalFile = File(updatesDir, "GR-Manager-${update.latestVersion}.apk")

            _state.value = UpdateState.Downloading(update.latestVersion, 0L, update.assetSizeBytes, null)
            SessionLogBuffer.info("UPDATE", "Downloading ${update.apkUrl}")

            try {
                val req = Request.Builder()
                    .url(update.apkUrl)
                    .header("User-Agent", "GR-Manager")
                    .get()
                    .build()
                val call = downloadClient.newCall(req)
                activeCall = call

                call.execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("Download HTTP ${resp.code}")
                    val body = resp.body ?: throw IllegalStateException("Empty download body")
                    val total = body.contentLength().let { if (it > 0L) it else update.assetSizeBytes }
                    val buffer = ByteArray(32 * 1024)
                    var bytesRead = 0L
                    var lastEmitMs = 0L

                    FileOutputStream(partFile).use { out ->
                        body.byteStream().use { input ->
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                bytesRead += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 90L) {
                                    lastEmitMs = now
                                    val prog = if (total > 0L) (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                                    _state.value = UpdateState.Downloading(update.latestVersion, bytesRead, total, prog)
                                }
                            }
                        }
                    }

                    if (!isActive) {
                        partFile.delete()
                        _state.value = UpdateState.Idle
                        return@launch
                    }

                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    SessionLogBuffer.info("UPDATE", "Download complete: ${finalFile.name}")
                    _state.value = UpdateState.ReadyToInstall(update.latestVersion, finalFile)
                }
            } catch (t: Throwable) {
                partFile.delete()
                if (isActive) {
                    SessionLogBuffer.error("UPDATE", "Download failed", t)
                    _state.value = UpdateState.Error("Download fallito: ${t.message}", retryableUpdate = update)
                } else {
                    _state.value = UpdateState.Idle
                }
            } finally {
                activeCall = null
            }
        }
    }

    fun cancelDownload() {
        activeCall?.cancel()
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateState.Idle
    }

    fun dismiss() {
        _state.value = UpdateState.Idle
    }

    fun installApk(context: Context, apkFile: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    suspend fun checkLatestRelease(): Result<ReleaseCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(RELEASES_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "GR-Manager")
                .get()
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("GitHub API HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
            val obj = json.parseToJsonElement(body).jsonObject
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: "v${BuildConfig.VERSION_NAME}"
            val url = obj["html_url"]?.jsonPrimitive?.contentOrNull
                ?: "https://github.com/NewtonH725/GR-Manager/releases"
            val cleanLatest = tag.removePrefix("v").trim()
            ReleaseCheckResult(tag, url, isNewerVersion(cleanLatest, BuildConfig.VERSION_NAME))
        }
    }

    fun isNewerVersion(candidate: String, current: String): Boolean {
        val candParts = parseSemVer(candidate) ?: return false
        val currParts = parseSemVer(current) ?: return false
        for (i in 0..2) {
            if (candParts[i] > currParts[i]) return true
            if (candParts[i] < currParts[i]) return false
        }
        return false
    }

    private fun parseSemVer(raw: String): IntArray? {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val parts = clean.split('.')
        if (parts.size != 3) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return intArrayOf(nums[0], nums[1], nums[2])
    }
}
