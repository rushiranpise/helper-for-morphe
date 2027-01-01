package dev.rushi.apkdownloadhelper.ui.shared.appcard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import dev.rushi.apkdownloadhelper.updater.MorpheArchive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response

private val installedAppIconCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
internal fun rememberInstalledAppIcon(packageName: String): ImageBitmap? {
    val context = LocalContext.current
    var icon by remember(packageName) { mutableStateOf(installedAppIconCache[packageName]) }
    LaunchedEffect(packageName) {
        installedAppIconCache[packageName]?.let {
            icon = it
            return@LaunchedEffect
        }
        icon = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(packageName)
                    .toBitmap(width = 176, height = 176)
                    .asImageBitmap()
            }.getOrNull()
        }?.also { installedAppIconCache[packageName] = it }
    }
    return icon
}

private val playStoreAppNameCache = ConcurrentHashMap<String, String>()
private val OG_TITLE_REGEX = Regex(
    """<meta\s+property=["']og:title["']\s+content=["']([^"']+)["']""",
    RegexOption.IGNORE_CASE
)

@Composable
internal fun rememberResolvedAppName(packageName: String, explicitName: String): String {
    val trimmed = explicitName.trim()
    if (trimmed.isNotEmpty()) return trimmed
    val context = LocalContext.current
    val pkg = packageName.trim()
    var resolved by remember(pkg) { mutableStateOf(playStoreAppNameCache[pkg]) }
    LaunchedEffect(pkg) {
        if (pkg.isEmpty()) return@LaunchedEffect
        playStoreAppNameCache[pkg]?.let {
            resolved = it
            return@LaunchedEffect
        }
        val fetched = withContext(Dispatchers.IO) {
            val installedLabel = runCatching {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(info)?.toString()?.trim()
            }.getOrNull()?.takeIf { it.isNotEmpty() }
            if (installedLabel != null) return@withContext installedLabel

            val req = runCatching {
                Request.Builder()
                    .url("https://play.google.com/store/apps/details?id=$pkg&hl=en")
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Mobile Safari/537.36"
                    )
                    .build()
            }.getOrNull() ?: return@withContext null

            runCatching {
                MorpheArchive.http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val html = resp.body.string()
                    OG_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
                        ?.replace(" - Apps on Google Play", "")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                }
            }.getOrNull()
        }
        if (fetched != null) {
            playStoreAppNameCache[pkg] = fetched
            resolved = fetched
        }
    }
    return resolved ?: pkg
}

/** Decoded archive icons in RAM, bounded so scrolling cannot bloat memory. */
private const val ARCHIVE_ICON_CACHE_BYTES = 16 * 1024 * 1024

/** Target max edge for decoded archive icons (~56.dp at ~3.1x density). */
private const val ARCHIVE_ICON_TARGET_PX = 176

/** Compressed icon disk cache limits under cacheDir/app_icons. */
private const val ARCHIVE_ICON_DISK_DIR = "app_icons"
private const val ARCHIVE_ICON_DISK_MAX_BYTES = 50L * 1024L * 1024L
private const val ARCHIVE_ICON_DISK_WATERMARK_BYTES = 40L * 1024L * 1024L
/** Mutable icon URLs (Play metadata fallback, GitHub avatars) refresh after 30 days. */
private const val MUTABLE_ICON_TTL_MS = 30L * 24L * 60L * 60L * 1000L
private const val TOUCH_INTERVAL_MS = 24L * 60L * 60L * 1000L
private const val PLAY_ICON_URL_PREFIX = "https://play-lh.googleusercontent.com/"
private const val ORPHAN_TMP_MAX_AGE_MS = 10L * 60L * 1000L
private const val DISK_PRUNE_CHECK_INTERVAL_OPS = 25
private const val MAX_ICON_FALLBACK_BYTES = 4 * 1024 * 1024

private val diskPruneLock = Any()
private val diskWritesSincePrune = AtomicInteger(0)
private val tempFileCounter = AtomicInteger(0)

internal val archiveIconCache = object : LruCache<String, ImageBitmap>(ARCHIVE_ICON_CACHE_BYTES) {
    override fun sizeOf(key: String, value: ImageBitmap): Int =
        value.width * value.height * 4
}

internal data class CachedIconResult(
    val bitmap: ImageBitmap,
    val isStale: Boolean
)

private fun iconCacheDir(context: Context): File =
    File(context.applicationContext.cacheDir, ARCHIVE_ICON_DISK_DIR)

private fun iconCacheKey(iconUrl: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(iconUrl.toByteArray(Charsets.UTF_8))
    val chars = CharArray(digest.size * 2)
    val hex = "0123456789abcdef"
    for (i in digest.indices) {
        val v = digest[i].toInt() and 0xFF
        chars[i * 2] = hex[v ushr 4]
        chars[i * 2 + 1] = hex[v and 0x0F]
    }
    return String(chars)
}

private fun iconCacheFile(context: Context, iconUrl: String): File =
    File(iconCacheDir(context), iconCacheKey(iconUrl))

private fun isPublicMetadataIconUrl(iconUrl: String): Boolean =
    iconUrl.startsWith(PUBLIC_METADATA_ICON_BASE)

/** Play Store icons carry a content ID in the path and never change in place. */
private fun isVersionedIconUrl(iconUrl: String): Boolean =
    iconUrl.startsWith(PLAY_ICON_URL_PREFIX)

private fun scaleArchiveIcon(decoded: Bitmap): ImageBitmap {
    val decodedMax = maxOf(decoded.width, decoded.height)
    if (decodedMax <= ARCHIVE_ICON_TARGET_PX) return decoded.asImageBitmap()
    val scale = ARCHIVE_ICON_TARGET_PX.toFloat() / decodedMax.toFloat()
    val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
    val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
    val scaled = decoded.scale(targetW, targetH)
    if (scaled !== decoded) decoded.recycle()
    return scaled.asImageBitmap()
}

private fun archiveIconSampleSize(maxDimension: Int): Int {
    var sampleSize = 1
    while (maxDimension / (sampleSize * 2) >= ARCHIVE_ICON_TARGET_PX) {
        sampleSize *= 2
    }
    return sampleSize
}

/** Decode directly from disk at avatar scale without intermediate ByteArray allocations. */
private fun decodeArchiveIconFile(file: File): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
    if (maxDimension <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = archiveIconSampleSize(maxDimension) }
    val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
    return scaleArchiveIcon(decoded)
}

/** Bounded in-memory decode used when the disk cache cannot store an icon. */
private fun decodeArchiveIconBytes(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
    if (maxDimension <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = archiveIconSampleSize(maxDimension) }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    return scaleArchiveIcon(decoded)
}

/**
 * Streams an icon to the disk cache and decodes it from there. The first
 * [MAX_ICON_FALLBACK_BYTES] are also kept in memory so a full or read-only
 * cache still yields a decoded icon instead of dropping the response.
 */
private fun storeAndDecodeIcon(appContext: Context, iconUrl: String, input: InputStream): ImageBitmap? {
    val dir = iconCacheDir(appContext)
    val dirReady = dir.exists() || dir.mkdirs() || dir.exists()
    val target = File(dir, iconCacheKey(iconUrl))
    val temp = File(dir, "${target.name}.${tempFileCounter.incrementAndGet()}.${System.nanoTime()}.tmp")
    var cacheOut: java.io.OutputStream? = if (dirReady) {
        try {
            temp.outputStream()
        } catch (error: Exception) {
            null
        }
    } else {
        null
    }
    val memory = ByteArrayOutputStream()
    var memoryOverflow = false
    var cacheWritable = cacheOut != null
    var cacheComplete = false
    try {
        val buffer = ByteArray(16 * 1024)
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (!memoryOverflow) {
                    if (memory.size() + read > MAX_ICON_FALLBACK_BYTES) {
                        memoryOverflow = true
                        memory.reset()
                    } else {
                        memory.write(buffer, 0, read)
                    }
                }
                val out = cacheOut
                if (out != null && cacheWritable) {
                    try {
                        out.write(buffer, 0, read)
                    } catch (error: Exception) {
                        cacheWritable = false
                        runCatching { out.close() }
                    }
                }
            }
        }
        val out = cacheOut
        if (out != null && cacheWritable) {
            try {
                out.close()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                }
                cacheComplete = true
            } catch (error: Exception) {
                cacheComplete = false
            }
        }
        if (cacheComplete) {
            if (diskWritesSincePrune.incrementAndGet() >= DISK_PRUNE_CHECK_INTERVAL_OPS) {
                diskWritesSincePrune.set(0)
                pruneDiskCacheIfNeeded(dir)
            }
            decodeArchiveIconFile(target)?.let { return it }
            target.delete()
        }
        if (!memoryOverflow) {
            return decodeArchiveIconBytes(memory.toByteArray())
        }
        return null
    } finally {
        if (cacheOut != null) runCatching { cacheOut.close() }
        temp.delete()
    }
}

private fun pruneDiskCacheIfNeeded(cacheDir: File) {
    synchronized(diskPruneLock) {
        val files = cacheDir.listFiles() ?: return
        val now = System.currentTimeMillis()
        val cachedFiles = ArrayList<File>(files.size)
        var totalBytes = 0L
        for (file in files) {
            if (!file.isFile) continue
            if (file.name.endsWith(".tmp")) {
                if (now - file.lastModified() > ORPHAN_TMP_MAX_AGE_MS) {
                    file.delete()
                }
                continue
            }
            totalBytes += file.length()
            cachedFiles.add(file)
        }
        if (totalBytes <= ARCHIVE_ICON_DISK_MAX_BYTES) return
        cachedFiles.sortBy { it.lastModified() }
        for (file in cachedFiles) {
            if (totalBytes <= ARCHIVE_ICON_DISK_WATERMARK_BYTES) break
            val size = file.length()
            if (file.delete()) {
                totalBytes -= size
            }
        }
    }
}

private const val PUBLIC_METADATA_ICON_BASE = "https://publicmetadata.co.uk/"

/**
 * Play Store icon lookup by package name. The service redirects to the store's
 * 128px WebP and answers 404 for packages with no Play listing.
 */
internal fun publicMetadataIconUrl(packageName: String): String =
    PUBLIC_METADATA_ICON_BASE + packageName

/** Public metadata 404s, kept so a missing Play listing is looked up once per process. */
private val failedPublicMetadataLookups = object : LruCache<String, Boolean>(512) {
    override fun sizeOf(key: String, value: Boolean): Int = 1
}

private sealed interface IconFetchResult {
    class Loaded(val bitmap: ImageBitmap) : IconFetchResult
    object NotFound : IconFetchResult
    object Failed : IconFetchResult
}

/** Icon fetch that streams to the disk cache and cancels if the row leaves the viewport. */
private suspend fun fetchIcon(context: Context, iconUrl: String): IconFetchResult {
    val request = runCatching {
        Request.Builder()
            .url(iconUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Mobile Safari/537.36"
            )
            .build()
    }.getOrNull() ?: return IconFetchResult.Failed
    val appContext = context.applicationContext
    val call = MorpheArchive.http.newCall(request)
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resume(IconFetchResult.Failed)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        when {
                            it.code == 404 -> IconFetchResult.NotFound
                            !it.isSuccessful -> IconFetchResult.Failed
                            else -> storeAndDecodeIcon(appContext, iconUrl, it.body.byteStream())
                                ?.let { bitmap -> IconFetchResult.Loaded(bitmap) }
                                ?: IconFetchResult.Failed
                        }
                    }
                }.getOrDefault(IconFetchResult.Failed)
                if (continuation.isActive) continuation.resume(result)
            }
        })
    }
}

/**
 * Checks RAM then disk cache without triggering a network request.
 * Content-versioned Play icons are reused indefinitely. Mutable URLs such as
 * `publicmetadata.co.uk` icons and GitHub owner avatars are marked
 * [CachedIconResult.isStale] after 30 days so the caller can refresh them.
 * Stale icons stay out of the RAM cache so a failed refresh can retry later.
 */
internal suspend fun loadArchiveIconFromDisk(
    context: Context,
    iconUrl: String
): CachedIconResult? {
    archiveIconCache.get(iconUrl)?.let { return CachedIconResult(it, isStale = false) }
    val appContext = context.applicationContext
    return withContext(Dispatchers.IO) {
        val file = iconCacheFile(appContext, iconUrl)
        if (!file.exists() || file.length() == 0L) return@withContext null
        val bitmap = decodeArchiveIconFile(file)
        if (bitmap == null) {
            file.delete()
            return@withContext null
        }
        val now = System.currentTimeMillis()
        val lastModified = file.lastModified()
        val versioned = isVersionedIconUrl(iconUrl)
        val isStale = !versioned && now - lastModified >= MUTABLE_ICON_TTL_MS
        // Touch only versioned icons so pruning keeps recently used files without
        // extending the freshness window of mutable URLs.
        if (versioned && now - lastModified >= TOUCH_INTERVAL_MS) {
            file.setLastModified(now)
        }
        if (!isStale) archiveIconCache.put(iconUrl, bitmap)
        CachedIconResult(bitmap, isStale = isStale)
    }
}

/**
 * Loads an icon from RAM, disk, or network (writing new downloads to disk).
 * A public metadata 404 is remembered so rows without a Play listing do not retry while scrolling.
 */
internal suspend fun loadArchiveIcon(
    context: Context,
    iconUrl: String,
    forceNetwork: Boolean = false
): ImageBitmap? {
    var staleFallback: ImageBitmap? = null
    if (!forceNetwork) {
        loadArchiveIconFromDisk(context, iconUrl)?.let { cached ->
            if (!cached.isStale) return cached.bitmap
            staleFallback = cached.bitmap
        }
    }
    val isPublicMetadata = isPublicMetadataIconUrl(iconUrl)
    if (isPublicMetadata && failedPublicMetadataLookups.get(iconUrl) != null) return staleFallback
    return when (val result = fetchIcon(context, iconUrl)) {
        is IconFetchResult.Loaded -> result.bitmap.also { archiveIconCache.put(iconUrl, it) }
        IconFetchResult.NotFound -> {
            if (isPublicMetadata) failedPublicMetadataLookups.put(iconUrl, true)
            staleFallback
        }
        IconFetchResult.Failed -> staleFallback
    }
}
