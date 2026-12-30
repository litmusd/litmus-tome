# Phase 0 — Fabric compatibility

Follow the [constitution](../constitution.md) and [vanilla compatibility rules](../fabric.md). Use in-memory storage to test Minecraft 1.19.4 interactions without PostgreSQL or other Litmus components.

## Environment

Run both dedicated and integrated servers on Java 17. Prepare compatible, incompatible and unmodified human clients plus a Carpet fake player. Record game, mapping, loader, Fabric API and Carpet versions and experimental feature flags. Common server code must never load client classes.

## Acceptance cases

| ID | Action | Expected result |
|---|---|---|
| P0-01 | Connect each human client, then spawn a fake player | Only the compatible human passes the handshake. The fake player uses the server entry point without waiting for a client response |
| P0-02 | Craft a book and quill. Right-click blank and managed books with each hand | Vanilla registrations and crafting results remain intact. Each interaction opens one Tome screen and no vanilla editor |
| P0-03 | Attempt vanilla writes and signing on blank, managed and legacy books. Put managed books in primary and secondary cloning slots | The server blocks writes and signing. Cloning yields nothing. Ordinary and enchanted books retain vanilla behavior |
| P0-04 | Move a book through inventory, hotbar, dropping, pickup, hoppers and save reload | Compare book_id after each step. It stays constant. Temporary ItemStack copies create no records. Check that villager trades preserve unrelated book behavior |
| P0-05 | Have two readers turn pages independently at one lectern, then let one take the book | Positions remain independent. Comparator output changes from 1 to 0 on removal. The other reader loses access. Vanilla lecterns retain normal behavior |
| P0-06 | Store and retrieve a managed book with chiseled bookshelves enabled | Reading directly on the shelf fails. Retrieval preserves the reference. Record disabled environments separately and do not count them as passing |
| P0-07 | Suspend a read in integrated world A, exit, open B and release A's result | A's sessions and executor close. B receives no stale callback. Even the same player UUID cannot reuse a session |

## Evidence

Record login results, item differences before and after vanilla packets, two-player lectern behavior and world-switch logs. Distinguish automated and human tests. In-memory tests alone cannot establish client and server interception.
