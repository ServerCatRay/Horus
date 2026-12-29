import json
import os
import shutil
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SETUP_SCRIPT = ROOT / "android/app/src/main/assets/scripts/horus-opencode-v2-setup.sh"


class OpenCodeV2SetupTests(unittest.TestCase):
    def setUp(self):
        if shutil.which("node") is None or shutil.which("bash") is None:
            self.skipTest("Node.js and Bash are required for the OpenCode setup script")
        self.temp = tempfile.TemporaryDirectory(prefix="horus-opencode-setup-")
        self.root = Path(self.temp.name)
        self.home = self.root / "home"
        self.bin = self.root / "bin"
        self.home.mkdir()
        self.bin.mkdir()
        self.env = os.environ.copy()
        self.env["HOME"] = str(self.home)
        self.env["PATH"] = str(self.bin) + os.pathsep + self.env.get("PATH", "")
        self.write_command("opencode", "#!/bin/sh\nprintf '%s\\n' 'opencode v2.6.7'\n")
        self.write_command("curl", "#!/bin/sh\nexit 1\n")

    def tearDown(self):
        self.temp.cleanup()

    def write_command(self, name, source):
        path = self.bin / name
        path.write_text(source, encoding="utf-8")
        path.chmod(0o755)
        return path

    def install_claude_fixture(self):
        claude = self.home / ".local/bin/claude"
        claude.parent.mkdir(parents=True, exist_ok=True)
        claude.write_text(
            "#!/bin/sh\nprintf '%s\\n' 'Claude Code 2.1.248'\n",
            encoding="utf-8",
        )
        claude.chmod(0o755)
        return claude

    def run_setup(self):
        return subprocess.run(
            ["sh", str(SETUP_SCRIPT)],
            cwd=ROOT,
            env=self.env,
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )

    def config_path(self):
        return self.home / ".config/opencode/opencode.json"

    def test_merges_native_agents_and_preserves_existing_json_settings(self):
        self.install_claude_fixture()
        config = self.config_path()
        config.parent.mkdir(parents=True)
        config.write_text(
            json.dumps(
                {
                    "theme": "dark",
                    "providers": {"openai": {"models": {}}},
                    "agents": {"my-agent": {"mode": "subagent"}},
                }
            ),
            encoding="utf-8",
        )

        first = self.run_setup()
        self.assertEqual(first.returncode, 0, first.stderr)
        merged = json.loads(config.read_text(encoding="utf-8"))
        self.assertEqual(merged["theme"], "dark")
        self.assertIn("openai", merged["providers"])
        self.assertIn("my-agent", merged["agents"])
        self.assertEqual(merged["agents"]["horus-codex"]["mode"], "primary")
        self.assertNotIn("model", merged["agents"]["horus-codex"])
        self.assertEqual(merged["agents"]["horus-claude-code"]["model"], "claude-agent/opus#high")
        self.assertEqual(stat.S_IMODE(config.stat().st_mode), 0o600)

        mtime = config.stat().st_mtime_ns
        second = self.run_setup()
        self.assertEqual(second.returncode, 0, second.stderr)
        self.assertEqual(config.stat().st_mtime_ns, mtime)

    def test_preserves_jsonc_without_rewriting_it(self):
        self.install_claude_fixture()
        config = self.config_path()
        config.parent.mkdir(parents=True)
        original = '{\n  // User comment\n  "theme": "dark",\n}\n'
        config.write_text(original, encoding="utf-8")

        result = self.run_setup()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(config.read_text(encoding="utf-8"), original)
        self.assertIn("preserving it", result.stderr)
        self.assertFalse(config.with_name(config.name + ".tmp").exists())

    def test_skips_existing_jsonc_file_without_creating_json(self):
        self.install_claude_fixture()
        config_dir = self.home / ".config/opencode"
        config_dir.mkdir(parents=True)
        jsonc = config_dir / "opencode.jsonc"
        original = '{\\n  // keep user comments\\n  "theme": "dark"\\n}\\n'
        jsonc.write_text(original, encoding="utf-8")

        result = self.run_setup()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(jsonc.read_text(encoding="utf-8"), original)
        self.assertFalse(self.config_path().exists())
        self.assertIn("JSONC config preserved", result.stdout)
        agents = config_dir / "agents"
        codex = agents / "horus-codex.md"
        claude = agents / "horus-claude-code.md"
        self.assertTrue(codex.is_file())
        self.assertTrue(claude.is_file())
        self.assertIn("mode: primary", codex.read_text(encoding="utf-8"))
        self.assertIn("model: claude-agent/opus#high", claude.read_text(encoding="utf-8"))
        self.assertEqual(stat.S_IMODE(codex.stat().st_mode), 0o600)
        self.assertEqual(stat.S_IMODE(claude.stat().st_mode), 0o600)

    def test_jsonc_agent_install_is_idempotent_and_preserves_custom_agent(self):
        self.install_claude_fixture()
        config_dir = self.home / ".config/opencode"
        config_dir.mkdir(parents=True)
        (config_dir / "opencode.jsonc").write_text(
            '{\\n  // keep this file untouched\\n  "theme": "dark"\\n}\\n',
            encoding="utf-8",
        )
        agents = config_dir / "agents"
        agents.mkdir()
        custom = agents / "horus-codex.md"
        custom.write_text("---\\nmode: primary\\n---\\nMy custom agent.\\n", encoding="utf-8")

        first = self.run_setup()
        self.assertEqual(first.returncode, 0, first.stderr)
        self.assertEqual(custom.read_text(encoding="utf-8"), "---\\nmode: primary\\n---\\nMy custom agent.\\n")
        claude = agents / "horus-claude-code.md"
        self.assertTrue(claude.is_file())
        mtime = claude.stat().st_mtime_ns

        second = self.run_setup()
        self.assertEqual(second.returncode, 0, second.stderr)
        self.assertEqual(claude.stat().st_mtime_ns, mtime)

    def test_rejects_symlinked_agents_directory_without_writing_outside_home(self):
        config_dir = self.home / ".config/opencode"
        config_dir.mkdir(parents=True)
        (config_dir / "opencode.jsonc").write_text('{"theme":"dark"}\\n', encoding="utf-8")
        outside = self.root / "outside-agents"
        outside.mkdir()
        (config_dir / "agents").symlink_to(outside, target_is_directory=True)

        result = self.run_setup()
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(list(outside.iterdir()), [])

    def test_rejects_symlinked_claude_install_directory(self):
        outside = self.root / "outside-local"
        outside.mkdir()
        (self.home / ".local").symlink_to(outside, target_is_directory=True)

        result = self.run_setup()
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse((outside / "bin").exists())
    def test_starts_without_claude_and_only_adds_codex_agent(self):
        result = self.run_setup()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("without Claude Agent", result.stderr)
        config = json.loads(self.config_path().read_text(encoding="utf-8"))
        self.assertIn("horus-codex", config["agents"])
        self.assertNotIn("horus-claude-code", config["agents"])

    def test_rejects_symlinked_config_without_touching_target(self):
        outside = self.root / "outside.json"
        outside.write_text('{"keep":true}\n', encoding="utf-8")
        config = self.config_path()
        config.parent.mkdir(parents=True)
        config.symlink_to(outside)

        result = self.run_setup()
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(outside.read_text(encoding="utf-8"), '{"keep":true}\n')

    def test_rejects_unexpected_opencode_version(self):
        self.write_command("opencode", "#!/bin/sh\nprintf '%s\\n' 'opencode v2.6.6'\n")
        result = self.run_setup()
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(self.config_path().exists())


if __name__ == "__main__":
    unittest.main()
