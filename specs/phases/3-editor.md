# Phase 3 — Outline, pagination and editor

Follow the [command and GUI contracts](../fabric.md) and [storage budgets](../storage.md). Exercise the client and API against the same server. Compare persisted results, versions, actual encoded bytes and client drafts.

## Outline and pagination

- **P3-01** Use CREATE_NODE to create two chapters and three sections. Change title and summary with UPDATE_NODE, swap siblings with REORDER_SIBLINGS and transfer a section to the other chapter with MOVE_NODE. Preserve IDs and text, unique ordering, correct parentage and counts. A cross-book move fails without changing either book.
- **P3-02** DELETE_NODE on a nonempty Chapter or Part returns BOOK_NODE_NOT_EMPTY. Empty it and retry successfully. Each successful command uses one transaction. Failure leaves the version unchanged.
- **P3-03** Create 11 short titles in one directory. Request up to 10 entries per page. When byte and code point budgets allow, expect 10 entries then 1. Concatenating in seq order yields no omissions or duplicates. The last page reports has_more=false. Bound the Part list too.
- **P3-04** Use 1,023 copies of A followed by 😀B. Request 1,024 code points from offset 0. Page one ends in 😀 with next_offset=1024, total_chars=1025 and has_more=true. The continuation returns only B with has_more=false. Storage still contains one section.
- **P3-05** Construct a 50,000-code-point book. Give the book, one Part, one Chapter and ten Sections one-code-point titles and empty summaries. Use 5,000 code points in each of the first nine sections and 4,987 in the last. Save and read incrementally, reconstruct the exact text and check encoded packet sizes including headers. Items carry no body text. Appending one code point returns BOOK_CAPACITY_EXCEEDED.

## Client and import

- **P3-06** Edit one section before switching sections, changing the outline, closing or signing. Save waits for success, Discard drops local edits and Cancel stays in place. Ctrl+S saves only the current section. Preserve input on database disconnection or version conflict and never overwrite a newer version automatically.
- **P3-07** Fill the inventory with one blank in the offhand and another in inventory. The toolbar copy action prefers the offhand. Without that blank, select the first inventory blank. Disable the action when none exists. If the target changes after selection, revalidate on the server without consuming a different item.
- **P3-08** Use Take Book at a lectern. The server rechecks permission before removal and other readers lose access. Verify draft, signed and legacy tooltips without database queries.
- **P3-09** Prepare a multipage legacy book with rich text, click commands and hover events. Explicit import_legacy_book replaces the original slot with a new editable managed book. Split by page and length under a default Part and Chapter. Preserve visible text order. Events must neither execute nor enter the text. Preserve the original if capacity is exceeded.
