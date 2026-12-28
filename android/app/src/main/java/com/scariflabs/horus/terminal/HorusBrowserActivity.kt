package com.scariflabs.horus.terminal

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * HORUS browser surface plus a workspace command watcher for agent integration.
 * CDP is exposed only after an explicit per-session opt-in by the user.
 */
class HorusBrowserActivity : Activity() {
  private var webView: WebView? = null
  private lateinit var address: EditText
  private lateinit var progress: ProgressBar
  private lateinit var agentControl: CheckBox
  private lateinit var handBackButton: Button
  private lateinit var workspaceControlDir: File
  private lateinit var agentHomeControlDirs: List<File>
  private var devtoolsFiles: List<File> = emptyList()
  private var storageReady = false
  private lateinit var commandFile: File
  private lateinit var statusFile: File
  private var userHasControl = false

  private val handler = Handler(Looper.getMainLooper())
  private val commandWatcher = object : Runnable {
    override fun run() {
      consumeAgentCommand()
      handler.postDelayed(this, COMMAND_POLL_MILLIS)
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.statusBarColor = Color.rgb(18, 18, 18)
    window.navigationBarColor = Color.rgb(18, 18, 18)

    val workspace = intent.getStringExtra(EXTRA_WORKSPACE_PATH).orEmpty()
    val harnessHomes = intent.getStringArrayListExtra(EXTRA_HARNESS_HOME_PATHS).orEmpty()
    if (workspace.isBlank() || harnessHomes.isEmpty()) {
      finish()
      return
    }
    workspaceControlDir = File(workspace, CONTROL_DIR)
    agentHomeControlDirs = harnessHomes.map(::File).map { File(it, CONTROL_DIR) }
    devtoolsFiles = agentHomeControlDirs.map { File(it, DEVTOOLS_FILE_NAME) }
    commandFile = File(workspaceControlDir, COMMAND_FILE_NAME)
    statusFile = File(workspaceControlDir, STATUS_FILE_NAME)
    storageReady = true
    installAgentMcpScript()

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
      setOnCheckedChangeListener { _, enabled -> setAgentControl(enabled) }
    }
    root.addView(agentControl)

    handBackButton = button("Devolver control al agente").apply {
      visibility = View.GONE
      setOnClickListener {
        userHasControl = false
        writeStatus("agent")
        visibility = View.GONE
        Toast.makeText(this@HorusBrowserActivity, "Control devuelto al agente", Toast.LENGTH_SHORT).show()
      }
    }
    root.addView(handBackButton)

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
          return uri.scheme !in WEB_SCHEMES
        }

        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
          address.setText(url)
        }

        override fun onReceivedSslError(view: WebView, request: SslErrorHandler, error: SslError) {
          request.cancel()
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

  private fun installAgentMcpScript() {
    val harnessNames = listOf("claude", "codex", "opencode")
    agentHomeControlDirs.forEachIndexed { index, homeControlDir ->
      runCatching {
        homeControlDir.mkdirs()
        val script = File(homeControlDir, "browser-mcp.py")
        assets.open("scripts/horus-browser-mcp.py").use { input ->
          script.outputStream().use { output -> input.copyTo(output) }
        }
        val harnessHome = homeControlDir.parentFile ?: return@forEachIndexed
        when (harnessNames.getOrNull(index)) {
          "claude" -> {
            val server = JSONObject()
              .put("command", "python3")
              .put("args", JSONArray().put(script.absolutePath))
            val config = JSONObject().put("mcpServers", JSONObject().put("horus-browser", server))
            File(homeControlDir, "claude-mcp.json").writeText(config.toString(), Charsets.UTF_8)
          }
          "codex" -> {
            val config = File(harnessHome, ".codex/config.toml")
            config.parentFile?.mkdirs()
            val current = if (config.isFile) config.readText(Charsets.UTF_8) else ""
            if (!current.contains("[mcp_servers.horus-browser]")) {
              config.appendText(
                "\n[mcp_servers.horus-browser]\ncommand = \"python3\"\nargs = [\"" + script.absolutePath + "\"]\n",
                Charsets.UTF_8,
              )
            }
          }
          "opencode" -> {
            val config = File(harnessHome, ".config/opencode/opencode.json")
            config.parentFile?.mkdirs()
            val root = if (config.isFile) JSONObject(config.readText(Charsets.UTF_8)) else JSONObject()
            val mcp = root.optJSONObject("mcp") ?: JSONObject()
            val servers = mcp.optJSONObject("servers") ?: JSONObject()
            servers.put(
              "horus-browser",
              JSONObject()
                .put("type", "local")
                .put("command", JSONArray().put("python3").put(script.absolutePath)),
            )
            mcp.put("servers", servers)
            root.put("mcp", mcp)
            config.writeText(root.toString(2), Charsets.UTF_8)
          }
        }
      }
    }
  }

  private fun setAgentControl(enabled: Boolean) {
    userHasControl = false
    if (enabled) {
      try {
        workspaceControlDir.mkdirs()
        WebView.setWebContentsDebuggingEnabled(true)
        val socketName = "webview_devtools_remote_${Process.myPid()}"
        devtoolsFiles.forEach { file ->
          file.parentFile?.mkdirs()
          file.writeText(socketName, Charsets.US_ASCII)
        }
        writeStatus("agent")
        handler.removeCallbacks(commandWatcher)
        handler.post(commandWatcher)
        Toast.makeText(this, "Control del agente habilitado para esta sesión", Toast.LENGTH_SHORT).show()
      } catch (error: Exception) {
        WebView.setWebContentsDebuggingEnabled(false)
        devtoolsFiles.forEach { it.delete() }
        agentControl.isChecked = false
        Toast.makeText(this, "No se pudo habilitar el control del agente", Toast.LENGTH_LONG).show()
      }
    } else {
      WebView.setWebContentsDebuggingEnabled(false)
      handler.removeCallbacks(commandWatcher)
      devtoolsFiles.forEach { it.delete() }
      writeStatus("disabled")
      handBackButton.visibility = View.GONE
      Toast.makeText(this, "Control del agente deshabilitado", Toast.LENGTH_SHORT).show()
    }
  }

  private fun consumeAgentCommand() {
    if (!agentControl.isChecked || userHasControl || !commandFile.isFile) return
    val payload = try {
      JSONObject(commandFile.readText(Charsets.UTF_8))
    } catch (_: Exception) {
      commandFile.delete()
      return
    }
    commandFile.delete()
    when (payload.optString("action")) {
      "open", "preview" -> {
        val url = payload.optString("url")
        if (isWebUrl(url)) loadAddress(url)
      }
      "handoff" -> {
        userHasControl = true
        writeStatus("user")
        handBackButton.visibility = View.VISIBLE
      }
    }
  }

  private fun writeStatus(state: String) {
    runCatching {
      workspaceControlDir.mkdirs()
      val temp = File(workspaceControlDir, "$STATUS_FILE_NAME.tmp")
      temp.writeText(JSONObject().put("state", state).toString(), Charsets.UTF_8)
      if (!temp.renameTo(statusFile)) {
        statusFile.writeText(temp.readText(Charsets.UTF_8), Charsets.UTF_8)
        temp.delete()
      }
    }
  }

  private fun isWebUrl(value: String): Boolean {
    val uri = runCatching { android.net.Uri.parse(value) }.getOrNull() ?: return false
    return uri.scheme in WEB_SCHEMES && !uri.host.isNullOrBlank()
  }

  private fun loadAddress(raw: String) {
    val value = raw.trim()
    val candidate = if (value.startsWith("https://", true) || value.startsWith("http://", true)) value else "https://$value"
    if (!isWebUrl(candidate)) {
      Toast.makeText(this, "Introduce una dirección HTTP o HTTPS válida", Toast.LENGTH_SHORT).show()
      return
    }
    address.setText(candidate)
    webView?.loadUrl(candidate)
  }

  override fun onBackPressed() {
    val browser = webView
    if (browser?.canGoBack() == true) browser.goBack() else super.onBackPressed()
  }

  override fun onDestroy() {
    handler.removeCallbacks(commandWatcher)
    WebView.setWebContentsDebuggingEnabled(false)
    if (storageReady) {
      devtoolsFiles.forEach { runCatching { it.delete() } }
      writeStatus("dismissed")
    }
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
    const val EXTRA_WORKSPACE_PATH = "com.scariflabs.horus.browser.WORKSPACE_PATH"
    const val EXTRA_HOME_PATH = "com.scariflabs.horus.browser.HOME_PATH"
    const val EXTRA_HARNESS_HOME_PATHS = "com.scariflabs.horus.browser.HARNESS_HOME_PATHS"
    private const val CONTROL_DIR = ".horus"
    private const val COMMAND_FILE_NAME = "browser-command.json"
    private const val STATUS_FILE_NAME = "browser-status.json"
    private const val DEVTOOLS_FILE_NAME = "browser-devtools.txt"
    private const val COMMAND_POLL_MILLIS = 750L
    private val WEB_SCHEMES = setOf("http", "https")
  }
}
