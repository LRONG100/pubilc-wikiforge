# ============ WikiForge 多阶段构建 ============
# ① 前端构建（node）
FROM node:20-alpine AS web
WORKDIR /build/wikiforge-web
COPY wikiforge-web/package*.json ./
RUN npm install --registry=https://registry.npmmirror.com
COPY wikiforge-web/ ./
# vite.config 的 outDir 是 ../wikiforge-admin/...（相对本目录），容器内同样成立
RUN npm run build

# ② 后端构建（maven，走国内镜像）
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY docker/maven-settings.xml /root/.m2/settings.xml
COPY . .
# 把前端产物放进后端静态目录
COPY --from=web /build/wikiforge-admin/src/main/resources/static /src/wikiforge-admin/src/main/resources/static
RUN mvn -B -pl wikiforge-admin -am package -DskipTests

# ③ 运行时（JRE 21）
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/wikiforge-admin/target/wikiforge-admin-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
