# Phase 1 — First save, transactions and delivery

Follow [item books](../item-books.md) and [storage](../storage.md). Core validates trees and text, storage-postgres runs transactions and Fabric checks physical sources and delivers items on the main thread. Use real PostgreSQL, two independent connections and callbacks that can be paused.

## Write sequence

1. Open a blank in DraftSession with Untitled → Body → Chapter 1 → Section 1. Closing without saving creates no rows.
2. On the main thread check direct possession, source and slot generation. Protect affected slots during replacements. Submit an immutable request with operation_id and, for existing books, the expected version. On queue saturation return BOOK_BUSY and release this request's protection.
3. The first valid save inserts the book and initial tree together. For existing books lock the parent row. Repeated operations must retrieve their original result even after the version advances. For new operations check version and editability, validate the resulting tree and atomically update content, counts, version and receipt.
4. Return to the original server's main thread. Match the player instance, inventory identity, slot, generation, item, book ID and operation. Upgrade the original slot and switch to BookSession only on successful first delivery. Stale callbacks must never release a newer operation's protection.

## Acceptance cases

| ID | Input or injected fault | Expected result |
|---|---|---|
| P1-01 | Initialize an empty schema, restart and connect another world to it | Migrations tolerate restart. Check tome_meta and world_uuid. Deny service on mismatch without overwriting the binding |
| P1-02 | Open a blank, save A, APPEND B, REPLACE with C and call rename_book | Create one tree. Text progresses through A, AB and C. Book and node UUIDs stay stable. Each successful later mutation advances one version |
| P1-03 | Write concurrently from the same version. Separately throw before recording a receipt | At most one concurrent writer succeeds. The other sees a version conflict. The fault rolls back text, version and receipt |
| P1-04 | Drop successful first-save, append and copy responses. Retry each with its original operation ID | Each effect occurs once. Reconcile OUTCOME_UNKNOWN without replaying under a new ID |
| P1-05 | Attempt quick moves, swaps, drops, dragging and double-click collection during protection. Simulate death or inventory reconstruction with an identical blank in the same slot | Block direct and indirect movement. After invalidation never overwrite, reissue or consume twice |
| P1-06 | Copy editable and signed books between distinct slots in a full inventory using both modes | Replace only the single blank. Assign fresh IDs to all copied nodes. PRESERVE retains state and valid signature. AS_DRAFT clears the effective signature and records provenance. Editing either editable book leaves its counterpart unchanged |
| P1-07 | Try the same slot, a nonempty target, count other than 1, a damaged marker and a database outage | Reject invalid inputs without consuming items. Continue blocking vanilla writes and clones during outages |
| P1-08 | Read during a concurrent edit, attach nodes across books and run storage boundary cases | Return a single snapshot or a conflict. Foreign key and capacity failures leave no partial edits. Count empty nodes |
| P1-09 | Pause writes, drain transactions, back up world and database together and restore the same recovery point | Verify IDs, versions, content and world binding. Keep records regardless of inactivity |

## Post-commit failure matrix

P1-10 invalidates the callback after database commit but before main-thread delivery. Exercise all five paths.

| Operation | Expected result |
|---|---|
| Text or outline | Preserve the commit without replacing the item |
| First save | Allow an orphan row and never reissue |
| Copy | Allow an orphan copy and never search for a different blank |
| Rename | Recheck identity and refresh the display title on the next authorized access |
| Sign | Enforce read-only state immediately despite stale appearance. Repair item type and projection on the next authorized access |
