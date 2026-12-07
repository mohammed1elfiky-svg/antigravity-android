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


def _make_fake_agy(tmp_path: Path, *, support_usage: bool = True) -> Path:
    """Create a mock `agy` executable supporting --version, models, usage --json, stream-json, and -p."""
    script = tmp_path / ("fake_agy.py" if support_usage else "fake_agy_no_usage.py")
    usage_block = """
if len(sys.argv) > 1 and sys.argv[1] == "usage":
    payload = {
        "conversation_id": "",
        "status": "SUCCESS",
        "command": {
            "name": "usage",
            "data": {
                "description": "Shared quota buckets.",
                "groups": [
                    {
                        "name": "Gemini Models",
                        "description": "Gemini 4 Neon, Carbon",
                        "buckets": [
                            {
                                "id": "gemini-weekly",
                                "name": "Weekly Limit Remaining",
                                "description": "Weekly refresh",
                                "window": "weekly",
                                "remaining_fraction": 0.68,
                                "reset_time": "2026-12-08T14:33:29Z",
                            },
                            {
                                "id": "gemini-5h",
                                "name": "Five Hour Limit Remaining",
                                "description": "5h refresh",
                                "window": "5h",
                                "remaining_fraction": 0.97,
                                "reset_time": "2026-12-03T07:10:11Z",
                            },
                        ],
                    },
                    {
                        "name": "Claude and GPT models",
                        "description": "Claude Opus 5.5, Sonnet 5.5",
                        "buckets": [
                            {
                                "id": "3p-weekly",
                                "name": "Weekly Limit Remaining",
                                "window": "weekly",
                                "remaining_fraction": 1.0,
                                "reset_time": "1970-01-01T00:00:00Z",
                            },
                            {
                                "id": "3p-5h",
                                "name": "Five Hour Limit Remaining",
                                "window": "5h",
                                "remaining_fraction": 1.0,
                                "reset_time": "1970-01-01T00:00:00Z",
                            },
                        ],
                    },
                ],
            },
        },
    }
    print(json.dumps(payload), flush=True)
    sys.exit(0)
""" if support_usage else """
if len(sys.argv) > 1 and sys.argv[1] == "usage":
    sys.stderr.write("usage command unavailable\\n")
    sys.exit(1)
"""

    script.write_text(
        f"""#!/usr/bin/env python3
import json, sys, time

if "--version" in sys.argv:
    print("agy 2.0.0-test")
    sys.exit(0)

if len(sys.argv) > 2 and sys.argv[1] == "conversations" and sys.argv[2] == "compact":
    print("Compacted 1 conversation successfully.")
    sys.exit(0)

if len(sys.argv) > 1 and sys.argv[1] == "models":
    print("\\r⠋ Fetching available models...\\rgemini-4-neon-high\tGemini 4 Neon (High)")
    print("gemini-4-neon-low\tGemini 4 Neon (Low)")
    print("gemini-4-neon-xhigh            Gemini 4 Neon (XHigh)")
    print("gemini-pro-orchestrator-neon\tOrchestrator (Neon)")
    print("claude-opus-5-5-medium\tClaude Opus 5.5 (Medium)")
    print("claude-opus-5-5-high           Claude Opus 5.5 (High)")
    sys.exit(0)
{usage_block}

def _flag_value(name):
    if name in sys.argv:
        idx = sys.argv.index(name)
        if idx + 1 < len(sys.argv):
            return sys.argv[idx + 1]
    return None

prompt = sys.argv[-1] if len(sys.argv) > 1 else ""
output_format = _flag_value("--output-format")
conv_id = _flag_value("--conversation")
model = _flag_value("--model")
effort = _flag_value("--effort")

if prompt.startswith("SLEEP:"):
    count = int(prompt.split(":", 1)[1])
    for i in range(1, count + 1):
        print(f"tick-{{i}}", flush=True)
        time.sleep(0.15)
    print("finished-background", flush=True)
    sys.exit(0)

if prompt.startswith("STREAMJSON:"):
    active_conv = conv_id or "agy-conv-abc123"
    print(json.dumps({{"event": "init", "conversation_id": active_conv, "init": {{"model": model or "gemini-4-neon-high"}}}}), flush=True)
    print(json.dumps({{"event": "step_update", "step_update": {{"conversation_id": active_conv, "step_index": 0, "state": "ACTIVE", "step_type": "tool_call", "tool_name": "read_file", "path": "server/main.py"}}}}), flush=True)
    reply = f"CONV={{active_conv}}|RESUMED={{bool(conv_id)}}|MODEL={{model}}|EFFORT={{effort}}|PROMPT={{prompt}}"
    print(json.dumps({{"event": "step_update", "step_update": {{"conversation_id": active_conv, "step_index": 1, "state": "ACTIVE", "step_type": "agent_response", "text_delta": reply}}}}), flush=True)
    print(json.dumps({{"event": "result", "result": {{"conversation_id": active_conv, "status": "SUCCESS", "response": reply, "usage": {{"input_tokens": 500, "output_tokens": 120, "thinking_tokens": 80, "cache_read_tokens": 400 if conv_id else 0, "total_tokens": 700}}}}}}), flush=True)
    sys.exit(0)

print(f"ECHO:{{prompt}}", flush=True)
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
    fake_agy = _make_fake_agy(tmp_path, support_usage=True)
    mcp_path = tmp_path / ".gemini" / "config" / "mcp_config.json"
    data_dir = tmp_path / "bridge_data"

    settings = Settings(
        tailscale_host="100.64.10.20",
        port=8765,
        auto_port_fallback=False,
        auth_token=TEST_TOKEN,
        allowed_workspaces=[ws1, ws2],
        agy_bin=str(fake_agy),
        agy_extra_args=[],
        use_pty=False,
        stream_json=True,
        task_timeout_seconds=10,
        mcp_config_path=mcp_path,
        data_dir=data_dir,
    )
    app = create_app(settings)
    with TestClient(app) as client:
        yield {
            "client": client,
            "ws1": ws1,
            "ws2": ws2,
            "mcp_path": mcp_path,
            "data_dir": data_dir,
            "tmp_path": tmp_path,
            "settings": settings,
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
        ("GET", "/api/models"),
        ("GET", "/api/usage"),
        ("GET", "/api/sessions"),
        ("GET", "/api/mcp"),
        ("POST", "/api/mcp"),
        ("DELETE", "/api/mcp/github"),
        ("GET", "/api/skills"),
        ("POST", "/api/skills"),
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
# 3. Health, Workspaces, Models & Usage Endpoints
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


def test_models_endpoint_parses_models_families_and_thinking_levels(test_env):
    client: TestClient = test_env["client"]
    resp = client.get("/api/models", headers=AUTH_HEADERS)
    assert resp.status_code == 200
    body = resp.json()
    assert body["source"] == "agy_cli"
    assert body["thinking_levels"] == ["low", "medium", "high", "xhigh", "max"]
    model_ids = {m["id"] for m in body["models"]}
    assert "gemini-4-neon-high" in model_ids
    assert "claude-opus-5-5-medium" in model_ids

    families_by_id = {f["id"]: f for f in body["families"]}
    assert "gemini-4-neon" in families_by_id
    assert families_by_id["gemini-4-neon"]["variants"]["low"] == "gemini-4-neon-low"
    assert families_by_id["gemini-4-neon"]["variants"]["xhigh"] == "gemini-4-neon-xhigh"
    assert families_by_id["gemini-4-neon"]["default_model_id"] == "gemini-4-neon-high"


def test_usage_endpoint_returns_live_quota_and_provider_summary(test_env):
    client: TestClient = test_env["client"]
    resp = client.get("/api/usage", headers=AUTH_HEADERS)
    assert resp.status_code == 200
    body = resp.json()
    assert body["source"] == "agy_cli"
    assert body["is_live_quota"] is True
    assert len(body["groups"]) == 2
    assert body["summary"]["group_name"] == "Gemini Models"
    assert body["summary"]["five_hour_remaining_percent"] == 97.0
    assert body["summary"]["weekly_remaining_percent"] == 68.0

    # Selecting a Claude model switches the summary to Claude/GPT quota group
    resp_claude = client.get("/api/usage?model=claude-opus-5-5-high", headers=AUTH_HEADERS)
    assert resp_claude.status_code == 200
    assert resp_claude.json()["summary"]["group_name"] == "Claude and GPT models"
    assert resp_claude.json()["summary"]["five_hour_remaining_percent"] == 100.0


def test_usage_endpoint_falls_back_to_local_5h_and_weekly_tracking(tmp_path: Path):
    ws = tmp_path / "proj"
    ws.mkdir()
    fake_agy = _make_fake_agy(tmp_path, support_usage=False)
    settings = Settings(
        tailscale_host="100.64.10.22",
        port=8765,
        auto_port_fallback=False,
        auth_token=TEST_TOKEN,
        allowed_workspaces=[ws],
        agy_bin=str(fake_agy),
        agy_extra_args=[],
        use_pty=False,
        stream_json=True,
        task_timeout_seconds=10,
        mcp_config_path=tmp_path / "mcp.json",
        data_dir=tmp_path / "data",
    )
    app = create_app(settings)
    with TestClient(app) as client:
        with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws_conn:
            ws_conn.receive_json()  # connected
            ws_conn.send_json({"type": "prompt", "prompt": "STREAMJSON:count-me", "workspace": str(ws)})
            while True:
                ev = ws_conn.receive_json()
                if ev["type"] == "done":
                    break

        resp = client.get("/api/usage", headers=AUTH_HEADERS)
        assert resp.status_code == 200
        body = resp.json()
        assert body["source"] == "local_tracking"
        assert body["is_live_quota"] is False
        assert body["local_tracking"]["five_hour_window"]["requests"] == 1
        assert body["local_tracking"]["five_hour_window"]["total_tokens"] == 700
        assert body["local_tracking"]["weekly_window"]["requests"] == 1
        assert body["local_tracking"]["weekly_window"]["total_tokens"] == 700


# ------------------------------------------------------------------
# 4. WebSocket Continuity, Model/Thinking Flags & Workspace Isolation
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


def test_ws_chat_resumes_agy_conversation_and_passes_model_and_thinking_level(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected

        # Turn 1: pass family/model + thinking_level -> resolves to gemini-4-neon-xhigh + --effort xhigh
        ws.send_json(
            {
                "type": "prompt",
                "prompt": "STREAMJSON:turn1",
                "workspace": str(ws1),
                "model": "gemini-4-neon-high",
                "thinking_level": "xhigh",
            }
        )
        session_id = None
        turn1_chunks = []
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                session_id = ev["session_id"]
            elif ev["type"] == "chunk":
                turn1_chunks.append(ev["text"])
            elif ev["type"] == "done":
                assert ev["agy_conversation_id"] == "agy-conv-abc123"
                break

        turn1_out = "".join(turn1_chunks)
        assert "RESUMED=False" in turn1_out
        assert "MODEL=gemini-4-neon-xhigh" in turn1_out
        assert "EFFORT=xhigh" in turn1_out
        assert session_id is not None

        # Turn 2 in the SAME session MUST pass --conversation agy-conv-abc123!
        ws.send_json(
            {
                "type": "prompt",
                "prompt": "STREAMJSON:turn2",
                "workspace": str(ws1),
                "session_id": session_id,
                "model": "gemini-4-neon-low",
                "thinking_level": "low",
            }
        )
        turn2_chunks = []
        while True:
            ev = ws.receive_json()
            if ev["type"] == "chunk":
                turn2_chunks.append(ev["text"])
            elif ev["type"] == "done":
                assert ev["agy_conversation_id"] == "agy-conv-abc123"
                break

        turn2_out = "".join(turn2_chunks)
        assert "CONV=agy-conv-abc123" in turn2_out
        assert "RESUMED=True" in turn2_out
        assert "MODEL=gemini-4-neon-low" in turn2_out
        assert "EFFORT=low" in turn2_out

    # Local usage tracker recorded both turns
    usage = client.get("/api/usage", headers=AUTH_HEADERS).json()
    assert usage["local_tracking"]["five_hour_window"]["requests"] == 2
    assert usage["local_tracking"]["five_hour_window"]["total_tokens"] == 1400


def test_sessions_are_isolated_per_workspace(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]
    ws2: Path = test_env["ws2"]

    sid_alpha = None
    sid_beta = None

    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected

        # Create session in ws1
        ws.send_json({"type": "prompt", "prompt": "alpha task", "workspace": str(ws1)})
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                sid_alpha = ev["session_id"]
            if ev["type"] == "done":
                break

        # Create session in ws2
        ws.send_json({"type": "prompt", "prompt": "beta task", "workspace": str(ws2)})
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                sid_beta = ev["session_id"]
            if ev["type"] == "done":
                break

        # Attempting to reuse ws1's session_id inside ws2 is rejected
        ws.send_json(
            {
                "type": "prompt",
                "prompt": "cross-workspace attempt",
                "workspace": str(ws2),
                "session_id": sid_alpha,
            }
        )
        err = ws.receive_json()
        assert err["type"] == "error"
        assert "belongs to workspace" in err["message"]

    assert sid_alpha is not None and sid_beta is not None

    # GET /api/sessions?workspace=ws1 returns ONLY alpha's sessions
    resp1 = client.get("/api/sessions", params={"workspace": str(ws1)}, headers=AUTH_HEADERS)
    assert resp1.status_code == 200
    ids1 = [s["session_id"] for s in resp1.json()["sessions"]]
    assert ids1 == [sid_alpha]
    assert resp1.json()["sessions"][0]["title"] == "alpha task"

    # GET /api/sessions?workspace=ws2 returns ONLY beta's sessions
    resp2 = client.get("/api/sessions", params={"workspace": str(ws2)}, headers=AUTH_HEADERS)
    assert resp2.status_code == 200
    ids2 = [s["session_id"] for s in resp2.json()["sessions"]]
    assert ids2 == [sid_beta]

    # Disallowed workspace query returns 403
    resp_bad = client.get("/api/sessions", params={"workspace": "/etc"}, headers=AUTH_HEADERS)
    assert resp_bad.status_code == 403


def test_ws_chat_persists_in_background_after_disconnect_and_replays_on_reconnect(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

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

    time.sleep(1.1)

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

    resp = client.get("/api/mcp", headers=AUTH_HEADERS)
    assert resp.status_code == 200
    assert "github" in resp.json()["templates"]
    assert resp.json()["servers"] == {}

    resp_gh = client.post(
        "/api/mcp",
        headers=AUTH_HEADERS,
        json={"template": "github", "github_token": "ghp_example_token_123"},
    )
    assert resp_gh.status_code == 201
    gh_data = resp_gh.json()
    assert gh_data["name"] == "github"
    assert gh_data["server"]["command"] == "npx"
    # API response masks sensitive tokens while disk config preserves the real token
    assert "••••" in gh_data["server"]["env"]["GITHUB_PERSONAL_ACCESS_TOKEN"]
    assert mcp_path.exists()
    disk_cfg = json.loads(mcp_path.read_text(encoding="utf-8"))
    assert disk_cfg["mcpServers"]["github"]["env"]["GITHUB_PERSONAL_ACCESS_TOKEN"] == "ghp_example_token_123"

    # PATCH /api/mcp/github toggles disabled while preserving the real token on disk
    resp_patch = client.patch("/api/mcp/github", headers=AUTH_HEADERS, json={"disabled": True})
    assert resp_patch.status_code == 200
    assert resp_patch.json()["server"]["disabled"] is True
    disk_after_patch = json.loads(mcp_path.read_text(encoding="utf-8"))
    assert disk_after_patch["mcpServers"]["github"]["disabled"] is True
    assert disk_after_patch["mcpServers"]["github"]["env"]["GITHUB_PERSONAL_ACCESS_TOKEN"] == "ghp_example_token_123"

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

    bak_json = json.loads(bak_path.read_text(encoding="utf-8"))
    assert "github" in bak_json["mcpServers"]
    assert "my_local_mcp" not in bak_json["mcpServers"]

    resp_del = client.delete("/api/mcp/my_local_mcp", headers=AUTH_HEADERS)
    assert resp_del.status_code == 200
    assert resp_del.json()["deleted"] == "my_local_mcp"
    assert resp_del.json()["backup_created"] == str(bak_path)

    final_servers = client.get("/api/mcp", headers=AUTH_HEADERS).json()["servers"]
    assert list(final_servers.keys()) == ["github"]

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
        stream_json=False,
        task_timeout_seconds=10,
        mcp_config_path=tmp_path / "mcp_config.json",
        data_dir=tmp_path / "bridge_data",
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


def test_ws_emits_live_activity_supports_detach_and_blocks_client_extra_args(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected

        # Reject client-supplied extra_args
        ws.send_json(
            {
                "type": "prompt",
                "prompt": "test",
                "workspace": str(ws1),
                "extra_args": ["--dangerously-skip-permissions"],
            }
        )
        err = ws.receive_json()
        assert err["type"] == "error"
        assert "extra_args" in err["message"]

        # Stream JSON emits activity event for tool_call
        ws.send_json({"type": "prompt", "prompt": "STREAMJSON:activity-test", "workspace": str(ws1)})
        activities = []
        session_id = None
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                session_id = ev["session_id"]
            elif ev["type"] == "activity":
                activities.append(ev)
            elif ev["type"] == "done":
                break
        assert session_id is not None
        assert len(activities) >= 1
        assert activities[0]["kind"] == "tool"
        assert "read_file" in activities[0]["label"]

        # Explicit detach succeeds without breaking session state
        ws.send_json({"type": "detach"})
        detached = ws.receive_json()
        assert detached["type"] == "detached"
        assert detached["session_id"] == session_id


def test_sessions_rename_delete_and_cancel_completed_session(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    session_id = None
    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()  # connected
        ws.send_json({"type": "prompt", "prompt": "initial task", "workspace": str(ws1)})
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                session_id = ev["session_id"]
            elif ev["type"] == "done":
                break

    assert session_id is not None

    # Cancelling an already completed session must NOT overwrite its status to cancelled
    cancel_resp = client.post(f"/api/sessions/{session_id}/cancel", headers=AUTH_HEADERS)
    assert cancel_resp.status_code == 200
    sessions_after_cancel = client.get("/api/sessions", params={"workspace": str(ws1)}, headers=AUTH_HEADERS).json()["sessions"]
    assert sessions_after_cancel[0]["status"] == "completed"

    # Rename session via PATCH
    rename_resp = client.patch(
        f"/api/sessions/{session_id}",
        headers=AUTH_HEADERS,
        json={"title": "مهمة تطوير الجسر"},
    )
    assert rename_resp.status_code == 200
    assert rename_resp.json()["session"]["title"] == "مهمة تطوير الجسر"

    # Delete session via DELETE
    del_resp = client.delete(f"/api/sessions/{session_id}", headers=AUTH_HEADERS)
    assert del_resp.status_code == 200
    assert del_resp.json()["deleted"] is True

    remaining = client.get("/api/sessions", params={"workspace": str(ws1)}, headers=AUTH_HEADERS).json()["sessions"]
    assert remaining == []
    assert client.delete(f"/api/sessions/{session_id}", headers=AUTH_HEADERS).status_code == 404


def test_skills_crud_templates_workspace_scope_and_toggle(test_env):
    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    # List initially empty with built-in templates
    resp0 = client.get("/api/skills", params={"workspace": str(ws1)}, headers=AUTH_HEADERS)
    assert resp0.status_code == 200
    assert resp0.json()["skills"] == []
    assert "code-review" in resp0.json()["templates"]

    # Install a global skill from preset template
    resp_tpl = client.post(
        "/api/skills",
        headers=AUTH_HEADERS,
        json={"template": "code-review", "scope": "global"},
    )
    assert resp_tpl.status_code == 201
    assert resp_tpl.json()["skill"]["name"] == "code-review"
    assert resp_tpl.json()["skill"]["scope"] == "global"
    assert resp_tpl.json()["skill"]["enabled"] is True

    # Create a custom workspace-scoped skill
    resp_ws = client.post(
        "/api/skills",
        headers=AUTH_HEADERS,
        json={
            "name": "deploy-staging",
            "description": "Use when deploying project-alpha to staging.",
            "content": "# Deploy Staging\n\n1. Run pytest\n2. Push tag",
            "scope": "workspace",
            "workspace": str(ws1),
        },
    )
    assert resp_ws.status_code == 201
    skill_file = ws1 / ".agents" / "skills" / "deploy-staging" / "SKILL.md"
    assert skill_file.exists()

    # Toggle workspace skill off -> renames to SKILL.md.disabled
    resp_toggle = client.patch(
        "/api/skills/workspace/deploy-staging",
        headers=AUTH_HEADERS,
        json={"enabled": False, "workspace": str(ws1)},
    )
    assert resp_toggle.status_code == 200
    assert resp_toggle.json()["skill"]["enabled"] is False
    assert not skill_file.exists()
    assert (ws1 / ".agents" / "skills" / "deploy-staging" / "SKILL.md.disabled").exists()

    # List returns both skills
    listed = client.get("/api/skills", params={"workspace": str(ws1)}, headers=AUTH_HEADERS).json()["skills"]
    assert {s["name"] for s in listed} == {"code-review", "deploy-staging"}

    # Reject disallowed workspace
    bad_ws = client.get("/api/skills", params={"workspace": "/etc"}, headers=AUTH_HEADERS)
    assert bad_ws.status_code == 403

    # Delete custom skill
    del_resp = client.delete(
        "/api/skills/workspace/deploy-staging",
        params={"workspace": str(ws1)},
        headers=AUTH_HEADERS,
    )
    assert del_resp.status_code == 200
    assert del_resp.json()["deleted"] == "deploy-staging"
    assert not (ws1 / ".agents" / "skills" / "deploy-staging").exists()


def test_uploads_and_session_compaction_and_context_tracking(test_env):
    import base64

    client: TestClient = test_env["client"]
    ws1: Path = test_env["ws1"]

    # 1. Upload image/file into allowed workspace
    raw_content = b"fake-png-image-bytes-12345"
    up_resp = client.post(
        "/api/uploads",
        headers=AUTH_HEADERS,
        json={
            "filename": "../../evil screenshot!.png",
            "mime_type": "image/png",
            "content_base64": base64.b64encode(raw_content).decode("ascii"),
            "workspace": str(ws1),
        },
    )
    assert up_resp.status_code == 201
    up_data = up_resp.json()
    saved_path = Path(up_data["path"])
    assert saved_path.exists()
    assert saved_path.read_bytes() == raw_content
    assert saved_path.parent == (ws1 / ".antigravity-uploads")
    assert ".." not in up_data["filename"]

    # Disallowed workspace upload -> 403
    bad_up = client.post(
        "/api/uploads",
        headers=AUTH_HEADERS,
        json={
            "filename": "test.txt",
            "content_base64": base64.b64encode(b"hi").decode("ascii"),
            "workspace": "/etc",
        },
    )
    assert bad_up.status_code == 403

    # 2. Run STREAMJSON turn -> tracks last_input_tokens and turn_count, then compact
    session_id = None
    with client.websocket_connect("/ws/chat", headers=AUTH_HEADERS) as ws:
        ws.receive_json()
        ws.send_json({"type": "prompt", "prompt": "STREAMJSON:context-check", "workspace": str(ws1)})
        while True:
            ev = ws.receive_json()
            if ev["type"] == "session_created":
                session_id = ev["session_id"]
            elif ev["type"] == "done":
                assert ev["last_input_tokens"] == 500
                assert ev["turn_count"] == 1
                break

    assert session_id is not None
    compact_resp = client.post(f"/api/sessions/{session_id}/compact", headers=AUTH_HEADERS)
    assert compact_resp.status_code == 200
    assert compact_resp.json()["compacted"] is True
    assert compact_resp.json()["last_input_tokens"] <= 125


def test_create_new_workspace_endpoint(test_env):
    client: TestClient = test_env["client"]
    resp = client.post(
        "/api/workspaces",
        headers=AUTH_HEADERS,
        json={"name": "my-new-app", "init_git": True},
    )
    assert resp.status_code == 201
    body = resp.json()
    assert body["workspace"]["name"] == "my-new-app"
    assert body["workspace"]["exists"] is True
    assert body["workspace"]["is_git_repo"] is True
    assert any(w["name"] == "my-new-app" for w in body["workspaces"])

    # Invalid name rejected
    bad = client.post("/api/workspaces", headers=AUTH_HEADERS, json={"name": "../hack"})
    assert bad.status_code == 400


def test_github_url_normalization_and_validation():
    from github_manager import GitHubError, normalize_github_repo

    assert normalize_github_repo("octocat/hello-world") == (
        "octocat",
        "hello-world",
        "https://github.com/octocat/hello-world.git",
    )
    assert normalize_github_repo("https://github.com/octocat/hello-world/") == (
        "octocat",
        "hello-world",
        "https://github.com/octocat/hello-world.git",
    )
    assert normalize_github_repo("git@github.com:octocat/hello-world.git") == (
        "octocat",
        "hello-world",
        "https://github.com/octocat/hello-world.git",
    )

    for bad_url in [
        "--upload-pack=evil",
        "https://evil.example.com/a/b",
        "../secret/repo",
        "not-a-repo",
    ]:
        with pytest.raises(GitHubError):
            normalize_github_repo(bad_url)


def test_github_import_create_and_publish_endpoints(test_env, tmp_path):
    import subprocess

    client: TestClient = test_env["client"]
    app = client.app
    gh = app.state.github_manager

    # Auth required on GitHub endpoints
    assert client.get("/api/github/status").status_code == 401
    assert client.get("/api/github/repos").status_code == 401
    assert client.post("/api/workspaces/import-github", json={"repo_url": "a/b"}).status_code == 401
    assert client.post("/api/workspaces/publish-github", json={"workspace": "/tmp"}).status_code == 401

    # Mock GitHub status & repos list
    async def fake_status():
        return {"authenticated": True, "username": "octocat", "avatar_url": None, "source": "gh"}

    async def fake_list_repos(**kwargs):
        existing_names = kwargs.get("existing_names") or set()
        return {
            "authenticated": True,
            "username": "octocat",
            "source": "gh",
            "count": 1,
            "repos": [
                {
                    "name": "demo-repo",
                    "full_name": "octocat/demo-repo",
                    "description": "Demo project",
                    "html_url": "https://github.com/octocat/demo-repo",
                    "clone_url": "https://github.com/octocat/demo-repo.git",
                    "private": False,
                    "default_branch": "main",
                    "language": "Python",
                    "updated_at": "2026-12-07T00:00:00Z",
                    "already_imported": "demo-repo" in existing_names,
                }
            ],
        }

    # Create a real local bare repo to test actual git clone & push flows safely offline
    bare_origin = tmp_path / "bare-demo-repo.git"
    subprocess.run(["git", "init", "--bare", str(bare_origin)], check=True, capture_output=True)

    async def fake_clone_repo(*, repo_url: str, target_dir, branch=None):
        subprocess.run(["git", "clone", str(bare_origin), str(target_dir)], check=True, capture_output=True)
        return "https://github.com/octocat/demo-repo.git"

    bare_published = tmp_path / "bare-published.git"
    subprocess.run(["git", "init", "--bare", str(bare_published)], check=True, capture_output=True)

    async def fake_create_remote_repo(*, name: str, private: bool = True, description: str = ""):
        return {
            "name": name,
            "full_name": f"octocat/{name}",
            "html_url": f"https://github.com/octocat/{name}",
            "clone_url": str(bare_published),
            "private": private,
        }

    gh.get_status = fake_status
    gh.list_repos = fake_list_repos
    gh.clone_repo = fake_clone_repo
    gh.create_remote_repo = fake_create_remote_repo

    # 1. GET /api/github/status & /api/github/repos
    st = client.get("/api/github/status", headers=AUTH_HEADERS)
    assert st.status_code == 200
    assert st.json()["username"] == "octocat"

    repos_resp = client.get("/api/github/repos", headers=AUTH_HEADERS)
    assert repos_resp.status_code == 200
    assert repos_resp.json()["repos"][0]["already_imported"] is False

    # 2. POST /api/workspaces/import-github
    imp = client.post(
        "/api/workspaces/import-github",
        headers=AUTH_HEADERS,
        json={"repo_url": "octocat/demo-repo"},
    )
    assert imp.status_code == 201
    imp_body = imp.json()
    assert imp_body["workspace"]["name"] == "demo-repo"
    assert imp_body["workspace"]["is_git_repo"] is True
    assert imp_body["github_url"] == "https://github.com/octocat/demo-repo"

    # Duplicate import rejected
    dup = client.post(
        "/api/workspaces/import-github",
        headers=AUTH_HEADERS,
        json={"repo_url": "octocat/demo-repo"},
    )
    assert dup.status_code == 400

    # Path traversal in folder_name rejected
    bad_folder = client.post(
        "/api/workspaces/import-github",
        headers=AUTH_HEADERS,
        json={"repo_url": "octocat/demo-repo", "folder_name": "../escape"},
    )
    assert bad_folder.status_code == 400

    # Now repos list marks demo-repo as already_imported
    repos_after = client.get("/api/github/repos", headers=AUTH_HEADERS)
    assert repos_after.json()["repos"][0]["already_imported"] is True

    # 3. POST /api/workspaces with create_github_repo=True
    created_gh = client.post(
        "/api/workspaces",
        headers=AUTH_HEADERS,
        json={
            "name": "brand-new-gh-app",
            "init_git": True,
            "create_github_repo": True,
            "github_private": True,
            "github_description": "Created from phone",
        },
    )
    assert created_gh.status_code == 201
    cbody = created_gh.json()
    assert cbody["workspace"]["name"] == "brand-new-gh-app"
    assert cbody["workspace"]["is_git_repo"] is True
    assert cbody["workspace"]["git_remote_url"] == str(bare_published)
    assert cbody["github_url"] == "https://github.com/octocat/brand-new-gh-app"

    # 4. POST /api/workspaces/publish-github on an existing local workspace
    local_only = client.post(
        "/api/workspaces",
        headers=AUTH_HEADERS,
        json={"name": "local-only-app", "init_git": False},
    )
    assert local_only.status_code == 201
    local_ws_path = local_only.json()["workspace"]["path"]

    bare_published_2 = tmp_path / "bare-published-2.git"
    subprocess.run(["git", "init", "--bare", str(bare_published_2)], check=True, capture_output=True)

    async def fake_create_remote_repo_2(*, name: str, private: bool = True, description: str = ""):
        return {
            "name": name,
            "full_name": f"octocat/{name}",
            "html_url": f"https://github.com/octocat/{name}",
            "clone_url": str(bare_published_2),
            "private": private,
        }

    gh.create_remote_repo = fake_create_remote_repo_2

    pub = client.post(
        "/api/workspaces/publish-github",
        headers=AUTH_HEADERS,
        json={"workspace": local_ws_path, "private": False, "description": "Published!"},
    )
    assert pub.status_code == 200
    pub_body = pub.json()
    assert pub_body["workspace"]["is_git_repo"] is True
    assert pub_body["workspace"]["git_remote_url"] == str(bare_published_2)
    assert pub_body["github_url"] == "https://github.com/octocat/local-only-app"

    # Publishing outside ALLOWED_WORKSPACES rejected with 403
    forbidden_pub = client.post(
        "/api/workspaces/publish-github",
        headers=AUTH_HEADERS,
        json={"workspace": "/etc"},
    )
    assert forbidden_pub.status_code == 403
