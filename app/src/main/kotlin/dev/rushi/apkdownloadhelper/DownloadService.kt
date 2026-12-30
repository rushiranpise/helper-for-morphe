package dev.rushi.apkdownloadhelper

import android.app.Notification
import android.view.View
import android.widget.RemoteViews
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import dev.rushi.apkdownloadhelper.DownloadJobManager.start
import dev.rushi.apkdownloadhelper.download.AdGuardDns
import dev.rushi.apkdownloadhelper.download.ApkDownloader
import dev.rushi.apkdownloadhelper.download.SessionCookies
import dev.rushi.apkdownloadhelper.download.VirusTotalScanner
import dev.rushi.apkdownloadhelper.download.compareVersionNames
import dev.rushi.apkdownloadhelper.download.downloadFailureMessage
import dev.rushi.apkdownloadhelper.download.httpLoggingInterceptor
import dev.rushi.apkdownloadhelper.download.normalizedArchiveExtension
import dev.rushi.apkdownloadhelper.download.packageSplitArchive
import dev.rushi.apkdownloadhelper.download.readDownloadedApkMetadata
import dev.rushi.apkdownloadhelper.download.readSupportedFormFactors
import dev.rushi.apkdownloadhelper.download.sanitizeFileName
import dev.rushi.apkdownloadhelper.download.versionNameEquals
import dev.rushi.apkdownloadhelper.download.withManualModeHint
import dev.rushi.apkdownloadhelper.storage.AppLog
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryStore
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.LogLevel
import dev.rushi.apkdownloadhelper.storage.PREFS_NAME
import dev.rushi.apkdownloadhelper.storage.ScanVerdict
import dev.rushi.apkdownloadhelper.storage.VirusTotalScanMode
import dev.rushi.apkdownloadhelper.storage.cacheHandoff
import dev.rushi.apkdownloadhelper.storage.DOWNLOADS_FOLDER_NAME
import dev.rushi.apkdownloadhelper.storage.downloadsCopyRelativePath
import dev.rushi.apkdownloadhelper.storage.fileMissesFormFactorOf
import dev.rushi.apkdownloadhelper.storage.prepareDownloadHandoff
import dev.rushi.apkdownloadhelper.storage.recordHandOff
import dev.rushi.apkdownloadhelper.storage.restoreAndPersistRateLimiter
import dev.rushi.apkdownloadhelper.storage.scheduleHandoffCleanup
import dev.rushi.apkdownloadhelper.storage.temporaryDownloadsDir
import dev.rushi.apkdownloadhelper.sources.ARCH_RANK_MISMATCH
import dev.rushi.apkdownloadhelper.sources.archMatchRank
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.screen.helper.inspectArchiveFile
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadHelperContract
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.isNonMobileRequest
import dev.rushi.apkdownloadhelper.ui.model.pendingFormFactor
import dev.rushi.apkdownloadhelper.ui.model.targetsOtherDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

internal const val ACTION_START_DOWNLOAD = "dev.rushi.apkdownloadhelper.action.START_DOWNLOAD"
internal const val ACTION_CANCEL_DOWNLOAD = "dev.rushi.apkdownloadhelper.action.CANCEL_DOWNLOAD"
/** Optional with [ACTION_CANCEL_DOWNLOAD]: cancel only the download with this epoch. */
internal const val EXTRA_CANCEL_EPOCH = "dev.rushi.apkdownloadhelper.extra.CANCEL_EPOCH"
internal const val ACTION_RETRY_DOWNLOAD = "dev.rushi.apkdownloadhelper.action.RETRY_DOWNLOAD"
internal const val ACTION_PAUSE_DOWNLOAD = "dev.rushi.apkdownloadhelper.action.PAUSE_DOWNLOAD"
internal const val ACTION_RESUME_DOWNLOAD = "dev.rushi.apkdownloadhelper.action.RESUME_DOWNLOAD"
internal const val ACTION_SCAN_PROCEED = "dev.rushi.apkdownloadhelper.action.SCAN_PROCEED"
internal const val ACTION_SCAN_CANCEL = "dev.rushi.apkdownloadhelper.action.SCAN_CANCEL"
internal const val ACTION_SCAN_SKIP = "dev.rushi.apkdownloadhelper.action.SCAN_SKIP"
internal const val ACTION_SCAN_RESCAN = "dev.rushi.apkdownloadhelper.action.SCAN_RESCAN"
internal const val ACTION_ACCEPT_MISMATCH = "dev.rushi.apkdownloadhelper.action.ACCEPT_MISMATCH"

private const val CHANNEL_PROGRESS = "download_progress"
private const val CHANNEL_DONE = "download_done"
private const val NOTIFICATION_ID_PROGRESS = 1001
internal const val NOTIFICATION_ID_DONE = 1002
internal const val TEMP_CLEANUP_DELAY_MS = 10 * 60 * 1000L
private const val PREFS_PENDING = "pending_download_result"


internal data class PendingDownload(
    val request: HelperRequest,
    val candidate: DownloadCandidate,
    val settings: HelperSettings
)

internal data class PendingDownloadResult(
    val uri: String,
    val fileName: String,
    val packageName: String,
    val versionName: String?,
    val sourceName: String,
    val requestPackage: String,
    val callerPackage: String,
    /**
     * The request's TV / Wear OS / car form factor ("tv", ...). Null for phone requests
     * and for results saved before form factors existed, which were all phone results.
     */
    val formFactor: String? = null,
    /**
     * True when the file's manifest showed it is not for [formFactor]'s device type. It is
     * still handed to the request it was downloaded for (with the validation warning), but
     * never reused for a later one.
     */
    val formFactorMismatch: Boolean = false
)

/**
 * In-memory state shared between [DownloadService] and [MainActivity] so the
 * activity can keep its UI in sync with a download that survives the activity
 * being stopped or destroyed. Completed results are also persisted to
 * SharedPreferences so a re-created activity can hand the file to the caller.
 */
internal object DownloadJobManager {
    data class DownloadJob(
        val request: HelperRequest,
        val candidate: DownloadCandidate,
        val settings: HelperSettings,
        val requestIntentExtras: Bundle? = null,
        val epoch: Long = 0,
        // Only Fast Mode asks the user about a version-code mismatch; manual
        // downloads deliver the file as before the check existed.
        val fastMode: Boolean = false,
        val callerTaskId: Int = -1
    )

    sealed interface Event {
        data class Progress(
            val candidate: DownloadCandidate,
            val percent: Int,
            val speedBytesPerSec: Double = 0.0,
            val etaMs: Long? = null,
            val connections: Int = 1,
            val paused: Boolean = false,
            val downloadedBytes: Long = 0L,
            val totalBytes: Long = 0L
        ) : Event
        data class Completed(val result: PendingDownloadResult, val epoch: Long = 0) : Event
        data class Paused(
            val candidate: DownloadCandidate,
            val paused: Boolean,
            val epoch: Long = 0
        ) : Event
        data class Failed(
            val candidate: DownloadCandidate,
            val message: String,
            val epoch: Long = 0
        ) : Event
        data class Cancelled(
            val candidate: DownloadCandidate,
            val epoch: Long = 0
        ) : Event
        // The downloaded file is valid except for its version code (which the
        // parser could not know up front). The file is kept so the UI can ask
        // whether to use it anyway.
        data class ValidationMismatch(
            val candidate: DownloadCandidate,
            val file: File,
            val foundVersionCode: Long?,
            val foundVersionName: String? = null,
            val epoch: Long = 0
        ) : Event
        /** Short-lived status shown after download hits 100 % but before completion. */
        data class PostDownloadStatus(
            val candidate: DownloadCandidate,
            val status: String
        ) : Event
        /** VirusTotal scan is in progress. [percent] is 0..100, null when unknown. */
        data class Scanning(
            val candidate: DownloadCandidate,
            /** Human status, e.g. "Extracting 2 of 4…" or "Checking VirusTotal…". */
            val status: String,
            val percent: Int? = null,
            /** Estimated ms until the scan finishes, when knowable (null otherwise). */
            val etaMs: Long? = null,
            /** True once the downloaded file's bytes matched the source-published SHA-256. */
            val shaVerified: Boolean = false
        ) : Event
        /** VirusTotal scan completed with results. */
        data class ScanComplete(
            val candidate: DownloadCandidate,
            val result: VirusTotalScanner.ScanResult,
            /** True if the downloaded file's bytes matched the source-published SHA-256. */
            val shaVerified: Boolean = false
        ) : Event
        /** The download finished and the UI must ask whether to scan (ASK mode). */
        data class ScanAsk(val candidate: DownloadCandidate) : Event
    }

    /**
     * A downloaded file paused for a user decision about VirusTotal scanning.
     * [PendingScan.Ask] = the download finished and the UI is asking
     * "scan or skip?" (Scan mode ASK). [PendingScan.Decided] = a scan has run
     * and the UI is showing the result, asking "proceed or cancel?".
     */
    sealed interface PendingScan {
        data class Ask(val file: File) : PendingScan
        data class Decided(val file: File) : PendingScan
    }

    @Volatile
    var pendingScan: PendingScan? = null
        private set

    fun setPendingScan(pending: PendingScan?) {
        this.pendingScan = pending
    }

    @Volatile
    var activeJob: DownloadJob? = null
        private set

    /** Manual entry whose staged file is being written right now, if any. */
    @Volatile
    var activeDownloadManualEntryId: String? = null
        private set

    @Volatile
    private var activeTransferEpoch: Long = 0L

    @Synchronized
    fun setActiveTransfer(epoch: Long, manualEntryId: String?) {
        activeTransferEpoch = epoch
        activeDownloadManualEntryId = manualEntryId
    }

    @Synchronized
    fun clearActiveTransfer(epoch: Long) {
        if (activeTransferEpoch == epoch) {
            activeDownloadManualEntryId = null
        }
    }

    @Synchronized
    fun clearActiveTransfer() {
        activeDownloadManualEntryId = null
    }

    /**
     * Monotonic session counter, bumped on every [start]. A completion event
     * only belongs to the request session that started it, so a replayed event
     * from an earlier session (e.g. after activity recreation) can never hand
     * an old file to a new request  even when package and version coincide
     * with the new request's pin.
     */
    /** Task id of the helper screen while it is alive; -1 once it is gone. */
    @Volatile
    var liveHelperTaskId: Int = -1

    var currentEpoch: Long = 0
        private set

    private val _events = MutableStateFlow<Event?>(null)
    val events: StateFlow<Event?> = _events.asStateFlow()

    private val _pendingMismatch = MutableStateFlow<Event.ValidationMismatch?>(null)
    val pendingMismatch: StateFlow<Event.ValidationMismatch?> = _pendingMismatch.asStateFlow()

    fun setPendingMismatch(mismatch: Event.ValidationMismatch?) {
        _pendingMismatch.value = mismatch
    }

    fun clearPendingMismatch(deleteFile: Boolean = false) {
        val current = _pendingMismatch.value
        _pendingMismatch.value = null
        if (deleteFile && current != null) {
            runCatching { current.file.delete() }
        }
    }

    fun start(job: DownloadJob) {
        currentEpoch++
        activeJob = job.copy(epoch = currentEpoch)
        _events.value = null
        clearPendingMismatch(deleteFile = true)
    }

    fun clearEvent() {
        _events.value = null
    }

    fun emit(event: Event) {
        _events.value = event
        val clearingEpoch = when (event) {
            is Event.Completed -> event.epoch
            is Event.Cancelled -> event.epoch
            else -> null
        }
        if (clearingEpoch != null) {
            val active = activeJob
            // A stale cancellation from a job that was replaced must not clear
            // the job that is now running.
            if (active == null || clearingEpoch == 0L || active.epoch == clearingEpoch) {
                activeJob = null
            }
        }
    }

    fun readPendingResult(context: Context): PendingDownloadResult? {
        val prefs = context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE)
        val uri = prefs.getString("uri", null) ?: return null
        return PendingDownloadResult(
            uri = uri,
            fileName = prefs.getString("file_name", "download") ?: "download",
            packageName = prefs.getString("package_name", "") ?: "",
            versionName = prefs.getString("version_name", null),
            sourceName = prefs.getString("source_name", "") ?: "",
            requestPackage = prefs.getString("request_package", "") ?: "",
            callerPackage = prefs.getString("caller_package", "") ?: "",
            formFactor = prefs.getString("form_factor", null),
            formFactorMismatch = prefs.getBoolean("form_factor_mismatch", false)
        )
    }

    fun persistPendingResult(result: PendingDownloadResult, context: Context) {
        context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE)
            .edit()
            .putString("uri", result.uri)
            .putString("file_name", result.fileName)
            .putString("package_name", result.packageName)
            .putString("version_name", result.versionName)
            .putString("source_name", result.sourceName)
            .putString("request_package", result.requestPackage)
            .putString("caller_package", result.callerPackage)
            .putString("form_factor", result.formFactor)
            .putBoolean("form_factor_mismatch", result.formFactorMismatch)
            .apply()
    }

    fun clearPendingResult(context: Context) {
        context.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

internal class DownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null
    // Verdict of the last scan, carried from scanAndHandoff into handleSuccess
    // so the hand-off gets recorded with its VirusTotal outcome.
    private var lastScanVerdict: ScanVerdict? = null
    // Set while a VirusTotal scan is running so the user can abort just the scan
    // and hand the already-downloaded file off to Morphe without a verdict.
    // [skipScanRequested] is flipped by ACTION_SCAN_SKIP; the scanner aborts via
    // its checkCancelled lambda, and the CancellationException handler checks it
    // to route to a hand-off instead of a plain cancel.
    @Volatile private var skipScanRequested = false
    @Volatile private var skipScanFile: File? = null
    // True when the downloaded file's bytes matched the SHA-256 the source
    // published for it (APKMirror single APK, Uptodown). Surfaced in the
    // download status so the user sees integrity was verified, since the check
    // is otherwise silent on success.
    @Volatile private var lastShaVerified = false
    // True once the user cancels the whole request while a scan is running.
    // The scanner polls this via checkCancelled. NOTE: it must NOT be derived
    // from downloadJob.isActive — in ASK mode the scan runs in a fresh
    // serviceScope.launch after the download job has already completed, so
    // downloadJob.isActive is false and the scan would abort instantly.
    @Volatile private var scanAbortRequested = false
    private var lastPostedPercent = -1
    // Percent of the most recent progress event, so the notification and the card never disagree.
    @Volatile private var latestPercent = 0
    private var lastPostedTime = 0L
    // Bytes behind the progress notification, refreshed on every progress callback.
    @Volatile private var notifCopied = 0L
    @Volatile private var notifTotal = 0L
    private var notifPostedCopied = -1L
    private var lastProgressBytes = 0L
    private var lastProgressTime = 0L
    private var currentSpeedBytesPerSec = 0.0
    private var speedSamples = 0
    @Volatile private var paused = false
    // Pause only applies while bytes are still being transferred. Once the
    // download has finished, scanning and handoff run to completion without a
    // pause control that cannot stop them.
    @Volatile private var transferInProgress = false
    @Volatile private var currentConnections = 1

    private enum class NotifPhase {
        DOWNLOADING,
        SCAN_ASK,
        SCANNING,
        SCAN_COMPLETE,
        POST_DOWNLOAD
    }
    @Volatile private var notifPhase = NotifPhase.DOWNLOADING

    // Android silently DROPS notification updates posted too quickly (per-app
    // enqueue rate limit). A Pause/Resume update landing right after a progress
    // update was being shed, leaving the shade on "Downloading…" with the
    // animated status-bar icon even though the transfer was paused. State
    // changes are therefore re-posted shortly afterwards from the current state,
    // so the final notification always matches reality.
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateRefreshRunnable = Runnable { refreshProgressNotification() }
    private val pausedRefreshRunnable = Runnable { refreshPausedProgressNotification() }
    // Latest non-download panel (scan prompt, scanning, result, hand-off). Re-posted
    // shortly after each change so an Android rate-limit drop can never leave the
    // old "Downloading" panel on screen.
    @Volatile private var phaseCandidate: DownloadCandidate? = null
    @Volatile private var phasePercent = 100
    @Volatile private var phaseText: String? = null
    private val phaseRefreshRunnable = Runnable { refreshPhaseNotification() }
    private var lastNotifyTime = 0L

    private val browserUserAgent: String by lazy {
        runCatching {
            android.webkit.WebSettings.getDefaultUserAgent(this)
        }.getOrNull() ?: (
                "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}; ${Build.MODEL}) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
    }

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(AdGuardDns)
        .cookieJar(SessionCookies)
        .addInterceptor { chain ->
            // A captured link carries the WebView's user agent; that identity
            // is part of the Cloudflare clearance it earned, so keep it.
            val userAgent = chain.request().header("User-Agent") ?: browserUserAgent
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .build()
            )
        }
        .addInterceptor(httpLoggingInterceptor("Download"))
        .build()

    private val apkPureClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(AdGuardDns)
        .cookieJar(SessionCookies)
        .addInterceptor { chain ->
            val userAgent = chain.request().header("User-Agent")
                ?: "APKPure/3.19.39 (Aegon)"
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .build()
            )
        }
        .addInterceptor(httpLoggingInterceptor("APKPure"))
        .build()

    private val downloader = ApkDownloader(client, apkPureClient, onRetry = ::retryNotification)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        restoreAndPersistRateLimiter()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_DOWNLOAD -> {
                // A cancel aimed at one download (by its epoch) must not hit a newer one
                // that started before this intent was handled.
                val onlyEpoch = intent.getLongExtra(EXTRA_CANCEL_EPOCH, -1L)
                if (onlyEpoch >= 0L && DownloadJobManager.activeJob?.epoch != onlyEpoch) {
                    // stopSelf(startId) does nothing if a later start (a new download) came in.
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                cancelDownload()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_DOWNLOAD -> {
                pauseDownload()
                return START_NOT_STICKY
            }
            ACTION_RESUME_DOWNLOAD -> {
                resumeDownload()
                return START_NOT_STICKY
            }
            ACTION_SCAN_PROCEED -> {
                val job = DownloadJobManager.activeJob
                val pending = DownloadJobManager.pendingScan
                if (job != null && pending != null) {
                    DownloadJobManager.setPendingScan(null)
                    serviceScope.launch {
                        when (pending) {
                            // User said "Scan" at the ask prompt: run the scan.
                            is DownloadJobManager.PendingScan.Ask -> scanAndHandoff(job, pending.file)
                            // User said "Proceed" after seeing the result: hand off.
                            is DownloadJobManager.PendingScan.Decided -> handleSuccess(job, pending.file)
                        }
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_SCAN_CANCEL -> {
                val job = DownloadJobManager.activeJob
                val pending = DownloadJobManager.pendingScan
                DownloadJobManager.setPendingScan(null)
                if (job != null && pending != null) {
                    serviceScope.launch {
                        when (pending) {
                            // User chose to skip scanning: hand off directly.
                            is DownloadJobManager.PendingScan.Ask -> handleSuccess(job, pending.file)
                            // User chose not to hand off after seeing the result.
                            is DownloadJobManager.PendingScan.Decided -> {
                                DownloadJobManager.emit(
                                    DownloadJobManager.Event.Cancelled(job.candidate, job.epoch)
                                )
                                stopForeground(STOP_FOREGROUND_REMOVE)
                                stopSelf()
                            }
                        }
                    }
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_SCAN_SKIP -> {
                // Opt out of the VirusTotal scan and hand the downloaded file
                // straight to Morphe. Covers every stage: the ASK prompt, the
                // result card, and a scan still in progress (ALWAYS mode).
                val job = DownloadJobManager.activeJob
                val pending = DownloadJobManager.pendingScan
                if (job != null && pending != null) {
                    // Prompt or result already shown: hand off without a scan.
                    DownloadJobManager.setPendingScan(null)
                    serviceScope.launch {
                        when (pending) {
                            is DownloadJobManager.PendingScan.Ask -> handleSuccess(job, pending.file)
                            is DownloadJobManager.PendingScan.Decided -> {
                                // User is done waiting for the verdict — hand off anyway.
                                val f = skipScanFile ?: pending.file
                                lastScanVerdict = skippedVerdict()
                                handleSuccess(job, f)
                            }
                        }
                    }
                } else if (job != null && skipScanFile != null) {
                    // Mid-scan in ALWAYS mode: abort the scan, hand off the file.
                    skipScanRequested = true
                    lastScanVerdict = skippedVerdict()
                    downloadJob?.cancel()
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_SCAN_RESCAN -> {
                // Retry a scan that failed. The downloaded file is still in the
                // cache and the job still owns it, so run the same scan again.
                val job = DownloadJobManager.activeJob
                val pending = DownloadJobManager.pendingScan
                if (job != null && pending is DownloadJobManager.PendingScan.Decided) {
                    DownloadJobManager.setPendingScan(null)
                    lastScanVerdict = null
                    scanAbortRequested = false
                    skipScanRequested = false
                    serviceScope.launch { scanAndHandoff(job, pending.file) }
                }
                return START_NOT_STICKY
            }
            ACTION_ACCEPT_MISMATCH -> {
                val job = DownloadJobManager.activeJob
                val mismatch = DownloadJobManager.pendingMismatch.value
                DownloadJobManager.clearPendingMismatch(deleteFile = false)
                if (job != null && mismatch != null && job.request.packageName == mismatch.candidate.packageName) {
                    val notification = buildProgressNotification(job.candidate, 100)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID_PROGRESS,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        startForeground(NOTIFICATION_ID_PROGRESS, notification)
                    }
                    downloadJob = serviceScope.launch {
                        try {
                            paused = false
                            continueAfterValidation(job, mismatch.file)
                        } catch (error: Throwable) {
                            handlePostDownloadError(job, error)
                        }
                    }
                } else {
                    mismatch?.file?.let { runCatching { it.delete() } }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_RETRY_DOWNLOAD -> {
                val job = DownloadJobManager.activeJob ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startDownload(job)
                return START_NOT_STICKY
            }
            else -> {
                val job = DownloadJobManager.activeJob ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                // A duplicate START_DOWNLOAD (a double tap, or a stale activity
                // instance starting the same job again) must not cancel and
                // restart the download in flight. Two jobs racing over the same
                // files corrupts the output and lets a zombie job's Cancelled
                // event overwrite the real completion  leaving the app stuck
                // at 100% with the file never returned.
                if (downloadJob?.isActive == true) {
                    Log.i(TAG, "Download already in progress; ignoring duplicate start.")
                    return START_NOT_STICKY
                }
                startDownload(job)
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        DownloadJobManager.clearActiveTransfer()
        serviceScope.cancel()
    }

    private fun startDownload(job: DownloadJobManager.DownloadJob) {
        val candidate = job.candidate
        lastScanVerdict = null
        skipScanRequested = false
        skipScanFile = null
        lastShaVerified = false
        scanAbortRequested = false
        lastPostedPercent = -1
        latestPercent = 0
        lastPostedTime = 0L
        lastProgressBytes = 0L
        notifCopied = 0L
        notifTotal = 0L
        notifPostedCopied = -1L
        lastProgressTime = 0L
        currentSpeedBytesPerSec = 0.0
        speedSamples = 0
        paused = false
        transferInProgress = true
        notifPhase = NotifPhase.DOWNLOADING
        currentConnections = 1
        lastNotifyTime = 0L
        stopNotificationRefresh()
        val notification = buildProgressNotification(candidate, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            @Suppress("DEPRECATION")
            startForeground(NOTIFICATION_ID_PROGRESS, notification)
        }
        downloadJob?.cancel()
        // Also abort any in-flight blocking body read from the old job; a
        // coroutine cancellation alone cannot interrupt a blocking OkHttp read,
        // which would otherwise keep writing to the same staged file.
        downloader.cancelCurrent()
        downloader.prepare()
        DownloadJobManager.setActiveTransfer(
            job.epoch,
            candidate.manualEntryId.takeIf { candidate.isManualDirectLink }
        )
        downloadJob = serviceScope.launch {
            try {
                val file = runDownload(job)
                // The transfer is over; a pause that landed on the last bytes
                // must not leave the scan/handoff notifications saying "Paused".
                paused = false
                continueAfterValidation(job, file)
            } catch (error: Throwable) {
                if (error is VersionCodeMismatchException) {
                    // Normalize before retaining so accepting the file hands off
                    // the real container extension and MIME type.
                    stopNotificationRefresh()
                    val normalizedFile = normalizeDownloadedFile(error.file)
                    val mismatch = DownloadJobManager.Event.ValidationMismatch(
                        candidate = job.candidate,
                        file = normalizedFile,
                        foundVersionCode = error.foundVersionCode,
                        foundVersionName = error.foundVersionName,
                        epoch = job.epoch
                    )
                    if (!job.fastMode) {
                        DownloadJobManager.setPendingMismatch(mismatch)
                    }
                    DownloadJobManager.emit(mismatch)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    handlePostDownloadError(job, error)
                }
            }
        }
    }

    private suspend fun continueAfterValidation(job: DownloadJobManager.DownloadJob, file: File) {
        val settings = job.settings
        if (settings.virusTotalEnabled && settings.virusTotalApiKey.isNotBlank()) {
            when (settings.virusTotalScanMode) {
                VirusTotalScanMode.ALWAYS -> {
                    scanAndHandoff(job, file)
                }
                VirusTotalScanMode.ASK -> {
                    notifPhase = NotifPhase.SCAN_ASK
                    DownloadJobManager.setPendingScan(DownloadJobManager.PendingScan.Ask(file))
                    DownloadJobManager.emit(
                        DownloadJobManager.Event.ScanAsk(job.candidate)
                    )
                    postPhaseNotification(
                        job.candidate,
                        100,
                        getString(R.string.download_notif_scan_ask_text, job.candidate.name)
                    )
                }
                VirusTotalScanMode.NEVER -> {
                    handleSuccess(job, file)
                }
            }
        } else {
            handleSuccess(job, file)
        }
    }

    private suspend fun runDownload(job: DownloadJobManager.DownloadJob): File {
        val candidate = job.candidate
        val downloadsDir = temporaryDownloadsDir().apply { mkdirs() }
        val files = candidate.files.ifEmpty {
            listOf(
                CandidateDownloadFile(
                    url = candidate.url,
                    fileName = "${candidate.packageName}-${candidate.versionName ?: "latest"}.${candidate.fileKind}"
                        .sanitizeFileName()
                )
            )
        }

        val maxConnections = job.settings.downloadConnections.count
        val file = if (files.size == 1) {
            downloadSingleFile(candidate, files.single(), downloadsDir, maxConnections)
        } else {
            downloadSplitArchive(candidate, files, downloadsDir, maxConnections)
        }
        markTransferFinished(job.epoch)
        emitPostDownloadStatus(
            candidate,
            getString(
                if (lastShaVerified) R.string.download_status_sha_validating
                else R.string.download_status_validating
            )
        )
        validateDownloadedArtifact(
            this,
            job.request,
            candidate,
            file,
            checkVersionCode = job.fastMode || candidate.isManualDirectLink
        )
        return normalizeDownloadedFile(file)
    }

    /**
     * A bundle-looking URL can still lead to a plain APK, and a generic endpoint
     * name says nothing about the bytes. The archive's contents decide the
     * extension Morphe receives.
     */
    private fun normalizeDownloadedFile(file: File): File {
        val extension = file.normalizedArchiveExtension() ?: return file
        val target = file.parentFile?.uniqueChild("${file.nameWithoutExtension}.$extension")
            ?: return file
        if (!file.renameTo(target)) return file
        AppLog.record(
            LogLevel.Info,
            "Downloaded file contents are $extension; renamed ${file.name} to ${target.name}."
        )
        return target
    }

    private fun handleSuccess(job: DownloadJobManager.DownloadJob, file: File) {
        markTransferFinished(job.epoch)
        val request = job.request
        val candidate = job.candidate
        val settings = job.settings

        emitPostDownloadStatus(candidate, getString(R.string.download_status_saving))
        var handoff = prepareDownloadHandoff(file, settings)
        val canGrant = runCatching {
            grantUriPermission(
                request.callerPackage,
                handoff.uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.isSuccess
        if (!canGrant) {
            AppLog.record(
                LogLevel.Warning,
                "Morphe could not be granted access to the saved copy; handing off the cache file."
            )
            handoff = cacheHandoff(file)
        }
        val uri = handoff.uri

        emitPostDownloadStatus(candidate, getString(R.string.download_status_handing_off))
        val result = PendingDownloadResult(
            uri = uri.toString(),
            fileName = file.name,
            packageName = candidate.packageName,
            versionName = candidate.versionName,
            sourceName = candidate.source.label,
            requestPackage = request.packageName,
            callerPackage = request.callerPackage,
            formFactor = request.pendingFormFactor,
            formFactorMismatch = fileMissesFormFactorOf(request, file)
        )
        DownloadJobManager.persistPendingResult(result, applicationContext)
        recordHandOff(
            request,
            candidate,
            file,
            uri,
            lastScanVerdict,
            storage = handoff.location,
            isCached = !handoff.savedCopy && settings.downloadRetention == dev.rushi.apkdownloadhelper.storage.DownloadRetention.AFTER_HANDOFF
        )
        lastScanVerdict = null

        scheduleHandoffCleanup(file, handoff, settings)

        DownloadJobManager.emit(DownloadJobManager.Event.Completed(result, job.epoch))
        notifyCompletion(job, result)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun scanAndHandoff(job: DownloadJobManager.DownloadJob, file: File) {
        markTransferFinished(job.epoch)
        notifPhase = NotifPhase.SCANNING
        val candidate = job.candidate
        val settings = job.settings
        val apiKey = settings.virusTotalApiKey
        // Track the file so a mid-scan ACTION_SCAN_SKIP can still hand it off.
        skipScanFile = file
        skipScanRequested = false

        DownloadJobManager.emit(
            DownloadJobManager.Event.Scanning(
                candidate,
                getString(R.string.download_status_scanning),
                shaVerified = lastShaVerified
            )
        )

        // Capture the latest human status so the percent callback can pair a
        // real 0-100% bar with the right label (e.g. "APK 3 of 4 (split_1.apk):
        // Waiting for analysis… · 82%").
        var scanStatus = getString(R.string.download_status_scanning)

        // Rate-based remaining-time estimator. Scans are paced by the VT quota
        // (≈16s/APK), so percent doesn't advance linearly — a windowed rate is
        // steadier than an instant one. We smooth over the last few ticks.
        val scanStartNanos = System.nanoTime()
        var lastEtaPercent = 0
        var lastEtaNanos = scanStartNanos
        // In ASK mode this runs in a fresh serviceScope.launch (the download
        // job already completed), so a cancel/skip CancellationException would
        // otherwise be swallowed by the coroutine and leave the service stuck
        // with a stale notification. Handle it here for BOTH modes.
        val scanResult = try {
            VirusTotalScanner.scanDownloadedFile(
                file,
                apiKey,
                onProgress = { status ->
                    scanStatus = status
                    DownloadJobManager.emit(
                        DownloadJobManager.Event.Scanning(candidate, status, shaVerified = lastShaVerified)
                    )
                },
                onPercent = { pct ->
                    run {
                        val now = System.nanoTime()
                        val elapsedSinceLast = now - lastEtaNanos
                        val elapsedTotal = now - scanStartNanos
                        var eta: Long? = null
                        if (pct > 0 && pct < 100) {
                            // Progress per nanosecond since the last tick → remaining.
                            val progressed = pct - lastEtaPercent
                            if (progressed > 0) {
                                val ratePctPerMs = progressed.toDouble() / (elapsedSinceLast / 1_000_000.0)
                                // Recompute from the total elapsed for a smoother estimate.
                                val overallRate = pct.toDouble() / (elapsedTotal / 1_000_000.0)
                                val effectiveRate = maxOf(ratePctPerMs, overallRate)
                                if (effectiveRate > 0) {
                                    eta = ((100 - pct) / effectiveRate).toLong()
                                }
                            }
                            lastEtaPercent = pct
                            lastEtaNanos = now
                        }
                        // Drive a real 0-100% bar through the scan phases (extraction,
                        // per-APK hashing, report checks, upload, analysis poll) instead
                        // of sitting on a static 100% from the download.
                        DownloadJobManager.emit(
                            DownloadJobManager.Event.Scanning(candidate, scanStatus, percent = pct, etaMs = eta)
                        )
                        postPhaseNotification(candidate, pct, scanStatus)
                    }
                },
                // Abort promptly when the user cancels OR skips the scan: the
                // scanner checks this between per-APK lookups and during rate-limit
                // pauses, so a cancel lands within a second instead of after a 12s
                // sleep. ACTION_CANCEL flips scanAbortRequested; ACTION_SCAN_SKIP
                // flips skipScanRequested. Never derive this from downloadJob.
                // isActive — in ASK mode the scan runs in a fresh serviceScope
                // .launch after the download job completed, so downloadJob.isActive
                // is false and the scan would abort on its very first check.
                checkCancelled = { scanAbortRequested || skipScanRequested }
            )
        } catch (error: CancellationException) {
            if (skipScanRequested) {
                // User opted out of the scan mid-flight: hand off the
                // already-downloaded file without a verdict.
                val f = skipScanFile
                skipScanRequested = false
                skipScanFile = null
                lastScanVerdict = skippedVerdict()
                if (f != null) {
                    handleSuccess(job, f)
                } else {
                    handleCancelled(job)
                }
            } else {
                // Plain cancel: stop the whole request.
                handleCancelled(job)
            }
            return
        }

        DownloadJobManager.emit(
            DownloadJobManager.Event.ScanComplete(candidate, scanResult, shaVerified = lastShaVerified)
        )

        // Always pause for the user: show the result and let them proceed or
        // cancel. "Always scan" means the scan runs without asking, not that
        // the result is skipped — the user must see it before the file leaves
        // the app.
        lastScanVerdict = when (scanResult) {
            is VirusTotalScanner.ScanResult.Clean -> ScanVerdict(
                label = if (scanResult.scannedFiles != null) {
                    getString(
                        R.string.scan_verdict_clean_bundle,
                        scanResult.totalEngines,
                        scanResult.scannedFiles
                    )
                } else {
                    getString(R.string.scan_verdict_clean, scanResult.totalEngines)
                },
                malicious = false,
                sha256 = scanResult.sha256,
                scannedFiles = scanResult.scannedFiles,
                result = scanResult
            )
            is VirusTotalScanner.ScanResult.Malicious -> ScanVerdict(
                label = if (scanResult.scannedFiles != null) {
                    getString(
                        R.string.scan_verdict_malicious_bundle,
                        scanResult.detections,
                        scanResult.totalEngines,
                        scanResult.fileName
                    )
                } else {
                    getString(
                        R.string.scan_verdict_malicious,
                        scanResult.detections,
                        scanResult.totalEngines
                    )
                },
                malicious = true,
                sha256 = scanResult.sha256,
                scannedFiles = scanResult.scannedFiles,
                result = scanResult
            )
            is VirusTotalScanner.ScanResult.Error -> ScanVerdict(
                label = getString(R.string.scan_verdict_failed, scanResult.message.take(48)),
                malicious = false,
                failed = true,
                result = scanResult
            )
        }
        notifPhase = NotifPhase.SCAN_COMPLETE
        val verdictSummary = lastScanVerdict?.label ?: getString(R.string.scan_verdict_complete)
        DownloadJobManager.setPendingScan(DownloadJobManager.PendingScan.Decided(file))
        postPhaseNotification(candidate, 100, verdictSummary)
    }

    private fun handleFailure(job: DownloadJobManager.DownloadJob, error: Throwable) {
        val message = downloadFailureMessage(job.candidate, error)
        Log.w(TAG, "Download failed for ${job.candidate.packageName}", error)
        markTransferFinished(job.epoch)
        DownloadJobManager.emit(DownloadJobManager.Event.Failed(job.candidate, message, job.epoch))
        notifyFailure(job, message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleCancelled(job: DownloadJobManager.DownloadJob) {
        markTransferFinished(job.epoch)
        DownloadJobManager.emit(DownloadJobManager.Event.Cancelled(job.candidate, job.epoch))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handlePostDownloadError(job: DownloadJobManager.DownloadJob, error: Throwable) {
        if (error is CancellationException || error.message == "Canceled") {
            if (skipScanRequested) {
                // User skipped the scan: hand the downloaded file off
                // instead of aborting the whole request.
                val f = skipScanFile
                skipScanRequested = false
                skipScanFile = null
                lastScanVerdict = skippedVerdict()
                if (f != null) {
                    handleSuccess(job, f)
                } else {
                    handleCancelled(job)
                }
            } else {
                handleCancelled(job)
            }
        } else {
            handleFailure(job, error)
        }
    }

    /** A history verdict for a scan the user chose to skip (handed off unverified). */
    private fun skippedVerdict(): ScanVerdict =
        ScanVerdict(label = getString(R.string.scan_verdict_skipped), scannedFiles = 0)

    private fun emitPostDownloadStatus(candidate: DownloadCandidate, status: String) {
        notifPhase = NotifPhase.POST_DOWNLOAD
        DownloadJobManager.emit(DownloadJobManager.Event.PostDownloadStatus(candidate, status))
        postPhaseNotification(candidate, 100, status)
    }

    /** Rebuilds the progress notification from the CURRENT state and posts it. */
    @Synchronized
    private fun refreshProgressNotification() {
        val job = DownloadJobManager.activeJob ?: return
        // Never resurrect the notification after the transfer ended or the
        // service stopped foreground.
        if (!transferInProgress) return
        lastNotifyTime = SystemClock.elapsedRealtime()
        notifySafe(
            NOTIFICATION_ID_PROGRESS,
            buildProgressNotification(job.candidate, latestPercent)
        )
    }

    /** Coalesced trailing refresh for a throttled progress update while paused. */
    @Synchronized
    private fun refreshPausedProgressNotification() {
        if (!paused || !transferInProgress) return
        if (notifCopied == notifPostedCopied) return
        val job = DownloadJobManager.activeJob ?: return
        notifPostedCopied = notifCopied
        lastPostedPercent = latestPercent
        lastNotifyTime = SystemClock.elapsedRealtime()
        notifySafe(
            NOTIFICATION_ID_PROGRESS,
            buildProgressNotification(job.candidate, latestPercent)
        )
    }

    /** Ends a transfer under the same monitor as the notification refreshes. */
    @Synchronized
    private fun markTransferFinished(epoch: Long?) {
        paused = false
        transferInProgress = false
        if (epoch != null) DownloadJobManager.clearActiveTransfer(epoch)
        stopNotificationRefresh()
    }

    /** Post a pause/resume change now, then re-post so a rate-limit drop cannot stick. */
    private fun postStateNotification() {
        refreshProgressNotification()
        mainHandler.removeCallbacks(stateRefreshRunnable)
        mainHandler.postDelayed(stateRefreshRunnable, 350L)
        mainHandler.postDelayed(stateRefreshRunnable, 1200L)
    }

    private fun stopNotificationRefresh() {
        mainHandler.removeCallbacks(stateRefreshRunnable)
        mainHandler.removeCallbacks(pausedRefreshRunnable)
        mainHandler.removeCallbacks(phaseRefreshRunnable)
        phaseCandidate = null
    }

    private fun postPhaseNotification(candidate: DownloadCandidate, percent: Int, text: String?) {
        phaseCandidate = candidate
        phasePercent = percent
        phaseText = text
        notifySafe(NOTIFICATION_ID_PROGRESS, buildProgressNotification(candidate, percent, text))
        mainHandler.removeCallbacks(phaseRefreshRunnable)
        mainHandler.postDelayed(phaseRefreshRunnable, 400L)
        mainHandler.postDelayed(phaseRefreshRunnable, 1500L)
    }

    private fun refreshPhaseNotification() {
        val candidate = phaseCandidate ?: return
        if (transferInProgress || DownloadJobManager.activeJob == null) return
        notifySafe(
            NOTIFICATION_ID_PROGRESS,
            buildProgressNotification(candidate, phasePercent, phaseText)
        )
    }

    @Synchronized
    private fun pauseDownload() {
        val job = DownloadJobManager.activeJob ?: return
        if (!transferInProgress) return
        if (paused) return
        paused = true
        notifPostedCopied = notifCopied
        lastPostedPercent = latestPercent
        downloader.pause()
        DownloadJobManager.emit(
            DownloadJobManager.Event.Paused(job.candidate, true, job.epoch)
        )
        postStateNotification()
    }

    @Synchronized
    private fun resumeDownload() {
        val job = DownloadJobManager.activeJob ?: return
        if (!paused) return
        paused = false
        lastPostedTime = 0L
        downloader.resume()
        DownloadJobManager.emit(
            DownloadJobManager.Event.Paused(job.candidate, false, job.epoch)
        )
        postStateNotification()
    }

    private fun cancelDownload() {
        val wasJobActive = downloadJob?.isActive == true
        val job = DownloadJobManager.activeJob
        markTransferFinished(job?.epoch)
        downloader.cancelCurrent()
        downloadJob?.cancel()
        scanAbortRequested = true
        DownloadJobManager.setPendingScan(null)
        if (!wasJobActive && job != null) {
            DownloadJobManager.emit(
                DownloadJobManager.Event.Cancelled(job.candidate, job.epoch)
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun downloadSingleFile(
        candidate: DownloadCandidate,
        downloadFile: CandidateDownloadFile,
        downloadsDir: File,
        maxConnections: Int
    ): File {
        val outputName = if (candidate.source == DownloadSource.AURORA) {
            "${candidate.packageName}-${candidate.versionName ?: "latest"}-aurora.apk"
        } else {
            downloadFile.fileName
        }
        val safeName = outputName.sanitizeFileName()
        val outputFile = downloadsDir.uniqueChild(safeName)
        // Keep the source in the staged name so switching sources can never
        // resume one source's partial bytes with another source's URL. Manual
        // links also carry their entry identity and URL provenance, so two
        // links for the same package never share partial bytes.
        val stagedFile = File(
            downloadsDir,
            stagedDownloadFileName(candidate, safeName)
        )
        downloader.downloadToFile(
            download = downloadFile,
            target = stagedFile,
            maxConnections = maxConnections,
            onProgress = { copied, total -> updateDownloadProgress(candidate, copied, total) },
            onConnections = { connections -> currentConnections = connections }
        )
        forgetHistoryOf(outputFile)
        if (outputFile.exists()) outputFile.delete()
        if (!stagedFile.renameTo(outputFile)) {
            stagedFile.copyTo(outputFile, overwrite = true)
            stagedFile.delete()
        }
        verifyExpectedSha256(candidate, downloadFile, outputFile)
        return outputFile
    }

    /**
     * Check the finished file against the SHA-256 the source published for it.
     * When the expected value is present and the bytes don't match, delete the
     * file and fail with a manual-mode hint rather than hand off a corrupted or
     * wrong build. (Only Uptodown and APKMirror set [CandidateDownloadFile.expectedSha256].)
     */
    private fun verifyExpectedSha256(
        candidate: DownloadCandidate,
        downloadFile: CandidateDownloadFile,
        outputFile: File
    ) {
        val expected = downloadFile.expectedSha256?.normalizeHex() ?: return
        val actual = sha256HexOf(outputFile) ?: return
        if (actual.equals(expected, ignoreCase = true)) {
            Log.i(TAG, "SHA-256 verified for ${outputFile.name} expected ${expected}")
            lastShaVerified = true
            return
        }
        outputFile.delete()
        Log.e(TAG, "SHA-256 check FAILED for ${outputFile.name}: expected $expected, got $actual")
        throw IllegalStateException(
            getString(R.string.download_err_sha256_failed, expected, actual)
        )
    }

    private suspend fun downloadSplitArchive(
        candidate: DownloadCandidate,
        files: List<CandidateDownloadFile>,
        downloadsDir: File,
        maxConnections: Int
    ): File {
        val outputFile = downloadsDir.uniqueChild(
            "${candidate.packageName}-${candidate.versionName ?: "latest"}-${candidate.source.label}.apks"
                .sanitizeFileName()
        )
        val knownTotal = files.mapNotNull { it.size }.sum().takeIf { it > 0L }
        var completed = 0L
        val staged = files.mapIndexed { index, file ->
            val stagedFile = File(
                downloadsDir,
                "${candidate.packageName}-${candidate.source.name}-split_$index.part".sanitizeFileName()
            )
            downloader.downloadToFile(
                download = file,
                target = stagedFile,
                maxConnections = maxConnections,
                onProgress = { fileCopied, total ->
                    knownTotal?.let { updateDownloadProgress(candidate, completed + fileCopied, it) }
                },
                onConnections = { connections -> currentConnections = connections }
            )
            completed += stagedFile.length()
            stagedFile to file.fileName.ifBlank { "split_$index.apk" }.sanitizeFileName()
        }

        emitPostDownloadStatus(candidate, getString(R.string.download_status_packaging_apks))
        forgetHistoryOf(outputFile)
        packageSplitArchive(outputFile, staged)
        return outputFile
    }

    /**
     * A new download is about to replace [file]. History records and a pending result that
     * hand off the cache file share its FileProvider URI, so they would serve the new bytes
     * (perhaps another device type's build): drop them first. Records for saved copies in
     * Downloads or a custom folder have their own URIs and stay.
     */
    private fun forgetHistoryOf(file: File) {
        if (!file.exists()) return
        val uri = runCatching { cacheHandoff(file).uri.toString() }.getOrNull() ?: return
        DownloadHistoryStore.removeByUris(applicationContext, setOf(uri))
        if (DownloadJobManager.readPendingResult(applicationContext)?.uri == uri) {
            DownloadJobManager.clearPendingResult(applicationContext)
        }
    }

    private fun retryNotification(attempt: Int, delayMs: Long) {
        val candidate = DownloadJobManager.activeJob?.candidate ?: return
        notifySafe(
            NOTIFICATION_ID_PROGRESS,
            buildProgressNotification(
                candidate,
                latestPercent,
                getString(R.string.download_status_retrying, delayMs / 1000, attempt)
            )
        )
    }

    private fun downloadClientFor(url: String): OkHttpClient =
        if (url.contains("apkpure", ignoreCase = true)) apkPureClient else client

    @Synchronized
    private fun updateDownloadProgress(candidate: DownloadCandidate, copied: Long, total: Long) {
        if (total <= 0L) return
        val now = SystemClock.elapsedRealtime()
        if (lastProgressTime == 0L) {
            lastProgressTime = now
            lastProgressBytes = copied
        } else {
            val dt = now - lastProgressTime
            if (dt >= 500L) {
                val delta = copied - lastProgressBytes
                if (delta > 0L) {
                    val instantaneous = delta * 1000.0 / dt
                    // CDN reads are bursty (large chunks arrive in a few ms), so a
                    // raw windowed speed jumps around. Exponential moving average
                    // settles within a couple of seconds and stays stable.
                    currentSpeedBytesPerSec = if (speedSamples == 0) {
                        instantaneous
                    } else {
                        0.3 * instantaneous + 0.7 * currentSpeedBytesPerSec
                    }
                    speedSamples++
                } else if (delta == 0L && speedSamples > 0) {
                    // A stalled window (no bytes read) should drag the average
                    // down so the ETA reflects reality instead of the last burst.
                    currentSpeedBytesPerSec *= 0.5
                }
                lastProgressBytes = copied
                lastProgressTime = now
            }
        }
        val percent = ((copied * 100.0) / total).roundToInt().coerceIn(0, 100)
        latestPercent = percent
        notifCopied = copied
        notifTotal = total
        val etaMs = if (currentSpeedBytesPerSec > 0.0) {
            ((total - copied) / currentSpeedBytesPerSec * 1000.0).toLong()
        } else null
        DownloadJobManager.emit(
            DownloadJobManager.Event.Progress(
                candidate = candidate,
                percent = percent,
                speedBytesPerSec = currentSpeedBytesPerSec,
                etaMs = etaMs,
                connections = currentConnections,
                paused = paused,
                downloadedBytes = copied,
                totalBytes = total
            )
        )
        // Refresh at least once a second so speed/ETA stay fresh even when
        // percent changes slowly (big files, slow links); percent-gating alone
        // would leave a stale ETA up for many seconds.
        // While paused, leave the Paused notification alone; a read that was
        // already in flight may still deliver one more progress callback.
        // Throttled to ~2 posts/sec so the system never sheds a later (more
        // important) Pause/Resume update.
        if (!transferInProgress) return
        val sinceLastNotify = now - lastNotifyTime
        if (paused) {
            // A read already in flight can still advance after Pause. Keep the Paused
            // notification on the same bytes the card shows, but don't spam it.
            if (copied != notifPostedCopied && sinceLastNotify >= 500L) {
                notifPostedCopied = copied
                lastPostedPercent = percent
                lastNotifyTime = now
                notifySafe(NOTIFICATION_ID_PROGRESS, buildProgressNotification(candidate, percent))
            } else if (copied != notifPostedCopied) {
                // Throttled: schedule a trailing refresh when the 500 ms window expires.
                val delayMs = 500L - sinceLastNotify
                mainHandler.removeCallbacks(pausedRefreshRunnable)
                mainHandler.postDelayed(pausedRefreshRunnable, delayMs)
            }
        } else if (
            sinceLastNotify >= 500L &&
            (percent != lastPostedPercent || now - lastPostedTime >= 1000L)
        ) {
            lastPostedPercent = percent
            lastPostedTime = now
            lastNotifyTime = now
            notifySafe(NOTIFICATION_ID_PROGRESS, buildProgressNotification(candidate, percent))
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) { value /= 1024.0; unit++ }
        return if (unit == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    private fun formatSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.0) return ""
        val mb = bytesPerSec / (1024.0 * 1024.0)
        if (mb >= 1.0) return String.format(Locale.US, "%.1f MB/s", mb)
        val kb = bytesPerSec / 1024.0
        if (kb >= 1.0) return String.format(Locale.US, "%.0f KB/s", kb)
        return String.format(Locale.US, "%.0f B/s", bytesPerSec)
    }

    private fun formatEta(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(1L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, getString(R.string.download_channel_progress_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.download_channel_progress_desc)
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, getString(R.string.download_channel_done_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = getString(R.string.download_channel_done_desc)
            }
        )
    }

    private fun buildProgressNotification(
        candidate: DownloadCandidate,
        percent: Int,
        contentText: String? = null
    ): Notification {
        val phase = notifPhase
        // While a transfer runs, show bytes (like a browser) instead of a percentage, so the
        // text is exact and matches the card's "Downloaded" stat.
        val showBytes = transferInProgress && phase == NotifPhase.DOWNLOADING
        // Only show a progress bar during active byte transfer or active VirusTotal scanning;
        // once the download completes (Ask / Scan complete / Post-download), hide the progress bar.
        val showProgressBar = !paused && (showBytes || phase == NotifPhase.SCANNING)

        val sizeLine = if (showBytes) {
            val sizes = if (notifTotal > 0L) {
                "${formatSize(notifCopied)} / ${formatSize(notifTotal)}"
            } else {
                formatSize(notifCopied)
            }
            if (paused) {
                getString(R.string.download_notif_paused_at, sizes)
            } else {
                buildList {
                    add(sizes)
                    val speed = formatSpeed(currentSpeedBytesPerSec)
                    if (speed.isNotEmpty()) add(speed)
                    if (currentSpeedBytesPerSec > 0.0 && notifTotal > notifCopied) {
                        val etaMs = ((notifTotal - notifCopied) / currentSpeedBytesPerSec * 1000.0).toLong()
                        add(getString(R.string.download_notif_eta, formatEta(etaMs)))
                    }
                }.joinToString(" · ")
            }
        } else null
        val barMax = if (showBytes) 1000 else 100
        val barValue = if (showBytes) {
            if (notifTotal > 0L) {
                ((notifCopied * 1000.0) / notifTotal).roundToInt().coerceIn(0, 1000)
            } else {
                0
            }
        } else {
            percent.coerceIn(0, 100)
        }
        val activeJob = DownloadJobManager.activeJob
        val contentIntent = returnToMorpheIntent(activeJob)
        val cancelIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL_DOWNLOAD),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseIntent = PendingIntent.getService(
            this,
            if (paused) 2 else 1,
            Intent(this, DownloadService::class.java).setAction(
                if (paused) ACTION_RESUME_DOWNLOAD else ACTION_PAUSE_DOWNLOAD
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val scanProceedIntent = PendingIntent.getService(
            this,
            4,
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_PROCEED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val scanCancelIntent = PendingIntent.getService(
            this,
            5,
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val scanSkipIntent = PendingIntent.getService(
            this,
            6,
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_SKIP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (phase) {
            NotifPhase.DOWNLOADING -> if (paused) candidate.name else getString(R.string.download_notif_downloading_title, candidate.name)
            NotifPhase.SCAN_ASK -> getString(R.string.download_notif_scan_ask_title, candidate.name)
            NotifPhase.SCANNING -> getString(R.string.download_notif_scanning_title, candidate.name)
            NotifPhase.SCAN_COMPLETE -> getString(R.string.download_notif_scan_complete_title, candidate.name)
            NotifPhase.POST_DOWNLOAD -> getString(R.string.download_notif_complete_title, candidate.name)
        }
        val pausedLabel = getString(R.string.download_paused)
        val resolvedText = sizeLine.takeIf { contentText == null || contentText == pausedLabel }
            ?: contentText
            ?: when {
                paused -> getString(R.string.download_notif_paused_percent, percent)
                showProgressBar -> getString(R.string.percent_value, percent)
                else -> candidate.versionDisplay
            }
        val isOngoing = phase == NotifPhase.DOWNLOADING || phase == NotifPhase.SCANNING

        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            // The animated download icon runs only while bytes are moving; completed/paused uses a still icon.
            .setSmallIcon(
                if (paused || phase != NotifPhase.DOWNLOADING) android.R.drawable.stat_sys_download_done
                else android.R.drawable.stat_sys_download
            )
            .setContentTitle(title)
            .setContentText(resolvedText)
            .setProgress(
                if (showProgressBar && !showBytes) barMax else 0,
                if (showProgressBar && !showBytes) barValue else 0,
                false
            )
            .setSubText(null)
            .apply {
                if (showBytes) {
                    val views = RemoteViews(packageName, R.layout.notification_download).apply {
                        setTextViewText(R.id.notif_title, title)
                        setTextViewText(R.id.notif_text, resolvedText)
                        if (paused) {
                            setViewVisibility(R.id.notif_progress, View.GONE)
                        } else {
                            setViewVisibility(R.id.notif_progress, View.VISIBLE)
                            setProgressBar(R.id.notif_progress, barMax, barValue, false)
                        }
                    }
                    setStyle(NotificationCompat.DecoratedCustomViewStyle())
                    setCustomContentView(views)
                    setCustomBigContentView(views)
                }
            }
            .setOngoing(isOngoing)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .apply {
                when (phase) {
                    NotifPhase.DOWNLOADING -> {
                        addAction(
                            0,
                            getString(if (paused) R.string.download_notif_action_resume else R.string.download_notif_action_pause),
                            pauseIntent
                        )
                        addAction(0, getString(R.string.download_notif_action_cancel), cancelIntent)
                    }
                    NotifPhase.SCAN_ASK -> {
                        // Skip left, Scan right — matching the in-app ScanActionBar
                        addAction(0, getString(R.string.download_notif_action_skip), scanCancelIntent)
                        addAction(0, getString(R.string.download_notif_action_scan), scanProceedIntent)
                    }
                    NotifPhase.SCANNING -> {
                        addAction(0, getString(R.string.download_notif_action_skip_scan), scanSkipIntent)
                        addAction(0, getString(R.string.download_notif_action_cancel), cancelIntent)
                    }
                    NotifPhase.SCAN_COMPLETE -> {
                        // Cancel left, Proceed right — matching the in-app ScanActionBar
                        addAction(0, getString(R.string.download_notif_action_cancel), scanCancelIntent)
                        addAction(0, getString(R.string.download_notif_action_proceed), scanProceedIntent)
                    }
                    NotifPhase.POST_DOWNLOAD -> {
                        addAction(0, getString(R.string.download_notif_action_cancel), cancelIntent)
                    }
                }
            }
            .build()
    }

    private fun notifyCompletion(job: DownloadJobManager.DownloadJob, result: PendingDownloadResult) {
        val notification = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.download_notif_complete_title, job.candidate.name))
            .setContentText(
                getString(
                    R.string.download_notif_complete_text,
                    job.candidate.versionDisplay,
                    job.candidate.source.label,
                    result.callerPackage
                )
            )
            .setContentIntent(returnToMorpheIntent(job))
            .setAutoCancel(true)
            .build()
        notifySafe(NOTIFICATION_ID_DONE, notification)
    }

    private fun notifyFailure(job: DownloadJobManager.DownloadJob, message: String) {
        val retryIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).setAction(ACTION_RETRY_DOWNLOAD),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(getString(R.string.download_notif_failed_title, job.candidate.name))
            .setContentText(message.lineSequence().firstOrNull().orEmpty().take(180))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(returnToMorpheIntent(job))
            .addAction(0, getString(R.string.download_notif_action_retry), retryIntent)
            .setAutoCancel(true)
            .build()
        notifySafe(NOTIFICATION_ID_DONE, notification)
    }

    /**
     * Tapping a notification brings the Morphe task (with the helper screen on top)
     * to the front. With no known caller task, falls back to launching this app.
     * An activity does the routing because Android 12+ blocks notification
     * trampolines that start an activity from a broadcast receiver.
     */
    private fun returnToMorpheIntent(job: DownloadJobManager.DownloadJob?): PendingIntent {
        if (job == null || job.callerTaskId == -1) {
            return requestContentIntent(job?.requestIntentExtras)
        }
        // PendingIntent identity ignores extras, so the job epoch goes into the data URI:
        // one job shares it across its notifications, another job gets its own.
        return PendingIntent.getActivity(
            this,
            3,
            Intent(this, ReturnToRequestActivity::class.java)
                .setData(Uri.parse("apk-helper://return/${job.epoch}"))
                .putExtra(ReturnToRequestActivity.EXTRA_TASK_ID, job.callerTaskId)
                .putExtra(ReturnToRequestActivity.EXTRA_CALLER_PACKAGE, job.request.callerPackage),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestContentIntent(extras: Bundle?): PendingIntent {
        val launch = Intent(this, MainActivity::class.java).apply {
            action = DownloadHelperContract.ACTION_DOWNLOAD_ORIGINAL_APK
            extras?.let(::putExtras)
        }
        return PendingIntent.getActivity(
            this,
            2,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notifySafe(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(this).notify(id, notification)
        }
    }
}

internal fun Context.scheduleTemporaryDelete(file: File) {
    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    // Record the deletion first so a process death between download and cleanup
    // cannot leave the handed-off file behind: the startup cleanup re-runs any
    // recorded deletion that the in-process thread never got to.
    prefs.edit().putStringSet(
        "pending_temp_deletes",
        prefs.getStringSet("pending_temp_deletes", emptySet()).orEmpty() +
                "${file.absolutePath}|${System.currentTimeMillis()}"
    ).apply()
    Thread {
        Thread.sleep(TEMP_CLEANUP_DELAY_MS)
        Log.i(TAG, "Cleaning up handed-off temp file: ${file.absolutePath}")
        runCatching { file.delete() }
        // Delete failed: keep the entry recorded so the next cleanup sweep retries it.
        if (file.exists()) return@Thread
        val remaining = prefs.getStringSet("pending_temp_deletes", emptySet())
            .orEmpty()
            .filterNot { it.startsWith("${file.absolutePath}|") }
            .toSet()
        prefs.edit().putStringSet("pending_temp_deletes", remaining).apply()
    }.apply {
        name = "apk-helper-temp-cleanup"
        isDaemon = true
        start()
    }
}

internal fun Context.copyToDownloads(file: File): Uri {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val displayName = file.name.uniqueMediaStoreDisplayName(
            relativePath = downloadsCopyRelativePath(),
            resolver = contentResolver
        )
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, file.mimeType())
            put(MediaStore.Downloads.RELATIVE_PATH, downloadsCopyRelativePath())
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error(getString(R.string.download_err_could_not_create_entry))

        try {
            contentResolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: error(getString(R.string.download_err_could_not_write_downloads))

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            if (contentResolver.update(uri, values, null, null) != 1) {
                error(getString(R.string.download_err_could_not_finalize_entry))
            }
            uri
        } catch (error: Throwable) {
            contentResolver.delete(uri, null, null)
            throw error
        }
    } else {
        val downloadsDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            DOWNLOADS_FOLDER_NAME
        ).apply { mkdirs() }
        val output = downloadsDir.uniqueChild(file.name)
        file.copyTo(output, overwrite = false)
        FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.files", output)
    }
}

/**
 * Returns [fileName] if nothing in [relativePath] already uses it, or an
 * " (1)", " (2)", ... suffixed variant otherwise — so a new version's saved
 * copy never silently replaces a previous one.
 */
private fun String.uniqueMediaStoreDisplayName(
    relativePath: String,
    resolver: android.content.ContentResolver
): String {
    // MediaStore stores RELATIVE_PATH with a trailing slash ("Download/folder/").
    val directory = relativePath.trimEnd('/') + "/"
    val base = substringBeforeLast('.', this)
    val extension = substringAfterLast('.', "")
        .takeIf { it != this && it.isNotBlank() }
        ?.let { ".$it" }
        .orEmpty()
    var candidate = this
    var index = 1
    while (true) {
        val exists = resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.RELATIVE_PATH}=? AND ${MediaStore.Downloads.DISPLAY_NAME}=?",
            arrayOf(directory, candidate),
            null
        )?.use { it.moveToFirst() } ?: false
        if (!exists) return candidate
        candidate = "$base ($index)$extension"
        index++
    }
}

internal class VersionCodeMismatchException(
    val file: File,
    val foundVersionCode: Long?,
    message: String,
    val foundVersionName: String? = null
) : Exception(message)

/** Strip whitespace and any common separators/prefix from a published hex digest. */
private fun String.normalizeHex(): String? =
    lowercase(Locale.US)
        .filter { it.isDigit() || it in 'a'..'f' }
        .takeIf { it.length == 64 }

private const val MANUAL_STAGED_ENTRY_CHARS = 16
private const val MANUAL_STAGED_URL_CHARS = 16
private const val MANUAL_STAGED_LEGACY_ID_CHARS = 12

private fun sha256Hex(bytes: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

internal fun sha256HexOf(file: File): String? = runCatching {
    sha256Hex(file.inputStream().use { it.readBytes() })
}.getOrNull()

/** Stable staged-name token for a manual entry, independent of its URL. */
internal fun manualStagedEntryToken(entryId: String): String? {
    val normalized = entryId.trim()
    if (normalized.isEmpty()) return null
    val digest = sha256Hex(normalized.toByteArray(Charsets.UTF_8)).take(MANUAL_STAGED_ENTRY_CHARS)
    return "manual-$digest"
}

/** Stable staged-name token for a manual link, derived from its entry ID and URL. */
internal fun manualStagedFileProvenance(candidate: DownloadCandidate): String? {
    if (!candidate.isManualDirectLink && candidate.manualEntryId == null) return null
    val urlDigest = sha256Hex(candidate.url.toByteArray(Charsets.UTF_8)).take(MANUAL_STAGED_URL_CHARS)
    val entryToken = candidate.manualEntryId?.let(::manualStagedEntryToken)
    return if (entryToken == null) "manual-$urlDigest" else "$entryToken-$urlDigest"
}

private fun legacyManualStagedEntryToken(entryId: String): String? {
    val idToken = entryId.trim()
        .filter { it.isLetterOrDigit() }
        .take(MANUAL_STAGED_LEGACY_ID_CHARS)
    return if (idToken.isEmpty()) null else "manual-$idToken"
}

internal fun isManualStagedPartialForEntry(fileName: String, entryId: String): Boolean {
    if (!fileName.endsWith(".part")) return false
    val tokens = listOfNotNull(
        manualStagedEntryToken(entryId),
        legacyManualStagedEntryToken(entryId)
    )
    return tokens.any { token -> fileName.contains(".$token-") }
}

internal fun stagedDownloadFileName(candidate: DownloadCandidate, safeName: String): String {
    val provenanceSuffix = manualStagedFileProvenance(candidate)?.let { ".$it" }.orEmpty()
    return "$safeName.${candidate.source.name.lowercase(Locale.US)}$provenanceSuffix.part"
}

internal fun validateDownloadedArtifact(
    context: Context,
    request: HelperRequest,
    candidate: DownloadCandidate,
    file: File,
    checkVersionCode: Boolean = false
) {
    val shouldValidateMetadata = candidate.fileKind.lowercase(Locale.US) in setOf("apk", "apks", "apkm", "xapk") ||
            file.extension.lowercase(Locale.US) in setOf("apk", "apks", "apkm", "xapk")
    val metadata = context.readDownloadedApkMetadata(
        file = file,
        expectedPackage = request.packageName,
        expectedVersionNames = if (candidate.option == CandidateOption.REQUESTED) {
            request.knownVersionNames
        } else {
            emptyList()
        },
        expectedVersionCodes = if (candidate.option == CandidateOption.REQUESTED) {
            (request.requestedVersionCodes + request.compatibleVersionCodes.filter { it > 0L }).toList()
        } else {
            emptyList()
        }
    ) ?: run {
        check(!shouldValidateMetadata) {
            file.delete()
            context.getString(R.string.download_err_could_not_read_apk).withManualModeHint()
        }
        return
    }
    val hardMismatches = buildList {
        if (metadata.packageName != request.packageName) {
            add(context.getString(R.string.download_err_mismatch_package, request.packageName, metadata.packageName))
        }

        // A secondary build (e.g. APKMirror's "-SECONDARY") shares its version
        // number with the normal release but is a different package Morphe
        // cannot patch. The source URL/file name betrays it even when the
        // parsed version and the downloaded manifest look normal.
        if (candidate.hasVariantBuildMarker && !request.requestsVariantBuild) {
            add(context.getString(R.string.download_err_mismatch_variant))
        }

        if (candidate.option == CandidateOption.REQUESTED) {
            val requestedNames = request.knownVersionNames
            if (
                requestedNames.isNotEmpty() &&
                requestedNames.none { metadata.versionName.versionNameEquals(it) }
            ) {
                add(
                    context.getString(
                        R.string.download_err_mismatch_version,
                        requestedNames.joinToString(),
                        metadata.versionName ?: context.getString(R.string.stored_version_unknown).lowercase(Locale.US)
                    )
                )
            }
        }
    }

    // Wrong package or version name: the file is unusable  delete and fail.
    check(hardMismatches.isEmpty()) {
        file.delete()
        context.getString(R.string.download_err_mismatch_header, hardMismatches.joinToString("\n"))
            .withManualModeHint()
    }

    // Morphe asked for a TV, wearable or car build: make sure the file is one. A file
    // whose manifest cannot be read is not judged. Fast Mode moves on to the next
    // source; a manual download is delivered with a warning, since the user chose it.
    request.formFactor?.takeIf { request.isNonMobileRequest }?.let { wanted ->
        val supported = readSupportedFormFactors(file)
        if (supported != null && wanted !in supported) {
            val found = supported.joinToString(" / ") { it.label }.ifBlank {
                context.getString(R.string.stored_version_unknown).lowercase(Locale.US)
            }
            val message = context.getString(R.string.download_err_form_factor_mismatch, found, wanted.label)
            if (checkVersionCode) {
                file.delete()
                error(context.getString(R.string.download_err_failed_for_source, message))
            }
            AppLog.record(LogLevel.Warning, message)
        }
    }

    // A bundle whose base APK needs a newer Android than this device cannot be
    // installed or patched. Delete it and fail so Fast Mode moves to the next
    // source instead of handing back an unusable build. A TV, wearable or car
    // build asked for from another kind of device runs on that device, whose
    // Android version this one says nothing about, so it is not checked here.
    metadata.minSdkVersion?.takeUnless { request.targetsOtherDevice }?.let { requiredSdk ->
        if (requiredSdk > Build.VERSION.SDK_INT) {
            file.delete()
            error(
                context.getString(
                    R.string.download_err_sdk_incompatible,
                    requiredSdk,
                    Build.VERSION.SDK_INT
                )
            )
        }
    }

    // Version-code-only mismatch: the file is otherwise valid, but its build
    // differs from the request. Only enforced for Fast Mode, which keeps the
    // file and asks the user whether to use it anyway; manual downloads
    // deliver normally.
    if (shouldValidateMetadata && request.availableAbis.isNotEmpty()) {
        val archiveAbis = runCatching { inspectArchiveFile(context, file).abis }
            .getOrDefault(emptyList())
        if (archiveAbis.isNotEmpty()) {
            AppLog.record(
                LogLevel.Info,
                "Archive ABIs: ${archiveAbis.joinToString()} (requested: ${request.abiSummary})"
            )
            if (archiveAbis.none { archMatchRank(it, request.availableAbis) < ARCH_RANK_MISMATCH }) {
                file.delete()
                throw IllegalStateException(
                    "Downloaded archive ABI (${archiveAbis.joinToString()}) is incompatible " +
                        "with requested ABIs (${request.abiSummary}). Deleted the file."
                )
            }
        }
    }

    if (checkVersionCode && (candidate.option == CandidateOption.REQUESTED || candidate.isManualDirectLink)) {
        val requestedCodes = request.requestedVersionCodes +
                request.compatibleVersionCodes.filter { it > 0L }
        val codeMismatch = requestedCodes.isNotEmpty() &&
            metadata.versionCode !in requestedCodes
        val requestedNames = request.requestedVersionNames
        val nameMismatch = candidate.isManualDirectLink &&
            requestedNames.isNotEmpty() &&
            metadata.versionName != null &&
            requestedNames.none { metadata.versionName.versionNameEquals(it) }
        if (codeMismatch || nameMismatch) {
            throw VersionCodeMismatchException(
                file,
                metadata.versionCode,
                context.getString(R.string.download_err_version_code_mismatch, metadata.versionCode ?: 0L),
                metadata.versionName
            )
        }
    }

    // Fast Mode "Latest" must never hand over a file that is not actually
    // newer than the requested version. The downloaded APK's real manifest is
    // the ground truth here: the source page's version can be misparsed (e.g.
    // an app slug ending in a digit leaking into the version), which would
    // make an older build pass the "newer than requested" gate. Delete and
    // fail loudly instead of delivering an older APK labelled "latest".
    if (checkVersionCode && candidate.option == CandidateOption.LATEST) {
        val requestedName = request.requestedVersionName
        val foundName = metadata.versionName
        if (
            requestedName != null &&
            foundName != null &&
            compareVersionNames(foundName, requestedName) <= 0
        ) {
            file.delete()
            throw IllegalStateException(
                context.getString(R.string.download_err_latest_not_newer, foundName, requestedName)
            )
        }
    }
}