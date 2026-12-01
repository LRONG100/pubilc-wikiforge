# stage-6 讲解：query 问答 + lint 体检（三操作收官）

> 交付后 WikiForge 完整了：**能编译（ingest）、能问（query）、能自检（lint）**——知识复利闭环开始转。
> 真实验收：知识库回答"知识编译 vs RAG"四个维度逐条带引用；lint 在真实语料里抓出 32 条死链。

---

## 1. 交付清单

```text
wikiforge-query\
├── prompts\query.md              ★ 问答 Skill（引用铁律："只引用读过的页面"）
├── search\SearchService          ES 检索 + MySQL LIKE 降级路径
├── search\SearchDoc / SearchIndexConsumer   事件订阅：发布→自动刷索引
├── tools\WikiQueryTools          wiki_search / wiki_read（约束工具）
├── QueryService                  ★ AgentLoop 问答编排 + 引用交集 + 答案沉淀
└── QueryController               POST /api/query · /query/fileback · /query/reindex

wikiforge-lint\
├── LintService                   ★★ 机械三查（零 LLM）+ LLM 矛盾审校 + issue 去重
├── LintIssueDO/Mapper/schema-lint.sql    issue 闭环（OPEN→FIXED/IGNORED）
├── LintController                POST /api/lint/run · GET /issues · POST /issues/{id}/close
└── mq\PagePublishedLintConsumer  事件订阅：发布→自动体检

测试：QueryServiceIT（引用交集契约）+ LintServiceIT（缺陷全抓/去重/闭环）
```

---

## 2. 知识本体：两个核心设计

### 2.1 引用链路："可追溯"是约束出来的，不是嘱咐出来的

```text
wiki_search（定位）→ wiki_read（精读）→ 回答（带 [[引用]]）
                                            ↓
引用清单 = 回答里的 [[引用]] ∩ 读过的页面（工具调用记录为证）
```

模型被**工具**约束：它读过什么有据可查（wiki_read 的调用记录），回答里的引用与"读过的集合"取交集才算真引用。引用了没读过的页面？**不算数，直接剔除**。这就是"取证引用"的轻量实现——答案里的每条结论都能顺着引用走回真实页面。

### 2.2 lint 双层：确定性问题用确定性方法

| 层 | 查什么 | 特点 |
|---|---|---|
| **机械校验**（零 LLM） | 死链（link→页面不存在）、孤儿页（零入链的非 SOURCE 页）、index 遗漏 | 毫秒级、零成本、**可进 CI**——"编译产物可机械校验"的工程证据 |
| **LLM 校验**（低频） | 矛盾 / 过期结论 | 语义问题才用语义方法，花 token 花在刀刃上 |

**默认只报告不自动改**（铁律）：问题记 issue，人拍板 `close`（FIXED/IGNORED）。

### 2.3 事件总线的第二笔回报

`page.published` 现在有两个订阅者：**search-cg 刷索引、lint-cg 自动体检**。加消费者不动主链路——stage-5 埋的管道开始还债了。

---

## 3. 怎么读代码（建议顺序）

1. `prompts/query.md`（引用铁律先读——它是回答质量的源头）
2. **`QueryService.ask`**（对照 2.1：extractReadPages / extractCited 的交集逻辑）
3. **`LintService.run`**（对照 2.2：三查一目了然，注意 addIssue 的去重）
4. 两个 mq 订阅者（事件驱动的样子）
5. `QueryServiceIT`（引用交集的契约测试——只读一个页却引用两个的剧本）

---

## 4. 名词表

| 名词 | 大白话 |
|---|---|
| 引用交集 | 答案引用 ∩ 实际读过 = 可信引用清单（防"嘴上引用"） |
| 降级路径 | 主路（ES）不通时的备用路（LIKE）——服务不中断，质量可退让 |
| 机械校验 | 不用 LLM 的确定性检查——快、免费、可进 CI |
| issue 闭环 | 发现→记录→人拍板→关闭 的完整生命周期 |
| 消费组广播 | 不同 consumerGroup 各收一份事件（search-cg 和 lint-cg 互不抢） |

---

## 5. 验证清单（已实景跑过）

| # | 动作 | 预期 | 实测 |
|---|---|---|---|
| 1 | `mvn verify` | QueryServiceIT + LintServiceIT 全绿 | ✅ |
| 2 | `POST /api/query` 真实问题 | 回答结构完整、每条结论带 `[[引用]]`、cited ⊆ read | ✅ 7 轮 39,674 tokens，引用全部可追溯 |
| 3 | `POST /api/query/fileback` | 沉淀成 SYNTHESIS 页 | ✅ |
| 4 | 埋死链+孤儿页 → `POST /api/lint/run` | 三类问题抓出；重复 run 不重复记 issue | ✅（含真实语料 32 条死链） |
| 5 | `POST /api/query/reindex` | ES 文档数 = 页面数 | ✅ 26/26 |

## 6. 自检题

1. 引用清单为什么要做"交集"而不是直接采信回答里的引用？（答：模型可能引用没读过的页面——引用的真实性要靠工具调用记录背书，不靠模型自觉）
2. 为什么 lint 分机械和 LLM 两层？（答：死链/孤儿是确定性问题，用 LLM 是杀鸡用牛刀还不可靠；矛盾/过期是语义问题，机械方法做不了——各用各的刀）
3. lint 为什么默认不自动修？（答：删页/改链是写操作，机器判定可能误报——"只报告不自动改"，人拍板）
4. ES 挂了问答会怎样？（答：降级 MySQL LIKE——质量下降（精确匹配）但服务不中断）
5. `page.published` 事件现在有几个消费者？说明什么？（答：两个——search 刷索引、lint 自动体检；事件驱动的价值：加需求不动主链路）

---

## 7. 踩坑记录

1. **别赌传递依赖**：query/lint 的 controller 用 @RestController，spring-web 却"不在"——webflux 的传递链不可靠时，**谁是 Web 模块谁显式声明 spring-boot-starter-web**。显式 > 传递。
2. **jar 又被锁**（第三次）：验收后留着的服务实例会让下次 `package` 失败——**构建前先清进程**（按命令行筛 PID 精准杀）已成肌肉记忆。
3. **lint 一开动就暴露真实问题**：32 条死链指向不存在的「WikiForge（知识锻造）」页——要么建页、要么改链。这正说明体检没白做。
