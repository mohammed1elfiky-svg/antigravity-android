"""Antigravity CLI (`agy`) catalog discovery, model/effort resolution, and quota/usage tracking."""

from __future__ import annotations

import asyncio
import json
import re
import time
from pathlib import Path
from typing import Any

THINKING_LEVELS: list[str] = ["low", "medium", "high", "xhigh", "max"]
VALID_THINKING_LEVELS: set[str] = set(THINKING_LEVELS)

ANSI_ESCAPE_RE = re.compile(
    r"\x1B\[[0-9;?]*[ -/]*[@-~]|\x1B\][^\x07\x1B]*(?:\x07|\x1B\\)"
)
SAFE_MODEL_ID_RE = re.compile(r"^[a-zA-Z0-9][a-zA-Z0-9._:-]{0,120}$")
MODEL_LINE_RE = re.compile(r"^([a-zA-Z0-9][a-zA-Z0-9._:-]*)(?:\t+|\s{2,})(.+)$")
EFFORT_SUFFIX_RE = re.compile(r"^(.*)-(low|medium|high|xhigh|max)$")
DISPLAY_EFFORT_RE = re.compile(r"\s*\((Low|Medium|High|XHigh|Max)\)\s*$", re.IGNORECASE)

FIVE_HOURS_SECONDS = 5 * 3600
SEVEN_DAYS_SECONDS = 7 * 86400
MAX_LOCAL_USAGE_EVENTS = 5000

EFFORT_SORT_ORDER = {level: idx for idx, level in enumerate(THINKING_LEVELS)}


def strip_ansi(text: str) -> str:
    return ANSI_ESCAPE_RE.sub("", text)


def _infer_provider(model_id: str) -> str:
    lowered = model_id.lower()
    if lowered.startswith("claude"):
        return "claude"
    if lowered.startswith("gpt") or lowered.startswith("o1") or lowered.startswith("o3"):
        return "openai"
    return "gemini"


def parse_agy_models_output(raw_output: str) -> dict[str, Any]:
    """Parse `agy models` stdout into flat models and grouped families."""
    models: list[dict[str, Any]] = []
    seen_ids: set[str] = set()

    for raw_line in raw_output.splitlines():
        # Terminal spinners emit \r overwrites before the real line
        cleaned = strip_ansi(raw_line.split("\r")[-1]).strip()
        if not cleaned:
            continue
        if cleaned.startswith(("Fetching", "Usage:", "List available", "Flags:", "Error:")):
            continue

        match = MODEL_LINE_RE.match(cleaned)
        if not match:
            continue

        model_id = match.group(1).strip()
        display_name = match.group(2).strip()
        if not SAFE_MODEL_ID_RE.match(model_id) or model_id in seen_ids:
            continue
        seen_ids.add(model_id)

        effort_match = EFFORT_SUFFIX_RE.match(model_id)
        if effort_match:
            family_id = effort_match.group(1)
            level = effort_match.group(2).lower()
            family_name = DISPLAY_EFFORT_RE.sub("", display_name).strip() or display_name
        else:
            family_id = model_id
            level = None
            family_name = display_name

        models.append(
            {
                "id": model_id,
                "name": display_name,
                "family_id": family_id,
                "family": family_name,
                "thinking_level": level,
                "provider": _infer_provider(model_id),
            }
        )

    families_by_id: dict[str, dict[str, Any]] = {}
    family_order: list[str] = []
    for item in models:
        fid = item["family_id"]
        if fid not in families_by_id:
            family_order.append(fid)
            families_by_id[fid] = {
                "id": fid,
                "name": item["family"],
                "provider": item["provider"],
                "default_model_id": item["id"],
                "thinking_levels": [],
                "variants": {},
            }
        fam = families_by_id[fid]
        lvl = item["thinking_level"]
        if lvl:
            fam["variants"][lvl] = item["id"]
            if lvl not in fam["thinking_levels"]:
                fam["thinking_levels"].append(lvl)

    families: list[dict[str, Any]] = []
    for fid in family_order:
        fam = families_by_id[fid]
        if fam["variants"]:
            fam["thinking_levels"].sort(key=lambda x: EFFORT_SORT_ORDER.get(x, 99))
            # Prefer "high", then "medium", then first available as default variant
            for preferred in ("high", "medium", "low", "xhigh", "max"):
                if preferred in fam["variants"]:
                    fam["default_model_id"] = fam["variants"][preferred]
                    break
        else:
            fam["thinking_levels"] = list(THINKING_LEVELS)
        families.append(fam)

    default_model = (
        families[0]["default_model_id"]
        if families
        else (models[0]["id"] if models else None)
    )

    return {
        "models": models,
        "families": families,
        "thinking_levels": list(THINKING_LEVELS),
        "default_model": default_model,
        "default_thinking_level": "high",
    }


def resolve_model_and_effort(
    model: str | None,
    thinking_level: str | None,
    catalog: dict[str, Any] | None = None,
) -> tuple[str | None, str | None]:
    """Validate and resolve requested model + thinking level to CLI flags."""
    cleaned_model = model.strip() if isinstance(model, str) and model.strip() else None
    cleaned_level = (
        thinking_level.strip().lower()
        if isinstance(thinking_level, str) and thinking_level.strip()
        else None
    )

    if cleaned_model is not None and not SAFE_MODEL_ID_RE.match(cleaned_model):
        raise ValueError(f"Invalid model identifier '{cleaned_model}'.")

    if cleaned_level is not None and cleaned_level not in VALID_THINKING_LEVELS:
        raise ValueError(
            f"Invalid thinking_level '{cleaned_level}'. "
            f"Supported: {', '.join(THINKING_LEVELS)}."
        )

    if cleaned_model is None or not catalog:
        return cleaned_model, cleaned_level

    families: list[dict[str, Any]] = catalog.get("families") or []
    models_by_id: dict[str, dict[str, Any]] = {
        m["id"]: m for m in (catalog.get("models") or []) if isinstance(m, dict) and "id" in m
    }

    matched_family: dict[str, Any] | None = None
    if cleaned_model in models_by_id:
        fid = models_by_id[cleaned_model].get("family_id")
        matched_family = next((f for f in families if f.get("id") == fid), None)
    else:
        matched_family = next((f for f in families if f.get("id") == cleaned_model), None)

    resolved_model = cleaned_model
    if matched_family is not None:
        variants: dict[str, str] = matched_family.get("variants") or {}
        if cleaned_level and cleaned_level in variants:
            resolved_model = variants[cleaned_level]
        elif cleaned_model == matched_family.get("id"):
            resolved_model = matched_family.get("default_model_id") or cleaned_model

    return resolved_model, cleaned_level


def _parse_bucket(bucket: dict[str, Any]) -> dict[str, Any]:
    remaining_fraction = float(bucket.get("remaining_fraction", 1.0))
    remaining_fraction = max(0.0, min(1.0, remaining_fraction))
    remaining_percent = round(remaining_fraction * 100.0, 1)
    used_percent = round((1.0 - remaining_fraction) * 100.0, 1)
    raw_reset = bucket.get("reset_time")
    reset_time = (
        str(raw_reset)
        if raw_reset and not str(raw_reset).startswith("1970-01-01")
        else None
    )
    return {
        "id": bucket.get("id"),
        "name": bucket.get("name"),
        "window": bucket.get("window"),
        "description": bucket.get("description"),
        "remaining_fraction": remaining_fraction,
        "remaining_percent": remaining_percent,
        "used_percent": used_percent,
        "reset_time": reset_time,
    }


def parse_agy_usage_json(raw_output: str) -> dict[str, Any] | None:
    """Parse `agy usage --json` output into normalized quota groups."""
    cleaned = strip_ansi(raw_output).strip()
    if not cleaned:
        return None

    # Handle any spinner lines before JSON object
    json_start = cleaned.find("{")
    if json_start == -1:
        return None
    try:
        payload = json.loads(cleaned[json_start:])
    except json.JSONDecodeError:
        return None

    command_data = (payload.get("command") or {}).get("data") or {}
    raw_groups = command_data.get("groups")
    if not isinstance(raw_groups, list) or not raw_groups:
        return None

    groups: list[dict[str, Any]] = []
    for grp in raw_groups:
        if not isinstance(grp, dict):
            continue
        buckets_raw = grp.get("buckets") or []
        five_hour = None
        weekly = None
        for b in buckets_raw:
            if not isinstance(b, dict):
                continue
            parsed = _parse_bucket(b)
            win = (parsed.get("window") or "").lower()
            if win in {"5h", "five_hour", "5_hour"}:
                five_hour = parsed
            elif win == "weekly":
                weekly = parsed

        groups.append(
            {
                "name": grp.get("name", "Unknown"),
                "description": grp.get("description", ""),
                "five_hour": five_hour,
                "weekly": weekly,
            }
        )

    if not groups:
        return None

    return {
        "description": command_data.get("description", ""),
        "groups": groups,
    }


def build_usage_summary(
    groups: list[dict[str, Any]],
    preferred_model: str | None = None,
) -> dict[str, Any] | None:
    """Build a compact summary object for the active model group."""
    if not groups:
        return None

    selected = groups[0]
    if preferred_model:
        provider = _infer_provider(preferred_model)
        for grp in groups:
            gname = str(grp.get("name", "")).lower()
            if provider == "claude" and "claude" in gname:
                selected = grp
                break
            if provider == "openai" and "gpt" in gname:
                selected = grp
                break
            if provider == "gemini" and "gemini" in gname:
                selected = grp
                break

    five_h = selected.get("five_hour") or {}
    weekly = selected.get("weekly") or {}
    return {
        "group_name": selected.get("name"),
        "five_hour_remaining_percent": five_h.get("remaining_percent"),
        "five_hour_used_percent": five_h.get("used_percent"),
        "five_hour_reset_time": five_h.get("reset_time"),
        "five_hour_description": five_h.get("description"),
        "weekly_remaining_percent": weekly.get("remaining_percent"),
        "weekly_used_percent": weekly.get("used_percent"),
        "weekly_reset_time": weekly.get("reset_time"),
        "weekly_description": weekly.get("description"),
    }


class LocalUsageTracker:
    """Tracks requests and token counts in rolling 5-hour and 7-day windows."""

    def __init__(self, storage_path: Path | None = None) -> None:
        self.storage_path = storage_path
        self._events: list[dict[str, Any]] = []
        self._load()

    def _load(self) -> None:
        if not self.storage_path or not self.storage_path.exists():
            return
        try:
            data = json.loads(self.storage_path.read_text(encoding="utf-8"))
            if isinstance(data, list):
                self._events = [e for e in data if isinstance(e, dict) and "timestamp" in e]
                self._prune()
        except (OSError, json.JSONDecodeError):
            self._events = []

    def _save(self) -> None:
        if not self.storage_path:
            return
        try:
            self.storage_path.parent.mkdir(parents=True, exist_ok=True)
            tmp_path = self.storage_path.with_suffix(".tmp")
            tmp_path.write_text(json.dumps(self._events, ensure_ascii=False), encoding="utf-8")
            tmp_path.replace(self.storage_path)
        except OSError:
            pass

    def _prune(self, now: float | None = None) -> None:
        cutoff = (now or time.time()) - (SEVEN_DAYS_SECONDS + 86400)
        self._events = [e for e in self._events if float(e.get("timestamp", 0)) >= cutoff]
        if len(self._events) > MAX_LOCAL_USAGE_EVENTS:
            self._events = self._events[-MAX_LOCAL_USAGE_EVENTS:]

    def record(
        self,
        *,
        session_id: str | None = None,
        workspace: str | None = None,
        model: str | None = None,
        thinking_level: str | None = None,
        usage: dict[str, Any] | None = None,
        timestamp: float | None = None,
    ) -> None:
        ts = float(timestamp if timestamp is not None else time.time())
        u = usage or {}
        input_tokens = int(u.get("input_tokens") or 0)
        output_tokens = int(u.get("output_tokens") or 0)
        thinking_tokens = int(u.get("thinking_tokens") or 0)
        cache_read_tokens = int(u.get("cache_read_tokens") or 0)
        total_tokens = int(u.get("total_tokens") or (input_tokens + output_tokens + thinking_tokens))

        self._events.append(
            {
                "timestamp": ts,
                "session_id": session_id,
                "workspace": workspace,
                "model": model,
                "thinking_level": thinking_level,
                "input_tokens": input_tokens,
                "output_tokens": output_tokens,
                "thinking_tokens": thinking_tokens,
                "cache_read_tokens": cache_read_tokens,
                "total_tokens": total_tokens,
            }
        )
        self._prune(ts)
        self._save()

    def _aggregate_window(self, since_ts: float) -> dict[str, int]:
        requests = 0
        input_tokens = 0
        output_tokens = 0
        thinking_tokens = 0
        cache_read_tokens = 0
        total_tokens = 0
        for ev in self._events:
            if float(ev.get("timestamp", 0)) >= since_ts:
                requests += 1
                input_tokens += int(ev.get("input_tokens") or 0)
                output_tokens += int(ev.get("output_tokens") or 0)
                thinking_tokens += int(ev.get("thinking_tokens") or 0)
                cache_read_tokens += int(ev.get("cache_read_tokens") or 0)
                total_tokens += int(ev.get("total_tokens") or 0)
        return {
            "requests": requests,
            "input_tokens": input_tokens,
            "output_tokens": output_tokens,
            "thinking_tokens": thinking_tokens,
            "cache_read_tokens": cache_read_tokens,
            "total_tokens": total_tokens,
        }

    def snapshot(self, now: float | None = None) -> dict[str, Any]:
        ts = now or time.time()
        self._prune(ts)
        return {
            "five_hour_window": self._aggregate_window(ts - FIVE_HOURS_SECONDS),
            "weekly_window": self._aggregate_window(ts - SEVEN_DAYS_SECONDS),
        }


class AgyService:
    """Async helper wrapping `agy models`, `agy usage --json`, and local usage tracking."""

    def __init__(
        self,
        *,
        agy_bin: str,
        data_dir: Path | None = None,
        models_cache_ttl: float = 60.0,
        usage_cache_ttl: float = 30.0,
    ) -> None:
        self.agy_bin = agy_bin
        self.models_cache_ttl = models_cache_ttl
        self.usage_cache_ttl = usage_cache_ttl
        usage_file = (data_dir / "usage_log.json") if data_dir else None
        self.local_tracker = LocalUsageTracker(usage_file)

        self._models_cache: dict[str, Any] | None = None
        self._models_cache_at: float = 0.0
        self._usage_cache: dict[str, Any] | None = None
        self._usage_cache_at: float = 0.0

    def invalidate_usage_cache(self) -> None:
        self._usage_cache = None
        self._usage_cache_at = 0.0

    async def _run_cli(self, args: list[str], timeout: float = 15.0) -> tuple[int, str, str]:
        try:
            proc = await asyncio.create_subprocess_exec(
                self.agy_bin,
                *args,
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
            )
            try:
                stdout_b, stderr_b = await asyncio.wait_for(proc.communicate(), timeout=timeout)
            except asyncio.TimeoutError:
                proc.kill()
                await proc.wait()
                return -1, "", "Command timed out"
            return (
                proc.returncode or 0,
                stdout_b.decode("utf-8", errors="replace"),
                stderr_b.decode("utf-8", errors="replace"),
            )
        except FileNotFoundError:
            return -1, "", f"Binary '{self.agy_bin}' not found"
        except Exception as exc:
            return -1, "", str(exc)

    async def get_models(self, *, refresh: bool = False) -> dict[str, Any]:
        now = time.time()
        if (
            not refresh
            and self._models_cache is not None
            and (now - self._models_cache_at) < self.models_cache_ttl
        ):
            return self._models_cache

        rc, stdout, stderr = await self._run_cli(["models"], timeout=15.0)
        parsed = parse_agy_models_output(stdout) if rc == 0 else parse_agy_models_output("")
        result = {
            **parsed,
            "source": "agy_cli" if parsed["models"] else "unavailable",
            "fetched_at": now,
            "error": None if parsed["models"] else (stderr.strip() or "Could not fetch models from agy."),
        }
        if parsed["models"]:
            self._models_cache = result
            self._models_cache_at = now
        return result

    async def resolve_selection(
        self,
        model: str | None,
        thinking_level: str | None,
    ) -> tuple[str | None, str | None]:
        catalog = self._models_cache
        if catalog is None and (model or thinking_level):
            # Populate cache once if available, without failing if CLI doesn't support `models`
            try:
                catalog = await self.get_models(refresh=False)
            except Exception:
                catalog = None
        return resolve_model_and_effort(model, thinking_level, catalog)

    async def get_usage(
        self,
        *,
        refresh: bool = False,
        model: str | None = None,
    ) -> dict[str, Any]:
        now = time.time()
        live_quota: dict[str, Any] | None = None

        if (
            not refresh
            and self._usage_cache is not None
            and (now - self._usage_cache_at) < self.usage_cache_ttl
        ):
            live_quota = self._usage_cache
        else:
            rc, stdout, _stderr = await self._run_cli(["usage", "--json"], timeout=15.0)
            if rc == 0:
                live_quota = parse_agy_usage_json(stdout)
                if live_quota is not None:
                    self._usage_cache = live_quota
                    self._usage_cache_at = now

        local_snapshot = self.local_tracker.snapshot(now)

        if live_quota is not None:
            groups = live_quota["groups"]
            summary = build_usage_summary(groups, preferred_model=model)
            return {
                "source": "agy_cli",
                "is_live_quota": True,
                "fetched_at": self._usage_cache_at or now,
                "description": live_quota.get("description", ""),
                "summary": summary,
                "groups": groups,
                "local_tracking": local_snapshot,
                "note": "بيانات حقيقية مباشرة من حساب Antigravity (agy usage) مع تتبع محلي للطلبات والتوكنز.",
            }

        return {
            "source": "local_tracking",
            "is_live_quota": False,
            "fetched_at": now,
            "description": "",
            "summary": None,
            "groups": [],
            "local_tracking": local_snapshot,
            "note": "تعذّر جلب الحصة الحية من agy usage؛ يتم عرض التتبع المحلي للطلبات والتوكنز (نافذة 5 ساعات وأسبوعي).",
        }
