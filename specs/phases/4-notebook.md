# Phase 4 — Personal notebooks

Follow [application policy](../roadmap.md) and the [storage model](../storage.md). Reuse the three-level tree, paging and editor. The server supplies character identity. Set the carrier to personal_notebook and bind owner_id to the character UUID. Inventory slots and display projections cannot substitute for ownership checks.

## Local acceptance

| ID | Action | Expected result |
|---|---|---|
| P4-01 | Enable only item books, then enable working notebooks | Advertise capabilities independently. Expose tome.notebook.v1 only while notebooks are available |
| P4-02 | With full inventory, open the notebook by shortcut, write, die, respawn and reconnect | No inventory item appears and no notebook drops. The same character in the same world can read the original text |
| P4-03 | Let B attempt reads and writes using A's notebook ID or session. Have A check the text | B receives neither outline nor text. A's version and content remain unchanged. Item book commands cannot bypass ownership |
| P4-04 | Write to the independent notebook limit N and then N+1 | Accept the limit, reject overflow and preserve the old version. Item book usage does not reduce notebook capacity |

## Integration acceptance

- **P4-05** Have a bot write a distinctive passage without issuing a notebook read. Verify no automatic ingestion into internal RAG memory. Explicit reads and writes consume game time through Engine. Tome has no timer.
- **P4-06** Reorder the outline and attempt structured exports of professional knowledge and clearly derived summaries. Upper layers still block export and handle personal experience according to policy. Recording or reading grants no recipe qualifications and changes no dynamic skill slots.

## Open decisions

The value of N and the shortcut key remain unspecified. Run P4-04 with the actual capacity once selected. In-book search, lectern redstone page mapping and newer carrier formats are optional follow-up work outside notebook acceptance.
