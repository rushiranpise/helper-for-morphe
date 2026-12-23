package dev.rushi.apkdownloadhelper.desktop

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.Properties

/** Morphe Desktop's download helper protocol version that this helper implements. */
internal const val PROTOCOL_VERSION = 1
internal const val HELPER_ID = "dev.rushi.apkdownloadhelper"
internal const val HELPER_NAME = "APK Download Helper"
internal const val HELPER_AUTHOR = "rushiranpise"
internal const val HELPER_WEBSITE = "https://github.com/rushiranpise/helper-for-morphe"

internal data class HelperLaunch(val type: String, val path: String)

internal data class HelperRegistration(
    val protocolVersion: Int,
    val id: String,
    val name: String,
    val version: String,
    val author: String? = null,
    val website: String? = null,
    val launch: HelperLaunch? = null
)

// Mutable fields: Gson fills these in and recent JDKs warn about final-field mutation.
internal class HelperCaller {
    var name: String = ""
    var version: String = ""
}

internal class HelperRequestJson {
    var protocolVersion: Int = PROTOCOL_VERSION
    var requestId: String = ""
    var caller: HelperCaller? = null
    var packageName: String = ""
    var appName: String = ""
    var appColor: String? = null
    var versionName: String? = null
    var versionCodes: List<Long> = emptyList()
    var deviceVersionCode: Long? = null
    var minSdk: Int? = null
    var compatibleVersionNames: List<String> = emptyList()
    var supportedAbis: List<String> = emptyList()
    var formFactor: String? = null
    var fileType: String? = null
    var allowSplitArchive: Boolean = false
    var stockInstallRequired: Boolean = false
    var webSearchUrl: String? = null
    var fallbackWebUrl: String = ""
    var outputDir: String = ""
}

internal data class HelperResultJson(
    val message: String? = null,
    val source: String? = null
)

internal data class HelperProgressJson(
    val downloadedBytes: Long? = null,
    val totalBytes: Long? = null,
    val message: String? = null
)

internal fun helperVersion(): String = runCatching {
    val properties = Properties()
    HelperRegistration::class.java.getResourceAsStream("/version.properties")?.use(properties::load)
    properties.getProperty("version")
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "dev"

internal fun helperRegistration(launch: HelperLaunch?): HelperRegistration = HelperRegistration(
    protocolVersion = PROTOCOL_VERSION,
    id = HELPER_ID,
    name = HELPER_NAME,
    version = helperVersion(),
    author = HELPER_AUTHOR,
    website = HELPER_WEBSITE,
    launch = launch
)

/** Where Morphe Desktop looks for registered helpers on this computer. */
internal fun desktopHelpersDir(): File {
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").orEmpty().lowercase(Locale.US)
    return when {
        os.contains("win") -> {
            val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: "$home/AppData/Roaming"
            File(appData, "Morphe/download-helpers")
        }
        os.contains("mac") -> File(home, "Library/Application Support/Morphe/download-helpers")
        else -> {
            val config = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.config"
            File(config, "morphe/download-helpers")
        }
    }
}

/** Absolute path of this helper's JAR. */
internal fun ownJarPath(): String? {
    runCatching {
        val file = File(HelperLaunch::class.java.protectionDomain.codeSource.location.toURI())
        if (file.isFile && file.name.endsWith(".jar", ignoreCase = true)) return file.absolutePath
    }
    val classPath = System.getProperty("java.class.path").orEmpty()
    return classPath.split(File.pathSeparator)
        .map(::File)
        .firstOrNull { it.isFile && it.name.endsWith(".jar", ignoreCase = true) }
        ?.absolutePath
}

/** Writes [text] to a temporary file next to [target], then moves it into place. */
internal fun writeAtomically(target: File, text: String) {
    val dir = target.absoluteFile.parentFile ?: File(".").absoluteFile
    dir.mkdirs()
    val temp = File.createTempFile(".${target.name}", ".tmp", dir)
    try {
        temp.writeText(text)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (unsupported: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        if (temp.exists()) temp.delete()
    }
}
