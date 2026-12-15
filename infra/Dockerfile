FROM node:22-alpine AS build
WORKDIR /src
COPY admin/package*.json ./
RUN npm ci
COPY admin/ .
RUN npm run build
FROM nginx:stable-alpine
COPY infra/nginx.conf /etc/nginx/conf.d/default.conf
RUN sed -e 's#listen 80;#listen 443 ssl;\n    ssl_certificate /run/tls/fullchain.pem;\n    ssl_certificate_key /run/tls/privkey.pem;\n    ssl_protocols TLSv1.2 TLSv1.3;\n    add_header Strict-Transport-Security "max-age=31536000" always;#' /etc/nginx/conf.d/default.conf > /etc/nginx/secure.conf
COPY --from=build /src/dist /usr/share/nginx/html
