package com.wonderstudios.wondershield

import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.net.URLEncoder
import java.util.Locale

class BrowserActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var address: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DomainPolicy.load(this)
        window.statusBarColor = Color.rgb(7, 17, 31)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12, 8, 12, 8); setBackgroundColor(Color.rgb(7, 17, 31)) }
        root.addView(TextView(this).apply { text = "WONDER SHIELD BROWSER"; textSize = 14f; setTextColor(Color.rgb(57, 217, 255)); setPadding(4, 8, 4, 12) })
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        address = EditText(this).apply {
            hint = "Search or enter a website"; setSingleLine(true); imeOptions = EditorInfo.IME_ACTION_GO
            setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY); setBackgroundColor(Color.rgb(16, 30, 48))
            layoutParams = LinearLayout.LayoutParams(0, 52, 1f)
            setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_GO) { navigate(); true } else false }
        }
        bar.addView(address)
        bar.addView(Button(this).apply { text = "Go"; setOnClickListener { navigate() } })
        web = WebView(this)
        web.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false; allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false)
            if (android.os.Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = intercept(request.url)
            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String) = intercept(Uri.parse(url))

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val host = request.url.host.orEmpty()
                if (DomainPolicy.isAdBlockingEnabled(this@BrowserActivity) && DomainPolicy.isAdHost(host)) {
                    BlockStats.recordAd(this@BrowserActivity, host)
                    return WebResourceResponse("text/plain", "UTF-8", null)
                }
                if (DomainPolicy.isBlocked(host)) {
                    BlockStats.recordSite(this@BrowserActivity, host)
                    return WebResourceResponse("text/plain", "UTF-8", null)
                }
                return super.shouldInterceptRequest(view, request)
            }
        }
        root.addView(bar)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl("https://www.google.com/search?safe=active")
    }

    private fun navigate() {
        val raw = address.text.toString().trim()
        if (raw.isBlank()) return
        val target = if (raw.contains(' ') || (!raw.contains('.') && !raw.startsWith("http"))) {
            "https://www.google.com/search?safe=active&q=" + URLEncoder.encode(raw, "UTF-8")
        } else if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        val uri = Uri.parse(target)
        if (DomainPolicy.isBlocked(uri.host.orEmpty())) showBlocked() else { address.setText(target); web.loadUrl(target) }
    }

    private fun intercept(uri: Uri): Boolean {
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        if (DomainPolicy.isAdBlockingEnabled(this@BrowserActivity) && DomainPolicy.isAdHost(host)) {
            BlockStats.recordAd(this, host)
            showBlocked()
            return true
        }
        if (DomainPolicy.isBlocked(host)) {
            BlockStats.recordSite(this, host)
            showBlocked()
            return true
        }
        return false
    }

    private fun showBlocked() {
        web.loadDataWithBaseURL(null,
            "<html><meta name='viewport' content='width=device-width,initial-scale=1'><body style='background:#07111f;color:white;font-family:sans-serif;text-align:center;padding:48px 20px'><h1 style='color:#39d9ff'>Wonder Shield</h1><h2>Website blocked</h2><p>This domain is on your local block list.</p></body></html>",
            "text/html", "UTF-8", null)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() { if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed() }
    override fun onDestroy() { if (::web.isInitialized) web.destroy(); super.onDestroy() }
}
