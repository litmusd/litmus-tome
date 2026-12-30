# Fabric interactions, commands and physical access

## 6. Server and client behavior

### 6.1 Vanilla interactions and compatibility

Use ServerLoginNetworking to reject missing or incompatible clients. Carpet EntityPlayerMPFake uses TomeApi directly. Block vanilla BookUpdateC2SPacket edits and signatures for blank, managed and LEGACY books. Disable BookCloningRecipe whenever any input is managed, including editable books in ingredient slots.

For `copy_book(source_slot, blank_slot, mode)`, require both items in the player's inventory and exactly one genuine blank book and quill in the target slot. Recheck slot generations on completion and replace the target in place even when inventory is full.

- PRESERVE (default) retains editable or signed state, original signature when present and copy provenance.
- AS_DRAFT produces an editable copy of either state. Clear the effective signature. Only the server may set copied_from_book_id and copied_from_version.

Lecterns support placement, removal, drops, persistence, independent reader positions and server-authorized retrieval. Verify comparator output separately for managed books, with 0 empty and 1 occupied. Preserve vanilla behavior for other books. Chiseled bookshelves provide storage only. Remove a book before reading. An ender chest permits read-only access only while actually open with a valid ScreenHandler and successful canUse(). Never access its inventory directly while closed.

### 6.2 Shared commands

Human clients use custom payloads and bots use TomeApi. Both invoke the same server BookService. Paginate outlines and text within the Minecraft 1.19.4 C2S limit of 32 KB per packet. If section limits grow, fragment and reassemble at the network layer while storing whole sections.

| Command | Contract |
|---|---|
| `open_book(source)` | Accept inventory_slot, open_container_slot or lectern_pos. Create BookSession for managed books or DraftSession for blanks. Return session_id, book_id or draft marker, version, header including total_chars and the first page of parts |
| `enter_part(session, part_id)` / `enter_chapter(session, chapter_id)` | Return the first child page with char_count per entry for Engine timing |
| `list_directory_page(session, scope, page, page_size≤10)` | Page by version and seq. Return items, page, total_pages and has_more |
| `read_section(session, section_id, offset, limit≤1024)` | Slice by code point. Return content, offset, next_offset, total_chars and has_more |
| `close_book(session)` | Release the in-memory session immediately |
| `rename_book(session, title)` | Change the official title after checking expected_version and editable state |
| `write_section(session, section_id, mode, text, title?, summary?)` | REPLACE saves a whole section. APPEND supports inexpensive bot additions |
| `manage_outline(session, op)` | Atomic CREATE_NODE, UPDATE_NODE(title/summary), REORDER_SIBLINGS, MOVE_NODE between parents in one book or DELETE_NODE. Reject nonempty Part and Chapter deletion by default |
| `sign_book(session, final_title?)` | Confirm or change the title. Lock the book read-only with signed_by, author_name and signed_at. Convert to WRITTEN_BOOK on the main thread |
| `copy_book(source_slot, blank_slot, mode)` | Apply the two-slot checks and PRESERVE or AS_DRAFT behavior in §6.1 |
| `import_legacy_book(slot)` | Strip rich JSON events, split pages by length into Sections under a default Part and Chapter and replace the original in place with an editable MANAGED book |

### 6.3 Sessions and TomeApi

If Controller shares the PostgreSQL instance, use separate databases or schemas, roles and migrations. External processes must never read book content directly from tables.

Keep BookSession in server memory bound to server_instance, player_instance, physical source, book_id and expected_version. Recheck version in the read snapshot on every query. Return BOOK_VERSION_CONFLICT on change. Advance the session version and clear old cursors after its own successful write.

Check reachability every tick and on each operation, including ScreenHandler identity, slot and canUse(). Destroy sessions immediately and emit BOOK_ACCESS_LOST on loss of access, container closure, death or dimension change.

- Browse, navigate and read from personal inventory, open containers including ender chests, or lecterns. Exclude chiseled bookshelves.
- Edit, sign, copy and import only from personal inventory. Holding the book in hand is optional.
- Expose `capabilities()` for available features such as tome.item_book.v1, `readHeader(ItemStack)` for local NBT projections, discrete commands and an access-loss callback. Server uses headers for 20 Hz ItemStackState and inventory_hash. Keep inventory_hash, slot_generation and books.version distinct.

Return BOOK_NOT_FOUND, BOOK_NOT_MANAGED, BOOK_ACCESS_LOST, BOOK_SESSION_EXPIRED, BOOK_SOURCE_CHANGED, BOOK_VERSION_CONFLICT, BOOK_READONLY, BOOK_CAPACITY_EXCEEDED, BOOK_INVALID_BLANK, BOOK_NODE_NOT_EMPTY, BOOK_STORAGE_UNAVAILABLE or BOOK_BUSY as appropriate. Use OUTCOME_UNKNOWN for uncertain commits.

### 6.4 Human GUI

Show a collapsible Part / Chapter / Section tree on the left, text on the right and the official title, status and actions above. Maintain one dirty section locally. Ctrl+S saves it. Before switching sections, changing the outline, closing or signing, offer Save and continue, Discard or Cancel. Submit outline changes immediately as atomic requests. Keep drafts after conflicts and failures.

The Copy button offers Preserve and Copy as draft. The server checks the offhand first, then the first BLANK in inventory and invokes copy_book. Disable the button with an explanation when no blank exists.

Right-clicking a managed lectern opens a read-only view with a server-checked Take Book button. Tooltips use local NBT only for title, author and status ([Draft], [Signed], [Legacy book – import available] or [Invalid book data]). Reserve a Phase 4 shortcut and reuse the editor for carrier_type = personal_notebook.

## Acceptance checks

Close a chest during a pending page read. Notify the reader of lost access, suppress late text and create a fresh session on reopening. Place 😀 at code point 1,024 and verify two reads reconstruct the text. An intervening write must produce a conflict instead. Copy a signed book in a full inventory in both modes. Verify signatures, editability, distinct node IDs and replacement of only the designated blank.
