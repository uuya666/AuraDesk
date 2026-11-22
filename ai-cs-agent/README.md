# AuraDesk · 智能客服工作台

> 一个「能跑、能改、能讲」的 Spring AI 入门案例  
> 场景：电商智能客服 + 人工工单。AI 会查订单、查物流、检索知识库，解决不了就自动建单转人工。

**这不是一个"调通 API 就完事"的 demo**：它有真实业务分层、有状态机、有前端工作台，也有 7 个刻意留白的核心 TODO —— AI 编排和工具实现留给你写。

---

## 1. 你能得到什么

| 交付物 | 说明 |
| --- | --- |
| **完整可运行的后端** | Spring Boot 3.5 + Spring AI 1.1 + MyBatis-Plus，60 个接口（含注册登录、个人资料与售货报表），统一响应与全局异常 |
| **知识库独立存储** | 知识库文章与商品资料落 PostgreSQL 16 + pgvector（双数据源，业务表仍在 MySQL），文章与向量都支持语义检索 |
| **完整可运行的前端** | 原生 HTML/CSS/JS，零构建。暗金工作台：智能对话（流式打字机 + 工具轨迹可视化）、工单中心、知识库、**订单管理**（明细/状态流转/物流维护）、**商品管理**、**商品分类**、**用户管理**；登录页 + 顶栏展示登录用户；会话列表与右侧面板宽度均可拖拽并记住 |
| **9 张表的数据库设计** | 建表脚本 + 覆盖全场景的种子数据（不是空表） |
| **接口文档** | 与代码逐字段对齐，含 SSE 事件协议、错误码、curl 示例；另有自动生成的 `openapi.json` |
| **学习路线** | 7 个 TODO 的实现顺序、验收标准、常见坑；附参考实现与进阶作业 |
| **进阶能力（第 6 阶段）** | 记忆落库、知识库向量检索、查我的订单工具（订单号或商品名都能查）、工具超时降级、token 统计、回复质量评测脚本、流式「停止生成」 |

---

## 2. 技术栈

| 层 | 选型 | 版本 |
| --- | --- | --- |
| JDK | Java | 17+（实测 21） |
| 框架 | Spring Boot | 3.5.16 |
| AI | Spring AI（OpenAI 兼容协议） | 1.1.8 |
| ORM | MyBatis-Plus（dynamic-datasource 双数据源） | 3.5.18.1 / 4.1.3 |
| 业务数据库 | MySQL | 8.0+ |
| 知识库 / 向量库 | PostgreSQL + pgvector | 16 + 0.8.7 |
| 文档 | springdoc-openapi | 2.8.17 |
| 前端 | 原生 HTML/CSS/JS | 无依赖、无构建 |

> **为什么是 Spring AI 1.1 而不是 2.0**：2.0 需要 Spring Boot 4，包名和 Advisor 坐标有变动，而目前中文资料几乎都基于 1.x。先把 1.1 跑通，升级时只需改依赖和两三个类名。

---

## 3. 目录结构

```
ai-cs-agent/
├── README.md                     ← 你在这里
├── docs/
│   ├── 01-需求与设计.md          ← 业务场景、架构、时序、知识点映射
│   ├── 02-数据库设计.md          ← 表结构、状态机、索引、设计取舍
│   ├── 03-接口文档.md            ← ★ 60 个接口的完整约定
│   ├── 04-学习路线与实现指引.md  ← ★ 7 个 TODO 怎么做、怎么验
│   ├── 05-参考实现.md            ← 卡住了再看
│   └── openapi.json              ← 自动生成的 OpenAPI 3 文档（可导入 Apifox/Postman）
├── sql/
│   ├── 01-schema.sql
│   ├── 02-data.sql
│   ├── 03-demo-sales.sql         ← 可选：近 14 天售货演示订单（tools/gen-demo-sales.py 生成）
│   └── 04-knowledge-pg.sql       ← PostgreSQL 知识库建表（文章表 + updated_at 触发器 + pgvector 说明）
├── tools/
│   ├── gen-demo-sales.py         ← 生成演示订单 SQL
│   └── migrate-knowledge-to-pg.py ← 把 MySQL 的知识库文章搬到 PostgreSQL（可重复执行）
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/csagent/
│       │   ├── ai/               ← Agent（controller / service / service.impl）+ tool（工具）/ trace / rag / support
│       │   ├── product/          ← 商品与分类：controller / service / service.impl / mapper / entity / dto / vo
│       │   │                       （ProductVectorService 把商品写成四段式条目存进 pgvector）
│       │   ├── order/            ← 订单、明细、状态机（多一个 enums）
│       │   ├── report/           ← 每日售货报表：读模型 + POI 导出（service / mapper / vo / dto / support）
│       │   ├── ticket/           ← 工单与状态机
│       │   ├── knowledge/        ← 知识库与向量索引（文章落 PostgreSQL）
│       │   ├── chat/             ← 会话与消息
│       │   ├── customer/         ← 用户（客户）管理与数据字典
│       │   ├── auth/             ← 登录：controller / service / service.impl / dto / vo / support（会话与拦截器）
│       │   ├── config/           ← AiConfig（★核心配置）、RagConfig（pgvector）、PostgresConfig（PG 连接）、MyBatis-Plus、CORS、Jackson、OpenAPI
│       │   └── common/           ← R、PageResult、错误码、字典、全局异常
│       └── resources/application.yml
└── frontend/
    ├── index.html
    ├── css/style.css
    └── js/                       ← config / api / auth / ui / chat / tickets / knowledge / orders / products / categories / app
                                   另有 advisor-card（导购卡）、prompt-admin（提示词后台）、metrics（会话指标）
```

★ 标记的三个文件，是你要动手的地方。

**分层约定**（每个业务模块内部一致，跨模块只调对方的 `service` 接口）：

| 层 | 位置 | 职责 | 禁止 |
| --- | --- | --- | --- |
| Controller | `controller/` | 参数绑定、`@Valid` 校验、包 `R` | 写业务判断、碰 Mapper |
| Service | `service/` | 接口：业务能力与事务边界 | 出现 Spring MVC / SQL 细节 |
| ServiceImpl | `service/impl/` | `@Service`，唯一允许调 Mapper 的地方 | 直接返回给 Controller 以外的层 |
| Mapper | `mapper/` | 继承 `BaseMapper`，只做数据访问 | 写业务规则 |
| Entity | `entity/` | 与表一一对应（`@TableName`） | 加校验注解 |
| DTO / VO | `dto/` `vo/` | 入参（校验注解在这）/ 出参（拼装冗余字段） | — |

`ai` 模块多两层例外：`tool/` 是暴露给模型的 `@Tool` 方法，`service/WeatherService`、`knowledge/service/KnowledgeVectorService` 是带缓存/索引状态的支撑服务，不抽接口。

---

## 4. 快速开始

> **本机状态（已替你做过一遍，可直接跳到步骤 3）**
> `cs_agent` 库已建好，9 张表 + 种子数据齐全；MySQL 密码 `123456` 与 `application.yml` 默认值一致；
> 知识库库 `cs_agent_kb`（PostgreSQL 16 + pgvector 0.8.7）也已建好，注册为 Windows 服务 `postgresql-x64-16` 并在运行，
> 6 篇文章已迁入、向量已建；PG 密码同样是 `123456`。
> 环境变量里已有 `DEEPSEEK_API_KEY`，`/api/ai/health` 返回 `status=UP`。
> 下面几步保留完整流程，换机器或重装时照做即可。

### 步骤 1：建库（1 分钟）

```bash
mysql -uroot -p < sql/01-schema.sql
mysql -uroot -p < sql/02-data.sql
mysql -uroot -p < sql/06-prompt-library.sql
```

验证（应分别得到 3 / 6 / 7 / 6 / 10 / 6）：

```sql
USE cs_agent;
SELECT COUNT(*) FROM customer;           -- 3
SELECT COUNT(*) FROM orders;             -- 6
SELECT COUNT(*) FROM order_item;         -- 7
SELECT COUNT(*) FROM product;            -- 6
SELECT COUNT(*) FROM product_category;   -- 13
SELECT COUNT(*) FROM knowledge_article;  -- 6
```

### 步骤 1.5：知识库库（PostgreSQL + pgvector，2 分钟）

知识库文章与两套向量不在 MySQL，走独立的 PostgreSQL 库：

```bash
# ① 装 pgvector：vector.dll → PG 的 lib 目录，vector--*.sql → share/extension
#    Windows 预编译包：https://github.com/andreiramani/pgvector_pgsql_windows
# ② 建库建表
psql -U postgres -c "CREATE DATABASE cs_agent_kb"
psql -U postgres -d cs_agent_kb -f sql/04-knowledge-pg.sql
# ③ 把 MySQL 里已有的文章搬过去（可重复执行，按 id upsert）
py tools/migrate-knowledge-to-pg.py
```

> 向量表 `knowledge_vector_store` / `product_vector_store` 不用手工建：
> Spring AI 启动时按 `app.ai.rag.dimensions`（384）自动建表并创建 HNSW 余弦索引。

### 步骤 2：配 Key（1 分钟）

编辑 `backend/src/main/resources/application.yml`：

```yaml
spring:
  datasource:
    dynamic:
      datasource:
        mysql:
          username: root
          password: ${MYSQL_PASSWORD:123456}   # 本机已匹配；密码不同则改默认值或配 MYSQL_PASSWORD
        pg:                                    # 知识库库，密码不同就配 PG_PASSWORD
          url: ${PG_URL:jdbc:postgresql://127.0.0.1:5432/cs_agent_kb}
          username: ${PG_USER:postgres}
          password: ${PG_PASSWORD:123456}
  ai:
    openai:
      api-key: ${AI_API_KEY:${DEEPSEEK_API_KEY:sk-please-set-your-key}}   # 二选一：改这里，或配环境变量
      base-url: ${AI_BASE_URL:https://api.deepseek.com}
      chat:
        options:
          model: ${AI_MODEL:deepseek-chat}
```

推荐用环境变量，避免 Key 进 Git：

```bash
# Windows PowerShell
$env:AI_API_KEY="sk-xxxx"
# macOS / Linux
export AI_API_KEY=sk-xxxx
```

其他模型（都兼容 OpenAI 协议，只改 base-url 和 model）：

| 平台 | base-url | model |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com` | `deepseek-chat` |
| 阿里云百炼 | `https://dashscope.aliyuncs.com/compatible-mode` | `qwen-plus` |
| 智谱 AI | `https://open.bigmodel.cn/api/paas/v4` | `glm-4-flash` |

### 步骤 3：启动后端

```bash
cd backend
mvn spring-boot:run
```

启动成功后先做三件事，确认环境没问题（接口都要登录，先拿一个会话 cookie）：

```bash
# 登录：演示账号 13800000001，口令 123456
curl -c /tmp/cs.jar -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" -d '{"account":"13800000001","password":"123456"}'

curl -b /tmp/cs.jar http://localhost:8080/api/dicts      # 数据库通了吗
curl -b /tmp/cs.jar http://localhost:8080/api/ai/health  # 模型通了吗（看 data.status 是否 UP）
curl -b /tmp/cs.jar http://localhost:8080/api/ai/tools   # 8 个工具被扫描到了吗
```

> **三个演示账号**：手机号 `13800000001` / `13800000002` / `13800000003`，对应账号 `zhangwei` / `lina` / `wangqiang`，
> 口令都是 `123456`。用户管理页新建的用户初始口令同样是 `123456`。
> 登录页可在输入框右上角切换「手机号登录 / 账号登录」，两种都能进。
> 没有账号时切到「注册」，填姓名 + 11 位手机号 + 口令即可，账号选填；注册成功直接进工作台（新账号为普通客户）。
> 点右上角头像打开「个人资料」：可改姓名、账号，可传头像（阿里云 OSS，JPG/PNG/WebP ≤ 2MB）；
> 没传头像时用姓氏首字当默认头像，顶栏、右侧客户卡、弹窗三处由同一个 `UI.avatarHtml` 渲染，永远一致。

> **端口提醒**：`backend/src/main/resources/application.yml` 里是 `server.port: 8082`，而本文档、`docs/` 与前端 `js/config.js` 的历史示例写的是 8080。由后端托管前端时同源访问不受影响（打开什么端口就是什么端口），但**用 curl 或在 Live Server 里打开页面时**，请按你实际的端口来。
>
> 数据库密码同理：`application.yml` 默认 `${MYSQL_PASSWORD:123456}`，本机若不同，启动前设环境变量，例如 `MYSQL_PASSWORD=123456 mvn spring-boot:run`。
>
> 另外，`02-data.sql` 是中文内容，用命令行导入时建议显式指定字符集，否则在部分 Windows 终端下会报 `Invalid default value for 'title'`：
>
> ```bash
> mysql -uroot -p --default-character-set=utf8mb4 < sql/01-schema.sql
> mysql -uroot -p --default-character-set=utf8mb4 < sql/02-data.sql
> mysql -uroot -p --default-character-set=utf8mb4 < sql/06-prompt-library.sql
> ```
>
> 提示词库的种子含 JSON 列，字符集不对会报 `Invalid JSON text`——**必须**带 `--default-character-set=utf8mb4`。

### 步骤 4：打开前端

**方式 A（推荐）**：后端已经把 `frontend/` 目录挂上了，启动完直接访问

```
http://localhost:8080/          ← 登录页 → 工作台
http://localhost:8080/swagger-ui.html   ← 在线接口文档
```

同源访问，没有跨域；改完前端 JS/CSS 刷新浏览器即可生效，不用重新打包。
首次打开会停在登录页（可切到注册新建账号），用上面任一演示账号登录后刷新都保持登录态（服务端 `JSESSIONID`），点右上角头像打开「个人资料」（改资料、传头像、退出登录都在里面）。

**方式 B**：双击 `frontend/index.html`（`file://` 打开，自动指向 8080）
**方式 C**：VSCode Live Server / `npx serve frontend`（:5173、:5500 等端口也自动识别）

`frontend/js/config.js` 会按打开方式自动决定请求地址，一般不用改。
后端换端口只需改那一处的 `LOCAL_BACKEND`。

### 步骤 4.2：切换「流式 / 同步」对话

输入框右下角有个小开关，默认 **流式**，点一下就切到 **同步**（选择会记在浏览器里，下次打开还是上次那个）：

| 模式 | 前端调用 | 后端行为 | 界面上你会看到 |
|---|---|---|---|
| **流式** | `POST /api/chat/stream`（SSE） | 边生成边推 `delta` 事件 | 打字机效果，字一个个冒出来 |
| **同步** | `POST /api/chat`（JSON） | 全部生成完再一次性返回 | 先转圈，然后整段出现 |

两种模式的**业务逻辑完全一样**（同一个 `AgentService`，同一套工具、同一份记忆），
区别只在"怎么把结果交给你"。写 TODO 时建议这样用：

- 先切**同步**做逻辑：`AgentService#chat` 已经实现，改完能立刻看到完整答案，报错信息也更直白；
- 再切**流式**做体验：完成 `AgentService#chatStream`（TODO ③）后，同一个问题会变成逐字输出。

流式没实现前，切到流式会看到 `⚠ 【待实现】流式对话还没实现…`——这是留白提示，不是环境坏了。
切换开关在 `frontend/index.html` 的 `.mode-switch`，逻辑在 `frontend/js/chat.js`
的 `setMode / sendStream / sendSync` 三个方法里，一共不到 60 行，可以当「同一个业务两条链路」的对照读。

**导购就在这个输入框里**（原 `/advisor` 独立页已删除）：说「早上能自动煮咖啡的机器，2000 以内」，
前端会带 `intent=advisor` 请求，后端复用推荐链路，结果以商品卡（需求 chips + 匹配度环 + 推荐理由）挂在气泡下方；
点卡片上的「核对库存 · 出购买方案」再带 `productId` 问一轮，拿到待确认的购买方案。
判定在 `frontend/js/chat.js#resolveIntent`：命中退货 / 退款 / 物流 / 发票等售后词会**自动退回普通对话**，
不会被拦进推荐；`frontend/js/advisor-card.js` 只负责画卡片，不发请求、不碰会话状态。

### 步骤 4.5：打成一个 jar 带走（可选）

前端会在打包时被复制进 `classpath:/static/`，所以整包只有**一个 jar**，
拷到任何机器、任何目录都能直接打开页面（不用再带 frontend 目录）：

```bash
cd backend
mvn clean package -DskipTests
java -jar target/cs-agent-1.0.0.jar     # 浏览器打开 http://localhost:8080/
```

两种运行方式的区别只在日志里那一行：

| 启动方式 | 日志 | 前端来源 |
| --- | --- | --- |
| `mvn spring-boot:run` / IDEA | `前端目录: ...（开发模式）` | `../frontend` 源码，改完刷新即生效 |
| `java -jar` | `使用打包进 classpath 的前端副本` | jar 内 `static/` |

> 路径全部是相对的，靠 `ApplicationHome`（jar 所在目录）和「工作目录逐级向上」两级规则定位，
> 代码与配置里没有任何绝对路径，clone 到哪都能跑。

### 步骤 5：确认"半成品"状态

此时你应该看到：会话列表、订单、工单、知识库**都有真实数据**（说明 CRUD 和数据库是通的），
但提问后 AI 回复「【待实现】同步对话还没实现」——**这是故意的，接下来就是你的活**。

另外还支持深链直接打开某个页面：`index.html#tickets`、`index.html#knowledge`、`index.html#orders`、`index.html#products`、`index.html#categories`。

---

## 5. 你要写的 7 个 TODO

按顺序做，每步都有明确的验收标准（详见 [04-学习路线与实现指引.md](docs/04-学习路线与实现指引.md)）：

| # | 位置 | 做什么 | 学到什么 | 预计 |
| --- | --- | --- | --- | --- |
| ① | `config/AiConfig#chatClient` | 串上 system + 记忆 + 工具 | ChatClient、Advisor、Tool 注册 | 15 min |
| ② | `ai/agent/AgentService#chat` | 组装 Prompt 调模型 | ChatClient 调用链、CONVERSATION_ID | 30 min |
| ③ | `ai/service/impl/AgentServiceImpl#chatStream` | `.call()` 换 `.stream()` | 流式、Flux、SSE | 20 min |
| ⑤ | `ai/TicketTools#queryOrder` | 查订单工具 | @Tool / @ToolParam / 降级 | 30 min |
| ⑥ | `ai/TicketTools#searchKnowledge` | 检索知识库工具 | RAG 的雏形 | 25 min |
| ⑦ | `ai/TicketTools#createTicket` | 建单工具 | 写操作、ToolContext | 40 min |
| ④ | `ai/agent/AgentService#analyze` | `.entity()` 结构化输出 | Structured Output | 20 min |

> `TicketTools#trackLogistics` 是**已完成的范例**，照它的骨架写另外三个就行。
> 全部改完后能跑通一条完整链路：客户提问 → AI 查数据 → 回答 → 解决不了自动建单 → 工单中心可见。

搜索引擎搜 `TODO 学习点` 就能定位所有待填位置。

### 配套教材

| 文档 | 解决什么问题 |
| --- | --- |
| [06-SpringAI-Agent入门.md](docs/06-SpringAI-Agent入门.md) | **先读这个**。把 Spring AI 官方 Agent 相关文档压缩成 6 个台阶，由易到难，每级都有可运行代码和常见坑 |
| [04-学习路线与实现指引.md](docs/04-学习路线与实现指引.md) | 每个 TODO 的具体实现步骤、验收标准、错误对照表 |
| [05-参考实现.md](docs/05-参考实现.md) | 卡住时对照的完整代码（建议先自己写一遍） |
| [01-需求与设计.md](docs/01-需求与设计.md) | 为什么要这么设计，Agent 的边界在哪 |
| [02-数据库设计.md](docs/02-数据库设计.md) | 9 张表的字段含义与索引 |
| [03-接口文档.md](docs/03-接口文档.md) | 78 个接口的字段级说明、SSE 协议、错误码 |
| [07-提示词库设计.md](docs/07-提示词库设计.md) | 提示词从代码搬到「模板 + 版本 + 绑定」：字段规范、版本规则、渲染引擎、五类智能体模板正文 |

---

## 6. 已经实现的部分（不用你写）

- 9 张表 + 种子数据、MyBatis-Plus 分页、CamelCase 映射
- 78 个 REST 接口 + 统一响应 `R<T>` + 7 种错误码 + 全局异常处理
- 登录与注册（`/api/auth/*`）：手机号 / 账号双通道登录、大陆手机号逐项校验、会话身份、口令加盐散列、注册即登录、登录拦截、401/403 语义
- 个人资料与头像：姓名 / 账号自行维护（手机号只读）、阿里云 OSS 上传（2MB / 三格式白名单 / PublicRead）、无头像时姓氏首字兜底、三处渲染统一
- 智能导购（已并入首页 AI，走 `POST /api/chat` / `/api/chat/stream` 的 `intent=advisor`）：自然语言需求 → 模型结构化解析（预算 / 品类 / 硬要求 / 排除项）→ pgvector 召回 → 语义 0.6 + 约束 0.4 打分；严格轮预算超 15% 硬淘汰、品类不匹配降权，无果时三轮降级（放宽预算 → 仅品类 → 关键词兜底），无匹配也给同类兜底与改写建议。对话里直接出需求 chips、匹配度环、推荐理由与「核对库存 → 购买方案」按钮；售后 / 政策类问题命中关键词时自动回到普通对话，不会被拦进推荐。摘要文案由 `AdvisorNarrative` 按同一份数据拼装，与卡片数字同源；独立页面 `/advisor` 已删除，旧深链会落到对话页
- 通用智能体（`/api/agent/*`）：`Agent` 契约 + `AbstractAgent` 模板（校验 / 计时 / 异常转 FAILED）+ `AgentRegistry` 自动发现 + 规则引擎（关键词 / 正则 / 优先级 / preferredAgent / 默认兜底），已接入商品推荐、商品购买、知识库问答、售货报表、通用对话五个模块；规则可在运行时增删（`POST /api/agent/routes`），出参带 `route` 与 `steps` 解释「是谁接的、走了哪几步」；35 个纯单测覆盖路由、模板基类与购买意图解析
- 提示词库（`/api/prompts/*` + 首页 AI 输入区的「提示词」按钮）：模板存 MySQL（`prompt_template`），按场景（商品推荐 / 商品购买 / 知识问答 / 售货报表 / 通用对话 / 意图路由）分组；抽屉里选模板 → 填变量 → 实时预览 → 填入输入框或直接发送，套用时固定走普通对话（`intent=chat`），不会被找货词改判成导购。**模板维护在左侧导航「AI → 提示词」后台页**（`view-prompts` + `js/prompt-admin.js`）：状态/场景筛选、新增、编辑（改正文自动升版本）、归档二次确认，弹窗内置变量编辑器，支持从正文提取 `{{占位符}}` 自动补变量行；列表接口传 `status=ALL` 连草稿与归档一起取，场景字典 `?all=true` 含空场景供下拉框使用。正文只支持 `{{name}}` 占位，缺必填变量时保留占位符并返回 `missing`，不报错；正文变更自动 patch 版本 +1，删除做成归档保留引用。种子模板见 `sql/06-prompt-library.sql`，智能体可用 `GET /api/prompts/resolve` 取当前模板，取不到回落内置提示词
- 每日售货报表（`/api/reports/sales/*`）：按支付时间逐日汇总（单数 / 件数 / 销售额 / 退款 / 净额 / 客户数）、点行下钻当天明细、一键导出双 Sheet Excel（POI，金额为数值、日期为日期单元格）；页面左「筛选 + 表格（内部滚动、表头吸附）」右「统计卡 + 趋势图（Canvas 手绘，可切折线曲线 / 柱状 / 环形饼图，悬停出数值游标，一键导出 1600×1000 PNG）」
- 工单状态机（非法流转 409、指派自动进处理中、关闭自动写时间）
- 会话管理（创建、消息落库、删除时同时清 `ChatMemory`）
- 工具轨迹存储与查询（`ToolTraceStore` + `/api/chat/traces/{id}`）
- 会话指标统计（`/api/chat/metrics/daily` + 右侧「REAL-TIME METRICS」面板的「查询」按钮）：按日期聚合工具调用次数 / AI 总耗时 / 总 token，弹窗内用 Canvas 手绘平滑曲线，一组 tab 切换三种指标，悬停出数值游标；数据源是 `chat_message` 表（新增 `tool_calls` 列，见 `sql/07-chat-metrics.sql`）
- SSE 管道（事件推送、首字前补发轨迹、客户端断开时取消上游请求）
- 前端九页（对话 / 工单 / 知识库 / 提示词 / 订单 / 每日售货 / 商品 / 分类 / 用户）+ 登录 / 注册页 + 流式打字机 + 工具调用可视化 + AI 状态检测 + 深链

---

## 7. 接口文档

- **人读版**：[docs/03-接口文档.md](docs/03-接口文档.md)（含 SSE 事件协议、每个字段的类型与约束）
- **在线调试**：启动后 <http://localhost:8080/swagger-ui.html>
- **机器可读**：[docs/openapi.json](docs/openapi.json)，可直接导入 Apifox / Postman / YApi

---

## 8. 常见问题

| 现象 | 原因 / 解决 |
| --- | --- |
| 启动报 `Access denied for user 'root'` | `application.yml` 数据库密码不对 |
| 启动报 `Unknown database 'cs_agent'` | 没执行 `01-schema.sql` |
| 接口全 500 | 数据库没起，或表不存在 |
| `AI health` 返回 401 | Key 无效；检查是否有多余空格、是否配到了环境变量 |
| 403 | Key 没开通该模型 / 余额为 0 |
| 404 且 message 提到 model | `AI_MODEL` 名字写错 |
| AI 能聊但查不到订单 | `AiConfig` 里没加 `.defaultTools(ticketTools)` |
| 每轮都"失忆" | 没挂记忆 Advisor，或每轮 `conversationId` 都变 |
| 前端打开空白 | 打开的是 `frontend/index.html` 而不是项目根目录；F12 看 Console |
| 前端报 CORS | 后端没启动，或 `API_BASE` 指向了错误端口 |
| 右侧 AI ACTIVITY 面板一直空 | 工具里没调 `trace(...)`，或没传 `toolContext` |
| 分页返回全部数据 | 少了 `mybatis-plus-jsqlparser` 依赖（项目已含） |
| 控制台刷 `NoResourceFoundException: No static resource` | 已修：`static/favicon.ico` 已补齐，且该异常按 404 处理、不再打 ERROR |
| 切到流式后回答是 `⚠ 【待实现】流式对话还没实现` | 正常：`AgentService#chatStream`（TODO ③）还没写。先用输入框右下角的**同步**模式，那条链路已通 |
| 同步/流式切换不生效 | 正在生成时开关是禁用的，等回答结束再点；选择存在 `localStorage` 的 `cs-agent.chat-mode`，清缓存会回到默认「流式」 |
| 访问 `localhost:8080/` 显示 `{"code":404}` | 先 Rebuild 再重启（旧 class 不认新配置）；再不行看启动日志：正常会打印 `前端目录: ...（开发模式）` 或 `使用打包进 classpath 的前端副本`，若打印「未找到前端页面」说明 `frontend/index.html` 不存在 |

---

## 9. 学完之后

按这个顺序往下走，每一步都能写进简历：

1. **记忆持久化** ✅ 已实现：`JdbcChatMemoryRepository` + 表 `SPRING_AI_CHAT_MEMORY`，重启后对话还在（见 `docs/04` 第 6 阶段作业 1）
2. **真 RAG**：知识库切分 → Embedding → `VectorStore` + `QuestionAnswerAdvisor`
3. **加工具**：查全部订单、改地址、催发货（体会"工具描述决定模型选择"）
4. **可观测**：记录 token 消耗与工具失败率
5. **评测**：20 条真实问题 + 期望答案，改提示词前后跑一遍命中率
6. **MCP**：把工单系统包装成 MCP Server，让任意 AI 客户端都能调

> 面试时，"我用 Spring AI 做过一个客服 Agent，它能在模型判断工具时自动查库、幻觉率靠提示词+知识库双约束压下来"——比十行 CRUD 有用得多。
