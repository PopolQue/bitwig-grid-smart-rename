# Grid: Smart Rename for Multi-selection

A [Patchbay](https://github.com/shaboogen-dev/Patchbay) mod for Bitwig Studio.

With several Grid modules selected, Bitwig's Name field shows `(mixed)` as soon as their names differ. This mod keeps the shared part of the names editable instead:

| Selected names | Field shows | You type | Result |
| --- | --- | --- | --- |
| `LFO1 Rate`, `LFO1 AMT` | `LFO1 (mixed)` | `LFO2 (mixed)` | `LFO2 Rate`, `LFO2 AMT` |
| `Osc A Level`, `Osc B Level` | `Osc (mixed) Level` | `Sub (mixed) Gain` | `Sub A Gain`, `Sub B Gain` |

Text without the `(mixed)` marker renames every item to that text, just like stock Bitwig. One rename is one undo step.

**Status:** in development. The current build is a probe that only logs and does not change Bitwig's behavior.

Runs on Bitwig Studio 6.1.4 (macOS) through Patchbay.
