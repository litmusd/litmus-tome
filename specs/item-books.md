# Item books and commit semantics

## 4. Book model, commit boundary and recovery

### 4.1 Plain text and pagination

Store a fixed-depth tree. A Part is a top-level division. Chapters form the first index level and Sections the second. Both have titles and short summaries. Each Section stores its entire plain text as one leaf.

Generate the outline from the tree. Pages exist only for transport and display. Editing text or metadata, reordering siblings and moving between chapters preserve `part_id`, `chapter_id` and `section_id`. Use `seq` only for ordering. copy_book assigns all new node IDs.

### 4.2 Carrier references and first save

BookCarrierAdapter stores a minimal reference on a managed item.

```json
{
  "litmus_tome": {
    "format": 1,
    "book_id": "550e8400-e29b-41d4-a716-446655440000",
    "title": "Notes from the Northern Mines",
    "author": "Alice",
    "state": "editable"
  }
}
```

Leave `ItemStack.copy()` untouched. Allocate new IDs only for domain operations such as first save, explicit copying and legacy import.

| Class | Detection and handling |
|---|---|
| BLANK | A vanilla WRITABLE_BOOK with no text or managed marker. Preserve crafting and stack size one. Opening creates only a slot-bound DraftSession with no ID or database write. Start with Untitled → Body → Chapter 1 → Section 1. On the first valid save, allocate a UUID and persist the initial tree atomically. Then write the NBT marker and upgrade to BookSession |
| MANAGED | A valid book_id identifies an editable or signed book. Managed books never stack. Reject edits and copies of creative stacks with multiple items |
| LEGACY | A vanilla book with text from an old save or external source. Allow vanilla read-only viewing or explicit import_legacy_book as plain text. Filter JSON click commands, selectors and scoreboards. Block vanilla edits |
| BROKEN | The managed reference is corrupt or unreadable. Explain the problem and reject editing and copying. Database errors must never cause reclassification as BLANK |

Give signed managed books one short valid placeholder page for vanilla lectern checks. Anvil names are display aliases. The database owns the official title and signing author.

### 4.3 Asynchronous writes and cancellation

Actions proceed from PENDING through RUNNING and COMMITTING to one outcome among SUCCEEDED, FAILED, PARTIAL_EFFECT and OUTCOME_UNKNOWN.

- During RUNNING, Engine charges monotonic server ticks by character count and watches access and safety interrupts. Cancellation is safe because no write has reached Tome.
- During COMMITTING, once the main thread validates physical access and submits the asynchronous transaction, cancellation cannot guarantee rollback. Freeze controls immediately on emergency stop. If storage stalls, suspend conflicting writes, keep safety controls available and query the original outcome. Never assume cancellation or retry under a fresh ID. Settle once. Late callbacks cannot overwrite newer actions or touch replacement items.

Bind slot replacements to `player_instance`, `inventory_identity`, `slot_index`, `slot_generation`, `expected_item`, `expected_book_id` and `operation_id`. Removal, replacement, death or inventory reconstruction invalidates the generation (ABA protection) even if an identical item returns. During commit block direct and indirect changes including QUICK_MOVE, SWAP, THROW, QUICK_CRAFT, PICKUP_ALL, hand and hotbar swaps and drops.

Every mutation carries a unique operation_id. Use books.creation_operation_id UNIQUE for first saves and copies and lightweight receipts for existing books. Repeating an ID must never repeat effects. On response loss report OUTCOME_UNKNOWN and look up the original result.

| Operation after database commit | Recovery if main-thread delivery fails |
|---|---|
| Text or outline edit | Keep committed content and report the actual outcome. No item update is needed |
| First save | Allow an orphan record. Never issue a replacement or consume another item |
| Explicit copy | Allow an undelivered copy. Never issue another or replace another blank |
| Rename | On the next authorized access the main thread rechecks identity and repairs display metadata |
| Sign | Enforce database read-only state immediately. On the next authorized access recheck identity and repair the written_book type and metadata |

## Acceptance checks

Opening and closing a blank leaves item and row counts unchanged. After first-save commit, replace the slot with an identical blank and restore the original. The callback must leave the slot untouched. Retrying with the same operation_id creates at most one book and never repeats delivery. Database atomicity covers only the transaction. Main-thread delivery follows separately.
