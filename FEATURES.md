# Saturnic — Feature Modules

Every module below is a `Feature` implementation registered automatically through the
`@RegisterFeature` annotation (`FeatureRegistry` scans the class path at startup).

**Basics**

| Action | How |
| --- | --- |
| Open the ClickGUI | `P` by default (rebindable in `ClickGui` module) |
| Toggle a module | Left click its row in the ClickGUI, or use its keybind |
| Change a setting | Left click sliders/toggles, cycle enums with left/right click |
| Change a color | Right click the color swatch to expand the picker (hue bar, saturation/value square, alpha slider) |
| Chat commands | Prefix `-` (e.g. `-esp`, `-help`), type `?saturnic` for help |
| CLI tab | Open the **Console** screen in the ClickGUI — type commands without a prefix, `↑`/`↓` for history; chat output is mirrored live |
| Configs | Saved/loaded through the Configs screen in the ClickGUI |

Modules are grouped into the categories used by the ClickGUI:
**Client · Combat · Movement · Render · World · Highway · Exploits · Miscellaneous · HUD**.

---

## Client

Global client-side configuration modules.

| Module | Description |
| --- | --- |
| ClickGui | Opens the client UI (keybind, scale, animation options). |
| ConfigMCP | Local MCP server so AI tools (Claude Code, Ollama…) can read and write the config — see below. |
| Color | Global color scheme: global/friend/enemy colors and rainbow mode used across the client. |
| Font | Custom font renderer selection and sizing. |
| Fun | Joke/extra toggles. |
| HUD | Controls in-game HUD and chat animation. |
| Latency | Defines how ping is calculated and displayed. |
| Patch | Server-specific hotfixes and compatibility patches. |
| RandomFeature | Insane tech. |
| Rotations | Client rotation behavior configuration (used by combat modules). |
| Target | Target selection logic shared by combat modules. |
| Trap | Global configuration for the trap family of modules. |

---

## Combat

| Module | Description |
| --- | --- |
| Aura | Attacks selected targets automatically (killaura). |
| AutoArmor | Automatically equips the best armor pieces. |
| AutoBowRelease | Automatically releases the bow after holding it for a set time. |
| AutoCrystal | Places and breaks end crystals to kill people, if you are good enough! |
| AutoLog | Automatically logs out in certain conditions (panic). |
| AutoMine | Manages which blocks SpeedMine is allowed to mine. |
| AutoPot | Throws the specified splash potion above/below you. |
| AutoTotem | Automatically moves a totem into your hand. |
| AutoTrap | Traps the current target to prevent movement. |
| AutoWeb | Automatically places webs around the target. |
| AutoXP | Repairs armor by throwing XP bottles. |
| BowAim | Aims at targets with bow/trident. |
| ClickAction | Uses a configured item on key press (e.g. click pearl). |
| CrawlTrap | Places a block above the target's head to hold them crawling. |
| Criticals | Changes movement so attacks always crit. |
| FeetTrap | Places blocks around your feet. |
| HeadTrap | Places a block above your head. |
| Replenish | Automatically refills the hotbar from your inventory. |
| SelfTrap | Traps yourself to prevent damage. |
| SelfWeb | Automatically places webs on yourself. |

---

## Movement

| Module | Description |
| --- | --- |
| AirJump | Allows jumping while in air on key press. |
| GhostRun | Record and replay movement runs as translucent ghosts, showing distance ahead/behind. |
| ModuleConflicts | HUD showing which modules requested rotation or input this tick, which won, and which were overridden. |
| RoadRadar | Scans loaded chunks ahead for holes and obstructions on your flight line, showing distance and optionally stopping before impact. |
| PointOfNoReturn | Estimates remaining elytra range based on durability, rockets and consumption, warns when cannot return. |
| LagSentinel | Detects server lag and pauses movement modules before rubberband, then resumes them. |
| LagSavant | Watches server tick timing rhythm (time-packet intervals) and estimates safer action windows (heuristic, not guaranteed). |
| SetbackMap | Records setback locations and speeds per server, optionally lowers speed cap near them. |
| AntiAim | Makes you spin. |
| AutoJump | Automatically jumps. |
| AutoWalk | Automatically walks forward. |
| ClickTP | Teleports to the block you are looking at when the key is pressed. |
| ElytraFly | Improves elytra flying. |
| FastAccel | Accelerates movement instantly. |
| FastFall | Falls from blocks faster. |
| FastStairs | Jumps on stairs precisely so you speed up. |
| Flight | Provides directional flight controls. |
| GuiMove | Allows movement keys to work in most GUIs. |
| HighJump | Modifies jump strength. |
| NoFall | Reports grounded movement after a fall-distance threshold. |
| NoLevitation | Removes the levitation status effect. |
| NoSlow | Reduces slowdown caused by using items/sneaking. |
| Parkour | Automatically jumps at the edge of blocks. |
| Sneak | Automatically sneaks. |
| Speed | Increases movement speed. |
| Sprint | Automatically sprints while moving. |
| TickShift | Tick acceleration to speed up. |
| Velocity | Reduces incoming knockback. |
| Yaw | Snaps player yaw to the nearest fixed angle. |

---

## Render (Visuals)

| Module | Description |
| --- | --- |
| BaseFinder | Marks loaded areas with clusters of storage blocks as possible bases. |
| NewChunks | Heuristic chunk classifier (NEW/OLD/UNKNOWN) with flowing-liquid/palette/version-block detectors, confidence+evidence, overlay/export/save, raw packet evidence cap. |
| PortalLink | OW/Nether coord converter (x8), portal link prediction/recording, asymmetry flagging, 3D link markers, save per server (heuristic/uncertain when unloaded). |
| BetterInventory | Quality-of-life improvements for inventory management. |
| BlockHighlight | Highlights the block you are looking at. |
| BlockSearch | Searches for specified blocks. |
| ChunkTrail | Finds/scores chunk trails from NewChunks data (length/width/straightness/confidence), renders/saves trails; optional chaser follows selected trail via HighwayService (stops on manual input/setback/low health/elytra/rockets/low confidence). Heuristic, not proof of player presence. |
| Breadcrumbs | Shows movement trails. |
| BreakHighlight | Highlights the block being broken. |
| ClientTime | Sets the game time client side. |
| **ESP** | **Highlights entities with screen-space boxes, glow outlines or world boxes — see below.** |
| EntitySearch | Searches for specified entities. |
| FreeLook | Look around freely without moving your real yaw/pitch. |
| Freecam | Fly around freely without moving your player. |
| Fullbright | Modifies game brightness (gamma). |
| ItemSearch | Searches for specified item entities. |
| LogoutSpots | Marks where players disconnected — see below. |
| MovementPrediction | Draws curveable prediction lines showing where an entity is likely to go — see below. |
| Nametags | Draws detailed nametags above entities (health, ping, armor, totem pops…). |
| NoRender | Prevents rendering of selected overlays/effects. |
| NoWeather | Disables rendering of weather. |
| PhaseESP | Highlights blast blocks you can phase in. |
| PlayerIntel | Logs player sightings and saved base locations. |
| ShulkerView | Shows a preview of shulker box contents. |
| StorageESP | Highlights loaded chests, barrels, shulkers and utility storage blocks. |
| Tracers | Draws view-aligned lines to selected ESP and search targets. |
| ViewClip | Disables block clipping and extends camera distance. |
| Viewmodel | Modifies hand position, scale and rotation. |

---

## World

| Module | Description |
| --- | --- |
| AutoEat | Automatically eats the best food. |
| AutoFarm | Automatically plants specified crops. |
| AutoFirework | Automatically fires fireworks. |
| AutoNametag | Automatically renames nearby entities with nametags. |
| AutoSheep | Automatically shears nearby sheep. |
| AutoSign | Automatically fills signs. |
| AutoTool | Selects the best mining tool from the hotbar. |
| AutoTunnel | Automatically tunnels blocks in front of you. |
| ChestStealer | Moves container contents into your inventory. |
| FastPlace | Decreases the cooldown between block/item use. |
| Fucker | Automatically breaks the selected type of block around you. |
| LiquidFill | Automatically fills nearby liquids with blocks. |
| MapSpammer | Automatically fills item frames with your maps. |
| NoBreakDelay | Removes the vanilla block-break delay. |
| NoInteract | Prevents interacting with certain blocks. |
| Nuker | Automatically breaks blocks around you. |
| Scaffold | Automatically places scaffolding blocks under you. |
| SpeedMine | Increases mining speed. |

---

## Highway

Core highway automation suite (in progress, built phase-by-phase).

| Module | Description |
| --- | --- |
| HighwayService | Core service: detects highway axis/diagonal and lane, stores profile (width/height/floor Y/rails/materials), and arbitrates rotation/input/inventory control between highway modules. |
| HighwayTravel | Travels along detected/forced highway axis, snaps yaw, keeps lane with tolerance, optional walk/sprint or elytra-bounce assist steering, stops at target coordinates. |
| ObstacleAssist | Scans ahead for holes, walls and lava on the highway path; can stop (input override) or warn with distance. |
| ElytraSwap | Replaces equipped elytra before it breaks (durability threshold), with cooldown and no-replacement warning/pause option. |
| StuckRecovery | Detects no-progress/rubberband (position correction packet), performs limited recovery retries (pause/jump/toggle-forward), then pauses on failure. |
| HighwayDigger | Clears breakable blocks in the highway profile ahead (width/height/floor from HighwayService), with auto-tool selection, durability guard, and per-tick scan/action limits. |
| LiquidPlugger | Scans ahead for lava/water in the highway profile and places solid blocks to seal them before digging (limited per tick). |
| ItemPickup | Approaches wanted dropped items (optional whitelist) and discards configured junk from inventory on interval/limits. |
| HighwayBuilder | Paves highway floor (and optional rail lane) from profile using available blocks, with scan/placement limits. |
| HighwayRepair | Scans for missing/replaceable floor (and below-floor) blocks in profile and repairs them with limited placements. |
| ShulkerRestock | Smart shulker restocker/kit builder: named kit JSONs (`config/Saturnic/kits`), save-current-inventory-as-kit, best-shulker selection by contents, place/open/take-only-missing/break/pickup with confirmation waits/timeouts/retries, kit-builder into open shulker, mismatch stop/report. |
| ToolRepair | Throws XP bottles in limited bursts to mend damaged armor/held items (optional mending-only check, rotation down). |
| EchestMine | Places and mines ender chests to obtain obsidian when stock is low (no-silk preference), with cycle/timeout limits. |
| HighwaySafety | Safety monitor: pause/logout on players, low health/totems/elytra durability/tools/materials/full inventory; enables AutoEat when hungry (reuse). |
| HighwayHud | HUD/stats: speed, distance, ETA (from HighwayTravel target), OW/Nether coords, blocks mined/placed counters, supplies remaining, current task/pause reason, damage log file (`nami/highway/damage-log.txt`). |

---

## Exploits

| Module | Description |
| --- | --- |
| AirPlace | Allows placing blocks mid-air. |
| AntiHunger | Reduces hunger exhaustion. |
| ChorusControl | Controls chorus fruit teleport position. |
| HitboxDesync | Hitbox desync tech. |
| IllegalDisconnect | Cancels disconnects and sends invalid packets to force close the connection. |
| NoGlitchBlocks | Prevents ghost place/destroy glitches. |
| NoGlitchItems | Prevents ghost items in the inventory. |
| NoHitDelay | Removes the vanilla hit delay. |
| NoJumpDelay | Removes the vanilla jump delay. |
| NoRotate | Prevents forced server rotation packets from being applied. |
| Phase | Walk through solid blocks. |
| Reach | Extends player reach values. |
| Swing | Modifies the swing animation sent to the server. |
| Timer | Modifies game tick speed. |
| XCarry | Allows wearing items in craft slots. |

---

## Miscellaneous

| Module | Description |
| --- | --- |
| Agro | Automatically looks at certain mobs. |
| Announcer | Announces certain actions in chat (joins, visual range…). |
| AutoReconnect | Automatically reconnects to the specified server. |
| BetterTab | Extends tab list limits and tweaks it. |
| EchestFarmer | Automatically places and breaks ender chests. |
| InvCleaner | Throws specified items out of your inventory. |
| NameProtect | Replaces your name client-side everywhere. |
| NoPacketKick | Prevents kicks caused by netty exceptions. |
| NoSoundLag | Sound tweaks to avoid sound-related lag. |
| Respawn | Death screen tweaks (auto respawn). |
| SkinBlink | Blinks player model layer parts. |
| UnfocusedFPS | Limits frame generation while the window is unfocused. |

---

## HUD

HUD elements are draggable in the HUD editor and each expose position/alignment settings.

| Module | Description |
| --- | --- |
| ArmorHud | Displays equipped armor. |
| CPS | Displays current crystals per second (counts all entities in range). |
| Coordinates | Displays player coordinates. |
| Direction | Displays accurate yaw/pitch. |
| Durability | Displays durability of the item in the main hand. |
| EntityList | Shows nearby entities. |
| Facing | Displays player facing direction. |
| FeatureList | Shows enabled and drawn modules. |
| FPS | Displays current FPS. |
| IntelMinimap | Shows player intel heat, sightings and saved bases. |
| LagWarning | Displays a warning when the connection is unstable. |
| Packets | Displays sent packets. |
| Ping | Displays current ping. |
| PlayerList | Shows nearby players. |
| PotCounter | Displays potion count and active effect time. |
| SearchList | Shows nearby blocks found by the search modules. |
| Setback | Displays a warning when the server cancelled your packets. |
| Speed | Displays current player speed. |
| Time | Displays real or game time. |
| TPS | Displays server TPS. |
| TotemCount | Displays the number of totems in the inventory. |
| Uptime | Displays total Minecraft runtime. |
| Watermark | Displays the Saturnic icon watermark. |
| MPRIS | Shows currently playing media (Linux/playerctl first; macOS/Windows best-effort). |
| PcSpecs | Shows PC specs (OS/CPU cores/RAM/GPU/FPS/Java). |
| ServerInfo | Shows current server/IP and ping. |
| Biome | Shows current biome. |
| Weather | Displays current weather. |

---

## ESP — module reference

`ESP` (aliases: `esp`, `wh`, `boxes`) highlights entities. It renders in three modes,
selected with the **Mode** setting:

| Mode | Rendering |
| --- | --- |
| `BOX2D` (**default**) | Screen-space sharp-cornered (Minecraft-style) box drawn around the projected entity hitbox, with a gradient outline, a concentric-ring glow around it, translucent fill and a health bar on the side. |
| `BOX` | World-space outlined/filled box drawn around the entity hitbox. |
| `GLOW` | Vanilla glow outline on the entity (uses the global/friend colors from the `Color` module). |

### Target filters (all modes)

| Setting | Default | Description |
| --- | --- | --- |
| Players | on | Other players. |
| Peacefuls | on | Passive mobs. |
| Neutrals | off | Neutral mobs. |
| Hostiles | off | Hostile mobs. |
| Items | on | Dropped item entities. |
| ItemBoundingBox | on | Draw item boxes in world space (GLOW mode only). |
| Crystals | off | End crystals. |
| Distance | 52 | Maximum render distance (GLOW and BOX2D). |
| MobSpawn / SpawnLight | off / 7 | Highlights blocks where mobs can spawn (all modes). |

Friends are always drawn with the friend color when **FriendColor** is enabled.

### BOX2D styling — every color is a `ColorSetting`

All of these settings only appear in the ClickGUI when **Mode = BOX2D**.
Colors are edited directly in the ClickGUI: **right click the color swatch** to open the
picker (drag the hue bar, the saturation/value square and the alpha slider). Values are
saved to the config like any other setting, so a profile keeps its own ESP colors.

| Setting | Default | Description |
| --- | --- | --- |
| BoxColor | `#FFFFFF` | Top color of the outline gradient (also used for the glow). Alpha is respected. |
| BoxColor2 | `#00FFFF` | Bottom color of the outline gradient (cyan by default). |
| Gradient | on | Blend BoxColor → BoxColor2 vertically along the outline (and the glow). Off = solid BoxColor. |
| FillColor | `rgba(0,0,0,90)` | Translucent background inside the box. |
| Glow | 2.0 | Concentric outline rings drawn around the border, fading with distance (0 disables it). |
| Padding | 1.0 | Pixels of padding added around the projected hitbox. |
| Border | 1 | Outline thickness in pixels (1–4). |
| FriendColor | on | Use the `Color` module's friend color for friends instead of BoxColor. |
| HealthBar | on | Draw the vertical health bar to the left of the box (moves to the right side if the left is off screen). |
| BarWidth | 3 | Health bar width in pixels. |
| HealthHigh | `#55FF78` | Bar color at full health. |
| HealthMid | `#FFD746` | Bar color at half health. |
| HealthLow | `#FF4646` | Bar color at critical health. |
| HealthTrack | `rgba(0,0,0,150)` | Background track behind the health bar. |

Health bar color is smoothly interpolated **low → mid → high** from 0 % to 100 % health,
and absorption hearts are counted as health. Entities without health (items, crystals…)
simply get no bar.

### Notes

- Boxes are skipped when any hitbox corner is behind the camera or the box is fully
  off screen, so there are no projection artifacts when standing inside an entity.
- `Tracers` reuses the ESP target list (`ESP` toggle inside Tracers), so both modules
  stay in sync with the filters above.
- `Nametags`, `StorageESP`, `PhaseESP`, `BlockHighlight` and `EntitySearch`/`ItemSearch`
  are separate modules and are unaffected by the ESP mode.

---

## MovementPrediction — module reference

`MovementPrediction` (aliases: `movepred`, `prediction`) draws **three curveable lines**
per target showing where the player or entity is likely to go: one straight ahead and
one drifting left / right. The lines follow the target's current motion and yaw, bending
progressively along their length.

| Setting | Default | Description |
| --- | --- | --- |
| Targets | `PLAYERS` | Who gets prediction lines (players / all living entities). |
| Length | 30 | How many ticks ahead the lines project (5–120). |
| Curve | 12.0 | How sharply the side lines drift away from the straight one (0 = only the straight line). |
| Width | 1.5 | Line thickness in pixels. |
| Range | 48.0 | Maximum target distance. |
| FadeTail | on | Lines fade out towards their far end. |

---

## LogoutSpots — module reference

`LogoutSpots` (alias: `logoutspot`) records the last known position of every player when
they disconnect (`ClientboundPlayerInfoRemovePacket`) and renders a marker at that spot:

- a 3D box (toggleable), the player's name and how long ago they logged out,
- dimension-scoped — a spot only shows in the dimension it was recorded in,
- persisted to `logout-spots.json` (like `PlayerIntel`), so spots survive restarts.

| Setting | Default | Description |
| --- | --- | --- |
| Box | on | Draw the 3D box at the logout position. |
| Name | on | Draw the player name above the spot. |
| Time | on | Draw "logged out X ago" under the name. |
| Lifetime | 300 | Seconds before a spot expires (10–1800). |
| MaxSpots | 32 | Maximum spots kept per dimension (1–256). |
| SpotColor | `#FF5A5A` | Marker color (alpha respected). |

---

## ConfigMCP — module reference

`ConfigMCP` (alias: `mcp`) starts a **local MCP server** on `127.0.0.1` so AI tools
(Claude Code, Ollama, …) can read and write a working configuration for your servers.

- Streamable HTTP transport at `POST /mcp`, protocol `2025-06-18`.
- Tools: `list_features`, `get_feature`, `set_enabled`, `set_setting`, `list_configs`,
  `save_config`, `load_config`.
- All mutations are marshalled to the render thread (5 s timeout), so the client never
  touches settings off-thread.

Hook up Claude Code:

```
claude mcp add --transport http saturnic http://127.0.0.1:2847/mcp
```

| Setting | Default | Description |
| --- | --- | --- |
| Port | 2847 | Listen port (1024–65535). Restart the module after changing it. |
| AllowWrite | on | When off, the server is read-only (`set_*` / `save` / `load` are refused). |

---

## Console (CLI tab)

The ClickGUI has a **Console** screen — a command line instead of the GUI:

- type chat commands **without** the `-` prefix (the prefix also works),
- `↑` / `↓` walks the command history,
- chat output (command results, module messages) is mirrored live while the screen is
  open, so you see the output right under the prompt.

Example: `esp on`, `movementprediction set Curve 25`, `configmcp off`.

---

## Module fixes (this update)

- `Respawn` → **LogCords** now actually sends your death coordinates to chat (it was a
  no-op before).
- Always-on client modules (`Color`, `Trap`, `Latency`, `Patch`, `Rotations`, `Target`)
  use a proper *forced* flag: disabling them from chat/config no longer flips them back
  on with a misleading message, and config loads can't turn them off.
- Two dead modules were re-enabled: **PacketLogger** (was `RandomFeature`) and
  **PredictionDebug** (was `FunFeature`).
- `Phase` no longer steals the `clickpearl` alias (owned by `ClickAction`).
- The Movement `Speed` and HUD `Speed` modules no longer collide in config lookups —
  both stay reachable (HUD one via identifier, e.g. `-feature SpeedHudElement`).
- NPE guards added to `GuiMove`, `XCarry`, `NoInteract` and `Respawn` (safe to use on
  the multiplayer screen / before joining a world).
