#!/usr/bin/env bash
# 部署后冒烟：检查 Web 静态页、网关 ping 与公开检索接口，并打印容器状态。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

ENV_FILE="${1:-infra/deploy/.env}"
if [ ! -f "$ENV_FILE" ]; then
  echo "缺少 $ENV_FILE" >&2
  exit 1
fi
# 兼容 Windows 编辑后上传的 CRLF 配置，避免 bash 导出值带 \r 导致 URL 非法
if grep -q $'\r' "$ENV_FILE"; then
  sed -i 's/\r$//' "$ENV_FILE"
fi
set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

PORT="${ASP_WEB_HTTPS_PORT:-443}"
BASE="https://127.0.0.1:${PORT}"

fail=0
check() {
  local name="$1" url="$2" expect="$3" extra="${4:-}"
  local body status
  body="$(mktemp)"
  status="$(curl -ksS -o "$body" -w '%{http_code}' "$url" || true)"
  if [ "$status" = "$expect" ] && { [ -z "$extra" ] || grep -q "$extra" "$body"; }; then
    echo "PASS  $name  HTTP $status"
  else
    echo "FAIL  $name  HTTP $status（期望 $expect${extra:+ 且包含 $extra}）" >&2
    fail=1
  fi
  rm -f "$body"
}

check "Web 健康检查" "${BASE}/healthz" 200 "ok"
check "前端静态首页" "${BASE}/" 200 "<html"
check "网关 /api/v1/ping" "${BASE}/api/v1/ping" 200 "pong"
check "公开检索接口（空库）" "${BASE}/api/v1/search/outputs?q=test" 200 '"code"'

docker compose -f infra/deploy/docker-compose.yml --env-file "$ENV_FILE" ps
exit "$fail"