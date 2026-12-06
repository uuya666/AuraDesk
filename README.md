# AuraDesk · 智能客服工作台

> 一个可运行的电商智能客服项目：AI 通过工具查订单、查物流、检索知识库，解决不了就自动建单转人工；配套一套零构建的原生前端工作台，以及操作日志、登录日志两套审计。

<p>  
  <img alt="Java" src="https://img.shields.io/badge/Java-17%2B-007396">  
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F">  
  <img alt="Spring AI" src="https://img.shields.io/badge/Spring%20AI-1.1.8-6DB33F">  
  <img alt="MySQL" src="https://img.shields.io/badge/MySQL-8.0%2B-4479A1">  
  <img alt="pgvector" src="https://img.shields.io/badge/PostgreSQL%20%2B%20pgvector-16-336791">  
</p>

项目代码全部在 [`ai-cs-agent/`](ai-cs-agent/) 目录下（仓库根目录另有编辑器配置目录）。

---

## 目录

- [它做了什么](#它做了什么)
- [界面预览](#界面预览)
- [功能一览](#功能一览)
- [技术栈](#技术栈)
- [目录结构](#目录结构)
- [快速开始](#快速开始)
- [数据库脚本](#数据库脚本)
- [审计日志](#审计日志)
- [接口与文档](#接口与文档)
- [已知限制](#已知限制)
- [许可证](#许可证)

---

## 它做了什么

一条完整的客服链路：

```
客户提问
   │
   ├─ AI 判断需要用工具 → 查订单 / 查物流 / 检索知识库（8 个 @Tool 方法）
   │                        └─ 结果回填模型 → 组织回答
   ├─ 能解决 → 直接回复（支持 SSE 流式逐字输出，可中途停止）
   └─ 解决不了 → 调建单工具创建工单 → 工单中心人工接手 → 状态机流转 / 指派 / 关闭
```

模型走 OpenAI 兼容协议（默认 DeepSeek，改 `base-url` 与 `model` 即可换阿里云百炼、智谱等）。

## 界面预览

以下截图取自本仓库代码实际运行（演示数据）：

| 智能对话：会话列表 · 工具与轨迹 · 客户上下文 | 工单中心：状态机 · 指派 · 优先级 |
| --- | --- |
| ![智能对话](ai-cs-agent/docs/images/screenshots/02-chat.png) | ![工单中心](ai-cs-agent/docs/images/screenshots/03-tickets.png) |
| **操作日志：谁做了什么、成功还是失败** | **登录日志：谁在何时从哪个 IP 登入** |
| ![操作日志](ai-cs-agent/docs/images/screenshots/04-oplogs.png) | ![登录日志](ai-cs-agent/docs/images/screenshots/05-loginlogs.png) |

登录页（手机号 / 账号双通道 + 图形验证码）：

<img src="ai-cs-agent/docs/images/screenshots/01-login.png" width="330" alt="登录页">

## 功能一览

**AI 对话**

- 流式（`POST /api/chat/stream`，SSE）与同步（`POST /api/chat`）两条链路，同一套业务逻辑
- 工具调用轨迹落库并可回查（`GET /api/chat/traces/{traceId}`），流式支持停止生成
- 会话与消息落库；记忆由 `spring-ai-starter-model-chat-memory-repository-jdbc` 持久化到 `SPRING_AI_CHAT_MEMORY`
- 会话指标统计（`GET /api/chat/metrics/daily`）：工具调用次数、AI 耗时、token

**智能体编排**

- 通用智能体（`/api/agent/*`）：路由规则决定由哪个 Agent 接管，出参带 `route` 与 `steps`
- 智能导购（`/api/products/*` 推荐链路）：自然语言需求 → 结构化解析 → pgvector 召回 → 打分排序

项目文档中的智能体路由示意（`ai-cs-agent/docs/images/product-router-agents.png`）：

![智能体路由示意图](ai-cs-agent/docs/images/product-router-agents.png)

**业务模块**（19 个控制器、108 个接口方法）

| 模块       | 基础路径                                      | 说明                                    |
| -------- | ----------------------------------------- | ------------------------------------- |
| 认证       | `/api/auth`                               | 图形验证码、短信验证码、登录 / 注册 / 退出 / 个人资料 / 头像  |
| 对话       | `/api/chat`                               | 流式与同步对话、会话与消息、轨迹、指标                   |
| 智能体      | `/api/agent`                              | 路由与执行                                 |
| AI 配置    | `/api/ai`、`/api/ai/models`                | 健康检查、工具清单、模型配置切换                      |
| 工单       | `/api/tickets`                            | 建单、状态机流转、指派                           |
| 订单       | `/api/orders`                             | 订单与明细、状态、物流                           |
| 商品       | `/api/products`、`/api/product-categories` | 商品与分类、向量化入库                           |
| 知识库      | `/api/knowledge`                          | 文章 CRUD，文章与向量落 PostgreSQL             |
| 提示词库     | `/api/prompts`                            | 模板 / 版本 / 场景绑定、变量渲染                   |
| 报表       | `/api/reports/sales`                      | 每日售货汇总、下钻、Excel 导出（POI）               |
| 客户       | `/api/customers`、`/api`                   | 客户 CRUD、字典下发                          |
| 客服 / 管理员 | `/api/staff`                              | 客服与管理员账户（同一张 `cs_staff` 表用 `role` 区分） |
| 意见反馈     | `/api/feedback`                           | 提交、处理、删除                              |
| 操作日志     | `/api/operation-logs`                     | 只读：分页查询 + 统计                          |
| 登录日志     | `/api/login-logs`                         | 只读：分页查询 + 统计                          |

**前端工作台**（原生 HTML/CSS/JS，无构建、无 npm 依赖，共 17 个视图）

对话、工单中心、知识库、提示词、订单、销量统计、商品、商品分类、客户、客服账户、管理员账户、操作日志、登录日志、模型设置、主题、意见反馈、意见反馈管理；另有登录 / 注册页、可拖拽并记忆宽度的会话列与右侧面板、深链（如 `#tickets`）。

## 技术栈

| 层        | 选型                                                   | 版本                             |
| -------- | ---------------------------------------------------- | ------------------------------ |
| JDK      | Java                                                 | 17（`pom.xml` 中 `java.version`） |
| 框架       | Spring Boot                                          | 3.5.16                         |
| AI       | Spring AI（OpenAI 兼容协议）                               | 1.1.8                          |
| ORM      | MyBatis-Plus + dynamic-datasource（MySQL 主库 / PG 知识库） | 3.5.18.1 / 4.1.3               |
| 业务库      | MySQL                                                | 8.0+                           |
| 知识库 / 向量 | PostgreSQL + pgvector                                | 16                             |
| 接口文档     | springdoc-openapi                                    | 2.8.17                         |
| 报表导出     | Apache POI                                           | 4.1.2                          |
| 头像存储     | 阿里云 OSS SDK                                          | 3.17.3                         |
| 前端       | 原生 HTML/CSS/JS                                       | 无构建                            |

## 目录结构

```
aura-desk/
├── README.md                      ← 本文件（仓库首页）
└── ai-cs-agent/
    ├── README.md                  ← 详细说明：环境准备、逐步操作、常见问题
    ├── docs/
    │   ├── 01-需求与设计.md
    │   ├── 02-数据库设计.md
    │   ├── 03-接口文档.md          ← 字段级接口约定
    │   ├── 04-学习路线与实现指引.md
    │   ├── 05-参考实现.md
    │   ├── 06-SpringAI-Agent入门.md / .html
    │   ├── 07-提示词库设计.md
    │   └── openapi.json           ← 可导入 Apifox / Postman
    ├── sql/                       ← 按编号顺序执行的建表与数据脚本
    ├── tools/                     ← 演示数据生成、知识库迁移脚本
    ├── backend/
    │   ├── pom.xml
    │   └── src/main/
    │       ├── java/com/example/csagent/
    │       │   ├── auth/ chat/ agent/ ai/ → 认证、对话、智能体、工具与 RAG
    │       │   ├── ticket/ order/ product/ knowledge/ prompt/ report/
    │       │   ├── customer/ staff/ feedback/
    │       │   ├── oplog/ loginlog/      ← 操作日志 / 登录日志
    │       │   ├── config/ common/
    │       │   └── CsAgentApplication.java
    │       └── resources/application.yml
    └── frontend/
        ├── index.html
        ├── css/                   ← style.css / storm-theme.css
        └── js/                    ← 27 个脚本：api / app / chat / tickets / oplog / loginlog …
```

后端按模块内 `controller / service / service.impl / mapper / entity / dto / vo` 分层，跨模块只调对方 `service` 接口。

## 快速开始

### 0. 环境要求

- JDK 17+、Maven 3.6+（本项目开发与验证用的是 Maven 3.9.x）
- MySQL 8.0+
- PostgreSQL 16 + pgvector（知识库与向量检索使用）
- 一个 OpenAI 兼容的大模型 API Key

### 1. 建 MySQL 库并导入脚本

```bash
cd ai-cs-agent

mysql -uroot -p --default-character-set=utf8mb4 < sql/01-schema.sql
mysql -uroot -p --default-character-set=utf8mb4 < sql/02-data.sql
```

`--default-character-set=utf8mb4` **不要省略**：种子数据含中文与 JSON 列，字符集不对会报 `Invalid default value` 或 `Invalid JSON text`。

其余脚本按 [数据库脚本](#数据库脚本) 里的顺序补齐（提示词、客服账户、日志表等都在后面几个脚本里）。

### 2. 建 PostgreSQL 知识库

```bash
psql -U postgres -c "CREATE DATABASE cs_agent_kb"
psql -U postgres -d cs_agent_kb -f sql/04-knowledge-pg.sql
py tools/migrate-knowledge-to-pg.py        # 把 MySQL 里的知识库文章搬过去，可重复执行
```

向量表 `knowledge_vector_store` / `product_vector_store` 不用手工建，Spring AI 启动时按 `app.ai.rag.dimensions` 自动创建。

### 3. 配置 Key 与口令

推荐用环境变量，避免 Key 进 Git（`application.yml` 里只有占位符 `sk-please-set-your-key`）：

```bash
# Windows PowerShell
$env:AI_API_KEY="sk-xxxx"        # 也可用 DEEPSEEK_API_KEY
$env:MYSQL_PASSWORD="123456"
$env:PG_PASSWORD="123456"

# macOS / Linux
export AI_API_KEY=sk-xxxx
```

`application.yml` 中可覆盖的变量：`AI_API_KEY` / `AI_BASE_URL` / `AI_MODEL`、`MYSQL_USER` / `MYSQL_PASSWORD`、`PG_URL` / `PG_USER` / `PG_PASSWORD`。默认端口 **8082**。

### 4. 启动（IDE 里 Run / Debug）

日常开发直接在 IDE 里跑：

1. 用 IDEA / Eclipse 以 Maven 项目导入 `ai-cs-agent/backend`（或直接打开 `ai-cs-agent/backend/pom.xml`）
2. 运行启动类 `com.example.csagent.CsAgentApplication`；要看接口内部逻辑就点 **Debug**，断点打在 `controller` / `service.impl` 都能停住
3. 工作目录保持 IDE 默认（`backend` 模块目录）即可，端口取 `application.yml` 的 `8082`

> IDE 自带的 Java 编译器**不会**执行 pom 里的 `copy-frontend-to-static`（那一步在 Maven 的 `process-resources` 阶段），所以 IDE 运行时的 classpath 里没有 `index.html`。
> 因此 `WebConfig` 会按「应用所在目录 → 工作目录 → 各自上级目录 → 其直接子目录」去找 `frontend/index.html`：工作目录是 `backend` 时命中 `../frontend`，是仓库根时命中 `ai-cs-agent/frontend`，两种常见布局都能直接打开首页。
> 若启动日志打印 `未找到前端页面`（例如工作目录被设成了 IDE 自己的缓存构建目录），在运行配置的 VM options 里补一行绝对路径即可：
> `-Dapp.web.frontend-dir=<仓库路径>/ai-cs-agent/frontend`

命令行方式同样是这一套代码，二者只能选一个（**同一个 8082 同时只能有一个实例**，后启动的会因 `Port 8082 was already in use` 失败，切方式前先停掉旧的）：

```bash
cd ai-cs-agent/backend
mvn spring-boot:run
```

启动成功后：

- 工作台：<http://localhost:8082/>
- 接口文档：<http://localhost:8082/swagger-ui.html>

后端会以开发模式挂载 `ai-cs-agent/frontend/` 源码目录（日志打印 `前端目录: …（开发模式，改完刷新即生效）`），改前端刷新即可，不用重启。

> 端口以 `application.yml` 的 `8082` 为准。`docs/` 与 `ai-cs-agent/README.md` 里的部分 curl 示例写的是历史值 `8080`，照抄时请改成你实际的端口。

### 5. 演示账号

| 手机号         | 账号               | 口令       |
| ----------- | ---------------- | -------- |
| 13800000001 | zhangwei（张伟，VIP） | `123456` |
| 13800000002 | lina（李娜）         | `123456` |
| 13800000003 | wangqiang（王强）    | `123456` |

登录页支持「手机号 / 账号」两种方式，也可直接注册（注册成功即登录）。

### 6. 打成单个 jar（可选）

```bash
cd ai-cs-agent/backend
mvn clean package -DskipTests
java -jar target/cs-agent-1.0.0.jar
```

前端会被 `maven-resources-plugin` 复制进 `classpath:/static/`，所以一个 jar 即可带走页面；此时日志打印「使用打包进 classpath 的前端副本」。

## 数据库脚本

按编号顺序执行。**01、02 只在首次初始化时执行**（表已存在或数据已导入会报错，要重来需先删库）；03、15 是演示数据（15 重复执行会重复插入）；05 仅在更换 embedding 模型、向量维度变化时执行。

| 脚本                             | 作用                                                                   |
| ------------------------------ | -------------------------------------------------------------------- |
| `01-schema.sql`                | MySQL 业务表结构（客户、订单、知识库文章、会话、消息、工单、商品、分类、订单明细、`SPRING_AI_CHAT_MEMORY`） |
| `02-data.sql`                  | 演示种子数据                                                               |
| `03-demo-sales.sql`            | 可选：近 14 天售货演示订单（`tools/gen-demo-sales.py` 生成）                        |
| `04-knowledge-pg.sql`          | PostgreSQL 知识库建表（文章表 + 触发器 + pgvector 说明）                            |
| `05-rebuild-vector-tables.sql` | 仅在更换 embedding 模型、维度变化时执行                                            |
| `06-prompt-library.sql`        | 提示词模板种子                                                              |
| `07-chat-metrics.sql`          | 会话指标所需的 `chat_message` 扩展                                            |
| `08-chat-tool-names.sql`       | 工具调用列表字段                                                             |
| `09-cs-staff.sql`              | 客服账户表 + 工单指派到人                                                       |
| `10-admin-accounts.sql`        | 管理员账户（`cs_staff.role=ADMIN`）                                         |
| `11-staff-builtin.sql`         | 系统内置账户标记                                                             |
| `12-ai-model-profile.sql`      | AI 模型配置（后台「设置 → 模型」）                                                 |
| `13-feedback.sql`              | 意见反馈表                                                                |
| `14-operation-log.sql`         | 操作日志表 `operation_log`                                                |
| `15-operation-log-mock.sql`    | **演示假数据**，仅用于界面联调，勿当真实审计                                             |
| `16-login-log.sql`             | 登录日志表 `login_log`                                                    |

MySQL 侧共 15 张业务表（`customer`、`orders`、`order_item`、`product`、`product_category`、`knowledge_article`、`conversation`、`chat_message`、`ticket`、`cs_staff`、`feedback`、`prompt_template`、`ai_model_profile`、`operation_log`、`login_log`），另加 Spring AI 的 `SPRING_AI_CHAT_MEMORY`（`01-schema.sql` 直接建出，缺失时也会按 `initialize-schema: always` 自动创建）；向量表在 PostgreSQL 侧。

> `knowledge_article` 在 MySQL 侧是 `01-schema.sql` 建的原始副本（也是 `tools/migrate-knowledge-to-pg.py` 的迁移来源），应用运行时知识库读写走 PostgreSQL——`KnowledgeServiceImpl` 上标了 `@DS("pg")`。

## 审计日志

两套日志都是**只读**的（只有查询接口，没有写入 / 删除入口），数据由代码在业务发生时写入。

**操作日志 `operation_log`** — 由 AOP 切面自动记录，在控制器方法上标 `@OpLog(module = "...", action = "...")` 即生效

- 已埋点：工单建单 / 状态流转 / 转派，客户增改删与启停用，客服账户增改删与启停用，知识库增改删，反馈处理与删除
- 记录内容：操作人快照（id / 姓名 / 等级）、模块、动作、参数 JSON、URI、HTTP 方法、IP、User-Agent、是否成功、失败原因、耗时
- 查询：`GET /api/operation-logs`（`module` / `action` / `success` / `keyword` / `from` / `to`）、`GET /api/operation-logs/stats`

**登录日志 `login_log`** — 由 `AuthController` 在登录 / 退出时写入（验证码校验在控制器层，只有这里能区分「验证码错」与「口令错」）

- 覆盖场景：登录成功、验证码错误、口令错误、冷静期拒绝、账号停用、参数不合法、退出登录
- 刻意不存 session id 与口令
- 查询：`GET /api/login-logs`（`action` / `success` / `keyword` / `from` / `to`）、`GET /api/login-logs/stats`

前端对应两个只读页面：侧边栏「日志 → 操作日志 / 登录日志」，含统计卡、筛选、分页，点行可看完整参数与失败原因。

## 接口与文档

- 人读版：[`ai-cs-agent/docs/03-接口文档.md`](ai-cs-agent/docs/03-接口文档.md)
- 在线调试：启动后 <http://localhost:8082/swagger-ui.html>
- 机器可读：[`ai-cs-agent/docs/openapi.json`](ai-cs-agent/docs/openapi.json)
- 设计说明：[`ai-cs-agent/docs/01-需求与设计.md`](ai-cs-agent/docs/01-需求与设计.md)、[`02-数据库设计.md`](ai-cs-agent/docs/02-数据库设计.md)
- 分步环境准备与常见问题：[`ai-cs-agent/README.md`](ai-cs-agent/README.md)

统一响应结构为 `R<T>`（`code` / `message` / `data` / `timestamp`，SSE 流式接口除外），`/api/**` 除登录相关接口外未登录一律 401，业务异常由全局异常处理器统一转换。

## 已知限制

- `application.yml` 里的数据库口令默认值是 `123456`，演示账号口令也是 `123456`——**仅供本地演示**，对外部署必须改。
- 鉴权只校验「是否已登录」（`auth/support/LoginInterceptor`），**未做按角色的接口隔离**：任何登录用户都能访问管理类与审计类接口。
- 客服账户与管理员账户目前不参与系统登录（登录仍走 `customer` 表），见 `sql/10-admin-accounts.sql` 的说明。因此操作日志里的「操作人」是登录账号，而非 `cs_staff` 里的客服身份。
- `15-operation-log-mock.sql` 写入的是演示假数据，请勿当作真实审计记录引用。
- 仓库中暂无 `LICENSE` 文件，默认保留所有权利；要开源请先补一个许可证。

