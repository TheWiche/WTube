package com.wtube.app

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/**
 * A television or TV box: watched from the sofa and driven with a remote. Many cheap boxes do not
 * say they are one, but they have no touch screen either.
 */
fun Context.isTelevision(): Boolean {
    val mode = getSystemService(UiModeManager::class.java)?.currentModeType
    return mode == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) &&
        !packageManager.hasSystemFeature(PackageManager.FEATURE_PC)
}
