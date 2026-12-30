# Architecture and responsibilities

## 1. Scope and book forms

Litmus Tome is a standalone client and server Fabric mod for Minecraft 1.19.4 and Java 17. Use mod ID `litmus_tome` and package `dev.litmus.tome`. A bounded worker pool and JDBC connection pool connect directly to PostgreSQL. Tome must build and run independently of Server, Engine and Controller.

Human players must pass a compatible client version check through `ServerLoginNetworking`. Reject missing or incompatible clients. Carpet fake players (`EntityPlayerMPFake`) use the server API without a network login.

- **Personal notebooks** belong to individual players or bots. They require no crafting, occupy no inventory slots and never drop. Reserve model and UI support now for Phase 4.
- **Item books** replace the text storage and interactions of vanilla books and quills and written books. Players can hold, store, display, transfer and destroy them.

Expose a stable `fabric/api/` with no Litmus-specific types. Server may discover it at runtime. Advertise `tome.item_book.v1` and `tome.notebook.v1` independently. Keep professions, knowledge rules, experience classifications and bot timers outside Tome.

## 2. Invariants

1. All book operations work without a build or runtime dependency on `litmus-server`.
2. Keep the registered `Items.WRITABLE_BOOK` and `Items.WRITTEN_BOOK`. Use events and narrowly scoped mixins. Never modify frozen registries.
3. PostgreSQL owns text, official titles, signatures and editability. ItemStack holds only a `book_id`, potentially stale display metadata and required compatibility placeholders.
4. In supported survival play, creation and explicit copying assign unique UUIDs. Movement preserves identity. Deep-copy plain text and disable vanilla crafting clones of managed books. Creative duplication, unauthorized third-party copies, administrative rollbacks and duplication exploits fall outside this guarantee.
5. Update editable books asynchronously in place by ID. Check and increment `books.version` in one transaction per book. Signed books are read-only.
6. The Minecraft server verifies physical access for every outline and text request. A book ID grants no rights.
7. Only direct holders may edit, sign or copy. Any personal inventory slot qualifies.
8. Engine charges bot opening, navigation, reading, writing and copying by character count using monotonic server ticks. Global vector indexes, global search and unchecked caches must never bypass access checks.
9. Database work must never block the main thread or emergency controls. Bind all mutable runtime state to a MinecraftServer instance. No mutable global singleton is allowed.

## 3. Modules, lifecycle and request paths

### 3.1 Project layout

Use Gradle Kotlin DSL and Loom `splitEnvironmentSourceSets`.

| Path | Responsibilities |
|---|---|
| `core/` | Pure Java 17 tree model, BookService, capacity and byte checks, storage ports. No Minecraft, Fabric or JDBC dependencies |
| `storage-postgres/` | JDBC, HikariCP, transactions, bundled versioned SQL migrations, operation receipts and bounded workers |
| `fabric/src/main/api/` | TomeApi capabilities, lightweight headers, discrete commands and access-loss callbacks |
| `fabric/src/main/adapter/` | BookCarrierAdapter isolates item data formats |
| `fabric/src/main/runtime/` | TomeServerRuntime owns configuration, pool, executor and sessions |
| `fabric/src/main/server/` | Physical access, BookSession, DraftSession, slot generations, save protection, vanilla packets, clone recipes and lecterns |
| `fabric/src/main/net/` | Paginated C2S/S2C custom payloads and login version checks |
| `fabric/src/client/` | Reader, three-level editor, section saves, local drafts, copying, lectern retrieval, tooltips and shortcuts |

Common and server code must never import client classes. Bundle the PostgreSQL JDBC driver and HikariCP through Loom `include`. Declare Carpet only as `modCompileOnly` and development `modRuntimeOnly`. Do not bundle SLF4J or Netty supplied by Minecraft or Fabric.

### 3.2 Lifecycle and world isolation

- Create a separate runtime per server at `SERVER_STARTING`. At `SERVER_STOPPING`, close sessions, executors and pools. Discard stale callbacks when switching integrated worlds.
- Only the logical server reads `config/litmus-tome.json` for JDBC URL, schema, pool and queue settings. Allow `LITMUS_TOME_DB_PASSWORD` to override the password. Never send secrets to clients or write them to NBT or logs.
- Assign each save a separate schema. At startup compare the save directory's `world_uuid` with `tome_meta.world_uuid` to prevent cross-world writes.
- If PostgreSQL fails, continue blocking vanilla writes and cloning. Reject database-dependent creation, edits, signing, copying and reading. Never treat a managed book as BLANK.

### 3.3 Human and bot requests

Human clients use paginated custom payloads to reach the same server service as bots. Bot requests flow from the LLM through Controller, Engine and the optional Server bridge to TomeApi. Both paths use asynchronous database workers.

| Component | Responsibility |
|---|---|
| litmus-tome | Three-level plain text, optimistic locking, deep copies, vanilla interception, lecterns, sessions, physical checks, pagination and character counts |
| litmus-server | Discover Tome, project book_id, title, author and state into 20 Hz ItemStackState and inventory_hash, forward commands and BOOK_ACCESS_LOST. Never query the database or hold credentials |
| litmus-engine | Own the single action slot and tick costs. During RUNNING monitor Reflex, emergency stops, 20 Hz inventory changes and lost access. Issue the request at COMMITTING after the wait |
| litmus-controller | Budget targeted and exploratory lookups, enforce Part 1 and Part 2 policy, manage long-term memory and write records before eviction |

## 8. Threading and version compatibility

Pass immutable requests from the main thread to a bounded executor, then through HikariCP to PostgreSQL. Validate server_instance and player instances before routing immutable results through `MinecraftServer.execute(...)`. Reject saturation immediately with `BOOK_BUSY`. Never use `CallerRunsPolicy`. Omit text caching initially. Evaluate a cache keyed by `(book_id, version)` only if needed.

Keep core and storage stable. BookCarrierAdapter uses NBT for 1.19.4 and 1.20.1 and Data Components for 1.20.5+ including 1.21.x. Review GUI, packets, mixins and lecterns for each version.

## Acceptance checks

Start two worlds with different UUIDs. Reusing a schema must deny book service. Release an old callback after shutdown and verify the new player receives nothing. Saturate the queue and confirm immediate BOOK_BUSY while emergency controls remain responsive.
