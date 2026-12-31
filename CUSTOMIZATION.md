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

## Notes / limitations

- This is a safe baseline (sandboxed Lua, no OS/IO/Java reflection).
- Theme Lua currently customizes colors and simple panels/buttons (not full arbitrary GUI drawing yet).
- For more advanced behavior, use script modules (`SCRIPTING.md`) and custom panels for quick actions.
