# Litmus Tome

独立的 Minecraft 1.19.4 双端 Fabric 模组，计划提供物品书和角色随身笔记。当前仅有设计规格，尚无可运行的模组。开发目标为 Java 17、Gradle Kotlin DSL 和 PostgreSQL，构建与运行均无需其他 Litmus 仓库。

## 规格索引

根据 Outline《litmus-tome 设计与实施计划》第 11 版整理，保留原章节编号。各篇末尾补充可复现的验收场景。

- [架构与职责边界](specs/constitution.md)（§1、2、3、8）
- [物品书与提交协议](specs/item-books.md)（§4）
- [存储与一致性](specs/storage.md)（§5）
- [交互、命令与物理访问](specs/fabric.md)（§6）
- [业务边界与分阶段验收](specs/roadmap.md)（§7、9）

先按架构约束验证 Phase 0 的原版交互与登录兼容性。后续阶段按验收表推进，只有实际可用的能力才能对外声明。

## 分阶段实施规格

以下编号用于关联测试与验收记录，均为待验证的行为。阶段范围见 [路线图](specs/roadmap.md)，共同约束见 [架构规格](specs/constitution.md)。

- [Phase 0 · 双端接管与兼容性](specs/phases/0-fabric.md)
- [Phase 1 · 首次保存、事务与交付](specs/phases/1-persistence.md)
- [Phase 2 · 会话、物理访问与 Bot 接入](specs/phases/2-access.md)
- [Phase 3 · 目录、分页与真人编辑器](specs/phases/3-editor.md)
- [Phase 4 · 角色随身笔记](specs/phases/4-notebook.md)

## 许可证

[GNU AGPL-3.0-only](LICENSE)
