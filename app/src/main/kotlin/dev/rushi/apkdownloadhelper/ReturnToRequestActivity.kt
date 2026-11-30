package dev.rushi.apkdownloadhelper

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle

/**
 * Handles a download notification tap. Android 12 and later block a broadcast
 * receiver from starting an activity on the user's behalf, so this transparent
 * activity does the routing instead: it brings the live helper task forward, or
 * opens the caller app (or this app) when that task is gone.
 */
class ReturnToRequestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val taskId = intent.getIntExtra(EXTRA_TASK_ID, -1)
        val activityManager = getSystemService(ACTIVITY_SERVICE) as? ActivityManager
        if (taskId != -1 && activityManager != null &&
            DownloadJobManager.liveHelperTaskId == taskId
        ) {
            val moved = runCatching {
                @Suppress("DEPRECATION")
                activityManager.moveTaskToFront(taskId, ActivityManager.MOVE_TASK_WITH_HOME)
                true
            }.getOrDefault(false)
            if (moved) {
                finish()
                return
            }
        }

        // The helper task is gone: open Morphe itself, then this app as a fallback.
        val callerPackage = intent.getStringExtra(EXTRA_CALLER_PACKAGE)
        val fallback = (callerPackage
            ?.takeIf { it.isNotBlank() }
            ?.let { packageManager.getLaunchIntentForPackage(it) }
            ?: packageManager.getLaunchIntentForPackage(packageName))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (fallback != null) {
            runCatching { startActivity(fallback) }
        }
        finish()
    }

    companion object {
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_CALLER_PACKAGE = "caller_package"
    }
}
