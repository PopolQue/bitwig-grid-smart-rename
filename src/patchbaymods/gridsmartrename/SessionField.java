package patchbaymods.gridsmartrename;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

import bitwig.obf.sWu; // the multi-selection proxy for Grid modules: one per selection
import bml.api.AddField;

/**
 * The {@link RenameSession} of a Grid module selection, kept in a field added to Bitwig's selection proxy, so it
 * is collected with the proxy (no registry, no leak). Its own class, so loading the hooks doesn't load sWu.
 */
final class SessionField {
    @AddField(target = sWu.class, name = "grid_smart_rename$session", type = Object.class)
    static final VarHandle SESSION = handle();

    private SessionField() {}

    static RenameSession get(sWu selection) {
        return SESSION.get(selection) instanceof RenameSession session ? session : null;
    }

    static void set(sWu selection, RenameSession session) {
        SESSION.set(selection, session);
    }

    private static VarHandle handle() {
        try {
            return MethodHandles.privateLookupIn(sWu.class, MethodHandles.lookup())
                    .findVarHandle(sWu.class, "grid_smart_rename$session", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
