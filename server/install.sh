#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Antigravity Server Bridge — Automated Linux Installer (Tailscale-Only)
# ==============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_FILE="${SCRIPT_DIR}/.env"
VENV_DIR="${SCRIPT_DIR}/.venv"
SERVICE_NAME="antigravity-bridge"
USER_PORT_OVERRIDE="${PORT:-}"
DEFAULT_PORT="${PORT:-8765}"
ROTATE_TOKEN="false"
SHOW_QR_ONLY="false"

for arg in "$@"; do
    case "$arg" in
        --rotate-token) ROTATE_TOKEN="true" ;;
        --show-qr) SHOW_QR_ONLY="true" ;;
        --help|-h)
            cat <<'EOF'
Usage: ./install.sh [--rotate-token] [--show-qr]

Options:
  --rotate-token                         Generate a fresh AUTH_TOKEN and restart service
  --show-qr                              Display current connection details and pairing QR code only

Environment overrides (optional):
  PORT=8765                              Preferred listening port (auto-checked for conflicts)
  ALLOWED_WORKSPACES=/path/a,/path/b     Comma-separated allowed project directories
  AGY_BIN=agy                            Path to Antigravity CLI binary
  AGY_STREAM_JSON=true                   Enable stream-json session continuity (default: true)
  USE_PTY=true                           Enable PTY streaming when stream-json is disabled
EOF
            exit 0
            ;;
    esac
done

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
BOLD='\033[1m'
NC='\033[0m'

info()  { echo -e "${CYAN}[INFO]${NC} $*"; }
ok()    { echo -e "${GREEN}[OK]${NC} $*"; }
warn()  { echo -e "${YELLOW}[WARN]${NC} $*"; }
error() { echo -e "${RED}[ERROR]${NC} $*" >&2; }

print_pairing_qr() {
    local host="$1"
    local port="$2"
    local token="$3"
    local py_bin="${VENV_DIR}/bin/python"
    if [[ ! -x "${py_bin}" ]]; then
        py_bin="$(command -v python3 || true)"
    fi
    if [[ -z "${py_bin}" ]]; then
        return 0
    fi

    local pair_uri
    pair_uri="$("${py_bin}" - "${host}" "${port}" "${token}" <<'PY'
import sys, urllib.parse
host, port, token = sys.argv[1], sys.argv[2], sys.argv[3]
qs = urllib.parse.urlencode({"host": host, "port": port, "token": token})
print(f"antigravity://connect?{qs}")
PY
)"
    echo -e "  ${BOLD}Quick-Pair URI :${NC} ${pair_uri}"
    echo ""
    "${py_bin}" - "${pair_uri}" <<'PY' || true
import sys
uri = sys.argv[1]
try:
    import segno
    print("  Scan this QR code from Antigravity Android (Settings -> Scan QR):")
    print("")
    qr = segno.make(uri, error="m")
    qr.terminal(compact=True)
except Exception:
    print("  (Tip: install 'segno' in .venv to render terminal QR codes)")
PY
}

if [[ "${SHOW_QR_ONLY}" == "true" ]]; then
    if [[ ! -f "${ENV_FILE}" ]]; then
        error "No configuration found at ${ENV_FILE}. Run ./install.sh first."
        exit 1
    fi
    CUR_HOST="$(grep -E '^TAILSCALE_HOST=' "${ENV_FILE}" | head -n1 | cut -d= -f2- | tr -d '[:space:]' || true)"
    CUR_PORT="$(grep -E '^PORT=' "${ENV_FILE}" | head -n1 | cut -d= -f2- | tr -d '[:space:]' || true)"
    CUR_TOKEN="$(grep -E '^AUTH_TOKEN=' "${ENV_FILE}" | head -n1 | cut -d= -f2- | tr -d '[:space:]' || true)"
    echo -e "${GREEN}${BOLD}============================================================${NC}"
    echo -e "${GREEN}${BOLD}   Antigravity Server Bridge — Pairing Information          ${NC}"
    echo -e "${GREEN}${BOLD}============================================================${NC}"
    echo -e "  ${BOLD}Tailscale Host :${NC} ${CUR_HOST}"
    echo -e "  ${BOLD}Port           :${NC} ${CUR_PORT}"
    echo -e "  ${BOLD}Auth Token     :${NC} ${CUR_TOKEN}"
    print_pairing_qr "${CUR_HOST}" "${CUR_PORT}" "${CUR_TOKEN}"
    echo -e "${GREEN}${BOLD}============================================================${NC}"
    exit 0
fi

# Resolve real user when invoked via sudo
TARGET_USER="${SUDO_USER:-$(id -un)}"
TARGET_HOME="$(getent passwd "${TARGET_USER}" | cut -d: -f6)"
if [[ -z "${TARGET_HOME}" ]]; then
    TARGET_HOME="${HOME}"
fi

echo -e "${BOLD}============================================================${NC}"
echo -e "${BOLD}   Antigravity Server Bridge Installer (Tailscale-Only)     ${NC}"
echo -e "${BOLD}============================================================${NC}"

# 1. Verify Python 3.10+ and venv
if ! command -v python3 >/dev/null 2>&1; then
    error "python3 is not installed. Install Python 3.10+ first (e.g. sudo apt install python3 python3-venv)."
    exit 1
fi

PY_VERSION="$(python3 -c 'import sys; print(f"{sys.version_info.major}.{sys.version_info.minor}")')"
python3 -c 'import sys; raise SystemExit(0 if sys.version_info >= (3, 10) else 1)' || {
    error "Python 3.10+ is required (found ${PY_VERSION})."
    exit 1
}
ok "Python ${PY_VERSION} detected."

if ! python3 -m venv --help >/dev/null 2>&1; then
    error "python3-venv is missing. Install it with: sudo apt-get install -y python3-venv"
    exit 1
fi

# 2. Detect Tailscale IPv4 strictly (NEVER bind to 0.0.0.0)
if ! command -v tailscale >/dev/null 2>&1; then
    error "Tailscale is not installed. Install it first: https://tailscale.com/download/linux"
    error "This bridge strictly requires Tailscale (100.x.x.x) and refuses to bind to 0.0.0.0."
    exit 1
fi

TAILSCALE_IP="$(tailscale ip -4 2>/dev/null | head -n 1 | tr -d '[:space:]' || true)"
if [[ -z "${TAILSCALE_IP}" ]] || ! python3 -c "import ipaddress, sys; ip=ipaddress.ip_address(sys.argv[1]); sys.exit(0 if ip in ipaddress.ip_network('100.64.0.0/10') else 1)" "${TAILSCALE_IP}" 2>/dev/null; then
    error "Could not detect a valid Tailscale IPv4 address (100.x.x.x)."
    error "Make sure Tailscale is running and authenticated: sudo tailscale up"
    exit 1
fi
ok "Tailscale IPv4 detected: ${TAILSCALE_IP}"

# 3. Check if agy CLI is installed (warn if missing, don't block bridge install)
AGY_PATH="${AGY_BIN:-$(command -v agy 2>/dev/null || true)}"
if [[ -z "${AGY_PATH}" ]] && [[ -x "${TARGET_HOME}/.local/bin/agy" ]]; then
    AGY_PATH="${TARGET_HOME}/.local/bin/agy"
fi
if [[ -n "${AGY_PATH}" ]]; then
    ok "Antigravity CLI found: ${AGY_PATH}"
else
    warn "Antigravity CLI (agy) was not found in PATH."
    warn "Install it with: curl -fsSL https://antigravity.google/cli/install.sh | bash"
    warn "Then sign in once over SSH by running: agy"
    AGY_PATH="agy"
fi

# 4. Create isolated Python virtual environment & install dependencies
info "Creating isolated Python virtual environment at ${VENV_DIR}..."
python3 -m venv "${VENV_DIR}"
"${VENV_DIR}/bin/pip" install --upgrade pip --quiet
"${VENV_DIR}/bin/pip" install -r "${SCRIPT_DIR}/requirements.txt" --quiet
ok "Virtual environment ready."

# 5. Preserve existing port when our own service is already active, otherwise check availability
EXISTING_PORT=""
if [[ -f "${ENV_FILE}" ]]; then
    EXISTING_PORT="$(grep -E '^PORT=' "${ENV_FILE}" | head -n1 | cut -d= -f2- | tr -d '[:space:]' || true)"
    if [[ -z "${USER_PORT_OVERRIDE}" ]] && [[ -n "${EXISTING_PORT}" ]]; then
        DEFAULT_PORT="${EXISTING_PORT}"
    fi
fi

SERVICE_ALREADY_RUNNING="false"
if command -v systemctl >/dev/null 2>&1; then
    if [[ "$(id -u)" -eq 0 ]] && systemctl is-active --quiet "${SERVICE_NAME}.service" 2>/dev/null; then
        SERVICE_ALREADY_RUNNING="true"
    elif [[ "$(id -u)" -ne 0 ]] && systemctl --user is-active --quiet "${SERVICE_NAME}.service" 2>/dev/null; then
        SERVICE_ALREADY_RUNNING="true"
    fi
fi

if [[ "${SERVICE_ALREADY_RUNNING}" == "true" ]] && [[ -n "${EXISTING_PORT}" ]] && [[ "${DEFAULT_PORT}" == "${EXISTING_PORT}" ]]; then
    CHOSEN_PORT="${EXISTING_PORT}"
    ok "Preserving active service port ${CHOSEN_PORT} (will restart ${SERVICE_NAME}.service in place)."
else
    CHOSEN_PORT="$("${VENV_DIR}/bin/python" - "${TAILSCALE_IP}" "${DEFAULT_PORT}" <<'PY'
import socket, sys

host = sys.argv[1]
preferred = int(sys.argv[2])

def is_free(h: str, p: int) -> bool:
    for probe_host in {h, "127.0.0.1"}:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            s.settimeout(0.25)
            try:
                if s.connect_ex((probe_host, p)) == 0:
                    return False
            except OSError:
                pass
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        try:
            s.bind((h, p))
            return True
        except OSError:
            return False

for candidate in range(preferred, preferred + 100):
    if is_free(host, candidate):
        print(candidate)
        raise SystemExit(0)
raise SystemExit(1)
PY
)"

    if [[ "${CHOSEN_PORT}" != "${DEFAULT_PORT}" ]]; then
        warn "Port ${DEFAULT_PORT} is already in use by another process — selected free port ${CHOSEN_PORT}."
    else
        ok "Port ${CHOSEN_PORT} is available on ${TAILSCALE_IP}."
    fi
fi

# 6. Generate or preserve secure AUTH_TOKEN
AUTH_TOKEN=""
if [[ -f "${ENV_FILE}" ]] && [[ "${ROTATE_TOKEN}" != "true" ]]; then
    EXISTING_TOKEN="$(grep -E '^AUTH_TOKEN=' "${ENV_FILE}" | head -n1 | cut -d= -f2- | tr -d '[:space:]' || true)"
    if [[ ${#EXISTING_TOKEN} -ge 16 ]] && [[ "${EXISTING_TOKEN}" != CHANGE_ME* ]]; then
        AUTH_TOKEN="${EXISTING_TOKEN}"
        ok "Preserved existing AUTH_TOKEN from ${ENV_FILE} (pass --rotate-token to regenerate)."
    fi
fi

if [[ -z "${AUTH_TOKEN}" ]]; then
    AUTH_TOKEN="$("${VENV_DIR}/bin/python" -c 'import secrets; print(secrets.token_urlsafe(36))')"
    ok "Generated new cryptographically secure AUTH_TOKEN."
fi

# 7. Configure ALLOWED_WORKSPACES
WORKSPACES="${ALLOWED_WORKSPACES:-}"
if [[ -z "${WORKSPACES}" ]] && [[ -f "${ENV_FILE}" ]]; then
    WORKSPACES="$(grep -E '^ALLOWED_WORKSPACES=' "${ENV_FILE}" | head -n1 | cut -d= -f2- || true)"
fi
if [[ -z "${WORKSPACES}" ]]; then
    DEFAULT_WS="${TARGET_HOME}/projects"
    if [[ ! -d "${DEFAULT_WS}" ]]; then
        DEFAULT_WS="${TARGET_HOME}"
    fi
    if [[ -t 0 ]]; then
        read -r -p "Enter allowed workspace directories (comma-separated) [${DEFAULT_WS}]: " USER_WS || true
        WORKSPACES="${USER_WS:-${DEFAULT_WS}}"
    else
        WORKSPACES="${DEFAULT_WS}"
    fi
fi

STREAM_JSON_VAL="${AGY_STREAM_JSON:-true}"
USE_PTY_VAL="${USE_PTY:-true}"
DATA_DIR_VAL="${BRIDGE_DATA_DIR:-${TARGET_HOME}/.gemini/antigravity-bridge}"

# 8. Write .env with strict permissions (chmod 600)
cat > "${ENV_FILE}" <<EOF
# Auto-generated by server/install.sh on $(date -u +"%Y-%m-%dT%H:%M:%SZ")
# NEVER commit this file to Git!
TAILSCALE_HOST=${TAILSCALE_IP}
PORT=${CHOSEN_PORT}
AUTO_PORT_FALLBACK=false
AUTH_TOKEN=${AUTH_TOKEN}
ALLOWED_WORKSPACES=${WORKSPACES}
AGY_BIN=${AGY_PATH}
AGY_EXTRA_ARGS=
USE_PTY=${USE_PTY_VAL}
AGY_STREAM_JSON=${STREAM_JSON_VAL}
BRIDGE_DATA_DIR=${DATA_DIR_VAL}
TASK_TIMEOUT_SECONDS=0
MCP_CONFIG_PATH=${TARGET_HOME}/.gemini/config/mcp_config.json
EOF
chmod 600 "${ENV_FILE}"
if [[ "$(id -u)" -eq 0 ]] && [[ "${TARGET_USER}" != "root" ]]; then
    chown "${TARGET_USER}:${TARGET_USER}" "${ENV_FILE}"
    chown -R "${TARGET_USER}:${TARGET_USER}" "${VENV_DIR}"
fi
ok "Wrote secured configuration to ${ENV_FILE} (permissions 600)."

# 9. Create & start/restart systemd service
SERVICE_PATH_ENV="${TARGET_HOME}/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
SERVICE_CONTENT="[Unit]
Description=Antigravity Server Bridge (Tailscale-Only)
After=network-online.target tailscaled.service
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=${SCRIPT_DIR}
Environment=\"PATH=${SERVICE_PATH_ENV}\"
EnvironmentFile=${ENV_FILE}
ExecStart=${VENV_DIR}/bin/python ${SCRIPT_DIR}/main.py
Restart=on-failure
RestartSec=3
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
"

SYSTEMD_INSTALLED="false"
if command -v systemctl >/dev/null 2>&1; then
    if [[ "$(id -u)" -eq 0 ]]; then
        UNIT_FILE="/etc/systemd/system/${SERVICE_NAME}.service"
        cat > "${UNIT_FILE}" <<EOF
[Unit]
Description=Antigravity Server Bridge (Tailscale-Only)
After=network-online.target tailscaled.service
Wants=network-online.target

[Service]
Type=simple
User=${TARGET_USER}
Group=$(id -gn "${TARGET_USER}")
WorkingDirectory=${SCRIPT_DIR}
Environment="HOME=${TARGET_HOME}"
Environment="PATH=${SERVICE_PATH_ENV}"
EnvironmentFile=${ENV_FILE}
ExecStart=${VENV_DIR}/bin/python ${SCRIPT_DIR}/main.py
Restart=on-failure
RestartSec=3
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
EOF
        systemctl daemon-reload
        systemctl enable "${SERVICE_NAME}.service"
        systemctl restart "${SERVICE_NAME}.service"
        SYSTEMD_INSTALLED="system"
        ok "Installed and started system systemd service: ${SERVICE_NAME}.service"
    else
        USER_SYSTEMD_DIR="${TARGET_HOME}/.config/systemd/user"
        mkdir -p "${USER_SYSTEMD_DIR}"
        UNIT_FILE="${USER_SYSTEMD_DIR}/${SERVICE_NAME}.service"
        echo "${SERVICE_CONTENT/WantedBy=multi-user.target/WantedBy=default.target}" > "${UNIT_FILE}"
        if systemctl --user daemon-reload >/dev/null 2>&1; then
            systemctl --user enable "${SERVICE_NAME}.service"
            systemctl --user restart "${SERVICE_NAME}.service"
            if command -v loginctl >/dev/null 2>&1; then
                loginctl enable-linger "${TARGET_USER}" >/dev/null 2>&1 || true
            fi
            SYSTEMD_INSTALLED="user"
            ok "Installed and started user systemd service: ${SERVICE_NAME}.service"
        else
            warn "User systemd session is unavailable in this shell."
            warn "You can install as a system service with: sudo ./install.sh"
            warn "Or run manually: ${VENV_DIR}/bin/python ${SCRIPT_DIR}/main.py"
        fi
    fi
else
    warn "systemctl not found. Run manually with: ${VENV_DIR}/bin/python ${SCRIPT_DIR}/main.py"
fi

# 10. Live health check if systemd started the service
if [[ "${SYSTEMD_INSTALLED}" != "false" ]]; then
    sleep 2
    if command -v curl >/dev/null 2>&1; then
        if curl -fsS -H "Authorization: Bearer ${AUTH_TOKEN}" "http://${TAILSCALE_IP}:${CHOSEN_PORT}/api/health" >/dev/null 2>&1; then
            ok "Health check passed on http://${TAILSCALE_IP}:${CHOSEN_PORT}/api/health"
        else
            warn "Service started, but health check did not respond yet. Check logs with:"
            if [[ "${SYSTEMD_INSTALLED}" == "system" ]]; then
                echo "  sudo journalctl -u ${SERVICE_NAME} -n 30 --no-pager"
            else
                echo "  journalctl --user -u ${SERVICE_NAME} -n 30 --no-pager"
            fi
        fi
    fi
fi

# 11. Print ready-to-use connection details + QR code for the Android app
echo ""
echo -e "${GREEN}${BOLD}============================================================${NC}"
echo -e "${GREEN}${BOLD}   Antigravity Server Bridge Installed Successfully!        ${NC}"
echo -e "${GREEN}${BOLD}============================================================${NC}"
echo -e "  ${BOLD}Tailscale Host :${NC} ${TAILSCALE_IP}"
echo -e "  ${BOLD}Port           :${NC} ${CHOSEN_PORT}"
echo -e "  ${BOLD}HTTP Base URL  :${NC} http://${TAILSCALE_IP}:${CHOSEN_PORT}"
echo -e "  ${BOLD}WebSocket URL  :${NC} ws://${TAILSCALE_IP}:${CHOSEN_PORT}/ws/chat"
echo -e "  ${BOLD}Auth Token     :${NC} ${AUTH_TOKEN}"
echo -e "  ${BOLD}Workspaces     :${NC} ${WORKSPACES}"
echo ""
print_pairing_qr "${TAILSCALE_IP}" "${CHOSEN_PORT}" "${AUTH_TOKEN}"
echo -e "${GREEN}${BOLD}============================================================${NC}"
echo ""
echo -e "Tip: Show the pairing QR code anytime with: ./install.sh --show-qr"
echo -e "Quick verification command (from your server or any Tailscale device):"
echo -e "  curl -H \"Authorization: Bearer ${AUTH_TOKEN}\" http://${TAILSCALE_IP}:${CHOSEN_PORT}/api/health"
echo ""
