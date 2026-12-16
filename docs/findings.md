# Discovery findings: Grid Smart Rename

Dec 16, 2026. Bitwig Studio 6.1.4, macOS (`bitwig.jar` sha256 `5c2b1895…f2469f`), BML 0.36.0-dev.17.
Names below are 6.1.4 macOS names. Static findings come from `javap -c -p` on the real jar and `jarsearch.py`. Runtime findings come from the probe mod (section "Probe run").

## Toolchain (macOS)

| Item | Value |
| --- | --- |
| JDK | Temurin 25.0.5.1, user install in `~/Library/Java/JavaVirtualMachines/jdk-25.0.5.1+2` (the docs name 25.0.4.1). The Homebrew cask needs sudo |
| 6.1.4 jars | `/Applications/Bitwig Studio 5.app/Contents/Java/bitwig.jar`, `libs.jar` |
| Compile jar | `COMPILE_JAR_OK classes=31627` (Windows 6.1.4: 31619) |
| Mod kit, docs, jarsearch | `~/Library/Application Support/PatchbayLauncher/installs/BML-0.36.0-dev.17-macos/{modkit,docs/sdk}` |
| Mods folder used at launch | `<BML install>/mods/` (`launch-bitwig.sh` prepares `$ROOT/mods`) |
| Mod data folder | `~/Library/Application Support/BML/mods/<mod-id>/` |
| Offline check | `<BML install>/loader/prepare-mod.sh <bitwig bin> <mods dir>`. It writes `loader/mod-runtime/`, so `scripts/check.sh` runs it on a throwaway copy of the install |
| Bitwig log | `~/Library/Logs/Bitwig/BitwigStudio.log` (previous run: `BitwigStudio-previous-run.log`). `MOD.log` lines start with `[grid-smart-rename]` |
| Launch without the Patchbay window | `BML_MOD_SELECTION_ACTIVE=1 BML_ENABLED_MODS_FILE=<file with one mod id per line> sh <BML>/launch-bitwig.sh "/Applications/Bitwig Studio 5.app"`. Without the selection file the script prepares every mod in `mods/`, including ones turned off in Patchbay (it then fails on `bte-theme-loader`) |

## Where `(mixed)` comes from

16 classes hold the exact constant `(mixed)`. Most are widget builders (`arV`, `aJL`, `aLa`, `aLn`, `aLZ`, `Ggk`, …) that use it as a placeholder. The ones that matter are Bitwig's **multi-selection property proxies**, one per object type, all built the same way:

| Class | Object type | Undo label (constant) |
| --- | --- | --- |
| **`sWu`** (extends `jaU`) | **Grid module** | `module_properties.operations.change_title` |
| `obZ` | device | `device_properties.operations.change_title` |
| `R1T` | channel / track | `channel_properties.operations.change_title` |
| `Yva` | clip | `clip_properties.operations.change_title` |
| `mg` | modulator | `modulator_properties.operations.change_title` |
| `AnP` | cue marker | `arranger_cue_marker_properties.operations.change_marker_name` |
| `HNv` | multisample zone | `multisample_zone_properties.operations.change_title` |

**Scope (FR-9).** Each object type has its own class and code path. Hooks on `sWu` reach Grid modules only, so the default scope "Grid modules" needs no type check. "All multi-select name fields" would mean one set of hooks per class above. That's possible, since they share the shape, but it's out of v1.

## Grid module path (`sWu`)

`sWu` is the selection proxy for Grid modules. `yxm` creates it (`sWu.cfM(Bg1, g2L)`). Its title property lives in the base class `jaU`:

| Member | Role |
| --- | --- |
| `jaU.MRY` field (`String`) | the title shown in the Name field |
| `jaU.Ucl()` | title getter (read by the property descriptor) |
| `jaU.MRY(String)` (public final) | title setter. The UI calls it through `aMq` (`module_properties` descriptor, property id 6941) |
| `jaU.cfM(String)` (protected) | the overridable step, called by `MRY(String)` |
| `jaU.Hnt(String)` (public final) | raw write: returns if equal, else `IwV(String)` stores and fires `fireValueChanged` |
| `jaU.bI_()` | `List` of the selected modules (`com.bitwig.flt.document.core.master.device.rSf`) |
| `Dgc.Ai()` | a module's name (declared on `Dgc`, an ancestor of `rSf`) |
| `Dgc.iHb(String)` (public final) | sets a module's name |

**Display site: `sWu.ERO()V` (private).** It is called from `sWu.eN_()` and at the end of every commit:

```text
for module in bI_():
  name = module.Ai()
  if first == null: first = name
  else if !first.equals(name): this.Hnt("(mixed)"); return      // occurrence 1 of Hnt
this.Hnt(first)                                                  // occurrence 2 of Hnt
```

**Commit site: `sWu.cfM(Ljava/lang/String;)V` (protected override).**

```text
super.cfM(text)                                // jaU: Hnt(text), the field now holds the typed text
if !text.equals("(mixed)"):                    // the only String.equals call in the method
  this.cfM(jWn.cfM("module_properties.operations.change_title"), MRY(tp2().eLY()))   // vNj: begin transaction
  for module in bI_(): module.iHb(text)        // plain loop, no closure: fan-out is interceptable
  this.yj()                                    // vNj: commit transaction
  this.ERO()                                   // recompute the display
return                                         // single return
```

**Undo (FR-7).** `vNj.cfM(String, CuM)` opens a `WzZ` transaction (`zKn`) labelled with the operation name, and `vNj.yj()` closes it (`WzZ.MRY()`). The whole fan-out is already **one undo step**, so the mod needs no undo hooks of its own. When the `equals` test is true, Bitwig opens no transaction, so nothing reaches the undo history (FR-5 for free if we route NOOP there).

## Variant decision: **A (hooks)**

The fan-out is a plain loop inside one method, so hooks can intercept it:

| Hook | Kind | Purpose |
| --- | --- | --- |
| `sWu.ERO` | `REPLACE_CALL` on `Hnt(String)` occurrence 1 | open a `RenameSession` from `bI_()` names and write `session.display()` instead of `(mixed)`; store the session on the `sWu` (`@AddField`, `Object`) |
| `sWu.cfM(String)` | `ENTRY` (`@This`, `@Arg(0)`) | parse the text, re-read the names, check `session.stillMatches`, compute the per-module new names into a `ThreadLocal` plan |
| `sWu.cfM(String)` | `REPLACE_CALL` on `java/lang/String.equals` occurrence 1 | return `true` (skip Bitwig's fan-out, no transaction, no undo entry) for NOOP, REJECT and "selection changed" |
| `sWu.cfM(String)` | `REPLACE_CALL` on `rSf.iHb(String)` occurrence 1 | rename each module to its own planned name |
| `sWu.cfM(String)` | `BEFORE_RETURN` | clear the plan. When skipped, write the session's display back with `Hnt` (the skip branch doesn't run `ERO`), and post the toast |

FR-4 (no marker): the plan is empty and stock code runs unchanged. NFR-1: every hook catches `Throwable`, logs once and lets stock run.

Still to confirm at runtime (probe): the hooks fire on the UI thread in this order, `ERO` runs when a mixed selection is shown, a single selection never reaches the `(mixed)` branch, and an unchanged-text commit (`jaU.Hnt` returns early when equal) still calls `cfM(String)`. The last point matters: if Bitwig skips the commit when the field text is unchanged, FR-5 holds anyway.

## Frameworks

| Need | Framework | `classpath_mods` / `requires` |
| --- | --- | --- |
| Enable switch, scope dropdown (FR-9) | Framework: Settings, `bml.preferences` | `preferences-composition-framework@1.0.0` (registration, descriptor `preferences.properties`) |
| "Selection changed, edit again" and reject toasts | Framework: Notifications, `bml.notifications.Notifications.toast` | `notifications-framework@0.3.0-dev.1` (`requires`, no registration) |

## 6.1.7

6.1.7 isn't installed here. The `uses.tsv` check against `maps/macos-6.1.7-map1` is still open, and so is a runtime pass on 6.1.7.

## Probe run

Dec 16, 2026, Bitwig 6.1.4 through BML 0.36.0-dev.17 (agent loaded, 84 replacement classes, `PREPARE_OK runtime_build=macos-6.1.4`). Poly Grid with three modules, renamed one at a time, then all three selected.

Confirmed:
- Every hook fires on the UI thread (`thread=main`). Module names are also set while a preset loads (`item-rename` on the loading thread, `from="" to=""`), and that path doesn't go through `sWu`.
- One `sWu` exists per selection: each new selection gets a new instance. `ERO` (display) runs several times per selection change, and again after each commit.
- Single selection: `ERO` writes the module's own name. Three differing names: `ERO` writes `title-write text="(mixed)"`. This is the display site.
- Commit order: `title-set` (`jaU.MRY(String)`) → `commit` (`sWu.cfM(String)`) → `title-write` (super) → `undo-begin` (label `Titel ändern`, localized) → `item-rename` per module → `undo-end` → `display` (`ERO`).

**New, and it changes the design: the Name field commits on every keystroke.** Typing `G t` gives three full commits (`"G"`, `"G "`, `"G t"`), each with its own undo transaction. There is no separate "Enter" commit at this level. Consequences:
- With the TDD's rules applied per keystroke, a keystroke that breaks the marker (deleting `(` from `(mixed)`) gives a 0-marker text, so FR-4 would immediately rename every item to that text and lose the middles (undo can still restore them).
- Re-analyzing after each keystroke can move the split while the user types: typing a letter straight against a letter middle (`Ab` + `x1`) removes the token boundary. The display then jumps (here to `(mixed)`) under the caret.
- Undo granularity is per keystroke, as in stock Bitwig. Whether Bitwig merges consecutive `Titel ändern` steps hasn't been checked yet.

Not covered by this run: a multi-selection commit and undo.

## End-to-end self-test (0.1.0-dev.2)

Dec 16, 2026, Bitwig 6.1.4 through Patchbay, driven entirely by the Grid Bridge (`dev/relaunch.sh`, then `dev/selftest.sh`):
the bridge inserts a Poly Grid and three LFO modules, and the dev-only companion mod `dev/devtest` selects them
(through Bitwig's selection `Bg1.cfM(Collection)`, captured where `yxm` builds the module proxy). It seeds
`LFO1 Rate/AMT/Gain` in one transaction, then types through `sWu.MRY(String)`, the setter the Inspector calls.

Result: **10/10 PASS**. Each step's names, field text and number of undo transactions match:

| Typed | Names after | Field | Undo transactions |
| --- | --- | --- | --- |
| (seeded) | `LFO1 Rate`, `LFO1 AMT`, `LFO1 Gain` | `LFO1 (mixed)` | – |
| `LFO (mixed)` | `LFO Rate`, … | `LFO (mixed)` | 1 |
| `LFO2 (mixed)` | `LFO2 Rate`, … | `LFO2 (mixed)` | 1 |
| `LFO2 (mixed` | unchanged | `LFO2 (mixed` (as typed) | 0 |
| `LFO2 (mixed)` | unchanged (no-op) | `LFO2 (mixed)` | 0 |
| `LFO2 (mixed) (mixed)` | unchanged, toast | restored `LFO2 (mixed)` | 0 |
| `Sub (mixed) X` | `Sub Rate X`, … | `Sub (mixed) X` | 1 |
| `Ab(mixed) X` | `AbRate X`, … (split stays pinned) | `Ab(mixed) X` | 1 |
| `` (cleared) | all empty (stock) | `` | 1 |
| `Env` | all `Env` (stock) | `Env` | 1 |

Notes:
- Calling `Dgc.iHb` outside a transaction has no effect: the names stay unchanged. Renames must run inside the proxy's transaction (`vNj.cfM(String, CuM)` … `vNj.yj()`).
- Bridge limits: `action <id>` splits on spaces, so Bitwig actions whose IDs contain spaces (`Select All`) can't be invoked. `graph-state` reports module types, not user titles, and needs a selected device (gone after undo).
- After undo through the bridge, one undo removed the whole rename chain, and the next one removed a module insertion. Bitwig probably merges consecutive title-change transactions on one selection, like typing. Not verified precisely: the selection proxy is rebuilt after undo.
- Not tested yet: the Settings switch, and the toast's appearance (no error was logged).
