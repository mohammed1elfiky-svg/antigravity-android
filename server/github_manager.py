"""GitHub API & Git operations for importing, creating, and publishing project workspaces."""

from __future__ import annotations

import asyncio
import base64
import json
import os
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import httpx

GITHUB_API_BASE = "https://api.github.com"
GITHUB_OWNER_REPO_RE = re.compile(
    r"^(?:https?://github\.com/|git@github\.com:)?([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?/?$"
)
SAFE_BRANCH_RE = re.compile(r"^[A-Za-z0-9._/-]{1,120}$")


class GitHubError(RuntimeError):
    """User-facing error raised by GitHub operations."""

    def __init__(self, message: str, status_code: int = 400) -> None:
        super().__init__(message)
        self.status_code = status_code


@dataclass(frozen=True)
class GitHubRepoInfo:
    name: str
    full_name: str
    description: str
    html_url: str
    clone_url: str
    private: bool
    default_branch: str
    language: str | None
    updated_at: str
    already_imported: bool = False


def normalize_github_repo(raw_url: str) -> tuple[str, str, str]:
    """Validate and normalize a GitHub repo reference into (owner, repo, https_clone_url).

    Accepts:
      - owner/repo
      - https://github.com/owner/repo
      - https://github.com/owner/repo.git
      - git@github.com:owner/repo.git
    """
    cleaned = raw_url.strip()
    if not cleaned or cleaned.startswith("-"):
        raise GitHubError("رابط مستودع GitHub غير صالح.", status_code=400)

    match = GITHUB_OWNER_REPO_RE.match(cleaned)
    if not match:
        raise GitHubError(
            "أدخل رابط GitHub صحيح مثل https://github.com/user/repo أو user/repo.",
            status_code=400,
        )

    owner, repo = match.group(1), match.group(2)
    if owner in {".", ".."} or repo in {".", ".."} or owner.startswith("-") or repo.startswith("-"):
        raise GitHubError("اسم المالك أو المستودع غير صالح.", status_code=400)

    clone_url = f"https://github.com/{owner}/{repo}.git"
    return owner, repo, clone_url


def _sanitize_secret(text: str, token: str | None) -> str:
    if not token:
        return text
    return text.replace(token, "***")


def _git_auth_args(token: str | None) -> list[str]:
    if not token:
        return []
    basic = base64.b64encode(f"x-access-token:{token}".encode("utf-8")).decode("ascii")
    return ["-c", f"http.https://github.com/.extraheader=AUTHORIZATION: basic {basic}"]


def _git_env() -> dict[str, str]:
    env = os.environ.copy()
    env["GIT_TERMINAL_PROMPT"] = "0"
    return env


class GitHubManager:
    """Resolves GitHub credentials and performs GitHub REST + git clone/push operations."""

    def __init__(self, mcp_config_path: Path | None = None) -> None:
        self.mcp_config_path = mcp_config_path

    async def resolve_token(self) -> tuple[str | None, str | None]:
        """Find a GitHub token from env vars, `gh auth token`, or GitHub MCP config."""
        for env_key in ("GITHUB_TOKEN", "GH_TOKEN", "GITHUB_PERSONAL_ACCESS_TOKEN"):
            val = os.getenv(env_key, "").strip()
            if val:
                return val, "env"

        # Try `gh auth token`
        try:
            proc = await asyncio.create_subprocess_exec(
                "gh",
                "auth",
                "token",
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
            )
            try:
                stdout_b, _ = await asyncio.wait_for(proc.communicate(), timeout=3.0)
            except asyncio.TimeoutError:
                proc.kill()
                await proc.wait()
                stdout_b = b""
            if proc.returncode == 0:
                tok = stdout_b.decode("utf-8", errors="replace").strip()
                if tok:
                    return tok, "gh"
        except (FileNotFoundError, OSError):
            pass

        # Fallback: check GitHub MCP config token if configured
        if self.mcp_config_path and self.mcp_config_path.is_file():
            try:
                raw = json.loads(self.mcp_config_path.read_text(encoding="utf-8"))
                servers = raw.get("mcpServers") or {}
                gh_cfg = servers.get("github") or {}
                env_map = gh_cfg.get("env") or {}
                tok = str(env_map.get("GITHUB_PERSONAL_ACCESS_TOKEN") or "").strip()
                if tok:
                    return tok, "mcp"
            except (OSError, ValueError, TypeError):
                pass

        return None, None

    def _api_headers(self, token: str) -> dict[str, str]:
        return {
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "antigravity-server-bridge",
        }

    async def get_status(self) -> dict[str, Any]:
        token, source = await self.resolve_token()
        if not token:
            return {
                "authenticated": False,
                "username": None,
                "avatar_url": None,
                "source": None,
            }

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                resp = await client.get(f"{GITHUB_API_BASE}/user", headers=self._api_headers(token))
            if resp.status_code == 200:
                data = resp.json()
                return {
                    "authenticated": True,
                    "username": data.get("login"),
                    "avatar_url": data.get("avatar_url"),
                    "source": source,
                }
        except httpx.HTTPError:
            pass

        return {
            "authenticated": False,
            "username": None,
            "avatar_url": None,
            "source": source,
        }

    async def list_repos(
        self,
        *,
        query: str = "",
        page: int = 1,
        per_page: int = 40,
        existing_names: set[str] | None = None,
        existing_remotes: set[str] | None = None,
    ) -> dict[str, Any]:
        token, source = await self.resolve_token()
        if not token:
            return {
                "authenticated": False,
                "username": None,
                "source": None,
                "count": 0,
                "repos": [],
            }

        headers = self._api_headers(token)
        try:
            async with httpx.AsyncClient(timeout=15.0) as client:
                user_resp, repos_resp = await asyncio.gather(
                    client.get(f"{GITHUB_API_BASE}/user", headers=headers),
                    client.get(
                        f"{GITHUB_API_BASE}/user/repos",
                        headers=headers,
                        params={
                            "sort": "updated",
                            "direction": "desc",
                            "affiliation": "owner,collaborator,organization_member",
                            "per_page": max(1, min(per_page, 100)),
                            "page": max(1, page),
                        },
                    ),
                )
        except httpx.HTTPError as exc:
            raise GitHubError(f"تعذّر الاتصال بـ GitHub: {exc}", status_code=502) from exc

        if repos_resp.status_code == 401:
            return {
                "authenticated": False,
                "username": None,
                "source": source,
                "count": 0,
                "repos": [],
            }
        if repos_resp.status_code >= 400:
            raise GitHubError(
                f"تعذّر جلب مستودعات GitHub (HTTP {repos_resp.status_code}).",
                status_code=502,
            )

        username = user_resp.json().get("login") if user_resp.status_code == 200 else None
        raw_repos = repos_resp.json()
        q = query.strip().lower()
        names_lower = {n.lower() for n in (existing_names or set())}
        remotes_lower = {r.lower().rstrip("/").removesuffix(".git") for r in (existing_remotes or set())}

        repos: list[dict[str, Any]] = []
        for item in raw_repos:
            if not isinstance(item, dict):
                continue
            name = str(item.get("name") or "")
            full_name = str(item.get("full_name") or name)
            description = str(item.get("description") or "")
            html_url = str(item.get("html_url") or "")
            clone_url = str(item.get("clone_url") or "")
            if q and q not in name.lower() and q not in full_name.lower() and q not in description.lower():
                continue

            norm_html = html_url.lower().rstrip("/").removesuffix(".git")
            already = (name.lower() in names_lower) or (bool(norm_html) and norm_html in remotes_lower)
            repos.append(
                {
                    "name": name,
                    "full_name": full_name,
                    "description": description,
                    "html_url": html_url,
                    "clone_url": clone_url,
                    "private": bool(item.get("private", False)),
                    "default_branch": str(item.get("default_branch") or "main"),
                    "language": item.get("language"),
                    "updated_at": str(item.get("updated_at") or ""),
                    "already_imported": already,
                }
            )

        return {
            "authenticated": True,
            "username": username,
            "source": source,
            "count": len(repos),
            "repos": repos,
        }

    async def create_remote_repo(
        self,
        *,
        name: str,
        private: bool = True,
        description: str = "",
    ) -> dict[str, Any]:
        token, _ = await self.resolve_token()
        if not token:
            raise GitHubError(
                "حساب GitHub غير متصل على السيرفر. سجّل الدخول عبر `gh auth login` أو أضف GitHub MCP token.",
                status_code=401,
            )

        payload = {
            "name": name.strip(),
            "private": bool(private),
            "description": description.strip(),
            "auto_init": False,
        }
        try:
            async with httpx.AsyncClient(timeout=15.0) as client:
                resp = await client.post(
                    f"{GITHUB_API_BASE}/user/repos",
                    headers=self._api_headers(token),
                    json=payload,
                )
        except httpx.HTTPError as exc:
            raise GitHubError(f"تعذّر الاتصال بـ GitHub: {exc}", status_code=502) from exc

        if resp.status_code == 201:
            data = resp.json()
            return {
                "name": data.get("name"),
                "full_name": data.get("full_name"),
                "html_url": data.get("html_url"),
                "clone_url": data.get("clone_url"),
                "private": bool(data.get("private", private)),
            }

        detail = ""
        try:
            body = resp.json()
            errs = body.get("errors")
            if isinstance(errs, list) and errs:
                detail = str(errs[0].get("message") or body.get("message") or "")
            else:
                detail = str(body.get("message") or "")
        except ValueError:
            detail = resp.text[:200]

        if resp.status_code == 422 and "already exists" in detail.lower():
            raise GitHubError(f"المستودع '{name}' موجود بالفعل في حسابك على GitHub.", status_code=409)
        if resp.status_code == 401:
            raise GitHubError("رمز GitHub غير صالح أو منتهي الصلاحية.", status_code=401)
        raise GitHubError(detail or f"فشل إنشاء مستودع GitHub (HTTP {resp.status_code}).", status_code=400)

    async def clone_repo(
        self,
        *,
        repo_url: str,
        target_dir: Path,
        branch: str | None = None,
    ) -> str:
        """Clone a GitHub repository into target_dir (which must not exist yet). Returns https clone_url."""
        _, _, clone_url = normalize_github_repo(repo_url)
        token, _ = await self.resolve_token()

        cmd = ["git", *_git_auth_args(token), "clone"]
        if branch and branch.strip():
            clean_branch = branch.strip()
            if not SAFE_BRANCH_RE.match(clean_branch) or clean_branch.startswith("-"):
                raise GitHubError("اسم الفرع (branch) غير صالح.", status_code=400)
            cmd.extend(["--branch", clean_branch])
        cmd.extend(["--", clone_url, str(target_dir)])

        try:
            proc = await asyncio.create_subprocess_exec(
                *cmd,
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
                env=_git_env(),
            )
            try:
                _, stderr_b = await asyncio.wait_for(proc.communicate(), timeout=180.0)
            except asyncio.TimeoutError:
                proc.kill()
                await proc.wait()
                raise GitHubError("انتهت مهلة استنساخ المستودع من GitHub.", status_code=504)
        except FileNotFoundError as exc:
            raise GitHubError("أداة git غير مثبتة على السيرفر.", status_code=500) from exc

        if proc.returncode != 0:
            err_text = _sanitize_secret(stderr_b.decode("utf-8", errors="replace").strip(), token)
            if "not found" in err_text.lower() or "could not read username" in err_text.lower():
                raise GitHubError(
                    "تعذّر الوصول للمستودع — تأكد من الرابط أو من صلاحيات حساب GitHub للمستودعات الخاصة.",
                    status_code=404,
                )
            raise GitHubError(f"فشل استيراد المستودع: {err_text.splitlines()[-1] if err_text else 'git clone failed'}")

        return clone_url

    async def _run_git(self, cwd: Path, args: list[str], token: str | None = None, timeout: float = 30.0) -> tuple[int, str, str]:
        cmd = ["git", *_git_auth_args(token), *args]
        proc = await asyncio.create_subprocess_exec(
            *cmd,
            cwd=str(cwd),
            stdin=asyncio.subprocess.DEVNULL,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
            env=_git_env(),
        )
        try:
            stdout_b, stderr_b = await asyncio.wait_for(proc.communicate(), timeout=timeout)
        except asyncio.TimeoutError:
            proc.kill()
            await proc.wait()
            raise GitHubError("انتهت مهلة تنفيذ أمر git.", status_code=504)
        out = _sanitize_secret(stdout_b.decode("utf-8", errors="replace").strip(), token)
        err = _sanitize_secret(stderr_b.decode("utf-8", errors="replace").strip(), token)
        return proc.returncode or 0, out, err

    async def ensure_git_and_push(
        self,
        *,
        workspace_path: Path,
        clone_url: str,
        project_name: str,
    ) -> None:
        """Ensure workspace is a git repo with at least one commit, link origin, and push."""
        token, _ = await self.resolve_token()

        if not (workspace_path / ".git").exists():
            rc, _, err = await self._run_git(workspace_path, ["init", "-b", "main"])
            if rc != 0:
                await self._run_git(workspace_path, ["init"])

        # Ensure user.name and user.email exist locally if not configured globally
        rc_name, out_name, _ = await self._run_git(workspace_path, ["config", "user.name"])
        if rc_name != 0 or not out_name:
            await self._run_git(workspace_path, ["config", "user.name", "Antigravity"])
        rc_email, out_email, _ = await self._run_git(workspace_path, ["config", "user.email"])
        if rc_email != 0 or not out_email:
            await self._run_git(workspace_path, ["config", "user.email", "antigravity@local"])

        # Ensure at least one commit exists so push succeeds
        rc_head, _, _ = await self._run_git(workspace_path, ["rev-parse", "--verify", "HEAD"])
        if rc_head != 0:
            entries = [p for p in workspace_path.iterdir() if p.name != ".git"]
            if not entries:
                readme = workspace_path / "README.md"
                readme.write_text(f"# {project_name}\n", encoding="utf-8")
            await self._run_git(workspace_path, ["add", "-A"])
            rc_commit, _, err_commit = await self._run_git(
                workspace_path, ["commit", "-m", "Initial commit"]
            )
            if rc_commit != 0:
                raise GitHubError(f"فشل إنشاء أول commit محلي: {err_commit}")

        # Detect current branch name
        rc_br, branch, _ = await self._run_git(workspace_path, ["rev-parse", "--abbrev-ref", "HEAD"])
        if rc_br != 0 or not branch or branch == "HEAD":
            branch = "main"

        # Set or update origin remote (clean URL without embedded token)
        rc_rem, _, _ = await self._run_git(workspace_path, ["remote", "get-url", "origin"])
        if rc_rem == 0:
            await self._run_git(workspace_path, ["remote", "set-url", "origin", clone_url])
        else:
            await self._run_git(workspace_path, ["remote", "add", "origin", clone_url])

        rc_push, _, err_push = await self._run_git(
            workspace_path,
            ["push", "-u", "origin", branch],
            token=token,
            timeout=120.0,
        )
        if rc_push != 0:
            raise GitHubError(
                f"تم إنشاء المستودع على GitHub لكن فشل الرفع (push): {err_push.splitlines()[-1] if err_push else 'git push failed'}",
                status_code=502,
            )
