package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.download.LeanbackLauncherTracker
import dev.rushi.apkdownloadhelper.download.ManifestDeviceDeclarations
import dev.rushi.apkdownloadhelper.download.isUsesFeatureRequired
import dev.rushi.apkdownloadhelper.download.belongsTo
import dev.rushi.apkdownloadhelper.download.belongsToCurrentSession
import dev.rushi.apkdownloadhelper.download.supportedFormFactors
import dev.rushi.apkdownloadhelper.play.*
import dev.rushi.apkdownloadhelper.sources.AptoideParser
import dev.rushi.apkdownloadhelper.sources.aptoideDeviceFilter
import dev.rushi.apkdownloadhelper.storage.DownloadHistoryEntry
import dev.rushi.apkdownloadhelper.storage.fitsFormFactorOf
import dev.rushi.apkdownloadhelper.ui.model.*

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.Properties

class DeviceTargetingTest {

    private val tvRequest = testRequest(versionName = "1.0").copy(formFactor = FormFactor.TV)

    // --- Which device the build is for ---

    @Test
    fun `the running device is read from its features`() {
        assertEquals(FormFactor.MOBILE, formFactorOfFeatures(setOf("android.hardware.touchscreen")))
        assertEquals(FormFactor.TV, formFactorOfFeatures(setOf("android.software.leanback")))
        assertEquals(FormFactor.TV, formFactorOfFeatures(emptySet(), televisionUiMode = true))
        assertEquals(FormFactor.WEARABLE, formFactorOfFeatures(setOf("android.hardware.type.watch")))
        assertEquals(FormFactor.AUTOMOTIVE, formFactorOfFeatures(setOf("android.hardware.type.automotive")))
    }

    @Test
    fun `only a non-phone build for a different device targets another device`() {
        assertFalse(testRequest().targetsOtherDevice)
        assertFalse(testRequest().withRunningFormFactor(FormFactor.TV).targetsOtherDevice)
        assertFalse(testRequest().copy(formFactor = FormFactor.MOBILE).targetsOtherDevice)
        assertTrue(tvRequest.targetsOtherDevice)
        assertTrue(tvRequest.withRunningFormFactor(FormFactor.MOBILE).targetsOtherDevice)
        assertFalse(tvRequest.withRunningFormFactor(FormFactor.TV).targetsOtherDevice)
        assertTrue(tvRequest.withRunningFormFactor(FormFactor.TV).targetsThisNonMobileDevice)
    }

    @Test
    fun `abis widen to 32-bit first only for a build on another device`() {
        assertEquals(listOf("arm64-v8a"), testRequest().availableAbis)
        assertEquals(listOf("arm64-v8a"), testRequest().copy(formFactor = FormFactor.MOBILE).availableAbis)
        assertEquals(listOf("armeabi-v7a", "armeabi", "arm64-v8a"), tvRequest.availableAbis)
        assertEquals(listOf("arm64-v8a"), tvRequest.withRunningFormFactor(FormFactor.TV).availableAbis)
    }

    @Test
    fun `the phone's device code is not put first for a build on another device`() {
        val request = tvRequest.copy(versionCodes = linkedSetOf(10L, 20L), deviceVersionCode = 20L)
        assertEquals(listOf(10L, 20L), request.requestedVersionCodes.toList())
        assertEquals(listOf(20L, 10L), request.withRunningFormFactor(FormFactor.TV).requestedVersionCodes.toList())
    }

    // --- Which device Google Play is told about ---

    @Test
    fun `play is told about this device unless a non-phone build is for another device`() {
        assertEquals(PlayProfileKind.THIS_DEVICE, playProfileKind(testRequest()))
        assertEquals(PlayProfileKind.THIS_DEVICE, playProfileKind(testRequest().copy(formFactor = FormFactor.MOBILE)))
        assertEquals(PlayProfileKind.OTHER_TV, playProfileKind(tvRequest))
        assertEquals(
            PlayProfileKind.THIS_TV_WITH_PARTNER_FEATURES,
            playProfileKind(tvRequest.withRunningFormFactor(FormFactor.TV))
        )
        val watch = testRequest().copy(formFactor = FormFactor.WEARABLE)
        assertEquals(PlayProfileKind.OTHER_WATCH, playProfileKind(watch))
        assertEquals(PlayProfileKind.THIS_DEVICE, playProfileKind(watch.withRunningFormFactor(FormFactor.WEARABLE)))
        val car = testRequest().copy(formFactor = FormFactor.AUTOMOTIVE)
        assertEquals(PlayProfileKind.OTHER_CAR, playProfileKind(car))
        assertEquals(PlayProfileKind.THIS_DEVICE, playProfileKind(car.withRunningFormFactor(FormFactor.AUTOMOTIVE)))
    }

    @Test
    fun `each play profile gets its own login`() {
        assertEquals("device", playProfileKey(testRequest()))
        assertEquals("device", playProfileKey(testRequest().copy(formFactor = FormFactor.MOBILE)))
        assertEquals("tv:34", playProfileKey(tvRequest))
        assertEquals("tv:34", playProfileKey(tvRequest.copy(minSdk = 31)))
        assertEquals("tv:36", playProfileKey(tvRequest.copy(minSdk = 36)))
        assertEquals("device-tv", playProfileKey(tvRequest.withRunningFormFactor(FormFactor.TV)))
        assertEquals("wear:35", playProfileKey(testRequest().copy(formFactor = FormFactor.WEARABLE)))
        assertEquals("car:35", playProfileKey(testRequest().copy(formFactor = FormFactor.AUTOMOTIVE)))
        assertEquals("device", playProfileKey(testRequest().copy(formFactor = FormFactor.WEARABLE).withRunningFormFactor(FormFactor.WEARABLE)))
    }

    private fun shippedProfile(name: String) = Properties().apply {
        java.io.File("src/main/res/raw/$name.properties").inputStream().use(::load)
    }

    @Test
    fun `the shipped profiles describe the right device types`() {
        fun features(p: Properties) = p.getProperty("Features").split(',').toSet()

        val tv = shippedProfile("play_profile_tv_kirkwood")
        assertTrue("android.software.leanback" in features(tv))
        assertTrue("android.hardware.type.television" in features(tv))
        assertFalse("com.google.android.feature.tv.BBC" in features(tv))
        assertEquals("34", tv.getProperty("Build.VERSION.SDK_INT"))

        val wear = shippedProfile("play_profile_wear")
        assertTrue("android.hardware.type.watch" in features(wear))
        assertTrue("com.google.android.wearable" in wear.getProperty("SharedLibraries").split(','))
        assertEquals(WEAR_PROFILE_SDK.toString(), wear.getProperty("Build.VERSION.SDK_INT"))

        val car = shippedProfile("play_profile_car")
        assertTrue("android.hardware.type.automotive" in features(car))
        assertTrue("android.car" in car.getProperty("SharedLibraries").split(','))
        assertEquals(CAR_PROFILE_SDK.toString(), car.getProperty("Build.VERSION.SDK_INT"))

        for (profile in listOf(tv, wear, car)) {
            assertFalse("android.hardware.type.watch" in features(profile) && profile !== wear)
            assertTrue(profile.getProperty("Build.FINGERPRINT").isNotBlank())
        }
    }

    @Test
    fun `only a tv build on a tv falls back to the shipped tv profile`() {
        // BBC iPlayer for Android TV is only listed for approved TV models: Play answers
        // "not supported" for a Thomson box's own identity but serves the Google TV Streamer.
        assertEquals(PlayProfileKind.OTHER_TV, fallbackPlayProfileKind(PlayProfileKind.THIS_TV_WITH_PARTNER_FEATURES))
        assertEquals(null, fallbackPlayProfileKind(PlayProfileKind.THIS_DEVICE))
        assertEquals(null, fallbackPlayProfileKind(PlayProfileKind.OTHER_TV))
        assertEquals(null, fallbackPlayProfileKind(PlayProfileKind.OTHER_WATCH))
        assertEquals(null, fallbackPlayProfileKind(PlayProfileKind.OTHER_CAR))
    }

    @Test
    fun `the fallback signs in separately from the tv's own login`() {
        val onTv = tvRequest.withRunningFormFactor(FormFactor.TV)
        assertEquals("device-tv", playProfileKey(onTv))
        assertEquals("tv:34", playProfileKey(onTv, PlayProfileKind.OTHER_TV))
        assertEquals("tv:36", playProfileKey(onTv.copy(minSdk = 36), PlayProfileKind.OTHER_TV))
    }

    @Test
    fun `the log names the device Play is told about`() {
        val tv = shippedProfile("play_profile_tv_kirkwood").withExtraFeatures(TV_PARTNER_FEATURES)
        assertEquals(
            "Google TV Streamer, Android 14 (SDK 34), armeabi-v7a,armeabi, television, partner features BBC",
            playProfileDescription(tv)
        )
        assertTrue(playProfileDescription(shippedProfile("play_profile_wear")).contains(", watch"))
        assertTrue(playProfileDescription(shippedProfile("play_profile_car")).contains(", automotive"))
    }

    @Test
    fun `partner features are added without dropping existing ones`() {
        val properties = Properties().apply { setProperty("Features", "android.software.leanback,a.b") }
            .withExtraFeatures(TV_PARTNER_FEATURES)
        assertEquals("android.software.leanback,a.b,com.google.android.feature.tv.BBC", properties.getProperty("Features"))
    }

    @Test
    fun `the android version is only ever raised to the build's minimum`() {
        fun sdkAfter(minSdk: Int?) = Properties()
            .apply { setProperty("Build.VERSION.SDK_INT", "34"); setProperty("Build.VERSION.RELEASE", "14") }
            .withMinSdk(minSdk)

        assertEquals("34", sdkAfter(null).getProperty("Build.VERSION.SDK_INT"))
        assertEquals("34", sdkAfter(31).getProperty("Build.VERSION.SDK_INT"))
        assertEquals("36", sdkAfter(36).getProperty("Build.VERSION.SDK_INT"))
        assertEquals("16", sdkAfter(36).getProperty("Build.VERSION.RELEASE"))
    }

    @Test
    fun `the user's languages replace the profile's`() {
        val names = userLocaleNames(listOf(Locale.UK, Locale.FRENCH))
        assertEquals(listOf("en_GB", "en", "fr"), names)
        val properties = Properties().apply { setProperty("Locales", "en,en_US") }.withLocales(names)
        assertEquals("en_GB,en,fr", properties.getProperty("Locales"))
        assertEquals("en,en_US", Properties().apply { setProperty("Locales", "en,en_US") }.withLocales(emptyList()).getProperty("Locales"))
    }

    @Test
    fun `the play card only explains other-device installs`() {
        assertEquals(null, playStoreOtherDeviceNote(testRequest()))
        assertEquals(null, playStoreOtherDeviceNote(tvRequest.withRunningFormFactor(FormFactor.TV)))
        assertTrue(playStoreOtherDeviceNote(tvRequest)!!.contains("install it on your TV"))
    }

    // --- Sources that cannot tell device builds apart ---

    private fun candidate(source: DownloadSource, note: String? = null) = DownloadCandidate(
        source = source, name = "A", packageName = "com.example.app", versionName = "1.0", versionCode = 1L,
        url = "https://example.com", fileKind = "apk", option = CandidateOption.LATEST, directDownload = true,
        versionStatus = VersionStatus.LATEST, formatMatches = true, note = note
    )

    @Test
    fun `phone and legacy requests have no blind sources and no caveats`() {
        val all = DownloadSource.entries.map { candidate(it) }
        assertTrue(testRequest().formFactorBlindSources().isEmpty())
        assertTrue(testRequest().copy(formFactor = FormFactor.MOBILE).formFactorBlindSources().isEmpty())
        assertEquals(all, testRequest().withFormFactorCaveats(all))
    }

    @Test
    fun `blind sources depend on the device type`() {
        assertEquals(
            setOf(DownloadSource.APK_PURE, DownloadSource.APK_CUBE, DownloadSource.UPTODOWN),
            tvRequest.formFactorBlindSources()
        )
        assertEquals(
            setOf(DownloadSource.APK_PURE, DownloadSource.APK_CUBE, DownloadSource.UPTODOWN, DownloadSource.APTOIDE),
            testRequest().copy(formFactor = FormFactor.WEARABLE).formFactorBlindSources()
        )
    }

    @Test
    fun `only blind sources get a caveat, kept after any existing note`() {
        val result = tvRequest.withFormFactorCaveats(
            listOf(candidate(DownloadSource.APK_MIRROR), candidate(DownloadSource.APK_PURE, note = "Captcha"))
        )
        assertEquals(null, result[0].note)
        assertTrue(result[1].note!!.startsWith("Captcha\nAPKPure lists TV and phone builds together"))
    }

    // --- Aptoide's device filter ---

    private fun decoded(filter: String?) = filter?.let { String(java.util.Base64.getDecoder().decode(it)) }

    @Test
    fun `aptoide is filtered only for tv requests`() {
        assertEquals(null, aptoideDeviceFilter(testRequest(), 35))
        assertEquals(null, aptoideDeviceFilter(testRequest().copy(formFactor = FormFactor.MOBILE), 35))
        assertEquals(null, aptoideDeviceFilter(testRequest().copy(formFactor = FormFactor.WEARABLE), 35))
    }

    @Test
    fun `a tv filter for another device asks for 32-bit first without plain armeabi`() {
        assertEquals("maxSdk=34&myCPU=armeabi-v7a,arm64-v8a&leanback=1", decoded(aptoideDeviceFilter(tvRequest, 35)))
        assertEquals(
            "maxSdk=36&myCPU=armeabi-v7a,arm64-v8a&leanback=1",
            decoded(aptoideDeviceFilter(tvRequest.copy(minSdk = 36), 35))
        )
    }

    @Test
    fun `a tv filter on a tv uses the tv's own android version and abis`() {
        assertEquals(
            "maxSdk=31&myCPU=arm64-v8a&leanback=1",
            decoded(aptoideDeviceFilter(tvRequest.withRunningFormFactor(FormFactor.TV), 31))
        )
    }

    @Test
    fun `aptoide sends no filter for a phone request`() = kotlinx.coroutines.runBlocking {
        val api = FakeAptoideApi()
        runCatching {
            AptoideParser(testParserContext(pages = emptyMap(), aptoideApi = api)).findCandidates(testRequest(versionName = "1.0"), CandidateOption.LATEST)
        }
        assertTrue(api.deviceFilters.isNotEmpty())
        assertTrue(api.deviceFilters.all { it == null })
    }

    @Test
    fun `aptoide sends the tv filter on every api call for a tv request`() = kotlinx.coroutines.runBlocking {
        val api = FakeAptoideApi()
        runCatching {
            AptoideParser(testParserContext(pages = emptyMap(), aptoideApi = api)).findCandidates(tvRequest, CandidateOption.REQUESTED)
        }
        assertTrue(api.deviceFilters.isNotEmpty())
        assertTrue(api.deviceFilters.all { it != null })
    }

    // --- Reusing an earlier download ---

    private fun entry(formFactor: String?) = DownloadHistoryEntry(
        timestamp = 0L, appName = "A", packageName = "com.example.app", versionName = "1.0",
        sourceName = "S", fileName = "f.apk", fileKind = "apk", uri = "file:///f.apk", formFactor = formFactor
    )

    @Test
    fun `old and phone downloads are reused only for phone or legacy requests`() {
        assertTrue(entry(null).fitsFormFactorOf(testRequest()))
        assertTrue(entry(null).fitsFormFactorOf(testRequest().copy(formFactor = FormFactor.MOBILE)))
        assertTrue(entry("mobile").fitsFormFactorOf(testRequest()))
        assertFalse(entry(null).fitsFormFactorOf(tvRequest))
    }

    @Test
    fun `a tv download is reused only for a tv request`() {
        assertTrue(entry("tv").fitsFormFactorOf(tvRequest))
        assertFalse(entry("tv").fitsFormFactorOf(testRequest()))
        assertFalse(entry("tv").fitsFormFactorOf(testRequest().copy(formFactor = FormFactor.WEARABLE)))
    }

    @Test
    fun `a download whose manifest did not match is never reused`() {
        assertFalse(entry("tv").copy(formFactorMismatch = true).fitsFormFactorOf(tvRequest))
    }

    private fun pending(formFactor: String?) = PendingDownloadResult(
        uri = "content://x/f.apk", fileName = "f.apk", packageName = "com.example.app",
        versionName = "1.0", sourceName = "S", requestPackage = "com.example.app",
        callerPackage = "app.morphe.manager", formFactor = formFactor
    )

    @Test
    fun `a pending result answers only a request for the same device type`() {
        val phone = testRequest(versionName = "1.0")
        // Older results (none stored) and phone results keep matching phone requests.
        assertTrue(pending(null).belongsTo(phone))
        assertTrue(pending("mobile").belongsTo(phone.copy(formFactor = FormFactor.MOBILE)))
        assertTrue(pending(null).belongsTo(phone.copy(formFactor = FormFactor.MOBILE)))
        assertFalse(pending(null).belongsTo(tvRequest))
        assertTrue(pending("tv").belongsTo(tvRequest))
        assertFalse(pending("tv").belongsTo(phone))
    }

    @Test
    fun `a pending result known to be the wrong device's build is not reused`() {
        assertFalse(pending("tv").copy(formFactorMismatch = true).belongsTo(tvRequest))
    }

    @Test
    fun `a live completion answers only a request for the same device type`() {
        val phone = testRequest(versionName = "1.0")
        val epoch = DownloadJobManager.currentEpoch
        assertTrue(pending(null).belongsToCurrentSession(phone, epoch))
        assertFalse(pending(null).belongsToCurrentSession(tvRequest, epoch))
        assertTrue(pending("tv").belongsToCurrentSession(tvRequest, epoch))
        assertFalse(pending("tv").belongsToCurrentSession(phone, epoch))
        // The request it was downloaded for still gets it, with the validation warning.
        assertTrue(pending("tv").copy(formFactorMismatch = true).belongsToCurrentSession(tvRequest, epoch))
    }

    // --- What a downloaded build's manifest says ---

    @Test
    fun `uses-feature required defaults to true and an unresolved value counts as optional`() {
        assertTrue(isUsesFeatureRequired(null))
        assertTrue(isUsesFeatureRequired("true"))
        assertFalse(isUsesFeatureRequired("false"))
        assertFalse(isUsesFeatureRequired("resourceId:0x7f050001"))
    }

    @Test
    fun `only an activity's leanback launcher entry counts, not one in queries`() {
        val queries = LeanbackLauncherTracker().apply {
            start("queries"); start("intent")
            start("category", "android.intent.category.LEANBACK_LAUNCHER")
            end("category"); end("intent"); end("queries")
            start("activity"); start("intent-filter")
            start("category", "android.intent.category.LAUNCHER")
        }
        assertFalse(queries.found)

        val alias = LeanbackLauncherTracker().apply {
            start("activity-alias"); start("intent-filter")
            start("category", "android.intent.category.LEANBACK_LAUNCHER")
        }
        assertTrue(alias.found)
    }

    @Test
    fun `a phone-only manifest supports only phones`() {
        assertEquals(setOf(FormFactor.MOBILE), ManifestDeviceDeclarations().supportedFormFactors())
    }

    @Test
    fun `a tv-only manifest supports only tvs`() {
        val tvOnly = ManifestDeviceDeclarations(
            usesFeatures = mapOf("android.software.leanback" to true, "android.hardware.touchscreen" to false),
            hasLeanbackLauncher = true
        )
        assertEquals(setOf(FormFactor.TV), tvOnly.supportedFormFactors())
    }

    @Test
    fun `one apk for phone and tv supports both`() {
        val both = ManifestDeviceDeclarations(
            usesFeatures = mapOf("android.software.leanback" to false),
            hasLeanbackLauncher = true
        )
        assertEquals(setOf(FormFactor.TV, FormFactor.MOBILE), both.supportedFormFactors())
    }

    @Test
    fun `a wear os manifest supports watches`() {
        val wear = ManifestDeviceDeclarations(usesFeatures = mapOf("android.hardware.type.watch" to true))
        assertEquals(setOf(FormFactor.WEARABLE), wear.supportedFormFactors())
    }
}
