package dev.rushi.apkdownloadhelper.play

import android.content.Context
import android.os.LocaleList
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.ui.model.FormFactor
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.isNonMobileRequest
import dev.rushi.apkdownloadhelper.ui.model.targetsThisNonMobileDevice
import java.util.Locale
import java.util.Properties

/**
 * Partner features TV apps declare as required. Play only serves such an app to a
 * device that lists them; an app that does not ask for one ignores it. BBC iPlayer for
 * Android TV requires `com.google.android.feature.tv.BBC` alongside leanback.
 */
internal val TV_PARTNER_FEATURES = listOf("com.google.android.feature.tv.BBC")

/** Which device Google Play is told about for a request. */
internal enum class PlayProfileKind(val cacheKey: String) {
    /** This device as it is: every request without a form factor, and every phone request. */
    THIS_DEVICE("device"),

    /** This device is a TV and the request is for a TV build: as it is, plus partner features. */
    THIS_TV_WITH_PARTNER_FEATURES("device-tv"),

    /** A TV build asked for from another kind of device: a shipped Android TV identity. */
    OTHER_TV("tv"),

    /** A Wear OS build asked for from another kind of device: a shipped Wear OS identity. */
    OTHER_WATCH("wear"),

    /** A car build asked for from another kind of device: a shipped Android Automotive identity. */
    OTHER_CAR("car"),

    /**
     * A non-phone build of a kind the helper has no profile for. This device's own
     * profile would only fetch its own build, so Play is not asked at all. Unreachable
     * while every [FormFactor] has a profile; kept so a new one fails safe.
     */
    UNAVAILABLE("none")
}

/** A device profile shipped in res/raw, with the Android version it declares. */
internal data class ShippedPlayProfile(val rawResource: Int, val sdk: Int)

private fun shippedProfileOf(kind: PlayProfileKind): ShippedPlayProfile? = when (kind) {
    PlayProfileKind.OTHER_TV -> ShippedPlayProfile(R.raw.play_profile_tv_kirkwood, 34)
    PlayProfileKind.OTHER_WATCH -> ShippedPlayProfile(R.raw.play_profile_wear, WEAR_PROFILE_SDK)
    PlayProfileKind.OTHER_CAR -> ShippedPlayProfile(R.raw.play_profile_car, CAR_PROFILE_SDK)
    else -> null
}

/**
 * The profile to try when Play offers nothing for [kind]. A TV build asked for on a TV is
 * first asked for as that TV (its own identity, plus partner features), so the build suits
 * it. Some apps are only listed for approved TV models (BBC iPlayer for Android TV is not
 * offered to every Android TV), and Play then answers that the app is not supported; the
 * shipped Google TV Streamer profile is the fallback. Every other kind has none.
 */
internal fun fallbackPlayProfileKind(kind: PlayProfileKind): PlayProfileKind? = when (kind) {
    PlayProfileKind.THIS_TV_WITH_PARTNER_FEATURES -> PlayProfileKind.OTHER_TV
    else -> null
}

internal fun playProfileKind(request: HelperRequest): PlayProfileKind = when {
    !request.isNonMobileRequest -> PlayProfileKind.THIS_DEVICE
    request.targetsThisNonMobileDevice ->
        if (request.formFactor == FormFactor.TV) PlayProfileKind.THIS_TV_WITH_PARTNER_FEATURES
        else PlayProfileKind.THIS_DEVICE
    request.formFactor == FormFactor.TV -> PlayProfileKind.OTHER_TV
    request.formFactor == FormFactor.WEARABLE -> PlayProfileKind.OTHER_WATCH
    request.formFactor == FormFactor.AUTOMOTIVE -> PlayProfileKind.OTHER_CAR
    else -> PlayProfileKind.UNAVAILABLE
}

/** Adds [features] to the comma-separated `Features` list, keeping what is there. */
internal fun Properties.withExtraFeatures(features: List<String>): Properties = apply {
    val current = getProperty("Features").orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
    setProperty("Features", (current + features).distinct().joinToString(","))
}

/** Replaces `Locales` with [locales] when there are any; Play reads them as `en_GB`. */
internal fun Properties.withLocales(locales: List<String>): Properties = apply {
    val normalized = locales.map { it.replace('-', '_') }.filter(String::isNotBlank).distinct()
    if (normalized.isNotEmpty()) setProperty("Locales", normalized.joinToString(","))
}

/**
 * Raises the Android version to [minSdk] when the requested build needs more than the
 * profile declares, so Play does not filter the build out. Never lowers it.
 * From Android 14 (34) on, the release number is the API level minus 20.
 */
internal fun Properties.withMinSdk(minSdk: Int?): Properties = apply {
    val current = getProperty("Build.VERSION.SDK_INT")?.toIntOrNull() ?: return@apply
    if (minSdk == null || minSdk <= current || minSdk < 34) return@apply
    setProperty("Build.VERSION.SDK_INT", minSdk.toString())
    setProperty("Build.VERSION.RELEASE", (minSdk - 20).toString())
}

/** The user's languages, most preferred first, as `en_GB` and `en`. */
internal fun userLocaleNames(locales: List<Locale>): List<String> =
    locales.flatMap { locale ->
        listOfNotNull(
            locale.toLanguageTag().replace('-', '_').takeIf { locale.country.isNotEmpty() },
            locale.language.takeIf(String::isNotEmpty)
        )
    }.distinct()

/**
 * A short, non-identifying description of the device Play is told about, for the log:
 * maker, model, Android version, ABIs and the device-type and partner features it lists.
 */
internal fun playProfileDescription(properties: Properties): String {
    val features = properties.getProperty("Features").orEmpty().split(',').map(String::trim).toSet()
    val deviceTypes = listOfNotNull(
        "television".takeIf { "android.hardware.type.television" in features || "android.software.leanback" in features },
        "watch".takeIf { "android.hardware.type.watch" in features },
        "automotive".takeIf { "android.hardware.type.automotive" in features }
    ).ifEmpty { listOf("phone") }
    val partner = TV_PARTNER_FEATURES.filter { it in features }.map { it.substringAfterLast('.') }
    return buildString {
        val maker = properties.getProperty("Build.MANUFACTURER").orEmpty().trim()
        val model = properties.getProperty("Build.MODEL").orEmpty().trim()
        append(
            when {
                model.isEmpty() -> maker.ifEmpty { "unknown device" }
                maker.isEmpty() || model.startsWith(maker, ignoreCase = true) -> model
                else -> "$maker $model"
            }
        )
        append(", Android ").append(properties.getProperty("Build.VERSION.RELEASE").orEmpty())
        append(" (SDK ").append(properties.getProperty("Build.VERSION.SDK_INT").orEmpty()).append(')')
        append(", ").append(properties.getProperty("Platforms").orEmpty())
        append(", ").append(deviceTypes.joinToString("/"))
        if (partner.isNotEmpty()) append(", partner features ").append(partner.joinToString(","))
    }
}

/** Android versions of the shipped watch and car profiles; see their .properties files. */
internal const val WEAR_PROFILE_SDK = 35
internal const val CAR_PROFILE_SDK = 35

/**
 * The key the anonymous login for [request]'s device profile is cached under, or null
 * when Play should not be asked ([PlayProfileKind.UNAVAILABLE]). Cheap, so a cached
 * login is found without building the profile again.
 */
internal fun playProfileKey(
    request: HelperRequest,
    kind: PlayProfileKind = playProfileKind(request)
): String? {
    if (kind == PlayProfileKind.UNAVAILABLE) return null
    val shipped = shippedProfileOf(kind) ?: return kind.cacheKey
    // A raised Android version is part of what Play sees, so it is part of the key.
    return "${kind.cacheKey}:${maxOf(shipped.sdk, request.minSdk ?: 0)}"
}

/**
 * The device profile Play is told about for [request], or null when Play should not be
 * asked ([PlayProfileKind.UNAVAILABLE]).
 */
internal fun playDeviceProperties(
    context: Context,
    request: HelperRequest,
    kind: PlayProfileKind = playProfileKind(request)
): Properties? {
    return when (kind) {
        PlayProfileKind.THIS_DEVICE -> NativeDeviceInfoProvider(context).getNativeDeviceProperties()
        PlayProfileKind.THIS_TV_WITH_PARTNER_FEATURES ->
            NativeDeviceInfoProvider(context).getNativeDeviceProperties().withExtraFeatures(TV_PARTNER_FEATURES)
        PlayProfileKind.OTHER_TV, PlayProfileKind.OTHER_WATCH, PlayProfileKind.OTHER_CAR -> {
            val shipped = shippedProfileOf(kind) ?: return null
            context.resources.openRawResource(shipped.rawResource)
                .use { stream -> Properties().apply { load(stream) } }
                .withExtraFeatures(if (kind == PlayProfileKind.OTHER_TV) TV_PARTNER_FEATURES else emptyList())
                .withLocales(userLocaleNames(LocaleList.getDefault().let { list -> List(list.size()) { list[it] } }))
                .withMinSdk(request.minSdk)
        }
        PlayProfileKind.UNAVAILABLE -> null
    }
}
