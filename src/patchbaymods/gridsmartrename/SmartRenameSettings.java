package patchbaymods.gridsmartrename;

import bml.api.Settings;
import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.Section;

/** The mod's switch on the shared "Mods" settings page (Framework: Settings). The mod keeps the value. */
public final class SmartRenameSettings implements PreferenceProvider {
    private static final String ENABLED = "enabled";
    private static volatile Settings store;

    public SmartRenameSettings() {}

    @Override
    public void declare(Preferences preferences) {
        Page mods = preferences.page("mods", "Mods"); // the shared page: same ID and label in every mod
        Section mine = preferences.section(mods, "grid_smart_rename", "Smart Rename for Multi-selection");
        preferences.checkbox(ENABLED, "Keep the shared part of multi-selected Grid module names editable")
                .in(mine)
                .value(SmartRenameSettings::enabled, SmartRenameSettings::setEnabled);
    }

    /** On by default. Read on the UI thread for every display and commit: a lookup in memory. */
    static boolean enabled() {
        return settings().getBoolean(ENABLED, true);
    }

    public static void setEnabled(boolean on) {
        settings().putBoolean(ENABLED, on);
        BitwigBinding.onEnabledChanged();
    }

    private static Settings settings() {
        Settings s = store;
        if (s == null) store = s = BitwigBinding.MOD.settings();
        return s;
    }
}
