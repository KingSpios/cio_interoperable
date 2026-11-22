# Pantographs & Wires / Spanish Cantilevers compat

<!-- topic `pantographs` of cio-index. No code-structure notes existed in the old cio-context skill beyond the compat/ line; the facts live in memory. -->

Code: `compat/PnwCeeWireBridge`, `PnwCeeNodes`, `PnwHiddenWires`, `PnwNodePicker` (+ `modules/PantographsAndWiresModule`). Experimental branch only.

Read these memory files (in `~/.claude/projects/c--JavaProjects-CIO/memory/`) first, only the one(s) you need:
- `pnw-cee-wire-bridge.md`: PnW wires mirrored as hidden CEE connections; pantographs ride CEE lines incl. iron rail/bus (0.1.302); only mirror wire types are hidden.
- `spanish-cantilevers-compat.md`: cantilever/tunnel tips as CEE nodes, rigid catenary mirrored, Spanish pantograph via inheritance (0.1.303).

## Headspans (0.1.335, not playtested)

PaW headspans (`catenary_headspan` wire between two `catenary_headspan_connectable` masts) hang contact wires from **droppers**, which are mid-air graph nodes of kind `CatenaryHeadspanConnectionNodeData` (catenary joints: `CatenaryWireConnectorNodeData`). Before 0.1.335 `PnwCeeWireBridge.endpoint` returned null for them, so every contact span ending on a headspan was never mirrored. Now they get a derived CEE node in the air block holding them, id = hash(PnW node UUID + position at 1/64 block) so a moved dropper gets a fresh node. The headspan cross-span itself stays unmirrored (insulated, not a conductor). Verified by javap on PaW beta-0.2.3-C6 and CEE 1.1.3 (`InfrastructureSavedData` only checks the source block for CEE's own catenary holders).

When a hard-won fact about this area turns up, add it here rather than in memory.
