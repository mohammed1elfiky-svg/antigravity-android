"""Antigravity Server Bridge — Tailscale-only FastAPI + WebSocket bridge for Android clients."""

from __future__ import annotations

import asyncio
import base64
import binascii
import contextlib
import re
import shutil
import sys
import time
from contextlib import asynccontextmanager
from dataclasses import asdict
from pathlib import Path
from typing import Any

import uvicorn
from fastapi import Depends, FastAPI, HTTPException, Query, WebSocket, WebSocketDisconnect, status
from pydantic import BaseModel, Field

from agy_service import AgyService
from auth import authenticate_websocket, require_bearer_auth
from config import Settings, resolve_available_port, validate_tailscale_host
from github_manager import GitHubError, GitHubManager, normalize_github_repo
from mcp_manager import McpConfigError, McpManager
from session_manager import ChatSession, SessionManager
from skills_manager import SkillConfigError, SkillsManager
from workspaces import (
    create_new_workspace,
    list_allowed_workspaces_async,
    register_workspace,
    resolve_new_workspace_target,
    validate_workspace_path,
)

SERVER_VERSION = "1.6.0"
AGY_PROBE_CACHE_TTL_SECONDS = 60.0
MAX_UPLOAD_BYTES = 20 * 1024 * 1024  # 20 MB
SAFE_UPLOAD_NAME_RE = re.compile(r"[^a-zA-Z0-9._-]+")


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


class McpServerPatchRequest(BaseModel):
    command: str | None = Field(default=None, description="Updated command for stdio MCP server")
    args: list[str] | None = Field(default=None, description="Updated args list")
    env: dict[str, str] | None = Field(default=None, description="Updated env map")
    url: str | None = Field(default=None, description="Updated remote HTTP MCP server URL")
    headers: dict[str, str] | None = Field(default=None, description="Updated headers map")
    disabled: bool | None = Field(default=None, description="Enable/disable server without deleting")


class SessionRenameRequest(BaseModel):
    title: str = Field(..., min_length=1, max_length=120, description="New human-readable session title")


class UploadFileRequest(BaseModel):
    filename: str = Field(..., min_length=1, max_length=200, description="Original filename")
    mime_type: str | None = Field(default=None, description="Optional MIME type")
    content_base64: str = Field(..., min_length=1, description="Base64-encoded file bytes")
    workspace: str | None = Field(default=None, description="Target workspace directory")


class CreateWorkspaceRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=64, description="New project folder name")
    init_git: bool = Field(default=True, description="Initialize a git repository inside the new folder")
    create_github_repo: bool = Field(default=False, description="Also create a GitHub repo and push initial commit")
    github_private: bool = Field(default=True, description="Create GitHub repo as private when create_github_repo=true")
    github_description: str = Field(default="", max_length=350, description="Optional GitHub repository description")


class ImportGithubWorkspaceRequest(BaseModel):
    repo_url: str = Field(..., min_length=3, max_length=300, description="GitHub repo URL or owner/repo")
    folder_name: str | None = Field(default=None, max_length=64, description="Optional custom local folder name")
    branch: str | None = Field(default=None, max_length=120, description="Optional branch to clone")


class PublishGithubWorkspaceRequest(BaseModel):
    workspace: str = Field(..., min_length=1, description="Existing workspace path to publish to GitHub")
    repo_name: str | None = Field(default=None, max_length=64, description="Optional GitHub repo name (defaults to folder name)")
    private: bool = Field(default=True, description="Whether the new GitHub repository should be private")
    description: str = Field(default="", max_length=350, description="Optional GitHub repository description")


class SkillUpsertRequest(BaseModel):
    name: str | None = Field(default=None, description="Lowercase hyphenated skill name")
    template: str | None = Field(default=None, description="Optional preset template name")
    description: str | None = Field(default=None, description="When Antigravity should trigger this skill")
    content: str | None = Field(default=None, description="Markdown instructions body")
    scope: str = Field(default="global", description="'global' or 'workspace'")
    workspace: str | None = Field(default=None, description="Required when scope='workspace'")
    enabled: bool = Field(default=True, description="Whether skill is active")


class SkillPatchRequest(BaseModel):
    description: str | None = Field(default=None, description="Updated trigger description")
    content: str | None = Field(default=None, description="Updated Markdown instructions")
    enabled: bool | None = Field(default=None, description="Enable/disable skill without deleting")
    workspace: str | None = Field(default=None, description="Required when scope='workspace'")


async def _probe_agy_binary_async(agy_bin: str) -> dict[str, Any]:
    resolved = shutil.which(agy_bin)
    if not resolved:
        return {"available": False, "path": None, "version": None}

    version: str | None = None
    try:
        proc = await asyncio.create_subprocess_exec(
            resolved,
            "--version",
            stdin=asyncio.subprocess.DEVNULL,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
        try:
            stdout_b, stderr_b = await asyncio.wait_for(proc.communicate(), timeout=3.0)
        except asyncio.TimeoutError:
            proc.kill()
            await proc.wait()
            return {"available": True, "path": resolved, "version": None}
        out = (
            stdout_b.decode("utf-8", errors="replace")
            or stderr_b.decode("utf-8", errors="replace")
        ).strip()
        if out:
            version = out.splitlines()[0]
    except OSError:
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
    app.state.agy_probe_cache = None
    app.state.agy_probe_cache_at = 0.0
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
    app.state.skills_manager = SkillsManager(app_settings.mcp_config_path.parent / "skills")
    app.state.github_manager = GitHubManager(app_settings.mcp_config_path)

    async def _get_agy_info(force: bool = False) -> dict[str, Any]:
        now = time.time()
        if (
            not force
            and app.state.agy_probe_cache is not None
            and (now - app.state.agy_probe_cache_at) < AGY_PROBE_CACHE_TTL_SECONDS
        ):
            return app.state.agy_probe_cache
        info = await _probe_agy_binary_async(app.state.settings.agy_bin)
        app.state.agy_probe_cache = info
        app.state.agy_probe_cache_at = now
        return info

    # ------------------------------------------------------------------
    # 1. Health Endpoint
    # ------------------------------------------------------------------
    @app.get("/api/health", dependencies=[Depends(require_bearer_auth)])
    async def health(refresh: bool = Query(default=False)) -> dict[str, Any]:
        agy_info = await _get_agy_info(force=refresh)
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
        items = await list_allowed_workspaces_async(app.state.settings.allowed_workspaces)
        return {
            "count": len(items),
            "workspaces": [asdict(item) for item in items],
        }

    @app.post("/api/workspaces", status_code=status.HTTP_201_CREATED, dependencies=[Depends(require_bearer_auth)])
    async def create_workspace_http(body: CreateWorkspaceRequest) -> dict[str, Any]:
        env_file = Path(__file__).resolve().parent / ".env"
        gh: GitHubManager = app.state.github_manager
        github_url: str | None = None

        # Validate local target before creating a remote GitHub repo so we don't leave orphans
        if body.create_github_repo:
            try:
                resolve_new_workspace_target(body.name, app.state.settings.allowed_workspaces)
            except ValueError as exc:
                raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
            try:
                remote_repo = await gh.create_remote_repo(
                    name=body.name.strip(),
                    private=body.github_private,
                    description=body.github_description,
                )
            except GitHubError as exc:
                raise HTTPException(status_code=exc.status_code, detail=str(exc))
            github_url = remote_repo.get("html_url")
            remote_clone_url = remote_repo.get("clone_url") or ""
        else:
            remote_clone_url = ""

        try:
            created = await create_new_workspace(
                name=body.name,
                allowed=app.state.settings.allowed_workspaces,
                init_git=body.init_git or body.create_github_repo,
                env_file=env_file if env_file.is_file() else None,
            )
        except ValueError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))

        if body.create_github_repo and remote_clone_url:
            try:
                await gh.ensure_git_and_push(
                    workspace_path=Path(created.path),
                    clone_url=remote_clone_url,
                    project_name=created.name,
                )
                created = await register_workspace(
                    Path(created.path),
                    app.state.settings.allowed_workspaces,
                    env_file=env_file if env_file.is_file() else None,
                )
            except GitHubError as exc:
                raise HTTPException(status_code=exc.status_code, detail=str(exc))

        items = await list_allowed_workspaces_async(app.state.settings.allowed_workspaces)
        return {
            "workspace": asdict(created),
            "workspaces": [asdict(item) for item in items],
            "github_url": github_url,
        }

    # ------------------------------------------------------------------
    # 2b. GitHub Integration (Status, List Repos, Import, Publish)
    # ------------------------------------------------------------------
    @app.get("/api/github/status", dependencies=[Depends(require_bearer_auth)])
    async def github_status() -> dict[str, Any]:
        gh: GitHubManager = app.state.github_manager
        return await gh.get_status()

    @app.get("/api/github/repos", dependencies=[Depends(require_bearer_auth)])
    async def github_repos(
        query: str = Query(default="", max_length=120),
        page: int = Query(default=1, ge=1, le=20),
        per_page: int = Query(default=40, ge=1, le=100),
    ) -> dict[str, Any]:
        gh: GitHubManager = app.state.github_manager
        existing_ws = await list_allowed_workspaces_async(app.state.settings.allowed_workspaces)
        existing_names = {w.name for w in existing_ws}
        existing_remotes = {w.git_remote_url for w in existing_ws if w.git_remote_url}
        try:
            return await gh.list_repos(
                query=query,
                page=page,
                per_page=per_page,
                existing_names=existing_names,
                existing_remotes=existing_remotes,
            )
        except GitHubError as exc:
            raise HTTPException(status_code=exc.status_code, detail=str(exc))

    @app.post(
        "/api/workspaces/import-github",
        status_code=status.HTTP_201_CREATED,
        dependencies=[Depends(require_bearer_auth)],
    )
    async def import_github_workspace_http(body: ImportGithubWorkspaceRequest) -> dict[str, Any]:
        gh: GitHubManager = app.state.github_manager
        env_file = Path(__file__).resolve().parent / ".env"
        try:
            _, repo_name, _ = normalize_github_repo(body.repo_url)
        except GitHubError as exc:
            raise HTTPException(status_code=exc.status_code, detail=str(exc))

        desired_name = (body.folder_name or repo_name).strip()
        try:
            target = resolve_new_workspace_target(desired_name, app.state.settings.allowed_workspaces)
        except ValueError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))

        try:
            clone_url = await gh.clone_repo(
                repo_url=body.repo_url,
                target_dir=target,
                branch=body.branch,
            )
        except GitHubError as exc:
            if target.exists():
                shutil.rmtree(target, ignore_errors=True)
            raise HTTPException(status_code=exc.status_code, detail=str(exc))

        imported = await register_workspace(
            target,
            app.state.settings.allowed_workspaces,
            env_file=env_file if env_file.is_file() else None,
        )
        items = await list_allowed_workspaces_async(app.state.settings.allowed_workspaces)
        return {
            "workspace": asdict(imported),
            "workspaces": [asdict(item) for item in items],
            "github_url": clone_url.removesuffix(".git"),
        }

    @app.post("/api/workspaces/publish-github", dependencies=[Depends(require_bearer_auth)])
    async def publish_github_workspace_http(body: PublishGithubWorkspaceRequest) -> dict[str, Any]:
        gh: GitHubManager = app.state.github_manager
        env_file = Path(__file__).resolve().parent / ".env"
        try:
            ws_path = validate_workspace_path(body.workspace, app.state.settings.allowed_workspaces)
        except PermissionError as exc:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail=str(exc))
        except ValueError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))

        repo_name = (body.repo_name or ws_path.name).strip()
        try:
            remote_repo = await gh.create_remote_repo(
                name=repo_name,
                private=body.private,
                description=body.description,
            )
            await gh.ensure_git_and_push(
                workspace_path=ws_path,
                clone_url=remote_repo["clone_url"],
                project_name=repo_name,
            )
        except GitHubError as exc:
            raise HTTPException(status_code=exc.status_code, detail=str(exc))

        updated_ws = await register_workspace(
            ws_path,
            app.state.settings.allowed_workspaces,
            env_file=env_file if env_file.is_file() else None,
        )
        items = await list_allowed_workspaces_async(app.state.settings.allowed_workspaces)
        return {
            "workspace": asdict(updated_ws),
            "workspaces": [asdict(item) for item in items],
            "github_url": remote_repo.get("html_url"),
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

    @app.patch("/api/sessions/{session_id}", dependencies=[Depends(require_bearer_auth)])
    async def rename_session_http(session_id: str, body: SessionRenameRequest) -> dict[str, Any]:
        mgr: SessionManager = app.state.session_manager
        try:
            updated = mgr.rename_session(session_id, body.title)
        except ValueError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
        if updated is None:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")
        return {"session": updated.to_summary()}

    @app.delete("/api/sessions/{session_id}", dependencies=[Depends(require_bearer_auth)])
    async def delete_session_http(session_id: str) -> dict[str, Any]:
        mgr: SessionManager = app.state.session_manager
        deleted = await mgr.delete_session(session_id)
        if not deleted:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")
        return {"deleted": True, "session_id": session_id}

    @app.post("/api/sessions/{session_id}/compact", dependencies=[Depends(require_bearer_auth)])
    async def compact_session_http(session_id: str) -> dict[str, Any]:
        mgr: SessionManager = app.state.session_manager
        try:
            return await mgr.compact_session(session_id)
        except KeyError as exc:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail=str(exc))
        except ValueError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
        except RuntimeError as exc:
            raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail=str(exc))

    # ------------------------------------------------------------------
    # 5b. Safe Image & File Upload Endpoint for Chat Attachments
    # ------------------------------------------------------------------
    @app.post("/api/uploads", status_code=status.HTTP_201_CREATED, dependencies=[Depends(require_bearer_auth)])
    async def upload_attachment(body: UploadFileRequest) -> dict[str, Any]:
        try:
            raw_bytes = base64.b64decode(body.content_base64, validate=True)
        except (binascii.Error, ValueError):
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid base64 payload.")

        if len(raw_bytes) > MAX_UPLOAD_BYTES:
            raise HTTPException(
                status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                detail=f"File exceeds maximum allowed size of {MAX_UPLOAD_BYTES // (1024 * 1024)} MB.",
            )

        if body.workspace and body.workspace.strip():
            try:
                ws_path = validate_workspace_path(body.workspace, app.state.settings.allowed_workspaces)
            except PermissionError as exc:
                raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail=str(exc))
            except ValueError as exc:
                raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
            upload_dir = ws_path / ".antigravity-uploads"
        else:
            upload_dir = app.state.settings.data_dir / "uploads"

        upload_dir.mkdir(parents=True, exist_ok=True)
        base_name = Path(body.filename).name
        safe_name = SAFE_UPLOAD_NAME_RE.sub("_", base_name).strip("._") or "attachment.bin"
        stamped_name = f"{int(time.time() * 1000)}_{safe_name}"
        dest = (upload_dir / stamped_name).resolve()
        dest.relative_to(upload_dir.resolve())
        dest.write_bytes(raw_bytes)

        return {
            "path": str(dest),
            "filename": safe_name,
            "size_bytes": len(raw_bytes),
            "mime_type": body.mime_type or "application/octet-stream",
        }

    @app.websocket("/ws/chat")
    async def ws_chat(websocket: WebSocket) -> None:
        if not await authenticate_websocket(websocket):
            return

        await websocket.accept()
        mgr: SessionManager = app.state.session_manager
        svc: AgyService = app.state.agy_service
        agy_info = await _get_agy_info()
        send_lock = asyncio.Lock()

        async def _ws_send(data: dict[str, Any]) -> bool:
            try:
                async with send_lock:
                    await websocket.send_json(data)
                return True
            except Exception:
                return False

        initial_ws_param = websocket.query_params.get("workspace")
        initial_ws_filter = None
        if initial_ws_param and initial_ws_param.strip():
            with contextlib.suppress(ValueError, PermissionError):
                initial_ws_filter = validate_workspace_path(
                    initial_ws_param,
                    app.state.settings.allowed_workspaces,
                )

        await _ws_send(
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
                    await _ws_send(session.to_state_event())
                return

            await _detach_current()
            queue = mgr.subscribe(session)
            attached_session = session
            attached_queue = queue

            if send_replay:
                await _ws_send(session.to_state_event())

            async def _forward_events() -> None:
                while True:
                    event = await queue.get()
                    ok = await _ws_send(event)
                    if not ok:
                        break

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
                    await _ws_send({"type": "error", "message": "Expected JSON object."})
                    continue

                msg_type = str(payload.get("type", "")).strip().lower()

                if msg_type == "ping":
                    await _ws_send({"type": "pong", "timestamp": time.time()})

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
                            await _ws_send({"type": "error", "message": str(exc)})
                            continue
                    await _ws_send(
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
                        await _ws_send(
                            {"type": "error", "message": f"Session '{sid}' not found."}
                        )
                    else:
                        await _attach_to(target, send_replay=True)

                elif msg_type == "detach":
                    previous_sid = attached_session.session_id if attached_session else None
                    await _detach_current()
                    await _ws_send({"type": "detached", "session_id": previous_sid})

                elif msg_type == "cancel":
                    sid = str(
                        payload.get("session_id")
                        or (attached_session.session_id if attached_session else "")
                    ).strip()
                    if not sid:
                        await _ws_send(
                            {"type": "error", "message": "No session_id provided to cancel."}
                        )
                    else:
                        found = await mgr.cancel_session(sid)
                        if not found:
                            await _ws_send(
                                {"type": "error", "message": f"Session '{sid}' not found."}
                            )

                elif msg_type == "prompt":
                    prompt_text = str(payload.get("prompt", ""))
                    requested_ws = payload.get("workspace")
                    requested_sid = payload.get("session_id")
                    requested_model = payload.get("model")
                    requested_level = payload.get("thinking_level") or payload.get("effort")

                    if payload.get("extra_args"):
                        await _ws_send(
                            {
                                "type": "error",
                                "message": "Client-supplied extra_args are disabled for security. Configure AGY_EXTRA_ARGS on the server.",
                            }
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
                            await _ws_send(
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
                            extra_args=[],
                            model=resolved_model,
                            thinking_level=resolved_level,
                        )
                    except (ValueError, PermissionError, RuntimeError) as exc:
                        await _ws_send({"type": "error", "message": str(exc)})

                else:
                    await _ws_send(
                        {
                            "type": "error",
                            "message": (
                                f"Unknown message type '{msg_type}'. "
                                "Supported: prompt, attach, detach, cancel, list_sessions, ping."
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

    @app.patch("/api/mcp/{name}", dependencies=[Depends(require_bearer_auth)])
    async def patch_mcp_server(name: str, body: McpServerPatchRequest) -> dict[str, Any]:
        mcp: McpManager = app.state.mcp_manager
        try:
            return mcp.patch_server(
                name,
                command=body.command,
                args=body.args,
                env=body.env,
                url=body.url,
                headers=body.headers,
                disabled=body.disabled,
            )
        except McpConfigError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
        except KeyError as exc:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail=str(exc))

    @app.delete("/api/mcp/{name}", dependencies=[Depends(require_bearer_auth)])
    async def delete_mcp_server(name: str) -> dict[str, Any]:
        mcp: McpManager = app.state.mcp_manager
        try:
            return mcp.delete_server(name)
        except McpConfigError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
        except KeyError as exc:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail=str(exc))

    # ------------------------------------------------------------------
    # 7. Antigravity Skills Endpoints (~/.gemini/config/skills & .agents/skills)
    # ------------------------------------------------------------------
    def _resolve_optional_workspace(raw_ws: str | None):
        if not raw_ws or not raw_ws.strip():
            return None
        try:
            return validate_workspace_path(raw_ws, app.state.settings.allowed_workspaces)
        except PermissionError as exc:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail=str(exc))
        except ValueError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))

    @app.get("/api/skills", dependencies=[Depends(require_bearer_auth)])
    async def list_skills(workspace: str | None = Query(default=None)) -> dict[str, Any]:
        sm: SkillsManager = app.state.skills_manager
        ws_path = _resolve_optional_workspace(workspace)
        return sm.list_skills(workspace=ws_path)

    @app.post("/api/skills", status_code=status.HTTP_201_CREATED, dependencies=[Depends(require_bearer_auth)])
    async def upsert_skill(body: SkillUpsertRequest) -> dict[str, Any]:
        sm: SkillsManager = app.state.skills_manager
        ws_path = _resolve_optional_workspace(body.workspace)
        try:
            return sm.upsert_skill(
                name=body.name,
                template=body.template,
                description=body.description,
                content=body.content,
                scope=body.scope,
                workspace=ws_path,
                enabled=body.enabled,
            )
        except SkillConfigError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))

    @app.patch("/api/skills/{scope}/{name}", dependencies=[Depends(require_bearer_auth)])
    async def patch_skill(scope: str, name: str, body: SkillPatchRequest) -> dict[str, Any]:
        sm: SkillsManager = app.state.skills_manager
        ws_path = _resolve_optional_workspace(body.workspace)
        try:
            return sm.patch_skill(
                scope=scope,
                name=name,
                workspace=ws_path,
                description=body.description,
                content=body.content,
                enabled=body.enabled,
            )
        except SkillConfigError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc))
        except KeyError as exc:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail=str(exc))

    @app.delete("/api/skills/{scope}/{name}", dependencies=[Depends(require_bearer_auth)])
    async def delete_skill(
        scope: str,
        name: str,
        workspace: str | None = Query(default=None),
    ) -> dict[str, Any]:
        sm: SkillsManager = app.state.skills_manager
        ws_path = _resolve_optional_workspace(workspace)
        try:
            return sm.delete_skill(scope=scope, name=name, workspace=ws_path)
        except SkillConfigError as exc:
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
