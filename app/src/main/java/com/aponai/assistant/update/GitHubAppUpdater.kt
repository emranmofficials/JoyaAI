package com.aponai.assistant.update

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.tools.ActivityLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val release: GitHubReleaseInfo?) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * GitHub Releases OTA updater & Android Package Installer (`FileProvider` + `Activity` launch):
 * - Uses GitHub REST API with automatic web-redirect fallback (`github.com/.../releases/latest`)
 *   so mobile carrier IP rate-limits (HTTP 403) never block updates.
 * - Verifies ZIP/APK magic header before invoking Android's Package Installer.
 */
class GitHubAppUpdater(context: Context) {

    private val appContext = context.applicationContext
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val noRedirectClient = httpClient.newBuilder()
        .followRedirects(false)
        .build()

    suspend fun checkLatestRelease(installedVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val apiFailureMessage: String? = try {
            val request = Request.Builder()
                .url(AppUpdaterPolicy.LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "JoyaAI-Android")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext UpdateCheckResult.UpToDate(null)
                }
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val release = AppUpdaterPolicy.parseGitHubReleaseJson(body)
                    if (release != null) {
                        return@withContext classifyRelease(release, installedVersion)
                    }
                }
                "GitHub HTTP ${resp.code}"
            }
        } catch (err: Throwable) {
            err.message ?: "API check error"
        }

        // Fallback to GitHub web redirect (never hits unauthenticated 60 req/hr API rate limits)
        val fallback = checkViaWebRedirect()
        if (fallback != null) {
            return@withContext classifyRelease(fallback, installedVersion)
        }
        UpdateCheckResult.Error(apiFailureMessage ?: "Unable to check GitHub releases")
    }

    private fun classifyRelease(release: GitHubReleaseInfo, installedVersion: String): UpdateCheckResult {
        return if (AppUpdaterPolicy.isNewerVersion(release.versionName, installedVersion)) {
            UpdateCheckResult.UpdateAvailable(release)
        } else {
            UpdateCheckResult.UpToDate(release)
        }
    }

    private fun checkViaWebRedirect(): GitHubReleaseInfo? = runCatching {
        val req = Request.Builder()
            .url(AppUpdaterPolicy.LATEST_RELEASE_WEB_URL)
            .header("User-Agent", "JoyaAI-Android")
            .build()
        noRedirectClient.newCall(req).execute().use { resp ->
            val location = resp.header("Location") ?: resp.request.url.toString()
            AppUpdaterPolicy.parseReleaseFromTagUrl(location)
        }
    }.getOrNull()

    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = release.apkDownloadUrl
                ?: error("No APK asset attached in release ${release.tagName}")
            if (!AppUpdaterPolicy.isTrustedDownloadUrl(downloadUrl)) {
                error("Untrusted download host rejected for safety")
            }

            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile) runCatching { old.delete() }
            }

            val safeFileName = (release.apkAssetName ?: "JoyaAI-${release.versionName}.apk")
                .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            val partFile = File(updatesDir, "$safeFileName.part")
            val finalFile = File(updatesDir, safeFileName)

            val request = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "JoyaAI-Android")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("APK download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: error("Empty download body")
                val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastEmitAtMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitAtMs >= 80L || (total > 0L && downloaded >= total)) {
                                lastEmitAtMs = now
                                withContext(Dispatchers.Main.immediate) {
                                    onProgress(downloaded, total)
                                }
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main.immediate) {
                    onProgress(downloaded, total)
                }
            }

            val magic = ByteArray(4)
            val bytesRead = FileInputStream(partFile).use { it.read(magic) }
            if (bytesRead < 4 || !AppUpdaterPolicy.isValidApkMagicHeader(magic)) {
                partFile.delete()
                error("Downloaded file is not a valid APK package")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            finalFile
        }
    }

    fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()
    }

    fun openInstallPermissionSettings(hostContext: Context? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            )
            if (hostContext is Activity) {
                runCatching { hostContext.startActivity(intent) }.onSuccess { return }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(intent) }
        }
    }

    fun launchApkInstaller(apkFile: File, hostContext: Context? = null): Result<Unit> = runCatching {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            error("APK file is missing or empty")
        }
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("APK", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (hostContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val launched = runCatching {
            if (hostContext is Activity) {
                hostContext.startActivity(viewIntent)
                true
            } else {
                ActivityLauncher.launch(appContext, viewIntent).isSuccess
            }
        }.getOrDefault(false)

        if (!launched) {
            @Suppress("DEPRECATION")
            val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                clipData = ClipData.newRawUri("APK", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                if (hostContext !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (hostContext is Activity) {
                hostContext.startActivity(installIntent)
            } else {
                ActivityLauncher.launch(appContext, installIntent).getOrThrow()
            }
        }
    }.onFailure { err ->
        AppLogger.w("Updater", "Installer launch failed: ${err.message}")
    }
}
