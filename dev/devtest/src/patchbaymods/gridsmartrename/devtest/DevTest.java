package patchbaymods.gridsmartrename.devtest;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import bitwig.obf.Bg1; // a selection (the objects selected in a panel)
import bitwig.obf.sWu; // the multi-selection proxy for Grid modules
import bitwig.obf.vNj; // base of the property proxies: opens their undo transaction
import bitwig.obf.yxm; // the "module" selection kind: builds the proxy for a module selection
import bml.api.Arg;
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;
import com.bitwig.flt.document.core.master.device.Dgc; // a nameable document object; Grid modules extend it

/** Dev-only self-test. Remembers the latest Grid selection proxy and drives it like the Inspector does. */
public final class DevTest {
    static final Bml.Mod MOD = Bml.mod("grid-smart-rename-devtest");
    private static volatile WeakReference<sWu> latest = new WeakReference<>(null);
    private static volatile WeakReference<Bg1> moduleSelection = new WeakReference<>(null);
    /** Modules seen in recent selections, oldest first (dev only: strong references are fine). */
    private static final List<Object> recent = new ArrayList<>();

    private DevTest() {}

    /** Every display refresh of a Grid selection: remember the proxy. */
    @Hook(target = sWu.class, method = "ERO", at = At.ENTRY, id = "remember-selection")
    public static void rememberSelection(@This sWu selection) {
        latest = new WeakReference<>(selection);
        synchronized (recent) {
            for (Object m : selection.bI_()) { // bI_: the selected modules
                recent.remove(m);
                recent.add(m);
            }
            while (recent.size() > 8) recent.remove(0);
        }
    }

    private static volatile int transactions;

    /** A property proxy opens an undo transaction: count the Grid selection's ones. */
    @Hook(target = vNj.class, method = "cfM(Ljava/lang/String;Lcom/bitwig/ramona/core/CuM;)V", at = At.ENTRY, id = "count-transactions")
    public static void countTransactions(@This vNj proxy) {
        if (proxy instanceof sWu) transactions++;
    }

    /** Bitwig builds the module proxy for a selection: remember that selection object. */
    @Hook(target = yxm.class, method = "Hnt(LBg1;Lcom/bitwig/flt/document/core/master/g2L;)LvNj;", at = At.ENTRY, id = "remember-module-selection")
    public static void rememberModuleSelection(@Arg(0) Bg1 selection) {
        moduleSelection = new WeakReference<>(selection);
    }

    /** Selects the last {@code n} distinct modules seen in selections (e.g. the ones just inserted). */
    static void selectRecent(int n) {
        Bg1 sel = moduleSelection.get();
        List<Object> pick;
        synchronized (recent) {
            pick = new ArrayList<>(recent.subList(Math.max(0, recent.size() - n), recent.size()));
        }
        if (sel == null || pick.size() < 2) {
            MOD.log("DEVTEST select-recent: selection=" + sel + " recent=" + pick.size() + " (insert two modules first)");
            return;
        }
        sel.cfM(pick); // replace the selection with these objects
        MOD.log("DEVTEST select-recent: selected " + pick.size() + " modules");
    }

    static void report() {
        sWu sel = latest.get();
        if (sel == null) { MOD.log("DEVTEST report: no Grid selection seen yet"); return; }
        MOD.log("DEVTEST report: names=" + names(sel) + " field=" + q(sel.Ucl())); // Ucl: the Name field text
    }

    private static final String[] MIDDLES = { "Rate", "Depth", "Phase", "Shape", "Skew", "Sync" };

    static void run() {
        sWu sel = latest.get();
        if (sel == null || sel.bI_().size() < 2) { // bI_: the selected modules
            MOD.log("DEVTEST FAIL setup: select two or more Grid modules first (seen: " + (sel == null ? "none" : names(sel)) + ")");
            return;
        }
        int k = sel.bI_().size();
        int pass = 0, fail = 0;
        try {
            // Seed distinct names directly on the modules, then let Bitwig refresh the field through the stock path
            List<String> seed = names(k, "LFO1 ", "");
            seed(sel, seed);
            MOD.log("DEVTEST seeded names=" + names(sel) + " field=" + q(sel.Ucl()));
            int[] r;
            r = step(sel, null, seed, "LFO1 (mixed)", "display after seeding"); pass += r[0]; fail += r[1];
            r = step(sel, "LFO (mixed)", names(k, "LFO ", ""), "LFO (mixed)", "delete the 1", 1); pass += r[0]; fail += r[1];
            r = step(sel, "LFO2 (mixed)", names(k, "LFO2 ", ""), "LFO2 (mixed)", "type 2", 1); pass += r[0]; fail += r[1];
            r = step(sel, "LFO2 (mixed", names(k, "LFO2 ", ""), "LFO2 (mixed", "broken marker is ignored", 0); pass += r[0]; fail += r[1];
            r = step(sel, "LFO2 (mixed)", names(k, "LFO2 ", ""), "LFO2 (mixed)", "marker restored, unchanged: no-op", 0); pass += r[0]; fail += r[1];
            r = step(sel, "LFO2 (mixed) (mixed)", names(k, "LFO2 ", ""), "LFO2 (mixed)", "two markers rejected, field restored", 0); pass += r[0]; fail += r[1];
            r = step(sel, "Mod (mixed) Out", names(k, "Mod ", " Out"), "Mod (mixed) Out", "edit prefix and add suffix", 1); pass += r[0]; fail += r[1];
            r = step(sel, "LFO(mixed) Out", names(k, "LFO", " Out"), "LFO(mixed) Out", "prefix straight against the middle stays pinned", 1); pass += r[0]; fail += r[1];

            // Regression 1: deleting all shared prefix & suffix down to "(mixed)" must still rename (not skip!)
            r = step(sel, "(mixed)", names(k, "", ""), "(mixed)", "delete shared parts down to (mixed)", 1); pass += r[0]; fail += r[1];
            r = step(sel, "LFO3 (mixed)", names(k, "LFO3 ", ""), "LFO3 (mixed)", "type prefix after (mixed)", 1); pass += r[0]; fail += r[1];

            // Regression 2: plain rename without clearing first (shared and unshared)
            List<String> lfoAll = repeated(k, "LFO");
            r = step(sel, "LFO", lfoAll, "LFO", "plain rename directly from shared smart field", 1); pass += r[0]; fail += r[1];
            List<String> unshared = new ArrayList<>(k);
            for (int i = 0; i < k; i++) unshared.add(MIDDLES[i % MIDDLES.length] + (i >= MIDDLES.length ? "_" + i : ""));
            seed(sel, unshared);
            r = step(sel, null, unshared, "(mixed)", "unshared names show (mixed)", -1); pass += r[0]; fail += r[1];
            List<String> modLfo = repeated(k, "Mod LFO");
            r = step(sel, "Mod LFO", modLfo, "Mod LFO", "plain rename directly from unshared (mixed)", 1); pass += r[0]; fail += r[1];

            // Regression 3: transitioning to equal names on the same sWu clears SessionField
            seed(sel, lfoAll);
            List<String> lfoMain = repeated(k, "LFO Main");
            r = step(sel, "LFO Main", lfoMain, "LFO Main", "edit after external equal-name refresh", 1); pass += r[0]; fail += r[1];

            // Regression 4: selection-changed refusal when a module now contains "(mixed)" restores "(mixed)"
            seed(sel, seed);
            List<String> withMarker = new ArrayList<>(seed);
            withMarker.set(0, "LFO (mixed)");
            setModulesOnly(sel, withMarker);
            r = step(sel, "LFO2 (mixed)", withMarker, "(mixed)", "external (mixed) change refuses and restores (mixed)", 0); pass += r[0]; fail += r[1];

            // Regression 5: live Settings toggle refreshes field immediately and falls back to stock
            try {
                seed(sel, seed);
                setSmartRenameEnabled(false);
                r = step(sel, null, seed, "(mixed)", "disabling setting immediately refreshes field to (mixed)", -1); pass += r[0]; fail += r[1];
                List<String> literal = repeated(k, "LFO2 (mixed)");
                r = step(sel, "LFO2 (mixed)", literal, "LFO2 (mixed)", "while disabled, edit runs stock", 1); pass += r[0]; fail += r[1];
                seed(sel, seed);
                setSmartRenameEnabled(true);
                r = step(sel, null, seed, "LFO1 (mixed)", "re-enabling setting immediately restores smart field", -1); pass += r[0]; fail += r[1];
            } finally {
                setSmartRenameEnabled(true);
            }

            List<String> empty = repeated(k, "");
            r = step(sel, "", empty, null, "cleared field: stock, every name empty", 1); pass += r[0]; fail += r[1];
            r = step(sel, "LFO", lfoAll, "LFO", "plain name after clearing: stock", 1); pass += r[0]; fail += r[1];
        } catch (Throwable t) {
            fail++;
            MOD.log("DEVTEST FAIL exception", t);
        }
        MOD.log("DEVTEST DONE pass=" + pass + " fail=" + fail);
    }

    private static void seed(sWu sel, List<String> targetNames) {
        setModulesOnly(sel, targetNames);
        sel.ERO(); // recompute the Name field from the modules' names
    }

    private static void setModulesOnly(sWu sel, List<String> targetNames) {
        List<?> items = sel.bI_();
        sel.cfM("Smart Rename self-test", sel.MRY(sel.tp2().eLY())); // open an undo transaction, as sWu's own rename does
        for (int i = 0; i < targetNames.size(); i++) ((Dgc) items.get(i)).iHb(targetNames.get(i)); // set a module's name
        sel.yj(); // close the transaction
    }

    private static List<String> repeated(int k, String value) {
        List<String> out = new ArrayList<>(k);
        for (int i = 0; i < k; i++) out.add(value);
        return out;
    }

    private static void setSmartRenameEnabled(boolean on) throws Exception {
        Class<?> cls = Class.forName("patchbaymods.gridsmartrename.SmartRenameSettings");
        cls.getMethod("setEnabled", boolean.class).invoke(null, on);
    }

    /** Types {@code text} (null: no typing), then checks the module names and, unless null, the field text. */
    private static int[] step(sWu sel, String text, List<String> wantNames, String wantField, String label) {
        return step(sel, text, wantNames, wantField, label, -1);
    }

    /** As above; {@code wantTx} (unless -1) is the number of undo transactions the keystroke must open. */
    private static int[] step(sWu sel, String text, List<String> wantNames, String wantField, String label, int wantTx) {
        int before = transactions;
        if (text != null) sel.MRY(text); // the Name field's setter, as the Inspector calls it
        int tx = transactions - before;
        List<String> gotNames = names(sel);
        String gotField = sel.Ucl(); // the Name field text
        boolean ok = gotNames.equals(wantNames) && (wantField == null || wantField.equals(gotField)) && (wantTx < 0 || tx == wantTx);
        MOD.log("DEVTEST " + (ok ? "PASS" : "FAIL") + " " + label + ": typed=" + q(text) + " names=" + gotNames
                + (ok ? "" : " want=" + wantNames) + " field=" + q(gotField) + " tx=" + tx + (ok || wantField == null ? "" : " wantField=" + q(wantField)));
        return ok ? new int[] { 1, 0 } : new int[] { 0, 1 };
    }

    private static List<String> names(int k, String prefix, String suffix) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < k; i++) out.add(prefix + MIDDLES[i % MIDDLES.length] + (i >= MIDDLES.length ? String.valueOf(i) : "") + suffix);
        return out;
    }

    private static List<String> names(sWu sel) {
        List<String> out = new ArrayList<>();
        for (Object o : sel.bI_()) out.add(o instanceof Dgc d ? d.Ai() : Objects.toString(o)); // Ai: a module's name
        return out;
    }

    private static String q(String s) {
        return s == null ? "null" : '"' + s + '"';
    }
}
