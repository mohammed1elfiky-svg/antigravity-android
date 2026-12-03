"""Comprehensive unit and integration tests for Antigravity Server Bridge."""

from __future__ import annotations

import json
import socket
import stat
import sys
import time
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

SERVER_DIR = Path(__file__).resolve().parent.parent
if str(SERVER_DIR) not in sys.path:
    sys.path.insert(0, str(SERVER_DIR))

from config import (  # noqa: E402
    Settings,
    is_port_available,
    is_tailscale_ipv4,
    resolve_available_port,
    validate_tailscale_host,
)
from main import create_app  # noqa: E402


TEST_TOKEN = "test-super-secret-bearer-token-123456"
AUTH_HEADERS = {"Authorization": f"Bearer {TEST_TOKEN}"}


def _make_fake_agy(tmp_path: Path) -> Path:
    """Create a tiny mock `agy` executable that supports --version and -p streaming/sleeping."""
    script = tmp_path / "fake_agy.py"
    script.write_text(
        """#!/usr/bin/env python3
import sys, time

if "--version" in sys.argv:
    print("agy 2.0.0-test")
    sys.exit(0)

prompt = sys.argv[-1] if len(sys.argv) > 1 else ""
if prompt.startswith("SLEEP:"):
    count = int(prompt.split(":", 1)[1])
    for i in range(1, count + 1):
        print(f"tick-{i}", flush=True)
        time.sleep(0.15)
    print("finished-background", flush=True)
    sys.exit(0)

print(f"ECHO:{prompt}", flush=True)
""",
        encoding="utf-8",
    )
    script.chmod(script.stat().st_mode | stat.S_IEXEC)
    return script


@pytest.fixture
def test_env(tmp_path: Path):
    ws1 = tmp_path / "project-alpha"
    ws1.mkdir()
    ws2 = tmp_path / "project-beta"
    ws2.mkdir()
    fake_agy = _make_fake_agy(tmp_path)
    mcp_path = tmp_path / ".gemini" / "config" / "mcp_config.json"

    settings = Settings(
        tailscale_host="100.64.10.20",
        port=8765,
        auto_port_fallback=False,
        auth_token=TEST_TOKEN,
        allowed_workspaces=[ws1, ws2],
        agy_bin=str(fake_agy),
        agy_extra_args=[],
        use_pty=False,
        task_timeout_seconds=10,
        mcp_config_path=mcp_path,
    )
    app = create_app(settings)
    with TestClient(app) as client:
        yield {
            "client": client,
            "ws1": ws1,
            "ws2": ws2,
            "mcp_path": mcp_path,
            "tmp_path": tmp_path,
        }


# ------------------------------------------------------------------
# 1. Tailscale-only IP Enforcement & Port Conflict Checks
# ------------------------------------------------------------------


def test_tailscale_host_validation_blocks_wildcard_and_non_tailscale():
    assert is_tailscale_ipv4("100.64.0.1")
    assert is_tailscale_ipv4("100.101.202.5")
    assert is_tailscale_ipv4("100.127.255.254")
    assert validate_tailscale_host("100.80.12.34") == "100.80.12.34"

    for forbidden in ["0.0.0.0", "::", "", "127.0.0.1", "192.168.1.10", "10.0.0.5", "8.8.8.8", "100.128.0.1"]:
        with pytest.raises(ValueError):
            validate_tailscale_host(forbidden)


def test_port_conflict_detection_and_fallback():
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as blocker:
        blocker.bind(("127.0.0.1", 0))
        blocker.listen(1)
        busy_port = blocker.getsockname()[1]

        assert not is_port_available("127.0.0.1", busy_port)
        with pytest.raises(RuntimeError):
            resolve_available_port("127.0.0.1", busy_port, allow_fallback=False)

        fallback_port = resolve_available_port("127.0.0.1", busy_port, allow_fallback=True)
        assert fallback_port > busy_port


# ------------------------------------------------------------------
# 2. Authentication Enforcement Across All Routes
# ------------------------------------------------------------------


def test_all_http_endpoints_require_valid_bearer_token(test_env):
    client: TestClient = test_env["client"]

    for method, url in [
        ("GET", "/api/health"),
        ("GET", "/api/workspaces"),
        ("GET", "/api/mcp"),
        ("POST", "/api/mcp"),
        ("DELETE", "/api/mcp/github"),
    ]:
        resp_missing = client.request(method, url)
        assert resp_missing.status_code == 401

        resp_wrong = client.request(method, url, headers={"Authorization": "Bearer wrong-token"})
        assert resp_wrong.status_code == 401


def test_websocket_rejects_unauthorized_client(test_env):
    client: TestClient = test_env["client"]
    with pytest.raises(Exception):
        with client.websocket_connect("/ws/chat") as ws:
            ws.receive_json()


# ------------------------------------------------------------------
# 3. Health & Workspaces Endpoints
# ------------------------------------------------------------------


def test_health_reports_agy_and_tailscale(test_env):
    client: TestClient = test_env["client"]
    resp = client.get("/api/health", headers=AUTH_HEADERS)
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["tailscale_host"] == "100.64.10.20"
    assert body["port"] == 8765
    assert body["agy"]["available"] is True
    assert "2.0.0-test" in (body["agy"]["version"] or "")


def test_workspaces_returns_only_allowed_directories(test_env):
    client: TestClient = test_env["client"]
    resp = client.get("/api/workspaces", headers=AUTH_HEADERS)
    assert resp.status_code == 200
    body = resp.json()
    assert body["count"] == 2
    names = {w["name"] for w in body["workspaces"]}
    assert names == {"project-alpha", "project-beta"}


# ------------------------------------------------------------------
# 4. WebSocket Streaming, Background Persistence & Cancellation
# ------------------------------------------------------------------


def test_ws_chat_streams_output_and_blocks_disallowed_workspace(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        connected = ws.receive_json()
        assert connected["type"] == "connected"
        assert connected["agy_available"] is True

        # Try disallowed workspace
        ws.send_json({"type": "prompt", "prompt": "hello", "workspace": "/etc"})
        err = ws.receive_json()
        assert err["type"] == "error"
        assert "ALLOWED_WORKSPACES" in err["message"]

        # Valid workspace prompt
        ws.send_json({"type": "prompt", "prompt": "hello-antigravity", "workspace": str(ws1)})
        events = []
        while True:
            ev = ws.receive_json()
            events.append(ev)
            if ev["type"] == "done":
                break

        types = [e["type"] for e in events]
        assert "session_created" in types
        assert "chunk" in types
        output = "".join(e.get("text", "") for e in events if e["type"] == "chunk")
        assert "ECHO:hello-antigravity" in output


def test_ws_chat_persists_in_background_after_disconnect_and_replays_on_reconnect(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    # Client 1 starts a multi-step task, gets the first tick, then disconnects!
    session_id = None
    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected
        ws.send_json({"type": "prompt", "prompt": "SLEEP:5", "workspace": str(ws1)})
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                session_id = ev["session_id"]
            if ev["type"] == "chunk" and "tick-1" in ev.get("text", ""):
                break
    assert session_id is not None

    # Wait briefly while disconnected so background task keeps running and finishes
    time.sleep(1.1)

    # Client 2 reconnects and attaches to the same session_id
    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected
        ws.send_json({"type": "attach", "session_id": session_id})
        state_ev = ws.receive_json()
        assert state_ev["type"] == "session_state"
        assert state_ev["session_id"] == session_id
        assert state_ev["status"] == "completed"

        replayed_text = "".join(
            e.get("text", "") for e in state_ev["history"] if e.get("type") == "chunk"
        )
        assert "tick-1" in replayed_text
        assert "finished-background" in replayed_text


def test_ws_chat_cancel_stops_running_task(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected
        ws.send_json({"type": "prompt", "prompt": "SLEEP:50", "workspace": str(ws1)})

        session_id = None
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                session_id = ev["session_id"]
            if ev["type"] == "chunk":
                break

        ws.send_json({"type": "cancel", "session_id": session_id})
        cancelled_seen = False
        for _ in range(10):
            ev = ws.receive_json()
            if ev["type"] == "cancelled":
                cancelled_seen = True
                break
        assert cancelled_seen


# ------------------------------------------------------------------
# 5. MCP Management + Automatic .bak Backups + GitHub Template
# ------------------------------------------------------------------


def test_mcp_crud_github_template_and_automatic_backup(test_env):
    client: TestClient = test_env["client"]
    mcp_path: Path = test_env["mcp_path"]
    bak_path = Path(f"{mcp_path}.bak")

    # Initial GET lists templates including github
    resp = client.get("/api/mcp", headers=AUTH_HEADERS)
    assert resp.status_code == 200
    assert "github" in resp.json()["templates"]
    assert resp.json()["servers"] == {}

    # Add GitHub MCP via preset template
    resp_gh = client.post(
        "/api/mcp",
        headers=AUTH_HEADERS,
        json={"template": "github", "github_token": "ghp_example_token_123"},
    )
    assert resp_gh.status_code == 201
    gh_data = resp_gh.json()
    assert gh_data["name"] == "github"
    assert gh_data["server"]["command"] == "npx"
    assert gh_data["server"]["env"]["GITHUB_PERSONAL_ACCESS_TOKEN"] == "ghp_example_token_123"
    assert mcp_path.exists()

    # Add a second custom MCP server -> must create .bak of previous config!
    resp_custom = client.post(
        "/api/mcp",
        headers=AUTH_HEADERS,
        json={
            "name": "my_local_mcp",
            "command": "node",
            "args": ["/opt/mcp/index.js"],
        },
    )
    assert resp_custom.status_code == 201
    assert resp_custom.json()["backup_created"] == str(bak_path)
    assert bak_path.exists()

    # Verify .bak contains the state BEFORE adding my_local_mcp
    bak_json = json.loads(bak_path.read_text(encoding="utf-8"))
    assert "github" in bak_json["mcpServers"]
    assert "my_local_mcp" not in bak_json["mcpServers"]

    # Delete my_local_mcp -> updates .bak again
    resp_del = client.delete("/api/mcp/my_local_mcp", headers=AUTH_HEADERS)
    assert resp_del.status_code == 200
    assert resp_del.json()["deleted"] == "my_local_mcp"
    assert resp_del.json()["backup_created"] == str(bak_path)

    # Verify final config still has github, without my_local_mcp
    final_servers = client.get("/api/mcp", headers=AUTH_HEADERS).json()["servers"]
    assert list(final_servers.keys()) == ["github"]

    # Deleting non-existent server returns 404
    assert client.delete("/api/mcp/does_not_exist", headers=AUTH_HEADERS).status_code == 404


def test_ws_chat_pty_streaming_mode(tmp_path: Path):
    ws_dir = tmp_path / "pty-project"
    ws_dir.mkdir()
    fake_agy = _make_fake_agy(tmp_path)
    settings = Settings(
        tailscale_host="100.64.10.21",
        port=8765,
        auto_port_fallback=False,
        auth_token=TEST_TOKEN,
        allowed_workspaces=[ws_dir],
        agy_bin=str(fake_agy),
        agy_extra_args=[],
        use_pty=True,
        task_timeout_seconds=10,
        mcp_config_path=tmp_path / "mcp_config.json",
    )
    app = create_app(settings)
    with TestClient(app) as client:
        with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
            ws.receive_json()  # connected
            ws.send_json({"type": "prompt", "prompt": "pty-works", "workspace": str(ws_dir)})
            chunks = []
            while True:
                ev = ws.receive_json()
                if ev["type"] == "chunk":
                    chunks.append(ev["text"])
                if ev["type"] == "done":
                    assert ev["exit_code"] == 0
                    break
            assert "ECHO:pty-works" in "".join(chunks)

