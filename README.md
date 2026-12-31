<div align="center">

<img src="assets/Saturnic-Logo.png" alt="Saturnic logo" width="180">

# Saturnic

**An open-source, modular anarchy client for Minecraft 1.21.11, built for PvE and automation.**

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.11-62B47A)
![Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4)
![Java](https://img.shields.io/badge/Java-21-ED8B00)
![License](https://img.shields.io/badge/License-GPL--3.0-FF006A)

[Features](FEATURES.md) · [Install](#install) · [Build](#build-from-source) · [Discord](https://discord.gg/fkvKDz57Ku)

<img src="assets/clickgui.png" alt="Saturnic ClickGUI" width="850">

</div>

---

## Why Saturnic

Many popular clients are closed-source, paid and obfuscated, which makes them hard to audit or trust. Saturnic is the alternative: a lightweight client base whose code you can read, change and build yourself.

> Saturnic does not currently receive automated updates.

## Highlights

| Category | Examples |
| --- | --- |
| **Combat** | Aura, AutoCrystal, AutoTotem, AutoArmor, trap modules |
| **Movement** | ElytraFly, Speed, Flight, NoSlow, Velocity |
| **Render** | ESP, Tracers, Nametags, StorageESP, LogoutSpots |
| **World** | AutoTunnel, Scaffold, SpeedMine, Nuker, AutoFarm |
| **HUD** | Draggable elements with a built-in editor |
| **Tools** | Configs, in-GUI console, local MCP server for AI tools |

See **[FEATURES.md](FEATURES.md)** for the module reference.

## Install

**Requirements:** Minecraft 1.21.11, Java 21, Fabric Loader 0.18.2 or newer, and Fabric API.

1. Install Fabric Loader for Minecraft 1.21.11.
2. [Build the client](#build-from-source).
3. Put the client JAR and Fabric API in your `mods` folder.
4. Launch the game and press <kbd>P</kbd>.

## Quick start

| Action | How |
| --- | --- |
| Open the ClickGUI | <kbd>P</kbd> (rebindable, but it always needs a keyboard key) |
| Run a command | Type it in chat with the `-` prefix, for example `-esp` |
| Get help | Type `?saturnic` in chat (works with any prefix) |
| Use the console | Open **Console** in the ClickGUI; no prefix needed |

## Screenshots

<details>
<summary><b>HUD editor, friends and configs</b></summary>
<br>

<img src="assets/hudeditor.png" alt="HUD editor" width="850">
<img src="assets/friends.png" alt="Friends screen" width="850">
<img src="assets/configs.png" alt="Configs screen" width="850">

</details>

## Player intel

Records nearby player sightings and the areas you visit, separated by server and dimension. Data stays on your machine in `Saturnic/player-intel.json` inside the game directory.

| Command | What it does |
| --- | --- |
| `-intel start` / `-intel stop` | Start or stop logging |
| `-intel map` | Open the fullscreen map |
| `-intel players` | Show recent player coordinates |
| `-intel base <name>` | Save a base marker where you stand |
| `-intel list` / `-intel remove <name>` | List or remove markers |

Enable the `IntelMinimap` HUD element for a movable minimap, and bind its `OpenMap` setting to open the full map with a key. The full map supports zoom, panning and recentering. Heat shows recent visits and fades with age.

## AnarchyMod (optional, third-party)

On first startup, Saturnic asks whether to download **AnarchyMod 1.4.3** for 6b6t into your `mods` folder. It loads on the next launch. If you decline, you are not asked again; run `-anarchymod` to reopen the prompt.

> [!WARNING]
> Only install third-party code if you trust its publisher. Saturnic checks that the download is a Fabric mod archive, **not** that the code is safe.

## Build from source

You need Git and JDK 21. The Gradle wrapper is included.

```bash
git clone https://github.com/UnknownSkittle/Saturnic-client.git
cd Saturnic-client
./gradlew build      # Windows: gradlew.bat build
```

The client JAR is written to `saturnic-client/build/libs/` and includes the `saturnic-api` dependency.

To start a development client, run `./gradlew client`.

## Community

Questions, bug reports and ideas are welcome on [Discord](https://discord.gg/fkvKDz57Ku).

## License

Licensed under the **GNU General Public License v3.0 only**. See [LICENSE](LICENSE).
