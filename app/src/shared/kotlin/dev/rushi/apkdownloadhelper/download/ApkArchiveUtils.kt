package dev.rushi.apkdownloadhelper.download

import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_ORDER
import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_REGEX
import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_SET
import dev.rushi.apkdownloadhelper.SPLIT_ARCHIVE_FILE_KINDS
import dev.rushi.apkdownloadhelper.download.*
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.DownloadedApkMetadata
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import net.dongliu.apk.parser.parser.BinaryXmlParser
import net.dongliu.apk.parser.parser.XmlStreamer
import net.dongliu.apk.parser.struct.xml.XmlCData
import net.dongliu.apk.parser.struct.xml.XmlNamespaceEndTag
import net.dongliu.apk.parser.struct.xml.XmlNamespaceStartTag
import net.dongliu.apk.parser.struct.xml.XmlNodeEndTag
import net.dongliu.apk.parser.struct.xml.XmlNodeStartTag
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.nodes.Document
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream


internal fun playStoreUrl(packageName: String): String =
    "https://play.google.com/store/apps/details?id=${URLEncoder.encode(packageName, "UTF-8")}"

internal fun fileKindFromTags(tags: List<String>, request: HelperRequest): String {
    val available = tags
        .map { it.trim().lowercase(Locale.US) }
        .filter { it in DOWNLOAD_FILE_KIND_SET }
        .distinct()
    val requested = available.firstOrNull { it in request.requestedFileKinds }

    return requested
        ?: available.firstOrNull { request.acceptsFormat(it) }
        ?: available.firstOrNull()
        ?: "web"
}

internal fun String.normalizedHttpUrlOrNull(): String? {
    val normalized = trim().let { url ->
        when {
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true) -> url
            else -> return null
        }
    }

    return runCatching {
        Request.Builder().url(normalized)
        normalized
    }.getOrNull()
}

/** Why a download that is not a file failed, when its last redirect landed on Google Play. */
internal const val DOWNLOAD_REDIRECTED_TO_PLAY_MESSAGE =
    "The source sent this download to Google Play instead of a file, so it does not host this build."

/** True for a Google Play page, where sources send builds they do not host. */
internal fun String?.isGooglePlayUrl(): Boolean {
    val host = this?.let { runCatching { java.net.URI(it).host }.getOrNull() }?.lowercase() ?: return false
    return host == "play.google.com"
}

/**
 * True for a search engine's results page (Google, Bing, DuckDuckGo). Morphe's resolver
 * answers with one when it knows no download page for a build; it is somewhere to
 * look by hand, not a captcha in front of a file.
 */
internal fun String?.isWebSearchPageUrl(): Boolean {
    val uri = this?.let { runCatching { java.net.URI(it) }.getOrNull() } ?: return false
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return false
    val path = uri.path.orEmpty()
    return when {
        host.startsWith("google.") -> path == "/search"
        host == "bing.com" -> path == "/search"
        host == "duckduckgo.com" || host == "html.duckduckgo.com" -> true
        else -> false
    }
}

/**
 * Passes [input] through when it starts like a ZIP (APK, APKS, APKM, XAPK) and fails
 * otherwise. [finalUrl] is where the request ended up after redirects; when that is a
 * Google Play page the failure says so, instead of only reporting an HTML response.
 */
internal fun validateApkLikeStream(
    input: java.io.InputStream,
    contentType: String?,
    finalUrl: String? = null
): java.io.InputStream {
    val header = ByteArray(4)
    val headerSize = input.read(header)
    val isZip = headerSize >= 2 &&
        header[0] == 'P'.code.toByte() &&
        header[1] == 'K'.code.toByte()

    check(isZip) {
        if (finalUrl.isGooglePlayUrl()) return@check DOWNLOAD_REDIRECTED_TO_PLAY_MESSAGE
        val type = contentType?.let { " ($it)" }.orEmpty()
        "Source did not return a valid APK/APKS/XAPK$type."
    }

    return SequenceInputStream(ByteArrayInputStream(header, 0, headerSize), input)
}

/**
 * True when the file is a ZIP with at least one nested APK. A split container
 * can be served under an `.apk` name, so scanning must inspect the bytes, not
 * only the extension.
 */
internal fun File.isSplitApkContainer(): Boolean = runCatching {
    ZipFile(this).use { zip ->
        zip.entries().asSequence().any { entry ->
            !entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)
        }
    }
}.getOrDefault(false)

private val ARCHIVE_NAME_ABI_PATTERN = Regex(
    """(?i)(?<![a-z0-9])(?:arm64_v8a|arm64-v8a|armeabi_v7a|armeabi-v7a|x86_64|x86)(?![a-z0-9])"""
)

/** Canonical ABI named by a split APK's file name, or null when it names none. */
internal fun abiFromArchiveName(name: String): String? {
    val match = ARCHIVE_NAME_ABI_PATTERN.find(name)?.value?.lowercase(Locale.US) ?: return null
    return when (match) {
        "arm64_v8a", "arm64-v8a" -> "arm64-v8a"
        "armeabi_v7a", "armeabi-v7a" -> "armeabi-v7a"
        "x86_64" -> "x86_64"
        else -> "x86"
    }
}

/**
 * ABIs an open archive holds, read from its contents rather than its file name.
 *
 * Looks at `lib/<abi>/` folders in the archive itself, at split APK names, and at
 * the native libraries inside nested APKs. A split APK whose name already names an
 * ABI is not opened again; the base APK and any split without an ABI hint are.
 */
internal fun ZipFile.collectArchiveAbis(): Set<String> {
    val abis = LinkedHashSet<String>()
    entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
        val lower = entry.name.lowercase(Locale.US)
        when {
            lower.startsWith("lib/") -> {
                entry.name.split('/').getOrNull(1)?.takeIf(String::isNotBlank)?.let(abis::add)
            }
            lower.endsWith(".apk") -> {
                val named = abiFromArchiveName(lower)
                if (named != null) {
                    abis.add(named)
                } else {
                    runCatching {
                        getInputStream(entry).use { input ->
                            ZipInputStream(BufferedInputStream(input)).use { nested ->
                                var child = nested.nextEntry
                                while (child != null) {
                                    if (child.name.startsWith("lib/")) {
                                        child.name.split('/').getOrNull(1)
                                            ?.takeIf(String::isNotBlank)?.let(abis::add)
                                    }
                                    nested.closeEntry()
                                    child = nested.nextEntry
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    return abis
}

/**
 * True when this file is a standalone APK, whatever its extension says.
 *
 * Some sources hand a single APK out of a bundle-looking URL, so the bytes, not
 * the `.apkm`/`.xapk` suffix, decide how the file must be named for Morphe.
 */
internal fun File.isStandaloneApkArchive(): Boolean = runCatching {
    ZipFile(this).use { zip ->
        zip.getEntry("AndroidManifest.xml") != null &&
            zip.entries().asSequence().none { entry ->
                !entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)
            }
    }
}.getOrDefault(false)

/**
 * The extension this archive's bytes require, or null when its current name is
 * already usable.
 *
 * A generic endpoint name such as `download.php` says nothing about the file,
 * and an APK served from a bundle page (or the reverse) must be handed to Morphe
 * with the extension matching its contents.
 */
internal fun File.normalizedArchiveExtension(): String? {
    val current = extension.lowercase(Locale.US)
    return when {
        isStandaloneApkArchive() -> "apk".takeIf { current != "apk" }
        isSplitApkContainer() -> "apkm".takeIf { current !in SPLIT_ARCHIVE_FILE_KINDS }
        else -> null
    }
}

/** Reads package metadata from a nested APK's AndroidManifest.xml. */
internal fun readNestedManifest(zip: ZipFile, entry: ZipEntry): DownloadedApkMetadata? {
    return try {
        zip.getInputStream(entry).use { input ->
            ZipInputStream(BufferedInputStream(input)).use { nested ->
                var child = nested.nextEntry
                while (child != null) {
                    if (child.name == "AndroidManifest.xml") {
                        val manifest = nested.readBytesLimited(MAX_APK_MANIFEST_BYTES)
                            ?: return null
                        return parseManifestBytes(manifest)
                    }
                    nested.closeEntry()
                    child = nested.nextEntry
                }
            }
        }
        null
    } catch (error: Exception) {
        null
    }
}

/** Reads AndroidManifest.xml from a standalone APK whose package could not be parsed. */
internal fun readStandaloneManifest(file: File): DownloadedApkMetadata? {
    return runCatching {
        ZipFile(file).use { apk ->
            val entry = apk.getEntry("AndroidManifest.xml") ?: return@use null
            val manifest = apk.getInputStream(entry).use {
                it.readBytesLimited(MAX_APK_MANIFEST_BYTES)
            } ?: return@use null
            parseManifestBytes(manifest)
        }
    }.getOrNull()
}

internal fun parseManifestBytes(manifest: ByteArray): DownloadedApkMetadata? {
    return runCatching {
        val streamer = ApkManifestStreamer()
        BinaryXmlParser(ByteBuffer.wrap(manifest), null).apply {
            setXmlStreamer(streamer)
            parse()
        }
        val packageName = streamer.packageName?.takeIf { it.isNotBlank() }
            ?: return@runCatching null
        DownloadedApkMetadata(
            packageName = packageName,
            versionName = streamer.versionName?.takeIf { it.isNotBlank() },
            versionCode = streamer.versionCode.takeIf { it > 0L },
            minSdkVersion = streamer.minSdkVersion.takeIf { it > 0 }
        )
    }.getOrNull()
}

/** Package/version/minSdk attributes from the root manifest and its uses-sdk node. */
internal class ApkManifestStreamer : XmlStreamer {
    var packageName: String? = null
    var versionName: String? = null
    var versionCode: Long = -1L
    var minSdkVersion: Int = -1

    override fun onStartTag(tag: XmlNodeStartTag) {
        val attributes = tag.attributes ?: return
        if (tag.name == "manifest" && packageName == null) {
            packageName = attributes.getString("package")
            versionName = attributes.getString("versionName")
            versionCode = attributes.getString("versionCode")?.toLongOrNull() ?: -1L
            if (versionName?.startsWith("resourceId:") == true) {
                versionName = null
            }
        } else if (tag.name == "uses-sdk") {
            minSdkVersion = attributes.getString("minSdkVersion")?.toIntOrNull()
                ?: minSdkVersion
        }
    }

    override fun onEndTag(tag: XmlNodeEndTag) = Unit

    override fun onCData(cData: XmlCData) = Unit

    override fun onNamespaceStart(tag: XmlNamespaceStartTag) = Unit

    override fun onNamespaceEnd(tag: XmlNamespaceEndTag) = Unit
}

/** Package/version metadata from an XAPK's manifest.json. */
internal fun readXapkManifest(zip: ZipFile): DownloadedApkMetadata? {
    val entry = zip.getEntry("manifest.json") ?: return null
    return runCatching {
        val bytes = zip.getInputStream(entry).use {
            it.readBytesLimited(MAX_XAPK_MANIFEST_BYTES)
        } ?: return@runCatching null
        val text = String(bytes, Charsets.UTF_8).trimStart('\uFEFF')
        val root = JSONObject(text)
        val packageName = root.optString("package_name", "").trim()
        if (packageName.isEmpty()) return@runCatching null
        DownloadedApkMetadata(
            packageName = packageName,
            versionName = root.optString("version_name", "").trim()
                .takeIf { it.isNotEmpty() },
            versionCode = parseJsonLong(root.opt("version_code")),
            minSdkVersion = parseJsonInt(root.opt("min_sdk_version"))
        )
    }.getOrNull()
}

internal fun parseJsonLong(value: Any?): Long? = when (value) {
    is Number -> value.toLong().takeIf { it > 0L }
    is String -> value.trim().toLongOrNull()?.takeIf { it > 0L }
    else -> null
}

internal fun parseJsonInt(value: Any?): Int? = when (value) {
    is Number -> value.toInt().takeIf { it > 0 }
    is String -> value.trim().toIntOrNull()?.takeIf { it > 0 }
    else -> null
}

internal fun InputStream.readBytesLimited(maxBytes: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

internal fun matchesExpectedMetadata(
    metadata: DownloadedApkMetadata,
    expectedPackage: String?,
    expectedVersionNames: List<String>,
    expectedVersionCodes: List<Long>
): Boolean {
    if (expectedPackage != null && metadata.packageName != expectedPackage) return false
    if (expectedVersionCodes.isNotEmpty()) {
        val code = metadata.versionCode ?: return false
        if (code !in expectedVersionCodes) return false
    }
    if (expectedVersionNames.isNotEmpty()) {
        val name = metadata.versionName ?: return false
        if (expectedVersionNames.none { name.versionNameEquals(it) }) return false
    }
    return true
}

internal fun DownloadedApkMetadata.withManifestMinSdk(
    manifest: DownloadedApkMetadata?
): DownloadedApkMetadata {
    val manifestSdk = manifest?.minSdkVersion ?: return this
    return copy(minSdkVersion = maxOf(minSdkVersion ?: 0, manifestSdk))
}

internal const val MAX_APK_MANIFEST_BYTES = 8 * 1024 * 1024
internal const val MAX_XAPK_MANIFEST_BYTES = 512 * 1024

internal fun parseInfoTableValue(doc: Document, label: String): String? =
    doc.select("tr")
        .firstOrNull { it.select("th").text().equals(label, ignoreCase = true) }
        ?.select("td")
        ?.lastOrNull()
        ?.text()
        ?.trim()
        ?.takeIf(String::isNotBlank)

internal fun fileKindFromUrl(url: String): String = fileKindFromUrlOrNull(url) ?: "apk"

/**
 * The kind a URL names, or null when it names none of them.
 *
 * Callers that already know a source's own label (a page stating "XAPK") can keep it
 * instead of falling back to a plain APK for a link that says nothing, such as
 * Uptodown's extension-less `dw.uptodown.com/dwn/<token>`.
 */
internal fun fileKindFromUrlOrNull(url: String): String? {
    val decoded = URLDecoder.decode(url, StandardCharsets.UTF_8.name()).lowercase(Locale.US)
    // Kind detection must be scoped to the file name (final path segment): CDN
    // hosts and APKMirror's own download.php path embed "apkmirror", so a bare
    // substring check for "apkm" wrongly matches and labels plain APKs as APKM
    // bundles, which then fail validation as containers.
    val path = runCatching { java.net.URI(decoded).path }.getOrDefault("")
    val fileName = path.substringAfterLast('/')
    val extension = fileName.substringAfterLast('.', "")
    val fileNameKind = Regex("""filename[^.]*\.(apk|apks|apkm|xapk)""")
        .find(decoded)
        ?.groupValues
        ?.getOrNull(1)
    // Some CDNs expose a bundle only in the path segment rather than the file
    // name (e.g. APKPure's d.apkpure.com/b/XAPK/<pkg>?versionCode=N), where the
    // last segment is the package, not the archive. Match those segments too so
    // an XAPK/APKS/APKM link isn't mislabelled as a plain APK (which later
    // fails archive validation). Scoped to whole segments to avoid the
    // apkmirror/dowload.php substring false-positives the extension check
    // already avoids.
    val segments = path.split('/').filter { it.isNotBlank() }
    val segmentKinds = setOf("apks", "apkm", "xapk")
    val segmentKind = segments.asReversed().firstOrNull { it in segmentKinds }
    return when {
        extension in setOf("apk", "apks", "apkm", "xapk") -> extension
        fileNameKind != null -> fileNameKind
        segmentKind != null -> segmentKind
        "xapk" in fileName -> "xapk"
        "apks" in fileName -> "apks"
        "apkm" in fileName -> "apkm"
        else -> null
    }
}

internal fun String.slugForUrl(): String =
    lowercase(Locale.US)
        .replace("&", " and ")
        .replace("'", "")
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .ifBlank { "app" }

internal fun String.apkMirrorVersionSlug(): String =
    lowercase(Locale.US)
        .replace(".", "-")
        .replace("_", "-")
        .replace(Regex("[^a-z0-9-]+"), "-")
        .replace(Regex("-+"), "-")
        .trim('-')

/**
 * Variant suffixes some sources publish next to a normal release  e.g.
 * APKMirror's "21.36.45-SECONDARY" build. Such a build shares the version
 * number with the normal release but is an alternate package Morphe cannot
 * patch, so it must never satisfy a request for the plain version (nor the
 * other way around).
 */
internal val VERSION_VARIANT_MARKERS = listOf("secondary")

/** Matches a variant marker that directly follows a version number ("21.36.45-SECONDARY"). */
internal val VERSION_VARIANT_SUFFIX_REGEX = Regex(
    """(?i)(?<=\d)[\s._-]*(?:${VERSION_VARIANT_MARKERS.joinToString("|")})\b"""
)

/**
 * True when a version string, release URL or file name carries a known variant
 * marker such as "-SECONDARY". The marker has to follow a number-bearing token
 * so release slugs like ".../whatsapp-21-36-45-secondary-release/" and file
 * names like "app_21.36.45-SECONDARY.apk" are detected, while an app that is
 * merely called "Secondary" is not.
 */
internal fun String?.hasVariantBuildMarker(): Boolean {
    if (this.isNullOrBlank()) return false
    val tokens = lowercase(Locale.US)
        .split(Regex("""[^a-z0-9]+"""))
        .filter(String::isNotEmpty)
    return tokens.withIndex().any { (index, token) ->
        index > 0 &&
            token in VERSION_VARIANT_MARKERS &&
            tokens[index - 1].any(Char::isDigit)
    }
}

/**
 * The version name with any variant marker suffix removed
 * ("21.36.45-SECONDARY"  "21.36.45").
 */
internal fun String.withoutVariantMarker(): String =
    replace(VERSION_VARIANT_SUFFIX_REGEX, "")

internal fun String?.versionNameEquals(
    other: String?,
    ignoreVariantMarker: Boolean = false
): Boolean {
    if (this == null || other == null) return false
    // A variant build shares its version number with the normal release but is
    // a different package: the marker must match on both sides before the
    // numbers are compared. Pass [ignoreVariantMarker] when the request itself
    // asked for the variant, so it also matches a source that parses the
    // suffix out of its release slug and reports only the plain number.
    val leftSource = if (ignoreVariantMarker) withoutVariantMarker() else this
    val rightSource = if (ignoreVariantMarker) other.withoutVariantMarker() else other
    if (leftSource.hasVariantBuildMarker() != rightSource.hasVariantBuildMarker()) return false
    val left = leftSource.normalizedVersionName()
    val right = rightSource.normalizedVersionName()
    if (left.isBlank() || right.isBlank()) return false
    if (left == right) return true

    val leftParts = left.versionNumberParts()
    val rightParts = right.versionNumberParts()
    return leftParts.isNotEmpty() && leftParts == rightParts
}

internal fun String.withoutTrailingVersionCode(): String =
    replace(Regex("""\s*\(\s*\d+\s*\)\s*$"""), "")
        .trim()

internal fun String.trailingVersionCode(): Long? =
    Regex("""\(\s*(\d+)\s*\)\s*$""")
        .find(this)
        ?.groupValues
        ?.getOrNull(1)
        ?.toLongOrNull()

internal fun String.normalizedVersionName(): String =
    withoutTrailingVersionCode()
        .lowercase(Locale.US)
        .replace(Regex("""\b(version|ver|v|release|stable|apk|xapk|apkm|apks|bundle)\b"""), " ")
        .replace(Regex("""[^\p{Alnum}]+"""), ".")
        .trim('.')

internal fun String.withManualModeHint(): String {
    if (contains("Manual mode", ignoreCase = true)) return this
    val message = trimEnd()
    val hint = "Use Manual mode for this source instead."
    return if (message.contains('\n')) "$message\n$hint" else "$message $hint"
}

internal fun sourceFailureMessage(source: DownloadSource, error: Throwable): String =
    sourceFailureMessage(source.label, error, action = "check")

internal fun downloadFailureMessage(candidate: DownloadCandidate, error: Throwable): String =
    sourceFailureMessage(candidate.source.label, error, action = "download")

internal fun sourceFailureMessage(sourceLabel: String, error: Throwable, action: String): String {
    // A failed sign-in already says what went wrong; the HTTP code inside it must not
    // turn it into a generic "returned HTTP 500 during check".
    if (error is dev.rushi.apkdownloadhelper.sources.SourceSignInException) {
        return error.message ?: "$sourceLabel sign-in failed."
    }
    val details = error.failureDetails()
    val httpCode = Regex("""\bHTTP\s+(\d{3})\b""", RegexOption.IGNORE_CASE)
        .find(details)
        ?.groupValues
        ?.getOrNull(1)
    val actionText = if (action == "download") "download" else "check"

    return when {
        httpCode == "403" -> {
            "$sourceLabel blocked automated access (HTTP 403), likely due to bot protection. Open the link and download manually."
        }
        httpCode == "429" -> {
            "$sourceLabel rate-limited the helper (HTTP 429). Try again later or use Manual mode."
        }
        httpCode == "404" -> {
            "$sourceLabel did not have the requested page (HTTP 404). Use Manual mode for this source instead."
        }
        httpCode != null -> {
            "$sourceLabel returned HTTP $httpCode during $actionText. Use Manual mode for this source instead."
        }
        details.contains("requires Android SDK", ignoreCase = true) &&
            details.contains("device is SDK", ignoreCase = true) -> {
            "$sourceLabel has no build compatible with this device: $details"
        }
        details.contains("cloudflare", ignoreCase = true) -> {
            "$sourceLabel showed a browser verification page, so direct access is blocked. Open the link and download manually."
        }
        details.contains("timeout", ignoreCase = true) -> {
            "$sourceLabel took too long to respond. Try again or use Manual mode."
        }
        details.contains("Unable to resolve host", ignoreCase = true) ||
            details.contains("failed to connect", ignoreCase = true) -> {
            "Could not connect to $sourceLabel. Check your connection or use Manual mode."
        }
        else -> {
            "Could not $actionText $sourceLabel: ${details.ifBlank { "unknown error" }}".withManualModeHint()
        }
    }
}

internal fun Throwable.failureDetails(): String =
    generateSequence(this) { it.cause }
        .mapNotNull { it.message?.trim()?.takeIf(String::isNotBlank) }
        .firstOrNull()
        ?: javaClass.simpleName

internal fun sourceVersionFromText(text: String): String? =
    Regex("""\b(v?\d+(?:[._-]\d+)+(?:[-.][A-Za-z0-9]+)?)\b""", RegexOption.IGNORE_CASE)
        .find(text)
        ?.value
        ?.trim()

internal fun compareVersionNames(left: String?, right: String?): Int {
    if (left == right) return 0
    if (left == null) return -1
    if (right == null) return 1

    val leftParts = left.versionNumberParts()
    val rightParts = right.versionNumberParts()
    val size = maxOf(leftParts.size, rightParts.size)
    for (index in 0 until size) {
        val leftPart = leftParts.getOrElse(index) { 0 }
        val rightPart = rightParts.getOrElse(index) { 0 }
        if (leftPart != rightPart) return leftPart.compareTo(rightPart)
    }

    return left.compareTo(right, ignoreCase = true)
}

internal fun String.versionNumberParts(): List<Int> =
    Regex("""\d+""")
        .findAll(this)
        .mapNotNull { it.value.toIntOrNull() }
        .toList()

internal fun requestedFileKindsFrom(rawFileType: String?, allowSplitArchive: Boolean): Set<String> {
    val normalized = rawFileType?.lowercase(Locale.US).orEmpty()
    val explicitKinds = DOWNLOAD_FILE_KIND_REGEX
        .findAll(normalized)
        .map { it.value.lowercase(Locale.US) }
        .toMutableSet()
    if (explicitKinds.isEmpty() && "package-archive" in normalized) {
        explicitKinds.add("apk")
    }

    if (explicitKinds.isEmpty()) {
        return if (allowSplitArchive) DOWNLOAD_FILE_KIND_SET else setOf("apk")
    }

    if (allowSplitArchive && "apk" in explicitKinds) {
        explicitKinds.addAll(SPLIT_ARCHIVE_FILE_KINDS)
    }

    return explicitKinds
}

internal fun Collection<String>.orderedFileKinds(): List<String> {
    val knownKinds = DOWNLOAD_FILE_KIND_ORDER.filter { it in this }
    val extraKinds = filter { it !in DOWNLOAD_FILE_KIND_SET }.distinct()
    return knownKinds + extraKinds
}

internal fun String?.variantFileSuffix(): String =
    this
        ?.lowercase(Locale.US)
        ?.replace(Regex("""[^a-z0-9._-]+"""), "-")
        ?.trim('-')
        ?.takeIf(String::isNotBlank)
        ?.let { "-$it" }
        .orEmpty()

internal fun String.sanitizeFileName(): String =
    replace(Regex("[^A-Za-z0-9._-]"), "_")

internal val PACKAGE_PATTERN = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")

/**
 * Packages multiple staged APK files into a single `.apks` zip container without recompressing
 * already-compressed APK files, significantly reducing CPU usage and packaging latency.
 */
internal fun packageSplitArchive(
    outputFile: File,
    stagedFiles: List<Pair<File, String>>
) {
    ZipOutputStream(outputFile.outputStream().buffered()).use { zip ->
        zip.setLevel(Deflater.NO_COMPRESSION)
        stagedFiles.forEach { (stagedFile, entryName) ->
            zip.putNextEntry(ZipEntry(entryName))
            stagedFile.inputStream().buffered().use { input -> input.copyTo(zip) }
            zip.closeEntry()
            stagedFile.delete()
        }
    }
}



