## Phase 3 execution

Approved scope covers outline operations, packet budgets, the editor, item actions and legacy import. Each stage uses specification tests, implementation, a full build with PostgreSQL, independent review and rechecks. The existing tree limits and physical session rules apply. The notebook remains separate.

### 3A
Added atomic node operations under the book lock. Rebuild sibling sequences transactionally while preserving IDs and unaffected section timestamps. Standalone review led to real foreign-parent, persisted count, timestamp and parent deletion checks. PostgreSQL 18 runs P3-01 and P3-02.

### 3B
Added binary session requests and bounded replies. PostgreSQL and wire tests sequentially saved or reconstructed the 50,000-code-point fixture. Standalone review prompted strict UTF-8 decoding, supplementary character continuation and encoded maximal directory checks. Editor interaction follows in 3C.

### 3C

The editor loads directories and section chunks under one session version. Review fixes deferred selection until reads complete, invalidated stale outline data, preserved metadata on resize and updated counts on save. A Minecraft client connected to a dedicated server on a virtual display showed the unsaved prompt, saved with Ctrl+S and reopened the same nine-character text.

### 3D

Tested signing and both copy modes in a full inventory. An identical offhand replacement invalidated the offer. Preserve produced a signed offhand copy and Copy as draft produced a distinct editable inventory item. Adventure mode prevented lectern removal after opening, then Survival allowed removal. Earlier Phase 2 probes cover multiple readers. Review fixes refreshed copy availability, retained the confirmed target and avoided duplicate author text.

### 3E

Confirmed a two-page rich book on the client, checked the editable projection and opened the imported sections. A 51-page writable book kept its original pages. Replacing the source during a delayed database transaction preserved the replacement and returned PARTIAL_EFFECT. A committed row can remain without a delivered item. Review added a shared traversal budget, keybind names and the exact 50,000-character boundary including generated headings.

Each stage used standalone Codex review after built-in review failed to initialize. The final clean build with PostgreSQL 18 and no Gradle build cache passed 18 tests with no skips. Live checks used development builds during implementation. The final parser guard and copy availability fixes have build coverage, with no exhaustive GUI regression run. Integrated-server world switches and external Server and Engine integration remain unverified.
