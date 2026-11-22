# 06 · Spring AI Agent 入门（由易到难 6 个台阶 ＋ 6 个工程化改造）

> **怎么读这份文档**
> 不要一口气读完。每个台阶只加一个新东西，读完就动手跑一遍，跑通了再看下一级。
> 每级都按同样的四段写：**目标 → 最小代码 → 你会看到什么 → 常见坑**。
>
> **版本说明**：本文对应 **Spring AI 1.1.x**（Spring Boot 3.5.x），也就是你项目里用的版本。
> ⚠️ 官网首页现在默认显示 2.0.x，2.0 把工具循环改成了 `ToolCallingAdvisor` 驱动，类名和写法都变了。
> 看官网时记得点左上角的版本号切到 1.1，别照 2.0 的代码抄。
>
> 本文代码都在 `cs-agent` 工程里编译验证过，不是手写猜测。
>
> 🔍 **想按关键词查**：同目录有一份带搜索框的阅读版 `06-SpringAI-Agent入门.html`，双击用浏览器打开，按 `Ctrl + K` 直接搜。

---

## 第 0 层：先把「Agent」这个词拆开 ⭐

### 官网其实没有「Agent 入门」这一章

我去翻了 docs.spring.io/spring-ai 的 1.1 文档，**没有** `agents.html` 这个页面（访问返回 404）。
官方的做法是把 Agent 拆成四个零件分别讲：`ChatClient`、`Tool Calling`、`Chat Memory`、`Advisor`。

所以不用去找"Agent 章节"，把下面这张表的关系搞懂，Agent 就懂了：

| 零件 | 干什么 | 类比 |
| --- | --- | --- |
| `ChatClient` | 发请求、拿回复 | 你打电话的动作 |
| `Prompt`（system + user） | 告诉模型它是谁、要做什么 | 你说话的内容 |
| Tool（`@Tool` 方法） | 让模型能查数据、能做事 | 给它一双手 |
| Chat Memory | 记住前面聊过什么 | 它的记事本 |
| Advisor | 在请求前后插入逻辑的中间件 | 电话录音、翻译 |

**一句话结论：Agent = 模型 + 工具 + 循环。**

### 最关键的一句话（官网原文）

> "Even though we typically refer to *tool calling* as a model capability, it is actually up to the client application to provide the tool calling logic. The model can only request a tool call and provide the input arguments, whereas the application is responsible for executing the tool call from the input arguments and returning the result. **The model never gets access to any of the APIs provided as tools**, which is a critical security consideration."

翻成人话：

> 模型**只能点菜，不能进厨房**。
> 它只会说"我要调 `queryOrder`，参数是 `SO20261105001`"，
> 真正去查数据库的是**你的 Java 代码**。
> 模型永远碰不到你的 Service、你的数据库、你的文件系统。

这句话想通了，很多疑惑会自己消失：为什么 AI 会编造订单号？因为它查不了，只能猜。你给它工具，它才能查。

### 一次 Agent 请求的完整过程（官网 Overview 的 6 步）

```
① 你的代码：把「工具清单」一起发给模型
   ┌────────────────────────────────────────┐
   │ 工具: queryOrder(orderNo)              │
   │ 工具: searchKnowledge(keyword)         │
   └────────────────────────────────────────┘
                    ↓
② 模型思考：这问题我得查订单 → 返回「我要调 queryOrder，参数 SO20261105001」
                    ↓
③ 你的应用：按名字找到 queryOrder 方法，执行它
                    ↓
④ 你的应用：拿到结果（已发货，在杭州转运中心）
                    ↓
⑤ 把结果塞回对话，再发给模型
                    ↓
⑥ 模型：基于结果写成人话「您的咖啡机已到杭州转运中心，预计明天 18:00 前送达」
```

第 ② 到 ⑥ 会**自动循环**：一次提问可以让模型连着调好几个工具，直到它觉得够了才输出最终答案。
这个循环由 Spring AI 内部完成，你**不用写 while 循环**。

---

## 六个台阶总览

| 台阶 | 你会做到 | 新概念 | 难度 | 对应你项目的 TODO |
| --- | --- | --- | --- | --- |
| 1 | 让 AI 回一句话 | `ChatClient` / `.call().content()` | ⭐ | — |
| 2 | 让它有身份、记得上一轮 | system prompt / Chat Memory | ⭐⭐ | TODO ① ② |
| 3 | 让它能查你的数据库 | `@Tool` / `.tools()` | ⭐⭐⭐ | TODO ⑤ ⑥ |
| 4 | 让它自己连调多个工具 | 工具执行循环 | ⭐⭐⭐⭐ | TODO ⑦ |
| 5 | 让它输出能存库的对象 | `.entity()` 结构化输出 | ⭐⭐⭐⭐⭐ | TODO ④ |
| 6 | 流式输出 + 工程化 | `.stream()` / `toolContext` | ⭐⭐⭐⭐⭐ | TODO ③ |

建议顺序：**1 → 2 → 3 → 4 → 5 → 6**。跳级会卡在"为什么它不调我的工具"上。

> **6 级之后还有一段路**：让这套东西**能交给用户用**。
> 那是文末「进阶篇」的 6 个工程化改造——token 统计、新工具、向量检索、超时降级、停止生成、评测脚本。
> 先把 6 级走完再做，否则会卡在"连调用都没跑通，却在调向量维度"。

---

## 第 1 级 ⭐ 让它先会说话

### 目标
跑通一次调用，理解 `.prompt().user().call().content()` 这四段分别在干嘛。

### 最小代码

```java
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HelloController {

    private final ChatClient chatClient;

    // ChatClient.Builder 由 Spring Boot 自动装配好，直接注入即可
    HelloController(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @GetMapping("/hello")
    String hello(@RequestParam String q) {
        return chatClient.prompt()   // 开始组装一次请求
                .user(q)             // 用户说的话
                .call()              // 同步调用模型（阻塞等结果）
                .content();          // 取出纯文本答案
    }
}
```

### 这四段分别在干什么

| 写法 | 作用 | 容易搞错的地方 |
| --- | --- | --- |
| `chatClient.prompt()` | 开启一个「请求构建器」 | 它不返回 String，是一串链式调用 |
| `.user(q)` | 填用户消息 | 还有 `.system(...)` 填系统消息 |
| `.call()` | **真正发请求**，阻塞等 AI 想完 | 这行才会花钱、才会超时 |
| `.content()` | 从 `ChatResponse` 里取纯文本 | 换成 `.chatResponse()` 能拿到 token 用量 |

想看 token 花了多少：

```java
ChatResponse response = chatClient.prompt().user(q).call().chatResponse();
System.out.println(response.getResult().getOutput().getText());
System.out.println(response.getMetadata().getUsage());   // 提示词/输出 token 数
```

### 你会看到什么
访问 `/hello?q=你好`，返回一段话。第一次成功的那一刻，其实已经跨过了最难的门槛——**你已经会调大模型了**。

### 常见坑

| 现象 | 原因 |
| --- | --- |
| 启动就报 `No qualifying bean of type ChatClient.Builder` | 没引 `spring-ai-starter-model-openai`，或者 Key 没配 |
| 401 / 403 | Key 无效、没开通该模型、余额为 0 |
| 返回一大段 Markdown 夹杂废话 | 正常。想要固定格式，看第 5 级 |
| 每次请求 new 一个 ChatClient | 不必要。Builder 是 prototype bean，但 build 出来的实例可以复用 |

---

## 第 2 级 ⭐⭐ 给它一个身份，再给它一个记事本

### 目标
1. 用 **system prompt** 定人设和边界（比换模型更能提升效果）
2. 用 **Chat Memory** 让它记得上一轮说了什么

### 2.1 人设：system prompt

```java
String answer = chatClient.prompt()
        .system("""
                你是电商客服「小A」，说话简洁、专业。
                你不知道订单信息，只能通过工具查询，禁止编造订单号、物流进度。
                单条回答不超过 200 字，结尾用一个问题推进对话。
                """)
        .user(q)
        .call()
        .content();
```

写在每次请求里太啰嗦，可以设成默认值（推荐）：

```java
ChatClient chatClient = ChatClient.builder(chatModel)
        .defaultSystem("你是电商客服「小A」，禁止编造订单信息……")
        .build();
```

**为什么这段比模型重要**：system prompt 是模型的"岗位说明书"。写清四件事——**你是谁、能做什么、不能做什么、怎么输出**——效果立竿见影。你项目里的 `AiConfig.SYSTEM_PROMPT` 就是按这四点写的。

### 2.2 记事本：Chat Memory

模型本身是**无状态**的，你不把历史发过去，它就真的"失忆"。Spring AI 用两个东西解决：

```java
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;

// ① 记忆仓库：只保留最近 N 条（一轮问答算 2 条）
@Bean
ChatMemory chatMemory() {
    return MessageWindowChatMemory.builder()
            .maxMessages(20)
            .build();
}

// ② 把它挂成默认 Advisor，每次请求自动带上历史
@Bean
ChatClient chatClient(ChatClient.Builder builder, ChatMemory chatMemory) {
    return builder
            .defaultSystem("你是电商客服「小A」……")
            .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
            .build();
}
```

调用时要告诉它**这是哪个会话**，否则所有人的聊天记录会混在一起：

```java
String answer = chatClient.prompt()
        .user(q)
        .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
        .call()
        .content();
```

### 你会看到什么

```
你：帮我查下订单 SO20261105001
AI：您的智能咖啡机 Pro K3 已从杭州发出，目前在杭州转运中心。
你：那大概什么时候到？
AI：预计明天 18:00 前送达。（← 它记得你在问哪一单）
```

第二句能答对，就说明记忆生效了。这就是 Agent 和普通 CRUD 最直观的区别。

### 常见坑

| 现象 | 原因 |
| --- | --- |
| 每轮都"失忆" | 没挂 Advisor，或每轮 `conversationId` 都新生成 |
| 不同用户的对话串了 | `CONVERSATION_ID` 没传，全落到同一个默认会话 |
| 重启后历史没了 | 默认记忆在内存里。本项目已换成 `JdbcChatMemoryRepository`（表 `SPRING_AI_CHAT_MEMORY`）；若仍失忆，检查 `AiConfig#chatMemory` 有没有注入 `ChatMemoryRepository` |
| 聊久了它忘了开头 | `maxMessages` 是滑动窗口，超出就丢——这是设计如此，不是 bug |

> 💡 **一个容易混的点**：记忆有"两份"。
> `ChatMemory` 是**给模型看的**（塞进 prompt 的上下文）；
> 你数据库里的 `chat_message` 表是**给人看的**（前端展示、审计）。
> 这俩要分别维护，删会话时两边都要清。

---

## 第 3 级 ⭐⭐⭐ 给它一双手：第一个工具

### 目标
让模型能调用你写的方法，拿到它自己不知道的真实数据。

### 3.1 官网的最小例子（照着抄一遍）

```java
import java.time.LocalDateTime;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.context.i18n.LocaleContextHolder;

class DateTimeTools {

    @Tool(description = "Get the current date and time in the user's timezone")
    String getCurrentDateTime() {
        return LocalDateTime.now().atZone(LocaleContextHolder.getTimeZone().toZoneId()).toString();
    }
}
```

用起来只是多一行 `.tools(...)`：

```java
String response = ChatClient.create(chatModel)
        .prompt("What day is tomorrow?")
        .tools(new DateTimeTools())
        .call()
        .content();
```

**这段代码值得反复体会**：你把工具去掉再问一次，模型会说"我是 AI，无法获取实时信息"；加上工具，它就能答对。
——工具的价值，就是**补上模型不知道的那部分**。

### 3.2 两个关键注解

```java
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

@Tool(description = "查询订单详情，返回商品名、金额、订单状态、物流信息")
public String queryOrder(
        @ToolParam(description = "订单号，格式如 SO20261105001") String orderNo) {
    // 这里调你自己的 Service，随便怎么写
    return orderService.getByOrderNo(orderNo).toString();
}
```

| 注解 | 属性 | 说明 |
| --- | --- | --- |
| `@Tool` | `name` | 工具名，默认取方法名。同一次请求里必须唯一 |
| | `description` | **最重要**。模型靠它判断"什么时候该调这个工具" |
| | `returnDirect` | 结果直接返回给用户，不再交给模型（见第 6 级） |
| `@ToolParam` | `description` | 参数含义，模型靠它填值 |
| | `required` | 默认 `true`；`false` 表示可选 |

关于 `description`，官网有一句很重的话，我原样搬过来：

> "it's **strongly recommended** to provide a detailed description because that's paramount for the model to understand the tool's purpose and how to use it. **Failing in providing a good description can lead to the model not using the tool when it should or using it incorrectly.**"

> 不写描述，等于让模型闭着眼睛猜这个工具是干嘛的——
> 结果就是**该调的时候不调，不该调的时候乱调**。

参数描述也有个坑，官网专门提醒：

> 如果某个参数标成了必填，但模型无法从对话里推断出值，它就会**编造一个**。
> 所以：确实可能没有的参数，务必写 `required = false`。

### 3.3 工具写多细才算够

同样是查订单，对比一下：

```java
// ❌ 太糊：模型不知道边界，也不知道能拿到什么
@Tool(description = "查询订单")
String q(String no) { ... }

// ✅ 够清楚：什么时候用、参数长什么样、返回什么、失败了怎么办
@Tool(description = """
        按订单号查询订单详情，返回商品名称、实付金额、订单状态
        （PAID 已付款 / SHIPPED 已发货 / DELIVERED 已送达 / COMPLETED 已完成 / REFUNDING 退款中）、
        物流公司与运单号。
        仅当用户提供了订单号时调用；用户没给订单号时，应先追问，不要调用。
        查询不到时返回「未找到该订单」，不要编造。
        """)
String queryOrder(@ToolParam(description = "订单号，形如 SO20261105001") String orderNo) { ... }
```

### 你会看到什么

日志里会出现模型对你的工具的调用（Spring AI 会打印 tool call 记录）。你项目右侧的"AI AI ACTIVITY 面板"就是把它可视化出来了：工具名、入参 JSON、返回、耗时。

### 常见坑

| 现象 | 原因 |
| --- | --- |
| 模型死活不调工具 | ① `description` 太模糊；② 忘了 `.tools(...)`；③ 链式调用中途断了 |
| 参数一直是 null | 参数没写 `@ToolParam` 描述，或模型不知道从哪取这个值 |
| 方法没被扫描到 | 工具类不是 Spring Bean（用 AOT/native 时必须加 `@Component`） |
| 返回 `void` 后模型说"操作失败了" | 没返回值它就没反馈。**工具尽量返回一句人话** |
| 报 "two tools with the same name" | 同一个类里两个方法同名，用 `@Tool(name = "...")` 区分 |

> 🧩 **动手练习**：把 `queryOrder` 写成返回 `"未找到订单 " + orderNo` 的版本，然后故意问一个不存在的单号，
> 看模型是老实说"没查到"，还是编一个物流状态。这一步能让你真正体会"禁止编造"这条 prompt 在干什么。

---

## 第 4 级 ⭐⭐⭐⭐ 让它自己连调多个工具

### 目标
理解工具循环：**一次提问，模型可以连续调多个工具**。

### 官网的例子

```java
class DateTimeTools {

    @Tool(description = "Get the current date and time in the user's timezone")
    String getCurrentDateTime() {
        return LocalDateTime.now().atZone(LocaleContextHolder.getTimeZone().toZoneId()).toString();
    }

    @Tool(description = "Set a user alarm for the given time, provided in ISO-8601 format")
    void setAlarm(String time) {
        LocalDateTime alarmTime = LocalDateTime.parse(time, DateTimeFormatter.ISO_DATE_TIME);
        System.out.println("Alarm set for " + alarmTime);
    }
}
```

问一句 `"Can you set an alarm 10 minutes from now?"`，模型会：

```
第 1 轮：调 getCurrentDateTime()  → 拿到 2026-11-16T20:30
第 2 轮：自己算出 +10 分钟 = 20:40，调 setAlarm("2026-11-16T20:40")
第 3 轮：没有工具可调了 → 输出「已为您设置 20:40 的闹钟」
```

**你只写了一句 `.call()`，循环是 Spring AI 自动跑的。**

### 它是怎么跑起来的（1.1 版）

```
ChatClient.prompt().tools(...).call()
        ↓
ChatModel 把「消息 + 工具定义」发给模型
        ↓
模型返回 tool_calls（可能 0 个、1 个、多个）
        ↓
   ┌── 有 tool_calls ─────────────────────┐
   │  ToolCallingManager 按名字找到工具     │
   │  执行 → 结果写回对话历史               │
   │  带着历史再发一次 ←──────────────────┐│
   └──────────────────┬───────────────────┘│
                      └────────────────────┘
        ↓
  没有 tool_calls 了 → 返回最终答案
```

1.1 里负责调度的是 **`ToolCallingManager`**（`ChatModel` 内部调用它）。
2.0 改成了 `ToolCallingAdvisor`，名字变了但思路一样。这就是我前面提醒你别照 2.0 抄的原因。

### 怎么确认循环真的发生了

打开你项目的日志（`logging.level.org.springframework.ai: debug`），或者看前端"AI AI ACTIVITY 面板"，
你会看到**同一轮提问下有两条以上工具轨迹**，这就是多步推理的证据。

### 常见坑

| 现象 | 原因 |
| --- | --- |
| 同一个工具被反复调用好几遍 | `description` 没写清"查到就直接回答，不要重复查询" |
| 想让它调 3 个工具，只调了 1 个 | 工具太多、描述太像，模型分不清。**工具描述要能互相区分** |
| 循环停不下来 / 响应很慢 | 每一步都是一次完整模型调用，工具越多轮次越多，**注意成本** |
| 工具返回了超长 JSON | 模型的上下文被撑爆。**返回前截断/摘要**，只给模型需要看的字段 |

> ⚠️ 第 4 级是分水岭。到这里你会发现：
> **Agent 的难度不在于"调模型"，而在于"设计工具"**——工具粒度太粗，模型不会用；太细，它要调十次。

---

## 第 5 级 ⭐⭐⭐⭐⭐ 让 AI 输出能存进数据库的对象

### 目标
不要一段自然语言，要一个**能直接 `.save()` 的 Java 对象**。

### 代码

```java
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

// 用 record 定义你要的结构
public record TicketAnalysis(
        @JsonPropertyDescription("工单分类，只能是 ORDER / LOGISTICS / REFUND / PRODUCT / OTHER 之一")
        String category,

        @JsonPropertyDescription("优先级，只能是 LOW / MEDIUM / HIGH / URGENT 之一")
        String priority,

        @JsonPropertyDescription("一句话摘要，不超过 50 字")
        String summary,

        @JsonPropertyDescription("是否需要转人工，退款纠纷、质量问题为 true")
        boolean needHuman
) {}
```

调用时把 `.content()` 换成 `.entity(...)`：

```java
TicketAnalysis analysis = chatClient.prompt()
        .system("你是电商客服工单分析助手，只输出 JSON，不要任何解释文字。")
        .user("客户说：退款五天了还没到账，订单 SO20261108004")
        .call()
        .entity(TicketAnalysis.class);

// 拿到的是强类型对象，可以直接落库
ticket.setCategory(analysis.category());
ticket.setPriority(analysis.priority());
```

`@JsonPropertyDescription` 会被转成 JSON Schema 里的字段说明，**模型靠它知道这个字段该填什么**——
不写就等于让模型猜，猜出来的枚举值大概率对不上你的字典表。

### 你会看到什么
第一次跑通时建议打印出来看看：

```java
System.out.println(analysis);
// TicketAnalysis[category=REFUND, priority=HIGH, summary=退款五天未到账，客户催促, needHuman=true]
```

### 常见坑

| 现象 | 原因 / 解法 |
| --- | --- |
| 报解析错误 | 模型多输出了解释文字。system prompt 里强调"只输出 JSON" |
| 枚举值对不上（比如返回 "退款"） | 字段描述里把可选值**逐个列出来** |
| 某个字段总是 null | 描述没写清楚；或模型认为它不重要，加"必须填写" |
| 字段以后会加 | 在 record 上加 `@JsonIgnoreProperties(ignoreUnknown = true)` 兜底 |
| 想一次分析多条 | 换成 `entity(new ParameterizedTypeReference<List<TicketAnalysis>>() {})` |

> 💡 **为什么这一级最实用**：自然语言给人看，结构化数据给系统用。
> 一旦 AI 能稳定产出对象，你就能做"AI 自动填工单""AI 自动打标""AI 自动分流"这类真正的业务功能。

---

## 第 6 级 ⭐⭐⭐⭐⭐ 流式输出与工程化

### 6.1 打字机效果：`.call()` → `.stream()`

只改一个词，返回值类型从 `String` 变成 `Flux<String>`：

```java
import reactor.core.publisher.Flux;

Flux<String> flux = chatClient.prompt()
        .user(q)
        .stream()
        .content();          // 注意：不是 content() 返回 String，而是流

// 每来一小段就推给前端
flux.subscribe(
        chunk -> sse.send(chunk),                    // 每来一个字
        error -> sse.send("出错了：" + error.getMessage()),  // 失败
        () -> sse.complete()                          // 全部结束
);
```

订阅的三段式（正常片段 / 异常 / 完成）是这一级真正的收获。
**工具循环在流式模式下同样有效**，不用你额外处理。

### 6.1.1 插一段：`Flux` 到底是个什么东西

上面那个 `Flux<String>` 大概是这一级唯一让人发懵的地方，单独说清楚。

先记住一句话：

> **`Flux<T>` = 一条能产出 0 到 N 个 `T` 的异步数据流。**

它不是 Spring AI 发明的东西，是 **Reactor**（Spring 的响应式基础库，WebFlux 就建在它上面）里的核心类型。
你可以把它想成**一根水管**：水不是一次性倒给你，而是**来一点、推一点**，最后"哗"一下关上。

```
        ┌──────────── Flux<String> ─────────────┐
 订阅 →   "您"    "的"    "订"    "单"   ...      → onComplete（结束）
           ↑       ↑       ↑       ↑
         onNext  onNext  onNext  onNext        ← 每冒出一个字，回调一次
```

#### 三个必须知道的概念

| 概念 | 含义 | 对你写代码的影响 |
| --- | --- | --- |
| **惰性（冷流）** | 不 `subscribe()` 就**什么都不发生**，连 HTTP 请求都不会发出去 | 忘了订阅 → 程序静默无输出。这是头号坑 |
| **三种信号** | `onNext`（来一个）/ `onError`（炸了）/ `onComplete`（结束了） | 正好就是 `subscribe(消费, 出错, 完成)` 那三个 lambda |
| **背压 backpressure** | 下游说"我只要 10 个"，上游不会硬塞 100 个 | 消费者慢的时候数据不会在内存里堆爆，`List` 做不到这件事 |

#### 和 `List`、`Stream` 的区别（这张表看懂了就不会混）

| | 数据什么时候到 | 谁在驱动 | 典型用途 |
| --- | --- | --- | --- |
| `List<String>` | **已经**全到齐了才交给你 | 你 | 一次性拿全量结果 |
| `Stream<String>` | 同步、你拉一下它给一个 | 你（`next()` 循环） | 内存里遍历集合 |
| `Flux<String>` | **还没到**，到了就主动推给你 | 数据源（推送） | 网络流、SSE、模型逐字输出 |

关键差别在最后一行：模型是**一个 token 一个 token 吐出来的**，`Flux` 把每个小片段当成流里的一个元素，
所以前端才能一个字一个字往上冒——**打字机效果不是前端做的动画，是后端真的一个一个推过来的**。

#### 顺便认识它的兄弟 `Mono`

Reactor 只有两个类型，记住这两个就不晕了：

- **`Mono<T>`**：0 或 1 个元素 —— 一次性的结果（"查一个订单"）
- **`Flux<T>`**：0 到 N 个元素 —— 一串结果（"逐字输出一段话"）

关系很好记：**`Flux` 是可能有很多个的 `Mono`，`Mono` 是最多一个的 `Flux`**。

#### 几个马上会用到的写法

```java
// ① 把流拼回完整字符串（内部等所有片段到齐）
String full = chatClient.prompt().user(q).stream().content()
        .collectList()                      // Flux<String> → Mono<List<String>>
        .map(list -> String.join("", list))
        .block();                           // 阻塞等结果，只建议在测试/命令行里用

// ② 边收边加工，返回类型还是 Flux，流不断
Flux<String> flux = chatClient.prompt().user(q).stream().content()
        .filter(s -> !s.isBlank())          // 丢掉空片段
        .doOnNext(s -> log.debug("片段: {}", s));   // 顺手打日志

// ③ WebFlux 控制器里直接返回，框架自动订阅并写成 SSE
@GetMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
Flux<String> chat(@RequestParam String q) {
    return chatClient.prompt().user(q).stream().content();
}
```

> ⚠️ **两个最容易踩的坑**
> 1. **不订阅 = 不执行**。`Flux` 只是一份"说明书"，`subscribe()` 才是"按下开关"。在传统 Spring MVC 里返回 `Flux`，务必带上 `produces = text/event-stream`（或者干脆上 WebFlux），否则请求可能压根发不出去。
> 2. **别在流里 `block()`**。一旦阻塞，整条链就退化成同步，打字机效果直接消失。`block()` 只留给单元测试。

### 6.2 给工具传"模型看不见"的信息：`ToolContext`

有时候工具需要 `traceId`、`tenantId`、`userId` 这类东西，但**绝对不能让模型看见、也不能让模型填**。

用 `ToolContext`：

```java
// 调用侧：透传，模型完全无感
chatClient.prompt()
        .user(q)
        .tools(new TicketTools())
        .toolContext(Map.of("traceId", traceId, "conversationId", conversationId))
        .call()
        .content();

// 工具侧：直接取，不用 @ToolParam
@Tool(description = "为客户创建人工工单")
public String createTicket(
        @ToolParam(description = "工单标题，不超过 30 字") String title,
        ToolContext toolContext) {

    String traceId = String.valueOf(toolContext.getContext().get("traceId"));
    traceStore.record(traceId, "createTicket", title);
    // ...
}
```

> 这是你项目 `TicketTools` 里正在用的写法。为什么不用 `@ToolParam`？
> 因为一旦写成参数，**模型就会试图自己编一个 traceId 填进来**，你的链路追踪就彻底乱了。

### 6.3 `returnDirect`：结果不再经过模型

```java
@Tool(description = "生成订单的 PDF 发票下载链接", returnDirect = true)
String buildInvoice(String orderNo) { ... }
```

默认工具结果会回传给模型，让模型组织语言。但有些结果是**确定的、不需要模型再加工**的（比如一个下载链接），
交回模型反而可能被改写错。这时用 `returnDirect = true` 直接返回给调用方。

⚠️ 一轮里调了多个工具时，只有**全部**都标了 `returnDirect` 才生效，否则仍然回传给模型。

### 6.4 方法型工具的硬限制（容易踩）

`@Tool` 标注的方法，参数和返回值**不支持**下面这些类型：

| 不支持 | 改用 |
| --- | --- |
| `Optional<T>` | `@Nullable` 或 `@ToolParam(required = false)` |
| `CompletableFuture` / `Future` | 同步阻塞写法 |
| `Mono` / `Flux` / `Flow` | 同步阻塞写法 |
| `Function` / `Supplier` / `Consumer` | 换成普通参数 |

这条一定要记住：**工具方法就是同步方法**，里面该查库查库、该调接口调接口。异步的活儿在里面 `.join()` 掉。

### 6.5 工具别一次塞太多

工具数量会直接影响准确率。10 个工具以内比较稳；超过 20 个，模型开始选错。

实用的做法：
- **按场景分组**：客服用一套、运营用一套，别全塞给一个 ChatClient
- **`defaultTools` 只放通用工具**，危险/破坏性的（删数据、退款）用 `.tools()` 每次显式加
- 工具描述里写清**互斥关系**："查物流用 trackLogistics，不要用 queryOrder"

---

## 进阶篇 ⭐⭐⭐⭐⭐ 6 个工程化改造：从「能跑」到「敢上线」

前 6 级解决的是**「怎么让它工作」**，这一篇解决**「怎么让它不出事」**。
一个能跑通的 Demo 和一个敢给客户用的系统，中间差的往往就是下面这六件事。

> **它们其实是同一类问题的六个面**
> 模型不知道你的数据 → *向量检索*；模型不该猜用户身份 → *工具 + ToolContext*；
> 你的数据库会慢会挂 → *超时降级*；你的账单会爆 → *token 统计*；
> 你不知道它答得好不好 → *评测脚本*；用户不想等了 → *停止生成*。

六个改造互相独立，可以单独做。下面的顺序是按**「见效快 + 依赖少」**排的，不是按作业编号：

| 顺序 | 改造 | 一句话 | 难度 | 对应 docs/04 |
| --- | --- | --- | --- | --- |
| 1 | 记录 token 消耗 | 先把账算清，才好谈优化 | ⭐⭐ | 作业 ⑤ |
| 2 | 加「查我的所有订单」工具 | 客户身份从上下文来，不问模型 | ⭐⭐ | 作业 ③ |
| 3 | 知识库换向量检索 | 从「字面像」升级到「意思像」 | ⭐⭐⭐ | 作业 ② |
| 4 | 工具超时与重试 | 换一个 Bean，所有工具一起受管 | ⭐⭐⭐⭐ | 作业 ④ |
| 5 | 流式「停止生成」 | 让 `Disposable` 能被 traceId 找回来 | ⭐⭐⭐⭐ | 作业 ⑦ |
| 6 | 回复质量评测脚本 | 改完敢说「没变差」，而不是「感觉还行」 | ⭐⭐ | 作业 ⑥ |

下面每个改造都按同一个节奏写：**为什么要做 → 关键代码 → 怎么验证 → 坑在哪**。
代码全部来自 `cs-agent` 工程，已经编译并实测过，不是示意。

### 7.1 记录 token 消耗：先让成本可见

#### 为什么要做

token 就是钱。没有这个数字，你回答不了三个最基本的问题：**一次对话多少钱？贵在哪一轮？上线一个月要准备多少预算？**

而且它是排查问题的第一条线索：一个本该两轮答完的问题，如果 `completionTokens` 特别高，往往是模型在绕圈子；`promptTokens` 一轮比一轮大，往往是记忆窗口塞太满或工具描述太长。

#### 关键代码：只换个取法

```java
// 改之前：只要有文本
String answer = chatClient.prompt().user(q).call().content();

// 改之后：要整个响应，文本和用量都在里面
ChatResponse response = chatClient.prompt().user(q).call().chatResponse();
String answer = response.getResult().getOutput().getText();
Usage usage = response.getMetadata().getUsage();      // 可能为 null，一定要判
```

> ⚠️ `.content()` 和 `.chatResponse()` 是**同一个位置的两个取法**，不是两次调用。
> 写成 `.call().chatResponse()` 之后就别再补一句 `.call().content()`——那是真的又请求了一次模型，钱翻倍。

流式要麻烦一点，因为用量**只在最后一帧出现**，而且那一帧没有文本：

```java
// 流式也换成 chatResponse()，得到 Flux<ChatResponse>
Flux<ChatResponse> flux = chatClient.prompt().user(q).stream().chatResponse();

flux.subscribe(
        response -> {
            String text = textOf(response);                  // 空帧 / usage 帧返回 null
            if (text != null) sse.send("delta", text);       // 有字才推给前端
            TokenUsageVO usage = TokenUsageVO.from(response.getMetadata().getUsage());
            if (usage != null) usageRef.set(usage);          // 后到的覆盖先到的
        },
        error -> sse.send("error", error.getMessage()),
        () -> sse.send("done", result(usageRef.get()))
);
```

还要在配置里打开开关，否则流式那一帧永远不带 usage：

```yaml
spring:
  ai:
    openai:
      chat:
        options:
          stream-usage: true      # 默认 false，流式就拿不到 token 数
```

最后把三个数字收敛成一个 VO，**全 0 就返回 null**（部分兼容 OpenAI 协议的网关会用 0 占位）：

```java
public record TokenUsageVO(int promptTokens, int completionTokens, int totalTokens) {
    public static TokenUsageVO from(Usage usage) {
        if (usage == null) return null;
        int p = usage.getPromptTokens()     == null ? 0 : usage.getPromptTokens();
        int c = usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
        int t = usage.getTotalTokens()      == null ? p + c : usage.getTotalTokens();
        return t <= 0 ? null : new TokenUsageVO(p, c, t);   // 全 0 当没有
    }
}
```

| 字段 | 含义 | 什么情况下会变大 |
| --- | --- | --- |
| `promptTokens` | 输入：system + 历史消息 + 工具描述 + 本轮问题 | 记忆窗口调大、工具变多、提问带了长文档 |
| `completionTokens` | 输出：模型的回答 | 要求「详细说明」、模型绕圈子 |
| `totalTokens` | 合计，就是计费口径 | 上面两者之和 |

#### 怎么验证

```sql
SELECT role, LEFT(content, 16), prompt_tokens, completion_tokens, total_tokens
FROM chat_message ORDER BY id DESC LIMIT 4;
```

`role = assistant` 的行应该三个数字都有值，`user` 的行是 `NULL`。
再对着接口返回看：同步响应和流式 `done` 事件的 `usage` 字段应该是同一组数。

#### 坑在哪

- **usage 帧没有文本**。不判空就会 NPE，或者往前端推一个空 `delta`，前端可能多渲染一个空行。
- **别拿 0 当「没花 token」**。0 通常意味着「模型没返回」，拿去做成本曲线会把平均值拉低。
- **第二轮通常比第一轮贵**。因为历史消息也要重新发一遍——这就是"记忆不是免费的"。

### 7.2 加一个「查我的所有订单」工具：身份不进模型参数

#### 为什么要做

客户说「我名下有哪些订单」，他不会背订单号。这时候只有 `queryOrder(String orderNo)` 是不够的，模型只能反问你单号，体验立刻掉档。

于是要加一个不需要单号的工具。而它的**真正难点不在查询，在「当前客户是谁」这个参数从哪来**。

#### 关键代码：客户 ID 走 ToolContext

```java
// ① 调用侧：把「当前客户」塞进上下文，模型完全看不见
chatClient.prompt()
        .user(q)
        .toolContext(Map.of(
                "traceId", traceId,
                "conversationId", conversationId,
                "customerId", String.valueOf(customer.getId())))
        .call()
        .chatResponse();

// ② 工具侧：方法签名里没有 customerId，只有 ToolContext
@Tool(description = "查询【当前客户】名下的全部订单。客户身份由系统自动带入，不需要订单号，也不需要任何参数")
public String queryMyOrders(ToolContext toolContext) {
    String customerId = String.valueOf(toolContext.getContext().get("customerId"));
    List<OrderInfo> orders = orderService.listByCustomerId(Long.valueOf(customerId));
    // ... 拼成「订单号｜商品｜状态｜金额」的列表返回
}
```

> **为什么不把 customerId 写成 `@ToolParam`**
> 模型没有「你是谁」的概念。一旦写成参数，它只能从对话里抄一个数字，或者干脆**编一个**。
> 抄错不是 bug，是**事故**——把别人的订单展示给了这个客户。
> 所以规则很硬：**凡是「谁在问」这类身份信息，只能走 ToolContext，绝不进工具参数。**

工具描述里**一定要写「不需要任何参数」**。不写的话，模型很可能仍然先反问一句「请提供您的订单号」——它看过太多带单号的工具了。

#### 怎么验证

问一句「我名下有哪些订单？」

- 期望：直接列出 2~3 条，**不追问单号**；
- 右侧AI ACTIVITY 面板出现 `queryMyOrders` 轨迹；
- `args` 是 `{}`（没有参数），说明身份确实是从上下文来的。

#### 坑在哪

- **列表要截断**。默认只返回 10 条，否则一个老客户有 200 单时，prompt 直接被撑爆，还可能超出上下文上限报错。
- **返回给模型的是「文本」，不是对象**。工具方法返回值会被序列化进对话，字段名越短越省 token，但必须让人和模型都能读懂。
- **权限也在这一层做**。既然身份来自上下文，那 `listByCustomerId` 天然只能查到自己——这比在 prompt 里写「不要泄露别人订单」可靠一万倍。

### 7.3 知识库换向量检索：从「字面像」到「意思像」

#### 为什么要做

原来的 `search(keyword)` 是「任一 token 命中就返回」。问「退货运费谁承担」，它会把正文里出现「运费」两个字的《发票开具规则》《会员权益说明》一起捞回来——答案没被带偏，但上下文里塞了三篇无关文章，模型很容易被带跑。

向量检索解决的是**「意思相近但字面不同」**：问「退钱多久到账」，也能命中讲「退款到账时间」的那篇。

#### 先记住两个概念

| 概念 | 干什么 | 类比 |
| --- | --- | --- |
| `EmbeddingModel` | 把一段文字压成一串数字（向量） | 给每句话算一个「语义坐标」 |
| `VectorStore` | 存这些坐标，并支持「给我最像的 K 条」 | 一个按「意思」排序的索引 |

整个链路就四步，**没有魔法**：

```
建索引（启动时一次）
  knowledge_article(enabled=1) → 每篇一个 Document → embed → VectorStore

检索（每次提问）
  问题 → embed → 算余弦相似度 → 取 Top-K → 把原文交给模型
```

#### 关键代码：两个 Bean + 一次 search

```java
@Bean
@Primary                                   // 必须标！见下面的坑
public EmbeddingModel embeddingModel() {
    return new LocalEmbeddingModel();      // 换成 OpenAiEmbeddingModel 就是真语义检索
}

@Bean
public VectorStore vectorStore(EmbeddingModel embeddingModel) {
    return SimpleVectorStore.builder(embeddingModel).build();   // 内存版，够用
}
```

```java
// 检索：把原来的 LIKE 换掉
List<Document> docs = vectorStore.similaritySearch(SearchRequest.builder()
        .query(keyword)              // 用户原话直接进来，不用分词
        .topK(3)                     // 取最像的 3 篇
        .similarityThreshold(0.1)    // 低于这个分就当没查到
        .build());
```

```java
// 建索引：应用起来后做，别拖慢启动和健康检查
@EventListener(ApplicationReadyEvent.class)
public void init() { refresh(); }

public synchronized void refresh() {
    if (!indexedIds.isEmpty()) {
        vectorStore.delete(new ArrayList<>(indexedIds));   // 先删旧的
        indexedIds.clear();
    }
    // 读 enabled=1 的文章 → 每篇一个 Document(id=文章ID, text=标题+正文, metadata=标题/正文/分类)
    vectorStore.add(documents);
}
```

> **「索引是快照」是这一节最重要的一句话**
> `SimpleVectorStore` 里存的是**建索引那一刻**的知识库。你在后台加了一篇文章、删了一条旧政策，向量库里还是老内容。
> 所以 `KnowledgeService` 的 create / update / delete 后面必须跟一次 `refresh()`。
> 很多人写完 RAG 觉得「AI 记性不好、老是引用已下线的政策」，真实原因就在这里——**不是模型笨，是你没告诉它世界变了**。

#### 怎么验证

1. 问「退款一般几天能到账？」→ 命中《退款到账时间说明》，返回文本里带相似度分数。
2. 后台新增一篇《货到付款说明》→ 紧接着问「你们支持货到付款吗」→ 能答出来（说明索引刷新了）。
3. 删掉这篇 → 再问同一个问题 → 回到「知识库中没有找到相关资料，建议转人工」。

#### 坑在哪

- **DeepSeek 没有 `/embeddings` 接口**。很多 starter 会自动配一个指向 `api.openai.com` 的 `EmbeddingModel`，真调过去只会 404。
  所以本工程手写了一个**本地哈希向量**（中文按单字 + 相邻双字，英文按词，384 维、L2 归一化）：能演示完整链路，但**不认识同义词**（「退款」和「退钱」在它眼里是两回事）。要真语义，把这一行换成真实的 embedding 模型即可，`VectorStore` 和检索代码一行都不用改——**这就是接口的价值**。
- **`@Primary` 不能漏**。容器里有两个 `EmbeddingModel` 时，不标主 Bean 会注入到 OpenAI 那个，症状是启动就报 401/404。
- **阈值要跟着模型换**。哈希向量的分值普遍偏低（0.1 左右才捞得到东西）；换成真实 embedding 后，0.6~0.7 才合理。阈值设太高 = 永远「查不到」，设太低 = 什么垃圾都进来。
- **为什么不直接上 `QuestionAnswerAdvisor`**：它会把检索结果**直接拼进 Prompt**，绕过工具层。那样右侧AI ACTIVITY 面板就看不到「这次检索了什么」，也没法在返回里给出处。对**有工具面板**的项目，工具化更合适；纯问答、没有面板的场景，Advisor 更省事。

### 7.4 工具超时与重试：换一个 Bean，全局生效

#### 为什么要做

工具方法就是普通 Java 方法，里面会查库、调第三方接口。数据库一卡、第三方一超时，这轮对话就**一直挂着**——用户盯着打字光标等 30 秒，最后看到「AI 调用失败」。

逐个在 `@Tool` 方法里写 try-catch 有三个问题：啰嗦、容易漏、超时根本 catch 不到（方法卡住了，不会抛异常）。

正确的位置是**框架执行工具的那一层**：`ToolCallingManager`。换掉这个 Bean，所有工具自动受同一套策略管——这就是「横切关注点」该待的地方。

#### 关键代码：装饰器 + Future.get(timeout)

```java
public class ResilientToolCallingManager implements ToolCallingManager {

    private final ToolCallingManager delegate;   // 默认实现，真正干活的
    private final long timeoutMs;

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse chatResponse) {
        Future<ToolExecutionResult> future =
                executor.submit(() -> delegate.executeToolCalls(prompt, chatResponse));
        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            return busyResult(prompt, chatResponse);   // 伪造一条「系统繁忙」的工具返回
        } catch (ExecutionException e) {
            // 失败：读工具重试一次，写工具直接降级
            return busyResult(prompt, chatResponse);
        }
    }
}
```

```java
// 注册：把默认实现包一层
@Bean
public ToolCallingManager toolCallingManager(ToolCallbackResolver resolver,
                                             ToolExecutionExceptionProcessor processor,
                                             @Value("${app.ai.tool.timeout-ms:3000}") long timeoutMs) {
    DefaultToolCallingManager delegate = DefaultToolCallingManager.builder()
            .toolCallbackResolver(resolver)
            .toolExecutionExceptionProcessor(processor)
            .build();
    return new ResilientToolCallingManager(delegate, timeoutMs);
}
```

两个设计取舍，比代码本身更重要：

| 取舍 | 怎么做 | 为什么 |
| --- | --- | --- |
| 超时**不抛异常** | 伪造一条内容为「系统繁忙」的工具返回给模型 | 异常抛出去，整轮对话就断了，用户看到「AI 挂了」；给它一句「系统繁忙」，模型能自己换成「稍后再试或转人工」，体验完全不同 |
| 写工具**不重试** | `createTicket` 这类有副作用的工具，最多执行一次 | 超时**不代表没写成功**。重试很可能落两张工单，客户被回访两次 |

#### 怎么验证

不改代码，用参数把超时压到 1 毫秒起一个实例，问一句物流：

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--server.port=8084 --app.ai.tool.timeout-ms=1"
```

期望：模型回「暂时查不到物流，系统响应超时，建议稍后再试」，**对话没有中断**，HTTP 依然是 200。
如果看到 500 或者 error 事件，说明异常逃出去了。

#### 坑在哪

- **伪造的 tool 响应必须和 `tool_calls` 一一对应**（`id`、`name` 都要对上），否则下一轮请求会被模型服务端以「tool 消息没有对应的 tool_calls」拒掉（400）。这是最容易踩的一个。
- **超时的本质是「我不等了」，不是「它停了」**。`future.cancel(true)` 对正在阻塞的 JDBC 查询**无效**——线程还在跑，只是没人等它的结果。所以数据库连接池要设查询超时，那是另一层的事。
- **线程池要用 daemon 线程**，否则应用关不掉。
- **超时值别拍脑袋**。先看日志里工具的真实耗时（本项目 100~300ms），再设一个 3~5 倍的余量。设 1 秒会把正常的慢查询也砍掉。

### 7.5 流式「停止生成」：让 Disposable 找得回来

#### 为什么要做

用户看到回答跑偏了，只想重问一句。但流不会停——模型继续吐字，token 继续烧，而前端已经不要了。
更糟的是：用户直接关掉页面，你还以为这轮正常结束了。

#### 难点在哪

`Disposable`（订阅句柄）是 `chatStream()` 方法里的**局部变量**。前端点「停止」时，HTTP 请求是**另一个线程、另一次请求**，手里只有一个 `traceId`。
所以要有一张登记簿：`traceId → (emitter, disposable, 收尾动作)`。

```java
public record StreamSession(SseEmitter emitter, Disposable disposable, Runnable onCancel) {}

private final Map<String, StreamSession> sessions = new ConcurrentHashMap<>();

// 发流时登记
sessions.put(traceId, new StreamSession(emitter, disposable, () -> {
    // 收尾：把已生成的部分落库、补一条 canceled 事件、关流
}));

// 取消：另一个线程按 traceId 找回来
public boolean cancel(String traceId) {
    StreamSession s = sessions.remove(traceId);
    if (s == null) return false;          // 已经结束了 → 幂等，不报错
    s.disposable().dispose();             // 停上游：不再有 delta
    s.onCancel().run();                   // 收尾
    return true;
}
```

取消时服务端要做四件事，缺一件就会出问题：

| 步骤 | 做什么 | 漏了会怎样 |
| --- | --- | --- |
| 1 | `disposable.dispose()` | 模型继续生成，token 照扣 |
| 2 | 把**已生成的部分**落库 | 屏幕上有一半，翻历史却没有这条 |
| 3 | 在同一条 SSE 上补 `canceled` 事件，再关流 | 前端一直转圈，不知道已经结束了 |
| 4 | 从登记簿 `remove` | Map 只增不减 → 内存泄漏 |

#### 怎么验证

```bash
# 1) 发一个会长篇大论的问题，把 SSE 输出重定向到文件
curl -N -X POST http://localhost:8080/api/chat/stream -H "Content-Type: application/json" \
  -d '{"customerId":1,"message":"请详细介绍你们的售后服务流程，分四类写，越详细越好"}' > sse.out

# 2) 另开一个终端，从文件里取出 traceId，调用取消
curl -X POST http://localhost:8080/api/chat/stream/tr-xxxxxxxx/cancel
```

期望：`cancel` 返回 `true`；`sse.out` 的 `delta` 立刻停止增长，尾部出现 `event: canceled`；数据库里那条 assistant 消息是「半截」的。
再点一次取消，返回 `false`——**幂等**，不该报错。

#### 坑在哪

- **key 用 `traceId`，不要用 `conversationId`**。同一会话可能同时跑两轮流（用户手快点了两次），conversationId 会互相覆盖。
- **正常结束、异常、超时、客户端断开，四个出口都要 `remove`**。少写一个，这张表就只增不减。
- **`done` 和 `canceled` 互斥**，前端只能收尾一次，否则统计会被算两次。
- **这只是「前端不用了」级别的停止**。想做到「账单也立刻停」，得靠模型服务端支持 abort，或者干脆用更短的 `max-tokens`。

### 7.6 回复质量评测脚本：改完敢说「没变差」

#### 为什么要做

调 prompt 是最容易自我欺骗的活儿：改一句话，这个问题答好了，你很高兴；另外三个问题悄悄变差了，你根本发现不了。
**没有评测集，所有的「优化」都只是手感。**

#### 关键做法：问题 + 期望关键词

每条用例只关心**事实有没有说对**，不关心语气、长度、格式：

```json
{
  "id": 5,
  "question": "七天无理由退货，运费谁承担？",
  "expectAny": ["客户承担", "买家承担"],
  "note": "知识库原文：非质量问题的退货运费由客户承担"
}
```

跑批脚本读这个 JSON，逐条问、逐条判、最后算命中率：

```bash
node tools/eval/run-eval.mjs --base http://localhost:8080                # 20 条全跑
node tools/eval/run-eval.mjs --only 5,6,15                              # 只跑几条，调试用
node tools/eval/run-eval.mjs --mode stream --threshold 0.9              # 走 SSE，低于 90% 退出码 1
```

最后那条 `--threshold` 是重点：**它让评测能挂到 CI 上**。改了 prompt、换了模型，流水线跑一遍，通过率掉了就直接失败，而不是等用户来投诉。

#### 怎么验证

先跑一次全绿（本项目当前 20/20，平均约 2 秒一条），然后故意把 system prompt 里「不确定就转人工」删掉，再跑一次——你应该看到通过率下降。那一刻你就理解它值钱了。

#### 坑在哪

- **关键词必须来自真实知识库原文**。凭印象写「退款 3 天到账」，而库里写的是「1~3 个工作日」，就会误判。
- **只查事实，不查措辞**。把「请」「您」这类礼貌词写进期望，改一句文案就能让评测变差，那测的就不是质量了。
- **每跑一次都会新建会话**。脚本要能自动清理（本项目跑完会自动 DELETE，加 `--keep` 才保留），否则左侧会话列表会被刷满。
- **通过率高 ≠ 好用**。它只能证明「没有明显说错」，证明不了「用户满意」。真正上线还要看人工抽检和差评率。

### 7.7 六个改造串起来看

做完这六件事，同一个 Agent 的性质就变了：它从「一个能聊天的 Demo」变成了「一个可以说清楚成本、控得住故障、改得动、停得下的系统」。

| 改造 | 解决什么问题 | 代码落在哪 | 不做会怎样 |
| --- | --- | --- | --- |
| token 统计 | 成本不可见 | `AgentService` + `chat_message` 三列 | 月底账单出来才知道贵，还不知道贵在哪一轮 |
| 查我的订单 | 模型猜身份 | `TicketTools#queryMyOrders` | 用户必须背单号；模型编 ID 会串号，属于事故 |
| 向量检索 | 关键词匹配太笨 | `ai/rag/` 与 `knowledge/KnowledgeVectorService` | 问「退钱」答不出「退款」，问「运费」捞回一堆无关文章 |
| 超时与重试 | 一个慢查询拖死一轮 | `ai/ResilientToolCallingManager` | 数据库一卡，用户等 30 秒看到「AI 调用失败」 |
| 停止生成 | token 烧给不要的答案 | `ai/StreamSessionRegistry` | 用户关了页面，模型还在写，钱照扣 |
| 评测脚本 | 改 prompt 靠手感 | `tools/eval/` | 修好一个问题、弄坏两个，还看不出来 |

> **还差什么才算真上线？**
> 这一篇覆盖的是「应用内」的工程化。剩下的是「应用外」的：**限流与配额**（防单个用户刷爆）、**多实例下的会话归属**（sticky session 或把记忆彻底外置）、**记录增量落库与补偿**（中途崩溃不留半条数据）、**人工兜底入口**（AI 搞不定时一键转人工）。
> 这些不在 Spring AI 的范围内，但少了它们，前面做的都白做。

---

## 附 A：六个台阶和你项目 TODO 的对应关系

你现在这个 `cs-agent` 工程，其实就是把这 6 级拆成了 7 个 TODO。学的时候对照着来：

| 台阶 | 你项目里的位置 | 搜什么 |
| --- | --- | --- |
| 1 | `AgentService#chat` | `TODO 学习点 ②` |
| 2 | `AiConfig#chatClient`（system + memory） | `TODO 学习点 ①` |
| 3 | `TicketTools#queryOrder` / `#searchKnowledge` | `TODO 学习点 ⑤ ⑥` |
| 4 | `TicketTools#createTicket`（多步：查→判断→建单） | `TODO 学习点 ⑦` |
| 5 | `AgentService#analyze` | `TODO 学习点 ④` |
| 6 | `AgentService#chatStream` | `TODO 学习点 ③` |

建议做法：**每看完一级，只改对应的那一个 TODO，改完立刻用前端验证**。不要一次改完再运行。

进阶篇那六个工程化改造，对应的是 `docs/04` 的「第 6 阶段作业」，代码位置如下：

| 改造 | 代码落在哪 | 对应作业 |
| --- | --- | --- |
| token 统计 | `AgentService#chat` / `#chatStream`、`ai/vo/TokenUsageVO` | ⑤ |
| 查我的所有订单 | `TicketTools#queryMyOrders`、`AgentService#toolContext` | ③ |
| 向量检索 | `config/RagConfig`、`knowledge/KnowledgeVectorService`、`ai/rag/LocalEmbeddingModel` | ② |
| 超时与重试 | `ai/ResilientToolCallingManager`、`AiConfig#toolCallingManager` | ④ |
| 停止生成 | `ai/StreamSessionRegistry`、`ChatController` 的 `/cancel` | ⑦ |
| 评测脚本 | `tools/eval/cases.json`、`tools/eval/run-eval.mjs` | ⑥ |
| 记忆落库（第 2 级的进阶） | `AiConfig#chatMemory(ChatMemoryRepository)` | ① |

---

## 附 B：报错对照表

| 你看到的 | 大概率原因 | 去哪儿看 |
| --- | --- | --- |
| `No qualifying bean of type 'ChatClient.Builder'` | 没引 starter，或 `spring.ai.chat.client.enabled=false` | pom.xml |
| `401 Authentication Fails` | Key 无效 / 复制时带了空格 | 环境变量 |
| `404 model not found` | 模型名写错（如 `deepseek-chat` 写成 `deepseek`） | application.yml |
| `429` / 余额不足 | 欠费或限流 | 平台控制台 |
| AI 不调工具 | description 太模糊 / 没 `.tools()` | 打开 `org.springframework.ai` debug 日志 |
| 工具报了异常但 AI 说"成功了" | 工具里 try-catch 吞了异常 | 检查工具内部 |
| 返回的枚举值不在字典里 | 字段描述没列可选值 | `@JsonPropertyDescription` |
| 流式输出卡住不结束 | 前端 SSE 没处理 `complete` | 前端 chat.js |
| AI 引用已经删掉的政策 / 答非所问 | 向量索引还是旧的（快照没刷新） | 调一次知识库写接口，或重启 |
| `Table 'SPRING_AI_CHAT_MEMORY' doesn't exist` | `initialize-schema` 还是默认的 `embedded` | application.yml |
| 注入 `EmbeddingModel` 时报 401 / 404 | 本地 Bean 没标 `@Primary`，注入到了 OpenAI 那个 | `RagConfig` |
| 工具莫名返回「系统繁忙」 | 超时时间设太小，或工具真的慢 | `app.ai.tool.timeout-ms` |
| `usage` 一直是 `null` | 流式没开 `stream-usage`；或该模型不返回 usage | application.yml |
| 点「停止」返回 `false` | 这一轮已经生成完了（或 traceId 不对） | 正常现象，接口是幂等的 |

---

## 附 C：术语对照（看官网时不用来回查）

| 英文 | 中文 | 一句话 |
| --- | --- | --- |
| Tool Calling / Function Calling | 工具调用 / 函数调用 | 让模型能"点菜" |
| `ToolCallback` | 工具回调 | 工具的运行时代表，三种定义方式都产出它 |
| `ToolDefinition` | 工具定义 | 发给模型的三件套：名字、描述、参数 schema |
| `ToolCallingManager` | 工具调用管理器 | 1.1 里负责执行工具、拼历史、再发请求 |
| Advisor | 顾问 / 中间件 | 在请求前后插逻辑 |
| Chat Memory | 会话记忆 | 给模型看的上下文 |
| Structured Output | 结构化输出 | `.entity()`，输出可落库的对象 |
| RAG | 检索增强生成 | 先查资料再回答（第 3 级的进阶版） |
| Hallucination | 幻觉 | 模型编造事实，靠工具和 prompt 抑制 |
| Embedding | 向量化 | 把一段文字压成一串数字，语义越近数字越近 |
| `VectorStore` | 向量库 | 存这些数字，并支持「给我最像的 K 条」 |
| Top-K | 取前 K 条 | 检索返回几篇，本项目默认 3 |
| Usage / Token | 用量 / 计费单位 | prompt、completion、total 三个数，就是账单口径 |
| SSE | 服务器推送事件 | `text/event-stream`，流式输出走的就是它 |

---

## 附 D：官方原文地址（1.1 版）

- Chat Client：`https://docs.spring.io/spring-ai/reference/1.1/api/chatclient.html`
- Tool Calling：`https://docs.spring.io/spring-ai/reference/1.1/api/tools.html`
- Chat Memory：`https://docs.spring.io/spring-ai/reference/1.1/api/chat-memory.html`
- Advisors：`https://docs.spring.io/spring-ai/reference/1.1/api/advisors.html`
- Structured Output：`https://docs.spring.io/spring-ai/reference/1.1/api/structured-output-converter.html`
- Embeddings：`https://docs.spring.io/spring-ai/reference/1.1/api/embeddings.html`
- Vector Databases：`https://docs.spring.io/spring-ai/reference/1.1/api/vectordbs.html`

> 注意把 URL 里的 `1.1` 留着。去掉版本号会跳到 2.0，写法不一样。

---

## 最后：一张图记住全部

```
        ┌─────────────────────────────────────────────┐
        │  Agent = 模型 + 工具 + 循环                  │
        └─────────────────────────────────────────────┘

  第1级   ChatClient.prompt().user().call().content()
            └─ 会说话

  第2级   + defaultSystem（人设）
          + MessageChatMemoryAdvisor（记事本）
            └─ 有身份、记性

  第3级   + @Tool（一双手）
          + .tools(...)
            └─ 能查真实数据

  第4级   + 循环（Spring AI 自动跑）
            └─ 会连续做多步

  第5级   + .entity()
            └─ 产出能存库的对象

  第6级   + .stream() / toolContext / returnDirect
            └─ 能给用户看、能接进工程

  ────────────────────────────────────────────────
  进阶篇   「能跑」和「敢上线」之间，就这六件事：

    token 统计    → 成本看得见           .chatResponse() 的 usage
    查我的订单    → 身份不问模型         toolContext("customerId")
    向量检索      → 「意思像」代替「字面像」 EmbeddingModel + VectorStore
    超时与重试    → 慢查询不再拖死一轮   ToolCallingManager 装饰器
    停止生成      → 不要了就别再烧钱     Disposable + traceId 登记簿
    评测脚本      → 改完知道有没有变差   20 条用例跑批

  ────────────────────────────────────────────────
  每一步都只加一个东西。卡住时，回到上一步确认它还正常。
```

---

**下一步**：打开 `docs/04-学习路线与实现指引.md`，从第 1 阶段开始动手。
把 `AiConfig#chatClient` 那 3 行补上，然后问一句"我的订单 SO20261105001 到哪了"——
右侧AI ACTIVITY 面板出现 `trackLogistics` 轨迹的那一刻，就是你真正看懂 Agent 的时候。
