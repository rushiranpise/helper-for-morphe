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

    fun hasDuplicateManualUrl(context: Context, url: String, excludeId: String? = null): Boolean {
        val target = normalizeUrlForDuplicateCheck(url)
        if (target.isEmpty()) return false
        return manualEntries(context).any {
            it.id != excludeId && normalizeUrlForDuplicateCheck(it.downloadUrl) == target
        }
    }

    fun saveManualEntry(context: Context, entry: ManualSourceEntry): Boolean {
        val normalized = entry.copy(
            appName = entry.appName.trim(),
            packageName = entry.packageName.trim(),
            downloadUrl = entry.downloadUrl.trim(),
            positionIndex = entry.positionIndex.coerceAtLeast(0)
        )
        if (hasDuplicateManualUrl(context, normalized.downloadUrl, excludeId = normalized.id)) {
            return false
        }
        val currentManuals = manualEntries(context).toMutableList()
        val existingIdx = currentManuals.indexOfFirst { it.id == normalized.id }
        val oldEntry = if (existingIdx >= 0) currentManuals[existingIdx] else null
        val oldPos = oldEntry?.positionIndex
        val oldPkg = oldEntry?.packageName?.trim()
        val targetPos = normalized.positionIndex
        val packageChanged = oldPkg == null || !oldPkg.equals(normalized.packageName, ignoreCase = true)

        var currentLocked = lockedEntries(context)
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
            var lockedChanged = false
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
            if (lockedChanged) {
                prefs(context).edit().putString(KEY_LOCKED, gson.toJson(currentLocked)).apply()
            }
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
        val updated = manualEntries(context).filterNot { it.id in ids }
        persistManual(context, updated)
    }

    fun deleteLockedEntries(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val updated = lockedEntries(context).filterNot { it.id in ids }
        persistLocked(context, updated)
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
