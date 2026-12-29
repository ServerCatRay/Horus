package com.scariflabs.horus.terminal

/**
 * Makes the Claude Code installer launcher usable from the non-root OpenCode
 * harness home. The installer writes an absolute /root symlink while
 * provisioning runs as root; OpenCode later runs with HOME=/home/harness_opencode.
 */
internal object HorusOpenCodeSessionCommand {
  fun wrap(sessionCommand: String): String {
    require(sessionCommand.isNotBlank()) { "session command is required" }
    return """
      claude_launcher="${'$'}HOME/.local/bin/claude"
      if [ -L "${'$'}claude_launcher" ]; then
        claude_target="${'$'}(readlink "${'$'}claude_launcher" 2>/dev/null || true)"
        case "${'$'}claude_target" in
          /root/*)
            claude_relative="${'$'}{claude_target#/root/}"
            rm -f "${'$'}claude_launcher"
            printf '%s\\n' '#!/bin/sh' 'exec "${'$'}HOME/${'$'}claude_relative" "${'$'}@"' > "${'$'}claude_launcher"
            chmod u+rx "${'$'}claude_launcher"
            ;;
          /*)
            rm -f "${'$'}claude_launcher"
            printf '%s\\n' '#!/bin/sh' 'exec "${'$'}claude_target" "${'$'}@"' > "${'$'}claude_launcher"
            chmod u+rx "${'$'}claude_launcher"
            ;;
          *)
            # Relative links already resolve from ~/.local/bin.
            ;;
        esac
      fi
      if [ ! -x "${'$'}claude_launcher" ]; then
        printf '%s\\n' 'Claude Agent is unavailable; OpenCode will continue.' >&2
      fi
      $sessionCommand
    """.trimIndent()
  }
}
