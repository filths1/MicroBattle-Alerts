package com.microbattlealerts.alerts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldSettings;
import net.weavemc.api.event.RenderGameOverlayEvent;
import net.weavemc.api.event.SubscribeEvent;

/**
 * Overlays the detected kit icon next to each player's name in the vanilla tab
 * list. The vanilla player-list layout (GuiPlayerTabOverlay.renderPlayerlist) is
 * reproduced 1:1 here so each icon lands exactly to the right of its name; the
 * header offset that shifts every row down is read from {@link KitTracker}'s
 * packet-captured header (the overlay exposes no getter for it).
 */
public class KitTabRenderer {
    // Icon edge length in GUI pixels (the tab row is 8px tall).
    private static final int ICON = 8;
    // Gap in GUI pixels between the longest name and the icon column. Kept within
    // the vanilla +13 row padding (gap + ICON = 11 < 13) so icons never bleed into
    // the next tab column.
    private static final int ICON_GAP = 3;

    // Mirrors GuiPlayerTabOverlay.PlayerComparator: non-spectators first, then by
    // scoreboard team registered name, then by profile name.
    private static final Comparator<NetworkPlayerInfo> ORDER = new Comparator<NetworkPlayerInfo>() {
        @Override
        public int compare(NetworkPlayerInfo a, NetworkPlayerInfo b) {
            ScorePlayerTeam ta = a.getPlayerTeam();
            ScorePlayerTeam tb = b.getPlayerTeam();
            boolean aPlay = a.getGameType() != WorldSettings.GameType.SPECTATOR;
            boolean bPlay = b.getGameType() != WorldSettings.GameType.SPECTATOR;
            if (aPlay != bPlay) {
                return aPlay ? -1 : 1; // compareTrueFirst
            }
            String na = ta != null ? ta.getRegisteredName() : "";
            String nb = tb != null ? tb.getRegisteredName() : "";
            int c = na.compareTo(nb);
            if (c != 0) {
                return c;
            }
            return a.getGameProfile().getName().compareTo(b.getGameProfile().getName());
        }
    };

    private ScaledResolution cachedSr;
    private int srW = -1;
    private int srH = -1;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (!ModConfig.masterEnabled || !ModConfig.kitDetectorEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }
        NetHandlerPlayClient net = mc.thePlayer.sendQueue;
        if (net == null) {
            return;
        }
        // Only when the tab list is actually on screen (vanilla's own gate).
        if (!mc.gameSettings.keyBindPlayerList.isKeyDown()) {
            return;
        }
        if (mc.isIntegratedServerRunning() && net.getPlayerInfoMap().size() <= 1) {
            return;
        }

        List<NetworkPlayerInfo> list = new ArrayList<NetworkPlayerInfo>(net.getPlayerInfoMap());
        Collections.sort(list, ORDER);

        int dw = mc.displayWidth;
        int dh = mc.displayHeight;
        if (cachedSr == null || dw != srW || dh != srH) {
            cachedSr = new ScaledResolution(mc);
            srW = dw;
            srH = dh;
        }
        int width = cachedSr.getScaledWidth();
        FontRenderer fr = mc.fontRendererObj;

        Scoreboard scoreboard = mc.theWorld.getScoreboard();
        ScoreObjective obj = scoreboard != null ? scoreboard.getObjectiveInDisplaySlot(0) : null;

        // ---- maxNameWidth (i) + maxScoreWidth (j) over the full sorted list. ----
        int maxName = 0;
        int maxScore = 0;
        for (int k = 0, n = list.size(); k < n; k++) {
            NetworkPlayerInfo info = list.get(k);
            maxName = Math.max(maxName, fr.getStringWidth(getPlayerName(info)));
            if (obj != null && obj.getRenderType() != IScoreObjectiveCriteria.EnumRenderType.HEARTS) {
                int w = fr.getStringWidth(" " + scoreboard
                        .getValueFromObjective(info.getGameProfile().getName(), obj).getScorePoints());
                maxScore = Math.max(maxScore, w);
            }
        }

        // ---- cap at 80, then column/row counts. ----
        if (list.size() > 80) {
            list = list.subList(0, 80);
        }
        int count = list.size();
        if (count == 0) {
            return;
        }
        int rows = count;
        int cols = 1;
        while (rows > 20) {
            rows = (count + ++cols - 1) / cols;
        }

        boolean heads = mc.isIntegratedServerRunning()
                || mc.getNetHandler().getNetworkManager().getIsencrypted();

        int scoreW;
        if (obj != null) {
            scoreW = (obj.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS) ? 90 : maxScore;
        } else {
            scoreW = 0;
        }

        int colW = Math.min(cols * ((heads ? 9 : 0) + maxName + scoreW + 13), width - 50) / cols;
        int startX = width / 2 - (colW * cols + (cols - 1) * 5) / 2;
        int topY = 10;

        // Header pushes every player row down by its wrapped line count (+1).
        IChatComponent header = KitTracker.tabHeader;
        if (header != null) {
            List<?> headerLines = fr.listFormattedStringToWidth(header.getFormattedText(), width - 50);
            if (headerLines != null) {
                topY += headerLines.size() * fr.FONT_HEIGHT;
            }
            ++topY;
        }

        // ---- per-player icon placement, matching the vanilla row loop. ----
        for (int k = 0; k < count; k++) {
            NetworkPlayerInfo info = list.get(k);
            int kit = KitTracker.kitFor(info.getGameProfile().getId());
            if (kit == KitTracker.KIT_NONE) {
                continue;
            }
            int col = k / rows;
            int row = k % rows;
            int cellX = startX + col * colW + col * 5;
            int cellY = topY + row * 9;
            int nameX = cellX + (heads ? 9 : 0);
            // Pin every icon to the right edge of the widest name in the list
            // (plus a gap) instead of hugging each individual name. This keeps the
            // icon column clear of even the longest name, so it never overlaps.
            KitIcons.draw2D(kit, nameX + maxName + ICON_GAP, cellY, ICON);
        }
    }

    /** Same as GuiPlayerTabOverlay.getPlayerName. */
    private static String getPlayerName(NetworkPlayerInfo info) {
        if (info.getDisplayName() != null) {
            return info.getDisplayName().getFormattedText();
        }
        return ScorePlayerTeam.formatPlayerName((Team) info.getPlayerTeam(),
                info.getGameProfile().getName());
    }
}
