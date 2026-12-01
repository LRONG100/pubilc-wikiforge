# stage-2 讲解：Tool 体系 + AgentLoop ★引擎核心

> 这是整个项目最核心的一份代码——后面所有功能（ingest/query/lint）都只是"换 prompt + 换工具"跑在这个 loop 上。

---

## 1. 交付清单

```text
wikiforge-agent-engine\
├── tool\
│   ├── Tool.java            ★ 工具抽象（权限/幂等/JSON Schema 三元数据）
│   ├── ToolPermission.java    READ / WRITE_NEEDS_APPROVAL
│   └── ToolRegistry.java      工具箱（注册/查名/出菜单）
├── core\
│   ├── AgentLoop.java       ★★★ while 循环本体
│   ├── AgentLoopConfig.java   三道刹车（迭代/超时/预算）
│   ├── ApprovalHandler.java   人工确认门（human-in-the-loop 接缝）
│   ├── AgentRequest.java      输入（systemPrompt + task）
│   ├── AgentResult.java       结果（结局/花销/trace/全量消息）
│   └── AgentStatus.java       六种结局
└── trace\
    ├── TraceEvent.java          结构化黑匣子事件
    ├── TraceRecorder.java       trace 落点接口（现在内存，stage-5 落库）
    ├── InMemoryTraceRecorder.java
    └── TraceFormatter.java      人类可读视图

wikiforge-admin\...\demo\
├── tools\TicketTools.java       IT 工单 mock 三工具（含写操作）
├── tools\JsonArgs.java          不可信参数的解析/校验
└── AgentDemoController.java     POST /api/demo/agent 演示入口

测试 11 枚：AgentLoopTest ×9（行为契约）+ ToolRegistryTest ×2
```

**端到端跑通的样子**（真实 KEY，验收剧本"查 1024 超时就升级"）：

```text
status=COMPLETED  iterations=3
trace: query_ticket(success) → create_ticket(success)
升级工单 1026 已创建；token 账单 prompt=2166 completion=862 total=3028
```

---

## 2. AgentLoop 全流程（本阶段的知识本体）

```text
messages = [system(Skill 的岗位说明书), user(任务)]
for iter in 1..maxIterations:
    ├─ 刹车① 超时？→ TIMEOUT
    ├─ 刹车② token 超预算？→ BUDGET_EXCEEDED
    ├─ ① 模型决策：llm.chat(messages, 工具菜单)
    │     失败 → FAILED（带原因，不抛异常出去）
    ├─ ② 解析 finish_reason：
    │     tool_calls → 有 toolCalls 就干活（防御：以 tool_calls 为准）
    │     stop      → COMPLETED，返回 content
    │     length    → TRUNCATED（内容可能不完整，要能分辨）
    │     content_filter → FAILED
    └─ ③④ 执行工具 + 回填：
          每个 toolCall → 查注册表 → 权限门 → 执行
          ├─ 未知工具   → 回填 {"error":"未知工具"}（不崩）
          ├─ 权限拒绝   → 回填"需要人工确认"（根本不执行）+ TOOL_DENIED
          ├─ 执行成功   → 回填结果 + TOOL_EXEC(success)
          └─ 执行炸了   → 回填错误（模型自己决定换参数还是如实说）+ TOOL_EXEC(fail)
循环走完 → MAX_ITERATIONS
```

### 三个可靠性设计（核心就这三点）

1. **三道刹车**：迭代上限（默认 8，防"工具循环"烧钱）、墙钟超时（防挂死）、token 预算（防成本失控）。**宁可停下报错，不让循环失控**——失控的 Agent 是烧钱机器。
2. **权限门在引擎不在工具**：mini-agent 让工具自己返回"待人工确认"，模型可以无视继续跑；这里 `WRITE_NEEDS_APPROVAL` 的工具**在引擎层被拦截**，不通过审批根本不执行。安全边界必须是强制的，不能靠自觉。`ApprovalHandler` 是接缝——stage-7 接审核 UI，浏览器点"同意"才返回 true。
3. **工具错误不炸循环**：模型给的参数可能坏 JSON、工具内部可能炸——统统回填成错误结果给模型看。模型能看到失败就能改口重试或如实告知用户。**循环的韧性来自"错误也是信息"**。

---

## 3. 与 mini-agent 的对照

| | mini-agent（教具） | wikiforge（生产） |
|---|---|---|
| 返回值 | `String`（最后说的话） | `AgentResult`（结局/花销/trace/全量消息） |
| 过程可见性 | System.out.printf | **结构化 trace**（可落库/可画时间线） |
| 写操作安全 | 工具自觉返回"待确认" | **引擎强制权限门** + ApprovalHandler |
| 终止条件 | maxSteps 一刀切 | 六种结局：COMPLETED/TRUNCATED/MAX_ITERATIONS/TIMEOUT/BUDGET_EXCEEDED/FAILED |
| 终止判断 | `toolCalls == null` | finish_reason 四态 + tool_calls 双重判断（防供应商不规范） |
| 成本 | 打印累计 | 预算刹车 + 结果携带 Usage（可累加可记账） |
| 工具元数据 | 只有 spec | + 权限级 + **幂等声明**（stage-5 重试策略的依据） |
| prompt | 硬编码在 loop 里 | `AgentRequest` 传入——**引擎不认识业务** |
| 工具报错 | 兜住但打印 | 兜住 + 回填模型 + trace 记录（错误也是信息） |

---

## 4. 关键设计决策

1. **为什么 systemPrompt 在组装层不在引擎里？** 这是"一套 loop + 多种运行时"的关键：任务型 A（运维小助）和编译型 B（wiki 维护员）用**同一个 AgentLoop**，只换 prompt 和工具。引擎里出现任何业务词都是架构腐化。
2. **为什么 AgentResult 保留全量 messages？** ① 排查时看完整对话比看摘要快十倍；② stage-5 的断点续跑就从这份快照续。代价只是内存，值。
3. **trace 为什么是结构化事件不是日志文本？** 文本只能看，事件能落库、能过滤、能画时间线（stage-7 的 trace 页面直接消费它）。TraceFormatter 只是"视图"。
4. **Tool.execute 为什么收 JSON 字符串而不是解析好的对象？** 协议就是给 JSON 字符串；解析失败抛异常 → 走"错误回填"路径让模型重试。诚实面对协议，不假装参数是类型安全的。
5. **幂等声明（idempotent）现在没用上？** 是提前铺的：`create_ticket` 声明 `false`，stage-5 的重试策略看到 false 就绝不自动重发——**元数据先声明，机制后跟进**。

---

## 5. 怎么读代码（建议顺序）

1. `AgentLoop.java` 逐行精读（对照第 2 节的流程图，30 分钟值得花）→ 2. `Tool.java` + `ToolRegistry.java` → 3. `ApprovalHandler.java`（注意两个内置实现）→ 4. `AgentResult/AgentStatus/AgentLoopConfig` → 5. `TraceEvent` + `TraceFormatter` → 6. **`AgentLoopTest`**（9 个场景 = 引擎行为说明书，边读边跑）→ 7. `AgentDemoController`（怎么组装成应用）

---

## 6. 名词表

| 名词 | 大白话 |
|---|---|
| human-in-the-loop | 人在回路：关键动作（写操作）先给人看、人点头再执行 |
| 安全边界 | 不可绕过的约束——放在引擎里强制执行，而不是靠调用方自觉 |
| 幂等 | 同一操作执行 N 次 = 执行 1 次；决定"失败能不能自动重试" |
| 黑匣子 / trace | 每一步决策/工具/入出参/耗时/token 的完整记录 |
| 依赖倒置 | 引擎依赖 TraceRecorder 接口，不关心谁实现（内存/落库随便换） |
| 行为契约测试 | 用假 LLM 脚本化 9 种输入，钉死循环每条路径的预期行为 |

---

## 7. 验证清单

| # | 动作 | 预期 | 通过标准 |
|---|---|---|---|
| 1 | `mvn test` | 25 个测试全绿（含引擎行为 9 场景） | ✅ BUILD SUCCESS |
| 2 | 起服务：`java -jar wikiforge-admin/target/wikiforge-admin-0.1.0-SNAPSHOT.jar` | 启动成功 | ✅ |
| 3 | **用 UTF-8 文件发请求**（见下方 PowerShell）跑"查 1024 超时就升级" | status=COMPLETED，trace 里 query_ticket → create_ticket 两次 success，1026 出现 | ✅ 两连工具调用 |
| 4 | 同一接口发 `{"task":"给 A 设备创建一张 P1 故障工单","denyWrites":true}` | trace 出现 TOOL_DENIED，回答如实告知"需人工确认" | ✅ 权限门生效 |
| 5 | 阅读响应 JSON 里的 `trace` 数组 + `totalUsage` | 每步有事件、token 有账单 | ✅ 黑匣子完整 |

PowerShell（第 3 步，**注意 Windows 终端直接传中文会变 GBK 编码，服务器会拒收**——这就是为什么用文件）：

```powershell
# 请求体存成 UTF-8 文件（记事本另存为时选 UTF-8），再：
curl -X POST http://localhost:8080/api/demo/agent `
  -H "Content-Type: application/json; charset=utf-8" `
  --data-binary @target\demo-req.json
```

## 8. 自检题

1. 工具执行抛异常时，为什么把错误回填给模型而不是直接结束任务？（答：模型能看到失败就能换参数重试或如实告知；"错误也是信息"让循环有韧性。直接结束反而拿不到模型的补救方案）
2. 权限门为什么必须在引擎层？mini-agent 的做法有什么漏洞？（答：mini-agent 靠工具自觉返回"待确认"，模型可以无视；引擎强制拦截 = 边界不可绕过——安全设计的第一原则）
3. 三道刹车各防什么事故？（答：迭代上限防工具循环烧钱；超时防挂死；token 预算防成本失控。共同哲学：宁可停下报错，不让循环失控）
4. 判断"该继续干活还是收工"时，为什么不能只看 tool_calls 是否为空？（答：供应商的 finish_reason 可能不规范；以 tool_calls 存在性为主、finish_reason 做终止分类，双保险）
5. AgentResult 为什么保留全量 messages？（答：排查 + stage-5 断点续跑的地基）

---

## 9. 踩坑记录

**① 括号错位编译报错**（2026-11-27）：`new TraceEvent(...)` 参数里套三元表达式时提前关了括号，编译器报"需要 ';'"。教训：表达式里嵌套构造器调用，先写括号结构再填内容。

**② Windows 终端 curl 中文 → GBK → 服务器 500**（2026-11-27）
- 现象：POST 中文任务直接 500，日志 `Invalid UTF-8 start byte 0xb2`。
- 原因：Git Bash 把命令里的中文按 GBK 编码发出去，Jackson 拒收非法 UTF-8——**服务器拒得对**。
- 解法：请求体写进 UTF-8 文件，`--data-binary @file` 发送。
- 加固：顺手把 `HttpMessageNotReadableException` 从 500 降级为 400"请求参数不合法"——请求体解析失败是调用方的错，不该报系统故障。

**③ 序列化小知识**：`ChatResponse.Usage` 上的 `@JsonProperty("prompt_tokens")` 对序列化同样生效——响应 JSON 里 usage 字段是 snake_case。注解管双向翻译。

**④ 响应中文乱码（PowerShell 显示层）**（2026-11-27）
- 现象：接口返回的中文显示成 `åçº§å·¥å…`，但英文/数字全正常。
- 原因：服务器发 UTF-8 但响应头没声明字符集，Windows PowerShell 5.1 的 Invoke-RestMethod 默认按 Latin-1 解码——**数据没坏，是最后一公里翻译错了**（铁证：只有中文乱）。
- 解法：`application.yml` 加 `server.servlet.encoding.force-response: true` 让响应头声明 `charset=UTF-8`；应急可用 `curl.exe -o resp.json` 落盘后用 IDEA 打开（不经转码）。
- 教训：API 的字符集要在**响应头**里说清楚，不能默认"全世界都是 UTF-8"。
