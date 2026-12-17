package patchbaymods.gridsmartrename;

import static patchbaymods.gridsmartrename.TestRunner.check;
import static patchbaymods.gridsmartrename.TestRunner.eq;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import patchbaymods.gridsmartrename.RenameEngine.Commit;
import patchbaymods.gridsmartrename.RenameEngine.Pattern;

final class RenameEngineTest {

    // --- helpers -------------------------------------------------------------------------------

    private static Pattern analyze(String... names) {
        return RenameEngine.analyze(List.of(names)).orElseThrow(() -> new AssertionError("no pattern for " + Arrays.toString(names)));
    }

    private static String shows(String... names) {
        return RenameEngine.display(analyze(names));
    }

    /** Runs the whole flow: analyze, then commit {@code typed}. Returns the new names, or empty for NOOP. */
    private static Optional<List<String>> rename(String typed, String... names) {
        Commit commit = RenameEngine.parse(typed);
        eq(Commit.Kind.EDIT, commit.kind());
        return RenameEngine.apply(analyze(names), commit);
    }

    // --- worked examples from docs/TDD.md ------------------------------------------------------

    static void testSharedPrefixWithWordSuffix() {
        eq("LFO1 (mixed)", shows("LFO1 Rate", "LFO1 AMT"));
        eq(Optional.of(List.of("LFO2 Rate", "LFO2 AMT")), rename("LFO2 (mixed)", "LFO1 Rate", "LFO1 AMT"));
    }

    static void testDifferingDigitBetweenPrefixAndSuffix() {
        eq("LFO(mixed) Rate", shows("LFO1 Rate", "LFO2 Rate"));
        eq(Optional.of(List.of("OSC1 Rate", "OSC2 Rate")), rename("OSC(mixed) Rate", "LFO1 Rate", "LFO2 Rate"));
    }

    static void testDigitRunsAreNeverSplit() {
        eq("Osc(mixed) Rate", shows("Osc1 Rate", "Osc10 Rate"));
        eq(Optional.of(List.of("Mod1 Rate", "Mod10 Rate")), rename("Mod(mixed) Rate", "Osc1 Rate", "Osc10 Rate"));
    }

    static void testPrefixAndSuffixBothEdited() {
        eq("Osc (mixed) Level", shows("Osc A Level", "Osc B Level"));
        eq(Optional.of(List.of("Sub A Gain", "Sub B Gain")), rename("Sub (mixed) Gain", "Osc A Level", "Osc B Level"));
    }

    static void testOneNameIsThePrefixOfAnother() {
        eq("LFO(mixed)", shows("LFO", "LFO Rate"));
        eq(Optional.of(List.of("Env", "Env Rate")), rename("Env(mixed)", "LFO", "LFO Rate"));
    }

    static void testNothingSharedShowsStockMarker() {
        eq("(mixed)", shows("Attack", "Release"));
        eq(Commit.Kind.STOCK, RenameEngine.parse("Env").kind());
    }

    static void testUnchangedEditIsNoop() {
        eq("Lead (mixed)", shows("Lead 1", "Lead 2"));
        eq(Optional.empty(), rename("Lead (mixed)", "Lead 1", "Lead 2"));
    }

    static void testTwoMarkersAreRejected() {
        eq(Commit.Kind.REJECT, RenameEngine.parse("LFO2 (mixed) (mixed)").kind());
        eq(Commit.Kind.REJECT, RenameEngine.parse("(mixed)(mixed)").kind());
    }

    static void testNameAlreadyContainingMarkerTurnsSmartModeOff() {
        eq(Optional.empty(), RenameEngine.analyze(List.of("A (mixed)", "A 2")));
    }

    // --- when the engine stays out of the way ---------------------------------------------------

    static void testSingleSelectionIsNeverAnalyzed() {
        eq(Optional.empty(), RenameEngine.analyze(List.of("LFO1 Rate")));
        eq(Optional.empty(), RenameEngine.analyze(List.of()));
        eq(Optional.empty(), RenameEngine.analyze(null));
    }

    static void testEqualNamesAreNotMixed() {
        eq(Optional.empty(), RenameEngine.analyze(List.of("Gain", "Gain", "Gain")));
    }

    static void testNullNameTurnsSmartModeOff() {
        eq(Optional.empty(), RenameEngine.analyze(Arrays.asList("Gain", null)));
    }

    // --- parse ---------------------------------------------------------------------------------

    static void testParseSplitsAroundTheMarker() {
        Commit c = RenameEngine.parse("Sub (mixed) Gain");
        eq(Commit.Kind.EDIT, c.kind());
        eq("Sub ", c.prefix());
        eq(" Gain", c.suffix());
    }

    static void testParseMarkerOnly() {
        Commit c = RenameEngine.parse("(mixed)");
        eq(Commit.Kind.EDIT, c.kind());
        eq("", c.prefix());
        eq("", c.suffix());
    }

    static void testParseIsCaseSensitive() {
        eq(Commit.Kind.STOCK, RenameEngine.parse("LFO (Mixed)").kind());
        eq(Commit.Kind.STOCK, RenameEngine.parse("").kind());
        eq(Commit.Kind.STOCK, RenameEngine.parse(null).kind());
    }

    static void testDeletingTheSharedPartsKeepsOnlyTheMiddles() {
        eq(Optional.of(List.of("A", "B")), rename("(mixed)", "Osc A Level", "Osc B Level"));
    }

    // --- token boundaries (FR-8) ---------------------------------------------------------------

    static void testLowerToUpperIsABoundary() {
        eq("osc(mixed)", shows("oscRate", "oscGain"));
        eq(List.of("Rate", "Gain"), analyze("oscRate", "oscGain").middles());
    }

    static void testUpperToLowerIsNotABoundary() {
        // "LFORate" / "LFOGain": the cut after "LFO" sits between two letters, upper to upper, so it is not allowed
        eq("(mixed)", shows("LFORate", "LFOGain"));
    }

    static void testSeparatorsAreBoundaries() {
        eq("Osc_(mixed)", shows("Osc_1", "Osc_2"));
        eq("Osc-(mixed)", shows("Osc-1", "Osc-2"));
        eq("a.(mixed)", shows("a.x1", "a.y2"));
        eq("a/(mixed)", shows("a/x1", "a/y2"));
        eq("a:(mixed)", shows("a:x1", "a:y2"));
    }

    static void testSharedLettersInsideAWordAreNotSplit() {
        eq("(mixed)", shows("Rate", "Gate"));
        eq("(mixed)", shows("Attack", "Track"));
    }

    static void testCommonSuffixIsSnappedToo() {
        // "Rate X" and "Gate X" share "ate X", but "ate" starts inside a word: the suffix snaps back to " X"
        eq("(mixed) X", shows("Rate X", "Gate X"));
    }

    static void testThreeOrMoreNames() {
        Pattern p = analyze("Osc1 Level", "Osc2 Level", "Osc12 Level");
        eq("Osc(mixed) Level", RenameEngine.display(p));
        eq(List.of("1", "2", "12"), p.middles());
    }

    static void testPrefixAndSuffixNeverOverlap() {
        // "a a" is both a prefix and a suffix of "a a a": taken together they would overlap in the shorter name
        Pattern p = analyze("a a", "a a a");
        check(p.prefix().length() + p.suffix().length() <= "a a".length(), "overlap: " + p);
        eq("a a", p.prefix() + p.middles().get(0) + p.suffix());
        eq("a a a", p.prefix() + p.middles().get(1) + p.suffix());
    }

    // --- code points ---------------------------------------------------------------------------

    static void testSurrogatePairsAreNeverSplit() {
        // U+1D49C and U+1D49E share their high surrogate; a char-based prefix would cut through it
        String a = new String(Character.toChars(0x1D49C)), c = new String(Character.toChars(0x1D49E));
        Pattern p = analyze(a + " Rate", c + " Rate");
        eq("(mixed) Rate", RenameEngine.display(p));
        eq(List.of(a, c), p.middles());
    }

    static void testAstralLettersInSharedPrefix() {
        String a = new String(Character.toChars(0x1D49C));
        eq(a + " (mixed)", shows(a + " 1", a + " 2"));
    }

    static void testCombiningMarksAreNeverSplitFromBaseLetter() {
        // NFD "Cafe\u0301" vs "Cafe": combining acute accent belongs to 'e', so it must not be detached into a suffix
        Pattern p = analyze("Cafe\u0301 1", "Cafe 1");
        eq("(mixed) 1", RenameEngine.display(p));
        eq(List.of("Cafe\u0301", "Cafe"), p.middles());

        // No mid-word split immediately after an accented letter
        eq("(mixed)", shows("Cafe\u0301s", "Cafe\u0301t"));

        // CamelCase and letter-to-digit boundaries after an accented letter are preserved
        eq("Cafe\u0301(mixed)", shows("Cafe\u0301Rate", "Cafe\u0301Gain"));
        eq("Cafe\u0301(mixed)", shows("Cafe\u03011", "Cafe\u03012"));
    }

    // --- invariants on generated inputs --------------------------------------------------------

    private static final String[] TOKENS = { "LFO", "Osc", "osc", "Rate", "AMT", "1", "2", "10", " ", "_", "-", ".", "A", "b", "é", "ß", "(", ")", "x" };

    private static String randomName(Random r) {
        StringBuilder sb = new StringBuilder();
        int n = 1 + r.nextInt(5);
        for (int i = 0; i < n; i++) sb.append(TOKENS[r.nextInt(TOKENS.length)]);
        return sb.toString();
    }

    static void testInvariantsOnGeneratedInputs() {
        Random r = new Random(20261216L);
        int analyzed = 0;
        for (int round = 0; round < 20_000; round++) {
            List<String> names = new ArrayList<>();
            String shared = r.nextBoolean() ? randomName(r) : "";
            String tail = r.nextBoolean() ? randomName(r) : "";
            int k = 2 + r.nextInt(4);
            for (int i = 0; i < k; i++) names.add(shared + (r.nextInt(4) == 0 ? "" : randomName(r)) + tail);
            Optional<Pattern> maybe = RenameEngine.analyze(names);
            if (maybe.isEmpty()) {
                check(names.stream().distinct().count() == 1 || names.stream().anyMatch(s -> s.contains("(mixed)")),
                        "analyze refused a valid selection: " + names);
                continue;
            }
            analyzed++;
            Pattern p = maybe.get();
            int minCodePoints = Integer.MAX_VALUE;
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                eq(name, p.prefix() + p.middles().get(i) + p.suffix());
                minCodePoints = Math.min(minCodePoints, name.codePointCount(0, name.length()));
            }
            check(p.prefix().codePointCount(0, p.prefix().length()) + p.suffix().codePointCount(0, p.suffix().length()) <= minCodePoints,
                    "prefix and suffix overlap: " + names + " -> " + p);
            Commit same = RenameEngine.parse(RenameEngine.display(p));
            if (!p.prefix().contains("(mixed)") && !p.suffix().contains("(mixed)")) {
                eq(Commit.Kind.EDIT, same.kind());
                eq(Optional.empty(), RenameEngine.apply(p, same));
            }
        }
        check(analyzed > 10_000, "generator produced too few analyzable selections: " + analyzed);
    }

    // --- performance (NFR-3, a design target) --------------------------------------------------

    static void testThousandNamesUnderFiveMilliseconds() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 1000; i++) names.add("Module Group " + i + " Level Rate");
        for (int i = 0; i < 200; i++) RenameEngine.analyze(names); // warm up
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 50; i++) {
            long t0 = System.nanoTime();
            RenameEngine.analyze(names);
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.printf("  perf: analyze(1000 names) best of 50 = %.3f ms%n", best / 1e6);
        check(best < 5_000_000L, "analyze of 1,000 names took " + best / 1e6 + " ms");
    }
}
