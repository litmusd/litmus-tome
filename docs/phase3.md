## Phase 3 execution

Approved scope covers outline operations, packet budgets, the editor, item actions and legacy import. Each stage uses specification tests, implementation, a full build with PostgreSQL, independent review and rechecks. The existing tree limits and physical session rules apply. The notebook remains separate.

### 3A
Added atomic node operations under the book lock. Rebuild sibling sequences transactionally while preserving IDs and unaffected section timestamps. Standalone review led to real foreign-parent, persisted count, timestamp and parent deletion checks. PostgreSQL 18 runs P3-01 and P3-02.

### 3B
Added binary session requests and bounded replies. PostgreSQL and wire tests sequentially saved or reconstructed the 50,000-code-point fixture. Standalone review prompted strict UTF-8 decoding, supplementary character continuation and encoded maximal directory checks. Editor interaction follows in 3C.
