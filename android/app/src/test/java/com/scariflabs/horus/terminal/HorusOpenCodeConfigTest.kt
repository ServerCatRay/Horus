package com.scariflabs.horus.terminal

import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorusOpenCodeConfigTest {
  @Test
  fun addsCodexProviderAndPreservesExistingOpenCodeConfig() {
    val home = Files.createTempDirectory("horus-opencode-config").toFile()
    try {
      val config = home.resolve(".config/opencode/opencode.json")
      config.parentFile.mkdirs()
      config.writeText("""{"theme":"dark","plugins":["other-plugin"]}""")

      assertTrue(HorusOpenCodeConfig.ensureCodexProvider(home))

      val root = JSONObject(config.readText())
      assertEquals("dark", root.getString("theme"))
      val plugins = root.getJSONArray("plugins")
      assertEquals(2, plugins.length())
      assertEquals("other-plugin", plugins.getString(0))
      val codex = plugins.getJSONObject(1)
      assertEquals("codex-opencode-multiuser@0.2.5", codex.getString("package"))
      assertEquals(
        "~/.local/lib/node_modules/@openai/codex/bin/codex.js",
        codex.getJSONObject("options").getString("codexPath"),
      )
      val setup = home.resolve(".local/bin/horus-opencode-codex-setup")
      assertTrue(setup.isFile && setup.canExecute())
      assertTrue(setup.readText().contains("0.174.0"))
      assertTrue(setup.readText().contains("\\$HOME/.local"))
    } finally {
      home.deleteRecursively()
    }
  }

  @Test
  fun updatesExistingCodexPluginAndRemovesDuplicates() {
    val home = Files.createTempDirectory("horus-opencode-config-merge").toFile()
    try {
      val config = home.resolve(".config/opencode/opencode.json")
      config.parentFile.mkdirs()
      config.writeText(
        """{"plugins":[{"package":"codex-opencode-multiuser@0.2.4","options":{"custom":true}}, "codex-opencode-multiuser", "other"]}""",
      )

      assertTrue(HorusOpenCodeConfig.ensureCodexProvider(home))

      val plugins = JSONObject(config.readText()).getJSONArray("plugins")
      assertEquals(2, plugins.length())
      val codex = plugins.getJSONObject(0)
      assertEquals("codex-opencode-multiuser@0.2.5", codex.getString("package"))
      assertTrue(codex.getJSONObject("options").getBoolean("custom"))
      assertNotNull(codex.getJSONObject("options").optString("codexPath"))
      assertEquals("other", plugins.getString(1))
    } finally {
      home.deleteRecursively()
    }
  }

  @Test
  fun malformedConfigIsNotOverwritten() {
    val home = Files.createTempDirectory("horus-opencode-config-invalid").toFile()
    try {
      val config = home.resolve(".config/opencode/opencode.json")
      config.parentFile.mkdirs()
      val original = """{"plugins":["unterminated"]"""
      config.writeText(original)

      assertFalse(HorusOpenCodeConfig.ensureCodexProvider(home))
      assertEquals(original, config.readText())
    } finally {
      home.deleteRecursively()
    }
  }
}
