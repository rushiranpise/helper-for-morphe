package dev.rushi.apkdownloadhelper.ui.model

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration

/** [formFactorOfFeatures] for the device this code runs on. */
internal fun runningDeviceFormFactor(context: Context): FormFactor {
    val features = runCatching {
        context.packageManager.systemAvailableFeatures.mapNotNull { it.name }.toSet()
    }.getOrDefault(emptySet())
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val television = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    return formFactorOfFeatures(features, television)
}
