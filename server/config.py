"""Configuration loader, Tailscale-only IP enforcement, and port conflict checks."""

from __future__ import annotations

import ipaddress
import os
import shlex
import socket
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

from dotenv import load_dotenv

TAILSCALE_CGNAT_NETWORK = ipaddress.ip_network("100.64.0.0/10")
FORBIDDEN_BIND_HOSTS = {"0.0.0.0", "::", "*", ""}


def is_tailscale_ipv4(host: str) -> bool:
    """Return True if host is a valid IPv4 address within Tailscale's 100.64.0.0/10 range."""
    try:
        addr = ipaddress.ip_address(host.strip())
    except ValueError:
        return False
    return isinstance(addr, ipaddress.IPv4Address) and addr in TAILSCALE_CGNAT_NETWORK


def validate_tailscale_host(host: str) -> str:
    """Validate that the bind host is strictly a Tailscale IPv4 address (never 0.0.0.0)."""
    cleaned = host.strip()
    if cleaned in FORBIDDEN_BIND_HOSTS:
        raise ValueError(
            "Binding to 0.0.0.0, ::, or an empty host is strictly prohibited. "
            "Set TAILSCALE_HOST to your Tailscale IPv4 address (100.x.x.x) from `tailscale ip -4`."
        )
    if not is_tailscale_ipv4(cleaned):
        raise ValueError(
            f"Invalid TAILSCALE_HOST '{cleaned}'. "
            "For Tailscale-only isolation, TAILSCALE_HOST must be an IPv4 address in 100.64.0.0/10 (100.x.x.x)."
        )
    return cleaned


def detect_tailscale_ip() -> str | None:
    """Attempt to auto-detect the local Tailscale IPv4 address using `tailscale ip -4`."""
    try:
        proc = subprocess.run(
            ["tailscale", "ip", "-4"],
            capture_output=True,
            text=True,
            timeout=5,
            check=False,
        )
        if proc.returncode != 0:
            return None
        for line in proc.stdout.splitlines():
            candidate = line.strip()
            if is_tailscale_ipv4(candidate):
                return candidate
    except (FileNotFoundError, subprocess.SubprocessError):
        return None
    return None


def is_port_available(host: str, port: int) -> bool:
    """Check whether TCP port is free on both host and wildcard listeners."""
    # 1. Check if anything is already accepting connections on (host, port) or localhost:port
    for probe_host in {host, "127.0.0.1"}:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
            probe.settimeout(0.25)
            try:
                if probe.connect_ex((probe_host, port)) == 0:
                    return False
            except OSError:
                pass

    # 2. Verify we can actually bind exclusively to (host, port)
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        try:
            sock.bind((host, port))
            return True
        except OSError:
            return False


def resolve_available_port(
    host: str,
    preferred_port: int,
    allow_fallback: bool = False,
    max_scan: int = 85,
) -> int:
    """Verify preferred_port is free; optionally find the next available port."""
    if is_port_available(host, preferred_port):
        return preferred_port

    if not allow_fallback:
        raise RuntimeError(
            f"Port {preferred_port} is already in use on {host}. "
            "Update PORT in server/.env or set AUTO_PORT_FALLBACK=true."
        )

    for candidate in range(preferred_port + 1, min(65535, preferred_port + max_scan + 1)):
        if is_port_available(host, candidate):
            return candidate

    raise RuntimeError(
        f"No free TCP port found between {preferred_port} and {preferred_port + max_scan} on {host}."
    )


def _parse_bool(value: str | None, default: bool) -> bool:
    if value is None:
        return default
    return value.strip().lower() in {"1", "true", "yes", "on"}


@dataclass(frozen=True)
class Settings:
    tailscale_host: str
    port: int
    auto_port_fallback: bool
    auth_token: str
    allowed_workspaces: list[Path] = field(default_factory=list)
    agy_bin: str = "agy"
    agy_extra_args: list[str] = field(default_factory=list)
    use_pty: bool = True
    stream_json: bool = True
    task_timeout_seconds: int = 0
    mcp_config_path: Path = field(
        default_factory=lambda: Path("~/.gemini/config/mcp_config.json").expanduser()
    )
    data_dir: Path = field(
        default_factory=lambda: Path("~/.gemini/antigravity-bridge").expanduser()
    )

    @classmethod
    def from_env(
        cls,
        env_file: Path | None = None,
        *,
        require_tailscale_host: bool = True,
    ) -> Settings:
        if env_file is not None:
            load_dotenv(dotenv_path=env_file, override=False)
        else:
            default_env = Path(__file__).resolve().parent / ".env"
            if default_env.exists():
                load_dotenv(dotenv_path=default_env, override=False)

        raw_host = os.getenv("TAILSCALE_HOST", "").strip()
        if not raw_host:
            detected = detect_tailscale_ip()
            if detected:
                raw_host = detected

        if require_tailscale_host:
            host = validate_tailscale_host(raw_host)
        else:
            host = raw_host or "127.0.0.1"

        port = int(os.getenv("PORT", "8765"))
        if not (1 <= port <= 65535):
            raise ValueError(f"PORT must be between 1 and 65535, got {port}.")

        auto_port_fallback = _parse_bool(os.getenv("AUTO_PORT_FALLBACK"), False)

        auth_token = os.getenv("AUTH_TOKEN", "").strip()
        if len(auth_token) < 16 or auth_token.startswith("CHANGE_ME"):
            raise ValueError(
                "AUTH_TOKEN must be set in server/.env to a strong secret (at least 16 characters)."
            )

        raw_workspaces = os.getenv("ALLOWED_WORKSPACES", "").strip()
        workspaces: list[Path] = []
        if raw_workspaces:
            for item in raw_workspaces.split(","):
                cleaned = item.strip()
                if cleaned:
                    workspaces.append(Path(cleaned).expanduser().resolve())

        agy_bin = os.getenv("AGY_BIN", "agy").strip() or "agy"
        extra_args_raw = os.getenv("AGY_EXTRA_ARGS", "").strip()
        agy_extra_args = shlex.split(extra_args_raw) if extra_args_raw else []
        use_pty = _parse_bool(os.getenv("USE_PTY"), True)
        stream_json = _parse_bool(os.getenv("AGY_STREAM_JSON"), True)
        task_timeout_seconds = max(0, int(os.getenv("TASK_TIMEOUT_SECONDS", "0")))
        mcp_path_raw = os.getenv("MCP_CONFIG_PATH", "~/.gemini/config/mcp_config.json").strip()
        mcp_config_path = Path(mcp_path_raw).expanduser()
        data_dir_raw = os.getenv("BRIDGE_DATA_DIR", "~/.gemini/antigravity-bridge").strip()
        data_dir = Path(data_dir_raw).expanduser()

        return cls(
            tailscale_host=host,
            port=port,
            auto_port_fallback=auto_port_fallback,
            auth_token=auth_token,
            allowed_workspaces=workspaces,
            agy_bin=agy_bin,
            agy_extra_args=agy_extra_args,
            use_pty=use_pty,
            stream_json=stream_json,
            task_timeout_seconds=task_timeout_seconds,
            mcp_config_path=mcp_config_path,
            data_dir=data_dir,
        )
