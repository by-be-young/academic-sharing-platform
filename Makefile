# =============================================================================
# 格物志（SCHOLARIS）· 学术成果分享平台 — 统一任务入口
#
# 前端不依赖本文件：在仓库根目录直接执行
#     npm install && npm run dev
# 即可起步（npm workspaces）。本文件中的 make 目标服务于 Linux / macOS / CI。
# =============================================================================

SHELL := bash
COMPOSE := docker compose -f infra/compose/docker-compose.yml
PY := python

.DEFAULT_GOAL := help
.PHONY: help up down logs migrate seed simulate collect etl dev fe test test-java test-py test-web \
        lint fmt index-rebuild dq build clean

help: ## 显示所有可用命令
	@grep -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) | awk 'BEGIN{FS=":.*?## "}{printf "  \033[36m%-16s\033[0m %s\n", $$1, $$2}'

## ---------- 环境 ----------
up: ## 启动本地全栈（mysql / es / redis / mq / minio / kibana）
	$(COMPOSE) up -d
	@echo "等待依赖就绪..." && sleep 20
	@$(MAKE) migrate

down: ## 停止并清理本地全栈
	$(COMPOSE) down

logs: ## 查看本地依赖日志
	$(COMPOSE) logs -f --tail=100

## ---------- 数据 ----------
migrate: ## 执行数据库迁移（Flyway）
	cd services && ./mvnw -q flyway:migrate

seed: ## 导入种子数据（领域分类、机构别名、同义词）
	$(PY) tools/cli/main.py seed --path data/seeds

simulate: ## 生成模拟成果数据（默认 12000 条）
	$(PY) tools/data-simulator/main.py --count $(or $(COUNT),12000) --out data/raw/simulated

collect: ## 触发一次采集任务（SOURCE=openalex|dblp|nsfc|patent|award）
	$(PY) -m collector.cli submit --source $(or $(SOURCE),openalex)

etl: ## 执行清洗 → 去重 → 消歧 → 归并 → 建索引
	$(PY) -m etl.cli run --input data/raw --all

dq: ## 运行数据质量门禁检查
	$(PY) -m etl.dq check --report docs/06-测试/数据质量报告.md

index-rebuild: ## 零停机重建 ES 索引（写新索引后切换别名）
	$(PY) -m etl.cli index-rebuild

## ---------- 开发 ----------
setup: ## 安装前端依赖（仓库根执行，npm workspaces）
	npm install

dev: ## 启动门户前端（http://localhost:5173）
	npm run dev

fe: dev ## 仅启动前端（同 dev）

build-web: ## 构建前端产物到 apps/web/dist
	npm run build

## ---------- 质量 ----------
lint: ## 静态检查：TypeScript + Checkstyle + Ruff + ArchUnit
	npm run typecheck
	cd services && ./mvnw -q checkstyle:check
	$(PY) -m ruff check data-plane tools

fmt: ## 代码格式化（前端 format 脚本与 Ruff 工程待接入）
	npm run format --workspace @asp/web
	$(PY) -m ruff format data-plane tools

test: test-java test-py test-web ## 运行全部测试

test-java: ## Java 单元与集成测试（Testcontainers）
	cd services && ./mvnw -q verify

test-py: ## Python 单元测试与覆盖率（核心模块 ≥ 80%）
	$(PY) -m pytest data-plane tools -q --cov=data-plane --cov-report=term-missing

test-web: ## 前端类型检查（单测接入后追加 vitest）
	npm run typecheck

e2e: ## 端到端冒烟测试（Playwright 依赖与用例待接入）
	npm run test:e2e --workspace @asp/web

build: ## 构建全部制品与镜像
	npm run build
	cd services && ./mvnw -q -DskipTests package
	docker build -f infra/docker/Dockerfile.data-plane -t asp/data-plane:local data-plane

clean: ## 清理构建产物
	cd services && ./mvnw -q clean
	rm -rf apps/*/dist apps/*/node_modules node_modules data-plane/**/__pycache__
