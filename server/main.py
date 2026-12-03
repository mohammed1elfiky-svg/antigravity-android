"""Antigravity Server Bridge — Tailscale-only FastAPI + WebSocket bridge for Android clients."""

from __future__ import annotations

import asyncio
import contextlib
import shutil
import subprocess
import sys
import time
from contextlib import asynccontextmanager
from dataclasses import asdict
from typing import Any

import uvicorn
from fastapi import Depends, FastAPI, HTTPException, Query, WebSocket, WebSocketDisconnect, status
from pydantic import BaseModel, Field

from agy_service import AgyService
from auth import authenticate_websocket, require_bearer_auth
from config import Settings, resolve_available_port, validate_tailscale_host
from mcp_manager import McpConfigError, McpManager
from session_manager import ChatSession, SessionManager
from workspaces import list_allowed_workspaces, validate_workspace_path

SERVER_VERSION = "1.1.0"


class McpServerUpsertRequest(BaseModel):
    name: str | None = Field(default=None, description="Unique MCP server name")
    template: str | None = Field(default=None, description="Optional preset template (e.g. 'github')")
    command: str | None = Field(default=None, description="Executable command for stdio MCP server")
    args: list[str] | None = Field(default=None, description="Arguments passed to command")
    env: dict[str, str] | None = Field(default=None, description="Environment variables for MCP server")
    url: str | None = Field(default=None, description="Remote HTTP MCP server URL")
    headers: dict[str, str] | None = Field(default=None, description="Custom headers for remote MCP server")
    github_token: str | None = Field(default=None, description="Shortcut token when template='github'")
    disabled: bool | None = Field(default=None, description="Optionally disable server without deleting")


def _probe_agy_binary(agy_bin: str) -> dict[str, Any]:
    resolved = shutil.which(agy_bin)
    if not resolved:
        return {"available": False, "path": None, "version": None}

    version: str | None = None
    try:
        proc = subprocess.run(
            [resolved, "--version"],
            capture_output=True,
            text=True,
            timeout=3,
            check=False,
        )
        out = (proc.stdout or proc.stderr or "").strip()
        if out:
            version = out.splitlines()[0]
    except subprocess.SubprocessError:
        pass

    return {"available": True, "path": resolved, "version": version}


def create_app(settings: Settings | None = None) -> FastAPI:
    app_settings = settings or Settings.from_env()
    started_at = time.time()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        yield
        await app.state.session_manager.shutdown()

    app = FastAPI(
        title="Antigravity Server Bridge",
        version=SERVER_VERSION,
        description="Tailscale-isolated bridge connecting Antigravity Android app to Antigravity CLI (agy).",
        lifespan=lifespan,
    )

    agy_service = AgyService(
        agy_bin=app_settings.agy_bin,
        data_dir=app_settings.data_dir,
    )

    def _on_turn_complete(
        session: ChatSession,
        model: str | None,
        thinking_level: str | None,
        usage: dict[str, Any] | None,
    ) -> None:
        agy_service.local_tracker.record(
            session_id=session.session_id,
            workspace=str(session.workspace),
            model=model or session.model,
            thinking_level=thinking_level or session.thinking_level,
            usage=usage,
        )
        agy_service.invalidate_usage_cache()

    app.state.settings = app_settings
    app.state.started_at = started_at
    app.state.agy_service = agy_service
    app.state.session_manager = SessionManager(
        agy_bin=app_settings.agy_bin,
        agy_extra_args=app_settings.agy_extra_args,
        use_pty=app_settings.use_pty,
        stream_json=app_settings.stream_json,
        task_timeout_seconds=app_settings.task_timeout_seconds,
        sessions_file=app_settings.data_dir / "sessions.json",
        on_turn_complete=_on_turn_complete,
    )
    app.state.mcp_manager = McpManager(app_settings.mcp_config_path)

    # ------------------------------------------------------------------
    # 1. Health Endpoint
    # ------------------------------------------------------------------
    @app.get("/api/health", dependencies=[Depends(require_bearer_auth)])
    async def health() -> dict[str, Any]:
        agy_info = _probe_agy_binary(app.state.settings.agy_bin)
        mgr: SessionManager = app.state.session_manager
        return {
            "status": "ok",
            "version": SERVER_VERSION,
            "tailscale_host": app.state.settings.tailscale_host,
            "port": app.state.settings.port,
            "uptime_seconds": round(time.time() - app.state.started_at, 2),
            "agy": agy_info,
            "active_tasks": mgr.active_running_count(),
            "total_sessions": len(mgr.list_sessions()),
        }

    # ------------------------------------------------------------------
    # 2. Allowed Workspaces Endpoint
    # ------------------------------------------------------------------
    @app.get("/api/workspaces", dependencies=[Depends(require_bearer_auth)])
    async def workspaces() -> dict[str, Any]:
        items = list_allowed_workspaces(app.state.settings.allowed_workspaces)
        return {
            "count": len(items),
            "workspaces": [asdict(item) for item in items],
        }

    # ------------------------------------------------------------------
    # 3. Models & Thinking Levels Endpoint
    # ------------------------------------------------------------------
    @app.get("/api/models", dependencies=[Depends(require_bearer_auth)])
    async def get_models(refresh: bool = Query(default=False)) -> dict[str, Any]:
        svc: AgyService = app.state.agy_service
        return await svc.get_models(refresh=refresh)

    # ------------------------------------------------------------------
    # 4. Account Quota & Local Usage Endpoint (5-Hour + Weekly)
    # ------------------------------------------------------------------
    @app.get("/api/usage", dependencies=[Depends(require_bearer_auth)])
    async def get_usage(
        refresh: bool = Query(default=False),
        model: str | None = Query(default=None),
    ) -> dict[str, Any]:
        svc: AgyService = app.state.agy_service
        return await svc.get_usage(refresh=refresh, model=model)

    # ------------------------------------------------------------------
    # 5. Workspace-Scoped Persistent Chat Sessions & Live WebSocket
    # ------------------------------------------------------------------
    @app.get("/api/sessions", dependencies=[Depends(require_bearer_auth)])
    async def list_sessions(
        workspace: str | None = Query(default=None, description="Optional workspace path filter"),
    ) -> dict[str, Any]:
        mgr: SessionManager = app.state.session_manager
        if workspace and workspace.strip():
            try:
                ws_path = validate_workspace_path(workspace, app.state.settings.allowed_workspaces)
            except PermissionError as exc:
                raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail=str(exc))
            except ValueError as exc:
                raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
            return {
                "workspace": str(ws_path),
                "sessions": mgr.list_sessions(workspace=ws_path),
            }
        return {
            "workspace": None,
            "sessions": mgr.list_sessions(),
        }

    @app.post("/api/sessions/{session_id}/cancel", dependencies=[Depends(require_bearer_auth)])
    async def cancel_session_http(session_id: str) -> dict[str, Any]:
        mgr: SessionManager = app.state.session_manager
        cancelled = await mgr.cancel_session(session_id)
        if not cancelled:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")
        return {"cancelled": True, "session_id": session_id}

    @app.websocket("/ws/chat")
    async def ws_chat(websocket: WebSocket) -> None:
        if not await authenticate_websocket(websocket):
            return

        await websocket.accept()
        mgr: SessionManager = app.state.session_manager
        svc: AgyService = app.state.agy_service
        agy_info = _probe_agy_binary(app.state.settings.agy_bin)

        initial_ws_param = websocket.query_params.get("workspace")
        initial_ws_filter = None
        if initial_ws_param and initial_ws_param.strip():
            with contextlib.suppress(ValueError, PermissionError):
                initial_ws_filter = validate_workspace_path(
                    initial_ws_param,
                    app.state.settings.allowed_workspaces,
                )

        await websocket.send_json(
            {
                "type": "connected",
                "server_version": SERVER_VERSION,
                "agy_available": agy_info["available"],
                "workspace": str(initial_ws_filter) if initial_ws_filter else None,
                "sessions": mgr.list_sessions(workspace=initial_ws_filter),
            }
        )

        attached_session: ChatSession | None = None
        attached_queue: asyncio.Queue[dict[str, Any]] | None = None
        forwarder_task: asyncio.Task[None] | None = None

        async def _detach_current() -> None:
            nonlocal attached_session, attached_queue, forwarder_task
            if forwarder_task is not None:
                forwarder_task.cancel()
                with contextlib.suppress(asyncio.CancelledError):
                    await forwarder_task
                forwarder_task = None
            if attached_session is not None and attached_queue is not None:
                mgr.unsubscribe(attached_session, attached_queue)
            attached_session = None
            attached_queue = None

        async def _attach_to(session: ChatSession, *, send_replay: bool = True) -> None:
            nonlocal attached_session, attached_queue, forwarder_task
            if attached_session is not None and attached_session.session_id == session.session_id:
                if send_replay:
                    await websocket.send_json(session.to_state_event())
                return

            await _detach_current()
            queue = mgr.subscribe(session)
            attached_session = session
            attached_queue = queue

            if send_replay:
                await websocket.send_json(session.to_state_event())

            async def _forward_events() -> None:
                while True:
                    event = await queue.get()
                    await websocket.send_json(event)

            forwarder_task = asyncio.create_task(_forward_events())

        # Optional auto-attach via query param: /ws/chat?session_id=abc
        initial_sid = websocket.query_params.get("session_id")
        if initial_sid:
            existing = mgr.get_session(initial_sid)
            if existing:
                await _attach_to(existing, send_replay=True)

        try:
            while True:
                payload = await websocket.receive_json()
                if not isinstance(payload, dict):
                    await websocket.send_json({"type": "error", "message": "Expected JSON object."})
                    continue

                msg_type = str(payload.get("type", "")).strip().lower()

                if msg_type == "ping":
                    await websocket.send_json({"type": "pong", "timestamp": time.time()})

                elif msg_type == "list_sessions":
                    ws_filter_raw = payload.get("workspace")
                    ws_filter = None
                    if ws_filter_raw is not None and str(ws_filter_raw).strip():
                        try:
                            ws_filter = validate_workspace_path(
                                str(ws_filter_raw),
                                app.state.settings.allowed_workspaces,
                            )
                        except (ValueError, PermissionError) as exc:
                            await websocket.send_json({"type": "error", "message": str(exc)})
                            continue
                    await websocket.send_json(
                        {
                            "type": "sessions",
                            "workspace": str(ws_filter) if ws_filter else None,
                            "sessions": mgr.list_sessions(workspace=ws_filter),
                        }
                    )

                elif msg_type == "attach":
                    sid = str(payload.get("session_id", "")).strip()
                    target = mgr.get_session(sid)
                    if target is None:
                        await websocket.send_json(
                            {"type": "error", "message": f"Session '{sid}' not found."}
                        )
                    else:
                        await _attach_to(target, send_replay=True)

                elif msg_type == "cancel":
                    sid = str(
                        payload.get("session_id")
                        or (attached_session.session_id if attached_session else "")
                    ).strip()
                    if not sid:
                        await websocket.send_json(
                            {"type": "error", "message": "No session_id provided to cancel."}
                        )
                    else:
                        found = await mgr.cancel_session(sid)
                        if not found:
                            await websocket.send_json(
                                {"type": "error", "message": f"Session '{sid}' not found."}
                            )

                elif msg_type == "prompt":
                    prompt_text = str(payload.get("prompt", ""))
                    requested_ws = payload.get("workspace")
                    requested_sid = payload.get("session_id")
                    requested_model = payload.get("model")
                    requested_level = payload.get("thinking_level") or payload.get("effort")
                    extra_args = payload.get("extra_args")
                    if extra_args is not None and not isinstance(extra_args, list):
                        await websocket.send_json(
                            {"type": "error", "message": "extra_args must be a list."}
                        )
                        continue

                    try:
                        resolved_model, resolved_level = await svc.resolve_selection(
                            str(requested_model) if requested_model is not None else None,
                            str(requested_level) if requested_level is not None else None,
                        )

                        session: ChatSession
                        sid_str = str(requested_sid).strip() if requested_sid else None
                        existing = mgr.get_session(sid_str) if sid_str else None
                        if existing is not None:
                            if requested_ws is not None and str(requested_ws).strip():
                                ws_path = validate_workspace_path(
                                    str(requested_ws),
                                    app.state.settings.allowed_workspaces,
                                )
                                if existing.workspace.resolve() != ws_path.resolve():
                                    raise ValueError(
                                        f"Session '{sid_str}' belongs to workspace '{existing.workspace}', "
                                        f"not '{ws_path}'."
                                    )
                            session = existing
                            created = False
                        else:
                            ws_path = validate_workspace_path(
                                str(requested_ws) if requested_ws is not None else None,
                                app.state.settings.allowed_workspaces,
                            )
                            session, created = mgr.create_or_get_session(
                                workspace=ws_path,
                                session_id=sid_str,
                            )

                        await _attach_to(session, send_replay=not created)
                        if created:
                            await websocket.send_json(
                                {
                                    "type": "session_created",
                                    "session_id": session.session_id,
                                    "workspace": str(session.workspace),
                                    "model": resolved_model,
                                    "thinking_level": resolved_level,
                                }
                            )

                        await mgr.start_prompt(
                            session=session,
                            prompt=prompt_text,
                            extra_args=[str(a) for a in (extra_args or [])],
                            model=resolved_model,
                            thinking_level=resolved_level,
                        )
                    except (ValueError, PermissionError, RuntimeError) as exc:
                        await websocket.send_json({"type": "error", "message": str(exc)})

                else:
                    await websocket.send_json(
                        {
                            "type": "error",
                            "message": (
                                f"Unknown message type '{msg_type}'. "
                                "Supported: prompt, attach, cancel, list_sessions, ping."
                            ),
                        }
                    )
        except WebSocketDisconnect:
            # Detach subscriber ONLY — background agy task continues running uninterrupted!
            await _detach_current()
        except Exception:
            await _detach_current()

    # ------------------------------------------------------------------
    # 6. MCP Servers Management Endpoints (~/.gemini/config/mcp_config.json)
    # ------------------------------------------------------------------
    @app.get("/api/mcp", dependencies=[Depends(require_bearer_auth)])
    async def get_mcp_servers() -> dict[str, Any]:
        mcp: McpManager = app.state.mcp_manager
        try:
            return mcp.list_servers()
        except McpConfigError as exc:
            raise HTTPException(status_code=status.HTTP_500_INTERNAL_SERVER_ERROR, detail=str(exc))

    @app.post("/api/mcp", status_code=status.HTTP_201_CREATED, dependencies=[Depends(require_bearer_auth)])
    async def upsert_mcp_server(body: McpServerUpsertRequest) -> dict[str, Any]:
        mcp: McpManager = app.state.mcp_manager
        try:
            return mcp.upsert_server(
                name=body.name,
                template=body.template,
                command=body.command,
                args=body.args,
                env=body.env,
                url=body.url,
                headers=body.headers,
                github_token=body.github_token,
                disabled=body.disabled,
            )
        except McpConfigError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))

    @app.delete("/api/mcp/{name}", dependencies=[Depends(require_bearer_auth)])
    async def delete_mcp_server(name: str) -> dict[str, Any]:
        mcp: McpManager = app.state.mcp_manager
        try:
            return mcp.delete_server(name)
        except McpConfigError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
        except KeyError as exc:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail=str(exc))

    return app


def run() -> None:
    """Load Tailscale-validated config, verify port availability, and start Uvicorn."""
    try:
        settings = Settings.from_env(require_tailscale_host=True)
        host = validate_tailscale_host(settings.tailscale_host)
        port = resolve_available_port(
            host=host,
            preferred_port=settings.port,
            allow_fallback=settings.auto_port_fallback,
        )
    except Exception as exc:
        print(f"[ERROR] Failed to start Antigravity Server Bridge: {exc}", file=sys.stderr)
        sys.exit(1)

    if port != settings.port:
        print(
            f"[WARN] Port {settings.port} was occupied; binding to available port {port} instead.",
            file=sys.stderr,
        )
        settings = Settings(
            tailscale_host=host,
            port=port,
            auto_port_fallback=settings.auto_port_fallback,
            auth_token=settings.auth_token,
            allowed_workspaces=settings.allowed_workspaces,
            agy_bin=settings.agy_bin,
            agy_extra_args=settings.agy_extra_args,
            use_pty=settings.use_pty,
            stream_json=settings.stream_json,
            task_timeout_seconds=settings.task_timeout_seconds,
            mcp_config_path=settings.mcp_config_path,
            data_dir=settings.data_dir,
        )

    app = create_app(settings)
    print(f"[INFO] Starting Antigravity Server Bridge on http://{host}:{port} (Tailscale-only)")
    uvicorn.run(app, host=host, port=port, log_level="info")


if __name__ == "__main__":
    run()
