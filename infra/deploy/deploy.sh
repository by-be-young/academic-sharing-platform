#!/usr/bin/env bash
# 在华为云 ECS 上执行：校验配置、准备证书、构建并启动全栈编排、等待网关与全栈健康。
# 前置：已安装 Docker 与 Compose（infra/deploy/bootstrap-ecs.sh），仅操作本机 Docker，不调用华为云 API。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

ENV_FILE="${1:-infra/deploy/.env}"
COMPOSE=(docker compose -f infra/deploy/docker-compose.yml --env-file "$ENV_FILE")

if [ ! -f "$ENV_FILE" ]; then
  echo "缺少 $ENV_FILE：请从 infra/deploy/.env.example 复制并填写" >&2
  exit 1
fi
# 兼容 Windows 编辑后上传的 CRLF 配置，避免 bash 导出值带 \r 导致端口解析失败
if grep -q $'\r' "$ENV_FILE"; then
  sed -i 's/\r$//' "$ENV_FILE"
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

required=(
  ASP_PUBLIC_ORIGIN ASP_DB_PASSWORD ASP_ROOT_PASSWORD ASP_REDIS_PASSWORD ASP_MQ_PASSWORD
  ASP_AUTH_JWT_SECRET ASP_SERVICE_TOKEN ASP_SEARCH_CURSOR_KEY ASP_CLAIM_PRIVATE_KEY
  ASP_AUTH_BOOTSTRAP_USERNAME ASP_AUTH_BOOTSTRAP_PASSWORD
)
for name in "${required[@]}"; do
  value="${!name:-}"
  if [ -z "$value" ] || [[ "$value" == *"<"* ]] || [[ "$value" == *"change-me"* ]]; then
    echo "环境变量 $name 未填写或仍为占位值（$ENV_FILE）" >&2
    exit 1
  fi
done
if [[ "$ASP_PUBLIC_ORIGIN" != https://* ]]; then
  echo "ASP_PUBLIC_ORIGIN 必须以 https:// 开头（认证刷新 Cookie 带 Secure）" >&2
  exit 1
fi

# 证书：无现成证书时生成一年期自签证书；正式入口可替换为可信证书后重启 web。
CERT_DIR="infra/deploy/certs"
mkdir -p "$CERT_DIR" infra/deploy/acme-webroot
if [ ! -f "$CERT_DIR/fullchain.pem" ] || [ ! -f "$CERT_DIR/privkey.pem" ]; then
  host="${ASP_PUBLIC_ORIGIN#*://}"
  host="${host%%:*}"
  host="${host%%/*}"
  if [[ "$host" =~ ^[0-9.]+$ ]]; then
    san="IP:${host}"
  else
    san="DNS:${host}"
  fi
  openssl req -x509 -newkey rsa:2048 -nodes -days 365 \
    -subj "/CN=${host}" \
    -addext "subjectAltName=${san}" \
    -keyout "$CERT_DIR/privkey.pem" -out "$CERT_DIR/fullchain.pem" 2>/dev/null
  chmod 600 "$CERT_DIR/privkey.pem"
  echo "已生成自签证书：$CERT_DIR（浏览器需手动信任；正式入口请替换为可信证书）"
fi

"${COMPOSE[@]}" up -d --build --remove-orphans --wait --wait-timeout 480

HOST_PORT="${ASP_WEB_HTTPS_PORT:-443}"
deadline=$((SECONDS + 240))
until curl -ksSf "https://127.0.0.1:${HOST_PORT}/api/v1/ping" 2>/dev/null | grep -q pong; do
  if [ "$SECONDS" -ge "$deadline" ]; then
    echo "网关在 240 秒内未就绪；请检查 '${COMPOSE[*]} ps' 与 logs" >&2
    exit 1
  fi
  sleep 3
done

"${COMPOSE[@]}" ps
echo "部署完成：${ASP_PUBLIC_ORIGIN}/（请执行 infra/deploy/smoke.sh 复核）"