"""Safe manager for ~/.gemini/config/mcp_config.json with automatic .bak backups and GitHub template."""

from __future__ import annotations

import json
import os
import re
import shutil
import tempfile
from pathlib import Path
from typing import Any

SERVER_NAME_PATTERN = re.compile(r"^[a-zA-Z0-9_-]{1,64}$")

MCP_TEMPLATES: dict[str, dict[str, Any]] = {
    "github": {
        "name": "github",
        "title": "GitHub Official MCP Server",
        "description": "Manage GitHub repositories, issues, pull requests, files, and code search.",
        "command": "npx",
        "args": ["-y", "@modelcontextprotocol/server-github"],
        "env": {
            "GITHUB_PERSONAL_ACCESS_TOKEN": "",
        },
        "required_env": ["GITHUB_PERSONAL_ACCESS_TOKEN"],
    }
}


class McpConfigError(ValueError):
    """Raised when an MCP server configuration payload is invalid."""


class McpManager:
    """Reads and atomically updates mcp_config.json while creating a .bak backup before every write."""

    def __init__(self, config_path: Path) -> None:
        self.config_path = config_path.expanduser()

    @property
    def backup_path(self) -> Path:
        return Path(f"{self.config_path}.bak")

    def _read_raw(self) -> dict[str, Any]:
        if not self.config_path.exists():
            return {"mcpServers": {}}
        try:
            data = json.loads(self.config_path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            raise McpConfigError(
                f"Existing MCP config at {self.config_path} contains invalid JSON: {exc}"
            ) from exc
        if not isinstance(data, dict):
            raise McpConfigError("Root of mcp_config.json must be a JSON object.")
        if "mcpServers" not in data or not isinstance(data["mcpServers"], dict):
            data["mcpServers"] = {}
        return data

    def _backup_existing(self) -> str | None:
        if not self.config_path.exists():
            return None
        self.config_path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(self.config_path, self.backup_path)
        return str(self.backup_path)

    def _atomic_write(self, data: dict[str, Any]) -> None:
        self.config_path.parent.mkdir(parents=True, exist_ok=True)
        serialized = json.dumps(data, indent=2, ensure_ascii=False) + "\n"
        fd, tmp_name = tempfile.mkstemp(
            dir=str(self.config_path.parent),
            prefix=".mcp_config.",
            suffix=".tmp",
        )
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as handle:
                handle.write(serialized)
                handle.flush()
                os.fsync(handle.fileno())
            os.replace(tmp_name, self.config_path)
            os.chmod(self.config_path, 0o600)
        except Exception:
            if os.path.exists(tmp_name):
                os.unlink(tmp_name)
            raise

    @staticmethod
    def _validate_name(name: str) -> str:
        cleaned = name.strip()
        if not SERVER_NAME_PATTERN.match(cleaned):
            raise McpConfigError(
                "Invalid MCP server name. Use 1-64 characters: letters, numbers, '_' or '-'."
            )
        return cleaned

    def list_servers(self) -> dict[str, Any]:
        data = self._read_raw()
        return {
            "config_path": str(self.config_path),
            "exists": self.config_path.exists(),
            "backup_path": str(self.backup_path) if self.backup_path.exists() else None,
            "servers": data["mcpServers"],
            "templates": MCP_TEMPLATES,
        }

    def upsert_server(
        self,
        *,
        name: str | None = None,
        template: str | None = None,
        command: str | None = None,
        args: list[str] | None = None,
        env: dict[str, str] | None = None,
        url: str | None = None,
        headers: dict[str, str] | None = None,
        github_token: str | None = None,
        disabled: bool | None = None,
    ) -> dict[str, Any]:
        entry: dict[str, Any] = {}

        if template:
            tpl_key = template.strip().lower()
            if tpl_key not in MCP_TEMPLATES:
                raise McpConfigError(
                    f"Unknown MCP template '{template}'. Available templates: {', '.join(MCP_TEMPLATES.keys())}."
                )
            tpl = MCP_TEMPLATES[tpl_key]
            resolved_name = self._validate_name(name or tpl["name"])
            merged_env = dict(tpl.get("env", {}))
            if env:
                merged_env.update(env)
            if tpl_key == "github" and github_token:
                merged_env["GITHUB_PERSONAL_ACCESS_TOKEN"] = github_token.strip()

            for req_key in tpl.get("required_env", []):
                if not merged_env.get(req_key, "").strip():
                    raise McpConfigError(
                        f"Template '{tpl_key}' requires environment variable '{req_key}' (or github_token)."
                    )

            entry["command"] = command or tpl["command"]
            entry["args"] = args if args is not None else list(tpl["args"])
            entry["env"] = merged_env
        else:
            if not name:
                raise McpConfigError("Field 'name' is required when not using a template.")
            resolved_name = self._validate_name(name)

            if command:
                entry["command"] = command.strip()
                if args is not None:
                    entry["args"] = args
                if env:
                    entry["env"] = env
            elif url:
                cleaned_url = url.strip()
                if not (cleaned_url.startswith("https://") or cleaned_url.startswith("http://")):
                    raise McpConfigError("Remote MCP 'url' must start with http:// or https://.")
                entry["serverUrl"] = cleaned_url
                if headers:
                    entry["headers"] = headers
            else:
                raise McpConfigError(
                    "Provide either 'command' (local stdio MCP), 'url' (remote HTTP MCP), or 'template'."
                )

        if disabled is not None:
            entry["disabled"] = disabled

        data = self._read_raw()
        backup = self._backup_existing()
        data["mcpServers"][resolved_name] = entry
        self._atomic_write(data)

        return {
            "name": resolved_name,
            "server": entry,
            "backup_created": backup,
            "config_path": str(self.config_path),
        }

    def delete_server(self, name: str) -> dict[str, Any]:
        resolved_name = self._validate_name(name)
        data = self._read_raw()
        if resolved_name not in data["mcpServers"]:
            raise KeyError(f"MCP server '{resolved_name}' not found.")

        backup = self._backup_existing()
        removed = data["mcpServers"].pop(resolved_name)
        self._atomic_write(data)

        return {
            "deleted": resolved_name,
            "previous": removed,
            "backup_created": backup,
            "config_path": str(self.config_path),
        }
