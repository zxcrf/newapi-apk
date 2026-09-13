package com.newapi.admin.ui.login

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import com.newapi.admin.ui.requestHighestRefreshRate

/**
 * Hosts the GitHub authorisation page in a WebView and intercepts the redirect back to the site's
 * `/oauth/github?code=…&state=…` route. The code/state are returned to [LoginScreen], which then calls
 * `GET /api/oauth/github` with the app's own HTTP client so the refresh cookie lands in our cookie jar.
 */
class OAuthWebActivity : ComponentActivity() {
    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()
        val authorizeUrl = intent.getStringExtra(EXTRA_URL) ?: run { finish(); return }
        val siteHost = intent.getStringExtra(EXTRA_SITE_HOST).orEmpty()
        val expectedState = intent.getStringExtra(EXTRA_STATE).orEmpty()
        var finished = false

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return handle(request.url)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = handle(Uri.parse(url))

                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    progress.visibility = android.view.View.VISIBLE
                    // Redirects that follow GitHub's POST are not always routed through shouldOverrideUrlLoading,
                    // so check again here and abort the page load before the site's web UI can take over the flow.
                    if (handle(Uri.parse(url))) view.stopLoading()
                }

                override fun onPageFinished(view: WebView, url: String) {
                    progress.visibility = android.view.View.GONE
                }

                private fun handle(uri: Uri): Boolean {
                    if (finished) return true
                    val state = runCatching { uri.getQueryParameter("state") }.getOrNull()
                    val hasResult = runCatching { uri.getQueryParameter("code") != null || uri.getQueryParameter("error") != null }.getOrDefault(false)
                    // Match on the state we minted (works even when the OAuth app's callback host differs from the
                    // address typed into the app); fall back to host + /oauth/ path for older setups.
                    val stateMatches = expectedState.isNotEmpty() && state == expectedState && hasResult
                    val hostMatches = uri.host.equals(siteHost, ignoreCase = true) && uri.path.orEmpty().startsWith("/oauth/")
                    if (!stateMatches && !hostMatches) return false
                    finished = true
                    val result = Intent()
                        .putExtra(RESULT_CODE, uri.getQueryParameter("code"))
                        .putExtra(RESULT_STATE, uri.getQueryParameter("state"))
                        .putExtra(RESULT_ERROR, uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error"))
                    setResult(Activity.RESULT_OK, result)
                    finish()
                    return true
                }
            }
        }
        root.addView(progress)
        root.addView(webView)
        setContentView(root)
        CookieManager.getInstance().setAcceptCookie(true)
        webView.loadUrl(authorizeUrl)
    }

    override fun onDestroy() {
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_SITE_HOST = "site_host"
        const val EXTRA_STATE = "state"
        const val RESULT_CODE = "code"
        const val RESULT_STATE = "state"
        const val RESULT_ERROR = "error"

        fun intent(context: Context, authorizeUrl: String, siteHost: String, state: String): Intent =
            Intent(context, OAuthWebActivity::class.java)
                .putExtra(EXTRA_URL, authorizeUrl)
                .putExtra(EXTRA_SITE_HOST, siteHost)
                .putExtra(EXTRA_STATE, state)
    }
}
