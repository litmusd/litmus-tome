## Phase 0

Java 17, official Mojang mappings 1.19.4, Loader 0.16.9, Fabric API 0.87.2+1.19.4, Carpet 1.4.101, flat world, default flags. Run ./gradlew build and :fabric:runServer with a local test world.

* P0-01 dedicated loopback offline protocol 762 probe. No login extension and version 2 both disconnected with Compatible Litmus Tome required. Version 1 received login success and joined. Carpet player TomeBot spawned locally and appeared in list. These were automated, without a human client.
* P0-02–04 CarrierTest covers stack copy, malformed markers and blank identification. Dedicated startup exercised mixin loading. Interactive crafting, writes, cloning, hoppers, reload, drops and trades remain unchecked.
* P0-05–07 reader tokens are per player and checked again before delivery. Two humans, integrated world switching and experimental bookshelves remain unchecked. No graphical display available. Standalone Codex reviewed Phase 0 after the built-in reviewer failed. Added token revocation, paging, bounded reads and strict marker checks. The bot command interface follows in Phase 2.

## Limits chosen for persistence

Up to 25 chapters per part and 50 sections per chapter. A directory page permits 2,240 code points and 8,960 UTF-8 bytes of headings and summaries, so even ten maximal entries fit. Notebook limits deferred to Phase 4.
