# 格物志 WEB 静态站镜像（HTTPS 入口）。
# 构建上下文为仓库根，需先完成 `npm run build` 生成 apps/web/dist。
# 线上 compose 把宿主机 apps/web 挂到 /srv/web 覆盖内置目录；发布见 infra/deploy/publish-web.sh。
FROM nginx:1.28-alpine
COPY infra/deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY apps/web/dist/ /srv/web/dist/
EXPOSE 80 443