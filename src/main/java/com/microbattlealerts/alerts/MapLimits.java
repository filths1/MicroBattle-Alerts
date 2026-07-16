package com.microbattlealerts.alerts;

/**
 * Hardcoded per-map height-limit table for Micro Battles.
 *
 * Mineplex announces the map at round start in chat as "Map - MapName". We read
 * that name and look up the Y coordinate of the height limit (the invisible
 * ceiling that kills you). Matching is case-insensitive but EXACT (full name
 * equality) so other gamemodes whose map name merely contains an entry word
 * don't false-match. No match (e.g. a different minigame) -> ceiling cleared.
 */
public final class MapLimits {

    // ============================================================
    // ====== MAP HEIGHT LIMITS ===================================
    //   new Entry("<map name from chat>", roofY)
    // ============================================================
    private static final Entry[] ENTRIES = {
        new Entry("Towers 9999", 31.0),
        new Entry("Test Chamber", 56.0),
        new Entry("Elven Shrine", 42.0),
        new Entry("Nostalgia", 74.0),
        new Entry("Cryonia", 41.0),
        new Entry("City Of Light", 33.0),
        new Entry("High Noon", 32.0),
        new Entry("Deserted", 48.0),
        new Entry("Clash", 44.0),
        new Entry("Fall", 38.0),
        new Entry("Out Of The Woods", 51.0),
        new Entry("Lumber Land", 45.0),
        new Entry("Tomb", 45.0),
        new Entry("Cliffside", 52.0),
        new Entry("Sova", 52.0),
        new Entry("Castles", 49.0),
        new Entry("Tribal Rivalry", 48.0),
        new Entry("Smiley Mountain", 70.0),
        new Entry("Itty Bitty City", 57.0),
        new Entry("Sand Castle", 51.0),
        new Entry("Hidden Squelch", 46.0),
        new Entry("Rubix", 32.0),
        new Entry("Micro Mine", 56.0),
        new Entry("Bear Necessities", 83.0),
        new Entry("Heron", 56.0),
        new Entry("Split", 48.0),
        new Entry("Dusty Shores", 63.0),
        new Entry("Land of Time", 59.0),
    };

    /** Used when no map above matches. NaN = fall back to live auto-detect. */
    public static final double DEFAULT_ROOF = Double.NaN;

    /**
     * Matches an explicit "Map - Name" / "Map: Name" / "Map Name" prefix line
     * with any spacing/casing, e.g. "        Map - Nostalgia". Group 1 = name.
     * Kept as one detection path, but Micro Battles usually announces the map as
     * a centered line that is JUST the map name (no "Map" prefix), so the real
     * workhorse is the exact-name scan in {@link #feedChat}.
     */
    private static final java.util.regex.Pattern MAP_PATTERN =
            java.util.regex.Pattern.compile("(?i)^\\s*map\\b\\s*[-:]?\\s*(.+)$");
    // Strips Minecraft color codes (§ + one char). Hoisted out of strip() so the
    // pattern isn't recompiled on every chat line.
    private static final java.util.regex.Pattern COLOR_CODE =
            java.util.regex.Pattern.compile("§.");
    // Trims box-drawing / padding / punctuation junk that Mineplex's centered
    // announce block puts around the name (e.g. "█", "»", "-", extra spaces).
    // Keeps letters, digits, spaces and apostrophes (some map names have them).
    private static final java.util.regex.Pattern EDGE_JUNK =
            java.util.regex.Pattern.compile("(?i)^[^a-z0-9]+|[^a-z0-9']+$");
    // Collapses runs of whitespace introduced by centering into single spaces.
    private static final java.util.regex.Pattern MULTI_WS =
            java.util.regex.Pattern.compile("\\s{2,}");
    // ============================================================

    public static final class Entry {
        final String match;
        // Lowercased match, precomputed once so lookup() doesn't allocate a new
        // lowercase string per entry on every scan.
        final String matchLow;
        final double roofY;

        public Entry(String match, double roofY) {
            this.match = match;
            this.matchLow = (match == null) ? null : match.toLowerCase();
            this.roofY = roofY;
        }
    }

    // The map currently active (drives the plane). Applied as soon as the map is
    // announced; restored after the arena world-load via the grace window below.
    private static volatile String currentMap = null;
    // Last map name parsed + when. The start announce arrives just BEFORE the
    // arena finishes loading, and the world-change reset would wipe currentMap;
    // this lets reset() restore it so the plane survives the load.
    private static volatile String lastName = null;
    private static volatile long lastNameMs = 0L;
    private static final long GRACE_MS = 30000L;
    // True once "won the game" is seen, so the end-of-game map re-announce is
    // ignored and the grace window is disarmed (no leak into the lobby).
    private static volatile boolean roundOver = false;
    // Key of the last map we applied, so we only overwrite on a real map change.
    private static String lastApplied = null;
    // Cache of the last lookup() so tickApply() doesn't re-scan the entry table
    // every tick. Keyed by the exact currentMap string it was resolved from.
    private static String lookupCacheKey = null;
    private static boolean lookupCacheValid = false;
    private static Entry lookupCacheEntry = null;

    private MapLimits() {
    }

    /** Feed every received chat line here; captures the map name when announced. */
    public static void feedChat(String raw) {
        if (raw == null) {
            return;
        }
        String line = strip(raw).trim();
        if (line.isEmpty()) {
            return;
        }
        // Never re-process our own debug/status output: printing to chat re-fires
        // ChatEvent.Received in Weave, which would otherwise create a feedback loop.
        if (line.startsWith("[MBA")) {
            return;
        }
        String lower = line.toLowerCase();
        // Game over: Mineplex prints "<Team> won the game!". Hide the plane,
        // disarm the grace window, and ignore the map re-announce that follows in
        // the end-of-game summary so nothing leaks into the lobby.
        if (lower.contains("won the game")) {
            roundOver = true;
            currentMap = null;
            lastName = null;
            lastApplied = null;
            return;
        }
        // A fresh start announce re-arms detection after a previous game over.
        // Without this, roundOver could latch true (a world change normally
        // clears it via reset(), but don't depend on that ordering).
        if (lower.contains("starting") || lower.contains("game start")
                || lower.contains("the game has begun") || lower.contains("micro battle")) {
            roundOver = false;
        }

        // ---- Detection path 1: explicit "Map - Name" prefix line. ----
        // The anchored MAP_PATTERN can only match a line that contains "map", so
        // skip allocating/running the Matcher entirely when it doesn't. This is a
        // safe superset pre-filter; the regex still does the real anchored check.
        String name = null;
        if (lower.indexOf("map") >= 0) {
            java.util.regex.Matcher m = MAP_PATTERN.matcher(line);
            if (m.find()) {
                String cand = m.group(1).trim();
                // Drop the builder credit. Mineplex announces the map as
                // "Map - <Name> created by <Builder>", so cut at the earliest of
                // " created " or " by " (whichever appears first). Cutting only at
                // " by " left "<Name> created" and broke the exact-match lookup.
                String candLow = cand.toLowerCase();
                int created = candLow.indexOf(" created");
                int by = candLow.indexOf(" by ");
                int cut = -1;
                if (created >= 0) {
                    cut = created;
                }
                if (by >= 0 && (cut < 0 || by < cut)) {
                    cut = by;
                }
                if (cut > 0) {
                    cand = cand.substring(0, cut).trim();
                }
                cand = normalize(cand);
                if (!cand.isEmpty()) {
                    name = cand;
                }
            }
        }

        // ---- Detection path 2 (primary): the centered announce is usually just
        // the map name on its own line, possibly wrapped in box/padding chars.
        // Normalize the line and test it directly against the entry table. ----
        if (name == null) {
            String norm = normalize(line);
            if (!norm.isEmpty() && lookup(norm) != null) {
                name = norm;
            }
        }

        if (name == null || name.isEmpty()) {
            return; // not a map line we recognize.
        }
        if (roundOver) {
            return; // end-of-game summary re-announce; not a new round.
        }
        lastName = name;
        lastNameMs = System.currentTimeMillis();
        if (!name.equals(currentMap)) {
            currentMap = name;
            lastApplied = null; // force re-apply on next tick
            invalidateLookupCache();
        }
    }

    /**
     * Primary detection on Mineplex Micro Battles: the map name is shown in the
     * scoreboard sidebar, not chat. Feed the visible sidebar lines (+ title) here
     * each tick (throttled by the caller). Each line is color-stripped, normalized
     * and tested against the entry table; a "Map: &lt;name&gt;" style line is also
     * handled by taking the part after the colon. Pure detection — no chat output.
     */
    public static void feedScoreboard(java.util.List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        if (roundOver) {
            return; // game over latched; ignore until a fresh start re-arms.
        }
        String found = null;
        for (int i = 0, n = lines.size(); i < n; i++) {
            String raw = lines.get(i);
            if (raw == null) {
                continue;
            }
            String line = strip(raw).trim();
            if (line.isEmpty() || line.startsWith("[MBA")) {
                continue;
            }
            // "Map: Name" / "Map - Name" style sidebar line -> take the suffix.
            String cand = null;
            int colon = line.indexOf(':');
            if (colon >= 0 && line.substring(0, colon).trim().equalsIgnoreCase("map")) {
                cand = line.substring(colon + 1).trim();
            }
            if (cand == null || cand.isEmpty()) {
                cand = line; // otherwise treat the whole line as a candidate name.
            }
            String norm = normalize(cand);
            if (!norm.isEmpty() && lookup(norm) != null) {
                found = norm;
                break;
            }
        }
        if (found == null) {
            return; // no recognized map line in the sidebar this tick.
        }
        lastName = found;
        lastNameMs = System.currentTimeMillis();
        if (!found.equals(currentMap)) {
            currentMap = found;
            lastApplied = null; // force re-apply on next tick
            invalidateLookupCache();
        }
    }

    /**
     * Cleans a candidate map name: strips leading/trailing box-drawing and
     * padding/punctuation junk from the centered announce and collapses internal
     * whitespace runs. Returns "" if nothing usable remains.
     */
    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String t = EDGE_JUNK.matcher(s.trim()).replaceAll("");
        // Only collapse whitespace when a run of 2+ consecutive whitespace chars is
        // actually present. A cheap char scan avoids allocating a Matcher for the
        // typical single-spaced map name while staying faithful to \s{2,} (covers
        // spaces, tabs, etc. — not just plain spaces).
        if (hasConsecutiveWhitespace(t)) {
            t = MULTI_WS.matcher(t).replaceAll(" ");
        }
        return t.trim();
    }

    /** True if {@code t} contains two adjacent whitespace chars (matches \s{2,}). */
    private static boolean hasConsecutiveWhitespace(String t) {
        boolean prevWs = false;
        for (int i = 0, n = t.length(); i < n; i++) {
            boolean ws = Character.isWhitespace(t.charAt(i));
            if (ws && prevWs) {
                return true;
            }
            prevWs = ws;
        }
        return false;
    }

    private static void invalidateLookupCache() {
        lookupCacheValid = false;
        lookupCacheKey = null;
        lookupCacheEntry = null;
    }

    /**
     * Cheap; call every tick. Applies the hardcoded ceiling Y when the map
     * changes. If the current map has no entry (e.g. a different minigame), the
     * ceiling is cleared to NaN so the plane is hidden.
     */
    public static void tickApply() {
        if (!ModConfig.limitsEnabled) {
            return;
        }
        // Resolve the entry from a cache; only re-scan the table when currentMap
        // actually changed (rare), so the steady-state per-tick cost is a couple
        // of reference compares instead of a 28-entry linear scan + toLowerCase.
        String cm = currentMap;
        Entry e;
        if (lookupCacheValid && cm == lookupCacheKey) {
            // currentMap unchanged since last tick: the entry already applied this
            // round is still current, so there is nothing to do. Returning here
            // also avoids rebuilding the "<none:...>" key string every tick.
            return;
        }
        e = lookup(cm);
        lookupCacheKey = cm;
        lookupCacheEntry = e;
        lookupCacheValid = true;
        String key = e != null ? e.match : ("<none:" + currentMap + ">");
        if (key.equals(lastApplied)) {
            return;
        }
        lastApplied = key;
        ModConfig.roofY = e != null ? e.roofY : Double.NaN;
        if (e != null) {
            msg("§cHeight limit: §f" + e.match + " §7Y=" + (int) e.roofY);
        }
    }

    private static void msg(String s) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText(s));
        }
    }

    /**
     * Call on world change. Hides the plane and clears the game-over flag, then —
     * if a map was announced in the last few seconds (the start announce that
     * arrived just before this arena load) — restores it so the plane survives
     * the load. A stale/disarmed announce (leaving to the lobby) is dropped.
     */
    public static void reset() {
        roundOver = false;
        lastApplied = null;
        ModConfig.roofY = Double.NaN;
        // Invalidate the per-tick lookup cache: tickApply() compares currentMap by
        // reference, and reset() may re-point currentMap at a value the cache was
        // last keyed on, which would otherwise make tickApply() early-out and
        // never re-apply roofY after the world change.
        invalidateLookupCache();
        if (lastName != null && System.currentTimeMillis() - lastNameMs <= GRACE_MS) {
            currentMap = lastName; // start announce -> arena load
        } else {
            currentMap = null;     // left to lobby / other game
        }
    }

    public static String currentMap() {
        return currentMap;
    }

    public static Entry lookup(String text) {
        if (text == null) {
            return null;
        }
        // Exact (case-insensitive) match on the announced map name. A substring
        // match would wrongly fire on other gamemodes whose map name merely
        // contains an entry, e.g. a "Fall..."-named map matching "Fall".
        String low = text.toLowerCase().trim();
        for (Entry e : ENTRIES) {
            if (e.matchLow != null && low.equals(e.matchLow)) {
                return e;
            }
        }
        return null;
    }

    private static String strip(String s) {
        if (s == null) {
            return "";
        }
        // Only build a Matcher + run the regex replace when a color code marker is
        // actually present. The vast majority of chat lines have no '§', so this
        // skips per-line Matcher allocation and scanning in the common case.
        if (s.indexOf('§') < 0) {
            return s;
        }
        return COLOR_CODE.matcher(s).replaceAll("");
    }
}
