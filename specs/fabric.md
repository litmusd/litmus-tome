# 交互、命令与物理访问

## 6. Fabric 兼容策略、领域命令、物理门控与人类 GUI

### 6.1 原版接管、登录校验与方块兼容

* **登录版本强校验**：通过 `ServerLoginNetworking` 校验客户端已安装兼容版本的 `litmus-tome`，未安装或协议版本不匹配直接拒绝进服；Carpet `EntityPlayerMPFake` 不走真实登录握手，直接通过 `TomeApi` 在服务端操作。
* **完整关闭原版写入与克隆路径**：服务端拦截空白书、受管书与 `LEGACY` 书的原版 `BookUpdateC2SPacket` 写入/签名；禁用涉及任何受管书（含出现在副材料槽的受管可编辑书）的 `BookCloningRecipe`。
* **显式双槽抄写动作** `copy_book(source_slot, blank_slot, mode)`：要求原书与真正空白的书与笔（强制校验 `count == 1`）均在操作者直接背包内，完成时校验槽位代际并**原位替换目标空白书槽位**（避开背包满问题）。
  * `mode = PRESERVE`（默认）：副本保留原书编辑/定稿状态（`editable → editable`、`signed → signed` 保留原签名背书并记录抄写来源）；
  * `mode = AS_DRAFT`：从定稿书或可编辑书创建 `editable` 副本，清除有效签名，仅由服务端写入不可伪造的 `copied_from_book_id` 与 `copied_from_version`，满足可编辑副本独立演化。
* **讲台、雕纹书架与末影箱**：
  * **讲台**：保留放取、掉落、存档、多读者独立阅读进度与服务端取书能力，首版简化比较器信号（无书 `0`，有书 `1`，按受管书单独验证，绝不在比较器计算或区块加载路径查库）；书被取走后立即使该讲台所有阅读会话失效并通知客户端关闭界面。
  * **雕纹书架**：仅作物理存储，须先取书再读。
  * **末影箱**：仅在已真实打开、`ScreenHandler` 有效且 `canUse()` 成立时视同已打开容器，允许只读浏览，禁止直接编辑、定稿或抄写；严禁绕过容器打开状态直读末影箱库存。

### 6.2 完整领域命令集与分页通信

人类客户端（Custom Payload）与 Bot（`TomeApi`）共用同一套服务端 `BookService` 命令集；所有目录与正文通信均**分页传输**，天然避免超出 MC 1.19.4 C2S 32KB 单包限制（若未来放宽单节字数，网络层按页分片重组，不改变数据库整节纯文本存储）：

| 类别  | 命令  | 关键参数与语义 |
|:----|:----|:--------|
| 会话与浏览 | `open_book(source)` | `source = inventory_slot \| open_container_slot \| lectern_pos`；受管书建 `BookSession`，空白书建 `DraftSession`；返回 `session_id, book_id(或 draft), version, header(含 total_chars), parts 首屏` |
|     | `enter_part(session, part_id)` / `enter_chapter(session, chapter_id)` | 返回下一级首屏目录（每项附带 `char_count` 供 Engine 估算阅读耗时） |
|     | `list_directory_page(session, scope, page, page_size≤10)` | 按 `(version, seq)` 分页，返回 `items, page, total_pages, has_more` |
|     | `read_section(session, section_id, offset, limit≤1024)` | 按 Unicode 码点分页切片，返回 `content, offset, next_offset, total_chars, has_more` |
|     | `close_book(session)` | 立即释放服务端内存会话 |
| 编辑与目录 | `rename_book(session, title)` | 修改正式书名（需 `expected_version` 与 `editable`） |
|     | `write_section(session, section_id, mode, text, title?, summary?)` | `mode = REPLACE \| APPEND`（支持人类整节保存与 Bot 低成本追加） |
|     | `manage_outline(session, op)` | 5 种原子操作：`CREATE_NODE`、`UPDATE_NODE(title/summary)`、`REORDER_SIBLINGS`、`MOVE_NODE`（同书跨父级移动）、`DELETE_NODE`（**首版默认拒绝删除非空 Part/Chapter，防止误删**） |
| 生命周期 | `sign_book(session, final_title?)` | 可确认/修改最终书名，锁定只读、`signed_by`、`author_name` 与 `signed_at`，主线程转为 `WRITTEN_BOOK` |
|     | `copy_book(source_slot, blank_slot, mode)` | `mode = PRESERVE \| AS_DRAFT`，双槽均须在直接背包内且空白槽 `count == 1` |
|     | `import_legacy_book(slot)` | 过滤原版 `LEGACY` 书 JSON 富文本事件后按页/长度导入为 `默认 Part → 默认 Chapter → Section` 列表，原位替换为新 `MANAGED` 可编辑书 |

### 6.3 物理来源绑定、会话与 `TomeApi` 边界

* **数据库隔离边界**：若 `litmus-tome` 与 Controller 复用同一 PostgreSQL 实例，必须使用独立数据库/Schema、独立角色与独立迁移，严禁外部进程直接跨表读取书籍正文。
* **轻量会话（**`BookSession`**）与版本失效**：仅存服务端内存，绑定 `server_instance`、`player_instance`、物理来源、`book_id` 与 `expected_version`，**本身不赋予持续访问权**。每次查询在同一读快照内校验版本，版本变化立即返回 `BOOK_VERSION_CONFLICT`（自身写入成功后推进会话版本并清空旧分页游标）；每次操作及运行期按 Tick 复核物理可达性（容器 `ScreenHandler` 身份、槽位与 `canUse()`），物理失权、关箱、死亡或切维度时立即销毁会话并推送 `BOOK_ACCESS_LOST`。
* **首版访问矩阵**：
  * **浏览目录 / 跳转 / 翻阅正文**：自身背包（不强制手持）、已打开容器（含已打开末影箱）、讲台（雕纹书架不允许）。
  * **编辑 / 定稿 / 抄写 / 旧书导入**：**仅限自身直接持有（自身背包，不强制手持）**。
* `TomeApi` **暴露契约（给** `litmus-server` **可选桥接）**：
  * `capabilities()`：返回当前实际可用能力集（如 `tome.item_book.v1`）；
  * `readHeader(ItemStack)`：纯读本地 NBT 返回轻量头投影，供 `litmus-server` 写入 20Hz `ItemStackState` 与 `inventory_hash`（严格区分 `inventory_hash`、`slot_generation` 与 `books.version`）；
  * 离散命令执行接口与 `BOOK_ACCESS_LOST` 会话失权事件回调。
* **标准业务错误码**：`BOOK_NOT_FOUND`、`BOOK_NOT_MANAGED`、`BOOK_ACCESS_LOST`、`BOOK_SESSION_EXPIRED`、`BOOK_SOURCE_CHANGED`、`BOOK_VERSION_CONFLICT`、`BOOK_READONLY`、`BOOK_CAPACITY_EXCEEDED`、`BOOK_INVALID_BLANK`、`BOOK_NODE_NOT_EMPTY`、`BOOK_STORAGE_UNAVAILABLE`、`BOOK_BUSY`，提交结果不明统一对齐 `OUTCOME_UNKNOWN`。

### 6.4 人类玩家 GUI 交互设计

* **单节显式保存 + 即时目录操作**：左侧可折叠目录树（`Part / Chapter / Section`）+ 右侧正文阅读/编辑区 + 顶栏（正式书名、状态标签、动作按钮）。客户端同一时间只维护一个活动脏 Section 草稿，支持 `Ctrl+S` 保存当前节；切节、改目录、关闭界面或定稿前若存在未保存修改，统一弹窗 `[保存并继续 / 放弃修改 / 取消]`；目录增删改排点击即提交原子请求；保存失败或版本冲突保留本地草稿不丢输入。
* **人类抄书入口**：直接在阅读/编辑 GUI 顶栏提供 **「抄写副本」** 按钮（支持选择 `原样复制` / `抄为草稿`）。点击后服务端优先检查副手、其次扫描背包找第一本 `BLANK` 书与笔，直接调用 `copy_book(source_slot, blank_slot, mode)`；无空白书时按钮置灰提示。
* **讲台阅读与取书**：右键有受管书的讲台打开只读阅读界面，顶栏保留原版 **「取走书」** 按钮（走服务端物理权限校验）。
* **Tooltip 扩展**：纯读 ItemStack 本地 NBT 投影，显示正式书名、作者、`[草稿]` / `[已定稿]`（旧书显示 `[原版旧书 - 可导入]`，损坏显示 `[书籍数据异常]`），绝不查库。
* **随身个人笔记入口预留（Phase 4）**：客户端预留快捷键/界面入口，复用同一套阅读/编辑 GUI 组件，仅后端切换至 `carrier_type = personal_notebook`。

## 验收补充

- 在打开的箱子里读书，关箱时仍有分页请求在途。销毁会话并通知失权，迟到的正文不得下发。重新开箱应创建新会话。
- 在第 1,024 个码点放置 😀，拼接两次读取应还原原文。若两次读取间另一个玩家完成写入，第二次读取只返回版本冲突。
- 满背包抄写定稿书，分别检查两种模式的署名与可编辑性。只有指定空白槽被替换，原书与副本的所有节点 ID 均不相同。
