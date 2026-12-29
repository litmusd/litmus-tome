# 业务边界与分阶段验收

## 7. 在 Litmus 中的业务使用约定与随身配件边界（上层规则，非底座硬编码）

* **业务分类与目录序号彻底解耦**：
  * 在 Litmus 业务层，记录内容按语义分为 `PROFESSIONAL`**（约定简称** `Part 1`**，专业知识相关）** 与 `PERSONAL_EXPERIENCE`**（约定简称** `Part 2`**，个人经验相关）**；
  * `Part 1` / `Part 2` 是业务分类名称，**绝不等同于物品书的通用目录序号** `seq`——独立物品书对 Bot 仅承接 `PERSONAL_EXPERIENCE` 输出，其内部仍可自由划分多个普通 `Part`（如路线、事故、补给）。
* **外传边界**：专业知识卡、个人笔记 `Part 1` 及明确派生摘要严禁经结构化路径写入独立物品书；独立物品书与面对面交流仅传递个人经验与动态 SOP，绝不授予受硬门控配方或高阶机制资格。
* **未来随身个人笔记（Phase 4）提前钉死的防架空红线**：属于外部记录，正文**绝不自动进入脑内 RAG**；具有独立容量上限；Bot 读写需显式动作与 `litmus-engine` 侧合理游戏时间成本；不能新增专业资格或绕过动态技能学习槽。

## 9. 分阶段实施计划（Phase 0 – Phase 4）

| 阶段  | 核心目标 | 主要交付项 | 关键验收门禁 |
|:----|:-----|:------|:-------|
| **Phase 0**<br>Fabric 与假人可行性验证 | 验证“保留原版 Item + 接管交互”在真人与 Carpet 假人下无炸雷 | 保留空白书合成、登录版本强校验（未装拒绝进服，Carpet `EntityPlayerMPFake` 放行）、双端右键接管、拦截空白/受管/`LEGACY` 书 `BookUpdateC2SPacket` 与全输入 `BookCloningRecipe`、NBT 读写、讲台多读者与取书/比较器/雕纹书架/漏斗/村民交易与间接背包移动实测、`TomeServerRuntime` 单人切档释放（内存假数据） | 真人与 Carpet 假人均正常；未装客户端被拦截；移动/掉落/拾取不改 `book_id`；不弹出原版编辑框；讲台/书架无异常；切档无残留；不影响普通书与附魔书 |
| **Phase 1**<br>最小物品书与写入正确性闭环 | 跑通 4 表整书事务、首创流、幂等、槽位代际与双槽抄写 | 独立 `litmus-tome`（`core` + `storage-postgres` + `fabric`）、UUID 与完整字段（含 `carrier_type` 预留）、`tome_meta` 与 `world_uuid` 校验、复合外键与节点上限、`DraftSession` 懒分配 `book_id` 与初始骨架、整书单事务写 + 一致性读快照、`write_section(REPLACE\|APPEND)`、`rename_book`、`operation_id` 幂等、槽位代际与保存保护、5 类失败收尾与定稿自愈、显式双槽深拷贝 `copy_book(PRESERVE\|AS_DRAFT)` | 抄写 A 得 B（`PRESERVE` 保持定稿署名、`AS_DRAFT` 可独立编辑）→ 改 A → 读 B 不变；首次保存死亡不补发；空白书 ABA 不误耗；定稿回调失败仍只读且可自愈；同版本并发写最多成功一次；响应丢失重试只生效一次 |
| **Phase 2**<br>Bot 接入、物理门控与 Engine 对齐 | 打通 `fabric/api/`、`litmus-server` 可选桥接、`BookSession` 与 Engine 计时衔接 | `TomeApi` 公开接口与 `tome.item_book.v1` 能力声明、`litmus-server` 槽位轻量头投影与 `inventory_hash` 联动、分页离散命令与字符数元数据返回、`BookSession` 物理门控与 `BOOK_ACCESS_LOST` 事件推送、对接 `litmus-engine` 耗时等待与 `RUNNING → COMMITTING` 急停/终态边界 | 无法凭裸 `book_id` 读正文；关箱/离讲台/被拿走立即推 `BOOK_ACCESS_LOST`；阅读中版本变化报 `BOOK_VERSION_CONFLICT` 不拼凑正文；`COMMITTING` 期急停及时冻结且副作用只结算一次；20Hz 观测零 DB 查询 |
| **Phase 3**<br>完整三级目录与人类 GUI | 完善人类体验与完整物品书能力 | 多 Part/Chapter/Section 管理（含 `MOVE_NODE` 与拒绝删非空节点）、目录分页与分段续读、双端阅读/编辑器（单节显式保存、本地草稿与冲突恢复、顶栏抄写副本按钮、讲台取书、Tooltip）、满背包原位抄写、`import_legacy_book` 旧书纯文本导入 | 5 万字书分页读写不超包且 NBT 极轻；保存失败/冲突不丢草稿；节点上限防空节点膨胀；副本独立且可编辑副本独立演化，满背包可原位抄写；旧书导入过滤富文本命令 |
| **Phase 4**<br>随身个人笔记与按需后置扩展 | 复用底座落地随身个人笔记与后续优化 | 基于 `books.carrier_type = personal_notebook` 落地 `tome.notebook.v1`（落实 4 条防架空红线 + 客户端快捷键入口）；按需扩展限定当前已打开书籍的书内搜索、讲台红石映射、1.20.5+ 适配 | 随身个人笔记不占背包、不掉落且正文不自动进脑内 RAG；其余优化项不作为首版上线前提 |

## 验收补充

各阶段记录测试环境、输入、实际结果与失败复现步骤。Phase 0 需真人客户端和 Carpet 假人实测，Phase 1 需真实 PostgreSQL 并发和故障测试。Phase 2 的跨仓联调独立于本仓构建。Phase 3 验证 GUI，Phase 4 单独声明笔记能力。

原计划未给出单父节点子项上限、目录页总字节及码点预算、个人笔记容量。对应阶段实现前需确定数值并补齐边界测试。
