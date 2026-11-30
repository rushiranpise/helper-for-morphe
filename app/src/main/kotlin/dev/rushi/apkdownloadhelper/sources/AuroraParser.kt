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
import dev.rushi.apkdownloadhelper.play.PlayHttpClient
import dev.rushi.apkdownloadhelper.play.PlayProfileKind
import dev.rushi.apkdownloadhelper.play.fallbackPlayProfileKind
import dev.rushi.apkdownloadhelper.play.playProfileKind
import dev.rushi.apkdownloadhelper.play.playDeviceProperties
import dev.rushi.apkdownloadhelper.play.playProfileDescription
import dev.rushi.apkdownloadhelper.storage.AppLog
import dev.rushi.apkdownloadhelper.storage.LogLevel
import dev.rushi.apkdownloadhelper.play.playProfileKey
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

    // Play decides what to serve from the device profile sent at login, so a phone login
    // and a TV login cannot be shared: one anonymous login per profile.
    private val playAuthData = java.util.concurrent.ConcurrentHashMap<String, AuthData>()

    override suspend fun findCandidates(
        request: HelperRequest,
        option: CandidateOption
    ): List<DownloadCandidate> = when (option) {
        CandidateOption.LATEST -> withProfileFallback(request) { kind -> findAurora(request, kind) }
        CandidateOption.REQUESTED -> withProfileFallback(request) { kind -> findAuroraRequested(request, kind) }
        CandidateOption.MANUAL -> emptyList()
    }

    /**
     * Runs [lookup] with the request's own Play profile and, when that finds nothing and the
     * profile has a fallback ([fallbackPlayProfileKind]), once more with the fallback. A TV
     * build asked for on a TV is asked for as that TV first, then as the shipped Google TV
     * Streamer: some apps are only listed for approved TV models. Every other request runs
     * once, as before.
     */
    private fun withProfileFallback(
        request: HelperRequest,
        lookup: (PlayProfileKind) -> List<DownloadCandidate>
    ): List<DownloadCandidate> {
        val primary = playProfileKind(request)
        val fallback = fallbackPlayProfileKind(primary) ?: return lookup(primary)
        val first = runCatching { lookup(primary) }
        first.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        AppLog.record(
            LogLevel.Info,
            "Aurora: Google Play has nothing for this device's own profile" +
                (first.exceptionOrNull()?.message?.let { " ($it)" } ?: "") +
                "; trying the shipped ${request.formFactor?.label ?: "device"} profile."
        )
        return lookup(fallback)
    }

    private fun findAuroraRequested(request: HelperRequest, kind: PlayProfileKind): List<DownloadCandidate> {
        val targetCodes = request.requestedVersionCodes.ifEmpty {
            listOfNotNull(request.versionCode).toSet()
        }
        if (targetCodes.isEmpty()) return emptyList()

        // A failed sign-in is not "Play has no such build": let it surface as an error.
        val auth = playAuth(request, kind) ?: return emptyList()
        val app = runCatching {
            AppDetailsHelper(auth)
                .using(playHttpClient)
                .getAppByPackageName(request.packageName)
        }.getOrNull() ?: return emptyList()

        if (app.packageName != request.packageName) return emptyList()

        for (code in targetCodes) {
            val playFiles = runCatching {
                getPlayInstallFiles(auth, app, code)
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

    private fun findAurora(request: HelperRequest, kind: PlayProfileKind): List<DownloadCandidate> {
        val auth = playAuth(request, kind) ?: return emptyList()
        val app = AppDetailsHelper(auth)
            .using(playHttpClient)
            .getAppByPackageName(request.packageName)

        if (app.packageName != request.packageName || app.versionCode <= 0L) return emptyList()

        val playFiles = getPlayInstallFiles(auth, app)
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

    /**
     * The anonymous login for the device profile [request] calls for, or null when Play
     * is not asked for this request (a watch or car build from another kind of device).
     * A request without a form factor, or for a phone build, uses this device's own
     * profile exactly as before.
     */
    private fun playAuth(request: HelperRequest, kind: PlayProfileKind = playProfileKind(request)): AuthData? {
        val key = playProfileKey(request, kind) ?: run {
            Log.i(TAG, "Aurora: no Play device profile for a ${request.formFactor?.label} build from this device")
            return null
        }
        playAuthData[key]?.let { return it }

        val properties = checkNotNull(playDeviceProperties(appContext, request, kind)) { "No Play device profile." }
        // Says which device Play is told about, so a report shows whether a TV, watch or
        // car build was asked for as this device or as a shipped profile.
        AppLog.record(LogLevel.Info, "Aurora: signing in to Google Play as ${playProfileDescription(properties)} [$key].")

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
                    playAuthData[key] = auth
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

    private fun getPlayInstallFiles(auth: AuthData, app: App, versionCode: Long = app.versionCode): List<PlayFile> =
        PurchaseHelper(auth)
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

