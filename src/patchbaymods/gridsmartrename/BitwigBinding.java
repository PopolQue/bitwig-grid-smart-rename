package patchbaymods.gridsmartrename;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import bitwig.obf.sWu; // the multi-selection proxy for Grid modules: its title is the Name field (a name, or "(mixed)")
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.master.device.Dgc; // a nameable document object; Grid modules extend it
import com.bitwig.flt.document.core.master.device.rSf; // a Grid module

import patchbaymods.gridsmartrename.RenameSession.Decision;

/**
 * Every hook of the mod, and (with {@link SessionField}) every Bitwig name it uses. See docs/findings.md.
 *
 * <p>Display: in {@code sWu.ERO}, the write of {@code "(mixed)"} is replaced by the session's
 * {@code prefix(mixed)suffix}. Commit: {@code sWu.cfM(String)} runs on every keystroke; the ENTRY hook decides
 * (pure Java, {@link RenameSession#commit}), the replaced {@code "(mixed)".equals} test skips Bitwig's fan-out
 * when nothing should change, and the replaced per-module setter gives each module its own name. Bitwig's
 * own transaction around the fan-out keeps one keystroke one undo step.
 *
 * <p>Fail open (NFR-1): any failure logs and leaves Bitwig's stock behavior in place.
 */
public final class BitwigBinding {
    static final Bml.Mod MOD = Bml.mod("grid-smart-rename");

    /** What the running commit was decided to do; set at ENTRY, cleared before return. UI thread only. */
    private static final class Plan {
        final sWu owner;
        final Map<Object, String> names;
        final RenameSession next;
        final Decision.Skip skip;
        boolean inRename;

        Plan(sWu owner, Map<Object, String> names, RenameSession next, Decision.Skip skip) {
            this.owner = owner;
            this.names = names;
            this.next = next;
            this.skip = skip;
        }
    }

    private static final ThreadLocal<Plan> PLAN = new ThreadLocal<>();

    /** Live mixed Grid selection proxies, tracked weakly so toggling the setting can refresh open Name fields. */
    private static final Set<sWu> LIVE_SELECTIONS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private BitwigBinding() {}

    /** Refreshes active mixed Grid selection Name fields immediately when the enable checkbox toggles. */
    static void onEnabledChanged() {
        List<sWu> snapshot;
        synchronized (LIVE_SELECTIONS) {
            snapshot = new ArrayList<>(LIVE_SELECTIONS);
        }
        for (sWu selection : snapshot) {
            try {
                if (selection != null && !selection.bI_().isEmpty()) selection.ERO(); // recompute the Name field
            } catch (Throwable t) {
                MOD.log("could not refresh Name field after toggling setting", t);
            }
        }
    }

    // --- display ---------------------------------------------------------------------------------

    /** Replaces {@code this.Hnt("(mixed)")} in {@code sWu.ERO}: the title written when the names differ. */
    @Hook(target = sWu.class, method = "ERO", at = At.REPLACE_CALL, callOwner = sWu.class, call = "Hnt", occurrence = 1,
          id = "show-shared-parts")
    public static void showSharedParts(sWu selection, String stockText) {
        String text = stockText;
        try {
            LIVE_SELECTIONS.add(selection);
            text = sharedTitle(selection, stockText);
        } catch (Throwable t) {
            clearSessionQuietly(selection);
            MOD.log("display failed, showing stock text", t);
        }
        selection.Hnt(text); // write the title the Name field shows
    }

    /** Clears any stale session when {@code sWu.ERO} completes on the unmixed (equal / single / empty) path. */
    @Hook(target = sWu.class, method = "ERO", at = At.BEFORE_RETURN, id = "clear-unmixed-session")
    public static void clearUnmixedSession(@This sWu selection) {
        try {
            LIVE_SELECTIONS.remove(selection);
            SessionField.set(selection, null);
        } catch (Throwable t) {
            MOD.log("could not clear session on unmixed display", t);
        }
    }

    /** The title for a mixed selection: pinned during a rename, verified against actual names after, else opened fresh. */
    private static String sharedTitle(sWu selection, String stockText) {
        if (!SmartRenameSettings.enabled()) {
            SessionField.set(selection, null);
            return stockText;
        }
        RenameSession session = SessionField.get(selection);
        Plan plan = PLAN.get();
        if (plan != null && plan.owner == selection) {
            if (plan.inRename) { // during a fan-out the names are half renamed: keep the pin
                RenameSession pinned = plan.next != null ? plan.next : session;
                return pinned != null ? pinned.display() : stockText;
            }
            List<String> actual = names(selection);
            if (plan.next != null && plan.next.stillMatches(actual)) {
                SessionField.set(selection, plan.next);
                return plan.next.display();
            }
            session = RenameSession.open(actual).orElse(null);
            SessionField.set(selection, session);
            return session != null ? session.display() : stockText;
        }
        List<String> names = names(selection);
        if (session == null || !session.stillMatches(names)) {
            session = RenameSession.open(names).orElse(null);
            SessionField.set(selection, session);
        }
        return session != null ? session.display() : stockText;
    }

    // --- commit ----------------------------------------------------------------------------------

    /** Before Bitwig's commit of one keystroke's text: decide what it should do. */
    @Hook(target = sWu.class, method = "cfM(Ljava/lang/String;)V", at = At.ENTRY, id = "decide-commit")
    public static void decideCommit(@This sWu selection, @bml.api.Arg(0) String text) {
        PLAN.remove();
        try {
            if (!SmartRenameSettings.enabled()) {
                SessionField.set(selection, null);
                return;
            }
            RenameSession session = SessionField.get(selection);
            if (session == null) return; // not a smart field: stock
            List<?> items = selection.bI_(); // the selected modules, in selection order
            Decision decision = session.commit(names(items), text);
            if (decision instanceof Decision.Stock) {
                SessionField.set(selection, null);
            } else if (decision instanceof Decision.Skip skip) {
                PLAN.set(new Plan(selection, null, null, skip));
            } else if (decision instanceof Decision.Apply apply) {
                Map<Object, String> planned = new IdentityHashMap<>();
                for (int i = 0; i < items.size(); i++) planned.put(items.get(i), apply.names().get(i));
                PLAN.set(new Plan(selection, planned, apply.next(), null));
            }
        } catch (Throwable t) {
            PLAN.remove();
            MOD.log("commit decision failed, renaming as stock Bitwig does", t);
        }
    }

    /** Replaces {@code text.equals("(mixed)")} in {@code sWu.cfM(String)}: true skips the whole fan-out. */
    @Hook(target = sWu.class, method = "cfM(Ljava/lang/String;)V", at = At.REPLACE_CALL,
          callOwner = String.class, call = "equals", occurrence = 1, id = "skip-fan-out")
    public static boolean skipFanOut(String text, Object marker) {
        try {
            Plan plan = PLAN.get();
            if (plan != null) {
                if (plan.skip != null) return true; // no transaction, no rename, no undo entry
                if (plan.names != null) return false; // apply plan: never skip even when text equals "(mixed)"
            }
        } catch (Throwable t) {
            MOD.log("skip decision failed, using stock behavior", t);
        }
        return text.equals(marker);
    }

    /** Replaces {@code module.iHb(text)} in the fan-out loop: each module gets its own new name. */
    @Hook(target = sWu.class, method = "cfM(Ljava/lang/String;)V", at = At.REPLACE_CALL,
          callOwner = rSf.class, call = "iHb", occurrence = 1, id = "rename-each-module")
    public static void renameEachModule(rSf module, String text) {
        String name = text;
        Plan active = null;
        try {
            Plan plan = PLAN.get();
            if (plan != null && plan.names != null) {
                String planned = plan.names.get(module);
                name = planned != null ? planned : module.Ai(); // not in the plan: leave its name alone
                active = plan;
            }
        } catch (Throwable t) {
            MOD.log("per-module rename lookup failed, using stock text", t);
        }
        if (active != null) {
            active.inRename = true;
            try {
                module.iHb(name); // set the module's name
            } finally {
                active.inRename = false;
            }
        } else {
            module.iHb(name); // set the module's name
        }
    }

    /** After Bitwig's commit: clear the plan; for a refused edit, rebuild the field and tell the user why. */
    @Hook(target = sWu.class, method = "cfM(Ljava/lang/String;)V", at = At.BEFORE_RETURN, id = "finish-commit")
    public static void finishCommit(@This sWu selection) {
        Plan plan = PLAN.get();
        PLAN.remove();
        if (plan == null || plan.skip == null) return;
        if (plan.skip.restoreDisplay()) {
            try {
                selection.ERO(); // rebuilds smart display, stock "(mixed)", plain name, or clears session
            } catch (Throwable t) {
                MOD.log("could not restore the Name field after a refused edit", t);
            }
        }
        if (plan.skip.toast() != null) {
            try {
                Notifications.toast(plan.skip.toast());
            } catch (Throwable t) {
                MOD.log("could not show notification toast", t);
            }
        }
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static void clearSessionQuietly(sWu selection) {
        try {
            SessionField.set(selection, null);
        } catch (Throwable ignored) {}
    }

    /** The names of the selected modules, in selection order. */
    private static List<String> names(sWu selection) {
        return names(selection.bI_()); // the selected modules
    }

    private static List<String> names(List<?> items) {
        List<String> names = new ArrayList<>(items.size());
        for (Object item : items) names.add(item instanceof Dgc d ? d.Ai() : null); // Ai: its name; null turns smart mode off
        return names;
    }
}
