# Saturnic Customization (Themes & Lua Panels)

Saturnic supports Lua-based themes and simple custom panels.

## Where files go

- Themes: `config/Saturnic/themes/*.lua`
- Scripts (modules): `config/Saturnic/scripts/*.lua`

Open the in-game **Settings / Themes** screen from the ClickGUI dock (**Settings** button).

## Theme selector (in-game)

The Settings screen shows:
- `Default` + installed `.lua` themes
- `+` button to create a new theme template and open the Scripts IDE
- Custom panels registered by the active theme

Theme selection is saved to `config/Saturnic/active_theme.txt`.

## Lua theme format

Create a file like `config/Saturnic/themes/mytheme.lua`:

```lua
-- Saturnic Lua Theme
theme.set("accent", "#A855F7")   -- main signature color
theme.set("accent2", "#7C3AED")  -- secondary accent
theme.set("panel", "#0F0A14")    -- panel background
theme.set("topbar", "#120C18")
theme.set("dock", "#120C18")
theme.set("text", "#F3E8FF")
theme.set("text2", "#C4B5D6")
```

### Supported color keys
- `accent`
- `accent2`
- `panel`
- `topbar`
- `dock`
- `text`
- `text2`

### Color formats
- Hex string: `"#RRGGBB"` or `"#AARRGGBB"`
- RGB numbers: `theme.set("accent", 168, 85, 247)` (optional alpha 4th arg)

## Custom panels via Lua (baseline)

Themes can register simple panels that appear in the Settings screen:

```lua
panels.register({
  name = "My Panel",
  lines = {
    {type="label", text="Hello from Lua panel"},
    {type="button", text="Toggle ESP", action="command:toggle esp"},
    {type="button", text="Open Scripts IDE", action="screen:scripts"}
  }
})
```

### Supported line types
- `label` — text line
- `button` — clickable button with an action

### Supported actions
- `command:<saturnic command>` (runs a Saturnic command)
- `screen:scripts`
- `screen:clickgui`
- `theme:default`

## Replace the ClickGUI completely (Lua)

A theme can fully replace the default ClickGUI by registering `ui.set_clickgui(...)`.

```lua
ui.set_clickgui({
  init = function(ctx) end,

  render = function(ctx)
    -- full custom drawing
    ctx.fill(0, 0, ctx.width, ctx.height, "#CC0F0A14")
    ctx.text("My Custom GUI", 20, 20, "#FFFFFF", true)

    local y = 50
    for _, cat in ipairs(ctx.categories()) do
      ctx.text(cat.name, 20, y, "#A855F7", true)
      y = y + 14
      for _, f in ipairs(cat.features) do
        local c = f.enabled and "#A855F7" or "#AAAAAA"
        ctx.text((f.enabled and "[x] " or "[ ] ") .. f.name, 30, y, c, true)
        y = y + 12
      end
      y = y + 6
    end
  end,

  mouseClicked = function(ctx, mx, my, button)
    -- return true if handled
    return false
  end,

  mouseReleased = function(ctx, mx, my, button) return false end,
  mouseScrolled = function(ctx, mx, my, amount) return false end,
  keyPressed = function(ctx, key, scan, mods) return false end,
  charTyped = function(ctx, ch) return false end
})
```

### `ctx` (custom ClickGUI context)
- `ctx.width`, `ctx.height`, `ctx.mouseX`, `ctx.mouseY`, `ctx.theme`
- `ctx.fill(x,y,w,h,color)` / `ctx.rect(x,y,w,h,color)` (color: `#RRGGBB`, `#AARRGGBB`, or `r,g,b,a`)
- `ctx.text(str,x,y,color,shadow)` / `ctx.textWidth(str)`
- `ctx.logo(x,y,size)`
- `ctx.categories()` -> categories/modules list (`name`, `features[]` with `name`, `description`, `enabled`)
- `ctx.toggleFeature(name)` / `ctx.isFeatureEnabled(name)`
- `ctx.open("scripts"|"settings"|"hudeditor"|"clickgui")`
- `ctx.command("toggle esp")`

Notes:
- ESC still closes the screen.
- If the custom GUI errors, Saturnic falls back to the default ClickGUI.
- This is a safe baseline API (no raw MC rendering/objects exposed).

## Notes / limitations

- This is a safe baseline (sandboxed Lua, no OS/IO/Java reflection).
- Theme Lua can customize colors, register simple settings panels, and **fully replace ClickGUI rendering/input** via `ui.set_clickgui(...)`.
- The custom ClickGUI API is intentionally minimal/safe (draw primitives + module list/actions), not full raw Minecraft GUI access.
- For more advanced behavior, use script modules (`SCRIPTING.md`) and custom panels for quick actions.

