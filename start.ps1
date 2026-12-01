# ============================================================
# WikiForge 一键启动脚本 · Windows PowerShell 版
# 用法：右键"使用 PowerShell 运行"，或：
#   powershell -ExecutionPolicy Bypass -File start.ps1
# 做的事：检查/拉起 Docker → 首次配置 .env → 拉齐镜像（国内源优先）
#        → 构建并启动全套 → 等待就绪 → 打印访问信息
# ============================================================
#requires -Version 5.1
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot

function Say  ($m) { Write-Host "[WikiForge] $m" -ForegroundColor Cyan }
function Ok   ($m) { Write-Host "  ✓ $m" -ForegroundColor Green }
function Fail ($m) { Write-Host "  ✗ $m" -ForegroundColor Red }

# ---------- 0) Docker 检查（尝试自动拉起 Docker Desktop） ----------
docker ps *> $null
if ($LASTEXITCODE -ne 0) {
    Say "Docker 未运行，尝试启动 Docker Desktop …"
    $candidates = @(
        (Join-Path $env:LOCALAPPDATA "Programs\DockerDesktop\Docker Desktop.exe"),
        "C:\Program Files\Docker\Docker\Docker Desktop.exe"
    )
    $dd = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $dd) {
        Fail "找不到 Docker Desktop。请安装：https://www.docker.com/products/docker-desktop/"
        exit 1
    }
    Start-Process $dd
    for ($i = 0; $i -lt 60; $i++) {
        docker ps *> $null
        if ($LASTEXITCODE -eq 0) { break }
        Start-Sleep 3
    }
    docker ps *> $null
    if ($LASTEXITCODE -ne 0) {
        Fail "Docker 仍未就绪，请手动启动 Docker Desktop 后重跑本脚本"
        exit 1
    }
}
Ok "Docker 就绪"

# ---------- 1) .env（LLM 密钥，首次交互配置；已 gitignore） ----------
if (-not (Test-Path ".env")) {
    Say "首次运行：请配置 LLM 接入（OpenAI 兼容端点）"
    $llmBase  = Read-Host "  LLM_BASE_URL (如 https://api.deepseek.com/v1)"
    $llmKey   = Read-Host "  LLM_API_KEY"
    $llmModel = Read-Host "  LLM_MODEL (如 deepseek-chat)"
    $bytes = [byte[]]::new(32)
    [System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    $jwt = ([Convert]::ToBase64String($bytes)) -replace '[^A-Za-z0-9]', ''
    $content = "LLM_BASE_URL=$llmBase`nLLM_API_KEY=$llmKey`nLLM_MODEL=$llmModel`nJWT_SECRET=$jwt`n"
    # 关键：无 BOM 的 UTF-8（带 BOM 会污染 .env 第一个键）
    [IO.File]::WriteAllText((Join-Path $PWD ".env"), $content, (New-Object System.Text.UTF8Encoding($false)))
    Ok ".env 已生成（密钥不进 git）"
} else {
    Ok ".env 已存在，跳过配置"
}

# ---------- 2) 基础镜像（本地已有→跳过；否则 DaoCloud 镜像源→直连回退） ----------
function Pull-One($mirrorPath, $targetName) {
    docker image inspect $targetName *> $null
    if ($LASTEXITCODE -eq 0) { Ok "$targetName（本地已有）"; return }

    docker pull "docker.m.daocloud.io/$mirrorPath" *> $null
    if ($LASTEXITCODE -eq 0) {
        docker tag "docker.m.daocloud.io/$mirrorPath" $targetName *> $null
        Ok "$targetName（镜像源拉取）"
        return
    }
    docker pull $targetName *> $null
    if ($LASTEXITCODE -eq 0) { Ok "$targetName（直连拉取）" }
    else { Fail "$targetName 拉取失败——检查网络或配置 Docker 代理后重跑" }
}

Say "检查基础镜像（首次较慢，约 1~2GB）"
Pull-One "library/mysql:8"                       "mysql:8"
Pull-One "apache/rocketmq:5.3.1"                 "apache/rocketmq:5.3.1"
Pull-One "library/elasticsearch:8.11.3"          "docker.elastic.co/elasticsearch/elasticsearch:8.11.3"
Pull-One "library/node:20-alpine"                "node:20-alpine"
Pull-One "library/maven:3.9-eclipse-temurin-21"  "maven:3.9-eclipse-temurin-21"
Pull-One "library/eclipse-temurin:21-jre"        "eclipse-temurin:21-jre"

# ---------- 3) 构建 + 启动 ----------
Say "构建应用镜像并启动全套服务（首次构建约 5~10 分钟）"
docker compose up --build -d

# ---------- 4) 等待就绪并打印入口 ----------
# 注意：不用 Invoke-WebRequest——它走系统代理（开了 VPN 时会把 localhost 探测也拦掉）
# 用 curl.exe（Windows 10+ 自带，不碰 PS 代理），缺失时退化为纯 TCP 端口探测
$hasCurl = $null -ne (Get-Command curl.exe -ErrorAction SilentlyContinue)
function Test-App {
    if ($hasCurl) {
        $out = & curl.exe -s --max-time 2 "http://localhost:8080/api/ping" 2>$null
        if ($LASTEXITCODE -eq 0 -and "$out" -match '"code"\s*:\s*0') { return $true }
    }
    try {
        $client = New-Object Net.Sockets.TcpClient
        $ok = $client.ConnectAsync('127.0.0.1', 8080).Wait(1000)
        $client.Close()
        return $ok
    } catch { return $false }
}

Say "等待应用就绪 …"
$ready = $false
for ($i = 0; $i -lt 60; $i++) {
    if (Test-App) { $ready = $true; break }
    Start-Sleep 3
}

Write-Host ""
if ($ready) {
    Say "================ 启动完成 ================"
    Write-Host "  管理台:   http://localhost:8080"
    Write-Host "  登录账号: admin / admin123"
    Write-Host "  其他角色: reviewer/review123 · contributor/contrib123 · reader/read123"
    Write-Host "  数据:     知识库在 .\data\wiki（容器挂载，重建不丢）"
    Write-Host "  停止:     docker compose down"
    Write-Host "=========================================="
    Start-Process "http://localhost:8080"
} else {
    Fail "应用尚未就绪。查看日志：docker compose logs app"
}
