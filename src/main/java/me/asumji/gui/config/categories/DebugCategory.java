package me.asumji.gui.config.categories;

import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class DebugCategory {
    @Expose
    @ConfigOption(name = "Mania Debug", desc = "Shows every mania detection step in chat and writes the details to the log.\nMania Display or Last Mania Message (Misc > Vampire Slayer) has to be enabled.")
    @ConfigEditorBoolean
    public boolean maniaDebug = false;
}
