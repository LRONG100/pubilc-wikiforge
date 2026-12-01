# stage-1 讲解：LLM 客户端与协议数据结构

> 验证清单在文末。这一阶段的产出是**整个项目的地基**——后面 AgentLoop、trace、成本记账全踩在这五个数据结构和一个客户端上。

---

## 1. 交付清单

```text
wikiforge-agent-engine\src\main\java\com\wikiforge\engine\llm\
├── Message.java          ★ 聊天消息（请求/响应共用，record）
├── ToolCall.java         ★ 模型的"点菜单"（工具调用请求）
├── ToolSpec.java         ★ 给模型的"菜单"（工具说明书 + JSON Schema）
├── ChatRequest.java        /chat/completions 请求体
├── ChatResponse.java     ★ 响应体（finish_reason + usage 都在这）
├── LlmClient.java          客户端接口（引擎只依赖它）
├── LlmException.java       LLM 专属异常（可读文案）
├── LlmProperties.java      配置绑定（llm.* → record）
├── OpenAiCompatClient.java 裸 WebClient 实现（错误翻译是亮点）
└── LlmClientConfig.java    Spring 装配入口

测试 3 枚：
├── MessageJsonTest           JSON 契约测试（snake_case 之坑）
├── OpenAiCompatClientTest    MockWebServer 假服务器 × 6 用例
└── OpenAiCompatClientRealTest 真实 KEY 集成（无 KEY 自动跳过）
```

**跑通的样子**（真实 KEY 的输出，你自己跑也是这个格式）：

```text
[模型] mimo-v2.6-pro
[回复] 我是MiMo，小米公司基于自研大模型开发的AI助手，致力于为用户提供智能、贴心、实用的对话服务。
[结束原因] stop
[token 用量] prompt=20 completion=43 total=63
```

---

## 2. 协议速成（这一节是本阶段的"知识本体"）

OpenAI 兼容协议（/chat/completions）就三个核心概念：

### 2.1 messages：聊天记录全量重发

模型**没有记忆**，每轮都要把完整聊天记录再发一遍。四种角色：

| role | 谁写的 | 干什么 | 关键字段 |
|---|---|---|---|
| `system` | 你（Skill） | 岗位说明书 | content |
| `user` | 用户 | 输入 | content |
| `assistant` | 模型 | 回复；要么 content，要么 tool_calls | content / tool_calls |
| `tool` | 你的程序 | 工具执行结果回填 | tool_call_id + content |

### 2.2 tool_calls：模型"点菜"，你"做菜"

模型不会执行任何东西——它只会输出"我想调 get_time 工具，参数是 {...}"。`finish_reason` 告诉你它想干嘛：

| finish_reason | 含义 | 循环该干什么 |
|---|---|---|
| `stop` | 说完了 | 收工，把 content 给用户 |
| `tool_calls` | 要调工具 | 执行工具 → 结果回填成 `tool` 消息 → 再问模型 |
| `length` | 被 token 上限截断 | 告警，答案可能不完整 |
| `content_filter` | 被内容审查拦截 | 告警 |

**这就是 stage-2 AgentLoop 的判断依据**——循环里那个 while 就是盯 `finish_reason` 的。注意 `tool_call_id`：模型点的每道菜有取餐号，回填结果时必须报号，串号模型就懵了。

### 2.3 usage：成本记账的原料

`{prompt_tokens, completion_tokens, total_tokens}`——**从 stage-1 就开始累积**，到 stage-8 汇成成本看板。个别供应商不返回 usage，所以有 `usageOrZero()` 兜底，记账链路不许因 null 断。

---

## 3. 与 mini-agent 的对照（你手写过的那版升级了什么）

| 类 | mini-agent（教具） | wikiforge（生产） | 为什么升级 |
|---|---|---|---|
| Message / ToolCall / ToolSpec / ChatResponse | POJO + public 字段 | **record** | 不可变、值语义、免样板；紧凑构造器统一校验 role |
| 工厂方法 | `assistant(content, toolCalls)` 一锅炖 | `assistant()` / `assistantToolCalls()` 分开 | 两种意图强制分开，少一半 null 组合 |
| LlmClient 签名 | `throws Exception` | 不受检 `LlmException` | 调用方不被异常签名绑架；文案面向人 |
| HTTP | JDK HttpClient | **WebClient** | 测试可用 MockWebServer 全链路验证；后续 SSE 流式现成 |
| 错误处理 | `RuntimeException(原始 body)` | 按状态码翻译：401→"查 KEY"、404→"查 base-url"…并附服务端原文 | 排查时间从半小时到十秒 |
| Usage | prompt/completion 两个字段 | + `total_tokens` + `plus()` 累加 + `usageOrZero()` | 记账要总数、要能累加 |
| 配置 | 构造函数塞三个字符串 | `LlmProperties` record + `@ConfigurationProperties` | yml/环境变量统一收口 |
| 校验时机 | 构造即用，null 直接 NPE | **chat() 使用时**才校验 | 没有 KEY 的机器照样起服务、跑别的测试 |
| 测试 | 无 | JSON 契约测试 + 假服务器 ×6 + 真实 KEY 集成 | 协议是命根子，改坏立刻红 |

---

## 4. 关键设计决策（可直接复述）

1. **为什么请求/响应共用一个 Message？** 协议就是这么定义的——assistant 消息发回去是请求，解析回来是响应。拆两个类反而要维护映射。
2. **为什么 JSON 契约测试单独立一个类？** `toolCalls`（Java）↔ `tool_calls`（JSON）的翻译靠 `@JsonProperty`，这是全项目最容易被"顺手改名"破坏的地方。契约测试 = 编译器管不到的部分由测试管。
3. **为什么用 MockWebServer 而不是纯 mock？** 它是**录制回放式假服务器**：请求走真实 HTTP 栈，能断言"发出去的 URL / 请求头 / 请求体长什么样"，但不出网、不花钱。纯 mock（如 ExchangeFunction）断言不了序列化结果——我们就是被这个坑过（见踩坑记录）。
4. **为什么 LlmException 不复用 BizException？** LLM 挂了是系统问题不是业务问题，将来重试/熔断/告警策略不同（stage-5）。
5. **为什么把 base-url 的结尾 `/` 去掉？** `baseUrl + "/chat/completions"` 是裸拼接，供应商给的 base-url 常带尾斜杠，不去掉就变 `//chat/completions`——404 玄学来源。

---

## 5. 怎么读代码（建议顺序）

1. `Message.java`（对照 2.1 的表）→ 2. `ToolCall.java` + `ToolSpec.java`（对照 2.2）→ 3. `ChatResponse.java`（对照 2.2/2.3，重点 finishReason/usageOrZero）
4. `LlmClient.java` + `LlmException.java`（接口边界）
5. `OpenAiCompatClient.java`（通读，重点 `toLlmException` 的 switch）
6. 测试三枚：`MessageJsonTest`（契约）→ `OpenAiCompatClientTest`（假服务器怎么用）→ `OpenAiCompatClientRealTest`（真实链路）

---

## 6. 名词表

| 名词 | 大白话 |
|---|---|
| OpenAI 兼容 | OpenAI 定的 HTTP 接口格式成了事实标准，第三方大多照抄 |
| token | 模型计费单位，≈0.5~1 个汉字；输入输出都收费 |
| record | JDK 16+ 纯数据类：自动构造器/equals/toString，不可变 |
| @JsonProperty | Jackson 的字段改名注解：Java 侧 camelCase ↔ JSON 侧 snake_case |
| @ConfigurationProperties | 把 yml 里的配置段绑定成 Java 对象 |
| WebClient | Spring 的响应式 HTTP 客户端（本阶段只用同步 block） |
| MockWebServer | 测试用的假 HTTP 服务器：预设响应、录制请求 |
| 契约测试 | 验证"和外部系统的数据格式约定"的测试 |
| @EnabledIfEnvironmentVariable | 环境变量没设就跳过整个测试类 |

---

## 7. 验证清单

| # | 命令 / 动作 | 预期 | 通过标准 |
|---|---|---|---|
| 1 | `mvn test`（wikiforge/ 目录） | 14 个测试全绿（common 3 + engine 10 + admin 1） | ✅ BUILD SUCCESS |
| 2 | 确认三个环境变量已设（`echo $env:LLM_API_KEY` 等，PowerShell） | 非空 | ✅ 三项齐 |
| 3 | 看 `OpenAiCompatClientRealTest` 的输出（mvn 控制台或 target/surefire-reports/*.xml） | 打印 [模型]/[回复]/[结束原因]/[token 用量] | ✅ usage 数字 > 0 |
| 4 | 故意把 LLM_API_KEY 改错一位，重跑测试 | 失败信息含 `LLM_API_KEY` 和服务端原文 | ✅ 错误可读 |
| 5 | （可选）断网跑 `mvn test` | 假服务器测试仍全绿，只有真实测试失败 | ✅ 单测不依赖外网 |

## 8. 自检题

1. `finish_reason` 有哪四种取值？AgentLoop 的 while 循环主要盯哪个？（答：见 2.2 表；盯 `tool_calls`——有它就继续循环）
2. 为什么 `tool_call_id` 必须原样带回？（答：模型可能一次点好几道菜，回填结果靠取餐号对号入座，串号/丢号模型就无法继续）
3. `OpenAiCompatClient` 为什么不在构造时校验配置？（答：没有 KEY 的机器（如 CI）也要能起应用、跑非 LLM 测试；错误延迟到使用时抛，信息更准）
4. 契约测试防的是什么事故？（答：有人把字段改名/改注解导致序列化悄悄变样——编译不报错、单测不报错，直到真实调用全线 400）
5. usage 为什么要 `usageOrZero()` 兜底？（答：供应商可以不返回 usage；成本链路要求永远有数可加）

---

## 9. 踩坑记录

**① 手写测试 JSON 少了闭括号，连坑两轮**（2026-11-27）
- 现象：先是 `Unexpected close marker ']'`，补了一个 `}` 后变成 `finish_reason 被当成 Choice`。
- 原因：手写嵌套 JSON（tool_calls 三层嵌套 + 转义引号）时括号计数错了——一个多余的 `}` 把 choices 元素提前关掉，后面的字段"掉"到数组层。
- 教训：**测试夹具的 JSON 也要能被校验**——写完先丢进 JSON 验证器（或让模型/工具检查），别让"测试数据本身的 bug"伪装成"被测代码的 bug"。
