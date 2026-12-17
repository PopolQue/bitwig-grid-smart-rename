# Grid: Smart Rename for Multi-selection

A [Patchbay](https://github.com/shaboogen-dev/Patchbay) mod for Bitwig Studio.

With several Grid modules selected, Bitwig's Name field shows `(mixed)` as soon as their names differ. This mod keeps the shared part of the names editable instead:

| Selected names | Field shows | You type | Result |
| --- | --- | --- | --- |
| `LFO1 Rate`, `LFO1 AMT` | `LFO1 (mixed)` | `LFO2 (mixed)` | `LFO2 Rate`, `LFO2 AMT` |
| `Osc A Level`, `Osc B Level` | `Osc (mixed) Level` | `Sub (mixed) Gain` | `Sub A Gain`, `Sub B Gain` |

Text without the `(mixed)` marker renames every item to that text, just like stock Bitwig. One rename is one undo step.

**Status:** `0.1.0`. Bitwig applies the Name field on every keystroke, so the split between shared parts and each module's own part stays fixed while you type. Accidental single-keystroke breaks of the `(mixed)` marker (such as deleting `)`) are ignored so your per-module names aren't wiped, while replacing the field with a plain name (or clearing it first) renames every module to that plain name. Turn the feature off under Settings > Mods.

## Install

1. Download `grid-smart-rename-0.1.0.zip` from [GitHub Releases](https://github.com/PopolQue/bitwig-grid-smart-rename/releases).
2. Drag and drop the `.zip` onto the Patchbay window (or use **Add Mod…** / `Cmd+O` / `Ctrl+O`).
3. Make sure **Framework: Settings** (`preferences-composition-framework`) and **Framework: Notifications** (`notifications-framework`) are installed and enabled in Patchbay.
4. Launch Bitwig Studio from Patchbay.

Built against Bitwig Studio 6.1.4 (macOS) and translated by Patchbay's map packs for other supported Bitwig 6.x versions and platforms (Windows, macOS, Linux).
