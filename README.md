# WikiForge（知识锻造）

**基于 LLM 知识编译的个人知识库平台**——区别于 RAG 的"每次重新检索"，把持续产生的资料**增量编译**成结构化、互链、可审计、持续演化的知识库：知识只编译一次、一直保持最新。

> 个人项目 · 自用为主 · 持续使用中。自己就是第一个真实用户：学习资料从这里进，问题从这里答。

## 它解决什么

| RAG 的老问题 | WikiForge 的答案 |
|---|---|
| 每次提问重新检索拼答案，问完即忘 | **写时编译**：综论早已沉淀在页面里，查询便宜且稳定 |
| 跨文档综合每次重做 | 综论页持续复利——资料越多，答案越好 |
| 结论互相矛盾没法发现 | **矛盾显式标注**（"已被 XX 推翻"），知识演化全程可考 |
| 答案黑盒不可追溯 | **引用 = 答案 ∩ 真实读过的页面**，可机械校验（lint 进 CI） |

## 架构

```text
Vue3 管理台（喂料/审核/知识库/图谱）
        │  REST + JWT(RBAC)
┌───────▼─────────────────────────────────────────────────┐
│ wikiforge-admin  统一 API（鉴权/审核流/评测/看板）          │
├──────────────┬──────────────┬─────────────┬──────────────┤
│ ingest 编译   │ query 问答   │ lint 体检   │ mcp 对外工具  │
│ 两步CoT/暂存  │ 引用式回答   │ 死链/孤儿    │ wiki_search  │
│ checkpoint    │ 答案回写     │ 矛盾/过期    │ get_page     │
├──────────────┴──────────────┴─────────────┴──────────────┤
│ agent-engine ★ 自研 Agent 引擎（AgentLoop/Tool/trace/记账）│   ← 一套 loop，三种运行时
├──────────────────────────────────────────────────────────┤
│ kernel 知识内核（页面/版本/diff 回滚/双链图）               │
├──────────┬──────────┬─────────────────┬──────────────────┤
│ MySQL 8  │ RocketMQ │ Elasticsearch 8 │ Markdown 真相源   │
│ 版本镜像 │ 队列/事件 │ 检索(LIKE 降级) │ git 可回溯        │
└──────────┴──────────┴─────────────────┴──────────────────┘
```

**设计精华**：编译/问答/体检三种工作负载跑在**同一个手写 AgentLoop** 上（换工具和 Skill 即换运行时）；编译产物走"暂存→人审→发布"两阶段；写操作全部幂等 + 可回滚。

## 快速开始

```bash
# 一键启动（推荐）：自动检查 Docker → 首次配置 LLM 密钥 → 拉齐镜像（国内源优先）→ 构建启动
bash start.sh
# 打开 http://localhost:8080  admin/admin123
```

Windows PowerShell 用户等价命令：

```powershell
powershell -ExecutionPolicy Bypass -File start.ps1
```

脚本解决了换电脑的三个障碍：Docker 未启动、`.env` 密钥配置、国内拉镜像（DaoCloud 镜像源优先 + 直连回退）。
手动等价操作：复制 `.env.example` 为 `.env` 填 LLM 三项 → `docker compose up --build -d`。

本地开发：`mvn verify` 跑测试（真中间件集成测试走 Testcontainers）；前端 `cd wikiforge-web && npm run build`。

## 十分钟演示动线

1. **喂料**：上传一篇资料（md/txt/pdf/docx/截图）→ 秒回入队，编译进度实时可见（checkpoint）
2. **审核**：任务抽屉看每页 diff + Agent trace 时间线 →「✓ 确认发布」
3. **图谱**：点节点看内容、顺着双链漫游
4. **问答**：`POST /api/query` 提问 → 回答每条结论带 `[[引用]]`（只认读过的页面）→ 好答案沉淀回写
5. **体检**：`POST /api/lint/run` → 死链/孤儿页/index 遗漏一网打尽（还能抓出真实语料里的问题）
6. **评测**：`POST /api/eval/run` → golden-set 跑分出报告（20 个真实追问）

## 真实数字（golden-set 评测）

> 评测集 = 开发过程中**真的问过的 20 个问题**；打分靠机械标准（关键词覆盖/引用有效/状态），不请"感觉评委"。

| 指标 | 数值 |
|---|---|
| 题目数 | 20（真实追问） |
| 引用有效率 | 见 `data/eval/report-*.md`（每次跑分生成） |
| 单问平均成本 | ~3 万 tokens（含多轮工具调用） |

## 技术栈

Java 21 · Spring Boot 3 · 自研 Agent 引擎（不依赖 LangChain 框架）· MyBatis-Plus · MySQL 8 · RocketMQ（任务/死信/事件）· Elasticsearch 8 · Vue3 + Vite + Element Plus + ECharts · JWT/RBAC · Testcontainers · Docker Compose

