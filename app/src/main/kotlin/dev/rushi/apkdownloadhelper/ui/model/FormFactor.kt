package dev.rushi.apkdownloadhelper.ui.model

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The kind of device a requested build is for, as Morphe names it in
 * [DownloadHelperContract.EXTRA_FORM_FACTOR] (helper protocol 3).
 *
 * Providers list TV, wearable and car builds apart from the phone build, often under
 * the same package name, so a helper that ignores this can hand back the wrong one.
 *
 * A request from a Morphe without protocol 3 carries no form factor at all. That is
 * kept as `null` on [HelperRequest.formFactor] rather than folded into [MOBILE], so
 * every form-factor-aware code path can stay out of the way and the helper behaves
 * exactly as it did before the extra existed.
 */
internal enum class FormFactor(
    /** The spelling Morphe uses in the intent extra. */
    val extraValue: String,
    val label: String
) {
    MOBILE(DownloadHelperContract.FORM_FACTOR_MOBILE, "Phone"),
    TV(DownloadHelperContract.FORM_FACTOR_TV, "TV"),
    WEARABLE(DownloadHelperContract.FORM_FACTOR_WEARABLE, "Wear OS"),
    AUTOMOTIVE(DownloadHelperContract.FORM_FACTOR_AUTOMOTIVE, "Car");

    /** True for every form factor other than a phone: the build runs on another device. */
    val isNonMobile: Boolean
        get() = this != MOBILE

    companion object {
        /**
         * The form factor an intent extra names, or null when it is absent or blank.
         *
         * A value this helper does not know (a form factor added to Morphe later) is
         * also null, so an unknown device type falls back to today's behaviour rather
         * than being guessed at.
         */
        fun fromExtra(value: String?): FormFactor? {
            val normalized = value?.trim()?.lowercase(Locale.US)?.takeIf(String::isNotEmpty)
                ?: return null
            return entries.firstOrNull { it.extraValue == normalized }
        }
    }
}

/** Android's feature names for the device types, as `PackageManager` reports them. */
internal object DeviceTypeFeatures {
    const val AUTOMOTIVE = "android.hardware.type.automotive"
    const val WATCH = "android.hardware.type.watch"
    const val TELEVISION = "android.hardware.type.television"
    const val LEANBACK = "android.software.leanback"
    const val LEANBACK_ONLY = "android.software.leanback_only"
}

/**
 * The kind of device the helper itself runs on, from the system features it reports.
 * The helper can be installed on a TV, a watch or a car as well as a phone, and then a
 * request for that device type is a request for this very device.
 */
internal fun formFactorOfFeatures(features: Set<String>, televisionUiMode: Boolean = false): FormFactor =
    when {
        DeviceTypeFeatures.AUTOMOTIVE in features -> FormFactor.AUTOMOTIVE
        DeviceTypeFeatures.WATCH in features -> FormFactor.WEARABLE
        televisionUiMode ||
            DeviceTypeFeatures.TELEVISION in features ||
            DeviceTypeFeatures.LEANBACK in features ||
            DeviceTypeFeatures.LEANBACK_ONLY in features -> FormFactor.TV
        else -> FormFactor.MOBILE
    }

/** [formFactorOfFeatures] for the device this code runs on. */
internal fun runningDeviceFormFactor(context: Context): FormFactor {
    val features = runCatching {
        context.packageManager.systemAvailableFeatures.mapNotNull { it.name }.toSet()
    }.getOrDefault(emptySet())
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val television = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    return formFactorOfFeatures(features, television)
}

/**
 * True when Morphe asks for a TV, wearable or car build and the helper is not running
 * on that kind of device, so the build is for another device: the phone's own ABIs,
 * Android version and Play profile do not describe where it will run.
 *
 * Always false without a form factor (Morphe before protocol 3) and for a phone build,
 * which keeps those requests on exactly the paths they always took.
 */
internal val HelperRequest.targetsOtherDevice: Boolean
    get() = formFactor?.isNonMobile == true && runningFormFactor != formFactor

/** True when Morphe asks for a non-phone build and the helper runs on that kind of device. */
internal val HelperRequest.targetsThisNonMobileDevice: Boolean
    get() = formFactor?.isNonMobile == true && runningFormFactor == formFactor

/**
 * ABIs accepted for a build that runs on another device. TVs, watches and car units
 * are often 32-bit only (the Google TV Streamer and Sony Bravia profiles both list just
 * armeabi-v7a and armeabi), and a 32-bit ARM build also runs on most 64-bit ones, so
 * those come first, ahead of the phone's own ABIs.
 */
internal val OTHER_DEVICE_PREFERRED_ABIS = listOf("armeabi-v7a", "armeabi")

/**
 * Whether this source can ask for a build of [formFactor] rather than whatever it lists
 * for the package:
 * - Morphe's resolver and links, APKMirror (edition listings) and Aurora/Play (device
 *   profiles) can, for every form factor.
 * - Aptoide can for TV, through its leanback device filter, but not for watches or cars.
 * - APKPure, APKCube and Uptodown list one build stream per package with no device
 *   label, so they cannot tell a TV or watch build from the phone build.
 */
internal fun DownloadSource.canTargetFormFactor(formFactor: FormFactor): Boolean = when (this) {
    DownloadSource.APK_MIRROR,
    DownloadSource.AURORA,
    DownloadSource.PLAY,
    DownloadSource.MORPHE_LINK -> true
    DownloadSource.APTOIDE -> formFactor == FormFactor.TV
    DownloadSource.APK_PURE,
    DownloadSource.APK_CUBE,
    DownloadSource.UPTODOWN -> false
}

/**
 * Sources that cannot target the requested non-phone form factor; Fast Mode tries
 * them after the ones that can. Empty for a phone request or one without a form factor.
 */
internal fun HelperRequest.formFactorBlindSources(): Set<DownloadSource> {
    val wanted = formFactor?.takeIf { it.isNonMobile } ?: return emptySet()
    return DownloadSource.entries.filterNot { it.canTargetFormFactor(wanted) }.toSet()
}

/**
 * [candidates] with a note on those from a source that cannot target the requested
 * TV, Wear OS or car build. Unchanged for a phone request or one without a form factor.
 */
internal fun HelperRequest.withFormFactorCaveats(candidates: List<DownloadCandidate>): List<DownloadCandidate> {
    val wanted = formFactor?.takeIf { it.isNonMobile } ?: return candidates
    return candidates.map { candidate ->
        if (candidate.source.canTargetFormFactor(wanted)) return@map candidate
        val caveat = "${candidate.source.label} lists ${wanted.label} and phone builds together, so this " +
            "may be the phone build. The downloaded file is checked for ${wanted.label} support."
        candidate.copy(note = candidate.note?.let { "$it\n$caveat" } ?: caveat)
    }
}

/**
 * What the Play card says when the build is for another device: the app will not install
 * on this phone, but Play can send it to the user's TV, watch or car. Null otherwise, so
 * the card reads as it always did.
 */
internal fun playStoreOtherDeviceNote(request: HelperRequest): String? {
    if (!request.targetsOtherDevice) return null
    val formFactor = request.formFactor ?: return null
    val device = when (formFactor) {
        FormFactor.TV -> "TV"
        FormFactor.WEARABLE -> "watch"
        FormFactor.AUTOMOTIVE -> "car"
        FormFactor.MOBILE -> return null
    }
    return "This is a ${formFactor.label} app, so it will not install on this device. " +
        "Google Play can install it on your $device instead."
}

/**
 * What a cache key adds for the request's form factor: `|tv` and the like for a
 * non-phone build, and nothing for a phone or a request without one, so keys from
 * before protocol 3 keep matching.
 */
/** The form factor stored with a pending result: null for phone and legacy requests. */
internal val HelperRequest.pendingFormFactor: String?
    get() = formFactor?.takeIf { it.isNonMobile }?.extraValue

internal val HelperRequest.formFactorKeySuffix: String
    get() = formFactor?.takeIf { it.isNonMobile }?.let { "|${it.extraValue}" }.orEmpty()

/** True when the request names a form factor other than a phone. */
internal val HelperRequest.isNonMobileRequest: Boolean
    get() = formFactor?.isNonMobile == true
