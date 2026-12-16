package patchbaymods.gridsmartrename;

import java.util.ArrayList;
import java.util.List;

import bitwig.obf.jaU; // base of the multi-selection property proxies: holds the shared title shown in the Name field
import bitwig.obf.sWu; // the multi-selection proxy for Grid modules (title = the modules' names, or "(mixed)")
import bitwig.obf.vNj; // base of the property proxies: opens and closes their undo transaction
import bml.api.Arg;
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;
import com.bitwig.flt.document.core.master.device.Dgc; // a nameable document object; Grid modules extend it

/**
 * PROBE build (0.1.0-dev.1): logging-only ENTRY hooks on the display and commit sites found in discovery
 * (docs/findings.md). Changes nothing in Bitwig. Every Bitwig name of the mod lives in this class.
 */
public final class BitwigBinding {
    static final Bml.Mod MOD = Bml.mod("grid-smart-rename");

    private BitwigBinding() {}

    /** Display site: recomputes the shared title from the selected modules' names. */
    @Hook(target = sWu.class, method = "ERO", at = At.ENTRY, id = "probe-display")
    public static void probeDisplay(@This sWu selection) {
        try {
            log("display", selection, "names=" + names(selection));
        } catch (Throwable t) {
            MOD.log("probe-display failed", t);
        }
    }

    /** UI setter of the shared title (called through the module_properties descriptor). */
    @Hook(target = jaU.class, method = "MRY(Ljava/lang/String;)V", at = At.ENTRY, id = "probe-title-set")
    public static void probeTitleSet(@This jaU proxy, @Arg(0) String text) {
        try {
            log("title-set", proxy, "text=" + quote(text));
        } catch (Throwable t) {
            MOD.log("probe-title-set failed", t);
        }
    }

    /** Commit site: the Grid override that fans the text out to every selected module. */
    @Hook(target = sWu.class, method = "cfM(Ljava/lang/String;)V", at = At.ENTRY, id = "probe-commit")
    public static void probeCommit(@This sWu selection, @Arg(0) String text) {
        try {
            log("commit", selection, "text=" + quote(text) + " names=" + names(selection));
        } catch (Throwable t) {
            MOD.log("probe-commit failed", t);
        }
    }

    /** Raw write of the shared title: what the Name field will show. */
    @Hook(target = jaU.class, method = "Hnt(Ljava/lang/String;)V", at = At.ENTRY, id = "probe-title-write")
    public static void probeTitleWrite(@This jaU proxy, @Arg(0) String text) {
        try {
            log("title-write", proxy, "text=" + quote(text));
        } catch (Throwable t) {
            MOD.log("probe-title-write failed", t);
        }
    }

    /** Opens the undo transaction of a property change. */
    @Hook(target = vNj.class, method = "cfM(Ljava/lang/String;Lcom/bitwig/ramona/core/CuM;)V", at = At.ENTRY, id = "probe-undo-begin")
    public static void probeUndoBegin(@This vNj proxy, @Arg(0) String label) {
        try {
            if (proxy instanceof sWu) log("undo-begin", proxy, "label=" + quote(label));
        } catch (Throwable t) {
            MOD.log("probe-undo-begin failed", t);
        }
    }

    /** Closes the undo transaction of a property change. */
    @Hook(target = vNj.class, method = "yj", at = At.ENTRY, id = "probe-undo-end")
    public static void probeUndoEnd(@This vNj proxy) {
        try {
            if (proxy instanceof sWu) log("undo-end", proxy, "");
        } catch (Throwable t) {
            MOD.log("probe-undo-end failed", t);
        }
    }

    /** Per-item name setter (modules, and other nameable objects). */
    @Hook(target = Dgc.class, method = "iHb(Ljava/lang/String;)V", at = At.ENTRY, id = "probe-item-rename")
    public static void probeItemRename(@This Dgc item, @Arg(0) String name) {
        try {
            log("item-rename", item, "from=" + quote(item.Ai()) + " to=" + quote(name)); // Ai: its current name
        } catch (Throwable t) {
            MOD.log("probe-item-rename failed", t);
        }
    }

    // --- helpers -------------------------------------------------------------------------------

    /** The names of the selected modules, in selection order. */
    static List<String> names(jaU proxy) {
        List<?> items = proxy.bI_(); // the selected modules
        List<String> names = new ArrayList<>(items.size());
        for (Object item : items) names.add(item instanceof Dgc d ? d.Ai() : String.valueOf(item)); // Ai: a module's name
        return names;
    }

    private static void log(String event, Object self, String details) {
        MOD.log("probe " + event + " [" + self.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(self))
                + " thread=" + Thread.currentThread().getName() + "] " + details);
    }

    private static String quote(String s) {
        return s == null ? "null" : '"' + s + '"';
    }
}
