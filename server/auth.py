"""Constant-time Bearer token authentication for HTTP and WebSocket endpoints."""

from __future__ import annotations

import hmac
from fastapi import Header, HTTPException, Request, WebSocket, status


def _extract_bearer(authorization: str | None) -> str | None:
    if not authorization:
        return None
    parts = authorization.strip().split(" ", 1)
    if len(parts) != 2 or parts[0].lower() != "bearer":
        return None
    token = parts[1].strip()
    return token or None


def verify_token(candidate: str | None, expected: str) -> bool:
    """Compare bearer token in constant time to prevent timing attacks."""
    if not candidate or not expected:
        return False
    return hmac.compare_digest(candidate.encode("utf-8"), expected.encode("utf-8"))


async def require_bearer_auth(
    request: Request,
    authorization: str | None = Header(default=None),
) -> str:
    """FastAPI dependency enforcing `Authorization: Bearer <AUTH_TOKEN>` on HTTP routes."""
    expected: str = request.app.state.settings.auth_token
    token = _extract_bearer(authorization)
    if not verify_token(token, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing Authorization Bearer token.",
            headers={"WWW-Authenticate": "Bearer"},
        )
    return token  # type: ignore[return-value]


async def authenticate_websocket(websocket: WebSocket) -> bool:
    """Authenticate a WebSocket connection via `Authorization: Bearer` header (or `?token=` fallback)."""
    expected: str = websocket.app.state.settings.auth_token
    header_token = _extract_bearer(websocket.headers.get("authorization"))
    query_token = websocket.query_params.get("token")
    candidate = header_token or query_token
    if not verify_token(candidate, expected):
        await websocket.close(code=4401, reason="Unauthorized: invalid Bearer token")
        return False
    return True
