# Litmus Tome

Litmus Tome is a standalone Fabric mod for Minecraft 1.19.4. Phases 0–4 provide PostgreSQL item books, private notebooks, an outline editor, legacy import and a server-side command API.

## Build and run

Use Java 17 and run `./gradlew clean build`. Install the Fabric jar from `fabric/build/libs` on both client and server with Fabric API. PostgreSQL JDBC and HikariCP ship inside the jar. Carpet is optional. Use `-PwithoutCarpet` to omit it at development runtime.

Create `config/litmus-tome.json` in the logical server's working directory. For Loom use `fabric/run/config`. Give each world a separate schema and a PostgreSQL role with permission to create and migrate it.

```json
{
  "url": "jdbc:postgresql://127.0.0.1:5432/minecraft",
  "username": "tome",
  "schema": "tome_world",
  "pool": 2,
  "queue": 4
}
```

Set `LITMUS_TOME_DB_PASSWORD` in the server environment. It overrides the optional password field. Startup binds the schema to the save's `world_uuid`. Missing configuration or failed initialization disables storage until restart. Vanilla edits and managed cloning stay blocked. Stop the server and drain writes before backing up the world and database together. Restore both from the same recovery point.

## Using the editor

Install the same jar on both ends (protocol 5). Right-click a book and quill, select a section, type and press Ctrl+S. Close and reopen to verify the text. Use the left tree and bottom controls to organize headings. Unsaved changes prompt you to save, discard or cancel. After a version conflict, use Copy text before closing to recover the draft.

Sign locks the book permanently. Copy uses a single blank book and quill in the offhand first, then inventory order. Preserve keeps the signature. Copy as draft creates an editable book. Managed lecterns offer a read-only view and Take Book.

To import one old written book, sneak and right-click in air. Ordinary use keeps vanilla reading. For an old writable book with pages, right-click. Confirm to replace it with editable plain text. Each page starts a section under one chapter, with up to 50 sections including continuations. Check [Phase 3 verification](docs/phase3.md) for limits and delivery failures.

## Personal notebooks

Press **N** while playing or rebind **Open personal notebook** under Controls → Inventory. Ctrl+S saves the current section. One notebook belongs to each character UUID per world. It occupies no slot, survives death and has a separate 500,000-code-point limit including headings. Signing and copying are item-only actions.

Notebooks are enabled by default. Add `"notebooks": false` to the server JSON and restart for item books only. Back up the world and database together before upgrading. Startup upgrades schema 1 to 2, including when notebooks are disabled. Older builds require schema 1. Keep online authentication enabled on public servers because ownership depends on the server-authenticated UUID.

## Server commands

Use `dev.litmus.tome.api.TomeApi.get(server)` on the server thread. Check `capabilities()` for `tome.item_book.v1`. The runtime checks database health asynchronously every 100 ticks. Header observation reads only local NBT.

Open a personal slot, current menu slot or lectern. Keep the returned session and version. Directory pages and section offsets start at zero. Pass a null parent for parts. Follow the returned version after each mutation and reuse the original operation UUID to reconcile uncertain outcomes. Copies use the open personal source and a distinct blank slot. Choose PRESERVE or AS_DRAFT. For copies keep the source session version. Call `importLegacyBook` with a personal slot and operation UUID for explicit import. Close sessions and unregister access-loss listeners when finished.

Check `tome.notebook.v1` separately. Call `api.openBook(player, new TomeApi.Notebook(), callback)` to obtain the player's session and version. The same directory, section, outline and rename operations apply. Use `notebookReceipt` for notebook write reconciliation. See [Phase 4 verification](docs/phase4.md).

See [verification evidence and gaps](docs/verification.md) for the optional PostgreSQL and Carpet tests.

## Design specifications

The documents retain the section numbers from revision 11 of the Outline document *litmus-tome Design and Implementation Plan*. Each includes additional acceptance scenarios.

- [Architecture and responsibilities](specs/constitution.md) (§§1–3, 8)
- [Item books and commit semantics](specs/item-books.md) (§4)
- [Storage and consistency](specs/storage.md) (§5)
- [Interactions, commands and physical access](specs/fabric.md) (§6)
- [Application policy and phase gates](specs/roadmap.md) (§§7, 9)

Start by verifying vanilla interactions and login compatibility in Phase 0. Follow the acceptance gates in order and advertise only capabilities that work.

## Implementation specifications

Use the case IDs below to link tests to verification records. The [roadmap](specs/roadmap.md) defines scope and the [constitution](specs/constitution.md) applies throughout.

- [Phase 0 — Fabric compatibility](specs/phases/0-fabric.md)
- [Phase 1 — First save, transactions and delivery](specs/phases/1-persistence.md)
- [Phase 2 — Sessions, physical access and bots](specs/phases/2-access.md)
- [Phase 3 — Outline, pagination and editor](specs/phases/3-editor.md)
- [Phase 4 — Personal notebooks](specs/phases/4-notebook.md)

## License

[GNU AGPL-3.0-only](LICENSE)
