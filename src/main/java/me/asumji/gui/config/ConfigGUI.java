package me.asumji.gui.config;

import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.Config;
import io.github.notenoughupdates.moulconfig.annotations.*;
import io.github.notenoughupdates.moulconfig.common.text.StructuredText;
import me.asumji.AsuAddons;
import me.asumji.gui.config.categories.DebugCategory;
import me.asumji.gui.config.categories.DungeonCategory;
import me.asumji.gui.config.categories.MainCategory;
import me.asumji.gui.config.categories.MiscCategory;

public class ConfigGUI extends Config {
    @Override
    public StructuredText getTitle() {
        return StructuredText.of("§6§lAsuAddons v"+AsuAddons.MOD_VERSION +" §7- §5MoulConfig §bby Moulberry & nea89o");
    }

    @Expose
    @Category(name = "Main", desc = "General Mod Settings.")
    public MainCategory mainCategory = new MainCategory();

    @Expose
    @Category(name = "Dungeons", desc = "All features around dungeons.")
    public DungeonCategory dungeonCategory = new DungeonCategory();

    @Expose
    @Category(name = "Misc", desc = "All Miscellaneous features.")
    public MiscCategory miscCategory = new MiscCategory();

    @Expose
    @Category(name = "Debug", desc = "Options to help find issues with features.")
    public DebugCategory debugCategory = new DebugCategory();
}