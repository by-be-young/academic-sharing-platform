# 数据面镜像：承载 etl.index consume 与 references 快照生成，附带 ES Mapping 模板。
# 构建上下文为仓库根；镜像内工作目录 /work 与仓库根相对路径约定一致。
FROM python:3.12-slim-bookworm
# 默认使用华为云 PyPI 镜像，便于 ECS 内构建；本机/其他环境可通过 --build-arg PIP_INDEX_URL 覆盖。
ARG PIP_INDEX_URL=https://repo.huaweicloud.com/repository/pypi/simple/
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1
WORKDIR /work
COPY data-plane/ /work/data-plane/
RUN pip install --no-cache-dir -i "${PIP_INDEX_URL}" "./data-plane[mysql,mq]"
COPY docs/05-构件设计/database/es/mappings/ /work/docs/05-构件设计/database/es/mappings/
RUN useradd --uid 10001 --create-home scholaris \
    && mkdir -p /references \
    && chown -R 10001:10001 /references /work
USER 10001:10001