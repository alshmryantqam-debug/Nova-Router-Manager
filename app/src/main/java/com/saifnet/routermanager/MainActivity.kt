package com.saifnet.routermanager

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.saifnet.routermanager.bridge.MikroTikBridge

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var bridge: MikroTikBridge
    private var pendingSharedText: String? = null
    private var pageReady = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#06070B")
        window.navigationBarColor = Color.parseColor("#06070B")

        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            pendingSharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#06070B"))
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                allowFileAccessFromFileURLs = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = false
                displayZoomControls = false
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase()
                    if (scheme == "http" || scheme == "https") {
                        bridge.openExternal(uri.toString())
                        return true
                    }
                    return false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    pageReady = true
                    pendingSharedText?.let { txt ->
                        bridge.deliverSharedText(txt)
                        pendingSharedText = null
                    }
                }
            }
            webChromeClient = WebChromeClient()
        }

        bridge = MikroTikBridge(this, webView)
        webView.addJavascriptInterface(bridge, "Android")
        setContentView(webView)

        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val backScript = """
                    (function () {
                        const safely = (fn) => { try { return fn() === true; } catch (_) { return false; } };
                        if (safely(() => window.NovaHotspotPro && window.NovaHotspotPro.handleBack && window.NovaHotspotPro.handleBack())) return true;
                        if (safely(() => window.NovaPppoePro && window.NovaPppoePro.handleBack && window.NovaPppoePro.handleBack())) return true;
                        if (window.NovaHotspotPro && document.getElementById('nhs-root')) {
                            try { window.NovaHotspotPro.close(); return true; } catch (_) {}
                        }
                        if (window.NovaNetworkDoctor && document.querySelector('.ndoc-app')) {
                            try { window.NovaNetworkDoctor.close(); return true; } catch (_) {}
                        }
                        if (safely(() => window.NovaL2Sentinel && window.NovaL2Sentinel.handleBack && window.NovaL2Sentinel.handleBack())) return true;
                        return safely(() => window.__back && window.__back());
                    })()
                """.trimIndent()
                webView.evaluateJavascript(backScript) { result ->
                    if (result != "true" && !isFinishing) finish()
                }
            }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val txt = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            if (pageReady) bridge.deliverSharedText(txt)
            else pendingSharedText = txt
        }
    }

    override fun onDestroy() {
        bridge.destroy()
        webView.destroy()
        super.onDestroy()
    }
}
