# stage-0 讲解：工程骨架与约定

> 配套验证清单在文末。读这份文档的目标：**不光会跑，还能回答"为什么这样搭"**——这也是理解深度的直接体现。

---

## 1. 这一阶段交付了什么

```text
wikiforge\                          ← 独立 git 仓库
├── pom.xml                         ← 父 POM：模块清单 + 版本总控
├── README.md                       ← 项目一页纸（给未来的自己）
├── docs\stage-0-讲解.md            ← 本文
├── wikiforge-common\               ← 公共层
│   └── ...\common\api\
│       ├── Result.java             ← 统一响应体（record）
│       ├── ErrorCode.java          ← 全局错误码
│       ├── BizException.java       ← 业务异常
│       └── GlobalExceptionHandler.java  ← 全局异常翻译器
├── wikiforge-agent-engine\pom.xml  ← 空模块（阶段 1~2 填充）
├── wikiforge-kernel\pom.xml        ← 空模块（阶段 3 填充）
├── wikiforge-ingest\pom.xml        ← 空模块（阶段 4~5 填充）
├── wikiforge-query\pom.xml         ← 空模块（阶段 6 填充）
├── wikiforge-lint\pom.xml          ← 空模块（阶段 6 填充）
├── wikiforge-mcp\pom.xml           ← 空模块（阶段 8 填充）
└── wikiforge-admin\                ← 统一入口（一期单体）
    ├── ...\admin\WikiForgeAdminApplication.java
    ├── ...\admin\web\PingController.java
    ├── src\main\resources\application.yml
    └── ...\web\PingControllerTest.java
```

---

## 2. 为什么这样设计（设计要点逐条）

### 2.1 为什么是 Maven 多模块，而不是一个大工程？

三个理由：

1. **依赖方向 = 架构约束**。看每个模块的 `pom.xml` 就知道谁能用谁：`admin → ingest/query/lint/mcp → agent-engine/kernel → common`。如果哪天 ingest 直接 import 了 admin 的类，编译就过不去——**架构规则不靠自觉，靠编译器**。
2. **模块即能力单元**。"自研 Agent 引擎""知识内核""编译流水线"各自是一个模块，讲哪个就打开哪个，边界干净。
3. **为二期拆微服务留好刀口**。拆服务 = 把模块搬出去加个启动类，不用重写。

### 2.2 父 POM 里的 dependencyManagement 是什么？

Maven 有个坑：A 依赖 B、B 依赖 C 的版本如果各写各的，迟早版本打架。父 POM 的 `<dependencyManagement>` 做的事就一件——**内部 7 个模块的版本号只在父 POM 写一次**（`${project.version}`），子模块互相引用时不写版本号。外部依赖的版本则由 `spring-boot-starter-parent` 统一管（它是个 BOM，几千个常用库的兼容版本都帮你配好了）。

### 2.3 Result / ErrorCode / BizException / GlobalExceptionHandler 的分工

这是"接口返回值规范"四件套，处理三种结局：

| 结局 | 走哪条路 | 前端看到 |
|---|---|---|
| 正常 | `return Result.ok(data)` | `{"code":0,"message":"ok","data":...}` |
| 预期内的业务错误（工单不存在） | `throw new BizException(...)` | `{"code":10001,"message":"工单不存在","data":null}`，HTTP 仍是 200 |
| 没预料到的 bug（NPE 等） | 不用管，自动进 `GlobalExceptionHandler` | `{"code":500,"message":"系统繁忙...","data":null}`，日志里有完整堆栈 |

**为什么业务错误也用 HTTP 200？** 前端只需看 `code` 一处做判断；HTTP 状态码留给"传输层"语义（网关/监控看 5xx 就知道是系统故障）。这是国内主流约定，团队里争议少。

**为什么异常处理器放 common 不放 admin？** 二期拆微服务后每个服务都要用同一套翻译逻辑，放 common 一次写到处用。

### 2.4 scanBasePackages = "com.wikiforge" 是本阶段最容易踩的坑

Spring Boot 默认只扫**启动类所在包**。我们的启动类在 `com.wikiforge.admin`，而 `GlobalExceptionHandler` 在 `com.wikiforge.common`——不加 `scanBasePackages = "com.wikiforge"` 的话，异常处理器根本不会生效，500 错误会以默认格式裸奔。**症状迷惑性极强**（接口正常、只有异常格式不对），先记住这条能省一小时排查。

### 2.5 为什么用 record 而不是 Lombok？

`Result` 是"值对象"——只承载数据、天然不可变。JDK 21 的 `record` 自带构造器/equals/hashCode/toString，写法比 `@Data` 更直白，而且**反编译出来的就是普通类**，调试时看得见全貌。Lombok 省的那几行样板代码，换来的却是"编译期魔法 + 新人看不懂 getter 哪来的"。工具类注解（Lombok）不是不能用，是本项目选择不用——被问到你能讲出取舍即可。

### 2.6 测试为什么第一天就有？

- `ResultTest`（common）：纯单测，毫秒级——保证响应规范不被后面改坏；
- `PingControllerTest`（admin）：**@WebMvcTest 切片测试**——只装配 MVC 层，不起数据库不启完整应用，验证"URL → Controller → JSON"这条链。

原则：**测试跟着代码同批交付**。等写完 3 万行再补测试，补的就不是测试而是心理安慰。

---

## 3. 怎么读代码（建议顺序，共 9 个文件）

1. 父 `pom.xml` → 模块清单与依赖管理（2.2）
2. `Result.java` → 项目所有接口的返回长什么样
3. `ErrorCode.java` + `BizException.java` → 错误怎么表达
4. `GlobalExceptionHandler.java` → 错误怎么统一翻译（对照 2.3 的表）
5. `WikiForgeAdminApplication.java` → 入口，重点看 `scanBasePackages`（2.4）
6. `PingController.java` → 第一个接口的规范写法
7. `application.yml` → 配置约定（LLM 的三个环境变量从现在就预留）
8. 两个测试类 → 怎么测 Result、怎么测 Controller

---

## 4. 名词表

| 名词 | 大白话 |
|---|---|
| Maven 多模块 | 一个仓库里多个子工程，父 POM 统一管版本；各模块可独立编译测试 |
| POM / BOM | POM = Maven 的项目说明书；BOM = 一整批依赖版本的推荐清单（导入即用） |
| parent（父 POM） | 子模块继承它就拿到统一的依赖版本、插件配置 |
| fat jar | 打进所有依赖的可执行 jar，`java -jar` 直接跑 |
| record | JDK 16+ 的"纯数据类"关键字，自动生成构造器/equals/toString |
| @RestControllerAdvice | "全局异常/增强处理器"注解——所有 Controller 抛的异常都过它的手 |
| @WebMvcTest | Spring 测试切片：只测 Web 层，速度快 |
| MockMvc | 不起真实 HTTP 端口，直接"虚拟请求"打到 Controller |
| 扫描（component scan） | Spring 启动时自动发现并登记 Bean 的机制，按包名扫 |

---

## 5. 验证清单（跑完再往下走）

| # | 命令 / 动作 | 预期 | 通过标准 |
|---|---|---|---|
| 1 | `mvn test`（在 wikiforge/ 目录） | 8 个模块全 SUCCESS，4 个测试全绿 | ✅ 无 FAIL/ERROR |
| 2 | `mvn -pl wikiforge-admin -am package -DskipTests` | 生成 `wikiforge-admin-0.1.0-SNAPSHOT.jar` | ✅ target/ 里有 jar |
| 3 | `java -jar wikiforge-admin/target/wikiforge-admin-0.1.0-SNAPSHOT.jar` | 控制台出现 "Started WikiForgeAdminApplication" | ✅ 端口 8080 起来 |
| 4 | `curl http://localhost:8080/api/ping` | `{"code":0,"message":"ok","data":"pong","success":true}` | ✅ 字段齐全 |
| 5 | `curl http://localhost:8080/api/not-exist` | `{"code":500,"message":"系统繁忙，请稍后重试",...}` | ✅ 异常也被 Result 包装 |
| 6 | IDEA 打开 `wikiforge/`（Import Maven 项目） | 无红线，8 个模块可见 | ✅ 能跑起 #3 |
| 7 | `git log --oneline` | 能看到 stage-0 提交与 tag | ✅ 历史可查 |

## 6. 自检题（答不出 = 回看 2.x 节）

1. 如果把 `GlobalExceptionHandler` 从 common 挪到 `com.wikiforge.admin` 包下，`scanBasePackages` 还需要改吗？（答：不需要了，它已被默认扫描覆盖——这题考你懂不懂 2.4 的机制本身）
2. `BizException` 和普通 `RuntimeException` 在前端看到的返回有什么区别？（答：前者 code=业务码+具体文案且日志只有 warn；后者 code=500+通用文案且日志有完整堆栈）
3. 为什么 ingest 的 pom 里依赖 agent-engine 和 kernel，而 admin 的 pom 里不直接依赖 agent-engine？（答：依赖方向规则——admin 通过 ingest 传递使用引擎，禁止跨层直接调用）
4. `mvn test` 里 PingControllerTest 为什么不起 8080 端口？（答：@WebMvcTest + MockMvc 是虚拟请求，不走真实网络）

---

## 7. 踩坑记录（本次无）

> 遇到问题随手记：现象 → 原因 → 解法。这是排查问题的经验库。
