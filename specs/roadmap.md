# Application policy and phase gates

## 7. Litmus policy outside the generic mod

Litmus calls professional knowledge PROFESSIONAL (Part 1) and personal experience PERSONAL_EXPERIENCE (Part 2). These are semantic categories independent of outline seq. Bots may export only personal experience to item books, which may contain ordinary Parts for routes, incidents, supplies or other topics.

Structured exports must exclude professional knowledge cards, Part 1 notebook entries and summaries clearly derived from either. Item books and face-to-face communication convey personal experience and evolving standard operating procedures (SOPs). Neither grants eligibility for restricted recipes or advanced mechanics.

Personal notebooks remain external records. Never ingest their contents automatically into internal RAG memory. Enforce independent capacity, explicit bot actions and reasonable Engine time costs. Never grant qualifications or bypass dynamic skill-learning slots.

## 9. Implementation phases

| Phase | Deliverables | Acceptance gate |
|---|---|---|
| [0 — Fabric feasibility](phases/0-fabric.md) | In-memory runtime, login checks, vanilla item and crafting compatibility, interaction interception, NBT, lecterns, bookshelves, hoppers, trades and indirect moves | Compatible humans and Carpet EntityPlayerMPFake bots work. Reject missing clients. Movement preserves book_id, vanilla editors stay closed, world switches leak no state and ordinary and enchanted books work |
| [1 — Persistence](phases/1-persistence.md) | Standalone core, storage-postgres and fabric, four book tables with carrier_type, UUIDs, operation_id receipts, tome_meta and world_uuid checks, composite keys, limits, lazy drafts, snapshot reads, write_section (REPLACE or APPEND), rename_book, signing, slot protection and two-slot copy_book (PRESERVE or AS_DRAFT) | Verify independent copies and signatures, no reissue after death, no mistaken slot reuse (ABA), five delivery failures, signing repair, one winning concurrent write and idempotent retries |
| [2 — Bot access](phases/2-access.md) | TomeApi, tome.item_book.v1, optional Server bridge, header and inventory_hash updates, paginated commands, character counts, sessions and Engine RUNNING timing | Reject bare IDs, emit BOOK_ACCESS_LOST immediately, return BOOK_VERSION_CONFLICT on version changes, freeze controls during COMMITTING and settle once. No database queries for 20 Hz observation |
| [3 — Editor](phases/3-editor.md) | Full tree operations including MOVE_NODE, paging, section saves, draft recovery, copy button, lectern retrieval, tooltips and import_legacy_book for LEGACY items | Read and write 50,000 code points within packet limits with minimal NBT. Preserve failed drafts, enforce node limits, reject nonempty parent deletion, support independent copies in full inventories and strip rich-text commands |
| [4 — Notebooks](phases/4-notebook.md) | personal_notebook, tome.notebook.v1, client shortcut and §7 safeguards | No inventory slot, drop or automatic RAG ingestion. Search within the currently open book, lectern redstone mapping and 1.20.5+ support are optional later work |

## Verification records

Record environment, inputs, observed results and reproduction steps for failures. Phase 0 requires human and Carpet testing. Phase 1 requires real PostgreSQL concurrency and fault tests. Keep Phase 2 cross-repository checks independent of standalone builds. Verify the GUI in Phase 3 and advertise notebooks independently in Phase 4.

The plan leaves per-parent child limits, aggregate outline page byte and code point budgets and notebook capacity open. Set values and add boundary tests before implementing the relevant phase.
