# 格物志 WEB 静态站镜像（HTTPS 入口）。
# 构建上下文为仓库根，需先完成 `npm run build` 生成 apps/web/dist。
FROM nginx:1.28-alpine
COPY infra/deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY apps/web/dist/ /usr/share/nginx/html/
EXPOSE 80 443