"""Allowlist-restricted workspace discovery and path validation."""

from __future__ import annotations

import asyncio
import os
import re
import subprocess
from dataclasses import dataclass
from pathlib import Path

WORKSPACE_NAME_RE = re.compile(r"^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$")


@dataclass(frozen=True)
class WorkspaceInfo:
    name: str
    path: str
    exists: bool
    is_git_repo: bool
    git_branch: str | None


def _detect_git_branch(path: Path) -> tuple[bool, str | None]:
    if not (path / ".git").exists():
        return False, None
    try:
        proc = subprocess.run(
            ["git", "rev-parse", "--abbrev-ref", "HEAD"],
            cwd=str(path),
            capture_output=True,
            text=True,
            timeout=2,
            check=False,
        )
        branch = proc.stdout.strip() if proc.returncode == 0 else None
        return True, branch or None
    except (FileNotFoundError, subprocess.SubprocessError):
        return True, None


async def _detect_git_branch_async(path: Path) -> tuple[bool, str | None]:
    if not (path / ".git").exists():
        return False, None
    try:
        proc = await asyncio.create_subprocess_exec(
            "git",
            "rev-parse",
            "--abbrev-ref",
            "HEAD",
            cwd=str(path),
            stdin=asyncio.subprocess.DEVNULL,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
        try:
            stdout_b, _ = await asyncio.wait_for(proc.communicate(), timeout=2.0)
        except asyncio.TimeoutError:
            proc.kill()
            await proc.wait()
            return True, None
        branch = stdout_b.decode("utf-8", errors="replace").strip() if proc.returncode == 0 else None
        return True, branch or None
    except (FileNotFoundError, OSError):
        return True, None


def list_allowed_workspaces(allowed: list[Path]) -> list[WorkspaceInfo]:
    """Return metadata for each configured directory in ALLOWED_WORKSPACES."""
    results: list[WorkspaceInfo] = []
    seen: set[str] = set()

    for raw_path in allowed:
        resolved = raw_path.expanduser().resolve()
        key = str(resolved)
        if key in seen:
            continue
        seen.add(key)

        exists = resolved.is_dir() and os.access(resolved, os.R_OK)
        is_git, branch = _detect_git_branch(resolved) if exists else (False, None)
        results.append(
            WorkspaceInfo(
                name=resolved.name or key,
                path=key,
                exists=exists,
                is_git_repo=is_git,
                git_branch=branch,
            )
        )

    return results


async def list_allowed_workspaces_async(allowed: list[Path]) -> list[WorkspaceInfo]:
    """Non-blocking async variant for FastAPI routes so git probes never block the event loop."""
    deduped: list[Path] = []
    seen: set[str] = set()

    for raw_path in allowed:
        resolved = raw_path.expanduser().resolve()
        key = str(resolved)
        if key in seen:
            continue
        seen.add(key)
        deduped.append(resolved)

    async def _inspect(resolved: Path) -> WorkspaceInfo:
        exists = resolved.is_dir() and os.access(resolved, os.R_OK)
        is_git, branch = await _detect_git_branch_async(resolved) if exists else (False, None)
        return WorkspaceInfo(
            name=resolved.name or str(resolved),
            path=str(resolved),
            exists=exists,
            is_git_repo=is_git,
            git_branch=branch,
        )

    return list(await asyncio.gather(*(_inspect(p) for p in deduped)))


def validate_workspace_path(requested: str | None, allowed: list[Path]) -> Path:
    """Validate that a requested workspace is inside one of ALLOWED_WORKSPACES (blocks path traversal)."""
    if not allowed:
        raise ValueError("No ALLOWED_WORKSPACES configured on the server.")

    if not requested or not requested.strip():
        default_ws = allowed[0].expanduser().resolve()
        if not default_ws.is_dir():
            raise ValueError(f"Default workspace does not exist: {default_ws}")
        return default_ws

    candidate = Path(requested.strip()).expanduser().resolve()
    for allowed_root in allowed:
        root_resolved = allowed_root.expanduser().resolve()
        try:
            candidate.relative_to(root_resolved)
            if not candidate.is_dir():
                raise ValueError(f"Workspace directory does not exist: {candidate}")
            return candidate
        except ValueError:
            continue

    raise PermissionError(
        f"Workspace '{candidate}' is not inside ALLOWED_WORKSPACES."
    )


def _persist_workspace_in_env(env_file: Path, new_path: Path) -> None:
    """Append new_path to ALLOWED_WORKSPACES in server/.env if present."""
    if not env_file.is_file():
        return
    try:
        lines = env_file.read_text(encoding="utf-8").splitlines()
        updated = False
        new_str = str(new_path)
        for idx, line in enumerate(lines):
            if line.startswith("ALLOWED_WORKSPACES="):
                raw = line.split("=", 1)[1].strip()
                existing = [p.strip() for p in raw.split(",") if p.strip()]
                if new_str not in existing:
                    existing.append(new_str)
                lines[idx] = "ALLOWED_WORKSPACES=" + ",".join(existing)
                updated = True
                break
        if not updated:
            lines.append(f"ALLOWED_WORKSPACES={new_str}")
        env_file.write_text("\n".join(lines) + "\n", encoding="utf-8")
    except OSError:
        pass


async def create_new_workspace(
    *,
    name: str,
    allowed: list[Path],
    init_git: bool = True,
    env_file: Path | None = None,
) -> WorkspaceInfo:
    """Create a new project directory safely under the base projects root and register it."""
    cleaned = name.strip()
    if not WORKSPACE_NAME_RE.match(cleaned):
        raise ValueError("اسم المشروع يجب أن يحتوي حروفاً إنجليزية وأرقاماً أو - _ . فقط (بدون مسافات).")

    if not allowed:
        raise ValueError("No ALLOWED_WORKSPACES configured on the server.")

    first_root = allowed[0].expanduser().resolve()
    # If first_root is itself a git repo (e.g. /root/projects/app), create sibling under its parent (/root/projects)
    base_parent = first_root.parent if (first_root / ".git").exists() else first_root
    target = (base_parent / cleaned).resolve()
    target.relative_to(base_parent)

    if target.exists():
        raise ValueError(f"المشروع '{cleaned}' موجود بالفعل.")

    target.mkdir(parents=True, exist_ok=False)

    is_git = False
    branch: str | None = None
    if init_git:
        try:
            proc = await asyncio.create_subprocess_exec(
                "git",
                "init",
                cwd=str(target),
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
            )
            await asyncio.wait_for(proc.communicate(), timeout=5.0)
            is_git, branch = await _detect_git_branch_async(target)
        except (FileNotFoundError, OSError, asyncio.TimeoutError):
            pass

    if target not in [p.expanduser().resolve() for p in allowed]:
        allowed.append(target)

    if env_file is not None:
        _persist_workspace_in_env(env_file, target)

    return WorkspaceInfo(
        name=target.name,
        path=str(target),
        exists=True,
        is_git_repo=is_git,
        git_branch=branch,
    )
