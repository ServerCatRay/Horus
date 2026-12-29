package com.scariflabs.horus.terminal

import org.junit.Assert.assertTrue
import org.junit.Test

class HorusOpenCodeSessionCommandTest {
  @Test
  fun normalizesAbsoluteInstallerSymlinkBeforeStartingOpenCode() {
    val command = HorusOpenCodeSessionCommand.wrap("exec opencode")

    assertTrue(command.contains("claude_launcher=\"\$HOME/.local/bin/claude\""))
    assertTrue(command.contains("case \"\$claude_target\" in"))
    assertTrue(command.contains("/root/*"))
    assertTrue(command.contains("exec \"\$HOME/\$claude_relative\" \"\$@\""))
    assertTrue(command.endsWith("exec opencode"))
  }

  @Test(expected = IllegalArgumentException::class)
  fun rejectsAnEmptySessionCommand() {
    HorusOpenCodeSessionCommand.wrap(" ")
  }
}
