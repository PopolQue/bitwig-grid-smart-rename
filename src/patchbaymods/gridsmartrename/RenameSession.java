package patchbaymods.gridsmartrename;

import java.util.List;
import java.util.Optional;

import patchbaymods.gridsmartrename.RenameEngine.Pattern;

/**
 * One multi-selection edit, from the moment the Name field is built until the commit. Holds the pattern the
 * field showed and a snapshot of the names it came from, so a commit can refuse when the selection changed
 * in between ("Selection changed, edit again"). Immutable; free of any Bitwig dependency.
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

    /** Whether the selection still has exactly the names, in the same order, that the field was built from. */
    public boolean stillMatches(List<String> current) {
        return current != null && names.equals(current);
    }
}
