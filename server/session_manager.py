"""Persistent background Antigravity (`agy`) session manager with live streaming & cancellation."""

from __future__ import annotations

import asyncio
import contextlib
import errno
import os
import pty
import signal
import time
import uuid
from collections import deque
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

MAX_HISTORY_EVENTS = 2000


@dataclass
class ChatSession:
    session_id: str
    workspace: Path
    status: str = "idle"  # idle | running | completed | cancelled | error
    created_at: float = field(default_factory=time.time)
    updated_at: float = field(default_factory=time.time)
    last_exit_code: int | None = None
    history: deque[dict[str, Any]] = field(default_factory=lambda: deque(maxlen=MAX_HISTORY_EVENTS))
    subscribers: set[asyncio.Queue[dict[str, Any]]] = field(default_factory=set)
    current_task: asyncio.Task[None] | None = None
    current_process: asyncio.subprocess.Process | None = None

    def to_summary(self) -> dict[str, Any]:
        return {
            "session_id": self.session_id,
            "workspace": str(self.workspace),
            "status": self.status,
            "created_at": self.created_at,
            "updated_at": self.updated_at,
            "last_exit_code": self.last_exit_code,
            "history_count": len(self.history),
            "subscribers": len(self.subscribers),
        }

    def to_state_event(self) -> dict[str, Any]:
        return {
            "type": "session_state",
            "session_id": self.session_id,
            "workspace": str(self.workspace),
            "status": self.status,
            "last_exit_code": self.last_exit_code,
            "history": list(self.history),
        }


class SessionManager:
    """Runs `agy` tasks in detached background asyncio tasks that survive client disconnects."""

    def __init__(
        self,
        *,
        agy_bin: str,
        agy_extra_args: list[str] | None = None,
        use_pty: bool = True,
        task_timeout_seconds: int = 0,
    ) -> None:
        self.agy_bin = agy_bin
        self.agy_extra_args = list(agy_extra_args or [])
        self.use_pty = use_pty
        self.task_timeout_seconds = task_timeout_seconds
        self._sessions: dict[str, ChatSession] = {}

    def get_session(self, session_id: str) -> ChatSession | None:
        return self._sessions.get(session_id)

    def list_sessions(self) -> list[dict[str, Any]]:
        return [
            s.to_summary()
            for s in sorted(self._sessions.values(), key=lambda item: item.updated_at, reverse=True)
        ]

    def active_running_count(self) -> int:
        return sum(1 for s in self._sessions.values() if s.status == "running")

    def create_or_get_session(self, workspace: Path, session_id: str | None = None) -> tuple[ChatSession, bool]:
        if session_id and session_id in self._sessions:
            return self._sessions[session_id], False
        new_id = session_id or uuid.uuid4().hex[:12]
        session = ChatSession(session_id=new_id, workspace=workspace)
        self._sessions[new_id] = session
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
                # Drop oldest message so a slow mobile connection never blocks background execution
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
    ) -> None:
        cleaned_prompt = prompt.strip()
        if not cleaned_prompt:
            raise ValueError("Prompt cannot be empty.")
        if session.status == "running" and session.current_task and not session.current_task.done():
            raise RuntimeError(
                f"Session '{session.session_id}' already has a running task. Cancel it or start a new session."
            )

        await self._broadcast(
            session,
            {
                "type": "user_message",
                "session_id": session.session_id,
                "text": cleaned_prompt,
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

        # Spawn detached background task so mobile disconnect never kills the running agent
        session.current_task = asyncio.create_task(
            self._run_agy_process(session, cleaned_prompt, extra_args or []),
            name=f"agy-session-{session.session_id}",
        )

    def _build_command(self, prompt: str, extra_args: list[str]) -> list[str]:
        return [self.agy_bin, *self.agy_extra_args, *extra_args, "-p", prompt]

    async def _run_agy_process(
        self,
        session: ChatSession,
        prompt: str,
        extra_args: list[str],
    ) -> None:
        cmd = self._build_command(prompt, extra_args)
        env = os.environ.copy()
        env.setdefault("PYTHONUNBUFFERED", "1")
        env.setdefault("TERM", "xterm-256color")

        master_fd: int | None = None
        slave_fd: int | None = None

        try:
            if self.use_pty and hasattr(pty, "openpty"):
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
                stream_coro = asyncio.gather(
                    self._stream_pipe(session, proc.stdout, "stdout"),
                    self._stream_pipe(session, proc.stderr, "stderr"),
                )
                if self.task_timeout_seconds > 0:
                    await asyncio.wait_for(stream_coro, timeout=self.task_timeout_seconds)
                else:
                    await stream_coro
                exit_code = await proc.wait()

            session.last_exit_code = exit_code
            if session.status == "cancelled":
                return
            session.status = "completed" if exit_code == 0 else "error"
            await self._broadcast(
                session,
                {
                    "type": "done",
                    "session_id": session.session_id,
                    "exit_code": exit_code,
                    "status": session.status,
                },
            )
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
        finally:
            if slave_fd is not None:
                with contextlib.suppress(OSError):
                    os.close(slave_fd)
            if master_fd is not None:
                with contextlib.suppress(OSError):
                    os.close(master_fd)
            session.current_process = None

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
                # On Linux, reading from a PTY master after the slave closes raises EIO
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

        was_running = session.status == "running"
        session.status = "cancelled"
        await self._terminate_process(session.current_process)

        if session.current_task and not session.current_task.done():
            session.current_task.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await session.current_task

        if was_running:
            await self._broadcast(
                session,
                {
                    "type": "cancelled",
                    "session_id": session.session_id,
                },
            )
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
