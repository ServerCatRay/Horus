#!/bin/sh
set -eu

EXPECTED_OPENCODE_VERSION="opencode v2.6.7"
if [ "$(opencode --version 2>/dev/null || true)" != "$EXPECTED_OPENCODE_VERSION" ]; then
  printf '%s\n' 'HORUS: OpenCode V2 is not provisioned or failed its version check.' >&2
  exit 1
fi

# Claude Code lives only in this OpenCode harness HOME.
claude="$HOME/.local/bin/claude"
if [ -L "$HOME/.local" ] || [ -L "$HOME/.local/bin" ]; then
  printf '%s\n' 'HORUS: refusing a symlinked Claude install directory.' >&2
  exit 1
fi
if [ -L "$claude" ]; then
  claude_target="$(readlink -f "$claude" 2>/dev/null || true)"
  case "$claude_target" in
    "$HOME/.local/"*) ;;
    *)
      printf '%s\n' 'HORUS: refusing a Claude launcher outside the private HOME.' >&2
      exit 1
      ;;
  esac
fi

claude_version_ok() {
  [ -x "$claude" ] || return 1
  version="$("$claude" --version 2>/dev/null | sed -nE 's/.*([0-9]+\.[0-9]+\.[0-9]+).*/\1/p' | head -n 1)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[2,1,248]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version"
}

claude_ready=0
if claude_version_ok; then
  claude_ready=1
else
  cache="$HOME/.cache/horus"
  temp="$cache/claude-install.sh.tmp"
  if [ -L "$HOME/.cache" ] || [ -L "$cache" ] || [ -L "$temp" ]; then
    printf '%s\n' 'HORUS: refusing a symlinked Claude installer cache.' >&2
    exit 1
  fi
  mkdir -p "$cache"
  rm -f "$temp"
  if curl -fsSL https://claude.ai/install.sh -o "$temp" &&
    [ "$(head -c 2 "$temp")" = '#!' ] &&
    bash "$temp" &&
    claude_version_ok; then
    claude_ready=1
    printf '%s\n' 'HORUS: Claude Code is ready for OpenCode.'
  else
    printf '%s\n' 'HORUS: Claude Code setup failed; OpenCode will start without Claude Agent.' >&2
  fi
  rm -f "$temp"
fi

# Preserve JSONC instead of creating a shadowing opencode.json file.
config_dir="$HOME/.config/opencode"
config="$config_dir/opencode.json"
jsonc="$config_dir/opencode.jsonc"
if [ -L "$HOME/.config" ] || [ -L "$config_dir" ] || [ -L "$config" ] ||
  [ -L "$config.tmp" ] || [ -L "$jsonc" ]; then
  printf '%s\n' 'HORUS: refusing a symlinked OpenCode config path.' >&2
  exit 1
fi
if [ -f "$jsonc" ]; then
  # OpenCode discovers global Markdown agents without editing the user's JSONC.
  # Create only missing files; never overwrite a user-customized agent.
  agents_dir="$config_dir/agents"
  if [ -L "$agents_dir" ]; then
    printf '%s\\n' 'HORUS: refusing a symlinked OpenCode agents directory.' >&2
    exit 1
  fi
  mkdir -p "$agents_dir"
  if [ -L "$agents_dir/horus-codex.md" ] ||
    { [ "$claude_ready" = "1" ] && [ -L "$agents_dir/horus-claude-code.md" ]; }; then
    printf '%s\\n' 'HORUS: refusing a symlinked HORUS agent file.' >&2
    exit 1
  fi
  umask 077
  HORUS_CLAUDE_AGENT_READY="$claude_ready" node - "$agents_dir" <<'NODE'
const fs = require("fs")
const path = require("path")
const directory = process.argv[2]
const agents = [{
  name: "horus-codex.md",
  content: [
    "---",
    "description: OpenAI/Codex model agent; inherits the model selected in OpenCode",
    "mode: primary",
    "---",
    "",
    "You are the HORUS OpenAI/Codex model agent. Use the model selected for this OpenCode session. Do not claim to be Codex CLI; this agent uses the active OpenCode model provider.",
    "",
  ].join("\\n"),
}]
if (process.env.HORUS_CLAUDE_AGENT_READY === "1") {
  agents.push({
    name: "horus-claude-code.md",
    content: [
      "---",
      "description: Claude Code native agent through OpenCode's Claude Agent provider",
      "mode: primary",
      "model: claude-agent/opus#high",
      "---",
      "",
      "You are the HORUS Claude Code agent. Use the native Claude Agent provider configured for this OpenCode session.",
      "",
    ].join("\\n"),
  })
}
for (const agent of agents) {
  const target = path.join(directory, agent.name)
  try {
    fs.writeFileSync(target, agent.content, { flag: "wx", mode: 0o600 })
    console.log("HORUS: installed OpenCode agent " + agent.name)
  } catch (error) {
    if (error.code === "EEXIST") {
      const current = fs.lstatSync(target)
      if (!current.isFile() || current.isSymbolicLink()) {
        throw new Error("Refusing non-regular HORUS agent file: " + agent.name)
      }
      console.log("HORUS: preserving existing OpenCode agent " + agent.name)
      continue
    }
    throw error
  }
}
NODE
  printf '%s\\n' 'HORUS: JSONC config preserved; global HORUS agent files are available.'
  exit 0
fi
mkdir -p "$config_dir"
HORUS_CLAUDE_AGENT_READY="$claude_ready" node - "$config" <<'NODE'
const fs = require("fs")
const file = process.argv[2]
let config = {}
const original = fs.existsSync(file) ? fs.readFileSync(file, "utf8") : ""
if (original) {
  try {
    config = JSON.parse(original)
  } catch (error) {
    console.error("HORUS: OpenCode config is not plain JSON; preserving it without agent shortcuts.")
    process.exit(0)
  }
}
if (!config || typeof config !== "object" || Array.isArray(config)) {
  throw new Error("OpenCode config root must be an object")
}
if (config.agents !== undefined &&
    (!config.agents || typeof config.agents !== "object" || Array.isArray(config.agents))) {
  throw new Error("OpenCode agents config must be an object")
}
const agents = config.agents || {}
function mergeAgent(name, defaults) {
  const existing = agents[name]
  if (existing !== undefined &&
      (!existing || typeof existing !== "object" || Array.isArray(existing))) {
    throw new Error("Invalid HORUS agent config: " + name)
  }
  agents[name] = { ...defaults, ...(existing || {}) }
}
mergeAgent("horus-codex", {
  description: "Modelo OpenAI mediante ChatGPT OAuth; no ejecuta Codex CLI; hereda el modelo seleccionado",
  mode: "primary",
})
if (process.env.HORUS_CLAUDE_AGENT_READY === "1") {
  mergeAgent("horus-claude-code", {
    description: "Claude Code nativo integrado en OpenCode",
    mode: "primary",
    model: "claude-agent/opus#high",
  })
}
config.agents = agents
const serialized = JSON.stringify(config, null, 2)
if (original.trim() === serialized) process.exit(0)
const temporary = file + ".tmp"
if (fs.existsSync(temporary) && fs.lstatSync(temporary).isSymbolicLink()) {
  throw new Error("Refusing symlinked OpenCode config temporary file")
}
fs.writeFileSync(temporary, serialized, { mode: 0o600 })
fs.renameSync(temporary, file)
NODE

printf '%s\n' 'HORUS: OpenCode V2 agents are ready.'
