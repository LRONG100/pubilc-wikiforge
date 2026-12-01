# stage-5 讲解：RocketMQ 异步化 + 任务状态机（M2 开场）

> 交付后 ingest 从"HTTP 干等几分钟的同步调用"变成**可靠的异步服务**：上传秒回、编译进队列、进程暴毙自动续跑、失败进死信、事件驱动解耦。
> 真实验收战报见文末——三条 MQ 链路全部实景验证通过。

---

## 1. 交付清单

```text
wikiforge-ingest\mq\                ★ RocketMQ 语义的落点
├── TopicNames.java                 三个 topic：ingest-task / ingest-dlq / page-published
├── IngestMessage / PagePublishedEvent   消息体（轻量：只带 ID）
├── IngestProducer.java             三个出口：编译任务 / 死信 / 发布事件
├── IngestCompileConsumer.java      ★★ 消费者：幂等门 + 退避重试 + 死信决策
└── PagePublishedConsumer.java      事件订阅示范（阶段 6 的 lint 挂载点）

IngestService（三段式重构）：
  ① submit     秒回：归一化→sha 去重(含未完成任务补投)→建任务→投 MQ
  ② compileTask 消费者线程：状态门(幂等) → checkpoint 断点续跑编译 → PLANNED
  ③ confirm    落库+index/log → 广播 page.published 事件

IngestTools：+ checkpoint 落盘钩子（每页写完即存档）
任务表：+ source_markdown(断点素材) / retry_count / last_error
IngestDrillController：毒消息演练入口（消防演习按钮）
docker\broker.conf：brokerIP1=127.0.0.1（容器化经典坑）
```

---

## 2. 知识本体：MQ 语义四件套（设计解说）

### 2.1 at-least-once + 消费幂等 = 消息系统的正确组合拳

RocketMQ 的投递语义是 **at-least-once**：消息**可能重复、绝不丢失**。所以"不丢"是它给的，"不重"必须自己做——`compileTask` 开头的状态门（只处理 SUBMITTED/COMPILING）保证重复投递零副作用。**标准答案**："选 at-least-once + 幂等消费，而不是追求 exactly-once——后者成本高且本质上仍是 at-least-once + 幂等。"

### 2.2 退避重试与死信

```text
消费失败 → 抛异常 = 交回 broker → 按延迟级别退避重试（10s/30s/…）
第 3 次仍失败（reconsumeTimes ≥ 2）→ 自己发进死信 topic + 任务标 DLQ → 人工处置（/retry 拉起）
毒消息（任务不存在/消息体坏）→ 直接死信，绝不无限重试
```

**死信不是垃圾场，是"需要人看一眼"的队列**——`POST /api/ingest/{id}/retry` 是人工拉起口（重新入队 + 断点续跑）。

### 2.3 checkpoint 断点续跑（长任务的命根子）

每写完一页就落盘暂存（`plan_json` = checkpoint）。进程被杀后：**消息重投 + 状态门放行 + 已暂存页注入任务提示**（"已暂存 N 页：…，不要重复已暂存的页面"）。续跑粒度是"产物级"而非"对话级"——不恢复聊天历史，但恢复已交付的工作成果。**为什么这够用**：编译的产出物是页面，不是对话；对话只是过程。

### 2.4 事件驱动解耦

confirm 成功 → 广播 `page.published` → lint/索引/通知各自订阅（阶段 6 的 lint 就挂上去）。**加消费者不动主链路**——事件总线的价值在"第九个需求来的时候不用改前八个"。

### 2.5 状态机全景

```text
SUBMITTED → COMPILING → PLANNED → CONFIRMED
                ↓                     ↘ REJECTED
              (失败重试)                 
                ↓                     
               DLQ ——/retry——→ SUBMITTED
```

---

## 3. 怎么读代码（建议顺序）

1. `TopicNames` + `IngestProducer`（消息世界的"名词与动词"）
2. **`IngestCompileConsumer` 逐行**（对照 2.2 流程：幂等/重试/死信三段决策）
3. `IngestService.submitMarkdown / compileTask`（对照 2.1/2.3：状态门 + 补投 + checkpoint）
4. `IngestTools` 的 onUpdate 钩子（checkpoint 是怎么"每页落盘"的）
5. `IngestServiceIT`（假 MQ + 假 LLM 测出幂等与续跑的契约）

---

## 4. 名词表

| 名词 | 大白话 |
|---|---|
| at-least-once | 消息至少送到一次（可能重复）——MQ 的标准承诺 |
| 消费幂等 | 同一消息吃 N 次和吃 1 次效果一样 |
| 退避重试 | 失败后等一会再试（延迟递增），别把对方打死 |
| 死信（DLQ） | 重试到顶的消息的"隔离病房"，等人处理 |
| 延迟级别 | RocketMQ 内置的重试等待档位（10s/30s/1m/…） |
| checkpoint | 长任务的进度存档点——续跑从存档开始不从头来 |
| 事件驱动 | 干完一件事广播一下，关心的人各自订阅，互不牵连 |
| topic 命名规范 | RocketMQ 只允许字母/数字/`-`/`_`/`%`——**没有英文句点**！ |

---

## 5. 验证清单（全部已实景跑过，可复跑）

| # | 动作 | 预期 | 实测 |
|---|---|---|---|
| 1 | `mvn verify` | IngestServiceIT 4 枚全绿（含 checkpoint 续跑契约） | ✅ |
| 2 | 上传资料 → GET 轮询 | 秒回 SUBMITTED → COMPILING（暂存页实时增长）→ PLANNED | ✅ 0 秒回；暂存 1→9 页可见 |
| 3 | `POST /drill/poison` | 日志"按毒消息直接死信"→"任务进死信" | ✅ |
| 4 | `POST /{id}/confirm` | CONFIRMED + `page.published` 事件**双端**日志（发布+消费） | ✅ pages=8 |
| 5 | 同文件再传 | `"reused":true` 零 LLM 成本 | ✅ |
| 6 | kill -9 编译中的应用再重启 | 消息重投 → 续跑完成 → 页面无重复无丢失 | ✅ 3 页、真实重复 0 |

## 6. 自检题

1. 为什么选 at-least-once 而不是 exactly-once？（答：exactly-once 本质=at-least-once+幂等，成本转嫁存储层；把幂等做在业务侧更简单可控）
2. 消费幂等靠什么实现？两层防线是？（答：状态门（已完成任务直接跳过）+ sha 去重（同内容不建新任务））
3. 死信消息和普通失败消息的区别？（答：普通失败=还会自动重试；死信=重试到顶/毒消息，等人工处置，有 /retry 拉起口）
4. checkpoint 为什么按"产物"存而不是按"对话历史"存？（答：编译的价值在页面产物；对话只是过程，恢复产物成本低且足够正确）
5. `page.published` 事件解决什么问题？（答：发布后各下游（lint/索引/通知）自主响应，主链路不认识它们——加需求不改主干）

---

## 7. 踩坑记录（本阶段的坑个个是工程课）

1. **RocketMQ topic 不能有英文句点**（`^[%|a-zA-Z0-9_-]+$`）：`wikiforge.ingest.task` 全程发不出去，任务却显示"提交成功"——**"提交成功"≠"入队成功"**，发送结果要有兜底（已用"补投自愈"兜住）。改名 `wikiforge-ingest-task`。
2. **Jackson 的 `isXxx()` 陷阱**：record 上的 `isUpdate()` 被当成 JSON getter → 序列化多出 `update` 字段 → 反序列化炸掉 checkpoint 恢复（测试红了两轮才定位）。`@JsonIgnore` 教训：**值对象上的便捷方法要用非 bean 命名或显式忽略**。
3. **缓存命中的边界条件**：sha 命中"未完成的旧任务"直接返回 → 永远没人编译。修复=对 SUBMITTED/COMPILING 补投递（幂等消费兜底）——"零成本"只适用于**已完成**的任务。
4. **Git Bash 的 `$!` 会骗人**：`kill -9` 杀掉"名义 PID"，真 java 幽灵般占着端口。正确姿势：`netstat` 按端口查 PID + `Stop-Process` 精准杀。
5. **验证脚本自己要有验真**：`grep '"title"'` 把 analysis 里的计划标题也算作页面 → 假重复报警。结构化数据要用 JSON 解析器验证（node 一行），别用文本匹配。
6. **grep 管道的退出码会说谎**：`docker pull | tail -1 && echo OK`——pull 失败也 OK（tail 的退出码）。判断成败看链尾命令（`docker tag` 依赖镜像存在才通过）。
7. **同 consumerGroup = 竞争消费，不是广播**（2026-11-30 用户提问揪出）：stage-5 的占位消费者和 stage-6 的 lint 消费者共用了 `wikiforge-lint-cg`——消息被分摊，体检漏跑一半。**广播语义 = 各订阅者用自己的 group**；占位代码用完就删，别和真消费者抢饭。
