FROM node:22-alpine AS web
WORKDIR /web
COPY admin/package*.json ./
RUN npm ci
COPY admin/ .
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY backend/pom.xml .
COPY backend/src src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends nginx redis-server tini \
    && rm -rf /var/lib/apt/lists/* /etc/nginx/sites-enabled/default \
    && mkdir /app && chown 10001:10001 /app \
    && chown -R 10001:10001 /var/lib/nginx /var/log/nginx \
    && sed -i 's|^pid .*;|pid /tmp/nginx.pid;|; /^user /d' /etc/nginx/nginx.conf
WORKDIR /app
COPY --from=build /src/target/nodi-*.jar app.jar
COPY --from=web /web/dist/ /usr/share/nginx/html/
COPY infra/nginx.conf /etc/nginx/conf.d/nodi.conf
RUN sed -i 's/listen 80;/listen 8081;/;s/backend:8080/127.0.0.1:8080/g' /etc/nginx/conf.d/nodi.conf
COPY infra/railway-start.sh /app/start.sh
USER 10001
EXPOSE 8081
ENTRYPOINT ["/usr/bin/tini","-g","--","/bin/bash","/app/start.sh"]
