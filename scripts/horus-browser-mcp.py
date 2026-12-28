#!/usr/bin/env python3
"""HORUS Browser MCP bridge.

Runs inside the HORUS guest as an MCP stdio server. It only attaches to the
WebView socket explicitly published by HORUS after the user enables
"Permitir control del navegador por agentes" in the browser screen.
Python standard library only.
"""
from __future__ import annotations

import base64
import json
import os
import socket
import struct
import sys
from pathlib import Path
from urllib.parse import urlparse

DEVTOOLS_PREFIX = "webview_devtools_remote_"
DEVTOOLS_FILE = Path(os.environ.get("HOME") or "/root") / ".horus" / "browser-devtools.txt"
MAX_RESPONSE = 2 * 1024 * 1024


class BrowserError(RuntimeError):
    pass


def _socket_name() -> str:
    try:
        name = DEVTOOLS_FILE.read_text(encoding="ascii").strip()
    except OSError as exc:
        raise BrowserError(
            "HORUS Browser is not connected. Open the HORUS Browser screen and enable "
            "agent control for this session."
        ) from exc
    if not name.startswith(DEVTOOLS_PREFIX) or len(name) > 100:
        raise BrowserError("The HORUS browser control marker is invalid.")
    return name


def _connect() -> socket.socket:
    sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    sock.settimeout(12)
    try:
        sock.connect("\0" + _socket_name())
        return sock
    except OSError as exc:
        sock.close()
        raise BrowserError(
            "The HORUS WebView control socket is unavailable. Keep HORUS Browser open "
            "and verify that agent control is enabled."
        ) from exc


def _read_exact(sock: socket.socket, count: int) -> bytes:
    data = bytearray()
    while len(data) < count:
        part = sock.recv(count - len(data))
        if not part:
            raise BrowserError("The browser control socket closed unexpectedly.")
        data.extend(part)
    return bytes(data)


def _targets() -> list[dict]:
    sock = _connect()
    try:
        sock.sendall(b"GET /json HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")
        response = bytearray()
        while b"\r\n\r\n" not in response:
            part = sock.recv(4096)
            if not part:
                raise BrowserError("No response from the HORUS WebView.")
            response.extend(part)
            if len(response) > MAX_RESPONSE:
                raise BrowserError("The browser target response is too large.")
        head, body = bytes(response).split(b"\r\n\r\n", 1)
        headers = {}
        for line in head.split(b"\r\n")[1:]:
            key, _, value = line.partition(b":")
            headers[key.strip().lower()] = value.strip()
        length = int(headers.get(b"content-length", b"0"))
        while len(body) < length:
            body += _read_exact(sock, length - len(body))
        return json.loads(body[:length])
    finally:
        sock.close()


class _WebSocket:
    def __init__(self, sock: socket.socket, path: str):
        self.sock = sock
        key = base64.b64encode(os.urandom(16)).decode("ascii")
        request = (
            f"GET {path} HTTP/1.1\r\n"
            "Host: localhost\r\n"
            "Upgrade: websocket\r\n"
            "Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {key}\r\n"
            "Sec-WebSocket-Version: 13\r\n\r\n"
        )
        sock.sendall(request.encode("ascii"))
        response = bytearray()
        while b"\r\n\r\n" not in response:
            part = sock.recv(4096)
            if not part:
                raise BrowserError("WebSocket handshake closed.")
            response.extend(part)
            if len(response) > 16384:
                raise BrowserError("Invalid WebSocket handshake.")
        if b" 101 " not in bytes(response).split(b"\r\n", 1)[0]:
            raise BrowserError("The HORUS WebView rejected the DevTools connection.")

    def send(self, value: dict) -> None:
        payload = json.dumps(value, separators=(",", ":")).encode("utf-8")
        mask = os.urandom(4)
        size = len(payload)
        if size < 126:
            header = bytes((0x81, 0x80 | size))
        elif size < 65536:
            header = bytes((0x81, 0x80 | 126)) + struct.pack(">H", size)
        else:
            header = bytes((0x81, 0x80 | 127)) + struct.pack(">Q", size)
        masked = bytes(byte ^ mask[index % 4] for index, byte in enumerate(payload))
        self.sock.sendall(header + mask + masked)

    def receive(self) -> str:
        while True:
            first, second = _read_exact(self.sock, 2)
            opcode = first & 0x0F
            masked = bool(second & 0x80)
            size = second & 0x7F
            if size == 126:
                size = struct.unpack(">H", _read_exact(self.sock, 2))[0]
            elif size == 127:
                size = struct.unpack(">Q", _read_exact(self.sock, 8))[0]
            if size > MAX_RESPONSE:
                raise BrowserError("The DevTools response exceeds the safety limit.")
            mask = _read_exact(self.sock, 4) if masked else b""
            payload = _read_exact(self.sock, size)
            if mask:
                payload = bytes(byte ^ mask[index % 4] for index, byte in enumerate(payload))
            if opcode == 0x1:
                return payload.decode("utf-8")
            if opcode == 0x8:
                raise BrowserError("The HORUS browser closed the DevTools connection.")
            if opcode == 0x9:
                self._send_pong(payload)

    def _send_pong(self, payload: bytes) -> None:
        mask = os.urandom(4)
        header = bytes((0x8A, 0x80 | len(payload)))
        masked = bytes(byte ^ mask[index % 4] for index, byte in enumerate(payload))
        self.sock.sendall(header + mask + masked)

    def close(self) -> None:
        try:
            self.sock.close()
        except OSError:
            pass


class _Page:
    def __init__(self):
        candidates = [item for item in _targets() if item.get("type") in ("page", "document")]
        if not candidates:
            raise BrowserError("No page is open in HORUS Browser.")
        ws_url = candidates[0].get("webSocketDebuggerUrl", "")
        parsed = urlparse(ws_url)
        if not parsed.path:
            raise BrowserError("The HORUS WebView did not publish a DevTools endpoint.")
        self.ws = _WebSocket(_connect(), parsed.path)
        self.next_id = 0

    def call(self, method: str, params: dict | None = None) -> dict:
        self.next_id += 1
        request_id = self.next_id
        self.ws.send({"id": request_id, "method": method, "params": params or {}})
        while True:
            message = json.loads(self.ws.receive())
            if message.get("id") != request_id:
                continue
            if "error" in message:
                raise BrowserError(f"{method}: {message['error']}")
            return message.get("result") or {}

    def evaluate(self, expression: str):
        result = self.call("Runtime.evaluate", {
            "expression": expression,
            "returnByValue": True,
            "awaitPromise": True,
        })
        remote = result.get("result") or {}
        if result.get("exceptionDetails"):
            detail = result["exceptionDetails"].get("text", "Page script failed")
            raise BrowserError(detail)
        return remote.get("value")

    def close(self):
        self.ws.close()


def _web_url(value: str) -> str:
    parsed = urlparse(value.strip())
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        raise BrowserError("Only absolute HTTP and HTTPS URLs are allowed.")
    return value.strip()


def _with_page(fn):
    page = _Page()
    try:
        return fn(page)
    finally:
        page.close()


def _tools() -> list[dict]:
    return [
        {"name": "browser_status", "description": "Read the current HORUS browser tab and connection state.", "inputSchema": {"type": "object", "properties": {}, "additionalProperties": False}},
        {"name": "browser_navigate", "description": "Navigate the visible HORUS browser to an HTTP or HTTPS URL.", "inputSchema": {"type": "object", "properties": {"url": {"type": "string"}}, "required": ["url"], "additionalProperties": False}},
        {"name": "browser_read_page", "description": "Read the visible page title, URL and rendered text.", "inputSchema": {"type": "object", "properties": {"max_chars": {"type": "integer", "minimum": 1, "maximum": 20000}}, "additionalProperties": False}},
        {"name": "browser_click", "description": "Click one element identified by a CSS selector in the visible page.", "inputSchema": {"type": "object", "properties": {"selector": {"type": "string"}}, "required": ["selector"], "additionalProperties": False}},
        {"name": "browser_type", "description": "Type text into an input, textarea or contenteditable element. Does not submit the form.", "inputSchema": {"type": "object", "properties": {"selector": {"type": "string"}, "text": {"type": "string"}}, "required": ["selector", "text"], "additionalProperties": False}},
        {"name": "browser_back", "description": "Navigate back one page in the visible browser history.", "inputSchema": {"type": "object", "properties": {}, "additionalProperties": False}},
        {"name": "browser_reload", "description": "Reload the visible browser page.", "inputSchema": {"type": "object", "properties": {}, "additionalProperties": False}},
    ]


def _call_tool(name: str, args: dict) -> str:
    if name == "browser_status":
        targets = [item for item in _targets() if item.get("type") in ("page", "document")]
        if not targets:
            return "HORUS Browser is connected, but no page is open."
        item = targets[0]
        return json.dumps({"title": item.get("title", ""), "url": item.get("url", "")}, ensure_ascii=False)

    if name == "browser_navigate":
        url = _web_url(str(args.get("url", "")))
        _with_page(lambda page: page.call("Page.navigate", {"url": url}))
        return f"Navigation requested: {url}"

    if name == "browser_read_page":
        limit = max(1, min(int(args.get("max_chars", 12000)), 20000))
        def read(page):
            return page.evaluate(
                "JSON.stringify({title:document.title,url:location.href,text:(document.body?.innerText||'').slice(0,"
                + str(limit) + ")})"
            )
        return str(_with_page(read))

    if name == "browser_click":
        selector = str(args.get("selector", "")).strip()
        if not selector or len(selector) > 1000:
            raise BrowserError("A CSS selector of 1–1000 characters is required.")
        expression = (
            "(()=>{const e=document.querySelector(" + json.dumps(selector) + ");"
            "if(!e) throw new Error('No element matches the selector');"
            "e.click();return true;})()"
        )
        _with_page(lambda page: page.evaluate(expression))
        return "Click dispatched."

    if name == "browser_type":
        selector = str(args.get("selector", "")).strip()
        value = str(args.get("text", ""))
        if not selector or len(selector) > 1000 or len(value) > 10000:
            raise BrowserError("The selector or text exceeds the allowed size.")
        expression = (
            "(()=>{const e=document.querySelector(" + json.dumps(selector) + ");"
            "if(!e) throw new Error('No element matches the selector');"
            "if(!(e instanceof HTMLInputElement||e instanceof HTMLTextAreaElement)&&!e.isContentEditable)"
            " throw new Error('Target is not an editable field');"
            "e.focus();"
            "if(e.isContentEditable){e.textContent=" + json.dumps(value) + ";}"
            "else{const setter=Object.getOwnPropertyDescriptor(e.constructor.prototype,'value')?.set;"
            "if(setter)setter.call(e," + json.dumps(value) + ");else e.value=" + json.dumps(value) + ";}"
            "e.dispatchEvent(new Event('input',{bubbles:true}));"
            "e.dispatchEvent(new Event('change',{bubbles:true}));return true;})()"
        )
        _with_page(lambda page: page.evaluate(expression))
        return "Text entered. The form was not submitted."

    if name == "browser_back":
        def back(page):
            history = page.call("Page.getNavigationHistory")
            entries = history.get("entries", [])
            index = history.get("currentIndex", 0)
            if index <= 0:
                return "There is no previous page in the browser history."
            page.call("Page.navigateToHistoryEntry", {"entryId": entries[index - 1]["id"]})
            return "Navigated back."
        return _with_page(back)

    if name == "browser_reload":
        _with_page(lambda page: page.call("Page.reload", {"ignoreCache": False}))
        return "Reload requested."

    raise BrowserError(f"Unknown browser tool: {name}")


def _response(request_id, result=None, error=None):
    if error is not None:
        return {"jsonrpc": "2.0", "id": request_id, "error": {"code": -32000, "message": str(error)}}
    return {"jsonrpc": "2.0", "id": request_id, "result": result}


def _handle(message: dict):
    method = message.get("method")
    request_id = message.get("id")
    params = message.get("params") or {}
    if method == "notifications/initialized":
        return None
    if method == "initialize":
        return _response(request_id, {
            "protocolVersion": params.get("protocolVersion", "2024-11-05"),
            "capabilities": {"tools": {}},
            "serverInfo": {"name": "horus-browser", "version": "0.1.0"},
        })
    if method == "ping":
        return _response(request_id, {})
    if method == "tools/list":
        return _response(request_id, {"tools": _tools()})
    if method == "tools/call":
        name = params.get("name", "")
        args = params.get("arguments") or {}
        try:
            text = _call_tool(name, args)
            return _response(request_id, {"content": [{"type": "text", "text": text}]})
        except Exception as exc:
            return _response(request_id, {"content": [{"type": "text", "text": str(exc)}], "isError": True})
    if request_id is None:
        return None
    return _response(request_id, error=f"Unsupported MCP method: {method}")


def main():
    for line in sys.stdin:
        try:
            request = json.loads(line)
            response = _handle(request)
        except Exception as exc:
            response = _response(None, error=exc)
        if response is not None:
            sys.stdout.write(json.dumps(response, separators=(",", ":")) + "\n")
            sys.stdout.flush()


if __name__ == "__main__":
    main()
