package dev.rushi.apkdownloadhelper.tracking

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.rushi.apkdownloadhelper.MainActivity
import dev.rushi.apkdownloadhelper.R
import dev.rushi.apkdownloadhelper.RepatchActivity
import dev.rushi.apkdownloadhelper.storage.loadHelperSettings
import dev.rushi.apkdownloadhelper.ui.model.InstalledBuild
import dev.rushi.apkdownloadhelper.ui.model.TrackingStore
import dev.rushi.apkdownloadhelper.ui.model.TrackedAppChanges
import dev.rushi.apkdownloadhelper.ui.model.repatchPackages
import dev.rushi.apkdownloadhelper.ui.model.trackedChanges
import dev.rushi.apkdownloadhelper.ui.model.trackingPackageKey
import dev.rushi.apkdownloadhelper.updater.ArchiveApp
import dev.rushi.apkdownloadhelper.updater.MorpheArchive
import dev.rushi.apkdownloadhelper.updater.UpdateManager
import kotlinx.coroutines.CancellationException
import java.util.Locale

internal const val EXTRA_OPEN_TRACKING = "dev.rushi.apkdownloadhelper.OPEN_TRACKING"

private const val CHANNEL_TRACKED_APPS = "tracked_app_updates"
private const val NOTIFICATION_ID_TRACKED_APPS = 74
private const val NOTIFICATION_ID_REPATCH = 75
private const val MAX_NOTIFICATION_APPS = 5

private data class TrackedAppNotification(
    val app: ArchiveApp,
    val changes: TrackedAppChanges,
    val newlyAvailable: Boolean = false
)

/**
 * Periodic background check for tracked apps.
 *
 * The index is fetched only while something is tracked. A notification is
 * posted for changes since the last notification, then that notification
 * baseline is advanced. The seen snapshot used by the in-app badges is left
 * alone, so opening a tracked app is still what clears its badge.
 */
class TrackingCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = applicationContext.loadHelperSettings()
        if (settings.hideFindAppsTab || settings.hideTracking) return Result.success()
        val context = applicationContext
        val tracked = TrackingStore.load(context)
        if (tracked.isEmpty()) return Result.success()
        if (!canPostNotifications(context)) return Result.success()

        val index = try {
            MorpheArchive.fetchIndex()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return Result.retry()
        }

        // Settings can change while the index request is in flight. Do not post
        // notifications or advance the baseline after either feature is hidden.
        val latestSettings = applicationContext.loadHelperSettings()
        if (latestSettings.hideFindAppsTab || latestSettings.hideTracking) {
            return Result.success()
        }

        val apps = index.apps.associateBy { trackingPackageKey(it.packageName) }
        val seen = TrackingStore.loadSnapshots(context, tracked)
        val notified = TrackingStore.loadNotifiedSnapshots(context, tracked)
        val changes = tracked.mapNotNull { packageName ->
            val app = apps[packageName] ?: return@mapNotNull null
            val baseline = notified[packageName] ?: seen[packageName]
            if (baseline == null) {
                TrackedAppNotification(
                    app = app,
                    changes = TrackedAppChanges(),
                    newlyAvailable = true
                )
            } else {
                val delta = app.trackedChanges(baseline)
                if (delta.updates == 0 && delta.newPatches == 0) {
                    null
                } else {
                    TrackedAppNotification(app, delta)
                }
            }
        }.sortedBy { it.app.name.lowercase(Locale.US) }

        val repatch = repatchPlan(
            context,
            tracked,
            apps,
            changes,
            latestSettings.repatchOnBuildChange
        )
        // The build baseline only moves once the offer is shown, so a failed or interrupted
        // post finds the same changes again on the next check.
        if (repatch.targets.isEmpty()) {
            TrackingStore.saveBuilds(context, tracked, repatch.installed)
        } else if (showRepatchNotification(context, repatch.targets)) {
            TrackingStore.saveBuilds(context, tracked, repatch.installed)
            TrackingStore.saveRepatchOffers(context, repatch.targets.map { it.first }.toSet())
        }

        if (changes.isEmpty()) return Result.success()
        if (!showNotification(context, changes)) return Result.success()

        TrackingStore.markNotified(context, changes.map { it.app })
        TrackingStore.seedSeen(
            context,
            changes.filter { it.newlyAvailable }.map { it.app }
        )
        return Result.success()
    }
}

private fun showNotification(
    context: Context,
    changes: List<TrackedAppNotification>
): Boolean {
    if (!canPostNotifications(context)) return false

    ensureNotificationChannel(context)
    val title = if (changes.size == 1) {
        val change = changes.single()
        when {
            change.newlyAvailable -> context.getString(R.string.tracking_notif_app_available, change.app.name)
            change.changes.updates > 0 && change.changes.newPatches > 0 ->
                context.getString(R.string.tracking_notif_app_has_updates, change.app.name)
            change.changes.updates > 0 -> context.getString(R.string.tracking_notif_app_has_versions, change.app.name)
            else -> context.getString(R.string.tracking_notif_app_has_patches, change.app.name)
        }
    } else if (changes.all { it.newlyAvailable }) {
        context.resources.getQuantityString(R.plurals.tracking_apps_available, changes.size, changes.size)
    } else {
        context.resources.getQuantityString(R.plurals.tracking_apps_changes, changes.size, changes.size)
    }
    val text = if (changes.size == 1) {
        val change = changes.single()
        if (change.newlyAvailable) {
            context.getString(R.string.tracking_notif_now_in_index)
        } else {
            change.changes.summary(context)
        }
    } else {
        context.getString(R.string.tracking_notif_multiple_changes_text)
    }
    val style = NotificationCompat.InboxStyle()
        .setBigContentTitle(title)
    changes.take(MAX_NOTIFICATION_APPS).forEach { change ->
        style.addLine(context.getString(R.string.tracking_notif_app_line, change.app.name, change.summary(context)))
    }
    if (changes.size > MAX_NOTIFICATION_APPS) {
        style.setSummaryText(context.getString(R.string.tracking_notif_summary_more, changes.size - MAX_NOTIFICATION_APPS))
    }

    val open = Intent(context, MainActivity::class.java)
        .putExtra(EXTRA_OPEN_TRACKING, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    val pending = PendingIntent.getActivity(
        context,
        11,
        open,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_TRACKED_APPS)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(style)
        .setContentIntent(pending)
        .setAutoCancel(true)
        .setOnlyAlertOnce(false)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .build()

    return runCatching {
        NotificationManagerCompat.from(context)
            .notify(NOTIFICATION_ID_TRACKED_APPS, notification)
    }.isSuccess
}

private fun TrackedAppNotification.summary(context: Context): String =
    if (newlyAvailable) context.getString(R.string.tracking_notif_now_available) else changes.summary(context)

private fun TrackedAppChanges.summary(context: Context): String {
    val parts = buildList {
        if (updates > 0) {
            add(context.resources.getQuantityString(R.plurals.tracking_new_version_count, updates, updates))
        }
        if (newPatches > 0) {
            add(context.resources.getQuantityString(R.plurals.tracking_new_patch_count, newPatches, newPatches))
        }
    }
    return when (parts.size) {
        2 -> context.getString(R.string.tracking_summary_join, parts[0], parts[1])
        1 -> parts[0]
        else -> ""
    }
}

private fun canPostNotifications(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }
    return true
}

private fun ensureNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    manager.createNotificationChannel(
        NotificationChannel(
            CHANNEL_TRACKED_APPS,
            context.getString(R.string.tracking_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.tracking_channel_desc)
        }
    )
}

private data class RepatchPlan(
    val targets: List<Pair<String, String>>,
    val installed: Map<String, InstalledBuild>
)

/**
 * Tracked apps to offer for a Morphe re-patch, as (installed package, display name), with the
 * installed builds the caller records once the offer is shown. Nothing is offered while Morphe
 * itself is not installed.
 */
private fun repatchPlan(
    context: Context,
    tracked: Set<String>,
    apps: Map<String, ArchiveApp>,
    changes: List<TrackedAppNotification>,
    checkBuild: Boolean
): RepatchPlan {
    fun packageOf(key: String) = apps[key]?.packageName ?: key
    val installed = tracked.mapNotNull { key ->
        installedBuild(context, packageOf(key))?.let { key to it }
    }.toMap()
    val plan = RepatchPlan(emptyList(), installed)
    if (installedBuild(context, RepatchActivity.MORPHE_PACKAGE) == null) return plan

    val previous = TrackingStore.loadBuilds(context, tracked)
    val changed = changes
        .filterNot { it.newlyAvailable }
        .map { trackingPackageKey(it.app.packageName) }
        .toSet()
    val found = repatchPackages(installed, previous, changed, checkBuild).map(::packageOf)
    // Nothing new means the notification already on screen still covers it.
    if (found.isEmpty()) return plan
    // A notification still on screen has not been tapped, so its apps are still owed. Keep them
    // in the next offer instead of letting a new package replace them. Once it is gone, they
    // were either handed to Morphe or dismissed and are not offered again.
    val waiting = if (repatchNotificationShowing(context)) {
        TrackingStore.loadRepatchOffers(context) - found.toSet()
    } else {
        emptySet()
    }
    val installedPackages = installed.keys.mapTo(mutableSetOf(), ::packageOf)
    val names = apps.values.associate { it.packageName to it.name }
    return plan.copy(
        targets = (found + waiting.filter { it in installedPackages }).distinct().sorted()
            .map { packageName -> packageName to (names[packageName] ?: packageName) }
    )
}

private fun repatchNotificationShowing(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return manager.activeNotifications.any { it.id == NOTIFICATION_ID_REPATCH }
}

private fun installedBuild(context: Context, packageName: String): InstalledBuild? = try {
    val info = context.packageManager.getPackageInfo(packageName, UpdateManager.packageFlags())
    InstalledBuild(PackageInfoCompat.getLongVersionCode(info), UpdateManager.signerHashes(info))
} catch (error: PackageManager.NameNotFoundException) {
    null
}

private fun showRepatchNotification(
    context: Context,
    targets: List<Pair<String, String>>
): Boolean {
    ensureNotificationChannel(context)
    val title = if (targets.size == 1) {
        context.getString(R.string.tracking_notif_repatch_single, targets.single().second)
    } else {
        context.resources.getQuantityString(R.plurals.tracking_apps_repatch, targets.size, targets.size)
    }
    val open = Intent(context, RepatchActivity::class.java)
        .putExtra(RepatchActivity.EXTRA_PACKAGES, targets.map { it.first }.toTypedArray())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val pending = PendingIntent.getActivity(
        context,
        12,
        open,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val text = context.getString(R.string.tracking_notif_repatch_text, targets.joinToString { it.second })
    val notification = NotificationCompat.Builder(context, CHANNEL_TRACKED_APPS)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(pending)
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .build()
    return runCatching {
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_REPATCH, notification)
    }.isSuccess
}
