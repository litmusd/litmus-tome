# Storage and consistency

## 5. PostgreSQL schema, transactions and limits

### 5.1 Tables in litmus_tome

Use UUIDs for book and node identities.

1. **books** holds `book_id` (primary key), `carrier_type` (item_book or personal_notebook), `owner_id` (NULL for items, character UUID for notebooks), unique `creation_operation_id`, title, author_name (display snapshot), state (editable or signed), created_by_type/id, editor_type/id, signed_by_type/id, signed_at, copied_from_book_id, copied_from_version, part_count, chapter_count, section_count, total_chars, version (optimistic lock), created_at and updated_at.
2. **book_parts** holds part_id (primary key), book_id (foreign key), seq and title. Require `UNIQUE(book_id, seq)` and `UNIQUE(book_id, part_id)`.
3. **book_chapters** holds chapter_id (primary key), book_id, part_id, seq, title and summary. Require `FOREIGN KEY(book_id, part_id) REFERENCES book_parts(book_id, part_id)`, `UNIQUE(part_id, seq)` and `UNIQUE(book_id, chapter_id)`.
4. **book_sections** holds section_id (primary key), book_id, chapter_id, seq, title, summary, content (plain text) and updated_at. Require `FOREIGN KEY(book_id, chapter_id) REFERENCES book_chapters(book_id, chapter_id)` and `UNIQUE(chapter_id, seq)`.
5. **operation_receipts** holds operation_id (primary key), book_id, resulting_version, outcome and created_at for idempotency and OUTCOME_UNKNOWN reconciliation.
6. **tome_meta** holds schema_version and world_uuid for startup migrations and world isolation.

Composite foreign keys prevent cross-book references. Reordering must avoid transient seq uniqueness violations.

### 5.2 Writes, consistent reads and deep copies

- Lock the books row in one transaction for outline changes, title, summary or text edits, capacity accounting and signing. Check expected version and editable state. Advance version once. Never modify children independently.
- Multiple statements under READ COMMITTED can see different snapshots. Validate version and read the outline or text in one joined statement or a `REPEATABLE READ READ ONLY` transaction. Do not cache text in the first release.
- For copy_book lock the source row and check its expected version. In the same transaction read all four book tables, assign new book and node UUIDs and rebuild parent references.

### 5.3 Capacity, transmission and backups

Count Unicode code points for gameplay and UTF-8 bytes for transport.

| Scope | Maximum |
|---|---|
| Book including official title, all headings, summaries and text | 50,000 code points |
| Section body | 5,000 code points and 24 KiB of UTF-8, leaving room for headers |
| Nodes per book | max_parts = 16, max_chapters = 100, max_sections = 300. Also enforce per-parent child limits |
| Book and node titles | 64 code points each |
| Chapter and Section summaries | 160 code points each |
| Text read | 1,024 code points with offset continuation |
| Outline page | 10 entries subject to aggregate code point and byte budgets. Paginate list_parts or impose a small bound |

Destroying an item permanently removes in-game access. Never purge books by last access time in the first release. Back up the world and PostgreSQL at a common recovery point. A maintenance window may suspend writes and drain transactions first. Restoring only one side cannot guarantee consistency. Missing references become BROKEN and must never trigger blank creation.

## Acceptance checks

- 5,000 😀 characters occupy 5,000 code points and 20,000 UTF-8 bytes. Appending one ASCII character fails without changing version or counts.
- Accept exactly 50,000 code points including title and outline. Reject one further summary character. Reject a 17th Part, 101st Chapter or 301st Section even with empty text.
- Two connections editing different sections at version v can commit at most one update to v+1. A failed receipt insert rolls back text and version. The database rejects cross-book parentage.
