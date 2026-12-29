package com.scariflabs.horus.terminal

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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

    val configWritten = try {
      val temporary = File(configDir, ".opencode.json.tmp")
      if (Files.isSymbolicLink(temporary.toPath())) return false
      temporary.writeText(root.toString(2), StandardCharsets.UTF_8)
      try {
        Files.move(
          temporary.toPath(),
          configFile.toPath(),
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING,
        )
      } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
        Files.move(temporary.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
      }
      true
    } catch (_: Exception) {
      false
    }
    if (!configWritten) return false
    return writeCodexSetupScript(home)
  }

  private fun writeCodexSetupScript(home: File): Boolean {
    val localBin = File(home, ".local/bin")
    if (Files.isSymbolicLink(File(home, ".local").toPath()) ||
      Files.isSymbolicLink(localBin.toPath())
    ) return false
    if (!localBin.isDirectory && !localBin.mkdirs()) return false
    val script = File(localBin, "horus-opencode-codex-setup")
    if (Files.isSymbolicLink(script.toPath())) return false
    val temporary = File(localBin, ".horus-opencode-codex-setup.tmp")
    return try {
      temporary.writeText(CODEX_SETUP_SCRIPT, StandardCharsets.UTF_8)
      if (!temporary.setExecutable(true, true) && !temporary.canExecute()) return false
      if (script.exists() && !script.delete()) return false
      if (!temporary.renameTo(script)) return false
      script.setExecutable(true, true) || script.canExecute()
    } catch (_: Exception) {
      temporary.delete()
      false
    }
  }

  private const val CODEX_SETUP_SCRIPT = """#!/bin/sh
set -eu
node -e 'process.exit(Number(process.versions.node.split(".")[0]) >= 20 ? 0 : 1)' || {
  printf '%s\n' 'HORUS: OpenCode Codex bridge requires Node.js 20 or newer.' >&2
  exit 1
}
prefix="${'HOME/.local"
entry="$prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="$prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}HOME/.local"
entry="${'prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="$prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="${'prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "${'entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  chmod u+rx "${'entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" 2>/dev/null || true
  [ -x "${'entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}HOME/.local"
entry="$prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="$prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}HOME/.local"
entry="${'prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="$prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="${'prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "${'entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  chmod u+rx "${'entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" 2>/dev/null || true
  [ -x "${'entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="$prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/bin/codex.js"
package="${'prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "${'entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  chmod u+rx "${'entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" 2>/dev/null || true
  [ -x "${'entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "$entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/package.json"
usable() {
  [ -f "${'entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  chmod u+rx "${'entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" 2>/dev/null || true
  [ -x "${'entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}entry" ] || return 1
  chmod u+rx "$entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  chmod u+rx "${'entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" 2>/dev/null || true
  [ -x "${'entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}entry" 2>/dev/null || true
  [ -x "$entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" 2>/dev/null || true
  [ -x "${'entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}entry" ] || return 1
  node "$entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" ] || return 1
  node "${'entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}entry" --version >/dev/null 2>&1 || return 1
  version="$(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}entry" --version >/dev/null 2>&1 || return 1
  version="${'(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}(node -p "require('$package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -p "require('${'package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}package').version" 2>/dev/null || true)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package').version" 2>/dev/null || true)"
  [ -n "${'version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[0,174,0]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "${'version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}version" || return 1
}
if ! usable; then
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}version" || return 1
}
if ! usable; then
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="$(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error @openai/codex
fi
if ! usable; then
  spec="${'(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "$package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(node -e 'const p=require(process.argv[1]); const s=p.optionalDependencies && p.optionalDependencies["@openai/codex-linux-arm64"]; if(!s || s!=="npm:@openai/codex@"+p.version+"-linux-arm64") process.exit(1); console.log("@openai/codex-linux-arm64@"+s)' "${'package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}package")"
  npm install --global --prefix "$prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}package")"
  npm install --global --prefix "${'prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "$spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix" --include=optional --no-package-lock --no-audit --no-fund --no-progress --loglevel=error "${'spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}spec"
  native="$prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}spec"
  native="${'prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="$prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex-linux-arm64"
  nested="${'prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "$native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}prefix/lib/node_modules/@openai/codex/node_modules/@openai/codex-linux-arm64"
  if [ -d "${'native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}native" ] && [ ! -d "$nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" ] && [ ! -d "${'nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}nested" ]; then
    mkdir -p "$(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested" ]; then
    mkdir -p "${'(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}(dirname "$nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}(dirname "${'nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}nested")"
    mv "$native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested")"
    mv "${'native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}native" "$nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}native" "${'nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }}nested"
  fi
fi
usable || { printf '%s\n' 'HORUS: Codex CLI could not be installed or its native runtime is unavailable.' >&2; exit 1; }
"""
  
  private fun isCodexPlugin(entry: Any?): Boolean {
    val packageName = when (entry) {
      is String -> entry
      is JSONObject -> entry.optString("package")
      else -> return false
    }
    return packageName == PLUGIN_ID || packageName.startsWith("$PLUGIN_ID@")
  }
}
