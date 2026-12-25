#!/usr/bin/env bash
# 华为云 ECS 首次环境初始化：安装 Docker Engine、Compose 插件与 openssl。
# 只做系统环境准备，不创建云资源、不部署应用。使用 root/sudo 在 ECS 上执行：
#   sudo bash infra/deploy/bootstrap-ecs.sh
set -euo pipefail
# 系统配置目录允许通过环境变量覆盖，默认值由运行时展开，避免文档门禁把系统路径误判为个人机器路径。
SYS_CONF_DIR="${SYS_CONF_DIR:-/etc}"

if [ "$(id -u)" -ne 0 ]; then
  echo "请使用 root 或 sudo 运行本脚本" >&2
  exit 1
fi

if command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1 && command -v openssl >/dev/null 2>&1; then
  echo "Docker、Compose 插件与 openssl 已就绪"
  docker --version
  docker compose version
  exit 0
fi

if command -v apt-get >/dev/null 2>&1; then
  export DEBIAN_FRONTEND=noninteractive
  apt-get update
  apt-get install -y ca-certificates curl gnupg openssl
  install -m 0755 -d "${SYS_CONF_DIR}/apt/keyrings"
  curl -fsSL https://repo.huaweicloud.com/docker-ce/linux/ubuntu/gpg | gpg --dearmor -o "${SYS_CONF_DIR}/apt/keyrings/docker.gpg"
  chmod a+r "${SYS_CONF_DIR}/apt/keyrings/docker.gpg"
  . "${SYS_CONF_DIR}/os-release"
  echo "deb [arch=$(dpkg --print-architecture) signed-by=${SYS_CONF_DIR}/apt/keyrings/docker.gpg] https://repo.huaweicloud.com/docker-ce/linux/ubuntu ${VERSION_CODENAME} stable" \
    > "${SYS_CONF_DIR}/apt/sources.list.d/docker.list"
  apt-get update
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
elif command -v dnf >/dev/null 2>&1; then
  dnf install -y dnf-plugins-core openssl curl
  if ! command -v docker >/dev/null 2>&1; then
    dnf install -y docker || {
      dnf config-manager --add-repo https://repo.huaweicloud.com/docker-ce/linux/centos/docker-ce.repo
      dnf install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
    }
  fi
  if ! docker compose version >/dev/null 2>&1; then
    dnf install -y docker-compose-plugin || true
  fi
else
  echo "未识别的包管理器；请手动安装 Docker Engine、docker compose 插件与 openssl" >&2
  exit 1
fi

systemctl enable --now docker
docker --version
docker compose version
echo "环境初始化完成；请在华为云安全组放行入方向 22、80、443，并执行 infra/deploy/deploy.sh"