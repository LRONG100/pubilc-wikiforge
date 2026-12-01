# stage-4 讲解：ingest 编译流水线 ★ 首个可演示里程碑（M1 验收）

> 本阶段交付后，WikiForge 不再是零件——"一篇原始资料 → 一组互链知识页"的全自动闭环跑通了。
> M1 验收现场（真实资料《5 个仓库调研》）：**11 页产出（1 source + 5 entity + 4 concept + 1 synthesis）、26,221 tokens、index/log 自动更新、90+ 条双链成图**。

---

## 1. 交付清单

```text
wikiforge-ingest\
├── normalize\                    ★ 文档归一化层（一切格式 → Markdown）
│   ├── NormalizedDoc / DocumentNormalizer / NormalizerRegistry
│   ├── MdTxtNormalizer  PdfNormalizer(PDFBox)  DocxNormalizer(POI)
│   ├── HtmlNormalizer(jsoup)  ImageNormalizer(LLM 视觉转写)
├── tools\IngestTools.java        ★ 约束工具：submit_analysis / write_page
├── CompilePlan.java              暂存计划（"草稿箱"，确认前 wiki 零改动）
├── IngestService.java            ★★★ 流水线编排
├── WikiIndexService.java         index.md / log.md 机械维护（不劳烦 LLM）
├── SkillPrompts.java + prompts\ingest-compile.md   Skill 编译手册
└── store\  IngestTaskDO / Mapper / schema-ingest.sql

wikiforge-agent-engine\  +VisionClient / OpenAiCompatVisionClient（截图读图）
wikiforge-admin\         IngestController（上传/文本/确认/拒绝）+ IngestCliRunner（--ingest.file）

测试：NormalizerTest 6 + IngestServiceIT 2（假 LLM 脚本 + 真 MySQL）
```

---

## 2. 知识本体：两个关键设计

### 2.1 两阶段提交："diff 先确认再提交"铁律的实现

```text
plan（编译）：归一化 → sha256 去重 → AgentLoop 编译 → 产出进【暂存计划】
              ↓ 此刻 wiki 一个字都没动，你看到的是每页的 diff
confirm（发布）：逐页写入 → 重建 index → 追加 log        reject：任务作废，零副作用
```

为什么不让 LLM 直接写 wiki？因为**写错的代价不对称**：读错可以重读，写坏要回滚。暂存让"人的确认"卡在唯一正确的关口上。

### 2.2 编译跑在你手写的 AgentLoop 上（"一套 loop，多种运行时"的物证）

ingest 没有自己的 LLM 调用代码——它就是 **AgentLoop + 两个约束工具 + 一份 Skill**：

- `submit_analysis` 强制"先想后写"（两步 CoT）：模型必须先交分析（要点/实体/疑似矛盾/页面计划）才能写页；
- `write_page` 把每一页收进暂存计划（工具是 READ 级——只碰草稿箱，不碰 wiki）；
- Skill（prompts/ingest-compile.md）规定页面模板、双链、**矛盾显式标注**铁律、create/update 判断。

对比 stage-2 的运维小助 demo：换一套工具 + 换一份 Skill + 改迭代上限 = 换了一种运行时。引擎一行没改。

### 2.3 机械的事程序做，理解的事 LLM 做

index.md 重建、log.md 追加、sha256 去重、diff 计算全是**确定性代码**；LLM 只做需要"理解"的事（分析、综合、组织）。这既是成本优化也是可靠性优化——目录永远不会被模型写坏。

---

## 3. 归一化层（消化各种格式）

| 格式 | 实现 | 说明 |
|---|---|---|
| md/txt | 直通 | 一等公民 |
| PDF | PDFBox 抽文本 | 扫描版抽不出会明确报错（走图片路线） |
| Word | POI 抽标题/段落 | 正文优先，复杂排版打折 |
| 网页 | jsoup 去 script/style | 剪藏场景 |
| 截图 | **LLM 视觉转写**（VisionClient） | 图→文字化描述→进编译；模型不支持视觉时报错并给指引 |

架构原则：**编译环节永远只吃 Markdown**——格式解析与知识编译解耦，加格式 = 加一个 30 行的 Normalizer。

---

## 4. 怎么读代码（建议顺序）

1. `prompts/ingest-compile.md`（编译手册 = LLM 的"岗位说明书"，先读它理解产物从哪来）
2. `IngestTools` + `CompilePlan`（约束工具怎么把 LLM 关进笼子）
3. **`IngestService` 逐行**（对照 2.1 流程图：plan/confirm/reject 三方法）
4. `WikiIndexService`（机械维护的示范）
5. `normalize\*` 挑两个看（PdfNormalizer + ImageNormalizer）
6. `IngestServiceIT`（假 LLM 怎么测全流程）

---

## 5. 名词表

| 名词 | 大白话 |
|---|---|
| 两阶段提交（2PC）思想 | 先"暂存"全部产物给人看，确认后才真正生效——数据库事务的思路用在人机协作上 |
| 约束工具 | 不是给 LLM 干活的工具，而是限制它"按流程交作业"的工具 |
| 两步 CoT | 先分析后写作：先交"想清楚的笔记"再动笔，页面质量显著提升 |
| 增量缓存（sha256） | 同内容重复 ingest 零成本——指纹命中直接返回旧计划 |
| 机械维护 | 确定性工作（目录/日志）用代码做，不浪费 token、不会出错 |

---

## 6. 验证清单

| # | 动作 | 预期 | 通过标准 |
|---|---|---|---|
| 1 | `mvn verify`（全模块） | NormalizerTest 6 + IngestServiceIT 2 + 既有全绿 | ✅ BUILD SUCCESS |
| 2 | 起服务 + 上传一篇你的资料：`curl -X POST http://localhost:8080/api/ingest -F "file=@你的笔记.md"` | 返回 PLANNED 计划：每页带 diff、页面数 5+ | ✅ 暂存不动 wiki |
| 3 | `POST /api/ingest/{id}/confirm` | wiki 目录出现新页；index.md/log.md 更新 | ✅ 发布闭环 |
| 4 | **同一文件再传一次** | `"reused":true`，秒回，无 LLM 调用 | ✅ 零成本 |
| 5 | 打开 `data/wiki/` 用 Obsidian 浏览 | 双链可点、图谱成形 | ✅ |
| 6 | （可选）`java -jar app.jar --ingest.file=xx.md` | CLI 走同一流水线 | ✅ |

> PowerShell 提醒：multipart 上传用 `curl.exe -F`，文件名建议 ASCII。

## 7. 自检题

1. 为什么编译产物要"暂存"而不是直接写 wiki？（答：写错代价不对称；暂存把人的确认卡在唯一正确关口，reject 零副作用）
2. submit_analysis 这个工具"约束"了什么？（答：强制两步 CoT——先分析后写页；工具本身不干活，是流程关卡）
3. index.md 为什么不让 LLM 写？（答：机械工作程序做——省 token、防出错、永远一致；LLM 只做需要理解的事）
4. 重复 ingest 同一篇文件为什么零成本？（答：sha256 指纹命中缓存任务，不进 LLM）
5. "一套 loop 多种运行时"在这阶段的证据是什么？（答：ingest 没有自己的 LLM 调用代码，就是 AgentLoop + 换工具换 Skill；对比 stage-2 的运维 demo，引擎零改动）

---

## 8. 踩坑记录（本阶段全是"集成缝"的课）

1. **旧 jar 幻影**：新代码 `mvn verify` 过了但运行的是旧 jar（verify 不重新打包 admin）——改完代码必须 `mvn -pl wikiforge-admin -am package` 再跑。"测试绿但运行不对"先怀疑包旧。
2. **@MapperScan 不跨模块**：kernel 的扫描管不到 `ingest.store` 的 Mapper——每个模块配自己的 MapperScan。
3. **int → Long 不自动装箱**：`totalTokens()` 是 int，传 Long 参数必须显式 `(long)`——数字类型混搭的经典坑。
4. **受检异常别漏接**：`writeValueAsString` 抛 JsonProcessingException，方法签名没声明就编译不过。
5. **Testcontainers 依赖要按模块配**：kernel 配了不等于 ingest 有，谁用谁声明。
6. **NoResourceFoundException 的家谱**：它继承 jakarta.servlet.ServletException——common 想处理它要把 webmvc + servlet-api 都列成 optional。
