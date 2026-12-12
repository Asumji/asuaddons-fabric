package me.asumji.features;

import io.github.notenoughupdates.moulconfig.ChromaColour;
import me.asumji.AsuAddons;
import me.asumji.gui.config.ConfigManager;
import me.asumji.util.Nick;
import me.asumji.util.Shortcuts;
import me.asumji.util.Variables;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static me.asumji.util.Rendering.*;

//Boss Detection adapted from https://github.com/zhenga8533/VolcAddons/blob/main/features/rift/VampireSlayer.js
public class ManiaFix {
    private static final Pattern MANIA_PATTERN = Pattern.compile("MANIA (\\d+(?:\\.\\d+)?)");
    private static final Pattern QUEST_PATTERN = Pattern.compile("^\\s*(?:» Slay [\\d,]+ Combat XP worth of Vampires|SLAYER QUEST (?:COMPLETE|FAILED)!)");
    private static final Pattern TIER_PATTERN = Pattern.compile("Riftstalker Bloodfiend (III|II|IV|I|V)\\b");
    private static final Map<String, Integer> TIER_MANIAS = Map.of("I", 1, "II", 1, "III", 2, "IV", 2, "V", 3);
    //Remaining mania seconds at which the safe blocks change
    private static final double[] MANIA_TIMES = {24.8, 21.6, 18.3, 15.1, 11.9, 8.6, 5.3, 2.0};
    private static final int RING_RADIUS = 14;
    private static final double RING_WIDTH = 2.5;
    //The stand bobs between roughly 4 and 4.5 blocks above the floor block
    private static final double FLOOR_OFFSET = 3.75;
    //The boss can stand on higher/lower blocks and the mania also covers stairs, walls etc. so multiple layers are scanned
    private static final int LAYER_RANGE = 4;
    //Only if the first scan of a stage found nothing, a later scan must never replace a result as overlapping manias cover the blocks
    private static final int RESCAN_TICKS = 20;
    private static final int RESCAN_INTERVAL = 5;
    //Ticks without mania before the next one is counted, so a short name change doesn't count twice
    private static final int MANIA_GAP_TICKS = 20;
    private static final int DEBUG_INTERVAL = 2000;

    private static final Map<String, String> debugStates = new HashMap<>();
    private static final Map<String, Long> debugTimes = new HashMap<>();

    public static UUID bossUUID = null;
    public static int maniaStage = 0;
    public static int maniaCount = 0;
    public static int ticksSinceMania = MANIA_GAP_TICKS;
    public static boolean lastManiaAnnounced = false;
    public static int rescanTicks = 0;
    public static List<BlockPos> safeBlocks = new ArrayList<>();
    public static Vec3 ringCenter = Vec3.ZERO;
    public static double ringDistance = 0;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(ManiaFix::tick);
        ClientReceiveMessageEvents.ALLOW_GAME.register(ManiaFix::onChatMessage);
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(ManiaFix::extractAndDrawWaypoint);
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((minecraftClient, clientWorld) -> resetBoss());
    }

    private static void tick(Minecraft minecraftClient) {
        if (minecraftClient.player == null || minecraftClient.level == null) return;
        boolean maniaDisplay = ConfigManager.getConfig().miscCategory.vampireAccordion.maniaDisplay;
        if (!maniaDisplay && ConfigManager.getConfig().miscCategory.vampireAccordion.lastManiaText.isBlank()) {
            resetBoss();
            return;
        }
        if (bossUUID == null) {
            findBoss(minecraftClient);
            return;
        }

        Entity boss = minecraftClient.level.getEntity(bossUUID);
        if (boss == null) {
            debug("boss", "§cBoss stand isn't loaded anymore", () -> "uuid=" + bossUUID);
            resetMania();
            return;
        }
        debug("boss", "§aBoss stand is loaded", () -> "name=\"" + boss.getCustomName() + "\" pos=" + boss.position());
        Matcher matcher = MANIA_PATTERN.matcher(getStandName(boss));
        if (!matcher.find()) {
            debug("mania", "§eNot in mania", () -> "name=\"" + getStandName(boss) + "\"");
            ticksSinceMania++;
            resetMania();
            return;
        }
        if (ticksSinceMania >= MANIA_GAP_TICKS) maniaCount++;
        ticksSinceMania = 0;
        announceLastMania(minecraftClient);

        double timeLeft = Double.parseDouble(matcher.group(1));
        boolean newStage = false;
        while (maniaStage < MANIA_TIMES.length && timeLeft <= MANIA_TIMES[maniaStage]) {
            maniaStage++;
            newStage = true;
        }
        debug("mania", "§aIn mania, stage " + maniaStage + "/" + MANIA_TIMES.length, () -> "timeLeft=" + timeLeft);
        if (!maniaDisplay) {
            rescanTicks = 0;
            safeBlocks = new ArrayList<>();
        } else if (newStage) {
            rescanTicks = RESCAN_TICKS;
            safeBlocks = new ArrayList<>();
            scanMania(minecraftClient, boss);
        } else if (safeBlocks.isEmpty() && rescanTicks > 0 && --rescanTicks % RESCAN_INTERVAL == 0) {
            scanMania(minecraftClient, boss);
        }
    }

    private static void announceLastMania(Minecraft minecraftClient) {
        String message = ConfigManager.getConfig().miscCategory.vampireAccordion.lastManiaText;
        if (lastManiaAnnounced || message.isBlank()) return;
        Matcher matcher = TIER_PATTERN.matcher(StringUtil.stripColor(String.join(" ", Variables.getScoreboard())));
        if (!matcher.find()) {
            debug("tier", "§cNo boss tier on the scoreboard", () -> "lines=" + Variables.getScoreboard());
            return;
        }
        String tier = matcher.group(1);
        int totalManias = TIER_MANIAS.get(tier);
        debug("tier", "§aTier " + tier + ", mania " + maniaCount + "/" + totalManias, () -> "lines=" + Variables.getScoreboard());
        if (maniaCount != totalManias) return;
        lastManiaAnnounced = true;
        BlockPos pos = minecraftClient.player.blockPosition();
        debug("announce", "§aAnnouncing Last Mania", () -> "pc x: " + pos.getX() + ", y: " + pos.getY() + ", z: " + pos.getZ() + " Last Mania!");
        minecraftClient.player.connection.sendCommand("pc " + message.replace("{coords}", "x: {x}, y: {y}, z: {z}").replace("{x}", String.valueOf(pos.getX())).replace("{y}", String.valueOf(pos.getY())).replace("{z}", String.valueOf(pos.getZ())));
    }

    private static void findBoss(Minecraft minecraftClient) {
        String scoreboard = StringUtil.stripColor(String.join(" ", Variables.getScoreboard()));
        boolean bossSpawned = scoreboard.contains("Slay the boss!");
        boolean inRift = scoreboard.contains("Rift Dimension");
        debug("scoreboard", "Scoreboard: \"Slay the boss!\" " + (bossSpawned ? "§afound" : "§cmissing") + "§r, \"Rift Dimension\" " + (inRift ? "§afound" : "§cmissing"), () -> "lines=" + Variables.getScoreboard());
        if (!bossSpawned || !inRift) return;

        List<ArmorStand> stands = minecraftClient.level.getEntitiesOfClass(ArmorStand.class, minecraftClient.player.getBoundingBox().inflate(16), Entity::hasCustomName);
        String playerName = minecraftClient.player.getScoreboardName();
        List<String> ownerNames = new ArrayList<>();
        ownerNames.add(getOwnerName(playerName));
        for (String nick : Nick.getNicks()) ownerNames.add(getOwnerName(nick));
        boolean ownerFound = false;
        for (ArmorStand owner : stands) {
            if (!ownerNames.contains(getStandName(owner))) continue;
            ownerFound = true;
            for (ArmorStand stand : stands) {
                //The timer of a freshly spawned boss (3:5x), this stand also displays the mania timer
                if (stand.distanceToSqr(owner) >= 2 || !getStandName(stand).contains("3:5")) continue;
                bossUUID = stand.getUUID();
                debug("stands", "§aFound the boss", () -> "name=\"" + getStandName(stand) + "\" uuid=" + bossUUID);
                return;
            }
        }
        debug("stands", ownerFound ? "§cFound your boss but no \"3:5x\" timer next to it" : "§cNo " + ownerNames + " stand nearby", () -> "tabName=\"" + Nick.getTabName() + "\" stands=" + stands.stream().map(stand -> "\"" + getStandName(stand) + "\" " + stand.position()).toList());
    }

    private static void scanMania(Minecraft minecraftClient, Entity boss) {
        Block safeBlock = Blocks.DYED_TERRACOTTA.green();
        BlockPos center = BlockPos.containing(boss.getX(), boss.getY() - FLOOR_OFFSET, boss.getZ());
        List<BlockPos> found = new ArrayList<>();
        Map<Integer, Integer> layers = new HashMap<>();

        for (BlockPos pos : BlockPos.betweenClosed(center.offset(1 - RING_RADIUS, -LAYER_RANGE, 1 - RING_RADIUS), center.offset(RING_RADIUS, LAYER_RANGE, RING_RADIUS))) {
            if (!minecraftClient.level.getBlockState(pos).is(safeBlock)) continue;
            //The scanned area is a square, skip the corners outside the ring
            double distanceX = pos.getX() + 0.5 - boss.getX();
            double distanceZ = pos.getZ() + 0.5 - boss.getZ();
            if (distanceX * distanceX + distanceZ * distanceZ > RING_RADIUS * RING_RADIUS) continue;
            found.add(pos.immutable());
            layers.merge(pos.getY(), 1, Integer::sum);
        }
        //The layer with the most safe blocks is the actual floor
        int floorY = center.getY();
        for (Map.Entry<Integer, Integer> layer : layers.entrySet()) {
            if (layer.getValue() > layers.getOrDefault(floorY, 0)) floorY = layer.getKey();
        }
        BlockPos floor = center.atY(floorY);

        debug("scan", (found.isEmpty() ? "§c" : "§a") + "Stage " + maniaStage + ": found " + found.size() + " safe blocks", () -> "center=" + center.toShortString() + " floorY=" + floor.getY() + " boss=" + boss.position() + " " + describeArena(minecraftClient, floor));
        if (found.isEmpty()) return;
        safeBlocks = found;
        double closest = Double.MAX_VALUE;
        for (BlockPos pos : found) {
            if (pos.getY() == floorY) closest = Math.min(closest, pos.distSqr(floor));
        }
        ringCenter = new Vec3(floor.getX() + 0.5, floor.getY() + 1.01, floor.getZ() + 0.5);
        ringDistance = Math.sqrt(closest);
    }

    private static void extractAndDrawWaypoint(LevelRenderContext context) {
        if (safeBlocks.isEmpty() || !ConfigManager.getConfig().miscCategory.vampireAccordion.maniaDisplay) return;
        Color effectiveColor = ChromaColour.forLegacyString(ConfigManager.getConfig().miscCategory.vampireAccordion.maniaColor).getEffectiveColour();
        if (ConfigManager.getConfig().miscCategory.vampireAccordion.maniaPerformance) {
            renderDisk(ringCenter, ringDistance, ringDistance + RING_WIDTH, 30, effectiveColor);
            return;
        }
        for (BlockPos pos : safeBlocks) {
            renderWaypoint(new AABB(pos).move(0, 0.01, 0), effectiveColor);
        }
    }

    private static boolean onChatMessage(Component text, boolean b) {
        String message = StringUtil.stripColor(text.getString());
        boolean questMessage = QUEST_PATTERN.matcher(message).find();
        if (questMessage) resetBoss();
        if (message.contains("SLAYER QUEST") || message.contains("Combat XP worth of")) {
            debug("chat", questMessage ? "§aQuest message detected, boss reset" : "§eIgnored a slayer message", () -> "message=\"" + message + "\"");
        }
        return true;
    }

    //Chat only gets changed states, the log also gets changing details every few seconds
    private static void debug(String step, String state, Supplier<String> details) {
        if (!ConfigManager.getConfig().debugCategory.maniaDebug) return;
        long now = System.currentTimeMillis();
        boolean changed = !state.equals(debugStates.put(step, state));
        if (!changed && now - debugTimes.getOrDefault(step, 0L) < DEBUG_INTERVAL) return;
        debugTimes.put(step, now);
        AsuAddons.LOGGER.info("[ManiaFix] {}: {} | {}", step, StringUtil.stripColor(state), details.get());
        if (changed) Shortcuts.queueClientMessage(Component.literal(AsuAddons.MOD_PREFIX + "§7[Mania] §r" + state));
    }

    //Lists what the scanned layer is made of and on which layers green terracotta exists, in case the height offset or block is wrong
    private static String describeArena(Minecraft minecraftClient, BlockPos center) {
        Map<String, Integer> scannedLayer = new HashMap<>();
        Map<Integer, Integer> greenLayers = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(1 - RING_RADIUS, -LAYER_RANGE, 1 - RING_RADIUS), center.offset(RING_RADIUS, LAYER_RANGE, RING_RADIUS))) {
            Block block = minecraftClient.level.getBlockState(pos).getBlock();
            if (pos.getY() == center.getY()) scannedLayer.merge(block.getName().getString(), 1, Integer::sum);
            if (block == Blocks.DYED_TERRACOTTA.green()) greenLayers.merge(pos.getY(), 1, Integer::sum);
        }
        return "scannedLayer=" + scannedLayer + " greenTerracottaByY=" + greenLayers;
    }

    //weeklies' SLAYER BOSS, Asumji's SLAYER BOSS
    private static String getOwnerName(String name) {
        return name + (name.toLowerCase().endsWith("s") ? "'" : "'s") + " SLAYER BOSS";
    }

    private static String getStandName(Entity stand) {
        return stand.getCustomName() == null ? "" : StringUtil.stripColor(stand.getCustomName().getString());
    }

    private static void resetMania() {
        maniaStage = 0;
        rescanTicks = 0;
        safeBlocks = new ArrayList<>();
    }

    private static void resetBoss() {
        bossUUID = null;
        maniaCount = 0;
        ticksSinceMania = MANIA_GAP_TICKS;
        lastManiaAnnounced = false;
        resetMania();
    }
}
