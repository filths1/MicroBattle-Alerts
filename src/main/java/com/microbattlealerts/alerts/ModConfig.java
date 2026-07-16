package com.microbattlealerts.alerts;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

import net.minecraft.client.Minecraft;

/**
 * Simple file-backed config (replaces the Forge Configuration system).
 * Stored next to the game directory under config/microbattlealerts.properties.
 */
public final class ModConfig {
    public static boolean masterEnabled = true;
    public static boolean bowAlertEnabled = true;
    public static boolean enemiesOnly = true;
    // Bow indicator draw size in pixels.
    public static int bowSize = 40;
    // Height limit plane (the invisible kill ceiling).
    public static boolean limitsEnabled = true;
    // World Y of the ceiling kill barrier. RUNTIME ONLY (not persisted): set by
    // the per-map table on map announce, reset to NaN on world change so the
    // plane only shows inside a matched Micro Battles round. NaN = hidden.
    public static double roofY = Double.NaN;
    // Half-width of the rendered plane around the player, in blocks.
    public static int limitRadius = 48;

    // Safety block plane: a blue plane that sits a couple blocks below the kill
    // ceiling as an early warning. Off by default.
    public static boolean safetyPlaneEnabled = false;
    // Distance mode below the ceiling: 0 = Risky (2 blocks below), 1 = Safe (3).
    public static int safetyPlaneMode = 1;
    // White, beacon-like marker on the map origin (0,0).
    public static boolean beaconEnabled = true;

    // Kit detector: small icon next to each player's name in the tab list and
    // above their in-world nametag, showing the kit we inferred from the item they
    // pulled out (bow / stone tool), or a wood sword once 20s pass with no detect.
    public static boolean kitDetectorEnabled = true;

    // Debug: when ON (toggle with F6), the mod dumps the scoreboard sidebar lines
    // and received chat lines to chat so the real map-name format can be captured.
    public static boolean debugDetect = false;

    /** Blocks below the kill ceiling the safety plane sits, per the mode. */
    public static int safetyOffset() {
        return safetyPlaneMode == 0 ? 2 : 3;
    }

    // On-screen "N Blocks Until Height" indicator.
    public static boolean heightHudEnabled = true;
    // Position as a fraction of screen width/height (top-left of the text) so it
    // survives resolution / GUI-scale changes. Default: left side, 3/4 up.
    public static double heightHudX = 0.02;
    public static double heightHudY = 0.25;
    // Text scale in percent (100 = vanilla font size).
    public static int heightHudScale = 100;

    private static File file;

    private ModConfig() {
    }

    /**
     * Resolve the config file anchored to the real game directory (.minecraft),
     * not the process working directory — the CWD varies by launcher and is not
     * a reliable place to persist, which caused settings to "reset" on world
     * change or relaunch. Falls back to a relative path if Minecraft isn't ready.
     */
    private static File resolveFile() {
        File base = null;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null) {
                base = mc.mcDataDir;
            }
        } catch (Throwable ignored) {
        }
        File dir = base != null ? new File(base, "config") : new File("config");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, "microbattlealerts.properties");
    }

    public static void load() {
        file = resolveFile();
        Properties p = new Properties();
        if (file.exists()) {
            try (FileInputStream in = new FileInputStream(file)) {
                p.load(in);
            } catch (Exception ignored) {
            }
        }
        masterEnabled = getBool(p, "masterEnabled", true);
        bowAlertEnabled = getBool(p, "bowAlertEnabled", true);
        enemiesOnly = getBool(p, "enemiesOnly", true);
        bowSize = (int) clamp(getInt(p, "bowSize", 40), 16, 400);
        limitsEnabled = getBool(p, "limitsEnabled", true);
        limitRadius = (int) clamp(getInt(p, "limitRadius", 48), 8, 256);
        safetyPlaneEnabled = getBool(p, "safetyPlaneEnabled", false);
        safetyPlaneMode = (int) clamp(getInt(p, "safetyPlaneMode", 1), 0, 1);
        beaconEnabled = getBool(p, "beaconEnabled", true);
        heightHudEnabled = getBool(p, "heightHudEnabled", true);
        heightHudX = clamp(getDouble(p, "heightHudX", 0.02), 0.0, 1.0);
        heightHudY = clamp(getDouble(p, "heightHudY", 0.25), 0.0, 1.0);
        heightHudScale = (int) clamp(getInt(p, "heightHudScale", 100), 50, 300);
        kitDetectorEnabled = getBool(p, "kitDetectorEnabled", true);
        debugDetect = getBool(p, "debugDetect", false);
        save();
    }

    public static void save() {
        if (file == null) {
            file = resolveFile();
        }
        Properties p = new Properties();
        p.setProperty("masterEnabled", Boolean.toString(masterEnabled));
        p.setProperty("bowAlertEnabled", Boolean.toString(bowAlertEnabled));
        p.setProperty("enemiesOnly", Boolean.toString(enemiesOnly));
        p.setProperty("bowSize", Integer.toString(bowSize));
        p.setProperty("limitsEnabled", Boolean.toString(limitsEnabled));
        p.setProperty("limitRadius", Integer.toString(limitRadius));
        p.setProperty("safetyPlaneEnabled", Boolean.toString(safetyPlaneEnabled));
        p.setProperty("safetyPlaneMode", Integer.toString(safetyPlaneMode));
        p.setProperty("beaconEnabled", Boolean.toString(beaconEnabled));
        p.setProperty("heightHudEnabled", Boolean.toString(heightHudEnabled));
        p.setProperty("heightHudX", Double.toString(heightHudX));
        p.setProperty("heightHudY", Double.toString(heightHudY));
        p.setProperty("heightHudScale", Integer.toString(heightHudScale));
        p.setProperty("kitDetectorEnabled", Boolean.toString(kitDetectorEnabled));
        p.setProperty("debugDetect", Boolean.toString(debugDetect));
        try (FileOutputStream out = new FileOutputStream(file)) {
            p.store(out, "Micro Battle Alerts config");
        } catch (Exception ignored) {
        }
    }

    private static boolean getBool(Properties p, String key, boolean def) {
        String v = p.getProperty(key);
        return v == null ? def : Boolean.parseBoolean(v);
    }

    private static int getInt(Properties p, String key, int def) {
        String v = p.getProperty(key);
        if (v == null) {
            return def;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static double getDouble(Properties p, String key, double def) {
        String v = p.getProperty(key);
        if (v == null) {
            return def;
        }
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
