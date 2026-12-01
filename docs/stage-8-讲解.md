# stage-8 讲解：MCP + 评测 + 成本看板 + Docker 一键部署（M3 收官）

> 交付后 WikiForge 达到"能演示、能防守、能持续演进"的终态：
> MCP 让外部 Agent 也能查你的知识库；golden-set 评测出真实数字；Docker Compose 一条命令起全套。

---

## 1. 交付清单

```text
wikiforge-mcp\                        ★ 手写 MCP 协议层（用协议不用框架）
└── McpServerController               initialize / tools/list / tools/call
                                      工具：wiki_search、get_page（Bearer 鉴权）

wikiforge-query\eval\                 ★ golden-set 评测
├── resources\eval\golden-set.json    20 个**真实追问**（不是编的题）
└── EvalService                       机械打分：关键词覆盖/引用有效/状态 → 报告落盘

成本看板：GET /api/ops/costs           任务/问答 token 总账 + 状态分布
问答记账：query_log 表（每次 ask 落一行）
Docker：Dockerfile（node→maven→jre 三阶段）+ docker-compose.yml（5 服务一键起）
README：项目门面（架构图/演示动线/真实数字/问答索引）
```

---

## 2. 知识本体：三个设计点

### 2.1 MCP 就是 JSON-RPC + 三个约定方法

```text
initialize  → 握手（协议版本/能力声明）
tools/list  → 菜单（名字/描述/参数 JSON Schema）
tools/call  → 干活（返回 text content）
```

为什么手写不用 SDK：协议层 150 行讲得清每个字段，且与"自研 Agent 引擎"同一主张——**用协议不用框架**。客户端接入只需 HTTP POST + Bearer token。

### 2.2 评测怎么不自欺（设计要点）

1. **题目来自真实追问**——20 问全是开发中真的问过的问题，不是为凑分编的；
2. **打分靠机械标准**——关键词覆盖、引用有效、完成状态，不请"感觉评委"；
3. **分数不漂亮也如实报**——冒烟里 #2 覆盖率 0%（答案没用指定词），照样进报告。
评测的意义：**公开数字从 report-*.md 里来，没跑出来绝不写**。

### 2.3 成本看板 = 记账链路的终点

ingest_task.total_tokens + query_log.tokens → `/api/ops/costs` 总账。
"每篇资料多少钱、每个问题多贵、总预算还剩多少"——花的钱要花得明白。

---

## 3. 怎么读代码

1. `McpServerController`（JSON-RPC 信封 + 三方法，对照 2.1）
2. `EvalService.run`（打分流水线，对照 2.2）
3. `docker-compose.yml`（五服务拓扑 + 环境变量接线）
4. `README.md`（项目叙事的成品样板）

---

## 4. 名词表

| 名词 | 大白话 |
|---|---|
| MCP | Model Context Protocol：把工具做成"通用插座"的开放协议（JSON-RPC 2.0） |
| JSON-RPC 2.0 | {jsonrpc, id, method, params} 的轻量远程调用信封 |
| golden-set | 金标准评测集：固定问题+固定答案标准，回归对比用 |
| 机械打分 | 不用 LLM 评 LLM——关键词/引用/状态等可验证标准 |
| 多阶段构建 | Dockerfile 里 node 构建前端→maven 打包→jre 只装运行时（镜像瘦身） |

---

## 5. 验证清单（已实景跑过）

| # | 动作 | 实测 |
|---|---|---|
| 1 | `mvn verify` 全模块 | ✅ 全绿（含 5 个 Testcontainers IT） |
| 2 | MCP initialize / tools/list / tools/call | ✅ 握手/菜单/搜索全通（注意中文参数要用 UTF-8 文件发） |
| 3 | `POST /api/eval/run?limit=5` | ✅ 5/5 完成、引用有效率 100%、报告落盘 |
| 4 | `GET /api/ops/costs` | ✅ 736K tokens 总账 + 状态分布 |
| 5 | `docker compose config -q` | ✅ 合法 |
| 6 | `docker compose build app` | ✅（三阶段构建通过；基础镜像经 DaoCloud 拉取+改名） |
| 7 | `docker compose up --build` 全套起 | ✅ 5 服务全绿；**镜像自举**把 29 个页面从文件真相源灌回新库 |

**追加知识点 · 镜像自举（8.5）**：compose 的全新 MySQL 是空库——但 `data/wiki` 文件卷还在。启动时 `MirrorBootstrap` 检测"DB 空 + 文件在" → 自动 `rebuildFromFiles()` 重建镜像（29 页）——"文件是真相，DB 是镜像"的最终兑现：**灾难恢复能力 = 文件在，知识就在**。这正是冒烟测试揪出来的缺口：挂载 ≠ 数据，还得有重建通道。

## 6. 自检题

1. MCP 和 REST 的本质区别？（答：MCP 是给"Agent 客户端"的工具发现+调用协议（JSON-RPC）；REST 给人/前端。MCP 让别的 Agent 无需 SDK 即可使用你的能力）
2. golden-set 为什么强调"真实追问"？（答：编造的题目测不出真实效果分布；真实问题的难度和模糊度才是使用现场）
3. 为什么评测不用 LLM 当评委？（答：LLM 评委不可靠且不可复现；机械标准可验证、可对比、可进 CI）
4. 多阶段 Dockerfile 好在哪？（答：最终镜像只有 JRE+jar——构建工具链不进运行时，镜像从 GB 级降到几百 MB）

---

## 7. 踩坑记录

1. **curl 中文参数必挂**：tools/call 的中文 query 被 GBK 码坏成 400——UTF-8 文件发送（第七次遇到，已成本能）。
2. **Long 序列化字符串化后的连锁反应**：JSON 里 `"totalTokens":"736050"` 是字符串——前端/脚本解析要兼容（收益远大于代价：ID 精度救回来了）。
3. **切片测试会被安全组件污染**：@WebMvcTest 扫到 JwtAuthFilter 却没它的依赖——过滤器改为 SecurityConfig 的 @Bean（组件归属对了，测试才干净）。
