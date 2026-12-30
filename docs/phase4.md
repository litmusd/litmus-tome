## Phase 4 scope

One private notebook per character per world, with 500,000 Unicode code points including headings. The default shortcut is the N key and players can rebind it. Reuse the editor and paging. Item commands must never address notebooks. Engine timing, memory ingestion and export policy remain outside Tome.

### Storage

Use the existing carrier and owner columns, a partial unique index and transactional opening. Check identity on every database operation. Schema version 2 adds the owner index. Review led to carrier-specific receipt checks and migration coverage. Test concurrent opening, capacity, isolation and reopening against PostgreSQL.
