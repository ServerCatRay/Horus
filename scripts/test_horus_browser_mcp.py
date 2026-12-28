import importlib.util
import unittest
from pathlib import Path
from unittest.mock import patch


MODULE_PATH = Path(__file__).with_name("horus-browser-mcp.py")
SPEC = importlib.util.spec_from_file_location("horus_browser_mcp", MODULE_PATH)
if SPEC is None or SPEC.loader is None:
    raise RuntimeError("could not load HORUS browser MCP module")
browser = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(browser)


class BrowserMcpSecurityTests(unittest.TestCase):
    def test_file_upload_is_not_exposed_to_agents(self):
        names = {tool["name"] for tool in browser.TOOLS}
        self.assertNotIn("browser_upload", names)
        self.assertNotIn("browser_upload", browser.HANDLERS)

    def test_agent_control_rejects_disabled_or_user_owned_state(self):
        for state in (None, "disabled", "user", "awaiting_user", "dismissed"):
            with self.subTest(state=state), patch.object(browser, "_read_status", return_value=state):
                with self.assertRaises(browser.CdpError):
                    browser._require_agent_control()

    def test_agent_control_accepts_only_agent_state(self):
        with patch.object(browser, "_read_status", return_value="agent"):
            browser._require_agent_control()

    def test_page_info_is_blocked_during_user_handoff(self):
        with patch.object(browser, "_read_status", return_value="user"):
            with self.assertRaises(browser.CdpError):
                browser.tool_info({})

    def test_status_withholds_page_details_during_user_handoff(self):
        with patch.object(browser, "_read_status", return_value="user"), \\
             patch.object(browser, "_published_devtools_socket", return_value="webview_devtools_remote_123"), \\
             patch.object(browser, "CdpSession") as cdp:
            result = browser.tool_status({})
        self.assertIn("control: user", result)
        self.assertIn("page details withheld", result)
        cdp.assert_not_called()


if __name__ == "__main__":
    unittest.main()
