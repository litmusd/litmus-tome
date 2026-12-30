## Phase 3 execution

Approved scope covers outline operations, packet budgets, the editor, item actions and legacy import. Each stage uses specification tests, implementation, a full build with PostgreSQL, independent review and rechecks. The existing tree limits and physical session rules apply. The notebook remains separate.

### 3A
Added atomic node operations under the book lock. Rebuild sibling sequences transactionally while preserving IDs and unaffected section timestamps. Standalone review led to real foreign-parent, persisted count, timestamp and parent deletion checks. PostgreSQL 18 runs P3-01 and P3-02.
