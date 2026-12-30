package dev.rushi.apkdownloadhelper.storage

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import java.lang.reflect.Type
import java.net.URI
import java.util.Locale
import java.util.UUID

internal const val MANUAL_SOURCE_LABEL = "Manual"

/**
 * Shifts a pinned entry left after one or more entries are removed ahead of it,
 * so the surviving entries keep their order relative to providers.
 */
internal fun compactPinnedPosition(position: Int, removedPositions: Collection<Int>): Int {
    var compacted = position
    removedPositions.sortedDescending().forEach { removed ->
        if (compacted > removed) compacted--
    }
    return compacted.coerceAtLeast(0)
}

internal data class ManualSourceEntry(
    val id: String = UUID.randomUUID().toString(),
    val appName: String = "",
    val packageName: String,
    val downloadUrl: String,
    val positionIndex: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

internal data class LockedSourceEntry(
    val id: String = UUID.randomUUID().toString(),
    val appName: String = "",
    val packageName: String,
    val sourceName: String,
    val positionIndex: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun resolveDownloadSource(): DownloadSource? =
        DownloadSource.entries.firstOrNull {
            it.name.equals(sourceName, ignoreCase = true) ||
                it.label.equals(sourceName, ignoreCase = true)
        }
}

internal object PinnedSourcesStore {
    private const val PREFS_NAME = "pinned_sources"
    private const val KEY_MANUAL = "manual_entries"
    private const val KEY_LOCKED = "locked_entries"
    private const val KEY_IGNORED_PROMPTS = "ignored_lock_prompts"

    private val gson = Gson()
    private val manualType: Type = object : TypeToken<List<ManualSourceEntry>>() {}.type
    private val lockedType: Type = object : TypeToken<List<LockedSourceEntry>>() {}.type

    /** Increments on every mutation so Compose observers refresh immediately. */
    var changeToken by mutableIntStateOf(0)
        private set

    fun manualEntries(context: Context): List<ManualSourceEntry> {
        val raw = prefs(context).getString(KEY_MANUAL, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<ManualSourceEntry>>(raw, manualType).orEmpty()
        }.getOrDefault(emptyList())
    }

    fun lockedEntries(context: Context): List<LockedSourceEntry> {
        val raw = prefs(context).getString(KEY_LOCKED, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<LockedSourceEntry>>(raw, lockedType).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun normalizeUrlForDuplicateCheck(raw: String): String {
        val trimmed = raw.trim()
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return trimmed
        val authority = parsed.rawAuthority?.lowercase(Locale.US) ?: return trimmed
        val path = parsed.rawPath.orEmpty()
        val query = parsed.rawQuery?.let { "?$it" }.orEmpty()
        val fragment = parsed.rawFragment?.let { "#$it" }.orEmpty()
        return "$scheme://$authority$path$query$fragment"
    }

    fun isValidManualUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val parsed = runCatching {
            okhttp3.HttpUrl.run { trimmed.toHttpUrlOrNull() }
        }.getOrNull() ?: return false
        if (parsed.scheme != "http" && parsed.scheme != "https") return false
        val host = parsed.host
        if (host.isBlank() || host.contains(' ')) return false
        val labels = host.split('.')
        val isDomain = labels.size >= 2 &&
            labels.all { it.isNotEmpty() && !it.startsWith('-') && !it.endsWith('-') } &&
            labels.last().length >= 2 &&
            labels.last().any { it.isLetter() }
        val isIpv4 = labels.size == 4 && labels.all { label ->
            label.toIntOrNull()?.let { it in 0..255 } == true
        }
        val isIpv6 = host.contains(':')
        return isDomain || isIpv4 || isIpv6 || host.equals("localhost", ignoreCase = true)
    }

    fun hasDuplicateManualUrl(context: Context, url: String, excludeId: String? = null): Boolean {
        val target = normalizeUrlForDuplicateCheck(url)
        if (target.isEmpty()) return false
        return manualEntries(context).any {
            it.id != excludeId && normalizeUrlForDuplicateCheck(it.downloadUrl) == target
        }
    }

    /**
     * Ensures no two manual entries for the same package share the same display name
     * by appending " (1)", " (2)", etc. when a collision is found.
     */
    fun uniqueManualDisplayName(
        existing: List<ManualSourceEntry>,
        packageName: String,
        desiredName: String,
        excludeId: String? = null
    ): String {
        val pkg = packageName.trim()
        val base = desiredName.trim().ifBlank { pkg }
        val taken = existing
            .filter {
                it.id != excludeId &&
                    it.packageName.trim().equals(pkg, ignoreCase = true)
            }
            .map { it.appName.trim().ifBlank { it.packageName.trim() }.lowercase(Locale.US) }
            .toSet()
        if (base.lowercase(Locale.US) !in taken) return base
        var suffix = 1
        while ("$base ($suffix)".lowercase(Locale.US) in taken) {
            suffix++
        }
        return "$base ($suffix)"
    }

    /** Computes unique display names per entry ID for any list of manual entries (including legacy duplicates). */
    fun uniqueDisplayNames(entries: List<ManualSourceEntry>): Map<String, String> {
        val takenByPkg = mutableMapOf<String, MutableSet<String>>()
        val result = mutableMapOf<String, String>()
        entries.sortedBy { it.createdAt }.forEach { entry ->
            val pkgKey = entry.packageName.trim().lowercase(Locale.US)
            val taken = takenByPkg.getOrPut(pkgKey) { mutableSetOf() }
            val base = entry.appName.trim().ifBlank { entry.packageName.trim() }
            var name = base
            if (name.lowercase(Locale.US) in taken) {
                var suffix = 1
                while ("$base ($suffix)".lowercase(Locale.US) in taken) {
                    suffix++
                }
                name = "$base ($suffix)"
            }
            taken.add(name.lowercase(Locale.US))
            result[entry.id] = name
        }
        return result
    }

    fun saveManualEntry(context: Context, entry: ManualSourceEntry): Boolean {
        val trimmedPkg = entry.packageName.trim()
        val trimmedUrl = entry.downloadUrl.trim()
        if (!isValidManualUrl(trimmedUrl) || hasDuplicateManualUrl(context, trimmedUrl, excludeId = entry.id)) {
            return false
        }
        val currentManuals = manualEntries(context).toMutableList()
        val uniqueName = uniqueManualDisplayName(
            existing = currentManuals,
            packageName = trimmedPkg,
            desiredName = entry.appName,
            excludeId = entry.id
        )
        val normalized = entry.copy(
            appName = uniqueName,
            packageName = trimmedPkg,
            downloadUrl = trimmedUrl,
            positionIndex = entry.positionIndex.coerceAtLeast(0)
        )
        val existingIdx = currentManuals.indexOfFirst { it.id == normalized.id }
        val oldEntry = if (existingIdx >= 0) currentManuals[existingIdx] else null
        val oldPos = oldEntry?.positionIndex
        val oldPkg = oldEntry?.packageName?.trim()
        val targetPos = normalized.positionIndex
        val packageChanged = oldPkg == null || !oldPkg.equals(normalized.packageName, ignoreCase = true)

        var currentLocked = lockedEntries(context)
        var lockedChanged = false
        if (packageChanged && oldEntry != null && oldPkg != null) {
            val removedPos = oldEntry.positionIndex
            val removedPositions = listOf(removedPos)
            for (i in currentManuals.indices) {
                val other = currentManuals[i]
                if (other.id != normalized.id &&
                    other.packageName.trim().equals(oldPkg, ignoreCase = true)
                ) {
                    val newPos = compactPinnedPosition(other.positionIndex, removedPositions)
                    if (newPos != other.positionIndex) {
                        currentManuals[i] = other.copy(positionIndex = newPos)
                    }
                }
            }
            currentLocked = currentLocked.map { other ->
                if (other.packageName.trim().equals(oldPkg, ignoreCase = true)) {
                    val newPos = compactPinnedPosition(other.positionIndex, removedPositions)
                    if (newPos != other.positionIndex) {
                        lockedChanged = true
                        other.copy(positionIndex = newPos)
                    } else {
                        other
                    }
                } else {
                    other
                }
            }
        }
        val shouldShift = (packageChanged || oldPos != targetPos) && (
            currentManuals.any {
                it.id != normalized.id &&
                    it.packageName.trim().equals(normalized.packageName, ignoreCase = true) &&
                    it.positionIndex == targetPos
            } || currentLocked.any {
                it.packageName.trim().equals(normalized.packageName, ignoreCase = true) &&
                    it.positionIndex == targetPos
            }
        )
        if (shouldShift) {
            for (i in currentManuals.indices) {
                val other = currentManuals[i]
                if (other.id != normalized.id &&
                    other.packageName.trim().equals(normalized.packageName, ignoreCase = true) &&
                    other.positionIndex >= targetPos
                ) {
                    currentManuals[i] = other.copy(positionIndex = other.positionIndex + 1)
                }
            }
            currentLocked = currentLocked.map { other ->
                if (other.packageName.trim().equals(normalized.packageName, ignoreCase = true) &&
                    other.positionIndex >= targetPos
                ) {
                    lockedChanged = true
                    other.copy(positionIndex = other.positionIndex + 1)
                } else {
                    other
                }
            }
        }
        if (lockedChanged) {
            prefs(context).edit().putString(KEY_LOCKED, gson.toJson(currentLocked)).apply()
        }

        if (existingIdx >= 0) {
            currentManuals[existingIdx] = normalized
        } else {
            currentManuals.add(0, normalized)
        }
        persistManual(context, currentManuals)
        return true
    }

    fun saveLockedEntry(context: Context, entry: LockedSourceEntry) {
        val normalized = entry.copy(
            appName = entry.appName.trim(),
            packageName = entry.packageName.trim(),
            sourceName = entry.sourceName.trim(),
            positionIndex = entry.positionIndex.coerceAtLeast(0)
        )
        val currentLocked = lockedEntries(context).toMutableList()
        val existingIdx = currentLocked.indexOfFirst {
            it.id == normalized.id ||
                it.packageName.equals(normalized.packageName, ignoreCase = true)
        }
        val oldPos = if (existingIdx >= 0) currentLocked[existingIdx].positionIndex else null
        val targetPos = normalized.positionIndex

        var currentManuals = manualEntries(context)
        val shouldShift = (oldPos == null || oldPos != targetPos) && currentManuals.any {
            it.packageName.trim().equals(normalized.packageName, ignoreCase = true) &&
                it.positionIndex == targetPos
        }
        if (shouldShift) {
            currentManuals = currentManuals.map { other ->
                if (other.packageName.trim().equals(normalized.packageName, ignoreCase = true) &&
                    other.positionIndex >= targetPos
                ) {
                    other.copy(positionIndex = other.positionIndex + 1)
                } else {
                    other
                }
            }
            prefs(context).edit().putString(KEY_MANUAL, gson.toJson(currentManuals)).apply()
        }

        if (existingIdx >= 0) {
            currentLocked[existingIdx] = normalized
        } else {
            currentLocked.add(0, normalized)
        }
        persistLocked(context, currentLocked)
    }

    fun setManualEnabled(context: Context, id: String, enabled: Boolean) {
        val updated = manualEntries(context).map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        persistManual(context, updated)
    }

    fun setLockedEnabled(context: Context, id: String, enabled: Boolean) {
        val updated = lockedEntries(context).map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        persistLocked(context, updated)
    }

    /**
     * Atomically syncs the final combined positions of all manual and locked entries
     * belonging to [packageName], keeping one universal order across every entry.
     */
    fun savePackagePinnedPositions(
        context: Context,
        packageName: String,
        manualPositions: Map<String, Int>,
        lockedPosition: Pair<String, Int>?
    ) {
        val targetPkg = packageName.trim()
        if (targetPkg.isEmpty()) return
        if (manualPositions.isNotEmpty()) {
            val updatedManuals = manualEntries(context).map { entry ->
                val newPos = manualPositions[entry.id]
                if (newPos != null && entry.packageName.trim().equals(targetPkg, ignoreCase = true)) {
                    entry.copy(positionIndex = newPos.coerceAtLeast(0))
                } else {
                    entry
                }
            }
            prefs(context).edit().putString(KEY_MANUAL, gson.toJson(updatedManuals)).apply()
        }
        if (lockedPosition != null) {
            val (lockedId, newPos) = lockedPosition
            val updatedLocked = lockedEntries(context).map { entry ->
                if (entry.id == lockedId && entry.packageName.trim().equals(targetPkg, ignoreCase = true)) {
                    entry.copy(positionIndex = newPos.coerceAtLeast(0))
                } else {
                    entry
                }
            }
            prefs(context).edit().putString(KEY_LOCKED, gson.toJson(updatedLocked)).apply()
        }
        changeToken++
    }

    fun deleteManualEntries(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val currentManuals = manualEntries(context)
        val removed = currentManuals.filter { it.id in ids }
        if (removed.isEmpty()) return
        val removedByPackage = removedPositionsByPackage(removed.map { it.packageName to it.positionIndex })

        val updatedManuals = currentManuals
            .filterNot { it.id in ids }
            .map { entry ->
                val newPos = compactedPosition(entry.positionIndex, entry.packageName, removedByPackage)
                if (newPos != entry.positionIndex) entry.copy(positionIndex = newPos) else entry
            }
        var lockedChanged = false
        val updatedLocked = lockedEntries(context).map { entry ->
            val newPos = compactedPosition(entry.positionIndex, entry.packageName, removedByPackage)
            if (newPos != entry.positionIndex) {
                lockedChanged = true
                entry.copy(positionIndex = newPos)
            } else {
                entry
            }
        }
        persistManual(context, updatedManuals)
        if (lockedChanged) {
            prefs(context).edit().putString(KEY_LOCKED, gson.toJson(updatedLocked)).apply()
        }
    }

    fun deleteLockedEntries(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val currentLocked = lockedEntries(context)
        val removed = currentLocked.filter { it.id in ids }
        if (removed.isEmpty()) return
        val removedByPackage = removedPositionsByPackage(removed.map { it.packageName to it.positionIndex })

        var manualChanged = false
        val updatedManuals = manualEntries(context).map { entry ->
            val newPos = compactedPosition(entry.positionIndex, entry.packageName, removedByPackage)
            if (newPos != entry.positionIndex) {
                manualChanged = true
                entry.copy(positionIndex = newPos)
            } else {
                entry
            }
        }
        val updatedLocked = currentLocked
            .filterNot { it.id in ids }
            .map { entry ->
                val newPos = compactedPosition(entry.positionIndex, entry.packageName, removedByPackage)
                if (newPos != entry.positionIndex) entry.copy(positionIndex = newPos) else entry
            }
        persistLocked(context, updatedLocked)
        if (manualChanged) {
            prefs(context).edit().putString(KEY_MANUAL, gson.toJson(updatedManuals)).apply()
        }
    }

    private fun removedPositionsByPackage(removed: List<Pair<String, Int>>): Map<String, List<Int>> =
        removed.groupBy(
            keySelector = { it.first.trim().lowercase(Locale.US) },
            valueTransform = { it.second }
        )

    private fun compactedPosition(
        position: Int,
        packageName: String,
        removedByPackage: Map<String, List<Int>>
    ): Int {
        val removedPositions = removedByPackage[packageName.trim().lowercase(Locale.US)]
            ?: return position
        return compactPinnedPosition(position, removedPositions)
    }

    fun allManualForPackage(context: Context, packageName: String): List<ManualSourceEntry> {
        val targetPkg = packageName.trim()
        return manualEntries(context)
            .filter { it.packageName.trim().equals(targetPkg, ignoreCase = true) }
            .sortedBy { it.positionIndex }
    }

    fun activeManualForPackage(context: Context, packageName: String): List<ManualSourceEntry> =
        allManualForPackage(context, packageName).filter { it.enabled }

    fun activeLockedForPackage(context: Context, packageName: String): LockedSourceEntry? =
        lockedForPackage(context, packageName)

    fun lockedForPackage(context: Context, packageName: String): LockedSourceEntry? {
        val targetPkg = packageName.trim()
        return lockedEntries(context)
            .firstOrNull { it.packageName.trim().equals(targetPkg, ignoreCase = true) }
    }

    sealed interface OrderItem {
        data class Provider(val source: DownloadSource) : OrderItem
        data class Manual(val entry: ManualSourceEntry) : OrderItem
    }

    fun interleaveOrder(
        providers: List<DownloadSource>,
        manuals: List<ManualSourceEntry>,
        locked: LockedSourceEntry?
    ): List<OrderItem> {
        val lockedSource = locked?.resolveDownloadSource()?.takeIf { it in providers }
        val remaining = if (lockedSource != null) {
            providers.filterNot { it == lockedSource }
        } else {
            providers
        }
        val list = remaining.map { OrderItem.Provider(it) }.toMutableList<OrderItem>()
        val pinned = buildList {
            if (locked != null && lockedSource != null) {
                add(locked.positionIndex to OrderItem.Provider(lockedSource))
            }
            manuals.forEach { entry ->
                add(entry.positionIndex to OrderItem.Manual(entry))
            }
        }.sortedBy { it.first }
        for ((_, pair) in pinned.withIndex()) {
            val idx = pair.first.coerceIn(0, list.size)
            list.add(idx, pair.second)
        }
        // Filter out disabled manual entries *after* building the full combined order
        // so locked sources and other enabled entries never shift relative to providers.
        return list.filterNot { it is OrderItem.Manual && !it.entry.enabled }
    }

    fun ignoredPromptKey(
        packageName: String,
        versionName: String?,
        versionCode: Long?,
        sourceName: String
    ): String = listOf(
        packageName.trim().lowercase(Locale.US),
        versionName?.trim().orEmpty(),
        versionCode?.toString() ?: "-1",
        sourceName.trim().lowercase(Locale.US)
    ).joinToString("|")

    fun isLockPromptIgnored(context: Context, key: String): Boolean =
        key in prefs(context).getStringSet(KEY_IGNORED_PROMPTS, emptySet()).orEmpty()

    fun ignoreLockPrompt(context: Context, key: String) {
        val current = prefs(context).getStringSet(KEY_IGNORED_PROMPTS, emptySet()).orEmpty().toMutableSet()
        current.add(key)
        prefs(context).edit().putStringSet(KEY_IGNORED_PROMPTS, current).apply()
        changeToken++
    }

    fun sourceFromDisplayName(sourceName: String): DownloadSource? =
        DownloadSource.entries.firstOrNull {
            it.label.equals(sourceName, ignoreCase = true) ||
                it.name.equals(sourceName, ignoreCase = true)
        }

    fun inferFileKindFromUrl(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            path.endsWith(".apkm") -> "apkm"
            path.endsWith(".apks") -> "apks"
            path.endsWith(".xapk") -> "xapk"
            else -> "apk"
        }
    }

    private fun persistManual(context: Context, entries: List<ManualSourceEntry>) {
        prefs(context).edit().putString(KEY_MANUAL, gson.toJson(entries)).apply()
        changeToken++
    }

    private fun persistLocked(context: Context, entries: List<LockedSourceEntry>) {
        prefs(context).edit().putString(KEY_LOCKED, gson.toJson(entries)).apply()
        changeToken++
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
