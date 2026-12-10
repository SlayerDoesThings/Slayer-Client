# Slayer Client

A purple & black Minecraft **26.3** (Fabric) client for private servers where you're operator, or for singleplayer —
plus the **Slayer Client Launcher**, a Windows app that installs and starts everything for you.

> Private project for Slayer and friends. The launcher asks for an access code.

## Download
1. Go to **[Releases](https://github.com/SlayerDoesThings/Slayer-Client/releases)**.
2. Download **Slayer-Client-Launcher-Setup.exe** from the newest `launcher-v…` release and run it.
   (Windows may say "unknown publisher" → **More info → Run anyway**.)
3. Open **Slayer Client** from your desktop, enter your access code, press **PLAY**.
   The launcher installs Fabric, Fabric API and Slayer Client, then opens the Minecraft Launcher with the
   **Slayer Client** profile selected.
4. In game, press **Right Shift** for the menu.

The launcher checks this repo for updates (button at the top right).

## Releases
| Tag | Contains |
|---|---|
| `v1.42`, `v1.43`, … | `Slayer-Client-X.jar` — the mod |
| `launcher-v0.2.0`, … | `Slayer-Client-Launcher-Setup.exe` — the launcher |

## Friend codes
`access.json` lists the fingerprints (SHA-256) of friend codes. Make codes in the launcher
(Settings → Friend codes, only visible to the owner), then copy the new `access.json` here.
Remove a line to turn that friend's code off.

## What's in here
| Folder | What |
|---|---|
| `src/` | the Fabric mod (Java 25, Mojang names) |
| `launcher/` | the launcher (Electron) |
| `install.ps1` / `INSTALL Slayer-Client.bat` | the one-click builder + installer (downloads Java 25 + Gradle by itself) |

## Build it yourself
- **Mod:** double-click `INSTALL Slayer-Client.bat` (Windows). The jar ends up in `build/libs/`.
- **Launcher:** `cd launcher && npm install && npx electron-builder --win dir`, then `makensis installer/setup.nsi`.
