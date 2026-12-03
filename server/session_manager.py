"""Persistent background Antigravity (`agy`) session manager with live streaming, continuity & cancellation."""

from __future__ import annotations

import asyncio
import contextlib
import errno
import json
import os
import pty
import signal
import time
import uuid
from collections import deque
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable

from agy_service import strip_ansi

MAX_HISTORY_EVENTS = 2000
MAX_PERSISTED_SESSIONS = 100
MAX_PERSISTED_EVENTS_PER_SESSION = 400


def _make_title(prompt: str, max_len: int = 72) -> str:
    single_line = " ".join(prompt.strip().split())
    if len(single_line) <= max_len:
        return single_line
    return single_line[: max_len - 1].rstrip() + "…"


def _compact_history(events: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Merge consecutive chunk events on the same stream and deduplicate repeated activity events."""
    compacted: list[dict[str, Any]] = []
    for ev in events:
        ev_type = ev.get("type")
        if (
            ev_type == "chunk"
            and compacted
            and compacted[-1].get("type") == "chunk"
            and compacted[-1].get("stream") == ev.get("stream")
        ):
            compacted[-1] = {
                **compacted[-1],
                "text": str(compacted[-1].get("text", "")) + str(ev.get("text", "")),
                "timestamp": ev.get("timestamp", compacted[-1].get("timestamp")),
            }
        elif (
            ev_type == "activity"
            and compacted
            and compacted[-1].get("type") == "activity"
            and compacted[-1].get("label") == ev.get("label")
            and compacted[-1].get("kind") == ev.get("kind")
        ):
            compacted[-1] = {
                **compacted[-1],
                "state": ev.get("state", compacted[-1].get("state")),
                "detail": ev.get("detail") or compacted[-1].get("detail"),
                "timestamp": ev.get("timestamp", compacted[-1].get("timestamp")),
            }
        else:
            compacted.append(dict(ev))
    return compacted[-MAX_PERSISTED_EVENTS_PER_SESSION:]


def _format_activity_from_step(su: dict[str, Any]) -> dict[str, str] | None:
    """Extract a concise human-readable activity descriptor from a `step_update` payload."""
    step_type = str(su.get("step_type") or su.get("type") or "").strip().lower()
    state = str(su.get("state") or su.get("status") or "active").strip().lower()

    # Ignore pure agent response text steps (handled via text_delta)
    if step_type in {"agent_response", "response", "final_response", "message"}:
        return None

    tool_name = str(
        su.get("tool_name")
        or su.get("tool")
        or su.get("name")
        or (su.get("tool_call") or {}).get("name", "")
        or ""
    ).strip()

    detail = str(
        su.get("summary")
        or su.get("title")
        or su.get("description")
        or su.get("command")
        or su.get("path")
        or su.get("file_path")
        or ""
    ).strip()
    if len(detail) > 140:
        detail = detail[:139].rstrip() + "…"

    if "think" in step_type or "reason" in step_type or su.get("thinking_delta") or su.get("thought"):
        thought_snippet = str(su.get("thought") or su.get("thinking_delta") or detail).strip()
        if len(thought_snippet) > 120:
            thought_snippet = thought_snippet[:119].rstrip() + "…"
        return {
            "kind": "thinking",
            "step_type": step_type or "thinking",
            "state": state,
            "label": "تفكير وتحليل...",
            "detail": thought_snippet,
        }

    if tool_name or "tool" in step_type or "command" in step_type or "file" in step_type or "search" in step_type:
        friendly_tool = tool_name or step_type or "tool"
        label = f"أداة: {friendly_tool}"
        lowered_tool = friendly_tool.lower()
        if "read" in lowered_tool or "view" in lowered_tool:
            label = f"قراءة ملف ({friendly_tool})"
        elif "edit" in lowered_tool or "write" in lowered_tool or "patch" in lowered_tool:
            label = f"تعديل ملف ({friendly_tool})"
        elif "run" in lowered_tool or "bash" in lowered_tool or "command" in lowered_tool or "exec" in lowered_tool:
            label = f"تنفيذ أمر ({friendly_tool})"
        elif "search" in lowered_tool or "grep" in lowered_tool or "find" in lowered_tool:
            label = f"بحث ({friendly_tool})"
        return {
            "kind": "tool",
            "step_type": step_type or "tool_call",
            "state": state,
            "label": label,
            "detail": detail,
        }

    if step_type and detail:
        return {
            "kind": "status",
            "step_type": step_type,
            "state": state,
            "label": step_type.replace("_", " "),
            "detail": detail,
        }

    return None


@dataclass
class ChatSession:
    session_id: str
    workspace: Path
    status: str = "idle"  # idle | running | completed | cancelled | error
    title: str = ""
    agy_conversation_id: str | None = None
    model: str | None = None
    thinking_level: str | None = None
    created_at: float = field(default_factory=time.time)
    updated_at: float = field(default_factory=time.time)
    last_exit_code: int | None = None
    last_input_tokens: int = 0
    total_tokens: int = 0
    turn_count: int = 0
    history: deque[dict[str, Any]] = field(default_factory=lambda: deque(maxlen=MAX_HISTORY_EVENTS))
    subscribers: set[asyncio.Queue[dict[str, Any]]] = field(default_factory=set)
    current_task: asyncio.Task[None] | None = None
    current_process: asyncio.subprocess.Process | None = None

    def to_summary(self) -> dict[str, Any]:
        return {
            "session_id": self.session_id,
            "workspace": str(self.workspace),
            "title": self.title,
            "status": self.status,
            "agy_conversation_id": self.agy_conversation_id,
            "model": self.model,
            "thinking_level": self.thinking_level,
            "created_at": self.created_at,
            "updated_at": self.updated_at,
            "last_exit_code": self.last_exit_code,
            "last_input_tokens": self.last_input_tokens,
            "total_tokens": self.total_tokens,
            "turn_count": self.turn_count,
            "history_count": len(self.history),
            "subscribers": len(self.subscribers),
        }

    def to_state_event(self) -> dict[str, Any]:
        return {
            "type": "session_state",
            "session_id": self.session_id,
            "workspace": str(self.workspace),
            "title": self.title,
            "status": self.status,
            "agy_conversation_id": self.agy_conversation_id,
            "model": self.model,
            "thinking_level": self.thinking_level,
            "last_exit_code": self.last_exit_code,
            "last_input_tokens": self.last_input_tokens,
            "total_tokens": self.total_tokens,
            "turn_count": self.turn_count,
            "history": list(self.history),
        }

    def to_persisted_dict(self) -> dict[str, Any]:
        return {
            "session_id": self.session_id,
            "workspace": str(self.workspace),
            "title": self.title,
            "status": "idle" if self.status == "running" else self.status,
            "agy_conversation_id": self.agy_conversation_id,
            "model": self.model,
            "thinking_level": self.thinking_level,
            "created_at": self.created_at,
            "updated_at": self.updated_at,
            "last_exit_code": self.last_exit_code,
            "last_input_tokens": self.last_input_tokens,
            "total_tokens": self.total_tokens,
            "turn_count": self.turn_count,
            "history": _compact_history(list(self.history)),
        }

    @classmethod
    def from_persisted_dict(cls, data: dict[str, Any]) -> ChatSession | None:
        sid = str(data.get("session_id", "")).strip()
        raw_ws = str(data.get("workspace", "")).strip()
        if not sid or not raw_ws:
            return None
        ws_path = Path(raw_ws).expanduser().resolve()
        raw_history = data.get("history")
        history_deque: deque[dict[str, Any]] = deque(maxlen=MAX_HISTORY_EVENTS)
        if isinstance(raw_history, list):
            for item in raw_history[-MAX_HISTORY_EVENTS:]:
                if isinstance(item, dict):
                    history_deque.append(item)

        saved_status = str(data.get("status") or "idle")
        if saved_status == "running":
            saved_status = "idle"

        return cls(
            session_id=sid,
            workspace=ws_path,
            status=saved_status,
            title=str(data.get("title") or ""),
            agy_conversation_id=data.get("agy_conversation_id") or None,
            model=data.get("model") or None,
            thinking_level=data.get("thinking_level") or None,
            created_at=float(data.get("created_at") or time.time()),
            updated_at=float(data.get("updated_at") or time.time()),
            last_exit_code=data.get("last_exit_code"),
            last_input_tokens=int(data.get("last_input_tokens") or 0),
            total_tokens=int(data.get("total_tokens") or 0),
            turn_count=int(data.get("turn_count") or 0),
            history=history_deque,
        )


TurnCompleteCallback = Callable[
    [ChatSession, str | None, str | None, dict[str, Any] | None],
    None,
]


class SessionManager:
    """Runs `agy` tasks in detached background asyncio tasks with persistent conversation continuity."""

    def __init__(
        self,
        *,
        agy_bin: str,
        agy_extra_args: list[str] | None = None,
        use_pty: bool = True,
        stream_json: bool = True,
        task_timeout_seconds: int = 0,
        sessions_file: Path | None = None,
        on_turn_complete: TurnCompleteCallback | None = None,
    ) -> None:
        self.agy_bin = agy_bin
        self.agy_extra_args = list(agy_extra_args or [])
        self.use_pty = use_pty
        self.stream_json = stream_json
        self.task_timeout_seconds = task_timeout_seconds
        self.sessions_file = sessions_file
        self.on_turn_complete = on_turn_complete
        self._sessions: dict[str, ChatSession] = {}
        self._load_sessions()

    def _load_sessions(self) -> None:
        if not self.sessions_file or not self.sessions_file.exists():
            return
        try:
            raw = json.loads(self.sessions_file.read_text(encoding="utf-8"))
            if not isinstance(raw, list):
                return
            for entry in raw:
                if isinstance(entry, dict):
                    sess = ChatSession.from_persisted_dict(entry)
                    if sess is not None:
                        self._sessions[sess.session_id] = sess
        except (OSError, json.JSONDecodeError):
            pass

    def _persist_sessions(self) -> None:
        if not self.sessions_file:
            return
        try:
            self.sessions_file.parent.mkdir(parents=True, exist_ok=True)
            ordered = sorted(
                self._sessions.values(),
                key=lambda item: item.updated_at,
                reverse=True,
            )[:MAX_PERSISTED_SESSIONS]
            payload = [s.to_persisted_dict() for s in ordered]
            tmp_path = self.sessions_file.with_suffix(".tmp")
            tmp_path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
            tmp_path.replace(self.sessions_file)
        except OSError:
            pass

    def get_session(self, session_id: str) -> ChatSession | None:
        return self._sessions.get(session_id)

    def list_sessions(self, workspace: str | Path | None = None) -> list[dict[str, Any]]:
        target_ws: str | None = None
        if workspace is not None and str(workspace).strip():
            target_ws = str(Path(str(workspace).strip()).expanduser().resolve())

        items = self._sessions.values()
        if target_ws is not None:
            items = [s for s in items if str(s.workspace.resolve()) == target_ws]

        return [
            s.to_summary()
            for s in sorted(items, key=lambda item: item.updated_at, reverse=True)
        ]

    def active_running_count(self) -> int:
        return sum(1 for s in self._sessions.values() if s.status == "running")

    def create_or_get_session(
        self,
        workspace: Path,
        session_id: str | None = None,
    ) -> tuple[ChatSession, bool]:
        resolved_ws = workspace.expanduser().resolve()
        if session_id and session_id in self._sessions:
            existing = self._sessions[session_id]
            if existing.workspace.resolve() != resolved_ws:
                raise ValueError(
                    f"Session '{session_id}' belongs to workspace '{existing.workspace}', "
                    f"not '{resolved_ws}'."
                )
            return existing, False

        new_id = session_id or uuid.uuid4().hex[:12]
        session = ChatSession(session_id=new_id, workspace=resolved_ws)
        self._sessions[new_id] = session
        self._persist_sessions()
        return session, True

    def subscribe(self, session: ChatSession) -> asyncio.Queue[dict[str, Any]]:
        queue: asyncio.Queue[dict[str, Any]] = asyncio.Queue(maxsize=500)
        session.subscribers.add(queue)
        return queue

    def unsubscribe(self, session: ChatSession, queue: asyncio.Queue[dict[str, Any]]) -> None:
        session.subscribers.discard(queue)

    async def _broadcast(self, session: ChatSession, event: dict[str, Any], *, record: bool = True) -> None:
        event.setdefault("timestamp", time.time())
        session.updated_at = event["timestamp"]
        if record:
            session.history.append(event)

        stale: list[asyncio.Queue[dict[str, Any]]] = []
        for queue in list(session.subscribers):
            try:
                queue.put_nowait(event)
            except asyncio.QueueFull:
                with contextlib.suppress(asyncio.QueueEmpty):
                    queue.get_nowait()
                try:
                    queue.put_nowait(event)
                except asyncio.QueueFull:
                    stale.append(queue)
        for q in stale:
            session.subscribers.discard(q)

    async def start_prompt(
        self,
        *,
        session: ChatSession,
        prompt: str,
        extra_args: list[str] | None = None,
        model: str | None = None,
        thinking_level: str | None = None,
    ) -> None:
        cleaned_prompt = prompt.strip()
        if not cleaned_prompt:
            raise ValueError("Prompt cannot be empty.")
        if session.status == "running" and session.current_task and not session.current_task.done():
            raise RuntimeError(
                f"Session '{session.session_id}' already has a running task. Cancel it or start a new session."
            )

        if not session.title:
            session.title = _make_title(cleaned_prompt)
        if model:
            session.model = model
        if thinking_level:
            session.thinking_level = thinking_level

        await self._broadcast(
            session,
            {
                "type": "user_message",
                "session_id": session.session_id,
                "text": cleaned_prompt,
                "model": model or session.model,
                "thinking_level": thinking_level or session.thinking_level,
            },
        )

        session.status = "running"
        session.last_exit_code = None
        await self._broadcast(
            session,
            {
                "type": "status",
                "session_id": session.session_id,
                "status": "running",
            },
        )
        self._persist_sessions()

        # Spawn detached background task so mobile disconnect never kills the running agent
        session.current_task = asyncio.create_task(
            self._run_agy_process(
                session,
                cleaned_prompt,
                extra_args or [],
                model=model or session.model,
                thinking_level=thinking_level or session.thinking_level,
            ),
            name=f"agy-session-{session.session_id}",
        )

    def _build_command(
        self,
        session: ChatSession,
        prompt: str,
        extra_args: list[str],
        *,
        model: str | None = None,
        thinking_level: str | None = None,
    ) -> list[str]:
        cmd = [self.agy_bin, *self.agy_extra_args]
        combined_flags = set(self.agy_extra_args) | set(extra_args)

        if self.stream_json and "--output-format" not in combined_flags:
            cmd.extend(["--output-format", "stream-json"])

        # Resume the native agy conversation so multi-turn chats keep context & prompt caching
        if (
            session.agy_conversation_id
            and "--conversation" not in combined_flags
            and "--resume" not in combined_flags
            and "-r" not in combined_flags
        ):
            cmd.extend(["--conversation", session.agy_conversation_id])

        if model and "--model" not in combined_flags:
            cmd.extend(["--model", model])

        if thinking_level and "--effort" not in combined_flags:
            cmd.extend(["--effort", thinking_level])

        cmd.extend(extra_args)
        cmd.extend(["-p", prompt])
        return cmd

    async def _run_agy_process(
        self,
        session: ChatSession,
        prompt: str,
        extra_args: list[str],
        *,
        model: str | None = None,
        thinking_level: str | None = None,
    ) -> None:
        cmd = self._build_command(
            session,
            prompt,
            extra_args,
            model=model,
            thinking_level=thinking_level,
        )
        env = os.environ.copy()
        env.setdefault("PYTHONUNBUFFERED", "1")
        env.setdefault("TERM", "xterm-256color")

        master_fd: int | None = None
        slave_fd: int | None = None
        turn_meta: dict[str, Any] = {
            "emitted_text_delta": False,
            "usage": None,
        }

        try:
            # Prefer clean PIPE mode when stream-json is enabled so stderr never corrupts NDJSON lines
            use_pty_now = self.use_pty and not self.stream_json and hasattr(pty, "openpty")
            if use_pty_now:
                master_fd, slave_fd = pty.openpty()
                proc = await asyncio.create_subprocess_exec(
                    *cmd,
                    cwd=str(session.workspace),
                    env=env,
                    stdin=slave_fd,
                    stdout=slave_fd,
                    stderr=slave_fd,
                    start_new_session=True,
                )
                os.close(slave_fd)
                slave_fd = None
                session.current_process = proc

                read_coro = self._stream_pty(session, master_fd)
                if self.task_timeout_seconds > 0:
                    await asyncio.wait_for(read_coro, timeout=self.task_timeout_seconds)
                else:
                    await read_coro
                exit_code = await proc.wait()
            else:
                proc = await asyncio.create_subprocess_exec(
                    *cmd,
                    cwd=str(session.workspace),
                    env=env,
                    stdin=asyncio.subprocess.DEVNULL,
                    stdout=asyncio.subprocess.PIPE,
                    stderr=asyncio.subprocess.PIPE,
                    start_new_session=True,
                )
                session.current_process = proc
                stdout_coro = (
                    self._stream_stdout_ndjson(session, proc.stdout, turn_meta)
                    if self.stream_json
                    else self._stream_pipe(session, proc.stdout, "stdout")
                )
                stream_coro = asyncio.gather(
                    stdout_coro,
                    self._stream_stderr_pipe(session, proc.stderr),
                )
                if self.task_timeout_seconds > 0:
                    await asyncio.wait_for(stream_coro, timeout=self.task_timeout_seconds)
                else:
                    await stream_coro
                exit_code = await proc.wait()

            session.last_exit_code = exit_code
            if session.status == "cancelled":
                return

            session.turn_count += 1
            turn_usage = turn_meta.get("usage")
            if isinstance(turn_usage, dict):
                in_tok = int(turn_usage.get("input_tokens") or 0)
                tot_tok = int(turn_usage.get("total_tokens") or 0)
                if in_tok > 0:
                    session.last_input_tokens = in_tok
                elif tot_tok > 0:
                    session.last_input_tokens = tot_tok
                session.total_tokens += max(0, tot_tok)

            if self.on_turn_complete is not None:
                with contextlib.suppress(Exception):
                    self.on_turn_complete(session, model, thinking_level, turn_usage)

            session.status = "completed" if exit_code == 0 else "error"
            await self._broadcast(
                session,
                {
                    "type": "done",
                    "session_id": session.session_id,
                    "agy_conversation_id": session.agy_conversation_id,
                    "exit_code": exit_code,
                    "status": session.status,
                    "usage": turn_usage,
                    "last_input_tokens": session.last_input_tokens,
                    "total_tokens": session.total_tokens,
                    "turn_count": session.turn_count,
                },
            )
            self._persist_sessions()
        except asyncio.CancelledError:
            await self._terminate_process(session.current_process)
            if session.status != "cancelled":
                session.status = "cancelled"
                await self._broadcast(
                    session,
                    {
                        "type": "cancelled",
                        "session_id": session.session_id,
                    },
                )
            self._persist_sessions()
            raise
        except asyncio.TimeoutError:
            await self._terminate_process(session.current_process)
            session.status = "error"
            await self._broadcast(
                session,
                {
                    "type": "error",
                    "session_id": session.session_id,
                    "message": f"Task timed out after {self.task_timeout_seconds}s.",
                },
            )
            self._persist_sessions()
        except FileNotFoundError:
            session.status = "error"
            await self._broadcast(
                session,
                {
                    "type": "error",
                    "session_id": session.session_id,
                    "message": (
                        f"Antigravity CLI binary '{self.agy_bin}' was not found in PATH. "
                        "Install it with: curl -fsSL https://antigravity.google/cli/install.sh | bash"
                    ),
                },
            )
            self._persist_sessions()
        except Exception as exc:
            session.status = "error"
            await self._broadcast(
                session,
                {
                    "type": "error",
                    "session_id": session.session_id,
                    "message": f"Execution failed: {exc}",
                },
            )
            self._persist_sessions()
        finally:
            if slave_fd is not None:
                with contextlib.suppress(OSError):
                    os.close(slave_fd)
            if master_fd is not None:
                with contextlib.suppress(OSError):
                    os.close(master_fd)
            session.current_process = None

    async def _handle_ndjson_line(
        self,
        session: ChatSession,
        raw_line: str,
        turn_meta: dict[str, Any],
    ) -> None:
        stripped = raw_line.strip()
        if not stripped:
            return

        if stripped.startswith("{"):
            try:
                event = json.loads(stripped)
            except json.JSONDecodeError:
                event = None

            if isinstance(event, dict) and "event" in event:
                ev_kind = str(event.get("event", "")).lower()

                # Capture official agy conversation_id for subsequent turns
                top_conv_id = event.get("conversation_id")
                if isinstance(top_conv_id, str) and top_conv_id.strip():
                    session.agy_conversation_id = top_conv_id.strip()

                if ev_kind == "init":
                    init_obj = event.get("init")
                    if isinstance(init_obj, dict):
                        init_model = init_obj.get("model")
                        if isinstance(init_model, str) and init_model.strip() and not session.model:
                            session.model = init_model.strip()
                    return

                if ev_kind == "step_update":
                    su = event.get("step_update")
                    if isinstance(su, dict):
                        su_conv_id = su.get("conversation_id")
                        if isinstance(su_conv_id, str) and su_conv_id.strip():
                            session.agy_conversation_id = su_conv_id.strip()

                        text_delta = su.get("text_delta")
                        if isinstance(text_delta, str) and text_delta:
                            turn_meta["emitted_text_delta"] = True
                            await self._broadcast(
                                session,
                                {
                                    "type": "chunk",
                                    "session_id": session.session_id,
                                    "stream": "stdout",
                                    "text": text_delta,
                                },
                            )
                        else:
                            activity = _format_activity_from_step(su)
                            if activity is not None:
                                sig = (activity["kind"], activity["label"], activity["state"], activity["detail"])
                                if turn_meta.get("last_activity_sig") != sig:
                                    turn_meta["last_activity_sig"] = sig
                                    await self._broadcast(
                                        session,
                                        {
                                            "type": "activity",
                                            "session_id": session.session_id,
                                            **activity,
                                        },
                                    )

                        usage_obj = su.get("usage")
                        if isinstance(usage_obj, dict) and usage_obj.get("total_tokens"):
                            turn_meta["usage"] = usage_obj
                    return

                if ev_kind in {"tool_use", "tool_call", "tool_result", "thinking"}:
                    payload_obj = event.get(ev_kind) if isinstance(event.get(ev_kind), dict) else event
                    activity = _format_activity_from_step(
                        {
                            "step_type": ev_kind,
                            **(payload_obj if isinstance(payload_obj, dict) else {}),
                        }
                    )
                    if activity is not None:
                        sig = (activity["kind"], activity["label"], activity["state"], activity["detail"])
                        if turn_meta.get("last_activity_sig") != sig:
                            turn_meta["last_activity_sig"] = sig
                            await self._broadcast(
                                session,
                                {
                                    "type": "activity",
                                    "session_id": session.session_id,
                                    **activity,
                                },
                            )
                    return

                if ev_kind == "result":
                    res = event.get("result")
                    if isinstance(res, dict):
                        res_conv_id = res.get("conversation_id")
                        if isinstance(res_conv_id, str) and res_conv_id.strip():
                            session.agy_conversation_id = res_conv_id.strip()

                        usage_obj = res.get("usage")
                        if isinstance(usage_obj, dict):
                            turn_meta["usage"] = usage_obj

                        response_text = res.get("response")
                        if (
                            not turn_meta["emitted_text_delta"]
                            and isinstance(response_text, str)
                            and response_text
                        ):
                            turn_meta["emitted_text_delta"] = True
                            await self._broadcast(
                                session,
                                {
                                    "type": "chunk",
                                    "session_id": session.session_id,
                                    "stream": "stdout",
                                    "text": response_text,
                                },
                            )

                        err_text = res.get("error")
                        if isinstance(err_text, str) and err_text.strip():
                            await self._broadcast(
                                session,
                                {
                                    "type": "chunk",
                                    "session_id": session.session_id,
                                    "stream": "stderr",
                                    "text": err_text.strip() + "\n",
                                },
                            )
                    return

                # Ignore other structured protocol events without polluting chat output
                return

        # Plain-text fallback (e.g. non-JSON CLI or test binaries)
        await self._broadcast(
            session,
            {
                "type": "chunk",
                "session_id": session.session_id,
                "stream": "stdout",
                "text": raw_line,
            },
        )

    async def _stream_stdout_ndjson(
        self,
        session: ChatSession,
        stream: asyncio.StreamReader | None,
        turn_meta: dict[str, Any],
    ) -> None:
        if stream is None:
            return
        buffer = ""
        while True:
            chunk = await stream.read(8192)
            if not chunk:
                break
            buffer += chunk.decode("utf-8", errors="replace").replace("\r\n", "\n")
            while "\n" in buffer:
                line, buffer = buffer.split("\n", 1)
                await self._handle_ndjson_line(session, line + "\n", turn_meta)

        if buffer:
            await self._handle_ndjson_line(session, buffer, turn_meta)

    async def _stream_stderr_pipe(
        self,
        session: ChatSession,
        stream: asyncio.StreamReader | None,
    ) -> None:
        if stream is None:
            return
        while True:
            chunk = await stream.read(4096)
            if not chunk:
                break
            text = chunk.decode("utf-8", errors="replace").replace("\r\n", "\n")
            cleaned = strip_ansi(text).strip()
            if not cleaned:
                continue
            await self._broadcast(
                session,
                {
                    "type": "chunk",
                    "session_id": session.session_id,
                    "stream": "stderr",
                    "text": text,
                },
            )

    async def _stream_pipe(
        self,
        session: ChatSession,
        stream: asyncio.StreamReader | None,
        stream_name: str,
    ) -> None:
        if stream is None:
            return
        while True:
            chunk = await stream.read(4096)
            if not chunk:
                break
            text = chunk.decode("utf-8", errors="replace")
            await self._broadcast(
                session,
                {
                    "type": "chunk",
                    "session_id": session.session_id,
                    "stream": stream_name,
                    "text": text,
                },
            )

    async def _stream_pty(self, session: ChatSession, master_fd: int) -> None:
        loop = asyncio.get_running_loop()

        def _read_once() -> bytes:
            try:
                return os.read(master_fd, 4096)
            except OSError as exc:
                if exc.errno == errno.EIO:
                    return b""
                raise

        while True:
            chunk = await loop.run_in_executor(None, _read_once)
            if not chunk:
                break
            text = chunk.decode("utf-8", errors="replace").replace("\r\n", "\n")
            await self._broadcast(
                session,
                {
                    "type": "chunk",
                    "session_id": session.session_id,
                    "stream": "stdout",
                    "text": text,
                },
            )

    async def cancel_session(self, session_id: str) -> bool:
        session = self._sessions.get(session_id)
        if session is None:
            return False

        was_running = session.status == "running" or (
            session.current_task is not None and not session.current_task.done()
        )
        if not was_running:
            return True

        session.status = "cancelled"
        await self._terminate_process(session.current_process)

        if session.current_task and not session.current_task.done():
            session.current_task.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await session.current_task

        await self._broadcast(
            session,
            {
                "type": "cancelled",
                "session_id": session.session_id,
            },
        )
        self._persist_sessions()
        return True

    def rename_session(self, session_id: str, title: str) -> ChatSession | None:
        session = self._sessions.get(session_id)
        if session is None:
            return None
        cleaned = " ".join(title.strip().split())
        if not cleaned:
            raise ValueError("Session title cannot be empty.")
        if len(cleaned) > 120:
            cleaned = cleaned[:119].rstrip() + "…"
        session.title = cleaned
        session.updated_at = time.time()
        self._persist_sessions()
        return session

    async def compact_session(self, session_id: str) -> dict[str, Any]:
        """Run official `agy conversations compact --yes <conv_id>` for an idle session."""
        session = self._sessions.get(session_id)
        if session is None:
            raise KeyError(f"Session '{session_id}' not found.")
        if session.status == "running" and session.current_task and not session.current_task.done():
            raise RuntimeError("Cannot compact a session while a task is actively running.")
        if not session.agy_conversation_id:
            raise ValueError("Session does not have an Antigravity conversation ID yet.")

        proc = await asyncio.create_subprocess_exec(
            self.agy_bin,
            "conversations",
            "compact",
            "--yes",
            session.agy_conversation_id,
            cwd=str(session.workspace),
            stdin=asyncio.subprocess.DEVNULL,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
        try:
            stdout_b, stderr_b = await asyncio.wait_for(proc.communicate(), timeout=30.0)
        except asyncio.TimeoutError:
            proc.kill()
            await proc.wait()
            raise RuntimeError("Compaction timed out after 30s.")

        out_text = (stdout_b.decode("utf-8", errors="replace") + "\n" + stderr_b.decode("utf-8", errors="replace")).strip()
        if proc.returncode != 0:
            raise RuntimeError(out_text or f"agy compact failed with exit code {proc.returncode}")

        # Reduce tracked context size estimate after successful compaction
        session.last_input_tokens = min(session.last_input_tokens, max(0, session.last_input_tokens // 4))
        session.updated_at = time.time()
        self._persist_sessions()
        return {
            "compacted": True,
            "session_id": session.session_id,
            "agy_conversation_id": session.agy_conversation_id,
            "last_input_tokens": session.last_input_tokens,
            "output": out_text,
        }

    async def delete_session(self, session_id: str) -> bool:
        session = self._sessions.get(session_id)
        if session is None:
            return False
        if session.status == "running" or (session.current_task and not session.current_task.done()):
            await self.cancel_session(session_id)
        self._sessions.pop(session_id, None)
        self._persist_sessions()
        return True

    @staticmethod
    async def _terminate_process(proc: asyncio.subprocess.Process | None) -> None:
        if proc is None or proc.returncode is not None:
            return
        try:
            pgid = os.getpgid(proc.pid)
            os.killpg(pgid, signal.SIGTERM)
        except ProcessLookupError:
            return
        except OSError:
            with contextlib.suppress(ProcessLookupError):
                proc.terminate()

        try:
            await asyncio.wait_for(proc.wait(), timeout=3.0)
        except asyncio.TimeoutError:
            try:
                pgid = os.getpgid(proc.pid)
                os.killpg(pgid, signal.SIGKILL)
            except OSError:
                with contextlib.suppress(ProcessLookupError):
                    proc.kill()
            with contextlib.suppress(Exception):
                await proc.wait()

    async def shutdown(self) -> None:
        for session_id in list(self._sessions.keys()):
            await self.cancel_session(session_id)
        self._persist_sessions()
