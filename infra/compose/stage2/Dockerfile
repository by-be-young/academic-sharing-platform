# 只接收构建产物与指定数据面源码，不复制本地配置。
FROM eclipse-temurin:25-jre-jammy AS service
ARG MODULE
WORKDIR /app
COPY services/${MODULE}/target/${MODULE}-*.jar app.jar
RUN mkdir data && chown 10001:10001 data
USER 10001
ENV JAVA_TOOL_OPTIONS="-Xmx256m"
ENTRYPOINT ["java","-jar","app.jar"]

FROM python:3.12-slim AS etl
WORKDIR /work
COPY data-plane/pyproject.toml .
COPY data-plane/etl etl
COPY data-plane/commons commons
COPY data-plane/collector collector
COPY data-plane/bulk bulk
RUN pip install --no-cache-dir ".[mysql,mq]" cryptography
RUN mkdir -p /app/data /work/data && chown -R 10001:10001 /app/data /work/data
COPY infra/compose/stage2/bootstrap.py infra/compose/stage2/scholar_projection.py ./
COPY docs/05-构件设计/database/es/mappings/asp_scholars.template.json scholars.json
COPY docs/05-构件设计/database/es/mappings/asp_outputs.template.json template.json

FROM etl AS management
COPY --from=service /opt/java/openjdk /opt/java/openjdk
COPY --from=service /app /app
WORKDIR /app
RUN mkdir -p data && chown 10001:10001 data
USER 10001
ENTRYPOINT ["/opt/java/openjdk/bin/java","-Xmx256m","-jar","app.jar"]

FROM nginx:1.28-alpine AS web
COPY apps/web/dist /usr/share/nginx/html
COPY infra/compose/stage2/default.conf /etc/nginx/conf.d/default.conf
