package com.grmanager.update

import com.grmanager.BuildConfig
import com.grmanager.diagnostics.SessionLogBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ReleaseCheckResult(
    val latestTag: String,
    val htmlUrl: String,
    val isUpdateAvailable: Boolean
)

object GitHubUpdater {
    private const val RELEASES_URL =
        "https://api.github.com/repos/NewtonH725/GR-Manager/releases/latest"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun checkLatestRelease(): Result<ReleaseCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(RELEASES_URL)
                .header("Accept", "application/vnd.github+json")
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
            val cleanLatest = tag.removePrefix("v")
            val isNewer = cleanLatest != BuildConfig.VERSION_NAME
            ReleaseCheckResult(tag, url, isNewer)
        }.onFailure {
            SessionLogBuffer.warn("UPDATE", "Release check failed: ${it.message}")
        }
    }
}
