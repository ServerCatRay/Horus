#!/bin/sh
set -eu

EXPECTED_OPENCODE_VERSION="opencode v2.6.7"
OPENCODE_PREFIX="$HOME/.local/opencode-v2"
OPENCODE_ENTRY_DIR="$OPENCODE_PREFIX/lib/node_modules/@opencode/cli/bin"

node -e 'process.exit(Number(process.versions.node.split(".")[0]) >= 20 ? 0 : 1)' || {
  printf '%s\n' 'HORUS: OpenCode V2 requires Node.js 20 or newer.' >&2
  exit 1
}

if [ -L "$HOME/.local" ] || [ -L "$OPENCODE_PREFIX" ]; then
  printf '%s\n' 'HORUS: refusing a symlinked OpenCode install path.' >&2
  exit 1
fi

is_aarch64_elf() {
  node - "$1" <<'NODE'
const fs = require("fs")
const b = fs.readFileSync(process.argv[2])
if (
  b.length < 20 ||
  b[0] !== 0x7f || b[1] !== 0x45 || b[2] !== 0x4c || b[3] !== 0x46 ||
  b[4] !== 2 || b[5] !== 1 || b.readUInt16LE(18) !== 183
) process.exit(1)
NODE
}

find_opencode_entry() {
  for candidate in \
    "$OPENCODE_ENTRY_DIR/opencode.exe" \
    "$OPENCODE_ENTRY_DIR/opencode.cjs" \
    "$OPENCODE_ENTRY_DIR/opencode"; do
    [ -f "$candidate" ] && [ ! -L "$candidate" ] || continue
    chmod u+rx "$candidate" 2>/dev/null || true
    if is_aarch64_elf "$candidate"; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done
  return 1
}

install_opencode() {
  rm -rf "$OPENCODE_PREFIX"
  npm install --global --allow-scripts=@opencode/cli \
    --prefix "$OPENCODE_PREFIX" \
    --no-package-lock --no-audit --no-fund --no-progress --loglevel=error \
    @opencode/cli@2.6.7
}

opencode_entry="$(find_opencode_entry 2>/dev/null || true)"
if [ -z "$opencode_entry" ] || \
  [ "$("$opencode_entry" --version 2>/dev/null || true)" != "$EXPECTED_OPENCODE_VERSION" ]; then
  install_opencode
  opencode_entry="$(find_opencode_entry)" || {
    printf '%s\n' 'HORUS: OpenCode V2 ARM64 Linux executable is unavailable.' >&2
    exit 1
  }
fi

[ "$("$opencode_entry" --version 2>/dev/null || true)" = "$EXPECTED_OPENCODE_VERSION" ] || {
  printf '%s\n' 'HORUS: OpenCode V2 failed its version check.' >&2
  exit 1
}

launcher="$HOME/.local/bin/horus-opencode-v2"
launcher_tmp="$launcher.tmp"
if [ -L "$launcher" ] || [ -L "$launcher_tmp" ]; then
  printf '%s\n' 'HORUS: refusing a symlinked OpenCode launcher.' >&2
  exit 1
fi
entry_relative="$(printf '%s' "$opencode_entry" | sed "s#^$OPENCODE_PREFIX/##")"
printf '#!/bin/sh\nexec "$HOME/.local/opencode-v2/%s" "$@"\n' "$entry_relative" > "$launcher_tmp"
chmod 755 "$launcher_tmp"
mv -f "$launcher_tmp" "$launcher"

# Claude Agent is optional: install its CLI in this private HOME so it never
# reads the credentials of HORUS' separate Claude harness.
claude="$HOME/.local/bin/claude"
claude_version_ok() {
  [ -x "$claude" ] || return 1
  version="$("$claude" --version 2>/dev/null | sed -nE 's/.*([0-9]+\.[0-9]+\.[0-9]+).*/\1/p' | head -n 1)"
  [ -n "$version" ] || return 1
  node -e 'const v=process.argv[1].split(".").map(Number), m=[2,1,248]; for(let i=0;i<3;i++){if((v[i]||0)!==m[i]){process.exit((v[i]||0)<m[i]?1:0)}}' "$version"
}

if ! claude_version_ok; then
  cache="$HOME/.cache/horus"
  mkdir -p "$cache"
  if curl -fsSL https://claude.ai/install.sh -o "$cache/claude-install.sh" &&
    [ "$(head -c 2 "$cache/claude-install.sh")" = '#!' ] &&
    bash "$cache/claude-install.sh" &&
    claude_version_ok; then
    printf '%s\n' 'HORUS: Claude Code is ready for OpenCode.'
  else
    printf '%s\n' 'HORUS: Claude Code setup failed; OpenCode will start without Claude Agent.' >&2
  fi
fi

printf '%s\n' 'HORUS: OpenCode V2 is ready.'
