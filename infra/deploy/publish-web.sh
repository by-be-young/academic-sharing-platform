#!/usr/bin/env bash
# 在部署主机执行：把新构建的 dist 与现网旧哈希资源合并后原子替换，保留旧分片给已打开的页签。
# 用法：publish-web.sh <新 dist 目录>
# 环境变量：ASP_WEB_ASSET_RETAIN_DAYS（旧分片保留天数，默认 14）
set -euo pipefail

NEW_DIST="${1:?用法：publish-web.sh <新 dist 目录>}"
if [ ! -f "$NEW_DIST/index.html" ] || [ ! -d "$NEW_DIST/assets" ]; then
  echo "新构建目录缺少 index.html 或 assets：$NEW_DIST" >&2
  exit 1
fi

WEB_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/apps/web"
DIST="$WEB_ROOT/dist"
STAGE="$WEB_ROOT/dist.next"
PREV="$WEB_ROOT/dist.prev"
RETAIN_DAYS="${ASP_WEB_ASSET_RETAIN_DAYS:-14}"

rm -rf "$STAGE"
mkdir -p "$STAGE/assets"
cp -a "$NEW_DIST/." "$STAGE/"

# 合并旧版本内容哈希资源：新构建已有的同名文件以新构建为准，其余旧分片继续保留，
# 避免发布后仍打开的旧 index.html 在懒加载路由时因分片 404 而无法跳转。
if [ -d "$DIST/assets" ]; then
  for item in "$DIST"/assets/*; do
    [ -e "$item" ] || continue
    name="${item##*/}"
    if [ ! -e "$STAGE/assets/$name" ]; then
      cp -a "$item" "$STAGE/assets/$name"
    fi
  done
fi
find "$STAGE/assets" -type f -mtime "+$RETAIN_DAYS" -delete

# 同一文件系统内重命名切换：nginx 根目录按请求解析 dist 名称，无需重建或重启容器。
if [ -d "$DIST" ]; then
  rm -rf "$PREV"
  mv "$DIST" "$PREV"
fi
mv "$STAGE" "$DIST"
rm -rf "$PREV"

if [ ! -f "$DIST/index.html" ] || [ ! -d "$DIST/assets" ]; then
  echo "发布后校验失败：$DIST" >&2
  exit 1
fi
echo "published: $DIST"