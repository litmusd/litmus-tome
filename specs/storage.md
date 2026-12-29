# 存储与一致性

## 5. 数据库 Schema、事务一致性与容量参数（PostgreSQL `litmus_tome`）

### 5.1 核心表设计（全部主/子节点 ID 为 UUID）

1. `books`（书籍主表，预留随身笔记复用）：`book_id (PK, UUID)`, `carrier_type ('item_book' | 'personal_notebook')`, `owner_id (UUID, nullable; 物品书为 NULL，随身笔记绑角色 UUID)`, `creation_operation_id (UNIQUE)`, `title`, `author_name`（展示名快照）, `state ('editable' | 'signed')`, `created_by_type/id`, `editor_type/id`, `signed_by_type/id`, `signed_at`, `copied_from_book_id`, `copied_from_version`, `part_count`, `chapter_count`, `section_count`, `total_chars`, `version`（乐观锁）, `created_at`, `updated_at`。
2. `book_parts`（顶层分区）：`part_id (PK, UUID)`, `book_id (FK)`, `seq`, `title`, `UNIQUE(book_id, seq)`, `UNIQUE(book_id, part_id)`。
3. `book_chapters`（一级 Index）：`chapter_id (PK, UUID)`, `book_id`, `part_id`, `seq`, `title`, `summary`, `FOREIGN KEY(book_id, part_id) REFERENCES book_parts(book_id, part_id)`, `UNIQUE(part_id, seq)`, `UNIQUE(book_id, chapter_id)`。
4. `book_sections`（二级 Index + 纯文本正文）：`section_id (PK, UUID)`, `book_id`, `chapter_id`, `seq`, `title`, `summary`, `content`（纯文本）, `updated_at`, `FOREIGN KEY(book_id, chapter_id) REFERENCES book_chapters(book_id, chapter_id)`, `UNIQUE(chapter_id, seq)`。
5. `operation_receipts`（轻量操作回执表）：`(operation_id PK, book_id, resulting_version, outcome, created_at)`，支撑重复提交幂等与 `OUTCOME_UNKNOWN` 结果反查。
6. `tome_meta`（元数据表）：记录 `schema_version` 与 `world_uuid`，用于启动期自动迁移校验与存档防串库校验。

* 复合外键从数据库层彻底杜绝跨书引用；目录重排事务中须先避开临时 `seq` 唯一键冲突。

### 5.2 整书单事务、一致性读快照与深拷贝

* **整书单事务写**：任何目录增删改排、书名/标题/摘要/正文修改、容量核算与定稿，均须在**同一 PG 事务内锁定** `books` **主行并校验预期** `version` **与** `state = editable`，统一递增 `version`；严禁子表绕过主表独立修改。
* **一致性读快照（首版不做正文缓存）**：PostgreSQL 默认 `READ COMMITTED` 下同一事务的多条 SQL 并不共享读快照；所有“校验 `version` + 读取目录或正文”操作均采用 `REPEATABLE READ READ ONLY` **事务或单条联表 SQL**，杜绝跨版本拼接正文。首版不引入正文缓存，优先保证实现简单与零陈旧风险。
* **一致性深拷贝（**`copy_book`**）**：在同一 PG 事务内先锁定原书 `books` 主行并校验预期版本，再读取全部 4 张表深拷贝，重新分配所有 `part_id / chapter_id / section_id` 并重建父子引用。

### 5.3 容量、节点上限、传输预算与配套备份

* **容量与结构上限**（跨端统一以 Unicode 码点计玩法容量，UTF-8 字节限网络传输上限）：
  * 单书总容量 `50,000` 码点（正式书名 + 各级标题 + 摘要 + 正文合计）、单 `Section` 正文上限 `5,000` 码点（且单节正文 UTF-8 ≤ `24 KiB`，预留协议头空间）；
  * 结构节点上限：`max_parts = 16`、`max_chapters = 100`、`max_sections = 300`（并设单父节点子节点上限），防止大量空节点膨胀；
  * 书名与各级标题 `64` 码点、Chapter/Section 摘要 `160` 码点；
  * 单次正文读取分页上限 `1,024` 码点（支持按偏移续读）、目录单次分页返回最多 `10` 条且受单页总码点/字节预算限制；`list_parts` 同步受分页或小上限约束。
* **物理销毁与配套备份语义**：
  * 物品消失即游戏内永久不可达，**首版禁止按“久未访问时间”定时删库**；
  * MC 世界存档与 PostgreSQL 须支持同一恢复点的配套备份（首版允许维护窗口内暂停写入、排空在途事务后备份）；单边恢复不保证时间一致性，缺失引用进入 `BROKEN` 且禁止自动补建空白书。

## 验收补充

- 用 5,000 个 😀 验证正文计数为 5,000 码点、20,000 个 UTF-8 字节。再追加一个 ASCII 字符应整笔拒绝，版本和计数不变。
- 含书名和目录共 50,000 码点时允许保存，再给摘要增加一个码点应失败。分别尝试创建第 17 部、第 101 章、第 301 节，空正文也必须拒绝。
- 两个连接同时以版本 v 修改不同节，只有一个能提交到 v+1。模拟回执写入失败，确认正文和版本一起回滚。跨书挂接子节点应由数据库拒绝。
