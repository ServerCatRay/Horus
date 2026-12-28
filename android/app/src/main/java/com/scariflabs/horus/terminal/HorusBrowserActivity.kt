package com.scariflabs.horus.terminal

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Process
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.net.http.SslError

/**
 * Browser surface owned by HORUS. Agent debugging is an explicit, per-session opt-in and
 * is disabled again when this activity is destroyed.
 */
class HorusBrowserActivity : Activity() {
  private var webView: WebView? = null
  private lateinit var address: EditText
  private lateinit var progress: ProgressBar
  private lateinit var agentControl: CheckBox

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.statusBarColor = Color.rgb(18, 18, 18)
    window.navigationBarColor = Color.rgb(18, 18, 18)

    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(Color.rgb(18, 18, 18))
    }
    val toolbar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(8), dp(8), dp(8), dp(4))
      gravity = android.view.Gravity.CENTER_VERTICAL
    }
    fun button(label: String, action: () -> Unit) = Button(this).apply {
      text = label
      isAllCaps = false
      setOnClickListener { action() }
    }

    toolbar.addView(button("‹") { if (webView?.canGoBack() == true) webView?.goBack() })
    toolbar.addView(button("›") { if (webView?.canGoForward() == true) webView?.goForward() })
    toolbar.addView(button("↻") { webView?.reload() })
    address = EditText(this).apply {
      singleLine = true
      setTextColor(Color.WHITE)
      setHintTextColor(Color.LTGRAY)
      hint = "https://"
      inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
      imeOptions = EditorInfo.IME_ACTION_GO
      setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_GO) {
          loadAddress(text?.toString().orEmpty())
          true
        } else false
      }
    }
    toolbar.addView(address, LinearLayout.LayoutParams(0, dp(48), 1f))
    toolbar.addView(button("Ir") { loadAddress(address.text?.toString().orEmpty()) })
    root.addView(toolbar)

    agentControl = CheckBox(this).apply {
      text = "Permitir control del navegador por agentes (solo esta sesión)"
      setTextColor(Color.WHITE)
      setPadding(dp(12), 0, dp(12), dp(4))
      isChecked = false
      setOnCheckedChangeListener { _, enabled ->
        setAgentControlEnabled(enabled)
        Toast.makeText(
          this@HorusBrowserActivity,
          if (enabled) "Control del agente habilitado para esta sesión" else "Control del agente deshabilitado",
          Toast.LENGTH_SHORT,
        ).show()
      }
    }
    root.addView(agentControl)

    progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
      max = 100
      visibility = View.GONE
    }
    root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))

    val browser = WebView(this).apply {
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      settings.javaScriptCanOpenWindowsAutomatically = false
      settings.setSupportMultipleWindows(false)
      settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
      webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
          val uri = request.url
          return uri.scheme !in setOf("http", "https")
        }

        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
          address.setText(url)
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
          handler.cancel()
          Toast.makeText(this@HorusBrowserActivity, "Conexión TLS no válida: navegación cancelada", Toast.LENGTH_LONG).show()
        }

        override fun onSafeBrowsingHit(
          view: WebView,
          request: WebResourceRequest,
          threatType: Int,
          callback: SafeBrowsingResponse,
        ) {
          callback.backToSafety(true)
        }
      }
      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
          progress.progress = newProgress
          progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
        }
      }
    }
    webView = browser
    root.addView(browser, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    root.addView(TextView(this).apply {
      text = "HORUS · Navegador"
      setTextColor(Color.LTGRAY)
      setPadding(dp(12), dp(5), dp(12), dp(5))
    })
    setContentView(root)

    val initial = intent.getStringExtra(EXTRA_INITIAL_URL).orEmpty()
    if (initial.isNotBlank()) loadAddress(initial)
  }

  private fun loadAddress(raw: String) {
    val value = raw.trim()
    val candidate = if (value.startsWith("https://", true) || value.startsWith("http://", true)) value else "https://$value"
    val uri = runCatching { android.net.Uri.parse(candidate) }.getOrNull()
    if (uri == null || uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) {
      Toast.makeText(this, "Introduce una dirección HTTP o HTTPS válida", Toast.LENGTH_SHORT).show()
      return
    }
    address.setText(uri.toString())
    webView?.loadUrl(uri.toString())
  }

  private fun setAgentControlEnabled(enabled: Boolean) {
    WebView.setWebContentsDebuggingEnabled(enabled)
    val socketName = "webview_devtools_remote_${Process.myPid()}"
    val paths = DistroStorePaths(java.io.File(filesDir, TerminalRuntimeContract.STORAGE_ROOT_DIR_NAME))
    val homes = buildSet {
      addAll(paths.userHomes())
      DistroStorePaths.HARNESS_HOME_KEYS.forEach { harness ->
        add(paths.harnessHome(harness))
        RootfsCatalog.entries.forEach { distro -> add(paths.harnessHomeFor(distro.distro, harness)) }
      }
    }
    homes.forEach { home ->
      val marker = java.io.File(java.io.File(home, ".horus"), "browser-devtools.txt")
      if (enabled) {
        runCatching {
          marker.parentFile?.mkdirs()
          marker.writeText(socketName, Charsets.US_ASCII)
        }
      } else {
        runCatching { marker.delete() }
      }
    }
  }

  override fun onBackPressed() {
    val browser = webView
    if (browser?.canGoBack() == true) browser.goBack() else super.onBackPressed()
  }

  override fun onDestroy() {
    setAgentControlEnabled(false)
    webView?.apply {
      stopLoading()
      loadUrl("about:blank")
      clearHistory()
      (parent as? ViewGroup)?.removeView(this)
      destroy()
    }
    webView = null
    super.onDestroy()
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  companion object {
    const val EXTRA_INITIAL_URL = "com.scariflabs.horus.browser.INITIAL_URL"
  }
}
