package dev.rushi.apkdownloadhelper.sources

import android.content.Context
import android.util.Log
import com.aurora.gplayapi.data.models.App
import com.aurora.gplayapi.data.models.AuthData
import com.aurora.gplayapi.data.models.PlayFile
import com.aurora.gplayapi.helpers.AppDetailsHelper
import com.aurora.gplayapi.helpers.PurchaseHelper
import dev.rushi.apkdownloadhelper.AURORA_AUTH_URL
import dev.rushi.apkdownloadhelper.TAG
import dev.rushi.apkdownloadhelper.download.normalizedHttpUrlOrNull
import dev.rushi.apkdownloadhelper.download.playStoreUrl
import dev.rushi.apkdownloadhelper.gson
import dev.rushi.apkdownloadhelper.play.NativeDeviceInfoProvider
import dev.rushi.apkdownloadhelper.play.PlayHttpClient
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus

private const val AURORA_SIGN_IN_ATTEMPTS = 2
private const val AURORA_SIGN_IN_RETRY_DELAY_MS = 1_500L

/** Aurora's token JSON as [AuthData], or null when the body holds no usable login. */
internal fun parseAuroraAuthData(json: String): AuthData? =
    gson.fromJson(json, AuthData::class.java)?.takeIf { !it.authToken.isNullOrBlank() }

/** What a failed Aurora sign-in says, given the last attempt's failure (e.g. "HTTP 500"). */
internal fun auroraSignInFailedMessage(lastFailure: String?): String =
    "Aurora sign-in failed" + (lastFailure?.let { " ($it)" } ?: "") +
        ". Aurora's Google Play login service did not answer, so Play was not searched. Try again later."

internal class AuroraParser(private val ctx: SourceParserContext) : ApkSourceParser {
    override val source: DownloadSource = DownloadSource.AURORA

    private val playHttpClient: PlayHttpClient
        get() = checkNotNull(ctx.playHttpClient) { "Play client unavailable." }

    private val appContext: Context
        get() = checkNotNull(ctx.appContext) { "App context unavailable." }

    private var playAuthData: AuthData? = null

    override suspend fun findCandidates(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate> = when (option) {
        CandidateOption.LATEST -> findAurora(request)
        CandidateOption.REQUESTED -> findAuroraRequested(request)
        CandidateOption.MANUAL -> emptyList()
    }

    private fun findAuroraRequested(request: HelperRequest): List<DownloadCandidate> {
        val targetCodes = request.requestedVersionCodes.ifEmpty {
            listOfNotNull(request.versionCode).toSet()
        }
        if (targetCodes.isEmpty()) return emptyList()

        // A failed sign-in is not "Play has no such build": let it surface as an error.
        val auth = playAuth()
        val app = runCatching {
            AppDetailsHelper(auth)
                .using(playHttpClient)
                .getAppByPackageName(request.packageName)
        }.getOrNull() ?: return emptyList()

        if (app.packageName != request.packageName) return emptyList()

        for (code in targetCodes) {
            val playFiles = runCatching {
                getPlayInstallFiles(app, code)
            }.getOrNull().orEmpty()

            if (playFiles.isEmpty()) continue

            val files = playFiles.mapIndexedNotNull { index, file ->
                val url = file.url.normalizedHttpUrlOrNull()
                if (url == null) {
                    Log.w(TAG, "Aurora returned invalid download URL for ${request.packageName}: ${file.url}")
                    return@mapIndexedNotNull null
                }
                CandidateDownloadFile(
                    url = url,
                    fileName = playFileName(file, index),
                    size = file.size
                )
            }

            if (files.size != playFiles.size || files.isEmpty()) continue

            val fileKind = if (files.size > 1) "apks" else "apk"
            if (!request.acceptsFormat(fileKind)) continue

            // AppDetailsHelper describes the latest release. A historical build
            // must not borrow its name; the APK metadata fills it in later.
            val versionName = request.requestedVersionName
                ?: app.versionName.takeIf { code == app.versionCode }
            return listOf(
                DownloadCandidate(
                    source = DownloadSource.AURORA,
                    name = app.displayName.ifBlank { request.appName },
                    packageName = app.packageName,
                    versionName = versionName,
                    versionCode = code,
                    url = playStoreUrl(app.packageName),
                    fileKind = fileKind,
                    option = CandidateOption.REQUESTED,
                    directDownload = true,
                    versionStatus = VersionStatus.REQUESTED,
                    formatMatches = true,
                    files = files
                )
            )
        }
        return emptyList()
    }

    private fun findAurora(request: HelperRequest): List<DownloadCandidate> {
        val auth = playAuth()
        val app = AppDetailsHelper(auth)
            .using(playHttpClient)
            .getAppByPackageName(request.packageName)

        if (app.packageName != request.packageName || app.versionCode <= 0L) return emptyList()

        val playFiles = getPlayInstallFiles(app)
        val files = playFiles
            .mapIndexedNotNull { index, file ->
                val url = file.url.normalizedHttpUrlOrNull()
                if (url == null) {
                    Log.w(TAG, "Aurora returned invalid download URL for ${request.packageName}: ${file.url}")
                    return@mapIndexedNotNull null
                }
                CandidateDownloadFile(
                    url = url,
                    fileName = playFileName(file, index),
                    size = file.size
                )
            }

        if (files.size != playFiles.size) return emptyList()
        if (files.isEmpty()) return emptyList()

        val fileKind = if (files.size > 1) "apks" else "apk"
        return listOf(
            DownloadCandidate(
                source = DownloadSource.AURORA,
                name = app.displayName.ifBlank { request.appName },
                packageName = app.packageName,
                versionName = app.versionName,
                versionCode = app.versionCode,
                url = playStoreUrl(app.packageName),
                fileKind = fileKind,
                option = CandidateOption.LATEST,
                directDownload = true,
                versionStatus = VersionStatus.LATEST,
                formatMatches = request.acceptsFormat(fileKind),
                files = files
            )
        )
    }

    private fun playAuth(): AuthData {
        playAuthData?.let { return it }

        val properties = NativeDeviceInfoProvider(appContext).getNativeDeviceProperties()
        val body = gson.toJson(properties).toByteArray()
        // Aurora's token service fails now and then (HTTP 500); one retry rides that out.
        var lastFailure: String? = null
        var lastError: Throwable? = null
        repeat(AURORA_SIGN_IN_ATTEMPTS) { attempt ->
            if (attempt > 0) Thread.sleep(AURORA_SIGN_IN_RETRY_DELAY_MS)
            val result = runCatching { playHttpClient.postAuth(AURORA_AUTH_URL, body) }
            val response = result.getOrNull()
            if (response != null && response.isSuccessful) {
                // A 200 with an empty or broken body is a failed sign-in too: retry it, and
                // never cache it.
                val decoded = runCatching { parseAuroraAuthData(String(response.responseBytes)) }
                decoded.getOrNull()?.let { auth ->
                    playAuthData = auth
                    return auth
                }
                lastError = decoded.exceptionOrNull()
                lastFailure = "unreadable sign-in response"
            } else {
                lastError = result.exceptionOrNull()
                lastFailure = response?.let { "HTTP ${it.code}" } ?: lastError?.message ?: "no response"
            }
            Log.w(TAG, "Aurora sign-in attempt ${attempt + 1} failed: $lastFailure", lastError)
        }
        throw SourceSignInException(auroraSignInFailedMessage(lastFailure), lastError)
    }

    private fun getPlayInstallFiles(app: App, versionCode: Long = app.versionCode): List<PlayFile> =
        PurchaseHelper(playAuth())
            .using(playHttpClient)
            .purchase(app.packageName, versionCode, app.offerType)
            .filter { it.type == PlayFile.Type.BASE || it.type == PlayFile.Type.SPLIT }

    private fun playFileName(file: PlayFile, index: Int): String =
        when (file.type) {
            PlayFile.Type.BASE -> "base.apk"
            PlayFile.Type.SPLIT -> "split_$index.apk"
            else -> "file_$index.apk"
        }
}

