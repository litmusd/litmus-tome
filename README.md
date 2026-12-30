# Litmus Tome

Litmus Tome is a planned standalone Fabric mod for Minecraft 1.19.4. It gives players and bots physical books and personal notebooks. This repository currently contains specifications only. The target stack is Java 17, Gradle Kotlin DSL and PostgreSQL. Neither building nor running Tome requires another Litmus checkout.

## Design specifications

The documents retain the section numbers from revision 11 of the Outline document *litmus-tome Design and Implementation Plan*. Each includes additional acceptance scenarios.

- [Architecture and responsibilities](specs/constitution.md) (§§1–3, 8)
- [Item books and commit semantics](specs/item-books.md) (§4)
- [Storage and consistency](specs/storage.md) (§5)
- [Interactions, commands and physical access](specs/fabric.md) (§6)
- [Application policy and phase gates](specs/roadmap.md) (§§7, 9)

Start by verifying vanilla interactions and login compatibility in Phase 0. Follow the acceptance gates in order and advertise only capabilities that work.

## Implementation specifications

Use the case IDs below to link tests to verification records. All cases await implementation. The [roadmap](specs/roadmap.md) defines scope and the [constitution](specs/constitution.md) applies throughout.

- [Phase 0 — Fabric compatibility](specs/phases/0-fabric.md)
- [Phase 1 — First save, transactions and delivery](specs/phases/1-persistence.md)
- [Phase 2 — Sessions, physical access and bots](specs/phases/2-access.md)
- [Phase 3 — Outline, pagination and editor](specs/phases/3-editor.md)
- [Phase 4 — Personal notebooks](specs/phases/4-notebook.md)

## License

[GNU AGPL-3.0-only](LICENSE)
