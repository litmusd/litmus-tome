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

## 许可证

[GNU AGPL-3.0-only](LICENSE)
