# Reliable Client (Fabric, Minecraft 26.3)

A powerful toolkit for server operators and singleplayer worlds - **not a hack client**. Server features only work in singleplayer, on servers running Reliable Client, or for players with operator (OP) permission.

Two launchers: **Reliable Client** (public - the mod is off until you switch it on in Mods) and **Reliable Dev Client** (needs the access code).

A purple & black client with a click-GUI menu, HUD, and server-side admin toggles.

## Controls
- **Right Shift**: open the menu
- **C** (hold): zoom
- In the menu: **left-click** toggles a module, **right-click** opens its settings, **drag** a panel header to move it, **right-click** a header to collapse it
- To give any module its own hotkey, go to Options > Controls > Key Binds > **Reliable Client**

Your toggles, settings and panel positions save to `.minecraft/config/slayer-client.json`.

## Modules
| Panel | Modules |
|---|---|
| Visual | Fullbright, Zoom (FOV + smooth camera), No Weather |
| Movement | Auto Sprint, Toggle Sneak |
| HUD | Watermark, Module List, Info HUD (FPS / XYZ / Nether coords / facing / ping / CPS), Keystrokes, Armor Status |
| Utility | Auto Respawn, Death Coords, Low Health Alert |
| Server | Fly, God Mode, Night Vision, Speed (1-10), Heal, Feed |

**Server panel:** these run the `/slayer` command, so they only work when Reliable Client is installed **on the server**
(or you're in singleplayer with cheats on) and you are **operator**. Other players can't use them.
Commands: `/slayer fly|god|nightvision <true|false>`, `/slayer speed <1-10>`, `/slayer heal`, `/slayer feed`.

## Building the .jar
You need **Java 25** (JDK) installed.

**Option A: IntelliJ IDEA (easiest)**
1. File > Open > select the `Slayer-Client` folder. Let Gradle finish importing (first time takes a while; it downloads Minecraft).
2. Open the Gradle panel on the right > Tasks > build > double-click **build**.
3. The mod is in `build/libs/Slayer-Client-1.0.0.jar`.

**Option B: command line** (with Gradle 9.6+ installed)
```
gradle wrapper
gradlew build
```

## Installing
1. Install **Fabric Loader** for 26.3 (fabricmc.net/use).
2. Put `Reliable-Client-1.0.jar` **and Fabric API** (for 26.3) in `.minecraft/mods`.
3. For the server toggles, also put both jars in your server's `mods` folder.

## If the build shows errors
Minecraft 26.x renamed a lot of code and this was written without compiling against the game.
If a name doesn't match, copy the error lines and send them back to get it fixed.
Newer Fabric versions: https://fabricmc.net/develop/

## Reliable Client accounts (email or Google)

The launcher signs people in with Firebase Authentication (free):
1. console.firebase.google.com - Add project. Authentication - Get started - turn on **Email/Password** and **Google**.
2. Project settings - copy the **Web API key**.
3. Google sign-in in a desktop app also needs: console.cloud.google.com (same project) - APIs & Services - Credentials - Create OAuth client ID - **Desktop app**. Copy the client ID and secret.
4. Put them in `launcher/app/auth-config.json` before building (public launcher), or paste them in Settings - Reliable Client account (Dev launcher).
