package patchbaymods.gridsmartrename;

import static patchbaymods.gridsmartrename.TestRunner.check;
import static patchbaymods.gridsmartrename.TestRunner.eq;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
}
