package dev.rushi.apkdownloadhelper

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle

/**
 * Hands a re-patch request to Morphe Manager's batch trigger.
 *
 * It starts Morphe for a result on purpose. Morphe only learns who is asking from
 * `getCallingPackage()`, which Android fills in for that call alone, and only then offers
 * "Always allow this app" in its confirmation dialog. A plain `startActivity` would show up
 * there as an unknown app every time. Morphe still asks before it opens the queue and the
 * run starts only when the user taps Start, so this never patches anything by itself.
 *
 * It also needs "Allow external triggers" switched on in Morphe's Patcher settings.
 */
class RepatchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity already sent its request.
        if (savedInstanceState != null) return
        forward(intent)
    }

    /**
     * A tap while this activity waits for Morphe brings its task forward instead of creating it
     * again, so the newest packages arrive here rather than in `onCreate`.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        forward(intent)
    }

    private fun forward(intent: Intent) {
        val packages = intent.getStringArrayExtra(EXTRA_PACKAGES)
        if (packages.isNullOrEmpty()) {
            finish()
            return
        }
        val request = Intent(ACTION_BATCH_PATCH)
            .setPackage(MORPHE_PACKAGE)
            .putExtra(EXTRA_BATCH_PACKAGES, packages)
        try {
            startActivityForResult(request, 0)
        } catch (error: ActivityNotFoundException) {
            finish()
        }
    }

    // Only closes this transparent activity once Morphe answers or declines.
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        finish()
    }

    companion object {
        const val MORPHE_PACKAGE = "app.morphe.manager"
        const val EXTRA_PACKAGES = "dev.rushi.apkdownloadhelper.REPATCH_PACKAGES"
        private const val ACTION_BATCH_PATCH = "app.morphe.manager.action.BATCH_PATCH"
        private const val EXTRA_BATCH_PACKAGES = "packages"
    }
}
