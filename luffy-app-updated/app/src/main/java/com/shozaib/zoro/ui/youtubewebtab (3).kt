package com.shozaib.zoro.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import kotlin.math.abs

private const val BRAVE_PACKAGE = "com.brave.browser"
private const val YT_MUSIC_URL = "https://music.youtube.com"
private const val MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 15; Nord 5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private val AD_HOST_BLOCKLIST = listOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "pagead2.googlesyndication.com",
    "youtube.com/api/stats/ads",
    "youtube.com/pagead/",
    "static.doubleclick.net",
    "adnxs.com",
    "taboola.com",
    "outbrain.com",
)

private val SMART_SKIP_JS = """
    (function(){
      if(window.__luffySkip){clearInterval(window.__luffySkip);}
      var wasAd=false;
      window.__luffySkip=setInterval(function(){
        document.querySelectorAll('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-overlay-close-button').forEach(function(b){b.click();});
        document.querySelectorAll('ytmusic-ad-slot-renderer,ytmusic-mealbar-promo-renderer,.ytp-ad-overlay-container').forEach(function(el){el.style.display='none';});
        var v=document.querySelector('video');
        if(!v) return;
        var isAd=!!document.querySelector('.ad-showing,ytmusic-player-bar[is-ad-playing]');
        if(isAd){
          wasAd=true;
          v.muted=true;
          v.playbackRate=16;
          if(isFinite(v.duration)&&v.duration>0){v.currentTime=v.duration;}
        }else if(wasAd){
          wasAd=false;
          v.muted=false;
          v.playbackRate=1;
          if(v.paused){v.play().catch(function(){});}
        }
      },250);
    })();
""".trimIndent()

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class ZoroWebView(context: Context) : WebView(context) {
    private var downX = 0f
    private var downY = 0f

    // Keep the page "visible" to the web engine so audio continues in the background.
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(View.VISIBLE)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (dx > dy && dx > 10f) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onInterceptTouchEvent(ev)
    }
}

object YtWebHolder {
    private var instance: ZoroWebView? = null
    var youTube = false
        private set
    private val homeUrl get() = if (youTube) "https://m.youtube.com" else YT_MUSIC_URL

    private var pendingId = ""
    private var pendingSeconds = 0.0

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("luffy_resume", Context.MODE_PRIVATE)

    fun restoreSite(context: Context): Boolean {
        youTube = prefs(context).getBoolean("youtube", youTube)
        return youTube
    }

    /** Last watched video at its last position, or the site's home page. */
    private fun startUrl(context: Context): String {
        restoreSite(context)
        val saved = prefs(context)
        val id = saved.getString("id", "").orEmpty()
        if (id.isEmpty()) return homeUrl
        pendingId = id
        pendingSeconds = saved.getFloat("seconds", 0f).toDouble()
        val list = saved.getString("list", "").orEmpty()
        val base = if (youTube) "https://m.youtube.com" else "https://music.youtube.com"
        val time = if (youTube) "&t=${pendingSeconds.toInt()}s" else ""
        return "$base/watch?v=$id$time" +
            if (list.isEmpty()) "" else "&list=$list"
    }

    private fun remember(json: String) {
        val context = instance?.context ?: return
        if (json == "null") return
        try {
            val a = org.json.JSONArray(json)
            val id = a.optString(5)
            if (id.isEmpty() || a.optBoolean(7)) return
            if (pendingId.isNotEmpty()) {
                if (id == pendingId) {
                    if (a.optDouble(2, 0.0) <= 0.0) return
                    seekTo(pendingSeconds)
                }
                pendingId = ""
                return
            }
            prefs(context).edit()
                .putBoolean("youtube", youTube)
                .putString("id", id)
                .putString("list", a.optString(6))
                .putFloat("seconds", a.optDouble(1, 0.0).toFloat())
                .apply()
        } catch (_: Exception) {
        }
    }

    fun switchSite() {
        youTube = !youTube
        pendingId = ""
        instance?.context?.let { prefs(it).edit().putBoolean("youtube", youTube).remove("id").apply() }
        instance?.loadUrl(homeUrl)
    }
    var onProgress: ((Int) -> Unit)? = null
    var onNavChanged: ((canBack: Boolean, canForward: Boolean) -> Unit)? = null

    private fun isBlocked(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.contains("googlevideo.com/videoplayback")) return false
        return AD_HOST_BLOCKLIST.any { lower.contains(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun obtain(context: Context, forceRecreate: Boolean = false): ZoroWebView {
        if (!forceRecreate) {
            instance?.let { existing ->
                (existing.parent as? ViewGroup)?.removeView(existing)
                existing.onResume()
                existing.resumeTimers()
                return existing
            }
        } else {
            instance?.apply {
                stopLoading()
                (parent as? ViewGroup)?.removeView(this)
                destroy()
            }
            instance = null
        }

        val wv = ZoroWebView(context).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            setBackgroundColor(android.graphics.Color.parseColor("#05070D"))
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false

            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(false)
                userAgentString = MOBILE_UA
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    onProgress?.invoke(newProgress)
                }

                private var fullView: View? = null
                private var fullCallback: CustomViewCallback? = null
                private var back: OnBackPressedCallback? = null

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    val activity = context.findActivity()
                    if (activity == null || view == null || fullView != null) {
                        callback?.onCustomViewHidden()
                        return
                    }
                    fullView = view
                    fullCallback = callback
                    view.setBackgroundColor(android.graphics.Color.BLACK)
                    view.keepScreenOn = true
                    (activity.window.decorView as ViewGroup).addView(
                        view,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    WindowCompat.getInsetsController(activity.window, view).apply {
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        hide(WindowInsetsCompat.Type.systemBars())
                    }
                    back = object : OnBackPressedCallback(true) {
                        override fun handleOnBackPressed() = onHideCustomView()
                    }.also { activity.onBackPressedDispatcher.addCallback(it) }
                }

                override fun onHideCustomView() {
                    val activity = context.findActivity() ?: return
                    val view = fullView ?: return
                    fullView = null
                    back?.remove()
                    back = null
                    (activity.window.decorView as ViewGroup).removeView(view)
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                    fullCallback?.onCustomViewHidden()
                    fullCallback = null
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val url = request?.url?.toString() ?: return null
                    if (isBlocked(url)) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val url = request?.url ?: return false
                    val scheme = url.scheme?.lowercase()
                    if (scheme == "http" || scheme == "https") return false
                    return try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        true
                    } catch (_: Exception) {
                        true
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    onNavChanged?.invoke(view?.canGoBack() == true, view?.canGoForward() == true)
                    view?.evaluateJavascript(SMART_SKIP_JS, null)
                    CookieManager.getInstance().flush()
                }
            }

            loadUrl(startUrl(context))
        }

        instance = wv
        return wv
    }

    fun refreshSurface() {
        instance?.post {
            val wv = instance ?: return@post
            wv.visibility = View.INVISIBLE
            wv.onResume()
            wv.resumeTimers()
            wv.postDelayed({
                wv.visibility = View.VISIBLE
                wv.requestLayout()
                wv.invalidate()
            }, 60L)
        }
    }

    fun seekBy(seconds: Int) {
        val js =
            "(function(){var m=document.querySelector('video,audio');if(m){var t=(m.currentTime||0)+($seconds);if(isFinite(m.duration))t=Math.max(0,Math.min(m.duration,t));else t=Math.max(0,t);m.currentTime=t;}})();"
        instance?.post { instance?.evaluateJavascript(js, null) }
    }

    private fun run(js: String) {
        instance?.post { instance?.evaluateJavascript(js, null) }
    }

    fun togglePlayPause() =
        run("(function(){var v=document.querySelector('video');if(v){if(v.paused){v.play();}else{v.pause();}}})();")

    fun play() = run("(function(){var v=document.querySelector('video');if(v){v.play();}})();")

    fun pause() = run("(function(){var v=document.querySelector('video');if(v){v.pause();}})();")

    fun seekTo(seconds: Double) =
        run("(function(){var v=document.querySelector('video');if(v){v.currentTime=$seconds;}})();")

    fun nextTrack() = skip("nextVideo", "Next", ".next-button")

    fun previousTrack() = skip("previousVideo", "Previous", ".previous-button")

    private fun skip(method: String, label: String, css: String) = run(
        "(function(){var p=document.getElementById('movie_player');" +
            "if(p&&p.$method){p.$method();return;}" +
            "var b=document.querySelector('$css,[aria-label*=$label]');if(b){b.click();}})();",
    )

    /** Returns a JSON array [paused, position, duration, title, artist], or "null". */
    fun readState(onResult: (String) -> Unit) {
        val js = """
            (function(){
              var v=document.querySelector('video');
              if(!v||!v.currentSrc) return null;
              var m=navigator.mediaSession&&navigator.mediaSession.metadata;
              var t=document.querySelector('ytmusic-player-bar .title');
              var a=document.querySelector('ytmusic-player-bar .byline');
              var p=document.getElementById('movie_player');
              var d=p&&p.getVideoData?p.getVideoData():null;
              var q=new URLSearchParams(location.search);
              return [v.paused,v.currentTime,v.duration,
                (m&&m.title)||(t&&t.textContent)||document.title,
                (m&&m.artist)||(a&&a.textContent)||'',
                (d&&d.video_id)||q.get('v')||'',
                q.get('list')||'',
                !!document.querySelector('.ad-showing')];
            })();
        """.trimIndent()
        instance?.post { instance?.evaluateJavascript(js) {
            remember(it)
            onResult(it)
        } }
    }

    fun release() {
        instance?.apply {
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        instance = null
    }
}

@Composable
fun YtWebScreen(pad: PaddingValues, isActive: Boolean) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var canBack by remember { mutableStateOf(false) }
    var canForward by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var viewKey by remember { mutableIntStateOf(0) }
    var youTube by remember { mutableStateOf(YtWebHolder.restoreSite(context)) }
    val webView = remember(viewKey) { YtWebHolder.obtain(context, forceRecreate = viewKey > 0) }

    LaunchedEffect(isActive) {
        if (isActive) {
            try {
                com.shozaib.zoro.playback.WebAudioService.start(context)
            } catch (_: Exception) {
            }
            YtWebHolder.refreshSurface()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            (webView.parent as? ViewGroup)?.removeView(webView)
        }
    }

    YtWebHolder.onProgress = { progress = it }
    YtWebHolder.onNavChanged = { b, f ->
        canBack = b
        canForward = f
    }

    BackHandler(enabled = isActive && canBack) {
        webView.goBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Zoro.Emerald.copy(alpha = 0.28f), Zoro.Black, Zoro.Black),
                ),
            )
            .padding(pad),
    ) {
        Surface(
            color = Zoro.Charcoal.copy(alpha = 0.94f),
            shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp),
            border = BorderStroke(1.dp, Zoro.AuraBorder),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Zoro.Crimson),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (youTube) "LUFFY · YOUTUBE" else "LUFFY · YT MUSIC",
                            style = MaterialTheme.typography.titleMedium,
                            color = Zoro.Text,
                        )
                        Text(
                            "MIDNIGHT SHIELD · AUTO-RESUME",
                            color = Zoro.Green,
                            fontSize = 9.5.sp,
                            letterSpacing = 1.2.sp,
                        )
                    }
                    Text(
                        if (youTube) "MUSIC ⇄" else "YOUTUBE ⇄",
                        color = Zoro.Text,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Zoro.Crimson.copy(alpha = 0.35f))
                            .clickable {
                                YtWebHolder.switchSite()
                                youTube = YtWebHolder.youTube
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    IconButton(onClick = { viewKey += 1 }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Refresh, "Reset Surface", tint = Zoro.Green)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Zoro.Crimson.copy(alpha = 0.22f))
                            .border(1.dp, Zoro.Crimson.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                    ) {
                        IconButton(onClick = { openBraveCustomTab(context) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.OpenInBrowser, "Brave", tint = Color(0xFFFF6B8B))
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Zoro.Black.copy(alpha = 0.72f))
                        .border(1.dp, Zoro.Line, RoundedCornerShape(14.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { if (webView.canGoBack()) webView.goBack() }, enabled = canBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            "Back",
                            tint = if (canBack) Zoro.Text else Zoro.Muted.copy(0.35f),
                        )
                    }
                    IconButton(onClick = { YtWebHolder.seekBy(-15) }) {
                        Icon(Icons.Filled.FastRewind, "-15s", tint = Zoro.Green)
                    }
                    IconButton(
                        onClick = {
                            YtWebHolder.togglePlayPause()
                            isPlaying = !isPlaying
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Zoro.Crimson, Zoro.Emerald))),
                    ) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            "Play/Pause",
                            tint = Zoro.Text,
                        )
                    }
                    IconButton(onClick = { YtWebHolder.seekBy(15) }) {
                        Icon(Icons.Filled.FastForward, "+15s", tint = Zoro.Green)
                    }
                    IconButton(onClick = { if (webView.canGoForward()) webView.goForward() }, enabled = canForward) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            "Forward",
                            tint = if (canForward) Zoro.Text else Zoro.Muted.copy(0.35f),
                        )
                    }
                }
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(2.dp),
                color = Zoro.Crimson,
                trackColor = Zoro.Line,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, Zoro.Line, RoundedCornerShape(18.dp))
                .background(Zoro.Black),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { webView },
                update = {
                    it.visibility = View.VISIBLE
                    it.onResume()
                    it.invalidate()
                    canBack = it.canGoBack()
                    canForward = it.canGoForward()
                },
            )
        }
    }
}

@Composable
fun PoweredByFooter(modifier: Modifier = Modifier) {
    Text(
        text = "Powered by Shozaib Ghausi",
        color = Zoro.Muted,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        modifier = modifier.padding(vertical = 8.dp),
    )
}

fun openBraveCustomTab(context: Context) {
    val uri = Uri.parse(YT_MUSIC_URL)
    val colorParams = CustomTabColorSchemeParams.Builder()
        .setToolbarColor(android.graphics.Color.parseColor("#05070D"))
        .setNavigationBarColor(android.graphics.Color.parseColor("#05070D"))
        .build()

    val customTabsIntent = CustomTabsIntent.Builder()
        .setDefaultColorSchemeParams(colorParams)
        .setShowTitle(true)
        .setUrlBarHidingEnabled(true)
        .build()

    customTabsIntent.intent.setPackage(BRAVE_PACKAGE)
    try {
        customTabsIntent.launchUrl(context, uri)
    } catch (_: Exception) {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }
}
