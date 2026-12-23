package dev.rushi.apkdownloadhelper.desktop

import dev.rushi.apkdownloadhelper.download.ApkDownloader
import dev.rushi.apkdownloadhelper.download.SessionCookies
import dev.rushi.apkdownloadhelper.gson
import dev.rushi.apkdownloadhelper.sources.ApkCubeParser
import dev.rushi.apkdownloadhelper.sources.ApkMirrorApi
import dev.rushi.apkdownloadhelper.sources.ApkMirrorParser
import dev.rushi.apkdownloadhelper.sources.ApkPureApi
import dev.rushi.apkdownloadhelper.sources.ApkPureParser
import dev.rushi.apkdownloadhelper.sources.ApkSourceParser
import dev.rushi.apkdownloadhelper.sources.AptoideApi
import dev.rushi.apkdownloadhelper.sources.AptoideParser
import dev.rushi.apkdownloadhelper.sources.MorpheLinkParser
import dev.rushi.apkdownloadhelper.sources.MorpheResolver
import dev.rushi.apkdownloadhelper.sources.OkHttpSourceTextFetcher
import dev.rushi.apkdownloadhelper.sources.SourceParserContext
import dev.rushi.apkdownloadhelper.sources.UptodownMobileApi
import dev.rushi.apkdownloadhelper.sources.UptodownParser
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * The web sources the desktop helper walks, in the same order as the app's defaults.
 * Aurora and Play are left out: they need Android device profiles.
 */
internal val DESKTOP_SOURCES: List<DownloadSource> = listOf(
    DownloadSource.APK_MIRROR,
    DownloadSource.UPTODOWN,
    DownloadSource.APK_PURE,
    DownloadSource.APK_CUBE,
    DownloadSource.MORPHE_LINK
)

internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/** Builds the same parser stack and downloader the Android app uses, without Android. */
internal class DesktopSources {
    private val browserUserAgent = DESKTOP_USER_AGENT

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(SessionCookies)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", browserUserAgent)
                    .build()
            )
        }
        .build()

    private val apkPureClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(SessionCookies)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "APKPure/3.19.39 (Aegon)")
                    .build()
            )
        }
        .build()

    /** One hop only: APKPure's direct endpoint answers with the file URL in its Location. */
    private val apkPureDirectClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .cookieJar(SessionCookies)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", browserUserAgent)
                    .build()
            )
        }
        .build()

    private val uptodownApi = UptodownMobileApi(
        OkHttpClient.Builder()
            .cookieJar(SessionCookies)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    )

    private val apkPureApi = Retrofit.Builder()
        .client(apkPureClient)
        .baseUrl("https://tapi.pureapk.com/")
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(ApkPureApi::class.java)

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
        hostGapsMillis = mapOf("www.apkmirror.com" to 800L)
    )

    private val parserContext = SourceParserContext(
        fetcher = sourceTextFetcher,
        apkPureApi = apkPureApi,
        aptoideApi = aptoideApi,
        uptodownApi = uptodownApi,
        apkMirrorApi = apkMirrorApi,
        resolveViaMorphe = { request -> MorpheResolver.resolve(request) },
        isSourceEnabled = { source -> source in DESKTOP_SOURCES },
        resolveRedirect = { url ->
            runCatching {
                apkPureDirectClient.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                    response.header("Location")
                }
            }.getOrNull()
        }
    )

    val parsers: Map<DownloadSource, ApkSourceParser> = run {
        val apkMirrorParser = ApkMirrorParser(parserContext)
        val uptodownParser = UptodownParser(parserContext)
        val apkPureParser = ApkPureParser(parserContext)
        val apkCubeParser = ApkCubeParser(parserContext)
        val aptoideParser = AptoideParser(parserContext)
        mapOf(
            DownloadSource.APK_MIRROR to apkMirrorParser,
            DownloadSource.UPTODOWN to uptodownParser,
            DownloadSource.APK_PURE to apkPureParser,
            DownloadSource.APK_CUBE to apkCubeParser,
            DownloadSource.APTOIDE to aptoideParser,
            DownloadSource.MORPHE_LINK to MorpheLinkParser(
                ctx = parserContext,
                delegates = listOf(
                    apkMirrorParser,
                    uptodownParser,
                    apkPureParser,
                    apkCubeParser,
                    aptoideParser
                )
            )
        )
    }

    /** Download client with a longer read timeout for big files; keeps a captured User-Agent. */
    private val downloadClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(SessionCookies)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val userAgent = chain.request().header("User-Agent") ?: browserUserAgent
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .build()
            )
        }
        .build()

    val downloader = ApkDownloader(downloadClient, apkPureClient)
}
