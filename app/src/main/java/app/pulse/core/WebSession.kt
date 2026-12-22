package app.pulse.core

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import java.io.File

/**
 * Wipes the sign-in WebView's own copy of the Google session. The app keeps the one cookie string it needs,
 * encrypted, in [AuthStore]; whatever the WebView holds would survive Disconnect (the next Connect would walk
 * straight back into the old account) and sits on disk outside that encryption. [then] runs once the cookies
 * are gone. Main thread.
 */
fun clearWebSession(then: () -> Unit = {}) {
    runCatching {
        WebStorage.getInstance().deleteAllData()
        val jar = CookieManager.getInstance()
        jar.removeAllCookies { jar.flush(); then() }
    }.onFailure { then() }   // no usable WebView on this phone: nothing is stored either
}

/** Whether this install has ever opened a WebView, i.e. whether there can be anything to clear. */
fun hasWebViewData(context: Context): Boolean = File(context.applicationInfo.dataDir, "app_webview").exists()
