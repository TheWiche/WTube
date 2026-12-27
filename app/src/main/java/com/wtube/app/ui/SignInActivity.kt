package com.wtube.app.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.wtube.app.WTubeApp
import com.wtube.app.account.WebData
import com.wtube.app.data.account.Cookies
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONTokener

/**
 * Google's own sign-in page in a web view. Once it lands on YouTube signed in, the app keeps the
 * session cookies and wipes the web view, which never gets to see the password itself.
 */
class SignInActivity : ComponentActivity() {
    private lateinit var web: WebView
    /** On a television the page is used with a pointer the remote moves. */
    private var pointer: RemotePointer? = null
    private var captured = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        val cookies = CookieManager.getInstance()
        cookies.setAcceptThirdPartyCookies(web, true)
        web.webViewClient = Pages()
        if ((application as WTubeApp).settings.tvMode) pointer = RemotePointer(web)
        // If the app dies while signing in, the next start empties the web view.
        WebData.markInUse(this)
        // Start clean, so that signing in again can use another account.
        cookies.removeAllCookies { web.loadUrl(SIGN_IN) }

        setContent {
            WTubeTheme {
                BackHandler { if (web.canGoBack()) web.goBack() else finish() }
                Column(
                    Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().imePadding()
                ) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Close,
                            "Cerrar",
                            Modifier.clip(CircleShape).clickable { finish() }.padding(12.dp),
                            tint = Ink
                        )
                        Text("Iniciar sesión", style = MaterialTheme.typography.titleMedium, color = Ink)
                    }
                    Text(
                        "Entras con Google. WTube no guarda tu contraseña, solo la sesión, cifrada " +
                            "en este dispositivo. YouTube no permite esto oficialmente: usa mejor una cuenta secundaria." +
                            if (pointer == null) ""
                            else " Mueve el puntero con las flechas y pulsa OK; Atrás para salir.",
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    // Without the clip, a web view can paint over what is above it.
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        AndroidView({ web }, Modifier.fillMaxSize())
                        pointer?.let { remote ->
                            Canvas(Modifier.fillMaxSize()) {
                                val at = remote.position(size.width, size.height)
                                drawCircle(Color.White, 11.dp.toPx(), at)
                                drawCircle(Color.Black, 11.dp.toPx(), at, style = Stroke(2.dp.toPx()))
                                drawCircle(Signal, 5.dp.toPx(), at)
                            }
                        }
                    }
                }
            }
        }
    }

    // Lint takes the platform's own method for a private one of AndroidX.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        pointer?.handle(event) == true || super.dispatchKeyEvent(event)

    override fun onDestroy() {
        // The web view keeps nothing: the app's encrypted copy is the only one.
        web.clearCache(true)
        web.destroy()
        WebData.clearForGood(applicationContext)
        super.onDestroy()
    }

    /** Once on YouTube and signed in, takes the session from the web view. */
    private fun capture(attempt: Int = 0) {
        if (captured || isDestroyed || web.url?.let { Uri.parse(it).host } !in YOUTUBE_PAGES) return
        val header = CookieManager.getInstance().getCookie("https://www.youtube.com") ?: return
        if (!Cookies.parse(header).signedIn) return
        web.evaluateJavascript(READ_CHANNEL_ID) { json ->
            val dataSyncId = runCatching { JSONTokener(json).nextValue() as? String }.getOrNull()?.ifEmpty { null }
            // The page may still be setting itself up: the channel's id is worth a short wait.
            if (dataSyncId == null && attempt < CHANNEL_ID_ATTEMPTS) {
                web.postDelayed({ capture(attempt + 1) }, 500)
            } else {
                keep(header, dataSyncId)
            }
        }
    }

    private fun keep(header: String, dataSyncId: String?) {
        if (captured) return
        captured = true
        // The app has what it needs: the web view keeps nothing from here on.
        web.stopLoading()
        web.loadUrl("about:blank")
        WebData.clear()
        lifecycleScope.launch {
            val message = try {
                (application as WTubeApp).accounts.signIn(header, dataSyncId)
                "Sesión iniciada"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("WTubeAccount", "Cannot keep the session", e)
                "No se pudo guardar la sesión en este dispositivo"
            }
            Toast.makeText(this@SignInActivity, message, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private inner class Pages : WebViewClient() {
        /** Only Google's and YouTube's own pages load here. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            // Frames inside those pages, such as a captcha, are left alone.
            if (!request.isForMainFrame || allowed(request.url)) return false
            Toast.makeText(this@SignInActivity, "Esa página no se puede abrir aquí", Toast.LENGTH_SHORT).show()
            return true
        }

        override fun onPageFinished(view: WebView, url: String) = capture()

        private fun allowed(url: Uri): Boolean =
            url.scheme == "https" && GOOGLE_HOSTS.matches(url.host.orEmpty())
    }

    private companion object {
        val GOOGLE_HOSTS = Regex("""(.+\.)?(google|youtube)\.(com|[a-z]{2}|com?\.[a-z]{2})""")
        val YOUTUBE_PAGES = setOf("www.youtube.com", "m.youtube.com", "youtube.com")
        const val CHANNEL_ID_ATTEMPTS = 8
        const val READ_CHANNEL_ID =
            "(function(){try{return ytcfg.get('DATASYNC_ID')||''}catch(e){return ''}})()"
        /** Where Google sends the web view once it is signed in. */
        private const val ON_YOUTUBE =
            "https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3D%252F"
        const val SIGN_IN =
            "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&hl=es&continue=$ON_YOUTUBE"
    }
}
