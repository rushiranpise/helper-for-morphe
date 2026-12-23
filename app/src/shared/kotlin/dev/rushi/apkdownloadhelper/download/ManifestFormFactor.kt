package dev.rushi.apkdownloadhelper.download

import dev.rushi.apkdownloadhelper.ui.model.DeviceTypeFeatures
import dev.rushi.apkdownloadhelper.ui.model.FormFactor
import net.dongliu.apk.parser.parser.BinaryXmlParser
import net.dongliu.apk.parser.parser.XmlStreamer
import net.dongliu.apk.parser.struct.xml.XmlCData
import net.dongliu.apk.parser.struct.xml.XmlNamespaceEndTag
import net.dongliu.apk.parser.struct.xml.XmlNamespaceStartTag
import net.dongliu.apk.parser.struct.xml.XmlNodeEndTag
import net.dongliu.apk.parser.struct.xml.XmlNodeStartTag
import java.io.BufferedInputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

private const val LEANBACK_LAUNCHER_CATEGORY = "android.intent.category.LEANBACK_LAUNCHER"

/** What a base APK's manifest says about the devices it is built for. */
internal data class ManifestDeviceDeclarations(
    /** `uses-feature` names mapped to whether they are required (the default). */
    val usesFeatures: Map<String, Boolean> = emptyMap(),
    /** True when an activity shows up in the Android TV launcher. */
    val hasLeanbackLauncher: Boolean = false,
    /** True for a split APK, whose manifest says nothing about the app's devices. */
    val isSplit: Boolean = false
)

/**
 * The device types a base APK can be used on, from its manifest.
 *
 * - TV: it requires leanback or a television, or it has a TV launcher entry (one APK can
 *   serve phones and TVs when leanback is optional and it has the TV launcher entry).
 * - Wear OS / car: it declares the watch or automotive device type.
 * - Phone: it requires none of the TV, watch or car features.
 */
internal fun ManifestDeviceDeclarations.supportedFormFactors(): Set<FormFactor> = buildSet {
    fun required(feature: String) = usesFeatures[feature] == true
    fun declared(feature: String) = feature in usesFeatures

    val requiresTv = required(DeviceTypeFeatures.LEANBACK) ||
        declared(DeviceTypeFeatures.LEANBACK_ONLY) ||
        required(DeviceTypeFeatures.TELEVISION)
    val requiresWatch = required(DeviceTypeFeatures.WATCH)
    val requiresCar = required(DeviceTypeFeatures.AUTOMOTIVE)

    if (requiresTv || hasLeanbackLauncher) add(FormFactor.TV)
    if (declared(DeviceTypeFeatures.WATCH)) add(FormFactor.WEARABLE)
    if (declared(DeviceTypeFeatures.AUTOMOTIVE)) add(FormFactor.AUTOMOTIVE)
    if (!requiresTv && !requiresWatch && !requiresCar) add(FormFactor.MOBILE)
}

/**
 * The device types [file] can be used on: a plain APK's own manifest, or the base APK's
 * inside an APKS/APKM/XAPK. Null when no base manifest can be read, which callers treat
 * as "unknown" rather than as a mismatch.
 */
internal fun readSupportedFormFactors(file: File): Set<FormFactor>? = runCatching {
    ZipFile(file).use { zip ->
        zip.getEntry("AndroidManifest.xml")?.let { entry ->
            val bytes = zip.getInputStream(entry).use { it.readBytesLimited(MAX_APK_MANIFEST_BYTES) }
                ?: return@use null
            return@use parseManifestDeviceDeclarations(bytes)?.supportedFormFactors()
        }
        zip.entries().asSequence()
            .filter { !it.isDirectory && it.name.lowercase(Locale.US).endsWith(".apk") }
            // The base APK is usually named base.apk; look there first.
            .sortedBy { if (it.name.substringAfterLast('/').equals("base.apk", ignoreCase = true)) 0 else 1 }
            .firstNotNullOfOrNull { entry ->
                nestedManifestBytes(zip, entry.name)
                    ?.let(::parseManifestDeviceDeclarations)
                    ?.takeUnless { it.isSplit }
            }
            ?.supportedFormFactors()
    }
}.getOrNull()

private fun nestedManifestBytes(zip: ZipFile, entryName: String): ByteArray? {
    val entry = zip.getEntry(entryName) ?: return null
    return zip.getInputStream(entry).use { input ->
        ZipInputStream(BufferedInputStream(input)).use { nested ->
            generateSequence { nested.nextEntry }
                .firstOrNull { it.name == "AndroidManifest.xml" }
                ?.let { nested.readBytesLimited(MAX_APK_MANIFEST_BYTES) }
        }
    }
}

internal fun parseManifestDeviceDeclarations(manifest: ByteArray): ManifestDeviceDeclarations? =
    runCatching {
        val streamer = DeviceDeclarationStreamer()
        BinaryXmlParser(ByteBuffer.wrap(manifest), null).apply {
            setXmlStreamer(streamer)
            parse()
        }
        streamer.result()
    }.getOrNull()

/**
 * Whether a `uses-feature` is required, from its raw `android:required` value. A missing
 * attribute means required (Android's default); a literal `false` means optional. A value
 * the parser could not resolve (a resource reference, read without the resource table) is
 * treated as optional, so a build is never rejected on a guess.
 */
internal fun isUsesFeatureRequired(rawValue: String?): Boolean = when (rawValue?.trim()?.lowercase(Locale.US)) {
    null -> true
    "true" -> true
    else -> false
}

/**
 * Tracks whether a LEANBACK_LAUNCHER category sits in an activity's (or activity
 * alias's) intent filter. The same category inside `<queries>` only asks to see TV
 * launcher apps and says nothing about this app's own devices.
 */
internal class LeanbackLauncherTracker {
    private var activityDepth = 0
    private var intentFilterDepth = 0
    var found = false
        private set

    fun start(tagName: String?, categoryName: String? = null) {
        when (tagName) {
            "activity", "activity-alias" -> activityDepth++
            "intent-filter" -> if (activityDepth > 0) intentFilterDepth++
            "category" -> if (intentFilterDepth > 0 && categoryName == LEANBACK_LAUNCHER_CATEGORY) {
                found = true
            }
        }
    }

    fun end(tagName: String?) {
        when (tagName) {
            "activity", "activity-alias" -> if (activityDepth > 0) activityDepth--
            "intent-filter" -> if (intentFilterDepth > 0) intentFilterDepth--
        }
    }
}

private class DeviceDeclarationStreamer : XmlStreamer {
    private val features = linkedMapOf<String, Boolean>()
    private val leanback = LeanbackLauncherTracker()
    private var split = false

    fun result() = ManifestDeviceDeclarations(features, leanback.found, split)

    override fun onStartTag(tag: XmlNodeStartTag) {
        val attributes = tag.attributes
        when (tag.name) {
            "manifest" -> split = !attributes?.getString("split").isNullOrBlank()
            "uses-feature" -> {
                val name = attributes?.getString("name")?.takeIf(String::isNotBlank) ?: return
                val required = isUsesFeatureRequired(attributes.getString("required"))
                features[name] = (features[name] ?: false) || required
            }
            else -> leanback.start(tag.name, attributes?.getString("name"))
        }
    }

    override fun onEndTag(tag: XmlNodeEndTag) = leanback.end(tag.name)
    override fun onCData(cData: XmlCData) = Unit
    override fun onNamespaceStart(tag: XmlNamespaceStartTag) = Unit
    override fun onNamespaceEnd(tag: XmlNamespaceEndTag) = Unit
}
