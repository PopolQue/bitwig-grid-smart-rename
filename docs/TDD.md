# Technical design: Grid Smart Rename

Dec 16, 2026 · @David

## Summary and goals

Grid Smart Rename keeps the shared part of a multi-selection name editable instead of collapsing it to “(mixed)”. With `LFO1 Rate` and `LFO1 AMT` selected, the Name field reads `LFO1 (mixed)`. Changing it to `LFO2 (mixed)` renames the two items to `LFO2 Rate` and `LFO2 AMT`.

Status: draft for review. Everything about Bitwig’s internals is a hypothesis until the discovery phase confirms it.

**Goals**

- Show the shared prefix and suffix of the selected names around a `(mixed)` marker.
- Apply an edit of those shared parts to every selected item, each keeping its own differing middle.
- Make one rename one undo step.
- Fall back to Bitwig’s stock behavior whenever anything is unclear or fails.
- Run on Bitwig 6.1.4 (reference build) and 6.1.7 through Patchbay on macOS.

**Non-goals**

- Regex or find-and-replace dialogs.
- Auto-numbering such as `LFO1`, `LFO2`, `LFO3` (a candidate for a later version).
- Changing single-item renaming.
- Other object types in v1: tracks, devices and clips stay as they are.
- Localizing the marker. It stays the literal text `(mixed)`.

## Background and constraints

The mod runs inside Patchbay, which patches Bitwig’s code in memory at launch and leaves the files on disk untouched ([Patchbay](https://github.com/shaboogen-dev/Patchbay)). A mod is a Java helper jar plus a `mod.json` manifest, built with JDK 25.0.4.1, `javac --release 21` and Python 3 ([building guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/building.md)).

**Version strategy**

| Bitwig build | Role | How the mod gets there |
| --- | --- | --- |
| 6.1.4, macOS | Reference build | Source is written against 6.1.4 names and built for this build |
| 6.1.7, macOS | Verified target | Patchbay translates the 6.1.4 names through its map pack |
| 6.2 beta 2 | Later | Not supported by Patchbay yet. 6.2 entered public beta on 8 December 2026, with the full release planned for early 2027 ([Sonicstate](https://sonicstate.com/news/2026/12/08/bitwig-studio-6-2-event-modulators-stem-separation-ara-2/), [Synthtopia](https://synthtopia.com/content/2026/12/09/bitwig-studio-6-2-enters-public-beta-event-modulators-stem-separation-ara-2)) |

Translation has limits. Patchbay translates mods built against 6.1.3 or 6.1.4 only if every Bitwig name the mod uses has a counterpart on the installed build. Otherwise the mod shows as “Not available” ([mod format](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/mods.md)). The map docs state that translation renames and does not adapt ([map packs](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/maps.md)). A renamed method whose behavior changed between builds therefore maps cleanly and still breaks, so every build gets its own test pass.

**Constraints that shape the design** ([writing guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/writing.md))

- Hooks are `public static` methods in one helper class and run on whatever thread calls the hooked method.
- A `WRAP_RETURN` hook may take only the return value. Arguments must be captured by an `ENTRY` hook into a field.
- Primitive arguments require an `ENTRY` hook.
- One mod can replace a given call only once.
- Bitwig names must not appear in strings. Strings are neither checked at build time nor translated, so a missing name fails only at runtime.

**Environment gap.** The Patchbay build guide is written for Windows and PowerShell. It gives no macOS path for `bitwig.jar` and no macOS log location ([building guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/building.md)). The first milestone establishes both.

## Requirements

The shared parts of the names stay editable, and the differing parts survive an edit. Priorities: M = must, S = should.

**Functional**

| ID | Requirement | Prio |
| --- | --- | --- |
| FR-1 | With two or more differing names selected, the name field shows `prefix(mixed)suffix`, built from the shared prefix and suffix | M |
| FR-2 | With no shared prefix and no shared suffix, the field shows `(mixed)` exactly as stock Bitwig does | M |
| FR-3 | Committing text with exactly one `(mixed)` marker renames each item to new prefix + its own middle + new suffix | M |
| FR-4 | Committing text without the marker sets every name to that text, as stock Bitwig does | M |
| FR-5 | Committing with an unchanged prefix and suffix changes nothing and adds no undo entry | M |
| FR-6 | Cancelling the edit changes nothing | M |
| FR-7 | One rename is one undo step and one redo step | M |
| FR-8 | Splits fall on token boundaries (separators, letter and digit changes, lowercase to uppercase), so `Osc1` and `Osc10` never split the digit run | S |
| FR-9 | A setting limits the feature to Grid modules (default) or extends it to every multi-select name field that shares the code path | S |
| FR-10 | If a selected name already contains the literal text `(mixed)`, smart mode is off for that edit | M |
| FR-11 | Committing text with two or more markers is rejected with a toast and changes nothing | M |

**Non-functional**

| ID | Requirement | Prio |
| --- | --- | --- |
| NFR-1 | Fail open: any exception, failed precondition or unmapped name falls back to stock behavior and writes one log line | M |
| NFR-2 | Single selections are never affected | M |
| NFR-3 | Analysis of 1,000 names takes under 5 ms (design target) | S |
| NFR-4 | The rename engine is pure Java with no Bitwig imports and runs under unit tests outside Bitwig | M |
| NFR-5 | Every Bitwig class, method and field name lives in one binding class | M |
| NFR-6 | No file or network access, and no state beyond memory | M |

## Behavior specification

The field shows the shared parts with a `(mixed)` marker where the names differ. Editing the shared parts rewrites them in every selected item and leaves each item’s own middle alone.

**Display rule.** For two or more selected items whose names are not all equal, the field text is the shared prefix, the literal marker `(mixed)`, then the shared suffix. Without a shared prefix or suffix, the text is just `(mixed)`.

**Commit rule.** Count the markers in the committed text.

| Markers | Result |
| --- | --- |
| 0 | Stock behavior: every item gets the typed text |
| 1 | Text before the marker is the new prefix, text after it the new suffix. Item i is renamed to new prefix + middle i + new suffix. If prefix and suffix are unchanged, nothing happens |
| 2 or more | Edit rejected with a toast, names unchanged |

Before applying, the mod re-reads the selected names. If the selection or its shared parts differ from what the field showed, the edit is rejected with the toast “Selection changed, edit again”. That keeps a rename from landing on the wrong items.

**Worked examples**

| Selected names | Field shows | You type | Result |
| --- | --- | --- | --- |
| `LFO1 Rate`, `LFO1 AMT` | `LFO1 (mixed)` | `LFO2 (mixed)` | `LFO2 Rate`, `LFO2 AMT` |
| `LFO1 Rate`, `LFO2 Rate` | `LFO(mixed) Rate` | `OSC(mixed) Rate` | `OSC1 Rate`, `OSC2 Rate` |
| `Osc1 Rate`, `Osc10 Rate` | `Osc(mixed) Rate` | `Mod(mixed) Rate` | `Mod1 Rate`, `Mod10 Rate` |
| `Osc A Level`, `Osc B Level` | `Osc (mixed) Level` | `Sub (mixed) Gain` | `Sub A Gain`, `Sub B Gain` |
| `LFO`, `LFO Rate` | `LFO(mixed)` | `Env(mixed)` | `Env`, `Env Rate` |
| `Attack`, `Release` | `(mixed)` | `Env` | `Env`, `Env` (stock behavior) |
| `Lead 1`, `Lead 2` | `Lead (mixed)` | `Lead (mixed)` | No change, no undo entry |
| `LFO1 Rate`, `LFO1 AMT` | `LFO1 (mixed)` | `LFO2 (mixed) (mixed)` | Rejected, names unchanged |
| `A (mixed)`, `A 2` | `(mixed)` | any | Stock behavior (a name already contains the marker) |

## Algorithm

The engine splits every selected name into a shared prefix, a shared suffix and a per-item middle, then rebuilds the names from an edited prefix and suffix. It works on Unicode code points and has no Bitwig dependency.

**Token boundaries.** A cut at index i of a name is allowed when i is 0 or the name’s length, or when the character classes on either side of the cut differ. The classes are letter, digit, separator (whitespace and `_ - . / :`) and other. A lowercase letter followed by an uppercase letter also counts as a boundary. A cut is used only if it is allowed in every selected name. This is why `Osc1` and `Osc10` share only `Osc`, never half of a digit run.

```text
analyze(names):            // size >= 2, not all equal, none contains "(mixed)"
  p = commonPrefixLength(names)
  while p > 0 and not boundaryInAll(names, p): p = p - 1
  room = min(length(n) for n in names) - p      // prefix and suffix never overlap
  s = min(commonSuffixLength(names), room)
  while s > 0 and not boundaryInAll(names, length - s): s = s - 1
  middle[i] = names[i][p : length(names[i]) - s]
  return Pattern(prefix = names[0][0:p], suffix = names[0][length - s:], middle[])

display(pattern) = pattern.prefix + "(mixed)" + pattern.suffix

parse(text):
  c = countOccurrences(text, "(mixed)")
  if c == 0: return STOCK
  if c >= 2: return REJECT
  return EDIT(prefix = textBefore, suffix = textAfter)

apply(pattern, edit):
  if edit.prefix == pattern.prefix and edit.suffix == pattern.suffix: return NOOP
  return [ edit.prefix + m + edit.suffix for m in pattern.middle ]
```

**Invariants the unit tests check on generated inputs**

- `prefix + middle[i] + suffix` equals `names[i]` for every item.
- Prefix and suffix never overlap in any name.
- `apply` with an unchanged prefix and suffix returns NOOP.

**Decisions**

- No case folding and no Unicode normalization. Names that look alike but differ in code points are different names.
- The prefix is fixed before the suffix, so overlapping candidates always resolve in the prefix’s favor.
- Boundary snapping is on by default and has no setting. A plain character mode can follow if testing shows people want it.

Cost is O(k × L) for k names of length up to L, so a thousand names are analyzed in well under a frame.

## Architecture

The mod has four parts, and only one of them knows Bitwig’s obfuscated names. That keeps the rename logic testable outside Bitwig and confines every version-specific name to a single class.

| Part | Working name | Responsibility |
| --- | --- | --- |
| Engine | `RenameEngine` | Pure functions `analyze`, `display`, `parse`, `apply`. No Bitwig imports |
| Session | `RenameSession` | Holds the `Pattern` and a fingerprint of the selected names from the moment the field is built until the commit |
| Binding | `BitwigBinding` | Every `@Hook` and every Bitwig class, method and field reference. Reads names, writes names, groups undo |
| Settings | `SmartRenameSettings` | Enable switch and scope on the Mods settings page |

**Data flow**

1. Bitwig builds the name field for a multi-selection and finds that the names differ.
2. The display hook reads the selected names, calls `analyze`, stores the `Pattern` in a `RenameSession` and returns `display(pattern)` instead of `(mixed)`.
3. The user edits and commits. The commit hook passes the text to `parse`.
4. On `EDIT`, the binding re-reads the names, compares them with the session fingerprint and renames item by item inside one undo group.
5. On `STOCK`, `REJECT` or any failure, Bitwig’s own code runs, or a toast explains the rejection.

The session lives in an `@AddField` on the Bitwig object that owns the field. It is collected together with that object, so the mod needs no registry and cannot leak sessions. A `WRAP_RETURN` hook receives only the return value, so an `ENTRY` hook on the same object first captures the selection into that field ([writing guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/writing.md)).

**Hook points to confirm in discovery**

| Hook | Kind | Purpose |
| --- | --- | --- |
| The method that turns a mixed value into the text `(mixed)` | `WRAP_RETURN`, or `REPLACE_CALL` on the call that yields the text | Return `prefix(mixed)suffix` |
| The commit path that fans the typed text out to every selected item | `ENTRY`, or `REPLACE_CALL` on the per-item setter | Supply each item’s own text |
| The undo grouping around that commit | None if the commit already groups, otherwise `ENTRY` and `BEFORE_RETURN` | One undo step per rename |
| Field creation and teardown | `ENTRY` | Create and drop the `RenameSession` |

**Fallback variants.** If the fan-out cannot be intercepted, for example because Bitwig applies the text through a closure, the mod adds its own row to the Inspector for multi-selected Grid modules. The Inspector framework builds Bitwig-styled text fields with `Rows` and can modify blocks as Bitwig builds them ([frameworks guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/frameworks.md)). If that fails too, an action “Rename Selection” with a small prompt is the last resort.

## Discovery plan

Discovery decides which variant gets built, so it comes before any feature code. It ends with a findings note that lists class, method signature and evidence for each hook point.

**Steps**

1. Set up the toolchain on the Mac: JDK 25.0.4.1, Python 3, the Patchbay and Mods repos side by side, and the 6.1.4 `bitwig.jar` under `bitwig/jars/6.1.4/`. Create the compile jar with `java -jar bml-modkit.jar compile-jar <bitwig.jar> <out.jar>`. On the Windows 6.1.4 jar this prints `COMPILE_JAR_OK classes=31619`; record the macOS count ([building guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/building.md)).
2. Search the jar’s string constants for `(mixed)` with `docs/sdk/jarsearch.py`. List every class that holds the text and note whether one code path serves all object types ([writing guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/writing.md)).
3. Use the `callers` and `subclasses` subcommands to follow the display path up to the widget or model that owns the Name field.
4. Read method bodies with `javap -c -p` on the real jar to find the commit: where the typed text becomes a name change on each selected item.
5. Find how Bitwig groups undo steps and whether the commit already uses one.
6. Find how to tell a Grid module selection from any other selection.
7. Write a probe mod that only logs from `ENTRY` hooks on the candidate methods, and confirm they fire when a multi-selection is renamed.
8. Repeat steps 2 to 6 on 6.1.7 and run the offline preparation. `target-resolution.tsv` must contain no `UNMAPPED` row the mod needs ([map packs](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/maps.md)).

**Exit criteria**

- Display and commit sites are identified on 6.1.4, and the probe logs on both.
- The variant is recorded: A (hooks), B (Inspector row) or C (action).
- Names that are missing or changed on 6.1.7 are listed.
- Whether the code path also reaches non-Grid fields is recorded, which sets the default scope.

## Patchbay packaging

The mod ships as a Patchbay mod folder with id `grid-smart-rename`. The id never changes after release, and the display name follows the “Area: What it does” format ([mod format](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/mods.md)).

**Source layout** (`Mods/grid-smart-rename/`)

| Path | Content |
| --- | --- |
| `mod.json` | Metadata, `built_against`, `registrations` |
| `build.json` | `release` 21, `kit` true, `classpath_mods` |
| `src/` | Java: `RenameEngine`, `RenameSession`, `BitwigBinding`, `SmartRenameSettings` |
| `test/` | Plain-Java tests for the engine (the layout allows an optional `test/` folder) |
| `README.md` | Required. Ships with the release |
| `images/` | Optional PNG, JPEG or GIF for the README |

The build writes `targets`, `hooks`, `fields`, `opens` and `helper` into the shipped manifest, so the source manifest does not contain them.

```json
{
  "manifest_version": 2,
  "mod": {
    "id": "grid-smart-rename",
    "name": "Grid: Smart Rename for Multi-selection",
    "version": "0.1.0-dev.1",
    "author": "TBD",
    "description": "Keeps the shared part of multi-selected names editable instead of showing (mixed).",
    "area": "Grid",
    "tags": ["grid", "rename"]
  },
  "built_against": { "bitwig_version": "6.1.4", "platform": "macos", "architecture": "universal" },
  "registrations": []
}
```

The `registrations` entry for the Settings framework and the `classpath_mods` ids (written as `<mod-id>@<version>`) are filled in once the framework ids are read from the Mods repo.

**Build, check, install**

1. Build with `python BML/tools/build_mod.py grid-smart-rename`. It writes `Mods/grid-smart-rename/releases/grid-smart-rename-<version>.zip`.
2. Run the offline check. In a workspace that is `bml_build.py suite 6.1.4 --out ...` followed by `guard_selective.py --prepare ...`, expecting `OFFLINE_PASS` ([building guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/building.md)).
3. Copy the folder into Patchbay’s `mods` folder, tick it in the Patchbay window and start Bitwig from there. The macOS Patchbay build is unsigned, so its first start needs one Terminal line ([Patchbay](https://github.com/shaboogen-dev/Patchbay)).

**Settings and logging.** The Settings framework adds a checkbox (enable) and a dropdown (scope: Grid modules or all multi-select name fields) on the shared Mods page. The mod keeps its own values through `MOD.settings()` ([frameworks guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/frameworks.md), [writing guide](https://github.com/shaboogen-dev/Patchbay/blob/main/docs/sdk/writing.md)). Log lines go through `MOD.log` and appear in Bitwig’s log prefixed with the mod id. The macOS log path is not documented and is recorded during the first spike.
