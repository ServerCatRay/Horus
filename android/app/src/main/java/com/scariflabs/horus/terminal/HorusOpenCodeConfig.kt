package com.scariflabs.horus.terminal

import android.util.AtomicFile
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adds the Codex app-server bridge to this one private OpenCode home.
 *
 * The Codex executable and CODEX_HOME remain inside the OpenCode harness home;
 * no credentials are copied from HORUS' separate Codex harness.
 */
internal object HorusOpenCodeConfig {
  private const val PLUGIN_ID = "codex-opencode-multiuser"
  private const val PLUGIN_PACKAGE = "codex-opencode-multiuser@0.2.5"
  private const val CODEX_ENTRY = "~/.local/lib/node_modules/@openai/codex/bin/codex.js"

  fun ensureCodexProvider(home: File): Boolean {
    val configBase = File(home, ".config")
    val configDir = File(configBase, "opencode")
    val configFile = File(configDir, "opencode.json")
    if (Files.isSymbolicLink(configBase.toPath()) ||
      Files.isSymbolicLink(configDir.toPath()) ||
      Files.isSymbolicLink(configFile.toPath())
    ) return false
    if (!configDir.isDirectory && !configDir.mkdirs()) return false

    val root = try {
      if (configFile.isFile) JSONObject(configFile.readText(StandardCharsets.UTF_8)) else JSONObject()
    } catch (_: Exception) {
      // Never replace a config we cannot parse; keep the user's file intact.
      return false
    }
    if (root.has("plugins") && root.optJSONArray("plugins") == null) return false

    val plugins = root.optJSONArray("plugins") ?: JSONArray()
    val merged = JSONArray()
    var providerAdded = false
    for (index in 0 until plugins.length()) {
      val entry = plugins.opt(index)
      if (!isCodexPlugin(entry)) {
        merged.put(entry)
        continue
      }
      if (providerAdded) continue

      val plugin = if (entry is JSONObject) JSONObject(entry.toString()) else JSONObject()
      plugin.put("package", PLUGIN_PACKAGE)
      val options = plugin.optJSONObject("options") ?: JSONObject()
      options.put("codexPath", CODEX_ENTRY)
      plugin.put("options", options)
      merged.put(plugin)
      providerAdded = true
    }

    if (!providerAdded) {
      merged.put(
        JSONObject()
          .put("package", PLUGIN_PACKAGE)
          .put("options", JSONObject().put("codexPath", CODEX_ENTRY)),
      )
    }
    root.put("plugins", merged)

    return try {
      val atomic = AtomicFile(configFile)
      val stream = atomic.startWrite()
      try {
        stream.write(root.toString(2).toByteArray(StandardCharsets.UTF_8))
        atomic.finishWrite(stream)
        true
      } catch (error: Exception) {
        atomic.failWrite(stream)
        false
      }
    } catch (_: Exception) {
      false
    }
  }

  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
