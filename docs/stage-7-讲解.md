# stage-7 讲解：鉴权 + 审核流 + Vue3 管理台（演示动线成型）

> 交付后 WikiForge 有了"脸面"：上传/看 trace/审 diff/发布/逛图谱全在浏览器里完成。
> 这也是项目演示的主舞台——10 分钟动线就走它。

---

## 1. 交付清单

```text
wikiforge-admin\security\          ★ JWT + RBAC（工程化储备模块，如实标注）
├── JwtService.java                签发/校验（HMAC-SHA256，密钥走 JWT_SECRET）
├── JwtAuthFilter.java             每请求解析 Bearer → 装配认证
├── SecurityConfig.java            鉴权规则（角色分级）+ 演示用户（内存版）
└── AuthController.java            POST /api/auth/login · GET /me

数据侧补给前端的三件：
├── GET /api/ingest（任务列表）    /api/graph（图谱 nodes+edges）
└── traceText（trace 的文本视图，随计划持久化——前端时间线直接渲染）

wikiforge-web\                     ★ Vue3 + Vite + Element Plus + ECharts
├── src\views\  Login / Ingest / Tasks / Pages / Graph
├── 构建产物直出到 admin 的 static/（jar 自带管理台，无独立部署）
└── api.js（自动带 JWT、401 踢回登录）
```

---

## 2. 知识本体：三个设计点

### 2.1 鉴权链路（JWT 无状态）

```text
登录（账密）→ 服务端校验 → 签发 JWT（含 roles）→ 客户端存 localStorage
之后每个请求带 Authorization: Bearer <token>
→ JwtAuthFilter 解析 → 装配角色 → 鉴权规则放行/401
```

**无状态**：服务端不存 session——令牌自带身份，水平扩展不需要会话粘滞。代价是令牌不可主动作废（靠短 TTL 缓解，12h）。

### 2.2 RBAC 角色分级（能力储备，如实定位）

`READER(读) < CONTRIBUTOR(喂料/提问) < REVIEWER(审核发布) < ADMIN(演练)`——
单人项目用内存用户（4 个演示账号）；**多用户时换 DB 实现，规则与接口不变**。前端按钮也按角色显隐（`canReview()`）——前后端同一套规则。

### 2.3 审核流 = 暂存计划 + 角色闸门

阶段 4 埋的"暂存→确认"两阶段提交，在这里长出了**角色**：PLANNED 状态的任务在"编译任务"页开抽屉看 diff/trace，点「✓ 确认发布」（REVIEWER+）→ 落库 + 事件 + 图谱更新。「✗ 驳回」零副作用。

---

## 3. 怎么读代码（建议顺序）

1. `SecurityConfig.securityFilterChain`（鉴权规则清单 = 权限模型全貌）
2. `JwtService` + `JwtAuthFilter`（令牌的一生）
3. `wikiforge-web/src/api.js` + `Tasks.vue`（前端怎么消费 diff/trace）
4. `Graph.vue`（ECharts 力导向图 30 行搞定）

---

## 4. 名词表

| 名词 | 大白话 |
|---|---|
| JWT | 自包含的身份令牌：签名防篡改、过期自动失效、服务端不用存 |
| 无状态认证 | 服务端不记登录态——身份信息全在令牌里 |
| RBAC | 按角色分配权限（读/写/审/管） |
| BCrypt | 单向加密口令（存哈希不存明文） |
| 前后端分离 | 前端 SPA 独立构建，产物丢进后端静态目录一起打包（部署=一个 jar） |
| 力导向图 | 图谱布局算法：相连节点互相吸引、无关节点互斥，自动成型 |

---

## 5. 验证清单（浏览器演示动线）

| # | 动作 | 预期 |
|---|---|---|
| 1 | 打开 `http://localhost:8080`，admin/admin123 登录 | 进入「喂料」页 |
| 2 | 粘贴一段资料 → 提交编译 | 提示"已入队"，秒回 |
| 3 | 「编译任务」页看状态流转 | SUBMITTED→COMPILING→PLANNED，点行开抽屉 |
| 4 | 抽屉里看每页 diff + trace 时间线 | 与后端数据一致 |
| 5 | 点「✓ 确认发布」 | CONFIRMED，知识库多页、图谱多节点 |
| 6 | 「图谱」页拖拽节点 | 力导向图可交互 |
| 7 | 退出 → 用 reader/read123 登录 → 打开任务抽屉 | 确认按钮禁用（角色闸门） |
| 8 | 不登录直接 curl 受保护接口 | 401 JSON |

## 6. 自检题

1. JWT 无状态的代价是什么？（答：无法主动作废/踢人——靠短 TTL；需要强退时可加黑名单表）
2. 为什么 RBAC 标注"工程化储备"？（答：单人项目没有真实的多角色用户——技术是真的、需求是储备的，如实说明即可）
3. 前端为什么也做角色判断（canReview）？后端不是已经拦了吗？（答：后端拦=安全；前端藏=体验。两者缺一不可，但**安全只认后端**）
4. 构建产物为什么直接打进 static/？（答：单 jar 部署——演示、分发、Docker 都是一条命令；代价是前端小改动要重打包）

---

## 7. 踩坑记录

1. **AuthenticationManager 不是白送的**：Boot 3 不自动暴露该 Bean，要显式从 `AuthenticationConfiguration` 取（登录口第一坑）。
2. **npm 拉得到就不算坑**：npmmirror 一次过，24 秒出包——国内网络下记得 `--registry=https://registry.npmmirror.com`。
3. **图谱边要解析到存在的节点**：`to_title` 是字符串，画图前 join 一次页面表——悬空边直接丢弃（死链归 lint 管，图归图管）。

**用户实测抓出的三连坑（2026-11-30，个个是工程课）：**

4. **🔴 JS 大数精度陷阱**：雪花 ID（Long）进 JSON 是数字，JS Number 只有 2^53 精度——`...144002` 被显示/操作成 `...144000`，**点确认会打到不存在的任务**。修复：API 层统一把 Long 序列化成字符串（`ToStringSerializer`），前端当字符串用。教训：**分布式 ID 过了 2^53，JSON 里就必须是字符串**。
5. **前端假成功提示**：`act()` 不看响应码就显示"已确认发布"——用户点了个空还收到成功提示。修复：`r.code!==0` 一律弹错误。教训：**成功提示必须以服务端确认为准**。
6. **COMPILING 期间来源名空白**：checkpoint 的 JSON 没有 sourceName，列表读出 null。修复：身份字段以任务表为准，不以中间态 JSON 为准。教训：**展示层取值要回权威源**。
