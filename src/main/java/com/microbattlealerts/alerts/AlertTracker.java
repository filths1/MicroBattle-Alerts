package com.microbattlealerts.alerts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.weavemc.api.event.ChatEvent;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;

public class AlertTracker {
    // Shared empty list reused when no enemy is charging, to avoid allocating a
    // fresh ArrayList every tick in the common case.
    private static final List<EntityPlayer> EMPTY = Collections.<EntityPlayer>emptyList();
    public static volatile boolean bowChargingActive = false;
    // Enemies currently drawing a bow, for the directional indicator.
    public static volatile List<EntityPlayer> bowChargers = EMPTY;
    // Last world we saw, to reset the height plane on world/match change.
    private Object lastWorld = null;
    // Our team color, latched at the start of a round (first time the local
    // player's scoreboard team has a real color) and cleared on world change.
    // Teammates share this color; anyone with a different color is an enemy.
    private EnumChatFormatting selfColor = null;
    // Throttle for the per-tick scoreboard read (every SCAN_INTERVAL ticks ~ 20/s).
    private int sbScanCounter = 0;
    private static final int SCAN_INTERVAL = 10;
    // Throttle for the debug dump: once per ~second so chat isn't flooded.
    private long lastDebugDumpMs = 0L;
    private static final long DEBUG_DUMP_MS = 1000L;
    // Color-code stripper for the debug echo (§ + one char).
    private static final java.util.regex.Pattern COLOR_CODE =
            java.util.regex.Pattern.compile("§.");

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return; // Minecraft not initialized yet; nothing to do this tick.
        }
        // Cache world once; mc.theWorld was read up to 4x per tick.
        net.minecraft.world.World world = mc.theWorld;
        // World changed (new match / left game) -> forget the ceiling.
        if (world != lastWorld) {
            lastWorld = world;
            MapLimits.reset();
            selfColor = null; // new match -> re-detect our team color.
        }
        // Primary map detection: read the scoreboard sidebar (throttled). The map
        // name is shown there on Micro Battles, not in chat. Cheap and safe to run
        // even when the height HUD is off, so detection is always ready.
        if (world != null) {
            if (++sbScanCounter >= SCAN_INTERVAL) {
                sbScanCounter = 0;
                scanScoreboard(mc, world);
            }
        } else {
            sbScanCounter = 0;
        }
        // Seed the ceiling Y from the hardcoded per-map table on map change.
        MapLimits.tickApply();
        EntityPlayerSP self = mc.thePlayer;
        // Combine the disabled/no-world early-outs into one branch; also skip the
        // per-tick player-list walk entirely when bow alerts are off.
        if (world == null || self == null || !ModConfig.masterEnabled || !ModConfig.bowAlertEnabled) {
            bowChargingActive = false;
            bowChargers = EMPTY;
            return;
        }
        // Read the config flag once instead of per player.
        boolean enemiesOnly = ModConfig.enemiesOnly;
        // Latch our team color the first tick it's available this round.
        if (enemiesOnly && selfColor == null) {
            selfColor = colorOf(self);
        }
        ArrayList<EntityPlayer> chargers = null;
        List<EntityPlayer> players = world.playerEntities;
        if (players == null) {
            bowChargers = EMPTY;
            bowChargingActive = false;
            return;
        }
        for (int i = 0, n = players.size(); i < n; i++) {
            EntityPlayer p = players.get(i);
            // Cheapest test first: skip self/null and non-charging players before
            // the costlier team comparison (which can allocate scoreboard strings).
            if (p == null || p == self || !isChargingBow(p)) {
                continue;
            }
            if (enemiesOnly && isTeammate(self, p)) {
                continue;
            }
            if (chargers == null) {
                chargers = new ArrayList<EntityPlayer>();
            }
            chargers.add(p);
        }
        if (chargers == null) {
            bowChargers = EMPTY;
            bowChargingActive = false;
        } else {
            bowChargers = chargers;
            bowChargingActive = true;
        }
    }

    @SubscribeEvent
    public void onChat(ChatEvent.Received event) {
        if (event.getMessage() == null) {
            return;
        }
        String text = event.getMessage().getUnformattedText();
        if (text == null) {
            return;
        }
        // Guard against the feedback loop: our own debug/status lines are echoed to
        // chat, which re-fires ChatEvent.Received in Weave. Never re-process them.
        if (strip(text).trim().startsWith("[MBA")) {
            return;
        }
        if (ModConfig.debugDetect) {
            dbg("[MBA dbg chat] " + text);
        }
        MapLimits.feedChat(text);
    }

    /**
     * Reads the scoreboard sidebar (display slot 1) and feeds the visible lines +
     * title to {@link MapLimits#feedScoreboard}. When debug is on, also dumps every
     * sidebar line and the title to chat (throttled) so the real map-name format
     * can be captured live.
     *
     * 1.8.9 MCP API used:
     *   Scoreboard sb = world.getScoreboard();
     *   ScoreObjective side = sb.getObjectiveInDisplaySlot(1);   // 1 = sidebar
     *   side.getDisplayName();                                   // sidebar title
     *   sb.getSortedScores(side) -> Collection&lt;Score&gt;
     *   Score.getPlayerName();
     *   sb.getPlayersTeam(name) -> ScorePlayerTeam
     *   ScorePlayerTeam.formatPlayerName(team, name) -> display line
     */
    private void scanScoreboard(Minecraft mc, net.minecraft.world.World world) {
        Scoreboard sb;
        try {
            sb = world.getScoreboard();
        } catch (Throwable t) {
            return;
        }
        if (sb == null) {
            return;
        }
        ScoreObjective side = sb.getObjectiveInDisplaySlot(1);
        if (side == null) {
            return;
        }
        List<String> lines = new ArrayList<String>();
        String title = side.getDisplayName();
        if (title != null) {
            lines.add(strip(title).trim());
        }
        for (Score s : sb.getSortedScores(side)) {
            if (s == null) {
                continue;
            }
            String name = s.getPlayerName();
            if (name == null) {
                continue;
            }
            String display = ScorePlayerTeam.formatPlayerName(sb.getPlayersTeam(name), name);
            lines.add(strip(display).trim());
        }
        if (ModConfig.debugDetect) {
            long now = System.currentTimeMillis();
            if (now - lastDebugDumpMs >= DEBUG_DUMP_MS) {
                lastDebugDumpMs = now;
                if (title != null) {
                    dbg("[MBA dbg sb title] " + strip(title).trim());
                }
                for (int i = 0, n = lines.size(); i < n; i++) {
                    dbg("[MBA dbg sb] " + lines.get(i));
                }
            }
        }
        MapLimits.feedScoreboard(lines);
    }

    /** Strips Minecraft color codes (§ + one char). */
    private static String strip(String s) {
        if (s == null) {
            return "";
        }
        if (s.indexOf('§') < 0) {
            return s;
        }
        return COLOR_CODE.matcher(s).replaceAll("");
    }

    /** Prints a debug line straight to the local chat (not networked). */
    private static void dbg(String s) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText(s));
        }
    }

    private static boolean isChargingBow(EntityPlayer p) {
        if (p == null || !p.isUsingItem()) {
            return false;
        }
        ItemStack stack = p.getItemInUse();
        return stack != null && stack.getItem() instanceof ItemBow;
    }

    /**
     * Team color of a player from their scoreboard team, or null if the player has
     * no team or no real color (RESET). On Mineplex every team has a distinct color
     * and teammates share it, so this is the reliable way to group teams.
     */
    private static EnumChatFormatting colorOf(EntityPlayer p) {
        if (p == null) {
            return null;
        }
        Team t = p.getTeam();
        if (t instanceof ScorePlayerTeam) {
            EnumChatFormatting c = ((ScorePlayerTeam) t).getChatFormat();
            if (c != null && c != EnumChatFormatting.RESET) {
                return c;
            }
        }
        return null;
    }

    /**
     * True if {@code p} is on our team. Primary signal is the team color (latched
     * {@link #selfColor} vs the other player's live color). If a color can't be
     * resolved (no scoreboard team yet), fall back to scoreboard team identity so we
     * never wrongly suppress an enemy.
     */
    private boolean isTeammate(EntityPlayer self, EntityPlayer p) {
        EnumChatFormatting sc = (selfColor != null) ? selfColor : colorOf(self);
        EnumChatFormatting pc = colorOf(p);
        if (sc != null && pc != null) {
            return sc == pc; // same team color -> teammate.
        }
        return isSameTeam(self, p);
    }

    private static boolean isSameTeam(EntityPlayer a, EntityPlayer b) {
        if (a == null || b == null) {
            return false;
        }
        Team ta = a.getTeam();
        Team tb = b.getTeam();
        if (ta == null || tb == null) {
            return false;
        }
        if (ta.isSameTeam(tb)) {
            return true;
        }
        // Mineplex puts every player in their own scoreboard team, so a plain
        // equality check treats teammates as enemies. Teams instead share a
        // colored name prefix — compare that to group real teammates.
        if (ta instanceof ScorePlayerTeam && tb instanceof ScorePlayerTeam) {
            String pa = ((ScorePlayerTeam) ta).getColorPrefix();
            String pb = ((ScorePlayerTeam) tb).getColorPrefix();
            if (pa != null && !pa.isEmpty() && pa.equals(pb)) {
                return true;
            }
        }
        return false;
    }
}
