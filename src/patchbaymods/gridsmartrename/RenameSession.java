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

        /** Rename item i to {@code names.get(i)}; {@code next} is the session for the following keystroke. */
        record Apply(List<String> names, RenameSession next) implements Decision {}
    }

    static final String TOAST_SELECTION_CHANGED = "Grid Smart Rename: Selection changed, edit again";
    static final String TOAST_TWO_MARKERS = "Grid Smart Rename: Use (mixed) only once";

    /**
     * Decides one commit. {@code current} are the selected names as they are now, {@code text} the field text.
     * <ul>
     * <li>selection changed since the field was built: skip, toast, rebuild the field</li>
     * <li>empty text: stock (clearing the field leaves smart mode, so a plain name can be typed next)</li>
     * <li>no marker: skip silently (a keystroke that broke the marker must not wipe the middles)</li>
     * <li>two or more markers: skip, toast, restore the field (FR-11)</li>
     * <li>one marker, prefix and suffix unchanged: skip silently, no undo entry (FR-5)</li>
     * <li>one marker: apply, and pin the split for the next keystroke (FR-3)</li>
     * </ul>
     */
    public Decision commit(List<String> current, String text) {
        if (text == null || text.isEmpty()) return new Decision.Stock();
        if (!stillMatches(current)) return new Decision.Skip(TOAST_SELECTION_CHANGED, true);
        Commit commit = RenameEngine.parse(text);
        return switch (commit.kind()) {
            case STOCK -> new Decision.Skip(null, false);
            case REJECT -> new Decision.Skip(TOAST_TWO_MARKERS, true);
            case EDIT -> RenameEngine.apply(pattern, commit)
                    .<Decision>map(renamed -> new Decision.Apply(renamed, new RenameSession(renamed,
                            new Pattern(commit.prefix(), commit.suffix(), pattern.middles()))))
                    .orElse(new Decision.Skip(null, false));
        };
    }

    /** Whether the selection still has exactly the names, in the same order, that the field was built from. */
    public boolean stillMatches(List<String> current) {
        return current != null && names.equals(current);
    }
}
