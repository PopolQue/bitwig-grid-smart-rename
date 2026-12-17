package patchbaymods.gridsmartrename;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The rename logic, free of any Bitwig dependency (docs/TDD.md, "Algorithm").
 *
 * <p>Splits the selected names into a shared prefix, a shared suffix and a per-item middle, shows the
 * shared parts around the {@code (mixed)} marker, and rebuilds the names from an edited prefix and
 * suffix. Works on Unicode code points; cuts fall on token boundaries only.
 */
public final class RenameEngine {
    /** The literal marker Bitwig shows for differing values. Never localized. */
    public static final String MARKER = "(mixed)";

    private RenameEngine() {}

    /** The shared prefix and suffix of a selection and each item's own middle, in selection order. */
    public record Pattern(String prefix, String suffix, List<String> middles) {
        public Pattern {
            middles = List.copyOf(middles);
        }
    }

    /** What a committed text asks for. {@code prefix} and {@code suffix} are set for {@link Kind#EDIT} only. */
    public record Commit(Kind kind, String prefix, String suffix) {
        public enum Kind {
            /** No marker: Bitwig's own behavior, every item gets the typed text. */
            STOCK,
            /** Exactly one marker: rewrite the shared parts. */
            EDIT,
            /** Two or more markers: refuse and change nothing. */
            REJECT
        }

        static final Commit STOCK_COMMIT = new Commit(Kind.STOCK, null, null);
        static final Commit REJECT_COMMIT = new Commit(Kind.REJECT, null, null);
    }

    /**
     * Analyzes a selection. Empty when smart mode doesn't apply: fewer than two names, all names equal,
     * a {@code null} name, or a name that already contains the marker (FR-10).
     */
    public static Optional<Pattern> analyze(List<String> names) {
        if (names == null || names.size() < 2) return Optional.empty();
        int k = names.size();
        int[][] cps = new int[k][];
        boolean allEqual = true;
        int minLength = Integer.MAX_VALUE;
        for (int i = 0; i < k; i++) {
            String name = names.get(i);
            if (name == null || name.contains(MARKER)) return Optional.empty();
            if (allEqual && !name.equals(names.get(0))) allEqual = false;
            cps[i] = name.codePoints().toArray();
            minLength = Math.min(minLength, cps[i].length);
        }
        if (allEqual) return Optional.empty();

        int p = commonPrefixLength(cps, minLength);
        while (p > 0 && !boundaryInAll(cps, p, false)) p--;

        int room = minLength - p; // prefix and suffix never overlap
        int s = commonSuffixLength(cps, room);
        while (s > 0 && !boundaryInAll(cps, s, true)) s--;

        List<String> middles = new ArrayList<>(k);
        for (int[] name : cps) middles.add(new String(name, p, name.length - p - s));
        int[] first = cps[0];
        return Optional.of(new Pattern(new String(first, 0, p), new String(first, first.length - s, s), middles));
    }

    /** The field text for a pattern: prefix, marker, suffix. Just the marker when nothing is shared (FR-2). */
    public static String display(Pattern pattern) {
        return pattern.prefix() + MARKER + pattern.suffix();
    }

    /** Reads a committed text by its number of markers. */
    public static Commit parse(String text) {
        if (text == null) return Commit.STOCK_COMMIT;
        int first = text.indexOf(MARKER);
        if (first < 0) return Commit.STOCK_COMMIT;
        if (text.indexOf(MARKER, first + MARKER.length()) >= 0) return Commit.REJECT_COMMIT;
        return new Commit(Commit.Kind.EDIT, text.substring(0, first), text.substring(first + MARKER.length()));
    }

    /**
     * The new names for an {@link Commit.Kind#EDIT}, in selection order. Empty when the prefix and suffix are
     * unchanged (FR-5: nothing to do, no undo entry).
     */
    public static Optional<List<String>> apply(Pattern pattern, Commit edit) {
        if (edit.kind() != Commit.Kind.EDIT) throw new IllegalArgumentException("not an edit: " + edit.kind());
        if (edit.prefix().equals(pattern.prefix()) && edit.suffix().equals(pattern.suffix())) return Optional.empty();
        List<String> renamed = new ArrayList<>(pattern.middles().size());
        for (String middle : pattern.middles()) renamed.add(edit.prefix() + middle + edit.suffix());
        return Optional.of(renamed);
    }

    // --- internals -----------------------------------------------------------------------------

    private static int commonPrefixLength(int[][] cps, int limit) {
        int n = 0;
        while (n < limit) {
            int c = cps[0][n];
            for (int[] name : cps) if (name[n] != c) return n;
            n++;
        }
        return n;
    }

    private static int commonSuffixLength(int[][] cps, int limit) {
        int n = 0;
        while (n < limit) {
            int c = cps[0][cps[0].length - 1 - n];
            for (int[] name : cps) if (name[name.length - 1 - n] != c) return n;
            n++;
        }
        return n;
    }

    /** Whether a cut is allowed in every name; {@code fromEnd} counts the cut from each name's end. */
    private static boolean boundaryInAll(int[][] cps, int cut, boolean fromEnd) {
        for (int[] name : cps) if (!isBoundary(name, fromEnd ? name.length - cut : cut)) return false;
        return true;
    }

    /** A cut before index i: never before a combining mark; else at either end, between classes, or lower-to-upper. */
    static boolean isBoundary(int[] name, int i) {
        if (i <= 0 || i >= name.length) return true;
        int after = name[i];
        if (isCombiningMark(after)) return false;
        int j = i - 1;
        while (j > 0 && isCombiningMark(name[j])) j--;
        int before = name[j];
        if (charClass(before) != charClass(after)) return true;
        return Character.isLowerCase(before) && Character.isUpperCase(after);
    }

    private static boolean isCombiningMark(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static final int LETTER = 0, DIGIT = 1, SEPARATOR = 2, OTHER = 3;

    private static int charClass(int cp) {
        if (Character.isLetter(cp)) return LETTER;
        if (Character.isDigit(cp)) return DIGIT;
        if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || "_-./:".indexOf(cp) >= 0) return SEPARATOR;
        return OTHER;
    }
}
