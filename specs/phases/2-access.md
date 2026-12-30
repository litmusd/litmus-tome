# Phase 2 — Sessions, physical access and bots

Follow the [commands and access matrix](../fabric.md) and [commit boundary](../item-books.md). Use a TomeApi caller stub locally. The respective repositories own bridging, timing and control outputs. Record integration results separately.

## Access sequence

open_book takes a player instance and physical source. The server resolves the reference and binds an in-memory session to the current server, player, source, book ID and version. Recheck the source on Part and Chapter entry, directory listing and text reads. Check physical access each tick and validate version within the database read snapshot. Closed sessions cannot resume reading.

| Source | Browse | Edit, sign, copy or import |
|---|---|---|
| Personal inventory including unheld slots | Yes | Check book state and command conditions |
| Open container including ender chest | Only while the current ScreenHandler remains valid and canUse succeeds | Deny |
| Accessible lectern | Read only. Check removal separately | Deny |
| Chiseled bookshelf, closed container or bare book_id | Deny | Deny |

## Local acceptance

- **P2-01** Exercise every matrix cell. Neither player B using A's session nor a new instance of A reusing an old session may retrieve an outline or text.
- **P2-02** Close a chest, replace the book in its slot, leave a lectern, die and change dimensions in separate tests. Destroy invalid sessions and emit BOOK_ACCESS_LOST. Suppress pending text results. Explicit close_book prevents reuse.
- **P2-03** Let B edit after A reads page one. A's continuation returns BOOK_VERSION_CONFLICT. A successful write through the current session advances its version and invalidates previous cursors.
- **P2-04** Call readHeader 20 times. Database query count must remain unchanged. Return only a local lightweight projection. Stale headers cannot authorize writes. capabilities advertises tome.item_book.v1 only when usable.
- **P2-05** Pause database execution and fill the queue. Return BOOK_BUSY immediately for further requests without falling back to main-thread execution. Release stale callbacks after shutdown and verify no delivery across instances.

## Integration acceptance

- **P2-06** Compare Server observations with and without Tome. At 20 Hz, slot headers and inventory_hash track projection changes without text queries. Without Tome the bridge omits that capability and Server still runs independently.
- **P2-07** Engine uses character counts and monotonic server ticks. Trigger access loss or emergency stop during RUNNING and verify no write submission. During COMMITTING block the database and trigger emergency stop. Freeze outputs first and pause conflicting writes. Release the transaction and settle only once. Old results cannot overwrite new actions.
