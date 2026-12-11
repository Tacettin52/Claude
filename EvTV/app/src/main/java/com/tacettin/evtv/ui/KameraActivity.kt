package com.tacettin.evtv.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Kameranin resmi sayfasini uygulama icinde tam ekran acar. */
class KameraActivity : ComponentActivity() {

    companion object {
        const val URL = "url"
        const val AD = "ad"
    }

    private lateinit var web: WebView
    private lateinit var kok: FrameLayout
    private var tamEkranGorunum: View? = null
    private var tamEkranGeriCagri: WebChromeClient.CustomViewCallback? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val url = intent.getStringExtra(URL) ?: run { finish(); return }
        kok = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        val yukleniyor = ProgressBar(this)
        val baslik = TextView(this).apply {
            text = intent.getStringExtra(AD).orEmpty()
            setTextColor(Color.WHITE); textSize = 18f
            setBackgroundColor(0xAA000000.toInt()); setPadding(24, 12, 24, 12)
        }

        web = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = false
                override fun onPageFinished(view: WebView, url: String) {
                    yukleniyor.visibility = View.GONE
                    baslik.postDelayed({ baslik.visibility = View.GONE }, 4000)
                }
            }
            webChromeClient = object : WebChromeClient() {
                // Sayfadaki oynaticinin tam ekran dugmesi
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    tamEkranGorunum = view; tamEkranGeriCagri = callback
                    kok.addView(view, FrameLayout.LayoutParams(-1, -1))
                    web.visibility = View.GONE
                }
                override fun onHideCustomView() { tamEkrandanCik() }
            }
        }

        kok.addView(web, FrameLayout.LayoutParams(-1, -1))
        kok.addView(yukleniyor, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        kok.addView(baslik, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(32, 32, 0, 0) })
        setContentView(kok)
        web.loadUrl(url)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    tamEkranGorunum != null -> tamEkrandanCik()
                    web.canGoBack() -> web.goBack()
                    else -> finish()
                }
            }
        })
    }

    private fun tamEkrandanCik() {
        tamEkranGorunum?.let { kok.removeView(it) }
        tamEkranGorunum = null
        tamEkranGeriCagri?.onCustomViewHidden()
        tamEkranGeriCagri = null
        web.visibility = View.VISIBLE
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // TV kumandasinda sayfayi asagi/yukari kaydirmak icin
        if (keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN) { web.pageDown(false); return true }
        if (keyCode == KeyEvent.KEYCODE_CHANNEL_UP) { web.pageUp(false); return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() { super.onPause(); web.onPause() }
    override fun onResume() { super.onResume(); web.onResume() }

    override fun onDestroy() {
        if (::web.isInitialized) { web.stopLoading(); web.destroy() }
        super.onDestroy()
    }
}
