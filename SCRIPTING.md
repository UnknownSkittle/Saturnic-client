# Saturnic Lua Scripting (LuaJ)

Saturnic includes a sandboxed Lua scripting runtime powered by **LuaJ (`luaj-jse:3.0.1`)**.

Scripts are loaded from:

```text
config/Saturnic/scripts/
```

Use the **ClickGUI → Scripts** dock button to open the in-game **Scripts IDE** (replaces the ClickGUI screen, like HUD Editor). Press `Esc` to return.

## Quick start

1. Open ClickGUI and click **Scripts**.
2. Click **Open Folder** (or create the folder manually).
3. Create a file like `hello.lua`:

```lua
module.register({
  name = "Hello",
  description = "Simple example script"
})

function onEnable()
  client.log("Hello script enabled")
end

function onDisable()
  client.log("Hello script disabled")
end

function onTick()
  if player.isInGame() then
    -- runs every client tick while enabled
  end
end
```

4. Click **Reload** in the IDE (or run `reload` in the terminal).
5. Enable it from the **Scripts** category in ClickGUI (or toggle via IDE terminal: `toggle hello`).

## IDE (in-game)

The Scripts screen includes:
- **File tree** (left): script files in `config/Saturnic/scripts`
- **Editor** (center): Lua editor with basic syntax highlighting and line numbers
- **Terminal** (bottom): script manager commands/output

### IDE keys/buttons
- `Ctrl+S` — save current file
- `Ctrl+R` — reload scripts
- `Esc` — back to ClickGUI
- Buttons: `Save`, `Reload`, `New`, `Open Folder`

### Terminal commands
- `help`
- `list`
- `reload`
- `save`
- `open <name>`
- `toggle <name>`
- `new`
- `clear`

> The terminal is an in-app script terminal (safe commands), not an OS shell.

## Script lifecycle

- **Load/compile** happens when a script is enabled (or re-enabled/reloaded).
- **Enable** calls `onEnable()` if present.
- **Disable** calls `onDisable()` if present and unloads the script state.
- **Reload** rescans the scripts folder and re-enables scripts that were enabled before reload.
- Enabled script names are persisted to `config/Saturnic/scripts_enabled.txt`.

Errors (syntax/runtime) are caught and printed to chat as:

```text
[Lua] <script> (<event>): <error>
```

The game should not crash because of a script error.

## Sandboxing / security

Scripts run in a **sandboxed LuaJ environment** (not `JsePlatform.standardGlobals()`).

Allowed standard libs (safe subset):
- `base` (limited)
- `table`
- `string`
- `math`
- `coroutine`
- `bit32`

Blocked/removed:
- `os`
- `io`
- `luajava` (Java reflection bridge)
- `debug`
- `dofile`, `loadfile`, `load`, `require`
- `package.loadlib/searchpath/cpath/path/preload/loaded` access

This is designed to prevent filesystem/OS/Java reflection access from scripts. Still review scripts before enabling them.

## Real modules

Each `.lua` file in `config/Saturnic/scripts/` is registered as a **real Saturnic module** in the **`Scripts`** ClickGUI category.

- The module name is the script file name (e.g. `autojump.lua` -> module `autojump`).
- Enable/disable from the ClickGUI module list or from the Scripts IDE.
- Script module enabled state/settings are saved through normal Saturnic config.
- `module.register(...)` sets script metadata (description/name metadata used by script runtime).

```lua
module.register({
  name = "AutoJump",
  description = "Jumps automatically"
})
```

> Note: top-level script code runs during script discovery/probe and again when enabled. Keep top-level code declarative (settings/metadata/handlers).

### `events`
Register callbacks:

```lua
events.on("tick", function() end)
events.on("render2d", function() end)
events.on("render3d", function() end)
events.on("packet_send", function(packet) end)
events.on("packet_receive", function(packet) end)
```

You can also define global handler functions (aliases supported):

- `onEnable()`
- `onDisable()`
- `onTick()` / `tick()` / `onUpdate()`
- `onRender2D()` / `render2d()`
- `onRender3D()` / `render3d()`
- `onPacketSend(packet)` / `packet_send(packet)`
- `onPacketReceive(packet)` / `packet_receive(packet)`

### `client`
```lua
client.log("message")        -- logs to in-game chat with [Lua:<name>]
client.chat("hello")         -- sends a chat message (if connected)
client.command("toggle esp")  -- runs a Saturnic command (no prefix needed)
client.toggleModule("ESP")    -- toggle any module by name
client.isModuleEnabled("ESP") -- boolean
client.name                    -- script name
```

### `player`
```lua
player.isInGame()       -- boolean
player.getName()
player.getHealth()
player.getPos()         -- { x=..., y=..., z=... }
player.getYaw()
player.getPitch()
player.setYaw(90)
player.setPitch(0)
player.jump()           -- jumps if on ground
player.swing()          -- main-hand swing
```

### `world`
```lua
world.isLoaded()        -- boolean
world.getDimension()    -- e.g. "minecraft:overworld"
world.getBlock(x, y, z) -- block id string
```

### `modules` (interact with real Saturnic modules)
```lua
modules.list()                         -- table of module names
modules.isEnabled("Step")
modules.toggle("Step")
modules.setEnabled("Step", true)
modules.getSetting("Step", "Height")  -- bool/number/string value (common types)
modules.setSetting("Step", "Height", 2.0)
```

### `settings` (real script module settings)
Declare settings at top level so they are registered as real ClickGUI settings:

```lua
local autoJump = settings.bool("AutoJump", true)
local speed = settings.number("Speed", 1.0, 0.1, 5.0)
local label = settings.string("Label", "hello") -- script-side value
```

- `settings.bool(name, default)` -> boolean (real BoolSetting in ClickGUI)
- `settings.number(name, default, min, max)` -> number (real DoubleSetting in ClickGUI)
- `settings.string(name, default)` -> string (script-side storage)

### `packet` object (for packet events)
Packet handlers receive a minimal safe wrapper:

```lua
function onPacketSend(packet)
  -- packet.name  (simple class name)
  -- packet.class (full class name)
  -- packet.cancel()
end
```

## Examples

### 1) Simple tick logger
```lua
module.register({ name = "TickLogger", description = "Logs player position periodically" })

local ticks = 0

function onTick()
  if not player.isInGame() then return end
  ticks = ticks + 1
  if ticks % 100 == 0 then
    local p = player.getPos()
    client.log(string.format("pos: %.1f %.1f %.1f", p.x, p.y, p.z))
  end
end
```

### 2) Auto-jump
```lua
module.register({ name = "AutoJump", description = "Jumps when on ground" })

function onTick()
  if not player.isInGame() then return end
  if settings.bool("Enabled", true) then
    player.jump()
  end
end
```

### 3) Packet filter (cancel by class/name)
```lua
module.register({ name = "PacketFilter", description = "Cancels selected outgoing packets" })

function onPacketSend(packet)
  -- Example: inspect names in chat/log first, then cancel specific ones
  if packet.name == "ServerboundMovePlayerPacket" then
    -- packet.cancel() -- dangerous example, disabled by default
  end
end
```

### 4) Render hook skeleton
```lua
module.register({ name = "RenderHooks", description = "Render callbacks (no draw API yet)" })

function onRender2D()
  -- Called during 2D render event.
  -- Drawing API is not exposed yet; use for lightweight logic only.
end

function onRender3D()
  -- Called during 3D render event.
end
```

### 5) World/block check
```lua
module.register({ name = "BlockCheck", description = "Checks block under player" })

function onTick()
  if not player.isInGame() or not world.isLoaded() then return end
  local p = player.getPos()
  local b = world.getBlock(math.floor(p.x), math.floor(p.y - 1), math.floor(p.z))
  if b == "minecraft:diamond_block" then
    client.log("Standing on diamond block!")
  end
end
```

## Current limitations

- Render events are hooked, but there is no safe drawing/ESP/text rendering API exposed yet.
- Packet wrapper is minimal (`name`, `class`, `cancel`) and does not expose packet fields.
- Script string settings are script-side (not native ClickGUI widgets); bool/number are real module settings.
- Top-level script code is executed during probe/discovery and again on enable (keep it declarative).
- In-app terminal is for script manager commands (no OS shell).

## Troubleshooting

- If a script doesn’t appear: make sure it ends with `.lua` and is in `config/Saturnic/scripts/`.
- If a script errors: check chat for `[Lua] ...` error message, fix file, then `Reload`.
- If an enable toggle turns off immediately: script likely failed during load/`onEnable`.
