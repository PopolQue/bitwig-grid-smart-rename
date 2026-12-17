package patchbaymods.gridsmartrename;

import static patchbaymods.gridsmartrename.TestRunner.check;
import static patchbaymods.gridsmartrename.TestRunner.eq;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import patchbaymods.gridsmartrename.RenameSession.Decision;

final class RenameSessionTest {

    static void testSessionOnlyForMixedSelections() {
        eq(Optional.empty(), RenameSession.open(List.of("Gain")));
        eq(Optional.empty(), RenameSession.open(List.of("Gain", "Gain")));
        check(RenameSession.open(List.of("Osc 1", "Osc 2")).isPresent(), "a mixed selection opens a session");
    }

    static void testDisplayComesFromThePattern() {
        eq("Osc (mixed)", RenameSession.open(List.of("Osc 1", "Osc 2")).orElseThrow().display());
    }

    static void testUnchangedSelectionStillMatches() {
        RenameSession s = RenameSession.open(List.of("Osc 1", "Osc 2")).orElseThrow();
        check(s.stillMatches(List.of("Osc 1", "Osc 2")), "same names in the same order match");
    }

    static void testChangedSelectionNoLongerMatches() {
        RenameSession s = RenameSession.open(List.of("Osc 1", "Osc 2")).orElseThrow();
        check(!s.stillMatches(List.of("Osc 1", "Osc 3")), "a renamed item invalidates the session");
        check(!s.stillMatches(List.of("Osc 1", "Osc 2", "Osc 3")), "an added item invalidates the session");
        check(!s.stillMatches(List.of("Osc 2", "Osc 1")), "a reordered selection invalidates the session");
        check(!s.stillMatches(null), "no selection invalidates the session");
    }

    static void testSessionIsASnapshot() {
        List<String> names = new ArrayList<>(List.of("Osc 1", "Osc 2"));
        RenameSession s = RenameSession.open(names).orElseThrow();
        names.set(0, "Sub 1");
        check(s.stillMatches(List.of("Osc 1", "Osc 2")), "later changes to the caller's list don't leak in");
    }

    // --- commit decisions (Bitwig commits the Name field on every keystroke) --------------------

    private static RenameSession lfo() {
        return RenameSession.open(List.of("LFO1 Rate", "LFO1 AMT")).orElseThrow();
    }

    static void testEditAppliesAndPinsTheSplit() {
        Decision d = lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "LFO2 (mixed)");
        Decision.Apply apply = (Decision.Apply) d;
        eq(List.of("LFO2 Rate", "LFO2 AMT"), apply.names());
        eq("LFO2 (mixed)", apply.next().display());
        check(apply.next().stillMatches(List.of("LFO2 Rate", "LFO2 AMT")), "the next session expects the new names");
    }

    static void testKeystrokeByKeystrokeEditKeepsTheMiddles() {
        // "LFO1 (mixed)" -> delete "1" -> "LFO (mixed)" -> type "2" -> "LFO2 (mixed)"; then "Ab" straight against the marker
        RenameSession s = lfo();
        List<String> names = List.of("LFO1 Rate", "LFO1 AMT");
        for (String typed : List.of("LFO (mixed)", "LFO2 (mixed)", "LFO2(mixed)", "L(mixed)", "(mixed)", "A(mixed)", "Ab(mixed)")) {
            Decision.Apply apply = (Decision.Apply) s.commit(names, typed);
            names = apply.names();
            s = apply.next();
            eq(typed, s.display()); // the field never jumps under the caret
        }
        eq(List.of("AbRate", "AbAMT"), names);
    }

    static void testBrokenMarkerIsIgnored() {
        eq(new Decision.Skip(null, false), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "LFO1 (mixed"));
        eq(new Decision.Stock(), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "E"));
    }

    static void testBrokenMarkerVariantsAreIgnored() {
        List<String> names = List.of("LFO1 Rate", "LFO1 AMT");
        RenameSession s = lfo();
        for (String broken : List.of("LFO1 (mixed", "LFO1 mixed)", "LFO1 (mixaed)", "LFO1 (mized)", "LFO1 (mied)",
                "LFO1 (mixe", "LFO1 (mix", "LFO1 (mi", "LFO1 (m", "LFO1 (", "LFO1 )", "LFO1 ed)")) {
            eq(new Decision.Skip(null, false), s.commit(names, broken));
        }
        // Once the entire marker is deleted back to just the shared prefix, it is a plain rename
        eq(new Decision.Stock(), s.commit(names, "LFO1 "));
    }

    static void testPlainRenameWithoutClearingReturnsStock() {
        eq(new Decision.Stock(), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "E"));
        eq(new Decision.Stock(), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "Env"));
        eq(new Decision.Stock(), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "LFO1 Sub"));

        RenameSession unshared = RenameSession.open(List.of("Attack", "Release")).orElseThrow();
        List<String> names = List.of("Attack", "Release");
        eq(new Decision.Stock(), unshared.commit(names, "E"));
        eq(new Decision.Stock(), unshared.commit(names, "Env"));
        eq(new Decision.Stock(), unshared.commit(names, "("));
        eq(new Decision.Skip(null, false), unshared.commit(names, "(mixed"));
    }

    static void testClearedFieldLeavesSmartMode() {
        eq(new Decision.Stock(), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), ""));
    }

    static void testClearingFieldAfterSelectionChangedIsRejected() {
        Decision.Skip empty = (Decision.Skip) lfo().commit(List.of("LFO1 Rate", "LFO9 AMT"), "");
        check(empty.toast() != null && empty.toast().contains("Selection changed"), "toast: " + empty.toast());
        check(empty.restoreDisplay(), "empty text after selection change must restore display");

        Decision.Skip nul = (Decision.Skip) lfo().commit(List.of("LFO1 Rate", "LFO9 AMT"), null);
        check(nul.toast() != null && nul.toast().contains("Selection changed"), "toast: " + nul.toast());
        check(nul.restoreDisplay(), "null text after selection change must restore display");
    }

    static void testEditCreatingMarkerTurnsSmartModeOff() {
        RenameSession s = RenameSession.open(List.of("(mix", "foo")).orElseThrow();
        Decision.Apply apply = (Decision.Apply) s.commit(List.of("(mix", "foo"), "(mixed)ed)");
        eq(List.of("(mixed)", "fooed)"), apply.names());
        eq(null, apply.next());
    }

    static void testApplyNamesAreImmutable() {
        Decision.Apply apply = (Decision.Apply) lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "LFO2 (mixed)");
        boolean threw = false;
        try {
            apply.names().set(0, "Mutated");
        } catch (UnsupportedOperationException expected) {
            threw = true;
        }
        check(threw, "Decision.Apply.names() must be immutable");
    }

    static void testUnchangedTextIsSkippedSilently() {
        eq(new Decision.Skip(null, false), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "LFO1 (mixed)"));
    }

    static void testTwoMarkersAreRejectedWithAToast() {
        Decision.Skip skip = (Decision.Skip) lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), "LFO2 (mixed) (mixed)");
        check(skip.toast() != null && skip.restoreDisplay(), "a rejected edit tells the user and restores the field");
    }

    static void testChangedSelectionIsRejectedWithAToast() {
        Decision.Skip skip = (Decision.Skip) lfo().commit(List.of("LFO1 Rate", "LFO9 AMT"), "LFO2 (mixed)");
        check(skip.toast() != null && skip.toast().contains("Selection changed"), "toast: " + skip.toast());
        check(skip.restoreDisplay(), "the field is rebuilt from the current selection");
    }

    static void testNullTextIsStock() {
        eq(new Decision.Stock(), lfo().commit(List.of("LFO1 Rate", "LFO1 AMT"), null));
    }
}
