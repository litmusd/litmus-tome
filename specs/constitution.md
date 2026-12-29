# 架构与职责边界

## 1. 项目定位与双形态结构

* **独立可复用项目**：`litmus-tome` 是独立的双端 Fabric 玩法 Mod（目标 Minecraft 1.19.4，Java 17，`modId = litmus_tome`，包名 `dev.litmus.tome`），内部通过有界异步线程池与 JDBC 连接池**直接连接 PostgreSQL**，不依赖 `litmus-server`、`litmus-engine` 或 `litmus-controller` 即可独立运行。
* **强制双端安装（兼容 Carpet 假人）**：真人玩家通过 `ServerLoginNetworking` 登录握手校验兼容客户端版本，**未安装兼容客户端 Mod 直接拒绝进服**；Carpet 假人（`EntityPlayerMPFake`）不走真实网络登录握手，通过服务端 API 直接使用，不受客户端握手拦截。
* **单向可选暴露**：`litmus-tome` 仅通过自身 `fabric/api/` 暴露不含任何 Litmus 专属类型的稳定公开接口，由 `litmus-server` 侧在运行期可选发现并桥接；`litmus-tome` 零反向依赖 `litmus-server`。
* **双形态载体**：

  1. **角色随身个人笔记（Accessory，非物品）**：挂在每个玩家与 Bot 身上，无合成、无掉落、不占背包槽位（数据模型与 GUI 架构提前预留，业务细节在 Phase 4 展开）。
  2. **独立物品书（Item Book，物理实体）**：接管并替代 Minecraft 原版书与笔（`Items.WRITABLE_BOOK`）与成书（`Items.WRITTEN_BOOK`）的正文存储与交互，物理存在于游戏世界中（可持有、存箱、置讲台、放书架、转手与损毁）。
* **细粒度能力声明**：面向外部协议按能力拆分声明——`tome.item_book.v1` 与 `tome.notebook.v1`，使上层可明确区分独立物品书与随身个人笔记的可用状态。
* **Generic Mod 与职责边界**：`litmus-tome` 底座本身不理解职业、硬门控、专业知识或个人经验等 Litmus 业务概念，也**不内置 Bot 耗时读条**；只提供通用的**三级纯文本树存储、物理访问门控、分页传输与字符数元数据**。Bot 读写与抄书的游戏时间成本归 Bot 执行层（`litmus-engine`）按 Bot 自身能力限制统一管理。

## 2. 核心设计不变量

1. `litmus-tome` 是独立玩法 Mod，脱离 `litmus-server` 仍可提供完整书籍读写能力，且对 `litmus-server` 零编译/运行依赖。
2. 保留原版 `Items.WRITABLE_BOOK` 与 `Items.WRITTEN_BOOK` 注册对象，仅通过事件与窄范围 Thin Mixin 接管行为，绝不篡改冻结注册表。
3. **PostgreSQL 是受管书正文、正式书名、签名与编辑状态的唯一权威**；ItemStack 只携带极简 `book_id`、可能过期的展示投影元数据及必要兼容占位数据，绝不保存大正文。
4. 在受支持的正常生存玩法路径内，独立书籍创建与显式抄写均分配唯一 UUID `book_id`，普通物品移动保持原 ID；抄书采用**纯文本深拷贝并分配新** `book_id`，禁用原版工作台克隆配方。创造模式复制、外部 Mod 非法复制、管理员回档与物品复制漏洞不属于唯一性保证范围。
5. 可编辑书按 `book_id` 在**整书单事务**内异步原地更新 PostgreSQL（统一校验并递增 `books.version`）；定稿成书置为只读不可再编辑。
6. 所有物品书目录与正文访问均由 **Minecraft 服务端**做最终物理裁决；`book_id` 仅是数据定位符，不等于访问凭证。
7. 首版仅允许**直接持有者**（自身背包，不强制手持）编辑、定稿与抄写物品书。
8. Bot 查询书（打开、层级跳转、翻阅正文）、写入与抄书的游戏时间成本由 `litmus-engine` 按服务端单调 Tick 执行（基于 `litmus-tome` 提供的字符数元数据），且禁止通过全局向量索引、全局搜索或无校验缓存绕过物理访问规则。
9. 任何数据库操作都不得阻塞 Minecraft 服务端主线程或急停安全控制路径；所有运行时状态均绑定到 `MinecraftServer` 实例，严禁使用可变全局单例。

## 3. 模块分层、运行生命周期与全链路路径

### 3.1 代码结构（Gradle Kotlin DSL + Loom `splitEnvironmentSourceSets`）

```text
litmus-tome/
├── core/                       # 纯 Java 17：三级书领域模型、BookService、容量与字节校验规则、存储端口（零 MC/Fabric/JDBC 依赖）
├── storage-postgres/           # PostgreSQL JDBC + HikariCP、事务、内置版本化 SQL Migration、操作回执、有界异步线程池
└── fabric/
    ├── src/main/               # 公共与服务端（绝不导入客户端类）
    │   ├── api/                # TomeApi：对外稳定公开接口（能力声明、轻量书头读取、离散命令与会话失权回调，零 Litmus 专属类型）
    │   ├── adapter/            # BookCarrierAdapter：隔离 1.19.4/1.20.1 NBT 与 1.20.5+/1.21.x Data Components
    │   ├── runtime/            # TomeServerRuntime：绑定 MinecraftServer 生命周期（配置、连接池、执行器、会话表）
    │   ├── server/             # 物理访问守卫、BookSession/DraftSession、槽位代际与保存保护、原版包/克隆配方拦截、讲台适配
    │   └── net/                # C2S/S2C 分页 Custom Payload 协议与登录版本强校验
    └── src/client/             # 客户端阅读器与三级结构编辑器 GUI（单节保存、本地草稿、抄写按钮、讲台取书）、Tooltip 扩展、快捷键
```

* **依赖打包策略**：通过 Fabric Loom `include` 打包 PostgreSQL JDBC Driver 与 HikariCP；Carpet 仅声明为 `modCompileOnly` 与开发期 `modRuntimeOnly`；绝不打包 Minecraft/Fabric 已提供的 SLF4J 或 Netty。

### 3.2 运行时生命周期、配置与存档隔离

* **实例级** `TomeServerRuntime`：随 `SERVER_STARTING` 为当前 `MinecraftServer` 实例创建独立运行时，随 `SERVER_STOPPING` 关闭会话、执行器与连接池，杜绝单人集成服切档状态泄漏或迟到异步回调跨服污染。
* **服务端配置与密钥边界**：仅在逻辑服务端读取 `config/litmus-tome.json`（JDBC URL、Schema、连接池与异步队列参数），数据库密码支持环境变量 `LITMUS_TOME_DB_PASSWORD` 覆盖，绝不下发客户端、绝不写入 NBT 或日志。
* **多存档防串库隔离**：每个存档绑定独立 PostgreSQL Schema，并在存档目录记录 `world_uuid` 与数据库内 `tome_meta.world_uuid` 启动校验一致，防止测试世界误连污染正式库。
* **PG 不可用保护（fail-closed）**：数据库不可用时保留对受管书的原版写入/克隆拦截，拒绝依赖数据库的新建、编辑、定稿、抄写与读取，绝不降级放行原版写入或把受管书当成 `BLANK`。

### 3.3 人类玩家与 Bot 统一路径与四层分工

```text
人类玩家：Fabric Client GUI ↔ 分页 Custom Payload ↔ MC Server (litmus-tome) ↔ Async DB Worker ↔ PostgreSQL
Bot：     LLM → Controller(记忆/预算) → Engine(单动作槽/Tick耗时/急停) → litmus-server(可选桥接) → litmus-tome(TomeApi/物理裁决) ↔ Async DB Worker ↔ PostgreSQL
```

| 层   | 职责边界 |
|:----|:-----|
| `litmus-tome` | 3 级纯文本书 PG 存储、乐观锁与深拷贝、原版书/讲台/克隆拦截、物理访问与 `BookSession`、分页通信与人类 GUI、登录版本强校验、`fabric/api/` 暴露（**不内置 Bot 耗时读条**） |
| `litmus-server` | 运行期可选发现 `litmus-tome`，在 20Hz `ItemStackState` 与 `inventory_hash` 中透传轻量书头投影（`book_id / title / author / state`），转发离散书籍命令与 `BOOK_ACCESS_LOST` 事件，**绝不查库、不持 DB 凭证** |
| `litmus-engine` | 承担 Bot 读写与抄书的服务端单调 Tick 耗时（`RUNNING` 等待期监听 Reflex、急停、20Hz 背包变化与 `BOOK_ACCESS_LOST`），计时完成后进入 `COMMITTING` 发起真正书籍请求 |
| `litmus-controller` | 精确/探索查书预算、Part 1 / Part 2 业务边界、长期记忆与“先写书再淘汰”策略 |

## 8. 异步线程模型与跨版本适配

* **MC 服务端异步模型**：`MC Main Thread → 不可变请求 → Bounded Executor → HikariCP JDBC Pool → PostgreSQL → 不可变结果 → MinecraftServer.execute(...)`。严禁主线程阻塞等 DB，严禁 `CallerRunsPolicy` 回退到主线程执行，队列满时快速返回 `BOOK_BUSY`；异步回调回主线程前校验 `server_instance` 与玩家实例有效性。首版不引入正文缓存，后续如有性能需求再按 `(book_id, version)` 评估。
* **跨 MC 版本策略**：`core/` 零 Minecraft 依赖；Fabric 适配层从第一天即通过 `BookCarrierAdapter` 隔离载体数据读写（1.19.4 / 1.20.1 走 NBT，1.20.5+ / 1.21.x 走 Data Components），尽量将跨版本差异限制在 Fabric 适配层（GUI、网络包、Thin Mixin 与讲台交互按版本复核适配），核心领域模型与数据库保持稳定。

## 验收补充

启动两个存档，依次验证不同 world_uuid、同一 Schema 误用、停服后迟到回调。误用时拒绝书籍服务，旧结果不得交付给新玩家实例。压满执行队列后请求应立即返回 BOOK_BUSY，主线程仍能处理急停。
