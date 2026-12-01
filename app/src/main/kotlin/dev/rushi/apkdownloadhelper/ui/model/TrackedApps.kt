package dev.rushi.apkdownloadhelper.ui.model

import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import java.util.Locale

/** One identity for a package everywhere: trimmed and lowercased. */
internal fun trackingPackageKey(packageName: String): String =
    packageName.trim().lowercase(Locale.US)

/** What an app looked like when the user last saw it. */
internal data class TrackedAppSnapshot(
    val versions: Set<String> = emptySet(),
    val patches: Set<String> = emptySet()
)

/** New versions and patch names since [TrackedAppSnapshot]. */
internal data class TrackedAppChanges(
    val updates: Int = 0,
    val newPatches: Int = 0
)

private fun cleanNames(values: Iterable<String?>): Set<String> = values
    .mapNotNull { it?.trim() }
    .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    .toSet()

internal fun ArchiveApp.trackingSnapshot(): TrackedAppSnapshot = TrackedAppSnapshot(
    versions = cleanNames(versions + patchDetails.flatMap { it.versions }),
    patches = cleanNames(patches + patchDetails.map { it.name })
)

internal fun ArchiveApp.trackedChanges(snapshot: TrackedAppSnapshot?): TrackedAppChanges {
    if (snapshot == null) return TrackedAppChanges()
    val current = trackingSnapshot()
    return TrackedAppChanges(
        updates = (current.versions - snapshot.versions).size,
        newPatches = (current.patches - snapshot.patches).size
    )
}

/** The installed build of a tracked app: enough to notice that something replaced it. */
internal data class InstalledBuild(val versionCode: Long, val signers: Set<String>) {
    fun encode(): String = "$versionCode|${signers.sorted().joinToString(",")}"

    companion object {
        fun decode(raw: String?): InstalledBuild? {
            val parts = raw?.split('|', limit = 2)?.takeIf { it.size == 2 } ?: return null
            return InstalledBuild(
                versionCode = parts[0].toLongOrNull() ?: return null,
                signers = parts[1].split(',').filter { it.isNotEmpty() }.toSet()
            )
        }
    }
}

/**
 * Installed tracked packages worth re-patching in Morphe: the index has something new for the
 * package ([changed]) or, with [checkBuild], its installed build differs from the one recorded
 * last time. A package seen for the first time is only recorded. The helper cannot tell who
 * replaced a build, so one the user patched themselves counts as a change too.
 */
internal fun repatchPackages(
    installed: Map<String, InstalledBuild>,
    previous: Map<String, InstalledBuild>,
    changed: Set<String>,
    checkBuild: Boolean
): List<String> = installed.filter { (key, build) ->
    key in changed || (checkBuild && previous[key]?.let { it != build } == true)
}.keys.sorted()
