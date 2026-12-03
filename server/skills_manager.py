"""Safe manager for official Antigravity Skills (`~/.gemini/config/skills` & `<workspace>/.agents/skills`)."""

from __future__ import annotations

import os
import re
import shutil
import tempfile
from pathlib import Path
from typing import Any

SKILL_NAME_PATTERN = re.compile(r"^[a-z0-9][a-z0-9-]{0,63}$")
SKILL_FILENAME = "SKILL.md"
DISABLED_SKILL_FILENAME = "SKILL.md.disabled"

SKILL_TEMPLATES: dict[str, dict[str, str]] = {
    "code-review": {
        "name": "code-review",
        "title": "مراجعة كود احترافية",
        "description": "Use this skill when the user asks for a thorough code review focusing on security, bugs, performance, and maintainability.",
        "content": (
            "# Code Review Procedure\n\n"
            "1. Inspect recent changes using `git status` and `git diff`.\n"
            "2. Check for security vulnerabilities (injection, auth bypass, secret exposure, path traversal).\n"
            "3. Check for concurrency issues, edge cases, error handling, and resource leaks.\n"
            "4. Summarize findings grouped by severity (Critical, Important, Minor) with exact file/line references.\n"
            "5. Propose concrete fixes and ask before applying invasive refactors.\n"
        ),
    },
    "bug-hunter": {
        "name": "bug-hunter",
        "title": "صائد الأخطاء الجذري",
        "description": "Use this skill when diagnosing crashes, failing tests, or unexpected runtime behavior to find and verify the root cause.",
        "content": (
            "# Root-Cause Bug Hunting\n\n"
            "1. Reproduce the failure first and capture exact error messages/stack traces.\n"
            "2. Trace the code path from input to failure point instead of patching symptoms.\n"
            "3. Implement the minimal, cleanest root-cause fix.\n"
            "4. Add a regression test that fails before the fix and passes after.\n"
            "5. Run the full relevant test suite to verify zero regressions.\n"
        ),
    },
    "release-prep": {
        "name": "release-prep",
        "title": "تجهيز إصدار جديد",
        "description": "Use this skill when preparing a new project release, bumping versions, checking tests, and summarizing release notes.",
        "content": (
            "# Release Preparation Checklist\n\n"
            "1. Review commits since the last tag with `git log`.\n"
            "2. Verify version numbers across build/config files match the target release.\n"
            "3. Run all automated test suites and linters.\n"
            "4. Update README / changelog documentation with user-facing highlights.\n"
            "5. Produce clean Arabic + English release notes ready for GitHub Releases.\n"
        ),
    },
    "refactor-clean": {
        "name": "refactor-clean",
        "title": "إعادة هيكلة وتنظيف الكود",
        "description": "Use this skill when the user wants to modularize large files, remove dead code, or improve code readability without breaking behavior.",
        "content": (
            "# Safe Refactoring Workflow\n\n"
            "1. Identify existing tests covering the target module (or add characterization tests first).\n"
            "2. Split oversized files into cohesive, well-named modules.\n"
            "3. Remove unused imports, dead code, and duplicate helpers.\n"
            "4. Re-run all tests and builds to prove behavior is preserved.\n"
        ),
    },
}


class SkillConfigError(ValueError):
    """Raised when a skill payload or identifier is invalid."""


def _parse_frontmatter(raw_text: str) -> tuple[dict[str, str], str]:
    """Parse minimal YAML frontmatter (`name`, `description`) and markdown body."""
    text = raw_text.replace("\r\n", "\n")
    if not text.startswith("---\n"):
        return {}, text.strip()

    end_idx = text.find("\n---\n", 4)
    if end_idx == -1:
        if text.endswith("\n---"):
            end_idx = len(text) - 4
        else:
            return {}, text.strip()

    fm_block = text[4:end_idx]
    body = text[end_idx + 5 :].lstrip("\n")

    meta: dict[str, str] = {}
    lines = fm_block.splitlines()
    idx = 0
    while idx < len(lines):
        line = lines[idx]
        if ":" in line and not line.startswith((" ", "\t")):
            key, val = line.split(":", 1)
            k = key.strip().lower()
            v = val.strip()
            if v in {">", ">-", "|", "|-"}:
                block_lines: list[str] = []
                idx += 1
                while idx < len(lines) and (lines[idx].startswith((" ", "\t")) or not lines[idx].strip()):
                    block_lines.append(lines[idx].strip())
                    idx += 1
                meta[k] = " ".join(part for part in block_lines if part).strip()
                continue
            meta[k] = v.strip("'\"")
        idx += 1
    return meta, body.strip()


def _serialize_skill_md(name: str, description: str, content: str) -> str:
    clean_desc = " ".join(description.strip().split())
    safe_desc = clean_desc.replace('"', '\\"')
    body = content.strip()
    return f'---\nname: {name}\ndescription: "{safe_desc}"\n---\n\n{body}\n'


class SkillsManager:
    """Manages Antigravity SKILL.md folders in global (~/.gemini/config/skills) and workspace (.agents/skills) scopes."""

    def __init__(self, global_skills_dir: Path) -> None:
        self.global_skills_dir = global_skills_dir.expanduser()

    @staticmethod
    def _validate_name(name: str) -> str:
        cleaned = name.strip().lower()
        if not SKILL_NAME_PATTERN.match(cleaned):
            raise SkillConfigError(
                "Invalid skill name. Use 1-64 lowercase letters, numbers, or hyphens (e.g. 'code-review')."
            )
        return cleaned

    @staticmethod
    def _validate_scope(scope: str) -> str:
        cleaned = scope.strip().lower()
        if cleaned not in {"global", "workspace"}:
            raise SkillConfigError("Scope must be 'global' or 'workspace'.")
        return cleaned

    def _resolve_root(self, scope: str, workspace: Path | None) -> Path:
        resolved_scope = self._validate_scope(scope)
        if resolved_scope == "global":
            return self.global_skills_dir
        if workspace is None:
            raise SkillConfigError("A valid workspace is required for workspace-scoped skills.")
        return workspace.expanduser().resolve() / ".agents" / "skills"

    @staticmethod
    def _atomic_write_text(path: Path, text: str) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        fd, tmp_name = tempfile.mkstemp(dir=str(path.parent), prefix=".skill.", suffix=".tmp")
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as handle:
                handle.write(text)
                handle.flush()
                os.fsync(handle.fileno())
            os.replace(tmp_name, path)
        except Exception:
            if os.path.exists(tmp_name):
                os.unlink(tmp_name)
            raise

    @staticmethod
    def _scan_dir(skills_dir: Path, scope: str) -> list[dict[str, Any]]:
        if not skills_dir.is_dir():
            return []
        items: list[dict[str, Any]] = []
        for child in sorted(skills_dir.iterdir(), key=lambda p: p.name.lower()):
            if not child.is_dir():
                continue
            enabled_file = child / SKILL_FILENAME
            disabled_file = child / DISABLED_SKILL_FILENAME
            if enabled_file.is_file():
                target = enabled_file
                enabled = True
            elif disabled_file.is_file():
                target = disabled_file
                enabled = False
            else:
                continue

            try:
                raw = target.read_text(encoding="utf-8", errors="replace")
                stat_res = target.stat()
            except OSError:
                continue

            meta, body = _parse_frontmatter(raw)
            items.append(
                {
                    "name": meta.get("name") or child.name,
                    "folder_name": child.name,
                    "description": meta.get("description") or "",
                    "content": body,
                    "scope": scope,
                    "enabled": enabled,
                    "path": str(target),
                    "updated_at": stat_res.st_mtime,
                }
            )
        return items

    def list_skills(self, workspace: Path | None = None) -> dict[str, Any]:
        global_items = self._scan_dir(self.global_skills_dir, "global")
        ws_dir = (workspace.expanduser().resolve() / ".agents" / "skills") if workspace is not None else None
        ws_items = self._scan_dir(ws_dir, "workspace") if ws_dir is not None else []
        return {
            "global_skills_dir": str(self.global_skills_dir),
            "workspace_skills_dir": str(ws_dir) if ws_dir is not None else None,
            "skills": ws_items + global_items,
            "templates": SKILL_TEMPLATES,
        }

    def upsert_skill(
        self,
        *,
        name: str | None = None,
        template: str | None = None,
        description: str | None = None,
        content: str | None = None,
        scope: str = "global",
        workspace: Path | None = None,
        enabled: bool = True,
    ) -> dict[str, Any]:
        resolved_scope = self._validate_scope(scope)
        root = self._resolve_root(resolved_scope, workspace)

        if template:
            tpl_key = template.strip().lower()
            if tpl_key not in SKILL_TEMPLATES:
                raise SkillConfigError(
                    f"Unknown skill template '{template}'. Available: {', '.join(SKILL_TEMPLATES.keys())}."
                )
            tpl = SKILL_TEMPLATES[tpl_key]
            resolved_name = self._validate_name(name or tpl["name"])
            resolved_desc = (description or tpl["description"]).strip()
            resolved_content = (content or tpl["content"]).strip()
        else:
            if not name:
                raise SkillConfigError("Field 'name' is required when not using a template.")
            resolved_name = self._validate_name(name)
            resolved_desc = (description or "").strip()
            resolved_content = (content or "").strip()
            if not resolved_desc:
                raise SkillConfigError("Field 'description' is required so Antigravity knows when to trigger the skill.")
            if not resolved_content:
                raise SkillConfigError("Field 'content' (Markdown instructions) cannot be empty.")

        skill_dir = (root / resolved_name).resolve()
        root_resolved = root.expanduser().resolve()
        # Extra defense against path traversal
        skill_dir.relative_to(root_resolved)
        skill_dir.mkdir(parents=True, exist_ok=True)

        enabled_file = skill_dir / SKILL_FILENAME
        disabled_file = skill_dir / DISABLED_SKILL_FILENAME
        target_file = enabled_file if enabled else disabled_file
        other_file = disabled_file if enabled else enabled_file

        serialized = _serialize_skill_md(resolved_name, resolved_desc, resolved_content)
        self._atomic_write_text(target_file, serialized)
        if other_file.exists():
            other_file.unlink()

        return {
            "skill": {
                "name": resolved_name,
                "folder_name": resolved_name,
                "description": resolved_desc,
                "content": resolved_content,
                "scope": resolved_scope,
                "enabled": enabled,
                "path": str(target_file),
                "updated_at": target_file.stat().st_mtime,
            }
        }

    def patch_skill(
        self,
        *,
        scope: str,
        name: str,
        workspace: Path | None = None,
        description: str | None = None,
        content: str | None = None,
        enabled: bool | None = None,
    ) -> dict[str, Any]:
        resolved_scope = self._validate_scope(scope)
        resolved_name = self._validate_name(name)
        root = self._resolve_root(resolved_scope, workspace)
        skill_dir = (root / resolved_name).resolve()
        skill_dir.relative_to(root.expanduser().resolve())

        enabled_file = skill_dir / SKILL_FILENAME
        disabled_file = skill_dir / DISABLED_SKILL_FILENAME
        if enabled_file.is_file():
            current_file = enabled_file
            current_enabled = True
        elif disabled_file.is_file():
            current_file = disabled_file
            current_enabled = False
        else:
            raise KeyError(f"Skill '{resolved_name}' not found in {resolved_scope} scope.")

        raw = current_file.read_text(encoding="utf-8", errors="replace")
        meta, current_body = _parse_frontmatter(raw)

        next_desc = description.strip() if description is not None else (meta.get("description") or "")
        next_body = content.strip() if content is not None else current_body
        next_enabled = enabled if enabled is not None else current_enabled

        if not next_desc:
            raise SkillConfigError("Field 'description' cannot be empty.")
        if not next_body:
            raise SkillConfigError("Field 'content' cannot be empty.")

        target_file = enabled_file if next_enabled else disabled_file
        other_file = disabled_file if next_enabled else enabled_file

        serialized = _serialize_skill_md(resolved_name, next_desc, next_body)
        self._atomic_write_text(target_file, serialized)
        if other_file.exists():
            other_file.unlink()

        return {
            "skill": {
                "name": resolved_name,
                "folder_name": resolved_name,
                "description": next_desc,
                "content": next_body,
                "scope": resolved_scope,
                "enabled": next_enabled,
                "path": str(target_file),
                "updated_at": target_file.stat().st_mtime,
            }
        }

    def delete_skill(self, *, scope: str, name: str, workspace: Path | None = None) -> dict[str, Any]:
        resolved_scope = self._validate_scope(scope)
        resolved_name = self._validate_name(name)
        root = self._resolve_root(resolved_scope, workspace)
        root_resolved = root.expanduser().resolve()
        skill_dir = (root_resolved / resolved_name).resolve()
        skill_dir.relative_to(root_resolved)

        if not skill_dir.is_dir():
            raise KeyError(f"Skill '{resolved_name}' not found in {resolved_scope} scope.")

        shutil.rmtree(skill_dir)
        return {"deleted": resolved_name, "scope": resolved_scope}
