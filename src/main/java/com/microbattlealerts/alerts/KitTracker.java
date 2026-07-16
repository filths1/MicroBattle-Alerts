package com.microbattlealerts.alerts;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S47PacketPlayerListHeaderFooter;
import net.minecraft.util.IChatComponent;
import net.weavemc.api.event.ClientConnectedToServerEvent;
import net.weavemc.api.event.PacketEvent;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;

/**
 * Passive kit detector for Micro Battles.
 *
 * Each tick it scans the loaded players and latches a kit per player UUID from
 * the item they pull out: an {@link ItemBow} -> BOW, a stone axe/shovel/pickaxe
 * -> STONE. The first such item seen wins and is kept for the rest of the round
 * (kits are fixed). If a player is never seen with one of those items, they show
 * nothing for the first 20 seconds of the round and a wood sword afterwards.
 *
 * It also caches the tab-list header/footer straight off the
 * {@link S47PacketPlayerListHeaderFooter} packet so {@link KitTabRenderer} can
 * reproduce vanilla's player-list layout exactly (the header shifts every row
 * down and {@code GuiPlayerTabOverlay} exposes no getter for it).
 */
public class KitTracker {
    public static final int KIT_NONE = 0;
    public static final int KIT_BOW = 1;
    public static final int KIT_STONE = 2;
    public static final int KIT_WOOD = 3;

    // Real, latched detections only (BOW/STONE) keyed by player UUID. Absence =
    // nothing detected yet -> resolves to NONE or WOOD via the round timer.
    private static final ConcurrentHashMap<UUID, Integer> KITS =
            new ConcurrentHashMap<UUID, Integer>();

    // Milliseconds the wood-sword fallback waits before assuming a melee kit.
    private static final long WOOD_DELAY_MS = 20000L;

    // Start of the current round, set on every world change. 0 = no round yet.
    private static volatile long gameStartMs = 0L;

    // Live tab-list header/footer, captured from the server packet (mirrors what
    // GuiPlayerTabOverlay itself uses). Cleared on a fresh connection.
    public static volatile IChatComponent tabHeader = null;
    public static volatile IChatComponent tabFooter = null;

    private Object lastWorld = null;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        net.minecraft.world.World world = mc.theWorld;
        // New match / left game -> forget every latched kit and restart the timer.
        if (world != lastWorld) {
            lastWorld = world;
            KITS.clear();
            gameStartMs = (world != null) ? System.currentTimeMillis() : 0L;
        }
        if (world == null || !ModConfig.masterEnabled || !ModConfig.kitDetectorEnabled) {
            return;
        }
        List<EntityPlayer> players = world.playerEntities;
        if (players == null) {
            return;
        }
        for (int i = 0, n = players.size(); i < n; i++) {
            EntityPlayer p = players.get(i);
            if (p == null) {
                continue;
            }
            UUID id = p.getUniqueID();
            if (id == null || KITS.containsKey(id)) {
                continue; // already latched; kit is fixed for the round.
            }
            int kit = kitOfHeldItem(p);
            if (kit != KIT_NONE) {
                KITS.put(id, Integer.valueOf(kit));
            }
        }
    }

    /** Clears cached header/footer when a new connection (new tab overlay) begins. */
    @SubscribeEvent
    public void onConnect(ClientConnectedToServerEvent event) {
        tabHeader = null;
        tabFooter = null;
    }

    /** Captures the tab-list header/footer the moment the server sends it. */
    @SubscribeEvent
    public void onPacket(PacketEvent.Receive event) {
        Packet<?> pkt = event.getPacket();
        if (pkt instanceof S47PacketPlayerListHeaderFooter) {
            S47PacketPlayerListHeaderFooter hf = (S47PacketPlayerListHeaderFooter) pkt;
            tabHeader = hf.getHeader();
            tabFooter = hf.getFooter();
        }
    }

    /** BOW / STONE for the item in hand, or NONE for anything else. */
    private static int kitOfHeldItem(EntityPlayer p) {
        ItemStack stack = p.getHeldItem();
        if (stack == null) {
            return KIT_NONE;
        }
        net.minecraft.item.Item item = stack.getItem();
        if (item == null) {
            return KIT_NONE;
        }
        if (item instanceof ItemBow) {
            return KIT_BOW;
        }
        if (item == Items.stone_axe || item == Items.stone_shovel || item == Items.stone_pickaxe) {
            return KIT_STONE;
        }
        return KIT_NONE;
    }

    /**
     * Resolves the icon a player should show right now: a latched BOW/STONE if we
     * saw one, otherwise WOOD once 20s of the round have elapsed, otherwise NONE.
     */
    public static int kitFor(UUID id) {
        if (id != null) {
            Integer d = KITS.get(id);
            if (d != null) {
                return d.intValue();
            }
        }
        long start = gameStartMs;
        if (start != 0L && System.currentTimeMillis() - start >= WOOD_DELAY_MS) {
            return KIT_WOOD;
        }
        return KIT_NONE;
    }
}
