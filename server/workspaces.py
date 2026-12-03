"""Allowlist-restricted workspace discovery and path validation."""

from __future__ import annotations

import os
import subprocess
from dataclasses import dataclass
from pathlib import Path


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
