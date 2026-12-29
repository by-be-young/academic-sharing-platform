#!/usr/bin/env bash
# 本地与持续集成共用的离线检查，不启动容器或发布制品。
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."

python infra/docker/check_compose.py
python -m unittest discover -s infra/monitoring -p 'test_*.py'
python -m unittest discover -s infra/deploy -p 'test_*.py'
