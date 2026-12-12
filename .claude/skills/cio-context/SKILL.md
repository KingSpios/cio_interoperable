---
name: cio-context
description: Retired. Use the cio-index skill instead (the CIO entry point). Only load this to map an old "cio-context row" reference to its new topic file.
---

# cio-context (retired 2026-11-17)

Split into `.claude/skills/cio-index/topics/`. Old references map like this:

| Old reference | Topic file |
|---|---|
| Project overview | `overview.md` |
| Code structure, package rule, root package, `modules/`, `experimental/`, `compat/`, `mixin/**`, tests, module/twin/Lang/tooltip/gating rules, Dyed textures | `architecture.md` |
| `CIOCreativeTab` row | `creative-tab.md` |
| `thermal/` row | `climate-hvac.md` |
| `telephone/` row | `telephones.md` |
| `radio/` rows (stack + open-receiver hiss) | `radio-stack.md` |
| `microphone/`, `goggles/` rows | `radio-devices.md` |
| `computer/` row | `computer-peripherals.md` |
| `bridge/` row | `bridge-couplers.md` |
| `powerkit/` row | `power-kits.md` |
| `pole/` row | `utility-poles.md` |
| `inverter/` row | `inverters.md` |
| `pipe/`, `copycat/` rows | `pipes-copycat.md` |
| `embedded/`, `cpg/` + `cee/` rows | `grid-devices.md` |
| `trafficsignal/` row | `signals.md` |
| `manual/` row | `manual.md` |
| `grid/`, `letsdo/`/`iden/`/`mts/`/`vista/`/`voice/` rows | `appliances.md` |
| `urbandecor/` row | `urban-decor.md` |
| Build environment (gradle, deps) | `build-env.md` |
| Dedicated server, IDE diagnostics, mixin rules | `runtime-pitfalls.md` |
| Related repositories & docs | `upstream-repos.md` |
