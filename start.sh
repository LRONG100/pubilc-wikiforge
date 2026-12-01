#!/usr/bin/env bash
# ============================================================
# WikiForge 一键启动脚本（换电脑也能用）
# 用法：bash start.sh      （Git Bash / WSL / macOS / Linux）
# 做的事：检查 Docker → 首次配置 .env → 拉齐镜像（国内源优先）
#        → 构建并启动全套 → 等待就绪 → 打印访问信息
# ============================================================
set -u
cd "$(dirname "$0")"

say()  { printf "\033[36m[WikiForge]\033[0m %s\n" "$*"; }
ok()   { printf "  \033[32m✓\033[0m %s\n" "$*"; }
fail() { printf "  \033[31m✗\033[0m %s\n" "$*"; }

# ---------- 0) Docker 检查（Windows 尝试自动拉起 Docker Desktop） ----------
if ! docker ps >/dev/null 2>&1; then
  say "Docker 未运行，尝试启动 Docker Desktop …"
  if command -v powershell >/dev/null 2>&1; then
    powershell -NoProfile -Command "Start-Process 'C:\Users\'+[Environment]::UserName+'\AppData\Local\Programs\DockerDesktop\Docker Desktop.exe'" 2>/dev/null || true
  fi
  for i in $(seq 1 60); do docker ps >/dev/null 2>&1 && break; sleep 3; done
  if ! docker ps >/dev/null 2>&1; then
    fail "Docker 仍未就绪。请手动启动 Docker Desktop 后重跑本脚本"
    echo "  安装地址: https://www.docker.com/products/docker-desktop/"
    exit 1
  fi
fi
ok "Docker 就绪"

# ---------- 1) .env（LLM 密钥，首次交互配置；不进 git） ----------
if [ ! -f .env ]; then
  say "首次运行：请配置 LLM 接入（OpenAI 兼容端点）"
  read -r -p "  LLM_BASE_URL (如 https://api.deepseek.com/v1): " LLM_BASE_URL
  read -r -s -p "  LLM_API_KEY: " LLM_API_KEY; echo
  read -r -p "  LLM_MODEL (如 deepseek-chat): " LLM_MODEL
  JWT_SECRET=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | cut -c1-40)
  cat > .env <<EOF
LLM_BASE_URL=$LLM_BASE_URL
LLM_API_KEY=$LLM_API_KEY
LLM_MODEL=$LLM_MODEL
JWT_SECRET=$JWT_SECRET
EOF
  ok ".env 已生成（已 gitignore，不会进仓库）"
else
  ok ".env 已存在，跳过配置"
fi

# ---------- 2) 基础镜像（本地已有则跳过；没有则走 DaoCloud 镜像源，失败回退直连） ----------
pull_one() { # $1=镜像源路径  $2=本地目标名
  if docker image inspect "$2" >/dev/null 2>&1; then
    ok "$2（本地已有）"
    return 0
  fi
  if docker pull "docker.m.daocloud.io/$1" >/dev/null 2>&1; then
    docker tag "docker.m.daocloud.io/$1" "$2" && ok "$2（镜像源拉取）"
  elif docker pull "$2" >/dev/null 2>&1; then
    ok "$2（直连拉取）"
  else
    fail "$2 拉取失败——请检查网络，或配置 Docker 代理后重跑"
    return 1
  fi
}

say "检查基础镜像（首次会较慢，约 1~2GB）"
pull_one library/mysql:8 mysql:8 || true
pull_one apache/rocketmq:5.3.1 apache/rocketmq:5.3.1 || true
pull_one library/elasticsearch:8.11.3 docker.elastic.co/elasticsearch/elasticsearch:8.11.3 || true
pull_one library/node:20-alpine node:20-alpine || true
pull_one library/maven:3.9-eclipse-temurin-21 maven:3.9-eclipse-temurin-21 || true
pull_one library/eclipse-temurin:21-jre eclipse-temurin:21-jre || true

# ---------- 3) 构建 + 启动 ----------
say "构建应用镜像并启动全套服务（首次构建约 5~10 分钟；node/maven 均已走国内源）"
docker compose up --build -d

# ---------- 4) 等待就绪并打印入口 ----------
say "等待应用就绪 …"
for i in $(seq 1 60); do
  curl -sf --max-time 2 http://localhost:8080/api/ping >/dev/null 2>&1 && break
  sleep 3
done
echo
if curl -sf --max-time 3 http://localhost:8080/api/ping >/dev/null 2>&1; then
  say "================ 启动完成 ================"
  echo "  管理台:   http://localhost:8080"
  echo "  登录账号: admin / admin123"
  echo "  其他角色: reviewer/review123 · contributor/contrib123 · reader/read123"
  echo "  数据:     知识库在 ./data/wiki（容器挂载，重建不丢）"
  echo "  停止:     docker compose down"
  echo "=========================================="
else
  fail "应用尚未就绪。查看日志: docker compose logs app"
fi
