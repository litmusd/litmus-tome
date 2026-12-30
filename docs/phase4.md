## Phase 4 scope

One private notebook per character per world, with 500,000 Unicode code points including headings. The default shortcut is the N key and players can rebind it. Reuse the editor and paging. Item commands must never address notebooks. Engine timing, memory ingestion and export policy remain outside Tome.

### Storage

Use the existing carrier and owner columns, a partial unique index and transactional opening. Check identity on every database operation. Schema version 2 adds the owner index. Review led to carrier-specific receipt checks and migration coverage. Test concurrent opening, capacity, isolation and reopening against PostgreSQL.

### Sessions and editor

Server configuration defaults to notebooks enabled. The independent capability requires healthy storage. Open takes no client-supplied owner or notebook ID. Signed-state changes and item copies fail before submission. Reads and writes recheck owner and version in storage. Access expires on death, player replacement, dimension changes and disconnect. Committed writes still return an outcome if the screen closes before the callback.

Protocol 5 adds a notebook request and a notebook flag to the open response. Review prompted a client check before showing a delayed response. A stale open is closed on the server so the next shortcut works.

### Local acceptance

On Minecraft 1.19.4 with PostgreSQL 18, use a disposable world and fresh schema. Run `./gradlew -I fabric/probe.gradle -PnotebookProbe=disposable :fabric:runServer --args=nogui` with Carpet and spawn TomePeer and TomeBot using the player command. The test modifies both inventories. Run once with notebooks disabled and again enabled on fresh data.

- P4-01 produced NOTEBOOK DISABLED PASS and NOTEBOOK LIMIT PASS in separate runs.
- P4-02 used a separate graphical client. Opened with N while holding 2,304 stone in 36 slots. Saved 29 characters and killed the player. Observed 36 stone stacks and no writable book drops. Reopened the original text after respawn and after restarting both client and server. Delayed a notebook open with a PostgreSQL lock and opened inventory. The inventory stayed open and the next N worked.
- P4-03 rejected another player's session reads, writes and receipt access, a forged item and notebook signing and copying. PostgreSQL tests check direct wrong-owner reads and updates.
- P4-04 produced NOTEBOOK LIMIT PASS. The probe writes 100 sections, counts 129 heading characters, rejects an extra emoji and reopens at the prior version. The JUnit storage test also fills a 50,000-character item for the same owner.
- P4-05 and P4-06 require integration outside this repository. No corresponding notebook hooks were found in the local Server, Engine or Controller checkouts. No external memory, timing, skill or export behavior was changed or verified.

Each stage used independent standalone Codex review after built-in review failed to initialize.

The final clean build with PostgreSQL passed 22 tests without skips. The packaged jar excludes development probes.
