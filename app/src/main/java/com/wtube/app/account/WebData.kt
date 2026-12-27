package com.wtube.app.account

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import java.io.File

/**
 * What the sign-in web view stores. It is a whole Google session, so it is emptied as soon as the
 * app has what it needs, when signing out, and at the next start if neither could happen.
 */
object WebData {
    private fun marker(context: Context) = File(context.noBackupFilesDir, "web-data-in-use")

    fun markInUse(context: Context) {
        runCatching { marker(context).createNewFile() }
    }

    /** Empties it, then runs [done] once the cookies are really gone. */
    fun clear(done: () -> Unit = {}) {
        // There may be no usable WebView, for instance while it is being updated.
        runCatching {
            WebStorage.getInstance().deleteAllData()
            val cookies = CookieManager.getInstance()
            cookies.removeAllCookies {
                cookies.flush()
                done()
            }
        }.onFailure { Log.w("WTubeAccount", "Cannot empty the web view", it) }
    }

    fun clearForGood(context: Context) = clear { marker(context).delete() }

    fun clearLeftOvers(context: Context) {
        if (marker(context).exists()) clearForGood(context)
    }
}
