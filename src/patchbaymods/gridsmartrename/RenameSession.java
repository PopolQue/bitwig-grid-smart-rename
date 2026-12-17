package patchbaymods.gridsmartrename;

import java.util.List;
import java.util.Optional;

import patchbaymods.gridsmartrename.RenameEngine.Commit;
import patchbaymods.gridsmartrename.RenameEngine.Pattern;

/**
 * One multi-selection edit, from the moment the Name field is built until the commit. Holds the pattern the
 * field showed and a snapshot of the names it came from, so a commit can refuse when the selection changed
 * in between ("Selection changed, edit again"). Immutable; free of any Bitwig dependency.
 *
 * <p>Bitwig commits the Name field on every keystroke, so one edit is a chain of commits. After each applied
 * keystroke the session is replaced by {@link Decision.Apply#next()}: same middles, the typed prefix and
 * suffix. The split stays pinned while the user types, and the field never changes under the caret.
 */
public final class RenameSession {
    private final List<String> names;
    private final Pattern pattern;

    private RenameSession(List<String> names, Pattern pattern) {
        this.names = names;
        this.pattern = pattern;
    }

    /** A session for a mixed selection, or empty where smart mode doesn't apply. */
    public static Optional<RenameSession> open(List<String> names) {
        return RenameEngine.analyze(names).map(p -> new RenameSession(List.copyOf(names), p));
    }

    public Pattern pattern() {
        return pattern;
    }

    /** The text the Name field shows instead of the bare marker. */
    public String display() {
        return RenameEngine.display(pattern);
    }

    /** What Bitwig's commit should do with one keystroke's text. */
    public sealed interface Decision {
        /** Let Bitwig set every item to the text (stock behavior; leaves smart mode). */
        record Stock() implements Decision {}

        /** Change nothing. {@code toast} (or null) tells the user why; {@code restoreDisplay} rebuilds the field. */
        record Skip(String toast, boolean restoreDisplay) implements Decision {}

        /** Rename item i to {@code names.get(i)}; {@code next} is the session for the following keystroke, or {@code null} if smart mode no longer applies. */
        record Apply(List<String> names, RenameSession next) implements Decision {}
    }

    static final String TOAST_SELECTION_CHANGED = "Grid Smart Rename: Selection changed, edit again";
    static final String TOAST_TWO_MARKERS = "Grid Smart Rename: Use (mixed) only once";

    /**
     * Decides one commit. {@code current} are the selected names as they are now, {@code text} the field text.
     * <ul>
     * <li>selection changed since the field was built: skip, toast, rebuild the field</li>
     * <li>empty text: stock (clearing the field leaves smart mode, so a plain name can be typed next)</li>
     * <li>no marker, looking like a broken {@code (mixed)} token: skip silently (avoid wiping middles on an accidental keystroke)</li>
     * <li>no marker, plain rename: stock (every item gets the typed text, leaves smart mode)</li>
     * <li>two or more markers: skip, toast, restore the field (FR-11)</li>
     * <li>one marker, prefix and suffix unchanged: skip silently, no undo entry (FR-5)</li>
     * <li>one marker: apply, and pin the split for the next keystroke (FR-3), or exit smart mode if a name now contains {@code (mixed)} (FR-10)</li>
     * </ul>
     */
    public Decision commit(List<String> current, String text) {
        if (!stillMatches(current)) return new Decision.Skip(TOAST_SELECTION_CHANGED, true);
        if (text == null || text.isEmpty()) return new Decision.Stock();
        Commit commit = RenameEngine.parse(text);
        return switch (commit.kind()) {
            case STOCK -> looksLikeBrokenMarker(pattern, text) ? new Decision.Skip(null, false) : new Decision.Stock();
            case REJECT -> new Decision.Skip(TOAST_TWO_MARKERS, true);
            case EDIT -> RenameEngine.apply(pattern, commit)
                    .<Decision>map(renamed -> {
                        List<String> copy = List.copyOf(renamed);
                        boolean hasMarker = copy.stream().anyMatch(n -> n.contains(RenameEngine.MARKER));
                        RenameSession next = hasMarker ? null
                                : new RenameSession(copy, new Pattern(commit.prefix(), commit.suffix(), pattern.middles()));
                        return new Decision.Apply(copy, next);
                    })
                    .orElse(new Decision.Skip(null, false));
        };
    }

    /**
     * True when a 0-marker text looks like the user accidentally broke the {@code (mixed)} token while keeping
     * the surrounding shared prefix and suffix, rather than intentionally replacing the whole field with a plain name.
     */
    static boolean looksLikeBrokenMarker(Pattern pattern, String text) {
        String prefix = pattern.prefix(), suffix = pattern.suffix();
        if (text.length() < prefix.length() + suffix.length()) return false;
        if (!text.startsWith(prefix) || !text.endsWith(suffix)) return false;
        String mid = text.substring(prefix.length(), text.length() - suffix.length());
        if (mid.isEmpty()) return false;
        if (editDistanceAtMostOne(mid, RenameEngine.MARKER)) return true;
        if (mid.length() >= 2 && (RenameEngine.MARKER.startsWith(mid) || RenameEngine.MARKER.endsWith(mid))) return true;
        return (!prefix.isEmpty() || !suffix.isEmpty()) && (mid.equals("(") || mid.equals(")"));
    }

    private static boolean editDistanceAtMostOne(String a, String b) {
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1) return false;
        int i = 0, j = 0, edits = 0;
        while (i < la && j < lb) {
            if (a.charAt(i) == b.charAt(j)) {
                i++;
                j++;
            } else {
                if (++edits > 1) return false;
                if (la > lb) i++;
                else if (lb > la) j++;
                else { i++; j++; }
            }
        }
        if (i < la || j < lb) edits++;
        return edits <= 1;
    }

    /** Whether the selection still has exactly the names, in the same order, that the field was built from. */
    public boolean stillMatches(List<String> current) {
        return current != null && names.equals(current);
    }
}
