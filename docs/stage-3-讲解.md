# stage-3 讲解：kernel 知识内核（页面 / 双真相 / 版本 / 回滚 / 双链）

> 本阶段状态：**代码完成 + 单测全绿；集成验证（真 MySQL）等 Docker Desktop 装好后跑**。
> 知识层从此刻起是"可审计、可回滚"的——这是知识编译区别于"聊天记录"的地基。

---

## 1. 交付清单

```text
wikiforge-kernel\
├── model\
│   ├── PageType.java          四类型（sources/entities/concepts/synthesis）
│   ├── PageDO.java            wiki_page 镜像实体
│   ├── PageVersionDO.java     page_version 版本快照（含 diff）
│   └── PageLinkDO.java        page_link 双链索引
├── md\
│   ├── Frontmatter.java       YAML 元数据区解析/生成（SnakeYAML）
│   ├── Wikilinks.java         [[双链]] 提取
│   └── PageMarkdownCodec.java PageDO ↔ markdown 双向编解码
├── store\
│   ├── PageFileStore.java     ★ markdown 真相源读写
│   ├── PageMapper / PageVersionMapper / PageLinkMapper（MyBatis-Plus）
│   └── KernelMybatisConfig    @MapperScan
├── diff\DiffService.java      unified diff（java-diff-utils）
├── service\PageService.java   ★★★ 唯一写入口：双真相+版本+回滚+乐观锁
└── resources\sql\schema-kernel.sql   幂等 DDL

wikiforge-admin\web\PageController.java   REST 四连 + 列表
测试 12 枚：Frontmatter 3 + Wikilinks 2 + DiffService 2 +（既有）…+ PageServiceIT 5（真 MySQL）
```

---

## 2. 知识本体：双真相纪律

**markdown 文件是真相，DB 是镜像。** 这条纪律决定了所有细节：

| 问题 | 答案 | 为什么 |
|---|---|---|
| 先写谁？ | **先写文件、再写 DB** | 镜像坏了可从文件重建，文件坏了没救 |
| 回滚是什么？ | 用旧版本内容**再发布一个新版本**（revert） | 历史只增不删——审计链完整，"坏编译"可追责 |
| 并发改同一页？ | **乐观锁**：`UPDATE ... WHERE version=旧值` | 两条更新只有一个成功，输的收到 10101 版本冲突——防"无声覆盖" |
| 双链存什么？ | 存**目标标题**（不是 id） | 目标页可以还不存在——这不是错误是信号，lint 靠它找"该建未建的页"和死链 |
| diff 存哪？ | 每个版本快照自带"相对上一版的 diff" | 审计/展示直接读，不必现场重算（也提供现场重算接口） |

**版本演化示例**：建页 v1 → 改页 v2（diff 记录 -旧 +新）→ 发现 v2 改坏了 → 回滚到 v1 → 产生 **v3**（内容=v1，op_by=rollback:v1）。最终 v3 是对的，但 v2 永远在历史里——这就是"可审计"。

---

## 3. 关键设计决策（值得展开讲）

1. **为什么写入口收敛在 PageService 一个类？** 双真相一致性最怕"到处都能写"——所有建/改/回滚/链接更新都走它，`@Transactional` 一处管理。任何绕过它的写路径都是 bug 温床。
2. **乐观锁怎么实现的？** 不靠框架魔法，就一句 SQL 语义：`UPDATE wiki_page SET version=2 WHERE id=? AND version=1`——影响行数为 0 就说明有人抢先改了。比"先查再改"（check-then-act）安全，因为**判断和修改在同一条语句里**。
3. **为什么 schema 用 `CREATE TABLE IF NOT EXISTS` + `sql.init.mode=always`？** 启动即建表、幂等、零手工步骤——新机器 clone 下来就能跑（前提是有 MySQL）。
4. **单测和集成测试为什么要分层（surefire / failsafe）？** `*Test`（毫秒级、无依赖）归 `mvn test`；`*IT`（真 MySQL、秒级）归 `mvn verify`。天天跑的反馈要快，集成验证在合并前跑——这就是"CI 门禁"的雏形。
5. **Testcontainers 是什么？** 测试代码里声明"我需要一个真 MySQL"，框架自动用 Docker 拉起一个干净容器、测试完销毁。**测试跑在真中间件上**（不是 H2 冒充），这是"有测试"和"测试有效"的差距。

---

## 4. 怎么读代码（建议顺序）

1. `schema-kernel.sql`（三张表 = 数据模型全貌，先看表再看代码快一倍）
2. `Frontmatter` + `Wikilinks` + `PageMarkdownCodec`（markdown 层，纯函数好懂）
3. **`PageService` 逐行精读**（对照第 2 节的表格，注意 ①②③④ 顺序注释）
4. `DiffService`（几行，看 API 即可）
5. `PageController`（薄封装示范）
6. `PageServiceIT`（集成测试怎么写：@ServiceConnection 一行接真 MySQL）

---

## 5. 名词表

| 名词 | 大白话 |
|---|---|
| 双真相 / 真相源 | 文件是"原件"，DB 是"复印件"——复印件丢了可以复印原件 |
| 乐观锁 | 更新时带上"我读到的版本号"，版本不对就拒绝——比锁住整行温和 |
| revert 语义 | 回滚不是删除历史，是"按旧内容再发布一版" |
| unified diff | git 同款差异格式：`-` 旧行 `+` 新行 |
| MyBatis-Plus | MyBatis 的增强：BaseMapper 免写基础 CRUD |
| Testcontainers | 测试自动拉起真中间件（Docker）的工具 |
| surefire / failsafe | Maven 两个测试插件：跑 `*Test` / 跑 `*IT`（集成） |
| @ServiceConnection | Spring Boot 3.1+：把 Testcontainers 容器自动接成数据源 |

---

## 6. 验证清单（需 Docker Desktop——安装见下）

| # | 动作 | 预期 | 通过标准 |
|---|---|---|---|
| 0 | **安装 Docker Desktop**（见 6.1）并 `docker ps` 正常 | 容器列表为空但命令成功 | ✅ Engine running |
| 1 | `docker run -d --name wikiforge-mysql -e MYSQL_ROOT_PASSWORD=wikiforge -e MYSQL_DATABASE=wikiforge -p 3310:3306 mysql:8`（本机 3306/3307 被原生 MySQL 占，用 3310） | 容器 Up 且 `docker inspect` 显示 3310 绑定 | ✅ |
| 2 | `mvn verify` | **PageServiceIT 5 枚真跑全绿**（不再是 Skipped） | ✅ BUILD SUCCESS |
| 3 | 起服务 + **API 四连**（见 6.2）：建页/改页/diff/回滚 | 全部 Result code=0 | ✅ |
| 4 | 用过期版本号再改一次（expectedVersion 故意填 1） | code=10101 版本冲突 | ✅ 乐观锁生效 |
| 5 | 看 `data/wiki/entities/` 目录 + 用 Obsidian 打开 | md 文件含 frontmatter，双链可点 | ✅ 真相源可读 |
| 6 | （可选）改页时双开两个终端同时提交 | 一个成功一个 10101 | ✅ |

### 6.1 Docker Desktop 安装（一次性）

1. 下载安装 [Docker Desktop for Windows](https://www.docker.com/products/docker-desktop/)（安装器会引导开启 WSL2，重启可能需要一两次）；
2. 启动后托盘出现鲸鱼图标、`docker ps` 命令成功即就绪。

### 6.2 API 四连（PowerShell，`ConvertTo-Json` 天然避开中文编码坑）

```powershell
# 1) 建页
$b = @{title="A设备温度报警复盘"; type="SOURCE"; content="结论见 [[温度类故障模式]]"} | ConvertTo-Json
$r = Invoke-RestMethod -Method Post http://localhost:8080/api/pages -ContentType "application/json; charset=utf-8" -Body $b
$id = $r.data.page.id
# 2) 改页（基于 v1 改出 v2）
$u = @{content="结论见 [[温度类故障模式]]，补充：冷却通道堵塞是主因"; expectedVersion=1} | ConvertTo-Json
$r2 = Invoke-RestMethod -Method Put "http://localhost:8080/api/pages/$id" -ContentType "application/json; charset=utf-8" -Body $u
# 3) 看 diff
(Invoke-RestMethod "http://localhost:8080/api/pages/$id/diff?from=1&to=2").data
# 4) 回滚到 v1（产生 v3）
$rb = @{toVersion=1} | ConvertTo-Json
$r3 = Invoke-RestMethod -Method Post "http://localhost:8080/api/pages/$id/rollback" -ContentType "application/json; charset=utf-8" -Body $rb
$r3.data.page.version   # 预期 3，内容回到 v1
```

## 7. 自检题

1. 为什么写路径是"先文件后 DB"，反过来行吗？（答：文件是真相；反过来 DB 成功文件失败时，真相缺失且无法从镜像完全恢复）
2. 回滚为什么产生 v3 而不是把 v2 删掉？（答：历史只增不删 = 可审计；v2 是真实发生过的错误编译，留着可追责可分析）
3. 乐观锁的 SQL 为什么比"先 select 再 update"安全？（答：判断和更新在同一条语句里原子完成，中间没有别人插队的窗口）
4. page_link 为什么存标题不存 page_id？（答：目标页可能还不存在；死链/缺页是 lint 的信号源，不是脏数据）
5. Testcontainers 相比 H2 冒充 MySQL 好在哪？（答：测的是真 MySQL 的真实行为——类型/约束/SQL 方言都是真的；H2 会让你"测试全绿、上线翻车"）

---

## 8. 踩坑记录（本次全是依赖管理课，四连坑）

1. **diffutils 坐标改名**：4.x 从 `com.googlecode.java-diff-utils:diffutils` 挪到 `io.github.java-diff-utils:java-diff-utils`——老坐标拉不到 4.12。查依赖先看官方坐标，不信记忆。
2. **kernel 缺 jackson-databind**：common 只带 spring 基础不带 jackson；谁用谁声明，别指望传递。
3. **testcontainers 拆包**：容器类（`org.testcontainers:mysql`）和 JUnit 集成（`org.testcontainers:junit-jupiter`）是两个 artifact，缺后者注解都找不到。
4. **failsafe 需显式绑定**：starter-parent 只管插件版本、不管执行绑定——不写 `<executions>` 的话 `mvn verify` 根本不跑 `*IT`（症状：IT "神秘消失"）。

**集成验证阶段的连环案（2026-11-27，都是好课）：**

5. **docker-java 与新 Docker Desktop 握手失败**：Testcontainers 自带的 docker-java 3.4.x 请求的 API 路径被新版 Docker Desktop 的 apiproxy 拒绝（症状极其迷惑：`/info` 返回 400 空壳 JSON）。修法：父 POM 强制 `docker-java 3.7.1`。教训：**"空壳响应"往往是路由不匹配的默认兜底，别当数据问题查**。
6. **`@TableName` 不能省**：`PageDO` 被 MyBatis-Plus 转成表名 `page_d_o`（DO 逐字母拆）——实体类显式 `@TableName("wiki_page")`。教训：ORM 的命名推断在缩写词上必翻车，关键表名显式写。
7. **`mysqladmin ping` 是假阳性**：密码错误它也返回 "mysqld is alive"（服务器活着≠认证通过）。验证认证要用真查询：`mysql -uroot -pXXX -e "SELECT 1"`。
8. **端口连环案**：本机 3306/3307 分别被两个原生 MySQL（8.2.0 / 8.4.13）占用；`docker run -p 3307:3306` 的端口转发**静默失败**（不报错、容器照跑、映射丢失）——排查靠 `docker inspect ...Ports` 看权威绑定 + MySQL 握手包版本指纹确认"对面到底是谁"。教训：**连接被拒/认证失败时，先确认端口对面的服务身份**。
