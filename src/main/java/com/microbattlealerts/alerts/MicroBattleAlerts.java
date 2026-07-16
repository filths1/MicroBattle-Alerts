package com.microbattlealerts.alerts;

import net.weavemc.api.ModInitializer;
import net.weavemc.api.event.EventBus;

/**
 * Micro Battle Alerts - Weave entry point.
 *
 * Passive client-side awareness HUD: big bow icon when an enemy charges a bow,
 * and screen-edge footprint icons toward nearby moving enemies.
 * Toggle settings with Shift+P.
 */
public class MicroBattleAlerts implements ModInitializer {
    public static final String MODID = "microbattlealerts";
    public static final String NAME = "Micro Battle Alerts";
    public static final String VERSION = "1.0";

    @Override
    public void init() {
        ModConfig.load();
        EventBus.subscribe(new AlertTracker());
        EventBus.subscribe(new AlertHudRenderer());
        EventBus.subscribe(new LimitRenderer());
        EventBus.subscribe(new HeightIndicatorRenderer());
        EventBus.subscribe(new KitTracker());
        EventBus.subscribe(new KitNametagRenderer());
        EventBus.subscribe(new KitTabRenderer());
        EventBus.subscribe(new KeyHandler());
    }
}
