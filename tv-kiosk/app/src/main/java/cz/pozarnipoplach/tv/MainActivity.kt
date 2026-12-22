package cz.pozarnipoplach.tv

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var offlineBanner: TextView

    /** Holds the custom view shown during HTML5 fullscreen (e.g. video). */
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    /** The URL loaded by this kiosk — defined in res/values/strings.xml. */
    private val kioskUrl: String by lazy { getString(R.string.kiosk_url) }

    /** Delay (ms) before retrying after a network/load error. */
    private val retryDelayMs: Long by lazy {
        getString(R.string.retry_delay_ms).toLongOrNull() ?: 5_000L
    }

    private var hasLoadError = false
    private val retryRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            loadKiosk()
        }
    }

    private var connectivityManager: ConnectivityManager? = null
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread {
                // The banner stays visible until a page loads, also during a retry
                if (offlineBanner.visibility == View.VISIBLE && !isFinishing && !isDestroyed) {
                    loadKiosk()
                }
            }
        }
    }

    /** The TV woke up from standby, possibly on its home screen. */
    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            KioskWatchdog.check(context)
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ──────────────────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Keep the screen on permanently — no sleep / screensaver
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        // 2. True fullscreen: let the app draw edge-to-edge
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemUi()

        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webview)
        fullscreenContainer = findViewById(R.id.fullscreen_container)
        offlineBanner = findViewById(R.id.offline_banner)

        setupWebView()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webChromeClientInstance.onHideCustomView()
                    return
                }
                if (webView.canGoBack()) {
                    webView.goBack()
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })

        connectivityManager = getSystemService(ConnectivityManager::class.java)
        connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        registerReceiver(screenOnReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))

        // Restore URL after rotation/config change; otherwise load fresh
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            loadKiosk()
        }
    }

    /**
     * Start a fresh load of the kiosk page. The error flag is cleared here, not
     * by comparing URLs in onPageStarted: WebView reports the URL normalized
     * (with a trailing slash), so it never equals [kioskUrl].
     */
    private fun loadKiosk() {
        webView.removeCallbacks(retryRunnable)
        hasLoadError = false
        webView.loadUrl(kioskUrl)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onStart() {
        super.onStart()
        KioskWatchdog.activityVisible = true
    }

    override fun onStop() {
        KioskWatchdog.activityVisible = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        KioskWatchdog.enable(this)
        // Re-hide system UI in case the user triggered it transiently
        hideSystemUi()
    }

    override fun onPause() {
        webView.onPause()
        if (isFinishing) KioskWatchdog.disable(this) // left with Back
        super.onPause()
    }

    /** Home was pressed. Not called when the TV goes to standby. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        KioskWatchdog.disable(this)
    }

    override fun onDestroy() {
        unregisterReceiver(screenOnReceiver)
        connectivityManager?.unregisterNetworkCallback(networkCallback)
        webView.removeCallbacks(retryRunnable)
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    // ──────────────────────────────────────────────────────────────────────────
    // System UI / Fullscreen helpers
    // ──────────────────────────────────────────────────────────────────────────

    private fun hideSystemUi() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        // Allow transient show on swipe (user can still access TV home)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    /** Re-apply immersive mode when the window regains focus. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    // ──────────────────────────────────────────────────────────────────────────
    // D-pad / remote key handling
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Handled here and not in onKeyDown, because the focused WebView consumes
     * Refresh and F5 before onKeyDown is called.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_REFRESH, KeyEvent.KEYCODE_F5, KeyEvent.KEYCODE_MENU -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    loadKiosk()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ──────────────────────────────────────────────────────────────────────────
    // WebView configuration
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#09151a"))
        webView.settings.apply {
            // JavaScript & storage (all required by the kiosk page)
            javaScriptEnabled = true
            domStorageEnabled = true

            // Media autoplay without user gesture
            mediaPlaybackRequiresUserGesture = false

            // Allow mixed HTTP/HTTPS content (some pages load HTTP sub-resources)
            @Suppress("DEPRECATION")
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

            // Viewport / zoom — disable zoom controls (TV has no pinch)
            loadWithOverviewMode = true
            useWideViewPort      = true
            setSupportZoom(false)
            builtInZoomControls  = false
            displayZoomControls  = false

            // Remove "Mobile" from the UA so the site serves its desktop/TV layout
            userAgentString = userAgentString.replace("Mobile", "")

            // Cache: use cache when available, fall back to network
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        // Accept cookies (including third-party, for tracking/session continuity)
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.webViewClient = kioskWebViewClient
        webView.webChromeClient = webChromeClientInstance
    }

    // ──────────────────────────────────────────────────────────────────────────
    // WebViewClient — navigation & error recovery
    // ──────────────────────────────────────────────────────────────────────────

    private val kioskWebViewClient = object : WebViewClient() {

        /** Keep all navigation inside the WebView (no browser launches). */
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean = false

        override fun onPageFinished(view: WebView, url: String?) {
            if (!hasLoadError && url != "about:blank") {
                offlineBanner.visibility = View.GONE
            }
        }

        /**
         * On a main-frame load error (network down, server unreachable, etc.)
         * show an offline banner and retry after [retryDelayMs].
         */
        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (request.isForMainFrame) {
                hasLoadError = true
                offlineBanner.visibility = View.VISIBLE
                view.loadUrl("about:blank")
                view.removeCallbacks(retryRunnable)
                view.postDelayed(retryRunnable, retryDelayMs)
            }
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail
        ): Boolean {
            view.removeCallbacks(retryRunnable)
            view.destroy()
            recreate()
            return true
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // WebChromeClient — HTML5 fullscreen video support
    // ──────────────────────────────────────────────────────────────────────────

    private val webChromeClientInstance = object : WebChromeClient() {

        /**
         * Called when a page element (usually a <video>) requests fullscreen.
         * We move it into [fullscreenContainer] which covers the entire window.
         */
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customView != null) {
                // Dismiss any previous custom view before showing a new one
                onHideCustomView()
            }
            customView = view
            customViewCallback = callback

            fullscreenContainer.addView(view)
            fullscreenContainer.visibility = View.VISIBLE
            webView.visibility = View.INVISIBLE
        }

        /** Called when the page exits fullscreen. Restore the normal WebView. */
        override fun onHideCustomView() {
            fullscreenContainer.visibility = View.GONE
            fullscreenContainer.removeAllViews()
            webView.visibility = View.VISIBLE

            customViewCallback?.onCustomViewHidden()
            customView = null
            customViewCallback = null
        }
    }
}
