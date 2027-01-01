package dev.rushi.apkdownloadhelper

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.gson.Gson
import dev.rushi.apkdownloadhelper.download.AdGuardDns
import dev.rushi.apkdownloadhelper.download.SessionCookies
import dev.rushi.apkdownloadhelper.download.VirusTotalScanner
import dev.rushi.apkdownloadhelper.download.VirusTotalScanner.isEntirelyClean
import dev.rushi.apkdownloadhelper.download.belongsTo
import dev.rushi.apkdownloadhelper.download.belongsToCurrentSession
import dev.rushi.apkdownloadhelper.download.compareVersionNames
import dev.rushi.apkdownloadhelper.download.downloadFailureMessage
import dev.rushi.apkdownloadhelper.download.fileKindFromUrlOrNull
import dev.rushi.apkdownloadhelper.download.httpLoggingInterceptor
import dev.rushi.apkdownloadhelper.download.isPackageInstalled
import dev.rushi.apkdownloadhelper.download.orderedFileKinds
import dev.rushi.apkdownloadhelper.download.playStoreUrl
import dev.rushi.apkdownloadhelper.download.sanitizeFileName
import dev.rushi.apkdownloadhelper.download.sourceFailureMessage
import dev.rushi.apkdownloadhelper.download.versionNameEquals
import dev.rushi.apkdownloadhelper.download.withManualModeHint
import dev.rushi.apkdownloadhelper.play.PlayHttpClient
import dev.rushi.apkdownloadhelper.sources.ARCH_RANK_MISMATCH
import dev.rushi.apkdownloadhelper.sources.ApkCubeParser
import dev.rushi.apkdownloadhelper.sources.ApkMirrorApi
import dev.rushi.apkdownloadhelper.sources.ApkMirrorParser
import dev.rushi.apkdownloadhelper.sources.ApkPureApi
import dev.rushi.apkdownloadhelper.sources.ApkPureParser
import dev.rushi.apkdownloadhelper.sources.ApkSourceParser
import dev.rushi.apkdownloadhelper.sources.AptoideApi
import dev.rushi.apkdownloadhelper.sources.AptoideParser
import dev.rushi.apkdownloadhelper.sources.AuroraParser
import dev.rushi.apkdownloadhelper.sources.MorpheLinkParser
import dev.rushi.apkdownloadhelper.sources.MorpheResolver
import dev.rushi.apkdownloadhelper.sources.OkHttpSourceTextFetcher
import dev.rushi.apkdownloadhelper.sources.SourceAppNotFoundException
import dev.rushi.apkdownloadhelper.sources.SourceNotHostedException
import dev.rushi.apkdownloadhelper.sources.SourceParserContext
import dev.rushi.apkdownloadhelper.sources.SourcePrefetch
import dev.rushi.apkdownloadhelper.sources.UptodownMobileApi
import dev.rushi.apkdownloadhelper.sources.UptodownParser
import dev.rushi.apkdownloadhelper.sources.SplitSearchPass
import dev.rushi.apkdownloadhelper.sources.SplitSearchPlan
import dev.rushi.apkdownloadhelper.sources.archMatchRank
import dev.rushi.apkdownloadhelper.sources.runSourceLookup
import dev.rushi.apkdownloadhelper.storage.AppLog
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryEntry
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryStore
import dev.rushi.apkdownloadhelper.storage.fileMissesFormFactorOf
import dev.rushi.apkdownloadhelper.storage.fitsFormFactorOf
import dev.rushi.apkdownloadhelper.storage.FastModePolicy
import dev.rushi.apkdownloadhelper.storage.HelperSettings
import dev.rushi.apkdownloadhelper.storage.LogLevel
import dev.rushi.apkdownloadhelper.storage.MANUAL_SOURCE_LABEL
import dev.rushi.apkdownloadhelper.storage.ManualSourceEntry
import dev.rushi.apkdownloadhelper.storage.PinnedSourcesStore
import dev.rushi.apkdownloadhelper.storage.SourceNegativeCache
import dev.rushi.apkdownloadhelper.storage.ThemeMode
import dev.rushi.apkdownloadhelper.storage.ThemeStyle
import dev.rushi.apkdownloadhelper.storage.cacheHandoff
import dev.rushi.apkdownloadhelper.storage.cleanupDownloads
import dev.rushi.apkdownloadhelper.storage.loadHelperSettings
import dev.rushi.apkdownloadhelper.storage.logcatLoggingEnabled
import dev.rushi.apkdownloadhelper.storage.orderedSources
import dev.rushi.apkdownloadhelper.storage.prepareDownloadHandoff
import dev.rushi.apkdownloadhelper.storage.recordHandOff
import dev.rushi.apkdownloadhelper.storage.downloadsCopyRelativePath
import android.provider.DocumentsContract
import dev.rushi.apkdownloadhelper.storage.restoreAndPersistRateLimiter
import dev.rushi.apkdownloadhelper.storage.saveHelperSettings
import dev.rushi.apkdownloadhelper.storage.scheduleHandoffCleanup
import dev.rushi.apkdownloadhelper.storage.temporaryDownloadsDir
import dev.rushi.apkdownloadhelper.tracking.EXTRA_OPEN_TRACKING
import dev.rushi.apkdownloadhelper.tracking.TrackingCheckScheduler
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.RequestLogsTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.HelpInfoTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.HelperDetailsTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.AdvancedTabContent
import dev.rushi.apkdownloadhelper.ui.screen.findapps.AppBrowserScreen
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.AppearanceTabContent
import dev.rushi.apkdownloadhelper.ui.model.BrowserDownloadCapture
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.CandidateResult
import dev.rushi.apkdownloadhelper.ui.model.formFactorBlindSources
import dev.rushi.apkdownloadhelper.ui.model.playStoreOtherDeviceNote
import dev.rushi.apkdownloadhelper.ui.model.withFormFactorCaveats
import dev.rushi.apkdownloadhelper.ui.model.runningDeviceFormFactor
import dev.rushi.apkdownloadhelper.ui.model.pendingFormFactor
import dev.rushi.apkdownloadhelper.ui.model.targetsOtherDevice
import dev.rushi.apkdownloadhelper.ui.screen.captcha.CaptchaBrowserScreen
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadHelperContract
import dev.rushi.apkdownloadhelper.ui.model.from
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.FailedAttempt
import dev.rushi.apkdownloadhelper.ui.model.definitiveNotFoundReason
import dev.rushi.apkdownloadhelper.ui.model.FastModeChoice
import dev.rushi.apkdownloadhelper.ui.model.FastModeFindResult
import dev.rushi.apkdownloadhelper.ui.model.FastModeProgress
import dev.rushi.apkdownloadhelper.ui.model.fastModeNoMatchSummary
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.screen.helper.HelperScreen
import dev.rushi.apkdownloadhelper.ui.screen.helper.StoredApkCardItem
import dev.rushi.apkdownloadhelper.ui.screen.helper.StoredAppDetailScreen
import dev.rushi.apkdownloadhelper.ui.screen.helper.deleteStoredApkFromEverywhere
import dev.rushi.apkdownloadhelper.ui.screen.home.HomePagerScreen
import dev.rushi.apkdownloadhelper.ui.screen.requests.RequestsScreen
import dev.rushi.apkdownloadhelper.ui.theme.LocalMonochromeTheme
import dev.rushi.apkdownloadhelper.ui.theme.AppAnimations
import dev.rushi.apkdownloadhelper.ui.theme.LocalBlurEnabled
import dev.rushi.apkdownloadhelper.ui.shared.button.DialogButton
import dev.rushi.apkdownloadhelper.ui.shared.layout.PushedScreen
import dev.rushi.apkdownloadhelper.ui.theme.AppTypography
import dev.rushi.apkdownloadhelper.ui.model.ResolveOutcome
import dev.rushi.apkdownloadhelper.ui.model.ResolveState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import dev.rushi.apkdownloadhelper.ui.shared.dialog.AppAlertDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.DialogLayerHost
import dev.rushi.apkdownloadhelper.ui.shared.dialog.ReuseOfferDialog
import dev.rushi.apkdownloadhelper.ui.shared.dialog.ReuseOption
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsCategory
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsPage
import dev.rushi.apkdownloadhelper.ui.screen.settings.SettingsPageDetail
import dev.rushi.apkdownloadhelper.ui.model.SourceCandidateGroup
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.ManualLockedSourcesScreen
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.SourcesSettingsScreen
import dev.rushi.apkdownloadhelper.ui.shared.dialog.SwitchCandidateDialog
import dev.rushi.apkdownloadhelper.ui.model.SwitchCandidatePrompt
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.SystemTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.VirusTotalTabContent
import dev.rushi.apkdownloadhelper.ui.model.UiState
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.UpdateScreen
import dev.rushi.apkdownloadhelper.ui.model.VersionHistoryState
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus
import dev.rushi.apkdownloadhelper.ui.screen.captcha.browserBuildMismatchMessage
import dev.rushi.apkdownloadhelper.ui.model.capturedDownloadFileName
import dev.rushi.apkdownloadhelper.ui.util.formatBytes
import dev.rushi.apkdownloadhelper.ui.model.identityKey
import dev.rushi.apkdownloadhelper.ui.model.labelForLogs
import dev.rushi.apkdownloadhelper.ui.model.matchingSourceSwitchCandidates
import dev.rushi.apkdownloadhelper.ui.theme.monochromeDarkColorScheme
import dev.rushi.apkdownloadhelper.ui.theme.monochromeLightColorScheme
import dev.rushi.apkdownloadhelper.ui.theme.appDarkColorScheme
import dev.rushi.apkdownloadhelper.ui.theme.appLightColorScheme
import dev.rushi.apkdownloadhelper.ui.shared.download.scanResultDetail
import dev.rushi.apkdownloadhelper.ui.model.searchDomain
import dev.rushi.apkdownloadhelper.ui.theme.toAccentColorOrNull
import dev.rushi.apkdownloadhelper.ui.theme.withCustomAccent
import dev.rushi.apkdownloadhelper.ui.theme.withPureBlack
import dev.rushi.apkdownloadhelper.updater.UpdateInfo
import dev.rushi.apkdownloadhelper.updater.UpdateManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.ui.unit.dp
import dev.rushi.apkdownloadhelper.ui.screen.findapps.AppDetailScreen
import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.CustomizationTabContent
import dev.rushi.apkdownloadhelper.ui.screen.settings.subpages.HistoryTabContent


internal const val AURORA_AUTH_URL = "https://auroraoss.com/api/auth"

// Morphe Manager installs to test against: release first, debug as fallback.
internal val MORPHE_MANAGER_PACKAGES = listOf(
    "app.morphe.manager",
    "app.morphe.manager.debug"
)

// Where to point the user when Morphe Manager is not installed at all.
internal const val MORPHE_MANAGER_SITE_URL =
    "https://morphe.software/"

internal val APK_PICKER_MIME_TYPES = arrayOf(
    "application/vnd.android.package-archive",
    "application/zip",
    "application/octet-stream",
    "*/*"
)

class MainActivity : ComponentActivity() {
    /** Use the normal source pace for APKMirror; a 429 gets one retry. */
    companion object {
        const val APKMIRROR_REQUEST_GAP_MS = 800L
    }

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
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", browserUserAgent)
                    .build()
            )
        }
        .addInterceptor(httpLoggingInterceptor("Web"))
        .build()
    private val apkPureClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(AdGuardDns)
        .cookieJar(SessionCookies)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "APKPure/3.19.39 (Aegon)")
                    .build()
            )
        }
        .addInterceptor(httpLoggingInterceptor("APKPure"))
        .build()

    private val apkPureApi = Retrofit.Builder()
        .client(apkPureClient)
        .baseUrl("https://tapi.pureapk.com/")
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(ApkPureApi::class.java)

    /** One hop only: APKPure's direct endpoint answers with the file URL in its Location. */
    private val apkPureDirectClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(AdGuardDns)
        .cookieJar(SessionCookies)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", browserUserAgent)
                    .build()
            )
        }
        .addInterceptor(httpLoggingInterceptor("APKPure"))
        .build()

    /** Uptodown's app API bypasses its Turnstile page; the parser keeps HTML as fallback. */
    private val uptodownApi = UptodownMobileApi(
        OkHttpClient.Builder()
            .dns(AdGuardDns)
            .cookieJar(SessionCookies)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    )

    private val aptoideApi = Retrofit.Builder()
        .client(client)
        .baseUrl("https://ws75.aptoide.com/api/7/")
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(AptoideApi::class.java)

    private val apkMirrorApi = Retrofit.Builder()
        .client(client)
        .baseUrl("https://www.apkmirror.com/")
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(ApkMirrorApi::class.java)

    private val sourceTextFetcher = OkHttpSourceTextFetcher(
        client,
        // APKMirror used to get a 2.5s gap after each request, which dominated
        // its page walks. Keep the normal 800ms pace and let the fetcher retry
        // a 429 once instead.
        hostGapsMillis = mapOf("www.apkmirror.com" to APKMIRROR_REQUEST_GAP_MS)
    )

    private val sourcePrefetch = SourcePrefetch(
        fetcher = sourceTextFetcher,
        apkPureApi = apkPureApi,
        uptodownApi = uptodownApi,
        isSourceEnabled = { source -> source !in effectiveDisabledSources }
    )

    private val parsers: Map<DownloadSource, ApkSourceParser> by lazy {
        val playHttpClient =
            PlayHttpClient(Cache(File(cacheDir, "play-cache"), 64L * 1024L * 1024L))
        val parserContext = SourceParserContext(
            fetcher = sourceTextFetcher,
            apkPureApi = apkPureApi,
            aptoideApi = aptoideApi,
            uptodownApi = uptodownApi,
            prefetch = sourcePrefetch,
            apkMirrorApi = apkMirrorApi,
            // Read through the settings each time, so flipping the switch takes effect on
            // the next request instead of needing a restart.
            resolveViaMorphe = { request ->
                if (helperSettings.useMorpheResolver) MorpheResolver.resolve(request) else null
            },
            isSourceEnabled = { source -> source !in effectiveDisabledSources },
            // APKPure's direct endpoint names the file itself in one hop.
            resolveRedirect = { url ->
                apkPureDirectClient.newCall(
                    Request.Builder().url(url).head().build()
                ).execute().use { response -> response.header("Location") }
            }
        )
        val apkMirrorParser = ApkMirrorParser(parserContext)
        val uptodownParser = UptodownParser(parserContext)
        val apkPureParser = ApkPureParser(parserContext)
        val apkCubeParser = ApkCubeParser(parserContext)
        val aptoideParser = AptoideParser(parserContext)
        listOf(
            apkMirrorParser,
            uptodownParser,
            apkPureParser,
            apkCubeParser,
            aptoideParser,
            MorpheLinkParser(
                ctx = parserContext,
                delegates = listOf(
                    apkMirrorParser,
                    uptodownParser,
                    apkPureParser,
                    apkCubeParser,
                    aptoideParser
                )
            ),
            AuroraParser(parserContext, playHttpClient, this)
        ).associateBy { it.source }
    }

    private var request by mutableStateOf<HelperRequest?>(null)
    private var uiState by mutableStateOf<UiState>(UiState.Idle)
    private var helperSettings by mutableStateOf(HelperSettings())
    private var installedPackageRefreshToken by mutableIntStateOf(0)
    private var requestResetToken by mutableIntStateOf(0)
    private var openTrackingToken by mutableIntStateOf(0)
    private var showUpdates by mutableStateOf(false)
    private var updateRefreshToken by mutableIntStateOf(0)
    private var launchAvailableUpdate by mutableStateOf<UpdateInfo?>(null)
    private var openReleaseToken by mutableIntStateOf(0)
    private var releaseNavigationOpen by mutableStateOf(false)
    private val historyTimeFormat = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    private var pendingDownload: PendingDownload? = null

    // Source picked from the download screen; the next Cancelled event starts it.
    private var pendingSwitchSource: DownloadSource? = null
    private var pendingSwitchManualEntry: ManualSourceEntry? = null

    // The file the current download was fetching, kept so a source switch can
    // resolve the same version mode and variant instead of starting over from
    // whatever the new source lists first.
    private var activeDownloadCandidate: DownloadCandidate? = null
    private var pendingSwitchTarget: DownloadCandidate? = null
    private var pendingSwitchOption: CandidateOption? = null
    private var pendingSwitchJob: Job? = null
    private var switchCandidatePrompt by mutableStateOf<SwitchCandidatePrompt?>(null)

    // Non-null while the in-app browser is open for a candidate whose source
    // needs a real browser to reach the APK download.
    private var captchaBrowser by mutableStateOf<DownloadCandidate?>(null)

    // Set when a repeat request matches previous downloads that still exist;
    // the user picks one to reuse or chooses to download a fresh copy.
    private var reuseOffer by mutableStateOf<List<ReuseOption>?>(null)
    private var selectedPagerPage by mutableIntStateOf(0)
    private var failedAttempts by mutableStateOf<Set<FailedAttempt>>(emptySet())
    private var lastFailureMessage by mutableStateOf<String?>(null)
    private var lastFailureOption by mutableStateOf<CandidateOption?>(null)

    // Set while Retry all / Retry failed sources is walking sources and
    // downloading. Fast Mode failures keep using fastModeActive instead.
    private var autoRetryActive = false
    private var autoRetryQueue: MutableList<FailedAttempt>? = null
    private var autoRetryTarget: DownloadCandidate? = null
    private sealed interface FastModeTarget {
        data class Provider(val source: DownloadSource) : FastModeTarget
        data class ManualLink(val entry: ManualSourceEntry) : FastModeTarget
    }

    private var fastModeActive = false
    private var fastModeQueue: MutableList<FastModeTarget>? = null
    /** Sources this Fast Mode run started with, so the plain pass can walk them again. */
    private var fastModeSourceOrder: List<FastModeTarget> = emptyList()
    /** Split requests walk every source for a split archive before a plain APK. */
    private var splitPass: SplitSearchPass = SplitSearchPass.PLAIN
    /** Changes whenever a new Fast Mode run starts, so a lookup from an older run can tell. */
    private var fastModeRunId = 0
    /** Epoch of a download whose request a newer request replaced (see retireFastModeForReplacedRequest). */
    private var retiredDownloadEpoch: Long? = null
    /**
     * True once this Fast Mode run knows the answer for at least one source: a lookup that
     * finished without failing, or a cached or preflight miss. A browser-only source (Play)
     * checks nothing, so it does not count.
     */
    private var anyLookupCompleted = false
    /** True once a Fast Mode source lookup in this run failed (sign-in, blocked page, ...). */
    private var anyLookupFailed = false
    private var fastModeDecision: CompletableDeferred<FastModeChoice?>? = null

    // ALWAYS_ASK: which version the user picked for the current request.
    private var fastModeVersionDecision: CompletableDeferred<FastModePolicy?>? = null

    // Effective policy for the current run (chosen interactively for ALWAYS_ASK).
    private var fastModeRunPolicy = FastModePolicy.REQUESTED

    /**
     * The effective disabled-source set.  If the user disables *every*
     * source, Play Store is forced back on so the app always has at least
     * one fallback source available.
     */
    private val effectiveDisabledSources: Set<DownloadSource>
        get() {
            val disabled = helperSettings.disabledSources
            return if (disabled.size >= DownloadSource.entries.size) {
                // All sources disabled – keep Play Store as the sole fallback.
                disabled - DownloadSource.PLAY
            } else {
                disabled
            }
        }
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> startPendingDownload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installAndroidHelperPlatform()
        DownloadJobManager.liveHelperTaskId = taskId
        restoreAndPersistRateLimiter()
        helperSettings = loadHelperSettings()
        request = HelperRequest.from(intent)?.withDeviceDpi(
            resources.displayMetrics.densityDpi,
            helperSettings.preferDensitySpecificVariants
        )?.withRunningFormFactor(runningDeviceFormFactor(this))
        if (intent?.getBooleanExtra(UpdateManager.EXTRA_OPEN_UPDATES, false) == true) {
            releaseNavigationOpen = true
            openReleaseToken++
        }
        val launchIntent = intent
        if (launchIntent?.getBooleanExtra(EXTRA_OPEN_TRACKING, false) == true) {
            launchIntent.removeExtra(EXTRA_OPEN_TRACKING)
            if (!helperSettings.hideTracking) openTrackingToken++
        }
        TrackingCheckScheduler.sync(applicationContext)
        // Single launch update check: handles notifications / silent Shizuku installs
        // and feeds the in-app prompt result to HelperStandaloneContent so it never
        // runs a duplicate checkOnLaunch call.
        lifecycleScope.launch {
            launchAvailableUpdate = UpdateManager.checkOnLaunch(applicationContext)
        }
        startRequestLog(request)
        lifecycleScope.launch(Dispatchers.IO) {
            val freed = cleanupDownloads(helperSettings)
            if (freed > 0L) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_cleared_old_downloads, freed.formatBytes()),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
        lifecycleScope.launch {
            DownloadJobManager.events.collect(::handleDownloadEvent)
        }
        if (deliverPendingResultIfPresent(request)) return
        val activeRequest = request
        if (activeRequest != null) {
            offerExistingDownloadIfPresent(activeRequest)
            loadCandidates(resetPagerPage = true)
            if (reuseOffer == null) startFastModeIfEnabled(activeRequest)
        }

        setContent {
            var isSettingsSubpageOpen by remember { mutableStateOf(false) }
            var activeSettingsCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
            var showSourcesScreen by rememberSaveable { mutableStateOf(false) }
            var showRequestsScreen by rememberSaveable { mutableStateOf(false) }
            var showTrackingScreen by rememberSaveable { mutableStateOf(false) }
            var selectedArchiveApp by remember { mutableStateOf<ArchiveApp?>(null) }
            var lastSelectedArchiveApp by remember { mutableStateOf<ArchiveApp?>(null) }
            if (selectedArchiveApp != null) {
                lastSelectedArchiveApp = selectedArchiveApp
            }
            var selectedStoredApk by remember { mutableStateOf<StoredApkCardItem?>(null) }
            var lastSelectedStoredApk by remember { mutableStateOf<StoredApkCardItem?>(null) }
            if (selectedStoredApk != null) {
                lastSelectedStoredApk = selectedStoredApk
            }

            // --- FIX: Holds the category on screen during the exit animation ---
            var lastActiveCategory by remember { mutableStateOf<SettingsCategory?>(null) }
            if (activeSettingsCategory != null) {
                lastActiveCategory = activeSettingsCategory
            }
            LaunchedEffect(requestResetToken) {
                if (requestResetToken > 0) {
                    activeSettingsCategory = null
                    selectedArchiveApp = null
                    selectedStoredApk = null
                    showRequestsScreen = false
                }
            }
            LaunchedEffect(openTrackingToken) {
                if (openTrackingToken > 0 && !helperSettings.hideTracking) {
                    activeSettingsCategory = null
                    selectedArchiveApp = null
                    selectedStoredApk = null
                    showSourcesScreen = false
                    showRequestsScreen = false
                    showTrackingScreen = true
                    showUpdates = false
                }
            }
            // Update notifications and other release entry points open Info's
            // Release section, which holds the update check and install actions.
            LaunchedEffect(openReleaseToken) {
                if (openReleaseToken > 0) {
                    showUpdates = false
                    showSourcesScreen = false
                    showRequestsScreen = false
                    showTrackingScreen = false
                    selectedArchiveApp = null
                    selectedStoredApk = null
                    activeSettingsCategory = SettingsCategory.HELP_INFO
                }
            }

            // If a feature was turned off while its overlay is open, dismiss it.
            LaunchedEffect(helperSettings.hideTracking) {
                if (helperSettings.hideTracking) showTrackingScreen = false
            }
            LaunchedEffect(helperSettings.hideFindAppsTab, helperSettings.hideRequestsButton) {
                if (helperSettings.hideFindAppsTab || helperSettings.hideRequestsButton) {
                    showRequestsScreen = false
                }
            }

            val focusManager = LocalFocusManager.current
            LaunchedEffect(showUpdates) {
                if (showUpdates) focusManager.clearFocus(force = true)
            }
            HelperTheme(
                themeMode = helperSettings.themeMode,
                themeStyle = helperSettings.themeStyle,
                pureBlackTheme = helperSettings.pureBlackTheme,
                accentColorHex = helperSettings.customAccentColor,
                blurEnabled = helperSettings.blurEffects
            ) {
              DialogLayerHost {
                Box(modifier = Modifier.fillMaxSize()) {
                    val captcha = captchaBrowser
                    if (captcha != null) {
                        CaptchaBrowserScreen(
                            candidate = captcha,
                            request = request,
                            requiredAppName = request?.appName,
                            requiredVersion = request?.requestedVersionName,
                            onClose = ::closeCaptchaBrowser,
                            onDownloadCaptured = ::onBrowserDownloadCaptured,
                            onBuildMismatch = ::onBrowserBuildMismatch,
                            onChallengeTimeout = ::onBrowserChallengeTimeout
                        )
                    } else {
                        val backgroundModifier =
                            if (showUpdates || activeSettingsCategory != null || showSourcesScreen || showRequestsScreen || showTrackingScreen || selectedArchiveApp != null || selectedStoredApk != null) {
                                Modifier
                                    .focusProperties { canFocus = false }
                                    .clearAndSetSemantics {}
                            } else {
                                Modifier
                            }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(backgroundModifier)
                        ) {
                            HomePagerScreen(
                                requestResetToken = requestResetToken,
                                hideFindApps = helperSettings.hideFindAppsTab,
                                animatedBackground = helperSettings.animatedBackground,
                                findAppsContent = { bottomBarHeight ->
                                    AppBrowserScreen(
                                        hideStats = helperSettings.hideFindAppsStats,
                                        hideCommunityNotice = helperSettings.hideCommunityNotice,
                                        hideRequests = helperSettings.hideRequestsButton,
                                        useGradientCards = helperSettings.useGradientCardColors,
                                        bottomContentPadding = if (bottomBarHeight > 0.dp) {
                                            bottomBarHeight + 24.dp
                                        } else {
                                            160.dp
                                        },
                                        onBack = null,
                                        onOpenRequests = { showRequestsScreen = true },
                                        onOpenApp = { selectedArchiveApp = it }
                                    )
                                },
                                homeContent = { bottomBarHeight ->
                                    HelperScreen(
                                        request = request,
                                        state = uiState,
                                        settings = helperSettings,
                                        virusTotalApiKey = if (helperSettings.virusTotalEnabled) {
                                            helperSettings.virusTotalApiKey
                                        } else {
                                            ""
                                        },
                                        logs = AppLog.entries,
                                        installedPackageRefreshToken = installedPackageRefreshToken,
                                        requestResetToken = requestResetToken,
                                        selectedPagerPage = selectedPagerPage,
                                        onPagerPageChanged = { selectedPagerPage = it },
                                        onSettingsChange = ::updateHelperSettings,
                                        onOpenUpdates = { showUpdates = true },
                                        launchAvailableUpdate = launchAvailableUpdate,
                                        suppressUpdatePrompt = releaseNavigationOpen ||
                                            activeSettingsCategory == SettingsCategory.HELP_INFO ||
                                            showUpdates,
                                        onRefresh = { loadCandidates() },
                                        canRetryFailedSources = failedAttempts.isNotEmpty(),
                                        onRetryAll = ::retryAllSources,
                                        onRetryFailedSources = ::retryFailedSources,
                                        onCopyFailureDetails = ::copyFailureDetails,
                                        onResolve = ::resolveCandidates,
                                        onDownload = ::downloadAndReturn,
                                        onPickDownloadedFile = ::returnPickedFile,
                                        onUseInstalledApp = ::returnInstalledApp,
                                        onVersionHistory = ::loadVersionHistory,
                                        onDownloadVersion = ::downloadVersion,
                                        onCancel = {
                                            appendLog("Query canceled by user.", LogLevel.Warning)
                                            setResult(Activity.RESULT_CANCELED)
                                            finish()
                                        },
                                        onCancelDownload = ::cancelDownload,
                                        onPauseDownload = ::pauseDownload,
                                        onResumeDownload = ::resumeDownload,
                                        onSwitchDownloadSource = ::switchDownloadSource,
                                        manualSources = remember(request?.packageName, PinnedSourcesStore.changeToken) {
                                            request?.let {
                                                PinnedSourcesStore.allManualForPackage(this@MainActivity, it.packageName)
                                            }.orEmpty()
                                        },
                                        lockedSource = remember(request?.packageName, PinnedSourcesStore.changeToken) {
                                            request?.let {
                                                PinnedSourcesStore.activeLockedForPackage(this@MainActivity, it.packageName)
                                            }
                                        },
                                        onSwitchManualSource = ::switchToManualEntry,
                                        onSkipScanWait = { VirusTotalScanner.rateLimiter.requestSkip() },
                                        onCancelFastMode = ::cancelFastMode,
                                        onUseFastModeMismatch = { fastModeChoose(FastModeChoice.USE) },
                                        onSkipFastModeMismatch = { fastModeChoose(FastModeChoice.NEXT) },
                                        onChooseVersion = ::fastModeChooseVersion,
                                        onOpenMorphe = ::openMorpheManager,
                                        onOpenTracking = { showTrackingScreen = true },
                                        hideTracking = helperSettings.hideTracking,
                                        onOpenStoredItem = { selectedStoredApk = it },
                                        onStoredItemsLoaded = { loaded ->
                                            selectedStoredApk = selectedStoredApk?.let { current ->
                                                loaded.firstOrNull { it.id == current.id } ?: current
                                            }
                                        },
                                        onSolveCaptcha = ::openCaptchaBrowser,
                                        onFormatToggle = ::toggleRequestedFileKind,
                                        onProceedAfterScan = ::proceedAfterScan,
                                        onCancelAfterScan = ::cancelAfterScan,
                                        onRescanAfterScan = ::rescanAfterScan,
                                        onSkipScan = ::skipScanAndHandoff
                                    )
                                },
                                settingsContent = { bottomBarHeight ->
                                    SettingsPage(
                                        versionName = BuildConfig.VERSION_NAME,
                                        settings = helperSettings,
                                        onSettingsChange = ::updateHelperSettings,
                                        onOpenUpdates = { showUpdates = true },
                                        onOpenCategory = { activeSettingsCategory = it },
                                        refreshToken = updateRefreshToken
                                    )
                                },
                                navigationCovered = {
                                    request != null && (
                                        uiState is UiState.Idle ||
                                            uiState is UiState.Loading ||
                                            uiState is UiState.Ready ||
                                            uiState is UiState.Downloading ||
                                            uiState is UiState.FastMode ||
                                            uiState is UiState.Error ||
                                            uiState is UiState.ScanAsk ||
                                            uiState is UiState.ScanResult
                                    )
                                }
                            )
                        }
                    }

                    val offer = reuseOffer
                    if (offer != null) {
                        ReuseOfferDialog(
                            options = offer,
                            onUseExisting = ::useReuseOffer,
                            onDownloadNew = {
                                reuseOffer = null
                                request?.let(::startFastModeIfEnabled)
                            }
                        )
                    }

                    val manualValidationMismatch by DownloadJobManager.pendingMismatch.collectAsState()
                    manualValidationMismatch?.let { mismatch ->
                        val currentRequest = request
                        AppAlertDialog(
                            onDismissRequest = {
                                DownloadJobManager.clearPendingMismatch(deleteFile = true)
                                if (currentRequest != null) {
                                    uiState = UiState.Ready(initialCandidateResult(currentRequest))
                                }
                            },
                            title = {
                                Text(
                                    text = stringResource(R.string.manual_mismatch_title),
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            text = {
                                val reqLabel = currentRequest?.requestedVersionLabel ?: "requested version"
                                val reqCode = currentRequest?.versionCodeSummary ?: "?"
                                val foundText = when {
                                    mismatch.foundVersionName != null && mismatch.foundVersionCode != null ->
                                        "${mismatch.foundVersionName} (build ${mismatch.foundVersionCode})"
                                    mismatch.foundVersionName != null ->
                                        mismatch.foundVersionName
                                    else ->
                                        "build ${mismatch.foundVersionCode ?: "unknown"}"
                                }
                                Text(
                                    "Requested $reqLabel (build $reqCode), but ${mismatch.candidate.displaySourceLabel} downloaded $foundText."
                                )
                            },
                            confirmButton = {
                                DialogButton(
                                    text = stringResource(R.string.manual_mismatch_continue),
                                    onClick = {
                                        if (currentRequest != null &&
                                            mismatch.candidate.packageName == currentRequest.packageName
                                        ) {
                                            val serviceIntent = Intent(this@MainActivity, DownloadService::class.java)
                                                .setAction(ACTION_ACCEPT_MISMATCH)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                startForegroundService(serviceIntent)
                                            } else {
                                                startService(serviceIntent)
                                            }
                                        } else {
                                            DownloadJobManager.clearPendingMismatch(deleteFile = true)
                                            appendLog(
                                                "Ignored mismatch decision for a different request.",
                                                LogLevel.Warning
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            dismissButton = {
                                DialogButton(
                                    text = stringResource(R.string.manual_mismatch_other_source),
                                    onClick = {
                                        DownloadJobManager.clearPendingMismatch(deleteFile = true)
                                        if (currentRequest != null) {
                                            uiState = UiState.Ready(initialCandidateResult(currentRequest))
                                        }
                                    },
                                    filled = false,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        )
                    }

                    // --- OVERLAY FOR SETTINGS SUBPAGE ---
                    AnimatedVisibility(
                        visible = activeSettingsCategory != null,
                        enter = AppAnimations.pushEnter,
                        exit = AppAnimations.pushExit
                    ) {
                        val category = lastActiveCategory
                        if (category != null) {
                            PushedScreen {
                                if (category == SettingsCategory.MANUAL_LOCKED_SOURCES) {
                                    ManualLockedSourcesScreen(
                                        settings = helperSettings,
                                        onBack = { activeSettingsCategory = null }
                                    )
                                } else {
                                    val settingsDetailScrollState = rememberScrollState()
                                    SettingsPageDetail(
                                        title = stringResource(category.titleRes),
                                        onBack = {
                                            if (activeSettingsCategory == SettingsCategory.HELP_INFO) {
                                                releaseNavigationOpen = false
                                            }
                                            activeSettingsCategory = null
                                        },
                                        scrollState = settingsDetailScrollState
                                    ) {
                                        when (category) {
                                            SettingsCategory.SOURCES -> SourcesSettingsScreen(
                                                settings = helperSettings,
                                                onSettingsChange = ::updateHelperSettings,
                                                parentScrollState = settingsDetailScrollState
                                            )
                                            SettingsCategory.MANUAL_LOCKED_SOURCES -> Unit

                                        SettingsCategory.APPEARANCE -> AppearanceTabContent(
                                            settings = helperSettings,
                                            onSettingsChange = ::updateHelperSettings
                                        )

                                        SettingsCategory.CUSTOMIZATION -> CustomizationTabContent(
                                            settings = helperSettings,
                                            onSettingsChange = ::updateHelperSettings
                                        )

                                        SettingsCategory.DOWNLOADS -> SystemTabContent(
                                            settings = helperSettings,
                                            onSettingsChange = ::updateHelperSettings
                                        )

                                        SettingsCategory.NETWORK -> AdvancedTabContent(
                                            settings = helperSettings,
                                            onSettingsChange = ::updateHelperSettings
                                        )

                                        SettingsCategory.VIRUSTOTAL -> VirusTotalTabContent(
                                            settings = helperSettings,
                                            onSettingsChange = ::updateHelperSettings
                                        )

                                        SettingsCategory.HISTORY -> HistoryTabContent()

                                        SettingsCategory.REQUEST_LOGS -> RequestLogsTabContent()

                                        SettingsCategory.HELPER_DETAILS -> HelperDetailsTabContent(
                                            onOpenUpdates = {
                                                activeSettingsCategory = SettingsCategory.HELP_INFO
                                            }
                                        )

                                        SettingsCategory.HELP_INFO -> HelpInfoTabContent(
                                            settings = helperSettings,
                                            refreshToken = updateRefreshToken
                                        )
                                    }
                                    }
                                }
                            }
                        }
                    }

                    // --- OVERLAY FOR TRACKING ---
                    AnimatedVisibility(
                        visible = showTrackingScreen,
                        enter = AppAnimations.pushEnter,
                        exit = AppAnimations.pushExit
                    ) {
                        PushedScreen {
                            AppBrowserScreen(
                                trackedOnly = true,
                                hideStats = true,
                                hideCommunityNotice = true,
                                useGradientCards = helperSettings.useGradientCardColors,
                                bottomContentPadding = 96.dp,
                                onBack = { showTrackingScreen = false },
                                onOpenApp = { selectedArchiveApp = it }
                            )
                        }
                    }

                    // --- OVERLAY FOR REQUESTS ---
                    AnimatedVisibility(
                        visible = showRequestsScreen,
                        enter = AppAnimations.pushEnter,
                        exit = AppAnimations.pushExit
                    ) {
                        PushedScreen {
                            RequestsScreen(
                                bottomContentPadding = 96.dp,
                                onBack = { showRequestsScreen = false }
                            )
                        }
                    }

                    // --- OVERLAY FOR FIND APPS DETAIL ---
                    AnimatedVisibility(
                        visible = selectedArchiveApp != null,
                        enter = AppAnimations.pushEnter,
                        exit = AppAnimations.pushExit
                    ) {
                        val appDetail = lastSelectedArchiveApp
                        if (appDetail != null) {
                            val context = LocalContext.current
                            val isInstalled = remember(appDetail.packageName) {
                                context.isPackageInstalled(appDetail.packageName)
                            }
                            PushedScreen {
                                AppDetailScreen(
                                    app = appDetail,
                                    installed = isInstalled,
                                    useGradientHeader = helperSettings.useGradientCardColors,
                                    onBack = { selectedArchiveApp = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    // --- OVERLAY FOR HELPER DOWNLOADED APK DETAIL ---
                    AnimatedVisibility(
                        visible = selectedStoredApk != null,
                        enter = AppAnimations.pushEnter,
                        exit = AppAnimations.pushExit
                    ) {
                        val storedItem = lastSelectedStoredApk
                        if (storedItem != null) {
                            PushedScreen {
                                StoredAppDetailScreen(
                                    item = storedItem,
                                    useGradientHeader = helperSettings.useGradientCardColors,
                                    onOpenFile = { target ->
                                        val open = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(target.uri, fileNameMimeType(target.fileName))
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching { startActivity(open) }
                                    },
                                    onOpenFolder = { target ->
                                        val authority = target.uri.authority.orEmpty()
                                        // A saved copy in a custom folder is a SAF document URI (any
                                        // writable provider). MediaStore and FileProvider URIs are not.
                                        val isCustom = runCatching {
                                            DocumentsContract.isDocumentUri(this@MainActivity, target.uri)
                                        }.getOrDefault(false)

                                        // Tree the copy was saved under, taken from the saved URI itself so
                                        // a later change of the custom folder cannot redirect it. The
                                        // current custom tree is only a fallback on the same provider.
                                        val folderTree: Uri? = if (!isCustom) {
                                            null
                                        } else if (runCatching { DocumentsContract.isTreeUri(target.uri) }.getOrDefault(false)) {
                                            target.uri
                                        } else {
                                            helperSettings.downloadCustomTreeUri
                                                .takeIf { it.isNotBlank() }
                                                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                                                ?.takeIf { it.authority == authority }
                                        }
                                        val folderDocId: String? = folderTree
                                            ?.let { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull() }
                                            ?.takeIf { it.isNotBlank() }

                                        // Folder of a normal Downloads copy: read from the stored item,
                                        // default folder only when it cannot be resolved.
                                        val downloadsRelative = if (isCustom) null else savedDownloadsRelativePath(target.uri)

                                        val folderUri: Uri? = if (isCustom) {
                                            if (folderTree != null && folderDocId != null) {
                                                runCatching {
                                                    DocumentsContract.buildDocumentUriUsingTree(folderTree, folderDocId)
                                                }.getOrNull()
                                            } else null
                                        } else {
                                            DocumentsContract.buildDocumentUri(
                                                "com.android.externalstorage.documents",
                                                "primary:$downloadsRelative"
                                            )
                                        }

                                        // Real path only where the document ID is a path (primary external storage)
                                        val realFolderPath: String? = if (isCustom) {
                                            folderDocId
                                                ?.takeIf {
                                                    authority == "com.android.externalstorage.documents" &&
                                                        it.startsWith("primary:", ignoreCase = true)
                                                }
                                                ?.substringAfter(':')
                                                ?.trim('/')
                                                ?.let { rel ->
                                                    val base = android.os.Environment.getExternalStorageDirectory().absolutePath
                                                    if (rel.isEmpty()) base else "$base/$rel"
                                                }
                                        } else {
                                            "${android.os.Environment.getExternalStorageDirectory().absolutePath}/$downloadsRelative"
                                        }

                                        val fileManagerPackages = listOf(
                                            "com.sec.android.app.myfiles",
                                            "com.google.android.apps.nbu.files",
                                            "com.mi.android.globalFileexplorer",
                                            "com.oneplus.filemanager",
                                            "com.coloros.filemanager",
                                            "com.oplus.filemanager",
                                            "com.vivo.easyshare",
                                            "com.android.fileexplorer"
                                        )

                                        var opened = false

                                        // 1. Samsung My Files direct folder path intent (works for both Downloads and primary custom folders)
                                        if (realFolderPath != null) {
                                            val samsungIntent = Intent("samsung.myfiles.intent.action.LAUNCH_MY_FILES").apply {
                                                putExtra("samsung.myfiles.intent.extra.START_PATH", realFolderPath)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            opened = runCatching { startActivity(samsungIntent) }.isSuccess
                                        }

                                        // 2. Open exact folder URI directly in Google Files / OEM file managers
                                        if (!opened && folderUri != null) {
                                            for (pkg in fileManagerPackages) {
                                                val dirIntent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(folderUri, DocumentsContract.Document.MIME_TYPE_DIR)
                                                    setPackage(pkg)
                                                    addFlags(
                                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                            Intent.FLAG_ACTIVITY_NEW_TASK
                                                    )
                                                }
                                                if (runCatching { startActivity(dirIntent) }.isSuccess) {
                                                    opened = true
                                                    break
                                                }
                                            }
                                        }

                                        // 3. System directory viewer (opens the exact folder in DocumentsUI / Files rather than dropping to home screen)
                                        if (!opened && folderUri != null) {
                                            opened = runCatching {
                                                startActivity(
                                                    Intent(Intent.ACTION_VIEW)
                                                        .setDataAndType(folderUri, DocumentsContract.Document.MIME_TYPE_DIR)
                                                        .addFlags(
                                                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                                Intent.FLAG_ACTIVITY_NEW_TASK
                                                        )
                                                )
                                            }.isSuccess
                                        }

                                        // 4. Final fallback: launch file manager app or system Downloads
                                        if (!opened) {
                                            val launchFileManager = fileManagerPackages
                                                .asSequence()
                                                .mapNotNull { packageManager.getLaunchIntentForPackage(it) }
                                                .firstOrNull()
                                            opened = launchFileManager != null && runCatching {
                                                startActivity(launchFileManager.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }.isSuccess
                                        }
                                        if (!opened) {
                                            runCatching {
                                                startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
                                            }
                                        }
                                    },
                                    onExportFile = { target ->
                                        lifecycleScope.launch(Dispatchers.IO) {
                                            val result = runCatching {
                                                val dir = File(cacheDir, "export_tmp/${UUID.randomUUID()}").apply { mkdirs() }
                                                val tmp = File(dir, target.fileName)
                                                try {
                                                    contentResolver.openInputStream(target.uri)?.use { input ->
                                                        tmp.outputStream().use { input.copyTo(it) }
                                                    } ?: error(getString(R.string.download_err_could_not_read_file))
                                                    copyToDownloads(tmp)
                                                } finally {
                                                    runCatching { dir.deleteRecursively() }
                                                }
                                            }
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    if (result.isSuccess) getString(R.string.export_success)
                                                    else getString(R.string.export_failed, result.exceptionOrNull()?.message),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    onShareFile = { target ->
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = fileNameMimeType(target.fileName)
                                            putExtra(Intent.EXTRA_STREAM, target.uri)
                                            clipData = ClipData.newUri(contentResolver, target.fileName, target.uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching {
                                            startActivity(Intent.createChooser(share, getString(R.string.helper_share_file, target.fileName)))
                                        }
                                    },
                                    onDeleteFile = { target ->
                                        lifecycleScope.launch {
                                            val deleted = withContext(Dispatchers.IO) {
                                                deleteStoredApkFromEverywhere(applicationContext, target)
                                            }
                                            if (deleted) {
                                                DownloadHistoryStore.removeByUris(
                                                    context = applicationContext,
                                                    uris = setOf(target.id)
                                                )
                                                selectedStoredApk = null
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    getString(R.string.settings_history_deleted_single, target.fileName),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    getString(R.string.settings_history_delete_failed_single, target.fileName),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    onBack = { selectedStoredApk = null },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    // --- OVERLAY FOR UPDATES ---
                    AnimatedVisibility(
                        visible = showUpdates,
                        enter = AppAnimations.pushEnter,
                        exit = AppAnimations.pushExit
                    ) {
                        PushedScreen {
                            UpdateScreen(
                                settings = helperSettings,
                                onSettingsChange = ::updateHelperSettings,
                                refreshToken = updateRefreshToken,
                                onBack = { showUpdates = false }
                            )
                        }
                    }
                    val switchPrompt = switchCandidatePrompt
                    if (switchPrompt != null) {
                        SwitchCandidateDialog(
                            prompt = switchPrompt,
                            onChoose = ::chooseSwitchCandidate,
                            onDismiss = { switchCandidatePrompt = null }
                        )
                    }
                }
              }
            }
        }
    }

    /** Folder (relative to external storage) a Downloads copy actually lives in. */
    private fun savedDownloadsRelativePath(uri: Uri): String {
        val default = downloadsCopyRelativePath()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            uri.authority != android.provider.MediaStore.AUTHORITY
        ) return default
        return runCatching {
            contentResolver.query(
                uri,
                arrayOf(android.provider.MediaStore.MediaColumns.RELATIVE_PATH),
                null,
                null,
                null
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()?.trim('/')?.takeIf { it.isNotBlank() } ?: default
    }

    override fun onResume() {
        super.onResume()
        installedPackageRefreshToken++
        updateRefreshToken++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_TRACKING, false)) {
            intent.removeExtra(EXTRA_OPEN_TRACKING)
            if (!helperSettings.hideTracking) {
                openTrackingToken++
                showUpdates = false
            }
            installedPackageRefreshToken++
            return
        }
        if (intent.getBooleanExtra(UpdateManager.EXTRA_OPEN_UPDATES, false)) {
            showUpdates = false
            releaseNavigationOpen = true
            openReleaseToken++
            installedPackageRefreshToken++
            return
        }
        // singleTask routes a launcher tap (bare MAIN intent) to this
        // existing instance instead of creating a second task. Ignore it and
        // keep the in-flight request on screen: only a fresh Morphe request
        // replaces the current session.
        if (intent.action != DownloadHelperContract.ACTION_DOWNLOAD_ORIGINAL_APK) {
            // If no download/scan is actively running in the background, clear any
            // finished Morphe request session so returning via the launcher opens
            // the standalone screen with the bottom navigation bar visible.
            val hasActiveTransfer = DownloadJobManager.activeJob != null ||
                DownloadJobManager.pendingScan != null ||
                fastModeActive ||
                autoRetryActive
            if (!hasActiveTransfer && request != null) {
                request = null
                reuseOffer = null
                switchCandidatePrompt = null
                captchaBrowser = null
                uiState = UiState.Idle
            }
            installedPackageRefreshToken++
            return
        }
        val previousRequest = request
        DownloadJobManager.clearPendingMismatch(deleteFile = true)
        request = HelperRequest.from(intent)?.withDeviceDpi(
            resources.displayMetrics.densityDpi,
            helperSettings.preferDensitySpecificVariants
        )?.withRunningFormFactor(runningDeviceFormFactor(this))
        retireFastModeForReplacedRequest(previousRequest, request)
        requestResetToken++
        startRequestLog(request)
        val activeRequest = request
        if (activeRequest != null) {
            if (!deliverPendingResultIfPresent(activeRequest)) {
                offerExistingDownloadIfPresent(activeRequest)
                loadCandidates(resetPagerPage = true)
                if (reuseOffer == null) startFastModeIfEnabled(activeRequest)
            }
        } else {
            uiState = UiState.Idle
        }
        installedPackageRefreshToken++
    }

    private fun loadCandidates(resetPagerPage: Boolean = false) {
        val activeRequest = request ?: return
        val result = initialCandidateResult(activeRequest)
        if (resetPagerPage) {
            selectedPagerPage = preferredSourcePage(result.sourceGroups)
        }
        uiState = UiState.Ready(result)
        appendLog(
            "Ready. Manual links prepared for " +
                "${DownloadSource.entries.count { it !in effectiveDisabledSources }} sources."
        )
    }

    private fun preferredSourcePage(groups: List<SourceCandidateGroup>): Int {
        val preferred = helperSettings.preferredSource ?: return 0
        return groups
            .indexOfFirst { it.manualEntryId == null && it.source == preferred }
            .coerceAtLeast(0)
    }

    private fun resolveCandidates(source: DownloadSource, option: CandidateOption) {
        val activeRequest = request ?: return
        helperSettings.networkPolicy.blockReason(this)?.let { message ->
            appendLog(message, LogLevel.Warning)
            val state = ResolveState.Error(message)
            recordResolveState(source, option, state)
            updateResolveState(source, option, state)
            return
        }
        appendLog("Checking ${option.labelForLogs} from ${source.label}.")
        updateResolveState(source, option, ResolveState.Loading)
        lifecycleScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                resolveSourceSection(activeRequest, source, option)
            }
            logResolveOutcome(source, option, resolved)

            val state = resolved.notFoundMessage
                ?.takeIf { resolved.candidates.isEmpty() }
                ?.let { ResolveState.Done(emptyList()) }
                ?: resolved.errorMessage
                    ?.takeIf { resolved.candidates.isEmpty() }
                    ?.let { message ->
                        ResolveState.Error(
                            message = message,
                            fallbackCandidate = resolved.fallbackCandidate
                        )
                    }
                    // A source that cannot tell a TV, watch or car build from the phone
                    // build says so on its cards; phone and older requests are unchanged.
                    ?: ResolveState.Done(activeRequest.withFormFactorCaveats(resolved.candidates))
            recordResolveState(source, option, state)
            updateResolveState(source, option, state)
        }
    }

    private fun recordResolveState(
        source: DownloadSource,
        option: CandidateOption,
        state: ResolveState
    ) {
        val attempt = FailedAttempt(source, option)
        when (state) {
            is ResolveState.Error -> recordFailedAttempt(source, option)
            is ResolveState.Done -> failedAttempts = failedAttempts - attempt
            ResolveState.Idle,
            ResolveState.Loading -> Unit
        }
    }

    private fun recordFailedAttempt(
        source: DownloadSource,
        option: CandidateOption,
        manualEntryId: String? = null
    ) {
        if (manualEntryId != null) {
            failedAttempts = failedAttempts + FailedAttempt(source, CandidateOption.MANUAL, manualEntryId)
            return
        }
        val retryOption = if (option == CandidateOption.MANUAL) {
            defaultRetryOption()
        } else {
            option
        }
        failedAttempts = failedAttempts + FailedAttempt(source, retryOption)
        lastFailureOption = retryOption
    }

    private fun updateResolveState(
        source: DownloadSource,
        option: CandidateOption,
        state: ResolveState
    ) {
        val activeRequest = request ?: return
        val current = (uiState as? UiState.Ready)?.result ?: initialCandidateResult(activeRequest)
        uiState = UiState.Ready(current.withResolveState(source, option, state))
    }

    private fun showFailure(
        message: String,
        source: DownloadSource? = null,
        option: CandidateOption? = null,
        manualEntryId: String? = null
    ) {
        autoRetryActive = false
        autoRetryQueue = null
        autoRetryTarget = null
        lastFailureMessage = message
        if (source != null) {
            recordFailedAttempt(source, option ?: defaultRetryOption(), manualEntryId = manualEntryId)
        }
        uiState = UiState.Error(message)
    }

    private fun defaultRetryOption(): CandidateOption =
        if (request?.hasRequestedVersionRequest == true) {
            CandidateOption.REQUESTED
        } else {
            CandidateOption.LATEST
        }

    private fun retryAllSources() {
        val activeRequest = request ?: return
        val option = sequenceOf(
            activeDownloadCandidate?.option,
            lastFailureOption,
            defaultRetryOption()
        ).filterNotNull().first { it != CandidateOption.MANUAL }
        val providers = helperSettings.orderedSources
            .filter { it !in effectiveDisabledSources }
        val manuals = PinnedSourcesStore.allManualForPackage(this, activeRequest.packageName)
        val locked = PinnedSourcesStore.activeLockedForPackage(this, activeRequest.packageName)
        val attempts = PinnedSourcesStore.interleaveOrder(providers, manuals, locked).map { item ->
            when (item) {
                is PinnedSourcesStore.OrderItem.Provider -> FailedAttempt(item.source, option)
                is PinnedSourcesStore.OrderItem.Manual -> FailedAttempt(
                    DownloadSource.MORPHE_LINK,
                    CandidateOption.MANUAL,
                    item.entry.id
                )
            }
        }
        retrySources(attempts, getString(R.string.fast_mode_retry_label_all))
    }

    private fun retryFailedSources() {
        val attempts = failedAttempts.toList()
        if (attempts.isEmpty()) {
            Toast.makeText(this, R.string.no_failed_sources_to_retry, Toast.LENGTH_SHORT).show()
            return
        }
        retrySources(attempts, getString(R.string.fast_mode_retry_label_failed))
    }

    private fun retrySources(attempts: List<FailedAttempt>, label: String) {
        val activeRequest = request ?: return
        val unique = attempts
            .filter { it.manualEntryId != null || it.source !in effectiveDisabledSources }
            .distinct()
        if (unique.isEmpty()) return

        if (uiState is UiState.FastMode) {
            retryInFastMode(unique, label, activeRequest)
            return
        }
        retryNormally(unique, label, activeRequest)
    }

    private fun retryInFastMode(
        attempts: List<FailedAttempt>,
        label: String,
        activeRequest: HelperRequest
    ) {
        val providerSources = attempts.filter { it.manualEntryId == null }.map { it.source }.distinct()
        val manualIds = attempts.mapNotNull { it.manualEntryId }.toSet()
        if (providerSources.isEmpty() && manualIds.isEmpty()) return
        providerSources.forEach { source ->
            SourceNegativeCache.clear(this, source, activeRequest, CandidateOption.REQUESTED)
            SourceNegativeCache.clear(this, source, activeRequest, CandidateOption.LATEST)
        }
        autoRetryActive = false
        autoRetryQueue = null
        autoRetryTarget = null
        fastModeActive = true
        beginFastModeWalk(activeRequest, providerSources, manualIds)
        fastModeRunId++
        anyLookupCompleted = false
        anyLookupFailed = false
        failedAttempts = emptySet()
        lastFailureMessage = null
        lastFailureOption = null
        DownloadJobManager.clearEvent()
        val policy = if (fastModeRunPolicy == FastModePolicy.LATEST) {
            FastModePolicy.LATEST
        } else {
            FastModePolicy.REQUESTED
        }
        fastModeRunPolicy = policy
        val retryLabelList = buildList {
            if (manualIds.isNotEmpty()) add("manual link(s)")
            providerSources.forEach { add(it.label) }
        }
        appendLog(
            "Fast Mode retry for $label: " + retryLabelList.joinToString() + "."
        )
        uiState = UiState.FastMode(FastModeProgress(detail = getString(R.string.fast_mode_retrying, label)))
        lifecycleScope.launch {
            fastModeRun(activeRequest, policy)
        }
    }

    private fun retryNormally(
        attempts: List<FailedAttempt>,
        label: String,
        activeRequest: HelperRequest
    ) {
        autoRetryActive = true
        autoRetryQueue = attempts.toMutableList()
        autoRetryTarget = activeDownloadCandidate
        fastModeActive = false
        fastModeQueue = null
        failedAttempts = emptySet()
        lastFailureMessage = null
        lastFailureOption = null
        DownloadJobManager.clearEvent()
        appendLog(
            "Retrying $label: " +
                attempts.joinToString { "${it.source.label} ${it.option.labelForLogs}" } + "."
        )
        uiState = UiState.FastMode(
            FastModeProgress(
                title = getString(R.string.fast_mode_retrying_title),
                detail = getString(R.string.fast_mode_retrying, label)
            )
        )
        lifecycleScope.launch {
            retryNextNormally(activeRequest)
        }
    }

    private suspend fun retryNextNormally(activeRequest: HelperRequest) {
        val queue = autoRetryQueue ?: return
        while (autoRetryActive && queue.isNotEmpty()) {
            val attempt = queue.removeAt(0)
            val manualId = attempt.manualEntryId
            if (manualId != null) {
                val entry = PinnedSourcesStore.allManualForPackage(this, activeRequest.packageName)
                    .firstOrNull { it.id == manualId && it.enabled }
                if (entry == null) {
                    appendLog("Retry: manual source is no longer enabled or was removed.", LogLevel.Warning)
                    continue
                }
                val manualLabel = entry.appName.ifBlank { MANUAL_SOURCE_LABEL }
                appendLog("Retrying manual link $manualLabel (${entry.downloadUrl})…")
                uiState = UiState.FastMode(
                    FastModeProgress(
                        title = getString(R.string.fast_mode_retrying_title),
                        sourceLabel = manualLabel,
                        detail = getString(R.string.fast_mode_checking_source, manualLabel),
                        manualEntryId = entry.id
                    )
                )
                downloadAndReturn(manualDownloadCandidate(activeRequest, entry))
                return
            }
            if (attempt.source in effectiveDisabledSources) continue
            val option = when (attempt.option) {
                CandidateOption.LATEST,
                CandidateOption.REQUESTED -> attempt.option
                CandidateOption.MANUAL -> defaultRetryOption()
            }
            appendLog("Retrying ${attempt.source.label} for ${option.labelForLogs}…")
            uiState = UiState.FastMode(
                FastModeProgress(
                    title = getString(R.string.fast_mode_retrying_title),
                    sourceLabel = attempt.source.label,
                    detail = getString(R.string.fast_mode_checking_source, attempt.source.label)
                )
            )
            val outcome = withContext(Dispatchers.IO) {
                resolveSourceSection(activeRequest, attempt.source, option)
            }
            if (!autoRetryActive) return
            logResolveOutcome(attempt.source, option, outcome)

            val targetMatches = autoRetryTarget
                ?.let { target ->
                    matchingSourceSwitchCandidates(outcome.candidates, target, activeRequest)
                }
                .orEmpty()
            val candidate = targetMatches.singleOrNull()
                ?: retryCandidateForSource(outcome.candidates, activeRequest, option)
            if (candidate == null) {
                recordFailedAttempt(attempt.source, option)
                appendLog(
                    "Retry: ${attempt.source.label} did not offer a direct file.",
                    LogLevel.Warning
                )
                continue
            }
            appendLog(
                "Retry: downloading ${candidate.versionDisplay} from " +
                    "${attempt.source.label} (${candidate.fileKind.uppercase(Locale.US)})."
            )
            downloadAndReturn(candidate)
            return
        }

        if (!autoRetryActive) return
        autoRetryActive = false
        autoRetryQueue = null
        autoRetryTarget = null
        val message = getString(R.string.fast_mode_retry_failed, activeRequest.appName)
        appendLog("Retry failed: $message", LogLevel.Error)
        showFailure(message)
    }

    /**
     * Best direct file to start when a retry source has no exact match for the
     * failed target. Requested retries stay on the exact version and build;
     * latest retries prefer the newest candidate the source returned.
     */
    private fun retryCandidateForSource(
        candidates: List<DownloadCandidate>,
        request: HelperRequest,
        option: CandidateOption
    ): DownloadCandidate? {
        val direct = candidates.filter {
            it.directDownload && request.acceptsFormat(it.fileKind)
        }
        val usable = direct.filter {
            archMatchRank(it.variantLabel ?: it.variantTag, request.availableAbis) !=
                ARCH_RANK_MISMATCH
        }
        if (usable.isEmpty()) return null
        fun archRank(candidate: DownloadCandidate): Int =
            archMatchRank(candidate.variantLabel ?: candidate.variantTag, request.availableAbis)

        return when (option) {
            CandidateOption.REQUESTED -> usable
                .filter { candidate -> request.matchesRequestedVersionStrict(candidate) }
                .minWithOrNull(compareBy({ archRank(it) }, { it.sortIndex }))

            CandidateOption.LATEST -> usable
                .filter { candidate ->
                    candidate.versionName != null &&
                        (request.requestsVariantBuild || !candidate.hasVariantBuildMarker)
                }
                .maxWithOrNull(
                    Comparator { a, b ->
                        val byVersion = compareVersionNames(a.versionName, b.versionName)
                        if (byVersion != 0) byVersion else a.sortIndex.compareTo(b.sortIndex)
                    }
                )
                ?: usable.minWithOrNull(compareBy({ archRank(it) }, { it.sortIndex }))

            CandidateOption.MANUAL -> usable
                .minWithOrNull(compareBy({ archRank(it) }, { it.sortIndex }))
        }
    }

    private fun copyFailureDetails() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        if (clipboard == null) {
            Toast.makeText(this, R.string.toast_clipboard_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val details = buildString {
            lastFailureMessage?.let { message ->
                append("Failure: ").append(message).append("\n\n")
            }
            if (failedAttempts.isNotEmpty()) {
                append("Failed sources:\n")
                failedAttempts
                    .sortedBy { it.source.ordinal }
                    .forEach { attempt ->
                        append("- ").append(attempt.source.label)
                            .append(" (").append(attempt.option.labelForLogs).append(")\n")
                    }
                append("\n")
            }
            append(AppLog.exportText())
        }
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.failure_details_clipboard_label), details)
        )
        Toast.makeText(this, R.string.failure_details_copied, Toast.LENGTH_SHORT).show()
    }

    private fun loadVersionHistory(source: DownloadSource) {
        val activeRequest = request ?: return
        helperSettings.networkPolicy.blockReason(this)?.let { message ->
            appendLog(message, LogLevel.Warning)
            updateHistoryState(source, VersionHistoryState.Error(message))
            return
        }
        // Clear cached misses and in-flight/cached prefetch so Reload history fetches fresh data
        SourceNegativeCache.clear(this, source, activeRequest, CandidateOption.REQUESTED)
        SourceNegativeCache.clear(this, source, activeRequest, CandidateOption.LATEST)
        sourcePrefetch.cancel()

        updateHistoryState(source, VersionHistoryState.Loading)
        appendLog("Loading ${source.label} version history.")
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { resolveVersionHistory(activeRequest, source) }
            }
            result
                .onSuccess { candidates ->
                    appendLog("${source.label} version history loaded: ${candidates.size} versions.")
                    updateHistoryState(source, VersionHistoryState.Done(candidates))
                }
                .onFailure { error ->
                    val message = sourceFailureMessage(source, error)
                    appendLog(message, LogLevel.Error)
                    updateHistoryState(source, VersionHistoryState.Error(message))
                }
        }
    }

    private fun updateHistoryState(source: DownloadSource, state: VersionHistoryState) {
        val activeRequest = request ?: return
        val current = (uiState as? UiState.Ready)?.result ?: initialCandidateResult(activeRequest)
        uiState = UiState.Ready(current.withHistoryState(source, state))
    }

    private fun downloadVersion(candidate: DownloadCandidate) {
        val activeRequest = request ?: return
        val currentResult = (uiState as? UiState.Ready)?.result
            ?: initialCandidateResult(activeRequest)
        val candidateKey = candidate.identityKey()
        appendLog("Resolving ${candidate.versionDisplay} from ${candidate.source.label} for download...")
        // Keep the History list visible and show an inline spinner on this row's button
        // instead of replacing the screen with UiState.Loading.
        uiState = UiState.Ready(
            currentResult.setHistoryResolvingKey(
                source = candidate.source,
                candidateKey = candidateKey
            )
        )
        lifecycleScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                runCatching { resolveHistoryCandidate(activeRequest, candidate) }
            }
            val latestResult = (uiState as? UiState.Ready)?.result ?: currentResult
            resolved
                .onSuccess { direct ->
                    if (direct == null) {
                        val message =
                            "No direct download was available for ${candidate.versionDisplay} " +
                                "on ${candidate.source.label}. Open the version page manually."
                        appendLog(message, LogLevel.Warning)
                        uiState = UiState.Ready(
                            latestResult.markHistoryCandidateNoDirectDownload(
                                source = candidate.source,
                                candidateKey = candidateKey
                            )
                        )
                    } else {
                        uiState = UiState.Ready(
                            latestResult.setHistoryResolvingKey(
                                source = candidate.source,
                                candidateKey = null
                            )
                        )
                        downloadAndReturn(direct)
                    }
                }
                .onFailure { error ->
                    uiState = UiState.Ready(
                        latestResult.setHistoryResolvingKey(
                            source = candidate.source,
                            candidateKey = null
                        )
                    )
                    val message = downloadFailureMessage(candidate, error)
                    appendLog(message, LogLevel.Error)
                    showFailure(message, candidate.source, candidate.option)
                }
        }
    }

    private suspend fun resolveVersionHistory(
        request: HelperRequest,
        source: DownloadSource
    ): List<DownloadCandidate> =
        parsers[source]?.resolveHistory(request).orEmpty()

    private suspend fun resolveHistoryCandidate(
        request: HelperRequest,
        candidate: DownloadCandidate
    ): DownloadCandidate? =
        parsers[candidate.source]?.resolveHistoryCandidate(request, candidate)

    private fun startRequestLog(request: HelperRequest?) {
        DownloadJobManager.clearPendingMismatch(deleteFile = true)
        failedAttempts = emptySet()
        lastFailureMessage = null
        lastFailureOption = null
        pendingSwitchSource = null
        pendingSwitchManualEntry = null
        pendingSwitchTarget = null
        pendingSwitchOption = null
        pendingSwitchJob?.cancel()
        pendingSwitchJob = null
        activeDownloadCandidate = null
        switchCandidatePrompt = null
        autoRetryActive = false
        autoRetryQueue = null
        autoRetryTarget = null
        AppLog.clear()
        if (request == null) {
            AppLog.setRequestSummary(null)
            appendLog("Opened without a Morphe request.", LogLevel.Warning)
        } else {
            AppLog.setRequestSummary(
                buildString {
                    append("App: ${request.appName}\n")
                    append("Package: ${request.packageName}\n")
                    append("Version: ${request.requestedVersionName ?: "any compatible"}\n")
                    append("Build: ${request.versionCodeSummary ?: "any"}\n")
                    append("Format: ${request.requestedFormatLabel.ifBlank { "any" }}\n")
                    if (request.availableAbis.isNotEmpty()) {
                        append("ABI: ${request.abiSummary}\n")
                    }
                    request.sourceHintUrls.takeIf { it.isNotEmpty() }?.let { urls ->
                        append("Source hints: ${urls.joinToString()}\n")
                    }
                }.trimEnd()
            )
            appendLog(
                "Request for ${request.appName} (${request.packageName}), " +
                    "version ${request.versionName ?: "any compatible"}, " +
                    "build ${request.versionCodeSummary ?: "any"}, format ${request.requestedFormatLabel}."
            )
            logQueryIntentExtras()
        }
    }

    private fun logQueryIntentExtras() {
        val extras = intent.extras ?: return
        val dump = extras.keySet().sorted().joinToString(", ") { key ->
            val value = when (val raw = extras.get(key)) {
                null -> "null"
                is Array<*> -> raw.joinToString("|")
                is LongArray -> raw.joinToString("|")
                is IntArray -> raw.joinToString("|")
                else -> raw.toString()
            }
            "$key=$value"
        }
        if (logcatLoggingEnabled) Log.i(TAG, "Query intent extras: $dump")
    }

    private fun logResolveOutcome(
        source: DownloadSource,
        option: CandidateOption,
        outcome: ResolveOutcome
    ) {
        when {
            outcome.notFoundMessage != null -> {
                appendLog("${source.label} ${option.labelForLogs}: ${outcome.notFoundMessage}.", LogLevel.Warning)
            }
            outcome.errorMessage != null && outcome.candidates.isEmpty() -> {
                appendLog("${source.label} ${option.labelForLogs} failed: ${outcome.errorMessage}", LogLevel.Error)
            }
            outcome.candidates.isEmpty() -> {
                appendLog("${source.label} ${option.labelForLogs} found no candidates.", LogLevel.Warning)
            }
            else -> {
                val summary = outcome.candidates.joinToString(limit = 3, truncated = "…") { candidate ->
                    candidate.versionDisplay
                }
                appendLog("${source.label} ${option.labelForLogs} found ${outcome.candidates.size}: $summary")
            }
        }
    }

    private fun appendLog(message: String, level: LogLevel = LogLevel.Info) {
        // Single shared sink: the Logs tab and the HTTP interceptor both write
        // here, and Logcat mirroring is handled by the sink per the setting.
        AppLog.record(level, message)
    }

    private fun toggleRequestedFileKind(kind: String) {
        val active = request ?: return
        val normalized = kind.lowercase(Locale.US)
        val available = active.availableFileKinds
        if (normalized !in available) return

        val selected = active.requestedFileKinds
        val updated = if (normalized in selected) {
            // Keep at least one format selected; an empty set would accept anything.
            if (selected.size == 1) return
            selected - normalized
        } else {
            selected + normalized
        }
        if (updated == selected) return

        request = active.copy(
            requestedFileKindsOverride = updated.takeUnless { it == available }
        )
        appendLog(
            "Request formats: ${updated.orderedFileKinds().joinToString("/") { it.uppercase(Locale.US) }}.",
            LogLevel.Info
        )
        loadCandidates()
    }

    private fun updateHelperSettings(settings: HelperSettings) {
        val fastModeChanged = helperSettings.fastMode != settings.fastMode
        val sourcesChanged = helperSettings.disabledSources != settings.disabledSources ||
                helperSettings.sourceOrder != settings.sourceOrder ||
                helperSettings.preferredSource != settings.preferredSource
        val densityPreferenceChanged =
            helperSettings.preferDensitySpecificVariants != settings.preferDensitySpecificVariants
        val trackingVisibilityChanged =
            helperSettings.hideTracking != settings.hideTracking ||
                helperSettings.hideFindAppsTab != settings.hideFindAppsTab
        helperSettings = settings
        saveHelperSettings(settings)
        if (trackingVisibilityChanged) {
            // Cancel background checks immediately when tracking is hidden;
            // resume the 6-hour cycle when it is shown again.
            TrackingCheckScheduler.sync(applicationContext)
        }
        if (densityPreferenceChanged) {
            request = request?.copy(
                preferDensitySpecificVariants = settings.preferDensitySpecificVariants
            )
        }

        val activeRequest = request
        if (fastModeChanged && activeRequest != null) {
            // Stop any in-flight prefetch, decision gate, or background download job
            sourcePrefetch.cancel()
            autoRetryActive = false
            autoRetryQueue = null
            autoRetryTarget = null
            fastModeActive = false
            fastModeQueue = null
            fastModeDecision?.complete(null)
            fastModeDecision = null
            fastModeVersionDecision?.complete(null)
            fastModeVersionDecision = null
            if (DownloadJobManager.activeJob != null) {
                cancelDownload()
            }
            DownloadJobManager.clearEvent()

            if (settings.fastMode) {
                startFastModeIfEnabled(activeRequest)
            } else {
                uiState = UiState.Ready(initialCandidateResult(activeRequest))
            }
            return
        }

        // Rebuild the picker so enabled/disabled sources take effect immediately.
        if (
            (sourcesChanged || densityPreferenceChanged) &&
            activeRequest != null &&
            uiState is UiState.Ready
        ) {
            uiState = UiState.Ready(initialCandidateResult(activeRequest))
        }
    }

    private fun initialCandidateResult(request: HelperRequest): CandidateResult {
        val manual = manualCandidates(request)
        val enabled = helperSettings.orderedSources
            .filter { it !in effectiveDisabledSources }
        val pinnedManuals = PinnedSourcesStore.allManualForPackage(this, request.packageName)
        val pinnedLocked = PinnedSourcesStore.activeLockedForPackage(this, request.packageName)
        val interleaved = PinnedSourcesStore.interleaveOrder(
            providers = enabled,
            manuals = pinnedManuals,
            locked = pinnedLocked
        )
        val uniqueManualNames = PinnedSourcesStore.uniqueDisplayNames(pinnedManuals)
        val groups = interleaved.map { item ->
            when (item) {
                is PinnedSourcesStore.OrderItem.Provider -> SourceCandidateGroup(
                    source = item.source,
                    manual = manual.filter { it.source == item.source },
                    recommended = ResolveState.Idle,
                    latest = ResolveState.Idle
                )
                is PinnedSourcesStore.OrderItem.Manual -> {
                    val displayName = uniqueManualNames[item.entry.id]
                        ?: item.entry.appName.ifBlank { getString(R.string.manual_source_label) }
                    SourceCandidateGroup(
                        source = DownloadSource.MORPHE_LINK,
                        manual = listOf(manualDownloadCandidate(request, item.entry.copy(appName = displayName))),
                        recommended = ResolveState.Idle,
                        latest = ResolveState.Idle,
                        customTitle = displayName,
                        isManualDirectGroup = true,
                        manualEntryId = item.entry.id
                    )
                }
            }
        }
        return CandidateResult(sourceGroups = groups)
    }

    private fun manualDownloadCandidate(
        request: HelperRequest,
        entry: ManualSourceEntry
    ): DownloadCandidate {
        val fileKind = PinnedSourcesStore.inferFileKindFromUrl(entry.downloadUrl)
        return DownloadCandidate(
            source = DownloadSource.MORPHE_LINK,
            name = entry.appName.ifBlank { request.appName },
            packageName = request.packageName,
            versionName = null,
            versionCode = null,
            url = entry.downloadUrl,
            fileKind = fileKind,
            option = CandidateOption.MANUAL,
            directDownload = true,
            versionStatus = VersionStatus.LATEST,
            formatMatches = true,
            note = entry.downloadUrl,
            isManualDirectLink = true,
            manualLabel = entry.appName.ifBlank { MANUAL_SOURCE_LABEL },
            manualEntryId = entry.id
        )
    }

    private suspend fun resolveSourceSection(
        request: HelperRequest,
        source: DownloadSource,
        option: CandidateOption
    ): ResolveOutcome {
        val lookup = runSourceLookup { findSourceCandidates(request, source, option) }
            .onFailure { error ->
                if (error !is SourceAppNotFoundException) {
                    Log.w(TAG, "${source.label} ${option.name.lowercase(Locale.US)} lookup failed", error)
                }
            }
        lookup.exceptionOrNull()
            ?.takeIf { it is SourceAppNotFoundException }
            ?.let { notFound ->
                return ResolveOutcome(
                    candidates = emptyList(),
                    // A listed build the source does not host says why, so the log does
                    // not read as if the app were missing from the source.
                    notFoundMessage = if (notFound is SourceNotHostedException) {
                        notFound.message ?: "listed but not hosted"
                    } else {
                        "no listing for ${request.packageName}"
                    }
                )
            }
        lookup.exceptionOrNull()?.let { error ->
            return ResolveOutcome(
                candidates = emptyList(),
                errorMessage = sourceFailureMessage(source, error),
                fallbackCandidate = sourceErrorFallbackCandidate(request, source, option)
            )
        }
        val sourceCandidates = lookup
            .getOrDefault(emptyList())
            .distinctBy(DownloadCandidate::identityKey)

        val candidates = when (option) {
            CandidateOption.REQUESTED -> recommendedCandidatesForSource(request, source, sourceCandidates)
            CandidateOption.LATEST -> latestCandidatesForSource(request, source, sourceCandidates)
            CandidateOption.MANUAL -> emptyList()
        }

        return ResolveOutcome(
            candidates = candidates,
            errorMessage = lookup.exceptionOrNull()?.let { sourceFailureMessage(source, it) }
        )
    }

    private suspend fun findSourceCandidates(
        request: HelperRequest,
        source: DownloadSource,
        option: CandidateOption
    ): List<DownloadCandidate> =
        parsers[source]?.findCandidates(request, option).orEmpty()

    private fun recommendedCandidatesForSource(
        request: HelperRequest,
        source: DownloadSource,
        candidates: List<DownloadCandidate>
    ): List<DownloadCandidate> {
        if (!request.hasRequestedVersionRequest || source == DownloadSource.PLAY) {
            return emptyList()
        }

        return buildList {
            addAll(candidates.filter(request::isRequestedMatch))
            if (none { it.option == CandidateOption.REQUESTED }) {
                parsers[source]?.requestedFallbackCandidate(request)?.let(::add)
            }
        }
            .distinctBy(DownloadCandidate::identityKey)
            .sortedBy { it.sortIndex }
    }

    private fun latestCandidatesForSource(
        request: HelperRequest,
        source: DownloadSource,
        candidates: List<DownloadCandidate>
    ): List<DownloadCandidate> {
        if (source == DownloadSource.PLAY) {
            return listOf(playStoreCandidate(request))
        }

        return buildList {
            addAll(
                candidates
                    .filter { it.option == CandidateOption.LATEST }
                    // "-SECONDARY" builds are alternate packages Morphe cannot
                    // patch: don't offer them unless the request asked for one.
                    .filter { request.requestsVariantBuild || !it.hasVariantBuildMarker }
            )
            if (none { it.option == CandidateOption.LATEST }) {
                parsers[source]?.latestFallbackCandidate(request)?.let(::add)
            }
            if (none { it.option == CandidateOption.LATEST }) {
                latestWebFallback(request, source)?.let(::add)
            }
        }
            .distinctBy(DownloadCandidate::identityKey)
            .sortedBy { it.sortIndex }
    }

    private fun sourceErrorFallbackCandidate(
        request: HelperRequest,
        source: DownloadSource,
        option: CandidateOption
    ): DownloadCandidate? {
        if (option == CandidateOption.MANUAL || source == DownloadSource.AURORA) return null

        val manual = manualCandidates(request).firstOrNull { it.source == source } ?: return null
        val requestedVersionName = request.requestedVersionNames.firstOrNull()
        val requestedVersionCode = request.versionCode ?: request.versionCodes.singleOrNull()
        // Keep the browser on the source itself when its search page is the
        // thing that hit Cloudflare, instead of sending the user to a Google
        // result for the app.
        val browserUrl = when (source) {
            DownloadSource.APK_MIRROR -> request.sourceHintUrlsFor(source)
                .firstOrNull { it.contains("apkmirror.com", ignoreCase = true) }
                ?: parsers[source]?.searchUrl(request.packageName)
            DownloadSource.APK_PURE -> request.sourceHintUrlsFor(source)
                .firstOrNull { it.contains("apkpure.com", ignoreCase = true) }
                ?: parsers[source]?.searchUrl(request.packageName)
            DownloadSource.APK_CUBE -> {
                val parser = parsers[source]
                if (option == CandidateOption.REQUESTED) {
                    parser?.requestedFallbackCandidate(request)?.url
                } else {
                    parser?.latestFallbackCandidate(request)?.url
                }
            }
            else -> null
        }
        val url = browserUrl ?: when (option) {
            CandidateOption.REQUESTED -> request.sourceHintUrlsFor(source).firstOrNull()
                ?: sourceVersionSearchUrl(request, source)
                ?: manual.url
            CandidateOption.LATEST -> manual.url
            CandidateOption.MANUAL -> manual.url
        }

        return manual.copy(
            versionName = requestedVersionName.takeIf { option == CandidateOption.REQUESTED },
            versionCode = requestedVersionCode.takeIf { option == CandidateOption.REQUESTED },
            url = url,
            fileKind = "web",
            option = option,
            directDownload = false,
            versionStatus = if (option == CandidateOption.REQUESTED) VersionStatus.REQUESTED else VersionStatus.LATEST,
            formatMatches = true,
            note = null,
            variantLabel = null,
            files = emptyList(),
            captchaUrl = browserUrl
        )
    }

    private fun sourceVersionSearchUrl(request: HelperRequest, source: DownloadSource): String? {
        val domain = source.searchDomain() ?: return null
        val version = request.requestedVersionLabel.takeIf { it != "any compatible version" } ?: return null
        val query = buildList {
            add(request.packageName)
            add("\"$version\"")
            request.requestedFileKinds
                .orderedFileKinds()
                .firstOrNull()
                ?.let(::add)
            add("site:$domain")
        }.joinToString(" ")
        return "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
    }

    private fun manualCandidates(request: HelperRequest): List<DownloadCandidate> =
        manualSourceUrls(request).map { (source, url) ->
            DownloadCandidate(
                source = source,
                name = request.appName,
                packageName = request.packageName,
                versionName = null,
                versionCode = null,
                url = url,
                fileKind = "web",
                option = CandidateOption.MANUAL,
                directDownload = false,
                versionStatus = VersionStatus.LATEST,
                formatMatches = true
            )
        }.sortedBy { it.sortIndex }

    private fun latestWebFallback(request: HelperRequest, source: DownloadSource): DownloadCandidate? =
        manualSourceUrls(request)
            .firstOrNull { (candidateSource, _) -> candidateSource == source }
            ?.let { (_, url) ->
                DownloadCandidate(
                    source = source,
                    name = request.appName,
                    packageName = request.packageName,
                    versionName = null,
                    versionCode = null,
                    url = url,
                    fileKind = "web",
                    option = CandidateOption.LATEST,
                    directDownload = false,
                    versionStatus = VersionStatus.LATEST,
                    formatMatches = true
                )
            }

    private fun manualSourceUrls(request: HelperRequest): List<Pair<DownloadSource, String>> =
        parsers.values
            .filter { it.source !in effectiveDisabledSources }
            .mapNotNull { parser ->
                parser.searchUrl(request.packageName)?.let { parser.source to it }
            }
            .sortedBy { it.first.ordinal }

    private fun playStoreCandidate(request: HelperRequest) = DownloadCandidate(
        source = DownloadSource.PLAY,
        name = request.appName,
        packageName = request.packageName,
        versionName = null,
        versionCode = null,
        url = playStoreUrl(request.packageName),
        fileKind = "web",
        option = CandidateOption.LATEST,
        directDownload = false,
        versionStatus = VersionStatus.LATEST,
        formatMatches = true,
        note = playStoreOtherDeviceNote(request)
    )

    private fun downloadAndReturn(candidate: DownloadCandidate) {
        val activeRequest = request ?: return
        val settings = helperSettings
        settings.networkPolicy.blockReason(this)?.let { message ->
            appendLog(message, LogLevel.Warning)
            showFailure(message)
            return
        }
        activeDownloadCandidate = candidate
        appendLog(
            "Downloading ${candidate.displaySourceLabel} ${candidate.option.labelForLogs} " +
                "${candidate.versionDisplay} (${candidate.fileKind.uppercase(Locale.US)})."
        )
        uiState = if (fastModeActive) {
            UiState.FastMode(
                FastModeProgress(
                    sourceLabel = candidate.displaySourceLabel,
                    detail = getString(R.string.fast_mode_downloading_from, candidate.displaySourceLabel),
                    percent = 0
                )
            )
        } else {
            UiState.Downloading(candidate, 0)
        }
        pendingDownload = PendingDownload(activeRequest, candidate, settings)
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startPendingDownload()
        }
    }

    private fun startPendingDownload() {
        val pending = pendingDownload ?: return
        pendingDownload = null
        DownloadJobManager.start(
            DownloadJobManager.DownloadJob(
                request = pending.request,
                candidate = pending.candidate,
                settings = pending.settings,
                requestIntentExtras = intent.getExtras(),
                fastMode = fastModeActive,
                callerTaskId = if (callingActivity != null) taskId else -1
            )
        )
        startForegroundService(
            Intent(this, DownloadService::class.java).setAction(ACTION_START_DOWNLOAD)
        )
    }

    private fun cancelDownload(onlyEpoch: Long? = null) {
        appendLog("Cancelling download…", LogLevel.Warning)
        runCatching {
            startService(
                Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL_DOWNLOAD)
                    .apply { onlyEpoch?.let { putExtra(EXTRA_CANCEL_EPOCH, it) } }
            )
        }.onFailure {
            appendLog("Could not cancel the download.", LogLevel.Error)
        }
    }

    private fun pauseDownload() {
        appendLog("Pausing download…", LogLevel.Info)
        when (val current = uiState) {
            is UiState.Downloading -> uiState = current.copy(paused = true)
            is UiState.FastMode -> uiState = current.copy(
                progress = current.progress.copy(paused = true)
            )
            else -> Unit
        }
        runCatching {
            startService(
                Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_DOWNLOAD)
            )
        }.onFailure {
            appendLog("Could not pause the download.", LogLevel.Error)
        }
    }

    private fun resumeDownload() {
        appendLog("Resuming download…", LogLevel.Info)
        when (val current = uiState) {
            is UiState.Downloading -> uiState = current.copy(paused = false)
            is UiState.FastMode -> uiState = current.copy(
                progress = current.progress.copy(paused = false)
            )
            else -> Unit
        }
        runCatching {
            startService(
                Intent(this, DownloadService::class.java).setAction(ACTION_RESUME_DOWNLOAD)
            )
        }.onFailure {
            appendLog("Could not resume the download.", LogLevel.Error)
        }
    }

    private fun switchDownloadSource(source: DownloadSource) {
        if (pendingSwitchSource != null) return
        if (request == null) return
        pendingSwitchSource = source
        val currentCandidate = (uiState as? UiState.Downloading)?.candidate
            ?: activeDownloadCandidate
        pendingSwitchTarget = currentCandidate
        pendingSwitchOption = when (currentCandidate?.option) {
            CandidateOption.LATEST -> CandidateOption.LATEST
            CandidateOption.REQUESTED -> CandidateOption.REQUESTED
            else -> when {
                fastModeActive && fastModeRunPolicy == FastModePolicy.LATEST -> CandidateOption.LATEST
                fastModeActive -> defaultRetryOption()
                lastFailureOption != null -> lastFailureOption
                else -> defaultRetryOption()
            }
        }
        appendLog("Switching source to ${source.label}…", LogLevel.Warning)
        fastModeActive = false
        fastModeQueue = null
        fastModeDecision?.complete(null)
        fastModeDecision = null
        fastModeVersionDecision?.complete(null)
        fastModeVersionDecision = null
        if (DownloadJobManager.activeJob != null) {
            cancelDownload()
            // If the service already stopped and no Cancelled event comes back,
            // start the new source without waiting forever.
            lifecycleScope.launch {
                delay(2_000)
                if (pendingSwitchSource == source) startPendingSwitch()
            }
        } else {
            startPendingSwitch()
        }
    }

    private fun switchToManualEntry(entry: ManualSourceEntry) {
        if (pendingSwitchSource != null || pendingSwitchManualEntry != null) return
        if (request == null) return
        pendingSwitchManualEntry = entry
        val label = entry.appName.ifBlank { MANUAL_SOURCE_LABEL }
        appendLog("Switching source to $label…", LogLevel.Warning)
        fastModeActive = false
        fastModeQueue = null
        fastModeDecision?.complete(null)
        fastModeDecision = null
        fastModeVersionDecision?.complete(null)
        fastModeVersionDecision = null
        if (DownloadJobManager.activeJob != null) {
            cancelDownload()
            lifecycleScope.launch {
                delay(2_000)
                if (pendingSwitchManualEntry?.id == entry.id) startPendingSwitch()
            }
        } else {
            startPendingSwitch()
        }
    }

    private fun startPendingSwitch() {
        val manualEntry = pendingSwitchManualEntry
        if (manualEntry != null) {
            pendingSwitchManualEntry = null
            val activeRequest = request ?: return
            downloadAndReturn(manualDownloadCandidate(activeRequest, manualEntry))
            return
        }
        val source = pendingSwitchSource ?: return
        pendingSwitchSource = null
        val activeRequest = request ?: return
        val target = pendingSwitchTarget
        val option = pendingSwitchOption ?: defaultRetryOption()
        pendingSwitchTarget = null
        pendingSwitchOption = null
        appendLog("Resolving ${source.label} for ${option.labelForLogs} again…", LogLevel.Info)
        uiState = UiState.Loading
        pendingSwitchJob?.cancel()
        pendingSwitchJob = lifecycleScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                resolveSourceSection(activeRequest, source, option)
            }
            ensureActive()
            if (outcome.candidates.isEmpty()) {
                val message = outcome.notFoundMessage
                    ?: outcome.errorMessage
                    ?: "No downloadable file from ${source.label}."
                appendLog(message, LogLevel.Error)
                showFailure(message, source, option)
                return@launch
            }

            val matching = if (target == null) {
                outcome.candidates.filter { it.directDownload }
            } else {
                matchingSourceSwitchCandidates(outcome.candidates, target, activeRequest)
            }
            val candidate = matching.singleOrNull()
            if (candidate != null) {
                ensureActive()
                appendLog(
                    "Continuing on ${source.label} with ${candidate.versionDisplay} " +
                        "(${candidate.variantLabel ?: candidate.variantTag ?: candidate.fileKind.uppercase(Locale.US)})."
                )
                downloadAndReturn(candidate)
                return@launch
            }

            val detail = when {
                target == null -> "Pick a file from ${source.label} to continue the download."
                matching.isEmpty() ->
                    "No matching variant was found on ${source.label}. Pick a file to continue."
                else -> "More than one file matched on ${source.label}. Pick the one you want."
            }
            ensureActive()
            showSwitchCandidatePrompt(outcome.candidates, source, option, detail)
        }
    }

    /**
     * A source switch should keep the file kind and ABI/variant of the download
     * in flight. If no candidate matches, the caller shows the resolved list so
     * the user can pick a variant instead of silently taking the first one.
     */
    private fun showSwitchCandidatePrompt(
        candidates: List<DownloadCandidate>,
        source: DownloadSource,
        option: CandidateOption,
        detail: String
    ) {
        val activeRequest = request ?: return
        val choices = candidates
            .filter { it.directDownload || it.captchaUrl != null }
            .distinctBy(DownloadCandidate::identityKey)
        if (choices.isEmpty()) {
            appendLog(
                "${source.label} has no selectable file for ${option.labelForLogs}.",
                LogLevel.Warning
            )
            uiState = UiState.Ready(initialCandidateResult(activeRequest))
            return
        }
        appendLog(
            "${source.label} needs a choice: ${choices.size} candidate(s) for ${option.labelForLogs}.",
            LogLevel.Warning
        )
        uiState = UiState.Ready(initialCandidateResult(activeRequest))
        switchCandidatePrompt = SwitchCandidatePrompt(
            source = source,
            detail = detail,
            candidates = choices
        )
    }

    private fun chooseSwitchCandidate(candidate: DownloadCandidate) {
        switchCandidatePrompt = null
        if (candidate.directDownload) {
            downloadAndReturn(candidate)
        } else {
            openCaptchaBrowser(candidate)
        }
    }

    // ---- In-app captcha browser: let the user solve a captcha in a real
    // browser and capture the download URL it produces ----

    private fun openCaptchaBrowser(candidate: DownloadCandidate) {
        if (candidate.source == DownloadSource.AURORA || candidate.source == DownloadSource.PLAY) return
        appendLog(
            "Opening in-app browser for ${candidate.source.label} to continue the download.",
            LogLevel.Info
        )
        captchaBrowser = candidate
    }

    private fun closeCaptchaBrowser() {
        val candidate = captchaBrowser
        captchaBrowser = null
        if (candidate == null || !fastModeActive) return
        abandonFastModeCaptcha(
            candidate,
            getString(R.string.fast_mode_browser_closed, candidate.source.label)
        )
    }

    /**
     * A Fast Mode captcha route that did not produce a file (closed browser, challenge
     * timeout or build mismatch) must release the source queue instead of leaving the
     * card waiting forever. The source is marked failed and the next one is tried.
     */
    private fun abandonFastModeCaptcha(
        candidate: DownloadCandidate,
        message: String
    ) {
        val activeRequest = request
        val hasNextSource = activeRequest != null && !fastModeQueue.isNullOrEmpty()
        appendLog(
            if (hasNextSource) "$message Trying the next source." else message,
            LogLevel.Warning
        )
        recordFailedAttempt(candidate.source, candidate.option)
        if (activeRequest != null && hasNextSource) {
            lifecycleScope.launch { fastModeNext(activeRequest) }
            return
        }
        fastModeActive = false
        fastModeQueue = null
        lastFailureMessage = message
        uiState = if (activeRequest != null) {
            UiState.FastMode(
                FastModeProgress(
                    sourceLabel = candidate.source.label,
                    detail = message,
                    done = true,
                    succeeded = false,
                    result = initialCandidateResult(activeRequest)
                )
            )
        } else {
            UiState.Idle
        }
    }

    /**
     * The browser rejected a page whose build does not match the request.
     * Mark the wrapper source as failed, not the provider whose page it was.
     */
    private fun onBrowserBuildMismatch(code: String?) {
        val candidate = captchaBrowser ?: return
        captchaBrowser = null
        val message = code.browserBuildMismatchMessage(request?.versionCodeSummary)
        if (fastModeActive) {
            abandonFastModeCaptcha(candidate, message)
        } else {
            appendLog(message, LogLevel.Warning)
            showFailure(message, candidate.source, candidate.option)
        }
    }

    private fun onBrowserChallengeTimeout() {
        val candidate = captchaBrowser ?: return
        captchaBrowser = null
        val message = "Verification on ${candidate.source.label} did not finish within five minutes."
        if (fastModeActive) {
            abandonFastModeCaptcha(candidate, message)
        } else {
            appendLog(message, LogLevel.Warning)
            showFailure(message, candidate.source, candidate.option)
        }
    }

    private fun onBrowserDownloadCaptured(capture: BrowserDownloadCapture) {
        val candidate = captchaBrowser ?: return
        captchaBrowser = null
        // A captured link often names no extension (Uptodown's `/dwn/<token>`), so fall
        // back to what the source said the file is rather than calling every one an APK.
        val fileKind = fileKindFromUrlOrNull(capture.downloadUrl)
            ?: candidate.fileKind.lowercase(Locale.US).takeIf { it in DOWNLOAD_FILE_KIND_SET }
            ?: "apk"
        val referer = capture.refererUrl
            ?.takeIf(String::isNotBlank)
            ?: candidate.captchaUrl
            ?: candidate.url
        // Only the destination's own cookies may accompany the captured file.
        val cookieHeader = capture.cookieHeader
            ?: CookieManager.getInstance().getCookie(capture.downloadUrl)
        appendLog(
            "Captured download link from ${candidate.source.label} in the in-app browser " +
                "($fileKind): ${capture.downloadUrl}",
            LogLevel.Info
        )
        downloadAndReturn(
            candidate.copy(
                url = capture.downloadUrl,
                fileKind = fileKind,
                directDownload = true,
                note = null,
                files = listOf(
                    CandidateDownloadFile(
                        url = capture.downloadUrl,
                        fileName = capturedDownloadFileName(candidate, capture.downloadUrl, fileKind),
                        referer = referer,
                        cookieHeader = cookieHeader,
                        userAgent = capture.userAgent
                    )
                )
            )
        )
    }

    private fun openMorpheManager() {
        // Prefer the release build of Morphe Manager, then the debug build.
        val launchIntent = MORPHE_MANAGER_PACKAGES
            .asSequence()
            .mapNotNull { packageName -> packageManager.getLaunchIntentForPackage(packageName) }
            .firstOrNull()
        if (launchIntent != null) {
            appendLog("Opening Morphe Manager (${launchIntent.component?.packageName ?: "Morphe Manager"}).")
            runCatching {
                startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                appendLog("Could not open Morphe Manager.", LogLevel.Error)
            }
        } else {
            appendLog("Morphe Manager is not installed  opening morphe.software.", LogLevel.Warning)
            val releases = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(MORPHE_MANAGER_SITE_URL)
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { startActivity(releases) }
                .onFailure {
                    appendLog("Could not open Morphe Manager releases page.", LogLevel.Error)
                }
        }
    }

    // ---- Fast Mode: auto-find a version and return it ----

    private fun startFastModeIfEnabled(request: HelperRequest) {
        if (!helperSettings.fastMode) return
        if (fastModeActive) return
        // REQUESTED mode needs a concrete version to match against; LATEST and
        // ALWAYS_ASK can resolve the newest version even with no request fields.
        val policy = helperSettings.fastModePolicy
        if (policy == FastModePolicy.REQUESTED && !request.hasRequestedVersionRequest) return
        failedAttempts = emptySet()
        lastFailureMessage = null
        lastFailureOption = null
        fastModeActive = true
        fastModeRunPolicy = if (policy == FastModePolicy.ALWAYS_ASK) FastModePolicy.REQUESTED else policy
        // Walk whatever the user has enabled globally; sources that cannot
        // deliver a direct APK (Play/Aurora links, captcha-gated services)
        // simply resolve to nothing and the walk moves on.
        // For a TV, Wear OS or car build, sources that can ask for that build go first;
        // the rest keep the user's order behind them. Unchanged for every other request.
        val formFactorBlind = request.formFactorBlindSources()
        beginFastModeWalk(
            request,
            helperSettings.orderedSources
                .filter { it !in effectiveDisabledSources }
                .sortedBy { it in formFactorBlind }
        )
        fastModeRunId++
        val runId = fastModeRunId
        anyLookupCompleted = false
        anyLookupFailed = false
        if (formFactorBlind.isNotEmpty()) {
            appendLog(
                "Fast Mode: trying sources that can pick a ${request.formFactor?.label} build first.",
                LogLevel.Info
            )
        }
        if (policy == FastModePolicy.ALWAYS_ASK) {
            appendLog("Fast Mode: asking which version to fetch.", LogLevel.Info)
            val gate = CompletableDeferred<FastModePolicy?>()
            fastModeVersionDecision = gate
            uiState = UiState.FastMode(
                FastModeProgress(
                    detail = getString(R.string.fast_mode_searching),
                    awaitingVersionChoice = true,
                    versionChoiceRequested = request.requestedVersionLabel,
                    versionChoiceDetail = getString(R.string.fast_mode_version_choice_prompt)
                )
            )
            // Ask first, resolve later: the run stays parked on the gate and
            // only starts searching sources after the user picks, so the
            // prompt appears instantly instead of waiting on a background scan.
            lifecycleScope.launch {
                val chosen = gate.await()
                fastModeVersionDecision = null
                if (!isCurrentFastModeRun(runId) || chosen == null) return@launch
                fastModeRunPolicy = chosen
                appendLog("Fast Mode: resolving ${chosen.name.lowercase(Locale.US)} version.", LogLevel.Info)
                uiState = UiState.FastMode(FastModeProgress(detail = getString(R.string.fast_mode_searching)))
                fastModeRun(request, chosen)
            }
        } else {
            appendLog(
                "Fast Mode: auto-searching sources for the ${policy.name.lowercase(Locale.US)} version.",
                LogLevel.Info
            )
            uiState = UiState.FastMode(FastModeProgress(detail = getString(R.string.fast_mode_searching)))
            lifecycleScope.launch {
                fastModeRun(request, policy)
            }
        }
    }

    private fun fastModeChooseVersion(policy: FastModePolicy) {
        fastModeVersionDecision?.complete(policy)
    }

    /**
     * A run started under [runId] still owns Fast Mode. A newer request or run replaces the
     * queue and bumps the id; an older loop resuming from a lookup must then stop without
     * touching the new run's state, prefetch or screen.
     */
    private fun isCurrentFastModeRun(runId: Int) = fastModeActive && fastModeRunId == runId

    private suspend fun fastModeRun(request: HelperRequest, policy: FastModePolicy) {
        val runId = fastModeRunId
        sourcePrefetch.start(
            request,
            preflightApkCube = fastModeQueue
                ?.drop(1)
                ?.any { (it as? FastModeTarget.Provider)?.source == DownloadSource.APK_CUBE } == true
        )
        try {
            if (policy == FastModePolicy.LATEST) {
                fastModeNextLatest(request)
            } else {
                fastModeNext(request)
            }
        } finally {
            // A newer run has its own prefetch; leave it running.
            if (fastModeRunId == runId) sourcePrefetch.cancel()
        }
    }

    private fun cancelFastMode() {
        sourcePrefetch.cancel()
        pendingSwitchJob?.cancel()
        pendingSwitchJob = null
        pendingSwitchSource = null
        pendingSwitchManualEntry = null
        pendingSwitchTarget = null
        pendingSwitchOption = null
        if (autoRetryActive) {
            appendLog("Retry cancelled  taking over manually.", LogLevel.Warning)
            autoRetryActive = false
            autoRetryQueue = null
            autoRetryTarget = null
        } else {
            appendLog("Fast Mode cancelled  taking over manually.", LogLevel.Warning)
        }
        fastModeActive = false
        fastModeQueue = null
        // Unblock a pending "use this version?" question so the loop exits.
        fastModeDecision?.complete(null)
        fastModeDecision = null
        // If a fast-mode download is in flight, stop it too; its Cancelled
        // event also restores the source list.
        if (DownloadJobManager.activeJob != null) {
            cancelDownload()
        }
        val activeRequest = request
        uiState = if (activeRequest != null) {
            UiState.Ready(initialCandidateResult(activeRequest))
        } else {
            UiState.Idle
        }
    }

    /**
     * A new Morphe request for another device type replaces the one a Fast Mode run, source
     * switch or download was working for. That file can no longer be handed back (see
     * belongsToCurrentSession), so stop the run instead of leaving it marked active, which
     * would keep the new request from starting its own. A download already in flight is
     * cancelled and its events ignored. Any other replacement keeps the earlier behaviour.
     */
    private fun retireFastModeForReplacedRequest(previous: HelperRequest?, next: HelperRequest?) {
        // Only a change of device type: requests without one (older Morphe Manager) and
        // phone requests keep the behaviour they had before form factors existed.
        if (previous == null || next == null || next.pendingFormFactor == previous.pendingFormFactor) return
        // A pending source switch has already cleared fastModeActive, and a manual download
        // never set it, but their downloads still belong to the old request.
        val oldWorkRunning = fastModeActive || autoRetryActive || pendingSwitchSource != null ||
            DownloadJobManager.activeJob != null
        if (!oldWorkRunning) return
        appendLog(
            "Stopped the download work for the previous request: a request for another " +
                "device type replaced it.",
            LogLevel.Info
        )
        // A source switch asked for the old download must not start when that download's
        // cancellation arrives: it would run for the new request.
        pendingSwitchJob?.cancel()
        pendingSwitchJob = null
        pendingSwitchSource = null
        pendingSwitchManualEntry = null
        pendingSwitchTarget = null
        pendingSwitchOption = null
        // Its file cannot answer the new request, so stop the download. Its events keep the
        // same epoch until a new download starts; remember it so none of them (progress,
        // failure, cancellation) can touch the new request's run or screen.
        DownloadJobManager.activeJob?.let { job ->
            retiredDownloadEpoch = job.epoch
            // Only this download: a newer one may start before the service handles it.
            cancelDownload(onlyEpoch = job.epoch)
        }
        sourcePrefetch.cancel()
        fastModeActive = false
        fastModeQueue = null
        fastModeDecision?.complete(null)
        fastModeDecision = null
        fastModeVersionDecision?.complete(null)
        fastModeVersionDecision = null
        autoRetryActive = false
        autoRetryQueue = null
        autoRetryTarget = null
    }

    /** True for a terminal event from the download of a request a newer request replaced. */
    private fun isRetiredDownload(epoch: Long): Boolean =
        retiredDownloadEpoch != null && epoch == retiredDownloadEpoch

    private fun fastModeChoose(choice: FastModeChoice) {
        fastModeDecision?.complete(choice)
    }

    private fun proceedAfterScan() {
        startService(
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_PROCEED)
        )
        uiState = UiState.Loading
    }

    /** Re-runs a scan that failed, on the file the request already downloaded. */
    private fun rescanAfterScan() {
        startService(
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_RESCAN)
        )
        uiState = UiState.Loading
    }

    private fun cancelAfterScan() {
        startService(
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_CANCEL)
        )
        uiState = UiState.Loading
    }

    private fun skipScanAndHandoff() {
        appendLog("User skipped the VirusTotal scan — handing off unverified.", LogLevel.Warning)
        startService(
            Intent(this, DownloadService::class.java).setAction(ACTION_SCAN_SKIP)
        )
        uiState = UiState.Loading
    }

    /**
     * APKCube's downloader page can already say it has no match. In that case
     * skip the source entirely instead of opening its WebView. A missing or
     * uncertain preflight result keeps the normal WebView path.
     *
     * Side-effect free: the probe can suspend, so the caller records the miss
     * only after confirming that its run is still the current one.
     */
    private suspend fun apkCubePreflightFoundNoMatch(
        request: HelperRequest,
        source: DownloadSource
    ): Boolean {
        if (source != DownloadSource.APK_CUBE) return false
        return sourcePrefetch.takeApkCubeNoMatch(request)
    }

    private fun recordApkCubePreflightMiss(
        request: HelperRequest,
        source: DownloadSource,
        option: CandidateOption
    ) {
        val reason = "no listing for ${request.packageName} (APKCube preflight)"
        SourceNegativeCache.recordNotFound(this, source, request, option, reason)
        appendLog("Fast Mode: APKCube preflight found no match; skipping WebView.", LogLevel.Info)
        recordFailedAttempt(source, option)
    }

    private fun handleFastModeManualTarget(
        request: HelperRequest,
        entry: ManualSourceEntry,
        runId: Int
    ): Boolean {
        if (!isCurrentFastModeRun(runId)) return true
        val candidate = manualDownloadCandidate(request, entry)
        appendLog("Fast Mode: downloading from manual direct link ${entry.downloadUrl}.", LogLevel.Info)
        uiState = UiState.FastMode(
            FastModeProgress(
                sourceLabel = MANUAL_SOURCE_LABEL,
                detail = getString(R.string.fast_mode_trying_manual_link),
                percent = 0
            )
        )
        downloadAndReturn(candidate)
        return true
    }

    private suspend fun fastModeNext(request: HelperRequest) {
        val runId = fastModeRunId
        while (isCurrentFastModeRun(runId)) {
            val target = nextFastModeTarget(request) ?: break
            if (!isCurrentFastModeRun(runId)) return
            if (target is FastModeTarget.ManualLink) {
                if (handleFastModeManualTarget(request, target.entry, runId)) return
                continue
            }
            val source = (target as FastModeTarget.Provider).source
            val cachedMiss = SourceNegativeCache.get(
                this,
                source,
                request,
                CandidateOption.REQUESTED
            )
            if (cachedMiss != null) {
                appendLog(
                    "Fast Mode: skipping ${source.label} from cache: $cachedMiss",
                    LogLevel.Info
                )
                recordFailedAttempt(source, CandidateOption.REQUESTED)
                // A known miss is an answer: the source was checked, it just lacks the build.
                anyLookupCompleted = true
                continue
            }
            val apkCubeMiss = apkCubePreflightFoundNoMatch(request, source)
            if (!isCurrentFastModeRun(runId)) return
            if (apkCubeMiss) {
                recordApkCubePreflightMiss(request, source, CandidateOption.REQUESTED)
                anyLookupCompleted = true
                continue
            }
            appendLog("Fast Mode: checking ${source.label} for ${request.requestedVersionLabel}...")
            uiState = UiState.FastMode(
                FastModeProgress(sourceLabel = source.label, detail = "Checking ${source.label}…")
            )
            val result = withContext(Dispatchers.IO) {
                runSourceLookup { fastModeFindCandidate(request, source, splitPass) }
                    .getOrElse { error -> FastModeFindResult.Failed(sourceFailureMessage(source, error)) }
            }
            if (!isCurrentFastModeRun(runId)) return
            // Play has no parser: its link is for the user to follow and checks nothing.
            if (result !is FastModeFindResult.Failed && source in parsers) anyLookupCompleted = true
            when (result) {
                is FastModeFindResult.Exact -> {
                    val candidate = result.candidate
                    if (!candidate.directDownload) {
                        appendLog(
                            "Fast Mode: ${source.label} has ${candidate.versionDisplay} behind a captcha. " +
                                "Waiting for the user to solve it.",
                            LogLevel.Info
                        )
                        val decisionGate = CompletableDeferred<FastModeChoice?>()
                        fastModeDecision = decisionGate
                        uiState = UiState.FastMode(
                            FastModeProgress(
                                sourceLabel = source.label,
                                detail = "Exact version found, captcha needed",
                                awaitingDecision = true,
                                awaitingCaptcha = true,
                                mismatchDetail = "${source.label} has ${candidate.versionDisplay}, but the " +
                                    "download needs a captcha. Solve it in the in-app browser to continue."
                            )
                        )
                        val decision = decisionGate.await()
                        fastModeDecision = null
                        if (!isCurrentFastModeRun(runId) || decision == null) return
                        if (decision == FastModeChoice.USE) {
                            appendLog(
                                "Fast Mode: opening ${source.label} to solve the captcha.",
                                LogLevel.Info
                            )
                            openCaptchaBrowser(candidate)
                            return
                        }
                        appendLog(
                            "Fast Mode: user skipped the ${source.label} captcha  trying the next source.",
                            LogLevel.Info
                        )
                        recordFailedAttempt(source, CandidateOption.REQUESTED)
                        continue
                    }
                    val variantInfo = (candidate.variantLabel ?: candidate.variantTag)
                        ?.takeIf(String::isNotBlank)
                        ?.let { ", variant=$it" }
                        .orEmpty()
                    appendLog(
                        "Fast Mode: found ${candidate.versionDisplay} on ${source.label} " +
                            "(${candidate.fileKind.uppercase(Locale.US)}$variantInfo, " +
                            "requestedABI=${request.availableAbis.firstOrNull() ?: "any"})  downloading.",
                        LogLevel.Info
                    )
                    uiState = UiState.FastMode(
                        FastModeProgress(
                            sourceLabel = source.label,
                            detail = "Found ${candidate.versionDisplay}  downloading…",
                            percent = 0
                        )
                    )
                    downloadAndReturn(candidate)
                    return
                }
                is FastModeFindResult.VersionMismatch -> {
                    val candidate = result.candidate
                    appendLog(
                        "Fast Mode: ${source.label} has ${candidate.versionDisplay}  " +
                            "build differs from requested ${request.versionCodeSummary ?: "version"}. Asking the user.",
                        LogLevel.Warning
                    )
                    val decisionGate = CompletableDeferred<FastModeChoice?>()
                    fastModeDecision = decisionGate
                    uiState = UiState.FastMode(
                        FastModeProgress(
                            sourceLabel = source.label,
                            detail = "Version code mismatch",
                            awaitingDecision = true,
                            mismatchDetail = "Requested build ${request.versionCodeSummary ?: "?"}  " +
                                "${source.label} has ${candidate.versionDisplay}."
                        )
                    )
                    val decision = decisionGate.await()
                    if (!isCurrentFastModeRun(runId) || decision == null) return
                    if (decision == FastModeChoice.USE) {
                        appendLog(
                            "Fast Mode: using ${candidate.versionDisplay} from ${source.label} " +
                                "despite the code mismatch.",
                            LogLevel.Info
                        )
                        uiState = UiState.FastMode(
                            FastModeProgress(
                                sourceLabel = source.label,
                                detail = "Found ${candidate.versionDisplay}  downloading…",
                                percent = 0
                            )
                        )
                        downloadAndReturn(candidate)
                        return
                    }
                    appendLog("Fast Mode: user skipped ${source.label}  trying the next source.", LogLevel.Info)
                    recordFailedAttempt(source, CandidateOption.REQUESTED)
                    continue
                }
                FastModeFindResult.Deferred -> logPlainApkDeferred(source)
                FastModeFindResult.None -> {
                    recordFailedAttempt(source, CandidateOption.REQUESTED)
                    appendLog("Fast Mode: no exact match on ${source.label}.", LogLevel.Info)
                }
                // A source that failed (Aurora's sign-in, a blocked page) is not the same as
                // one without the build; say why before the loop moves on. Logged here, after
                // the active check, so a cancelled run cannot write into a newer request's log.
                is FastModeFindResult.Failed -> {
                    anyLookupFailed = true
                    recordFailedAttempt(source, CandidateOption.REQUESTED)
                    appendLog("Fast Mode: ${source.label}: ${result.message}", LogLevel.Warning)
                }
            }
        }
        if (!isCurrentFastModeRun(runId)) return
        fastModeActive = false
        fastModeQueue = null
        val summary = fastModeNoMatchSummary(
            this,
            anyLookupCompleted,
            anyLookupFailed,
            request.requestedVersionLabel
        )
        val message = summary.message
        lastFailureMessage = message
        appendLog(summary.logLine, LogLevel.Warning)
        val activeRequest = request
        uiState = if (activeRequest != null) {
            UiState.FastMode(
                FastModeProgress(
                    detail = message,
                    done = true,
                    succeeded = false,
                    result = initialCandidateResult(activeRequest)
                )
            )
        } else {
            UiState.Idle
        }
    }

    private suspend fun fastModeNextLatest(request: HelperRequest) {
        val runId = fastModeRunId
        while (isCurrentFastModeRun(runId)) {
            val target = nextFastModeTarget(request) ?: break
            if (!isCurrentFastModeRun(runId)) return
            if (target is FastModeTarget.ManualLink) {
                if (handleFastModeManualTarget(request, target.entry, runId)) return
                continue
            }
            val source = (target as FastModeTarget.Provider).source
            val cachedMiss = SourceNegativeCache.get(
                this,
                source,
                request,
                CandidateOption.LATEST
            )
            if (cachedMiss != null) {
                appendLog(
                    "Fast Mode: skipping ${source.label} from cache: $cachedMiss",
                    LogLevel.Info
                )
                recordFailedAttempt(source, CandidateOption.LATEST)
                continue
            }
            val apkCubeMiss = apkCubePreflightFoundNoMatch(request, source)
            if (!isCurrentFastModeRun(runId)) return
            if (apkCubeMiss) {
                recordApkCubePreflightMiss(request, source, CandidateOption.LATEST)
                continue
            }

            appendLog("Fast Mode: fetching latest from ${source.label}...", LogLevel.Info)
            uiState = UiState.FastMode(
                FastModeProgress(sourceLabel = source.label, detail = "Checking ${source.label}…")
            )
            val outcome = withContext(Dispatchers.IO) {
                runSourceLookup {
                    resolveSourceSection(request, source, CandidateOption.LATEST)
                }.getOrNull()
            }
            if (!isCurrentFastModeRun(runId)) return
            val candidates = outcome?.candidates.orEmpty()
            val visible = candidates.filter { SplitSearchPlan.acceptsCandidate(request, it, splitPass) }
            val best = fastModeLatestCandidate(request, visible)
            if (best != null) {
                SourceNegativeCache.clear(this, source, request, CandidateOption.LATEST)
                appendLog(
                    "Fast Mode: latest ${best.versionDisplay} on ${source.label} " +
                        "(${best.fileKind.uppercase(Locale.US)})  downloading.",
                    LogLevel.Info
                )
                uiState = UiState.FastMode(
                    FastModeProgress(
                        sourceLabel = source.label,
                        detail = "Found latest ${best.versionDisplay}  downloading…",
                        percent = 0
                    )
                )
                downloadAndReturn(best)
                return
            }
            if (splitPass == SplitSearchPass.SPLIT &&
                fastModeLatestCandidate(request, candidates) != null
            ) {
                logPlainApkDeferred(source)
                continue
            }
            outcome?.definitiveNotFoundReason()?.let { reason ->
                SourceNegativeCache.recordNotFound(
                    this,
                    source,
                    request,
                    CandidateOption.LATEST,
                    reason
                )
            }
            recordFailedAttempt(source, CandidateOption.LATEST)
            val failure = outcome?.errorMessage?.takeIf { candidates.isEmpty() }
            if (failure != null) {
                appendLog("Fast Mode: ${source.label}: $failure", LogLevel.Warning)
            } else {
                appendLog("Fast Mode: no newer latest on ${source.label}.", LogLevel.Info)
            }
        }
        if (!isCurrentFastModeRun(runId)) return
        fastModeActive = false
        fastModeQueue = null
        val message = getString(R.string.fast_mode_no_newer_version, request.requestedVersionLabel)
        lastFailureMessage = message
        appendLog("Fast Mode: no source offered a newer version than requested. Use the sources below.", LogLevel.Warning)
        val activeRequest = request
        uiState = if (activeRequest != null) {
            UiState.FastMode(
                FastModeProgress(
                    detail = message,
                    done = true,
                    succeeded = false,
                    result = initialCandidateResult(activeRequest)
                )
            )
        } else {
            UiState.Idle
        }
    }

    /**
     * The newest direct-download candidate a source resolved for [option] LATEST.
     * Keeps the version strictly newer than the request when a requested version
     * name is known (so "latest" is only reported when it actually is newer); with
     * no requested version, returns the newest candidate regardless.
     */
    private fun fastModeLatestCandidate(
        request: HelperRequest,
        candidates: List<DownloadCandidate>
    ): DownloadCandidate? {
        val requested = request.requestedVersionName
        val newer = candidates
            .filter { it.directDownload && it.versionName != null }
            .filter {
                archMatchRank(it.variantLabel ?: it.variantTag, request.availableAbis) !=
                    ARCH_RANK_MISMATCH
            }
            // A "-SECONDARY" build ties the requested version on its numbers
            // and then wins the string tiebreak, so it would be reported as
            // "latest"  but Morphe cannot patch those builds. Never
            // auto-select one unless the request itself asked for the variant.
            .filter { request.requestsVariantBuild || !it.hasVariantBuildMarker }
            .filter { candidate ->
                requested == null || compareVersionNames(candidate.versionName, requested) > 0
            }
        return newer.maxWithOrNull(
            Comparator<DownloadCandidate> { a, b ->
                val byVersion = compareVersionNames(a.versionName, b.versionName)
                if (byVersion != 0) {
                    byVersion
                } else {
                    val byArch = archMatchRank(b.variantLabel ?: b.variantTag, request.availableAbis)
                        .compareTo(archMatchRank(a.variantLabel ?: a.variantTag, request.availableAbis))
                    if (byArch != 0) byArch else a.sortIndex.compareTo(b.sortIndex)
                }
            }
        )
    }

    private suspend fun fastModeFindCandidate(
        request: HelperRequest,
        source: DownloadSource,
        pass: SplitSearchPass
    ): FastModeFindResult {
        val outcome = resolveSourceSection(request, source, CandidateOption.REQUESTED)
        // Multiple formats can be selected now, so take the first one in the
        // picker's order (APK before APKM/APKS/XAPK) instead of whichever order
        // the source happened to list. A split pass drops plain APKs first, so
        // a later source can still supply the archive.
        val stopping = outcome.candidates.withIndex()
            .filter { (_, candidate) -> fastModeCouldStop(request, candidate) }
        val allowed = stopping.filter { (_, candidate) ->
            SplitSearchPlan.acceptsCandidate(request, candidate, pass)
        }
        val exact = allowed
            .filter { (_, candidate) -> request.matchesRequestedVersionStrict(candidate) }
            .filter { (_, candidate) ->
                archMatchRank(candidate.variantLabel ?: candidate.variantTag, request.availableAbis) !=
                    ARCH_RANK_MISMATCH
            }
            .minWithOrNull(
                compareBy(
                    { request.fileKindPriority(it.value.fileKind) },
                    { archMatchRank(it.value.variantLabel ?: it.value.variantTag, request.availableAbis) },
                    { it.index }
                )
            )
            ?.value
        if (exact != null) {
            SourceNegativeCache.clear(this, source, request, CandidateOption.REQUESTED)
            return FastModeFindResult.Exact(exact)
        }
        if (pass == SplitSearchPass.SPLIT && stopping.size != allowed.size) {
            return FastModeFindResult.Deferred
        }

        // The version name exists on this source but with a different build.
        // Hand it to the loop so it can ask the user before proceeding.
        val mismatch = outcome.candidates.firstOrNull { candidate ->
            SplitSearchPlan.acceptsCandidate(request, candidate, pass) &&
                candidate.directDownload &&
                // A secondary build is a different package, not a build
                // mismatch the user should be asked to accept.
                (request.requestsVariantBuild || !candidate.hasVariantBuildMarker) &&
                request.requestedVersionName != null &&
                candidate.versionName != null &&
                candidate.versionName.versionNameEquals(request.requestedVersionName) &&
                candidate.versionCode != null &&
                !request.matchesRequestedVersionStrict(candidate.versionName, candidate.versionCode)
        }
        if (mismatch != null) {
            SourceNegativeCache.clear(this, source, request, CandidateOption.REQUESTED)
            return FastModeFindResult.VersionMismatch(mismatch)
        }
        outcome.definitiveNotFoundReason()?.let { reason ->
            SourceNegativeCache.recordNotFound(
                this,
                source,
                request,
                CandidateOption.REQUESTED,
                reason
            )
        }
        // Returned, not logged: the caller logs it once it knows the run is still active.
        outcome.errorMessage?.takeIf { outcome.candidates.isEmpty() }?.let { message ->
            return FastModeFindResult.Failed(message)
        }
        return FastModeFindResult.None
    }

    /**
     * A candidate Fast Mode would download without asking. Captcha pages count,
     * because the walk stops to let the user solve them. Web-search links do not.
     */
    private fun fastModeCouldStop(request: HelperRequest, candidate: DownloadCandidate): Boolean =
        !candidate.syntheticFallback &&
            !candidate.opensOnlyWebSearch &&
            (candidate.directDownload || candidate.captchaUrl != null) &&
            request.matchesRequestedVersionStrict(candidate)

    /**
     * Next source on the current pass. An empty queue starts the plain pass
     * when the split pass just finished. Null means both passes are done.
     */
    private fun nextFastModeTarget(request: HelperRequest): FastModeTarget? {
        while (true) {
            val queue = fastModeQueue ?: return null
            if (queue.isEmpty()) {
                if (startPlainApkPass(request)) continue
                return null
            }
            val target = queue.removeAt(0)
            if (target is FastModeTarget.Provider && SplitSearchPlan.deferSource(target.source, splitPass)) {
                appendLog(
                    "Fast Mode: ${target.source.label} deferred until split sources are checked.",
                    LogLevel.Info
                )
                continue
            }
            return target
        }
    }

    private fun logPlainApkDeferred(source: DownloadSource) {
        appendLog(
            "Fast Mode: ${source.label} plain APK deferred until split sources are checked.",
            LogLevel.Info
        )
    }

    private fun beginFastModeWalk(
        request: HelperRequest,
        sources: List<DownloadSource>,
        manualIds: Set<String>? = null
    ) {
        val locked = PinnedSourcesStore.activeLockedForPackage(this, request.packageName)
        val lockedSource = locked?.resolveDownloadSource()?.takeIf { it in sources }
        val manuals = PinnedSourcesStore.allManualForPackage(this, request.packageName)
            .filter { manualIds == null || it.id in manualIds }

        val targets = PinnedSourcesStore.interleaveOrder(
            providers = sources,
            manuals = manuals,
            locked = locked
        ).map { item ->
            when (item) {
                is PinnedSourcesStore.OrderItem.Provider -> FastModeTarget.Provider(item.source)
                is PinnedSourcesStore.OrderItem.Manual -> FastModeTarget.ManualLink(item.entry)
            }
        }

        if (locked != null && lockedSource != null) {
            appendLog(
                "Fast Mode: locked source ${lockedSource.label} prioritized for ${request.packageName}.",
                LogLevel.Info
            )
        }

        fastModeSourceOrder = targets
        fastModeQueue = targets.toMutableList()
        splitPass = SplitSearchPlan.openingPass(request)
    }

    private fun plainApkPassPending(request: HelperRequest): Boolean =
        splitPass == SplitSearchPass.SPLIT &&
            SplitSearchPlan.isSplitRequest(request) &&
            fastModeSourceOrder.any { it is FastModeTarget.Provider }

    /** Starts the plain pass. A plain APK is downloaded only after no open source had a split. */
    private fun startPlainApkPass(request: HelperRequest): Boolean {
        if (!plainApkPassPending(request)) return false
        splitPass = SplitSearchPass.PLAIN
        fastModeQueue = fastModeSourceOrder.filterIsInstance<FastModeTarget.Provider>().toMutableList()
        appendLog(
            "No split archive in the open sources; retrying for a plain APK.",
            LogLevel.Info
        )
        return true
    }

    private fun handleDownloadEvent(event: DownloadJobManager.Event?) {
        // Progress and status updates carry no epoch. While no download has started since a
        // replaced request's download was retired, any such update is that download's.
        if (retiredDownloadEpoch == DownloadJobManager.currentEpoch &&
            event != null &&
            event !is DownloadJobManager.Event.Completed &&
            event !is DownloadJobManager.Event.Failed &&
            event !is DownloadJobManager.Event.Cancelled
        ) {
            return
        }
        when (event) {
            null -> Unit
            is DownloadJobManager.Event.Paused -> {
                val current = uiState
                uiState = when (current) {
                    is UiState.Downloading -> current.copy(paused = event.paused)
                    is UiState.FastMode -> current.copy(
                        progress = current.progress.copy(paused = event.paused)
                    )
                    else -> current
                }
            }
            is DownloadJobManager.Event.Progress -> {
                val currentFastTitle = (uiState as? UiState.FastMode)?.progress?.title
                uiState = if (fastModeActive) {
                    UiState.FastMode(
                        FastModeProgress(
                            sourceLabel = event.candidate.displaySourceLabel,
                            detail = "Downloading from ${event.candidate.displaySourceLabel}…",
                            percent = event.percent,
                            speedBytesPerSec = event.speedBytesPerSec,
                            etaMs = event.etaMs,
                            paused = event.paused,
                            connections = event.connections,
                            downloadedBytes = event.downloadedBytes,
                            totalBytes = event.totalBytes,
                            title = currentFastTitle,
                            manualEntryId = event.candidate.manualEntryId
                        )
                    )
                } else {
                    UiState.Downloading(
                        candidate = event.candidate,
                        percent = event.percent,
                        speedBytesPerSec = event.speedBytesPerSec,
                        etaMs = event.etaMs,
                        paused = event.paused,
                        connections = event.connections,
                        downloadedBytes = event.downloadedBytes,
                        totalBytes = event.totalBytes
                    )
                }
            }
            is DownloadJobManager.Event.PostDownloadStatus -> {
                uiState = if (fastModeActive) {
                    UiState.FastMode(
                        FastModeProgress(
                            sourceLabel = event.candidate.displaySourceLabel,
                            detail = event.status,
                            percent = 100,
                            manualEntryId = event.candidate.manualEntryId
                        )
                    )
                } else {
                    UiState.Downloading(
                        event.candidate,
                        percent = 100,
                        statusMessage = event.status
                    )
                }
            }
            is DownloadJobManager.Event.Scanning -> {
                val pct = event.percent ?: 100
                uiState = if (fastModeActive) {
                    UiState.FastMode(
                        FastModeProgress(
                            sourceLabel = event.candidate.displaySourceLabel,
                            detail = event.status,
                            percent = pct,
                            etaMs = event.etaMs,
                            shaVerified = event.shaVerified,
                            manualEntryId = event.candidate.manualEntryId
                        )
                    )
                } else {
                    UiState.Downloading(
                        event.candidate,
                        percent = pct,
                        etaMs = event.etaMs,
                        statusMessage = event.status
                    )
                }
            }
            is DownloadJobManager.Event.ScanAsk -> {
                // Only the activity that owns this request may show the scan
                // prompt. A stale instance (no request, or a different
                // package) must ignore it  and must NOT clear it first, or
                // the owner's collector would never see it (StateFlow
                // conflates: a clear before the owner processes the event
                // swallows it).
                val activeRequest = request
                if (activeRequest == null || event.candidate.packageName != activeRequest.packageName) return
                uiState = UiState.ScanAsk(event.candidate)
            }
            is DownloadJobManager.Event.ScanComplete -> {
                val activeRequest = request
                if (activeRequest == null || event.candidate.packageName != activeRequest.packageName) return
                val scanResult = event.result
                val isMalicious = scanResult is VirusTotalScanner.ScanResult.Malicious
                val detail = scanResultDetail(this, scanResult)
                // With the setting on, a scan that found nothing at all hands off on
                // its own: the result card exists to make the user judge a verdict, and
                // there is nothing to judge when every engine came back clean. Anything
                // short of that still shows the card.
                if (helperSettings.virusTotalAutoProceed && scanResult.isEntirelyClean()) {
                    appendLog("VirusTotal found nothing; handing off without asking.", LogLevel.Info)
                    proceedAfterScan()
                    return
                }
                uiState = UiState.ScanResult(
                    candidate = event.candidate,
                    scanResult = scanResult,
                    detail = detail,
                    isMalicious = isMalicious,
                    shaVerified = event.shaVerified
                )
            }
            is DownloadJobManager.Event.Completed -> {
                // StateFlow replays its last value to every new collector, so a
                // freshly created activity can receive the Completed event of a
                // previous request session. Only act when the event comes from
                // the session currently in flight (same package, same epoch);
                // otherwise discard it so the old file is never handed to a
                // different request. The version is intentionally NOT checked
                // here  the user may have deliberately downloaded a different
                // version (e.g. the Latest tab) in this session, and that file
                // must still be returned instead of leaving the UI stuck at
                // 100%.
                if (event.result.belongsToCurrentSession(request, event.epoch)) {
                    autoRetryActive = false
                    autoRetryQueue = null
                    autoRetryTarget = null
                    appendLog("Download validated: ${event.result.fileName}.")
                    if (!deliverResult(event.result)) {
                        appendLog(
                            "Download is ready; ${event.result.callerPackage} can request it again to receive the file.",
                            LogLevel.Warning
                        )
                        // Opened standalone with no caller to return to  keep the
                        // Fast Mode card showing the result and the source list
                        // reachable beneath it.
                        val wasFastMode = fastModeActive
                        fastModeActive = false
                        fastModeQueue = null
                        val activeRequest = request
                        uiState = if (wasFastMode) {
                            UiState.FastMode(
                                FastModeProgress(
                                    sourceLabel = event.result.sourceName,
                                    detail = "Download ready: ${event.result.fileName}. " +
                                        "Request it again from Morphe to receive it.",
                                    done = true,
                                    succeeded = true,
                                    result = activeRequest?.let { initialCandidateResult(it) }
                                )
                            )
                        } else if (activeRequest != null) {
                            UiState.Ready(initialCandidateResult(activeRequest))
                        } else {
                            UiState.Idle
                        }
                    }
                    // The owner has observed the event; clear it so a future
                    // activity recreation cannot replay it into a new request
                    // session.
                    DownloadJobManager.clearEvent()
                } else if (event.epoch != DownloadJobManager.currentEpoch) {
                    // A stale epoch belongs to an earlier session that no live
                    // activity owns any more. Safe to drop entirely.
                    appendLog(
                        "Ignoring download completion for a stale request session " +
                            "(epoch ${event.epoch}, current ${DownloadJobManager.currentEpoch}).",
                        LogLevel.Warning
                    )
                    if (uiState is UiState.Downloading) {
                        val activeRequest = request
                        uiState = if (activeRequest != null) {
                            UiState.Ready(initialCandidateResult(activeRequest))
                        } else {
                            UiState.Idle
                        }
                    }
                    DownloadJobManager.clearEvent()
                } else {
                    // Same epoch as the current session, but this instance does
                    // not own the request (no request, or a different package):
                    // for example a stale activity living in a separate task
                    // created from a bare launcher intent. Must ignore WITHOUT
                    // clearing, or the real owner's collector would never see
                    // the event (StateFlow conflates: a clear before the owner
                    // processes it swallows the completion and the file is
                    // never returned to the caller).
                    appendLog(
                        "Ignoring download completion for a different request session " +
                            "(epoch ${event.epoch}, current ${DownloadJobManager.currentEpoch}).",
                        LogLevel.Warning
                    )
                    if (uiState is UiState.Downloading) {
                        val activeRequest = request
                        uiState = if (activeRequest != null) {
                            UiState.Ready(initialCandidateResult(activeRequest))
                        } else {
                            UiState.Idle
                        }
                    }
                }
            }
            is DownloadJobManager.Event.Failed -> {
                if (event.epoch != 0L && event.epoch != DownloadJobManager.currentEpoch) return
                if (pendingSwitchSource != null || pendingSwitchManualEntry != null) {
                    startPendingSwitch()
                    return
                }
                // Only the owning activity may act on a failure. A stale
                // instance (no request, or a different package) must ignore
                // it  and must NOT clear it first, or the owner's collector
                // would never see it (StateFlow conflates: a clear before
                // the owner processes the event swallows it).
                val failedRequest = request
                if (failedRequest == null || event.candidate.packageName != failedRequest.packageName) return
                if (isRetiredDownload(event.epoch)) {
                    appendLog("Ignoring a failure from the previous request's download: ${event.message}", LogLevel.Info)
                    return
                }
                appendLog(event.message, LogLevel.Error)
                if (autoRetryActive) {
                    recordFailedAttempt(
                        event.candidate.source,
                        event.candidate.option,
                        manualEntryId = event.candidate.manualEntryId
                    )
                    if (autoRetryQueue.isNullOrEmpty()) {
                        autoRetryActive = false
                        autoRetryQueue = null
                        autoRetryTarget = null
                        showFailure(
                            event.message,
                            event.candidate.source,
                            event.candidate.option,
                            manualEntryId = event.candidate.manualEntryId
                        )
                    } else {
                        appendLog(
                            "Retry: ${event.candidate.displaySourceLabel} did not work  trying the next source.",
                            LogLevel.Warning
                        )
                        DownloadJobManager.clearEvent()
                        lifecycleScope.launch {
                            retryNextNormally(failedRequest)
                        }
                    }
                    return
                }
                if (fastModeActive) {
                    recordFailedAttempt(
                        event.candidate.source,
                        event.candidate.option,
                        manualEntryId = event.candidate.manualEntryId
                    )
                    val activeRequest = request
                    if (activeRequest != null &&
                        (!fastModeQueue.isNullOrEmpty() || plainApkPassPending(activeRequest))
                    ) {
                        appendLog(
                            "Fast Mode: ${event.candidate.source.label} did not work  trying the next source.",
                            LogLevel.Warning
                        )
                        lifecycleScope.launch {
                            if (fastModeRunPolicy == FastModePolicy.LATEST) {
                                fastModeNextLatest(activeRequest)
                            } else {
                                fastModeNext(activeRequest)
                            }
                        }
                    } else {
                        fastModeActive = false
                        fastModeQueue = null
                        val failureDetail = "Fast Mode failed: " +
                            event.message.lineSequence().firstOrNull().orEmpty().take(160)
                        lastFailureMessage = event.message
                        if (activeRequest != null) {
                            uiState = UiState.FastMode(
                                FastModeProgress(
                                    sourceLabel = event.candidate.source.label,
                                    detail = failureDetail,
                                    done = true,
                                    succeeded = false,
                                    result = initialCandidateResult(activeRequest)
                                )
                            )
                        } else {
                            showFailure(
                                event.message,
                                event.candidate.source,
                                event.candidate.option,
                                manualEntryId = event.candidate.manualEntryId
                            )
                        }
                    }
                } else {
                    showFailure(
                        event.message,
                        event.candidate.source,
                        event.candidate.option,
                        manualEntryId = event.candidate.manualEntryId
                    )
                }
            }
            is DownloadJobManager.Event.ValidationMismatch -> {
                // The download itself succeeded; only the version code differs
                // from the request (the parser couldn't know it up front). The
                // file is kept. Only Fast Mode asks the user; the check itself
                // is gated to Fast Mode, so this else branch is defensive only.
                val activeRequest = request
                // Only the activity that owns this request may act on the
                // event. A stale instance (no request, or a different request)
                // must ignore it  and must NOT clear it first, or the owner's
                // collector would never see it (StateFlow conflates: a clear
                // before the owner processes the event swallows it).
                if (activeRequest == null || event.candidate.packageName != activeRequest.packageName) return
                if (fastModeActive) {
                    val label = event.candidate.displaySourceLabel
                    appendLog(
                        "Fast Mode: $label downloaded " +
                            "${event.candidate.versionDisplay}  build differs from requested " +
                            "${activeRequest.versionCodeSummary ?: "version"}. Asking the user.",
                        LogLevel.Warning
                    )
                    val decisionGate = CompletableDeferred<FastModeChoice?>()
                    fastModeDecision = decisionGate
                    val foundText = when {
                        event.foundVersionName != null && event.foundVersionCode != null ->
                            "${event.foundVersionName} (build ${event.foundVersionCode})"
                        event.foundVersionName != null ->
                            event.foundVersionName
                        else ->
                            "build ${event.foundVersionCode ?: "unknown"}"
                    }
                    uiState = UiState.FastMode(
                        FastModeProgress(
                            sourceLabel = label,
                            detail = "Version code mismatch",
                            awaitingDecision = true,
                            mismatchDetail = "Requested ${activeRequest.requestedVersionLabel ?: "version"} " +
                                "(build ${activeRequest.versionCodeSummary ?: "?"}) — " +
                                "$label downloaded $foundText.",
                            manualEntryId = event.candidate.manualEntryId
                        )
                    )
                    lifecycleScope.launch {
                        val decision = decisionGate.await()
                        DownloadJobManager.clearEvent()
                        if (!fastModeActive || decision == null) {
                            event.file.delete()
                            return@launch
                        }
                        if (decision == FastModeChoice.USE) {
                            appendLog(
                                "Fast Mode: using downloaded ${event.candidate.versionDisplay} from " +
                                    "$label despite the code mismatch.",
                                LogLevel.Info
                            )
                            runCatching {
                                returnPreparedFile(activeRequest, event.candidate, event.file, helperSettings)
                            }.onFailure { error ->
                                appendLog(error.message ?: "Could not return the file.", LogLevel.Error)
                                event.file.delete()
                            }
                            fastModeActive = false
                            fastModeQueue = null
                            uiState = UiState.Ready(initialCandidateResult(activeRequest))
                        } else {
                            event.file.delete()
                            appendLog(
                                "Fast Mode: user skipped $label  " +
                                    "trying the next source.",
                                LogLevel.Info
                            )
                            fastModeNext(activeRequest)
                        }
                    }
                } else {
                    DownloadJobManager.clearEvent()
                    DownloadJobManager.setPendingMismatch(event)
                }
            }
            is DownloadJobManager.Event.Cancelled -> {
                if (event.epoch != 0L && event.epoch != DownloadJobManager.currentEpoch) return
                if (pendingSwitchSource != null || pendingSwitchManualEntry != null) {
                    startPendingSwitch()
                    return
                }
                // Only the owning activity may act on a cancellation. A stale
                // instance (no request, or a different package) must ignore
                // it  and must NOT clear it first, or the owner's collector
                // would never see it (StateFlow conflates: a clear before
                // the owner processes the event swallows it).
                val cancelledRequest = request
                if (cancelledRequest == null || event.candidate.packageName != cancelledRequest.packageName) return
                if (isRetiredDownload(event.epoch)) {
                    appendLog("The previous request's download was cancelled.", LogLevel.Info)
                    return
                }
                appendLog("Download cancelled.", LogLevel.Warning)
                autoRetryActive = false
                autoRetryQueue = null
                autoRetryTarget = null
                fastModeActive = false
                fastModeQueue = null
                val activeRequest = request
                uiState = if (activeRequest != null) {
                    UiState.Ready(initialCandidateResult(activeRequest))
                } else {
                    UiState.Idle
                }
            }
        }
    }

    private fun deliverPendingResultIfPresent(request: HelperRequest?): Boolean {
        if (request == null) return false
        val pending = DownloadJobManager.readPendingResult(applicationContext) ?: return false
        // The stored result belongs to a previous request session. A new request
        // for a different app (or for a different version of the same app)
        // invalidates it  drop the pending file and its stale "return to
        // Morphe" notification so the old APK can never be handed back for the
        // new request (e.g. when the old completion notification is tapped
        // while the new request is on screen).
        if (!pending.belongsTo(request)) {
            DownloadJobManager.clearPendingResult(applicationContext)
            cancelCompletionNotification()
            return false
        }
        return deliverResult(pending)
    }

    private fun cancelCompletionNotification() {
        runCatching {
            NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID_DONE)
        }
    }

    /**
     * When Morphe re-requests a package and version that were already
     * downloaded (e.g. a patch failed and the user retries, or the same
     * version needs patching again) and the file still exists because
     * auto-clear is off or a visible copy was saved to Downloads, offer the
     * user the choice: reuse the existing APK or download a fresh copy.
     * Only matches an exact package + version, so a different app or version
     * never gets an offer.
     */
    private fun offerExistingDownloadIfPresent(request: HelperRequest) {
        if (request.callerPackage.isEmpty() || request.requestedVersionName == null) {
            reuseOffer = null
            return
        }
        val existing = DownloadHistoryStore.entries(applicationContext)
            .filter { history ->
                history.packageName == request.packageName &&
                    request.matchesRequestedVersion(history.versionName, null) &&
                    // A phone APK must not be offered for a TV request, nor the reverse.
                    history.fitsFormFactorOf(request)
            }
            // Keep distinct URIs across storage locations (Internal, Downloads, Custom)
            // so the user can choose which location's copy to hand off.
            .distinctBy { it.uri }
            .filter { entry -> historyFileExists(entry) }
            .map { entry -> ReuseOption(entry, historyFileSize(entry)) }
        // Replace any offer left from an earlier request, even with nothing.
        reuseOffer = existing.takeIf { it.isNotEmpty() }
    }

    private fun historyFileExists(entry: DownloadHistoryEntry): Boolean {
        val uri = Uri.parse(entry.uri)
        return runCatching {
            if (entry.uri.startsWith("content://")) {
                contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            } else {
                File(uri.path ?: return@runCatching false).exists()
            }
        }.getOrDefault(false)
    }

    private fun historyFileSize(entry: DownloadHistoryEntry): Long {
        val uri = Uri.parse(entry.uri)
        return runCatching {
            if (entry.uri.startsWith("content://")) {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            } else {
                File(uri.path ?: return@runCatching 0L).length()
            }
        }.getOrDefault(0L)
    }

    /** Hand the selected offered file back to Morphe instead of downloading again. */
    private fun useReuseOffer(option: ReuseOption) {
        reuseOffer = null
        val request = request ?: return
        val entry = option.entry
        if (entry.packageName != request.packageName || !entry.fitsFormFactorOf(request)) {
            appendLog("That earlier download does not fit this request; not reusing it.", LogLevel.Warning)
            return
        }
        // The offer was captured when the request arrived; a download since then may have
        // replaced the file and dropped this record. Hand it off only if it is still there.
        val stillRecorded = DownloadHistoryStore.entries(this).any {
            it.uri == entry.uri && it.timestamp == entry.timestamp
        }
        if (!stillRecorded) {
            appendLog("That earlier download has been replaced since; not reusing it.", LogLevel.Warning)
            return
        }
        appendLog(
            "Reusing previously downloaded ${entry.fileName} for ${request.packageName} " +
                "instead of re-downloading.",
            LogLevel.Info
        )
        if (logcatLoggingEnabled) {
            Log.i(TAG, "Reusing cached download for ${request.packageName}: ${entry.fileName}")
        }
        val pending = PendingDownloadResult(
            uri = entry.uri,
            fileName = entry.fileName,
            packageName = entry.packageName,
            versionName = entry.versionName,
            sourceName = entry.sourceName,
            requestPackage = request.packageName,
            callerPackage = request.callerPackage,
            formFactor = request.pendingFormFactor
        )
        DownloadJobManager.persistPendingResult(pending, applicationContext)
        deliverResult(pending)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (DownloadJobManager.liveHelperTaskId == taskId) {
            DownloadJobManager.liveHelperTaskId = -1
        }
    }

    private fun deliverResult(pending: PendingDownloadResult): Boolean {
        if (getCallingActivity() == null) return false
        val uri = Uri.parse(pending.uri)
        val result = Intent().apply {
            data = uri
            clipData = ClipData.newUri(contentResolver, pending.fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(DownloadHelperContract.EXTRA_RESULT_PACKAGE_NAME, pending.packageName)
            putExtra(DownloadHelperContract.EXTRA_RESULT_VERSION_NAME, pending.versionName)
            putExtra(DownloadHelperContract.EXTRA_RESULT_SOURCE_NAME, pending.sourceName)
            putExtra(DownloadHelperContract.EXTRA_RESULT_FILE_NAME, pending.fileName)
        }
        setResult(Activity.RESULT_OK, result)
        appendLog("Returned ${pending.fileName} to ${pending.callerPackage}.")
        if (logcatLoggingEnabled) {
            Log.i(
                TAG,
                "Query result: OK package=${pending.packageName}, " +
                    "version=${pending.versionName ?: "any"}, source=${pending.sourceName}, " +
                    "file=${pending.fileName}, uri=${pending.uri}"
            )
        }
        DownloadJobManager.clearPendingResult(applicationContext)
        cancelCompletionNotification()
        finish()
        return true
    }

    private suspend fun returnPreparedFile(
        request: HelperRequest,
        candidate: DownloadCandidate,
        file: File,
        settings: HelperSettings
    ) {
        val formFactorMismatch = withContext(Dispatchers.IO) { fileMissesFormFactorOf(request, file) }
        val handoff = withContext(Dispatchers.IO) {
            var prepared = prepareDownloadHandoff(file, settings)
            val canGrant = runCatching {
                grantUriPermission(
                    request.callerPackage,
                    prepared.uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess
            if (!canGrant) {
                AppLog.record(
                    LogLevel.Warning,
                    "Morphe could not be granted access to the saved copy; handing off the cache file."
                )
                prepared = cacheHandoff(file)
            }
            recordHandOff(
                request,
                candidate,
                file,
                prepared.uri,
                storage = prepared.location,
                isCached = !prepared.savedCopy && settings.downloadRetention == dev.rushi.apkdownloadhelper.storage.DownloadRetention.AFTER_HANDOFF
            )
            prepared
        }
        val pending = PendingDownloadResult(
            uri = handoff.uri.toString(),
            fileName = file.name,
            packageName = candidate.packageName,
            versionName = candidate.versionName,
            sourceName = candidate.source.label,
            requestPackage = request.packageName,
            callerPackage = request.callerPackage,
            formFactor = request.pendingFormFactor,
            formFactorMismatch = formFactorMismatch
        )
        DownloadJobManager.persistPendingResult(pending, applicationContext)
        scheduleHandoffCleanup(file, handoff, settings)
        if (!deliverResult(pending)) {
            appendLog(
                "File is ready; ${request.callerPackage} can request it again to receive it.",
                LogLevel.Warning
            )
        }
    }

    private fun returnPickedFile(candidate: DownloadCandidate, uri: Uri?) {
        val activeRequest = request ?: return
        val settings = helperSettings

        if (uri == null) {
            appendLog("File selection canceled.", LogLevel.Warning)
            return
        }

        appendLog("Checking manually selected file for ${candidate.source.label}.")
        uiState = UiState.CheckingPickedFile(candidate)

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = copyPickedFileToTemporary(candidate, uri)
                    validateDownloadedArtifact(this@MainActivity, activeRequest, candidate, file)
                    file
                }
            }

            result
                .onSuccess { file ->
                    appendLog("Selected file validated: ${file.name} (${file.length()} bytes).")
                    runCatching {
                        returnPreparedFile(activeRequest, candidate, file, settings)
                    }.onFailure { error ->
                        val message = (error.message ?: getString(R.string.download_err_could_not_return_selected_apk))
                            .withManualModeHint()
                        appendLog(message, LogLevel.Error)
                        showFailure(message, candidate.source, candidate.option)
                    }
                }
                .onFailure { error ->
                    // A code-mismatch keeps the file (so Fast Mode can ask); the
                    // picked-file flow has no ask, so clean it up here.
                    if (error is VersionCodeMismatchException) {
                        error.file.delete()
                    }
                    val message = (error.message ?: getString(R.string.download_err_selected_file_unusable))
                        .withManualModeHint()
                    appendLog(message, LogLevel.Error)
                    showFailure(message, candidate.source, candidate.option)
                }
        }
    }

    private fun returnInstalledApp(candidate: DownloadCandidate) {
        val activeRequest = request ?: return
        if (activeRequest.targetsOtherDevice) {
            // The app installed here is this device's build, not the one Morphe asked for.
            appendLog("The installed app is this device's build, not a ${activeRequest.formFactor?.label} build.", LogLevel.Warning)
            return
        }
        if (!isPackageInstalled(candidate.packageName)) {
            appendLog("${candidate.packageName} is not installed yet.", LogLevel.Warning)
            installedPackageRefreshToken++
            return
        }

        val result = Intent().apply {
            putExtra(DownloadHelperContract.EXTRA_RESULT_USE_INSTALLED_APP, true)
            putExtra(DownloadHelperContract.EXTRA_RESULT_PACKAGE_NAME, candidate.packageName)
            putExtra(DownloadHelperContract.EXTRA_RESULT_VERSION_NAME, candidate.versionName)
            putExtra(DownloadHelperContract.EXTRA_RESULT_SOURCE_NAME, candidate.source.label)
        }

        setResult(Activity.RESULT_OK, result)
        appendLog("Returned installed ${candidate.packageName} to ${activeRequest.callerPackage}.")
        if (logcatLoggingEnabled) {
            Log.i(
                TAG,
                "Query result: OK package=${candidate.packageName}, " +
                    "version=${candidate.versionName ?: "any"}, source=${candidate.source.label}, " +
                    "useInstalledApp=true"
            )
        }
        finish()
    }

    private fun copyPickedFileToTemporary(candidate: DownloadCandidate, uri: Uri): File {
        val displayName = displayNameForUri(uri)
        val extension = displayName
            ?.substringAfterLast('.', "")
            ?.takeIf { it.isNotBlank() && it != displayName }
            ?: candidate.fileKind.takeUnless { it.equals("web", ignoreCase = true) }
            ?: request?.requestedFileKinds?.orderedFileKinds()?.firstOrNull()
            ?: "apk"
        val outputName = displayName
            ?.takeIf(String::isNotBlank)
            ?: "${candidate.packageName}-${candidate.versionName ?: "manual"}.$extension"
        val outputFile = temporaryDownloadsDir().apply { mkdirs() }.uniqueChild(outputName)

        try {
            val bytesCopied = contentResolver.openInputStream(uri)?.use { input ->
                outputFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error(getString(R.string.download_err_could_not_open_selected_file))
            check(bytesCopied > 0L) { getString(R.string.download_err_selected_file_empty) }
            return outputFile
        } catch (error: Throwable) {
            outputFile.delete()
            throw error
        }
    }

    private fun displayNameForUri(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
            ?.takeIf(String::isNotBlank)


}

internal val historyTimeFormat = SimpleDateFormat("MMM d, HH:mm", Locale.US)

internal fun formatHistoryTimestamp(timestamp: Long): String =
    synchronized(historyTimeFormat) { historyTimeFormat.format(Date(timestamp)) }

internal fun fileNameMimeType(fileName: String): String =
    when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
        "apk" -> "application/vnd.android.package-archive"
        // Not application/zip: MediaStore and SAF append .zip when the display
        // name does not already end in the MIME type's extension, turning
        // app.apkm into app.apkm.zip. The generic type keeps the real suffix.
        else -> "application/octet-stream"
    }

internal fun Context.isHistoryUriUsable(uriString: String): Boolean {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
    return runCatching {
        contentResolver.openInputStream(uri)?.use { } != null
    }.getOrDefault(false)
}

internal fun File.mimeType(): String = when (extension.lowercase(Locale.US)) {
    "apk" -> "application/vnd.android.package-archive"
    // Keep the archive's own extension. Using application/zip here makes the
    // Downloads provider save app.apkm as app.apkm.zip.
    else -> "application/octet-stream"
}

internal fun File.uniqueChild(fileName: String): File {
    val safeName = fileName.sanitizeFileName()
    val base = safeName.substringBeforeLast('.', safeName)
    val extension = safeName.substringAfterLast('.', "")
        .takeIf { it != safeName && it.isNotBlank() }
        ?.let { ".$it" }
        .orEmpty()
    var candidate = File(this, safeName)
    var index = 1
    while (candidate.exists()) {
        candidate = File(this, "$base ($index)$extension")
        index++
    }
    return candidate
}

@Composable
internal fun HelperTheme(
    themeMode: ThemeMode,
    themeStyle: ThemeStyle,
    pureBlackTheme: Boolean,
    accentColorHex: String,
    blurEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    // A stored Material You choice is downgraded rather than dropped on devices
    // that do not expose the platform palette, so the setting survives a move
    // back to a newer phone.
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val style = if (themeStyle == ThemeStyle.MATERIAL_YOU && !supportsDynamicColor) {
        ThemeStyle.MORPHE
    } else {
        themeStyle
    }
    val base = when (style) {
        ThemeStyle.MONOCHROME -> if (dark) monochromeDarkColorScheme() else monochromeLightColorScheme()
        ThemeStyle.MATERIAL_YOU -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            if (dark) appDarkColorScheme() else appLightColorScheme()
        }

        ThemeStyle.MORPHE -> if (dark) appDarkColorScheme() else appLightColorScheme()
    }
    val colorScheme = base
        .let { if (dark && pureBlackTheme) it.withPureBlack() else it }
        // A custom accent belongs to the Morphe style alone: the other two own
        // their colours, so leaving one applied there would contradict the choice.
        .let {
            if (style == ThemeStyle.MORPHE) {
                accentColorHex.toAccentColorOrNull()
                    ?.let { accent -> it.withCustomAccent(accent, dark) } ?: it
            } else {
                it
            }
        }
    // The manager draws edge-to-edge behind fully transparent bars and lets each
    // screen apply its own status/navigation bar insets, so the helper adopts the
    // same setup. The appearance flags still decide whether the transparent bars
    // render light or dark icons.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = Color.Transparent.toArgb()
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            // Otherwise the system paints an opaque contrast scrim behind the
            // bars (set by default on Android 10+), which does not follow the
            // app background and shows as a lighter status/nav bar border in
            // dark mode on some devices. Mirrors the PotHelper fix.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
        }
    }
    // Decorations the scheme cannot reach (the brand gradient, generated letter
    // tiles) read this to flatten themselves in monochrome mode.
    CompositionLocalProvider(
        LocalMonochromeTheme provides (style == ThemeStyle.MONOCHROME),
        LocalBlurEnabled provides blurEnabled,
        LocalRippleConfiguration provides null
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}

@Composable
internal fun HelperButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    DialogButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        filled = true
    )
}

@Composable
internal fun HelperOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    DialogButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        filled = false
    )
}

// ---- In-app captcha browser: a real WebView that passes Cloudflare-style
// challenges, captures the download URL the page produces, and hands it to the
// normal download pipeline. Any source that gates its file behind a captcha can
// opt in by setting DownloadCandidate.captchaUrl.