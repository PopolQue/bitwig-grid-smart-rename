package patchbaymods.gridsmartrename.devtest;

import bml.actions.ActionProvider;
import bml.actions.Actions;

/** The self-test's two actions (shortcut and Commander only; the Grid Bridge runs them with `action <id>`). */
public final class DevTestActions implements ActionProvider {
    public DevTestActions() {}

    @Override
    public void declare(Actions actions) {
        actions.action("grid_smart_rename_devtest_report", "Smart Rename Self-test: Report").onRun(c -> guarded(DevTest::report));
        actions.action("grid_smart_rename_devtest_select_recent", "Smart Rename Self-test: Select Recent Modules").onRun(c -> guarded(() -> DevTest.selectRecent(8)));
        actions.action("grid_smart_rename_devtest_run", "Smart Rename Self-test: Run").onRun(c -> guarded(DevTest::run));
    }

    private static void guarded(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            DevTest.MOD.log("DEVTEST FAIL action threw", t);
        }
    }
}
