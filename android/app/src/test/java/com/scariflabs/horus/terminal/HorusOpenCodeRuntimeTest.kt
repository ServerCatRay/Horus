package com.scariflabs.horus.terminal

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorusOpenCodeRuntimeTest {
  @Test
  fun writesTheSetupScriptIntoTheOpenCodePrivateHome() {
    val home = Files.createTempDirectory("horus-opencode-runtime").toFile()
    try {
      val script = "#!/bin/sh\nset -eu\nprintf '%s\\n' ready\n"
      assertTrue(TerminalSessionSpecFactory.HorusOpenCodeRuntime.ensure(home, script))

      val installed = home.resolve(".local/bin/horus-opencode-v2-setup")
      assertTrue(installed.isFile)
      assertTrue(installed.canExecute())
      assertEquals(script, installed.readText())
    } finally {
      home.deleteRecursively()
    }
  }

  @Test
  fun wrapsOnlyTheExpectedOpenCodeTileCommand() {
    val command = "stty echo 2>/dev/null || true; exec zsh -fc 'opencode'"
    val wrapped = TerminalSessionSpecFactory.HorusOpenCodeRuntime.wrapSessionCommand(command)

    assertNotNull(wrapped)
    assertTrue(wrapped!!.contains("\"\$HOME/.local/bin/horus-opencode-v2-setup\""))
    assertTrue(wrapped.contains("export OPENCODE_CLAUDE_PATH=\"\$HOME/.local/bin/claude\""))
    assertTrue(wrapped.contains("OPENCODE_CONFIG_CONTENT"))
    assertTrue(wrapped.contains("horus-claude-code"))
    assertTrue(wrapped.contains("horus-codex"))
    assertTrue(wrapped.contains("exec zsh -fc 'opencode'"))
    assertFalse(wrapped.contains("exec zsh -fc 'horus-opencode-v2'"))
  }

  @Test
  fun refusesSymlinkedPrivateLocalDirectory() {
    val home = Files.createTempDirectory("horus-opencode-symlink").toFile()
    val outside = Files.createTempDirectory("horus-opencode-outside").toFile()
    try {
      Files.createSymbolicLink(home.resolve(".local").toPath(), outside.toPath())
      assertFalse(TerminalSessionSpecFactory.HorusOpenCodeRuntime.ensure(home, "#!/bin/sh\n"))
      assertFalse(outside.resolve("bin/horus-opencode-v2-setup").exists())
    } finally {
      home.deleteRecursively()
      outside.deleteRecursively()
    }
  }
}
