package me.asumji.util;

import me.asumji.gui.config.ConfigManager;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

//Nick sources adapted from https://github.com/ooTruffle/NickHider
public class Nick {
    private static final Pattern NICKED_PATTERN = Pattern.compile("^\\s*You are now nicked as (\\w{1,16})");
    private static final Pattern RESET_PATTERN = Pattern.compile("^\\s*Your nick has been reset");

    public static void init() {
        ClientReceiveMessageEvents.ALLOW_GAME.register(Nick::onChatMessage);
    }

    private static boolean onChatMessage(Component text, boolean b) {
        String message = StringUtil.stripColor(text.getString());
        Matcher matcher = NICKED_PATTERN.matcher(message);
        if (matcher.find()) setNick(matcher.group(1));
        else if (RESET_PATTERN.matcher(message).find()) setNick("");
        return true;
    }

    //Hypixel keeps the nick between sessions without announcing it again, so it has to be saved
    private static void setNick(String nick) {
        ConfigManager.getConfig().mainCategory.nick = nick;
        ConfigManager.saveConfig("nick");
    }

    //All nicks the player might currently have, empty if not nicked
    public static Set<String> getNicks() {
        Set<String> nicks = new LinkedHashSet<>();
        String savedNick = ConfigManager.getConfig().mainCategory.nick;
        if (savedNick != null && !savedNick.isEmpty()) nicks.add(savedNick);
        String tabName = getTabName();
        if (tabName.matches("\\w{1,16}") && !tabName.equalsIgnoreCase(Minecraft.getInstance().getUser().getName())) nicks.add(tabName);
        return nicks;
    }

    //The player's own tab list entry is sent with the nick as its name while nicked
    public static String getTabName() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) return "";
        PlayerInfo info = minecraft.getConnection().getPlayerInfo(minecraft.player.getUUID());
        return info == null ? "" : info.getProfile().name();
    }
}
