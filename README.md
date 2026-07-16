# Micro Battle Alerts

Weave client mod for Minecraft 1.8.9. Passive awareness HUD for Mineplex's
Micro Battles: enemy alerts, per-map height-limit ceiling, and kit tracking.

## Features

- **Bow/enemy alerts** — big bow icon when an enemy charges a bow, screen-edge
  footprint icons pointing toward nearby moving enemies.
- **Height-limit ceiling** — reads the map name Mineplex announces at round
  start and draws a red grid ceiling at that map's kill-barrier Y. Every map
  has its own barrier height; the mod ships a hardcoded table of them.
- **Safety layer** — optional blue outline marking blocks placed near the
  barrier (wireframe only, no fill).
- **Origin beacon** — vertical beam at map origin (0,0) for orientation.
- **Kit tracking** — nametag + tab-list icons for detected kits.
- **Height HUD** — on-screen readout of current height vs. the barrier,
  position/scale configurable.

## Using it

- **Shift + P** — open settings GUI (toggle each feature individually).
- **F4** — toggle the height-limit ceiling on/off.
- **F6** — toggle a debug dump of map-detection chat/sidebar lines, useful if
  a map isn't being recognized.
- Everything else is passive: join a Micro Battles game and the mod reacts to
  chat/scoreboard on its own. Config is saved to a properties file next to
  the mod so settings persist between sessions.

## How it works (roughly)

Mineplex never exposes the kill-barrier height through any clean API — it's
an invisible plane. The mod infers it by matching the announced map name
against a hardcoded per-map Y table, then renders a translucent ceiling at
that height every frame, faded in as you approach it and occluded by real
terrain like any other geometry.

Map detection watches both chat and the scoreboard sidebar (Mineplex uses
different announce styles depending on context), strips color codes and
centering padding, and matches the cleaned name exactly against the table —
substring matching was tried first and false-matched unrelated gamemodes.

Alerts and kit tracking hook Weave's event bus for combat/entity events and
render HUD elements relative to the camera each frame.

## The hard part: getting the ceiling plane to actually render

This was the single hardest piece of the mod, for a few stacked reasons:

- **1.8.9's rendering pipeline doesn't want translucent, camera-relative,
  per-frame geometry to be cheap.** The ceiling and the safety-layer outline
  are baked into OpenGL display lists instead of rebuilt every frame, but
  `Tessellator.draw()` — the normal MC 1.8 drawing path — relies on client
  vertex-array state that a display list does **not** capture. A list built
  around `Tessellator.draw()` silently renders nothing. The fix was dropping
  to raw immediate-mode (`glBegin`/`glVertex`/`glEnd`) inside the list, which
  *is* fully captured.
- **Display lists baked with a color-per-vertex format lock in that color.**
  Baking the ceiling as `POSITION_COLOR` meant the vertex color overrode any
  later `GlStateManager.color()` call, so the plane was always stuck fully
  white — no tint, no fade. Switching to `POSITION`-only geometry let the
  per-frame color/alpha call drive both tint and fade-in independently of
  the baked list.
- **The barrier Y isn't one number — it's one number per map**, and the
  in-game announce format varies (chat line vs. scoreboard, with or without
  a "Map -" prefix, plus builder-credit text and centering padding to strip)
  and needed a table built by testing/observing every individual map, since
  Mineplex doesn't publish the barrier height anywhere.
- **A crash that only showed up under Lunar Client**, not vanilla/other
  clients: using `BlockPos.MutableBlockPos` for the safety-layer block scan
  triggered a class-init NPE under Lunar's remapping. Switching to plain
  `BlockPos` fixed it — the per-tick allocation cost is negligible since the
  scan is throttled anyway.

Getting all of that landing correctly, at the right height, faded and
tinted right, without a per-frame performance hit, and without crashing on
at least one popular third-party client, took by far the most iteration of
anything in this project.
