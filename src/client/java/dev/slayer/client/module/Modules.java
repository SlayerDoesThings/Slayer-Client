package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.gui.Theme;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.schematic.SchematicManager;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Selection;
import dev.slayer.client.tools.Waypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.ArrayList;
import java.util.List;

/** Every toggle in Reliable Client lives here. */
public final class Modules {
	public static final List<Module> ALL = new ArrayList<>();

	// ---------------- VISUAL ----------------
	public static final FpsBoost FPS_BOOST = reg(new FpsBoost());
	public static final Fullbright FULLBRIGHT = reg(new Fullbright());
	public static final Zoom ZOOM = reg(new Zoom());
	public static final NoWeather NO_WEATHER = reg(new NoWeather());
	public static final NoRender NO_RENDER = reg(new NoRender());
	public static final Breadcrumbs BREADCRUMBS = reg(new Breadcrumbs());
	public static final Extras.CustomCrosshair CROSSHAIR = reg(new Extras.CustomCrosshair());
	public static final Extras.BlockOutline BLOCK_OUTLINE = reg(new Extras.BlockOutline());
	public static final Esp ESP = reg(new Esp());
	public static final BlockXray BLOCK_XRAY = reg(new BlockXray());
	public static final Rope ROPE = reg(new Rope());
	public static final Infection INFECTION = reg(new Infection());
	public static final HopperSpeed FASTER_HOPPERS = reg(new HopperSpeed());
	public static final GodEdit GOD_EDIT = reg(new GodEdit());
	public static final AutoTorch AUTO_TORCH = reg(new AutoTorch());
	public static final AutoPlace AUTO_PLACE = reg(new AutoPlace());
	public static final AutoTorch.DarkSpots DARK_SPOTS = reg(new AutoTorch.DarkSpots());
	public static final Extras.HitParticles HIT_PARTICLES = reg(new Extras.HitParticles());
	public static final Extras.LowFire LOW_FIRE = reg(new Extras.LowFire());
	public static final Extras.TimeChanger TIME_CHANGER = reg(new Extras.TimeChanger());
	public static final Extras.SkyColor SKY_COLOR = reg(new Extras.SkyColor());

	// ---------------- MOVEMENT ----------------
	public static final AutoSprint AUTO_SPRINT = reg(new AutoSprint());
	public static final ToggleSneak TOGGLE_SNEAK = reg(new ToggleSneak());
	public static final Extras.AutoWalk AUTO_WALK = reg(new Extras.AutoWalk());
	public static final Simple SCROLL_ZOOM = reg(new Simple("scroll_zoom", "Scroll Zoom", "Scroll the mouse wheel while zooming to zoom more/less", Category.MOVEMENT, true));

	// ---------------- HUD ----------------
	public static final Simple WATERMARK = reg(new Simple("watermark", "Watermark", "Shows the Reliable Client logo in the corner", Category.HUD, true));
	public static final Simple MODULE_LIST = reg(new Simple("module_list", "Module List", "Lists your enabled modules on the right", Category.HUD, true));
	public static final InfoHud INFO_HUD = reg(new InfoHud());
	public static final Keystrokes KEYSTROKES = reg(new Keystrokes());
	public static final Extras.ArmorStatus ARMOR_STATUS = reg(new Extras.ArmorStatus());
	public static final Simple POTION_TIMERS = reg(new Simple("potion_timers", "Potion Timers", "Lists your active effects and time left", Category.HUD, true));
	public static final Simple COMPASS = reg(new Simple("compass", "Compass", "Compass bar at the top of the screen", Category.HUD, false));
	public static final Clock CLOCK = reg(new Clock());
	public static final Simple TARGET_HUD = reg(new Simple("target_hud", "Target HUD", "Health and distance of the mob/player you look at", Category.HUD, true));
	public static final DurabilityAlert DURABILITY_ALERT = reg(new DurabilityAlert());
	public static final Simple SPEEDOMETER = reg(new Simple("speedometer", "Speedometer", "Your speed in blocks per second", Category.HUD, false));
	public static final Simple INVENTORY_VIEWER = reg(new Simple("inventory_viewer", "Inventory Viewer", "Shows your inventory on screen", Category.HUD, false));
	public static final Simple BIOME = reg(new Simple("biome_display", "Biome", "Shows the biome you're in", Category.HUD, false));
	public static final Simple LIGHT_LEVEL = reg(new Simple("light_level", "Light Level", "Light level where you stand (mobs spawn at 0)", Category.HUD, false));
	public static final Simple SPRINT_INDICATOR = reg(new Simple("sprint_indicator", "Sprint Indicator", "Shows when sprint / sneak are toggled on", Category.HUD, false));
	public static final Simple ITEM_COUNTER = reg(new Simple("item_counter", "Item Counter", "How many of the held item you have in total", Category.HUD, false));
	public static final Simple MOB_COUNTER = reg(new Simple("mob_counter", "Mob Counter", "Mobs within 32 blocks", Category.HUD, false));
	public static final Simple PACK_DISPLAY = reg(new Simple("pack_display", "Pack Display", "Shows your active resource packs", Category.HUD, false));

	// ---------------- UTILITY ----------------
	public static final AutoRespawn AUTO_RESPAWN = reg(new AutoRespawn());
	public static final DeathCoords DEATH_COORDS = reg(new DeathCoords());
	public static final LowHealthAlert LOW_HEALTH = reg(new LowHealthAlert());
	public static final WaypointsModule WAYPOINTS = reg(new WaypointsModule());
	public static final WaypointManager WAYPOINT_MANAGER = reg(new WaypointManager());
	public static final WaypointAction ADD_WAYPOINT = reg(new WaypointAction("add_waypoint", "Add Waypoint", "Saves a waypoint where you stand", true));
	public static final WaypointAction DELETE_WAYPOINT = reg(new WaypointAction("delete_waypoint", "Delete Waypoint", "Deletes the waypoint picked in Waypoints", false));
	public static final Panic PANIC = reg(new Panic());
	public static final Extras.AutoReconnect AUTO_RECONNECT = reg(new Extras.AutoReconnect());
	public static final AutoModules.AutoTool AUTO_TOOL = reg(new AutoModules.AutoTool());
	public static final AutoModules.AutoEat AUTO_EAT = reg(new AutoModules.AutoEat());
	public static final AutoModules.AutoFish AUTO_FISH = reg(new AutoModules.AutoFish());
	public static final AutoModules.MobAura MOB_AURA = reg(new AutoModules.MobAura());
	public static final AutoModules.EndermanLook ENDERMAN_LOOK = reg(new AutoModules.EndermanLook());
	public static final AutoModules.AutoCraft AUTO_CRAFT = reg(new AutoModules.AutoCraft());
	public static final AutoModules.AirPlace AIR_PLACE = reg(new AutoModules.AirPlace());
	public static final OreMiner ORE_MINER = reg(new OreMiner());
	public static final OreMiner.BlockMiner BLOCK_MINER = reg(new OreMiner.BlockMiner());
	public static final AdminTools.PlayerPanel PLAYER_PANEL = reg(new AdminTools.PlayerPanel());
	public static final AdminTools.GameRulesMenu GAME_RULES = reg(new AdminTools.GameRulesMenu());
	public static final MobAiControl MOB_AI_CONTROL = reg(new MobAiControl());
	public static final PlayerAi PLAYER_AI = reg(new PlayerAi());
	public static final AutoShulker AUTO_SHULKER = reg(new AutoShulker());
	public static final AutoTrade.Trader AUTO_TRADE = reg(new AutoTrade.Trader());
	public static final AutoTrade.BookFinder AUTO_BOOK_FINDER = reg(new AutoTrade.BookFinder());
	public static final AdminTools.MobSpawner MOB_SPAWNER = reg(new AdminTools.MobSpawner());
	public static final AdminTools.SpyglassTools SPYGLASS_TOOLS = reg(new AdminTools.SpyglassTools());
	public static final AdminTools.PasteArea PASTE_AREA = reg(new AdminTools.PasteArea());
	public static final AdminTools.BridgeBuilder BRIDGE_BUILDER = reg(new AdminTools.BridgeBuilder());
	public static final AdminTools.FastPlace FAST_PLACE = reg(new AdminTools.FastPlace());
	public static final AdminTools.AutoFarm AUTO_FARM = reg(new AdminTools.AutoFarm());
	public static final AdminTools.AutoTotem AUTO_TOTEM = reg(new AdminTools.AutoTotem());
	public static final AdminTools.Freecam FREECAM = reg(new AdminTools.Freecam());
	public static final MinimapModule MINIMAP = reg(new MinimapModule());
	public static final Simple SHULKER_PREVIEW = reg(new Simple("shulker_preview", "Shulker Preview", "Hover a shulker box to see what's inside", Category.UTILITY, true));
	public static final Simple CHEST_SORT = reg(new Simple("chest_sort", "Chest Sort", "Sort / Take All / Put All buttons next to chests, barrels and shulkers", Category.UTILITY, true));
	public static final Simple CHAT_TIMESTAMPS = reg(new Simple("chat_timestamps", "Chat Timestamps", "Adds the time in front of chat messages", Category.UTILITY, false));
	public static final Extras.ScreenshotHelper SCREENSHOT_COPY = reg(new Extras.ScreenshotHelper());
	public static final Simple DEATH_WAYPOINT = reg(new Simple("death_waypoint", "Death Waypoint", "Saves a waypoint where you die", Category.UTILITY, true));
	public static final Extras.CopyCoords COPY_COORDS = reg(new Extras.CopyCoords());

	// ---------------- SERVER (needs the mod on the server + operator) ----------------
	public static final FlightToggle FLY = reg(new FlightToggle());
	public static final ServerToggle GOD = reg(new ServerToggle("god_mode", "God Mode", "No damage (server-side)", "god")
			.op(cmds("effect give @s minecraft:resistance infinite 4 true", "effect give @s minecraft:fire_resistance infinite 0 true", "effect give @s minecraft:water_breathing infinite 0 true"),
					cmds("effect clear @s minecraft:resistance", "effect clear @s minecraft:fire_resistance", "effect clear @s minecraft:water_breathing")));
	public static final ServerToggle NIGHT_VISION = reg(new ServerToggle("night_vision", "Night Vision", "Real night vision effect (server-side)", "nightvision")
			.op(cmds("effect give @s minecraft:night_vision infinite 0 true"), cmds("effect clear @s minecraft:night_vision")));
	public static final Speed SPEED = reg(new Speed());
	public static final ServerToggle STEP = reg(new ServerToggle("step", "Step", "Walk up full blocks without jumping", "step")
			.op(cmds("attribute @s minecraft:step_height base set 1.0"), cmds("attribute @s minecraft:step_height base set 0.6")));
	public static final ServerToggle NO_FALL = reg(new ServerToggle("no_fall", "No Fall Damage", "Falling never hurts", "nofall")
			.op(cmds("attribute @s minecraft:safe_fall_distance base set 10000"), cmds("attribute @s minecraft:safe_fall_distance base set 3")));
	public static final ServerToggle WATER_WALK = reg(new ServerToggle("water_walk", "Water Walk", "Float on top of water (sneak to dive)", "waterwalk"));
	public static final ElytraFlight ELYTRA_FLIGHT = reg(new ElytraFlight());
	public static final BoatFlight BOAT_FLIGHT = reg(new BoatFlight());
	public static final ServerToggle INSTANT_MINE = reg(new ServerToggle("instant_mine", "Instant Mine", "Break blocks super fast", "instamine")
			.op(cmds("attribute @s minecraft:block_break_speed base set 50"), cmds("attribute @s minecraft:block_break_speed base set 1")));
	public static final MagnetToggle MAGNET = reg(new MagnetToggle());
	public static final AutoSmeltToggle AUTO_SMELT = reg(new AutoSmeltToggle());
	public static final ServerToggle VEIN_MINER = reg(new ServerToggle("vein_miner", "Vein Miner", "Mine one ore, the whole vein breaks", "veinminer").op(cmds(), cmds()));
	public static final ServerToggle TREE_FELLER = reg(new ServerToggle("tree_feller", "Tree Feller", "Chop one log, the whole tree falls", "treefeller").op(cmds(), cmds()));
	public static final ServerToggle INFINITE_FOOD = reg(new ServerToggle("infinite_food", "Infinite Food", "You never get hungry", "infinitefood")
			.op(cmds("effect give @s minecraft:saturation infinite 0 true"), cmds("effect clear @s minecraft:saturation")));
	public static final ServerToggle RESPAWN_HERE = reg(new ServerToggle("respawn_here", "Respawn Here", "Respawn where you died", "respawnhere"));
	public static final AutoArmorToggle AUTO_ARMOR = reg(new AutoArmorToggle());
	public static final ServerAction HEAL = reg(new ServerAction("heal", "Heal", "Restore full health", "slayer heal", Category.SERVER));
	public static final ServerAction FEED = reg(new ServerAction("feed", "Feed", "Fill hunger + saturation", "slayer feed", Category.SERVER));

	// ---------------- WORLD (needs operator / cheats on) ----------------
	public static final ServerToggle KEEP_INVENTORY = reg(new ServerToggle("keep_inventory", "Keep Inventory", "Keep your items when you die (whole world)", "keepinv", Category.WORLD)
			.op(cmds("gamerule keep_inventory true"), cmds("gamerule keep_inventory false")));
	public static final ServerToggle FREEZE_TIME = reg(new ServerToggle("freeze_time", "Freeze Time", "Stops the day/night cycle", "freezetime", Category.WORLD)
			.op(cmds("gamerule advance_time false"), cmds("gamerule advance_time true")));
	public static final Extras.InvertedRule NO_MOB_SPAWNING = reg(new Extras.InvertedRule("no_mob_spawning", "No Mob Spawning", "Stops mobs from spawning", "mobspawning",
			cmds("gamerule spawn_mobs false"), cmds("gamerule spawn_mobs true")));
	public static final Extras.InvertedRule NO_FIRE_SPREAD = reg(new Extras.InvertedRule("no_fire_spread", "No Fire Spread", "Fire won't spread", "firespread",
			cmds("gamerule fire_spread_radius_around_player 0"), cmds("gamerule fire_spread_radius_around_player 128")));
	public static final Extras.Difficulty DIFFICULTY = reg(new Extras.Difficulty());
	public static final TeleportHere TELEPORT_HERE = reg(new TeleportHere());
	public static final ServerAction DAY = reg(new ServerAction("day", "Day", "Set the time to day", "time set day", Category.WORLD));
	public static final ServerAction NIGHT = reg(new ServerAction("night", "Night", "Set the time to night", "time set night", Category.WORLD));
	public static final ServerAction CLEAR = reg(new ServerAction("clear_weather", "Clear Weather", "Stop rain and thunder", "weather clear", Category.WORLD));
	public static final ServerAction RAIN = reg(new ServerAction("rain", "Rain", "Start rain", "weather rain", Category.WORLD));

	// ---------------- BUILD (schematics) ----------------
	public static final SchematicPreview SCHEMATIC = reg(new SchematicPreview());
	public static final SchematicAction SET_ORIGIN = reg(new SchematicAction("set_origin", "Place Here", "Moves the preview to where you stand", 0));
	public static final SchematicAction ROTATE = reg(new SchematicAction("rotate", "Rotate 90\u00b0", "Turns the preview a quarter turn", 1));
	public static final SchematicAction AUTO_BUILD = reg(new SchematicAction("auto_build", "Auto Build", "Builds the schematic at the preview (needs op)", 2));
	public static final SchematicAction STOP_BUILD = reg(new SchematicAction("stop_build", "Stop Build", "Stops Auto Build, Excavator or Fill", 3));
	public static final SchematicAction RELOAD = reg(new SchematicAction("reload_schematics", "Reload Files", "Re-reads the schematics folder", 4));
	public static final SchematicAction LAYER_UP = reg(new SchematicAction("schematic_layer_up", "Layer Up", "Shows the next layer up (Layers setting)", 10));
	public static final SchematicAction LAYER_DOWN = reg(new SchematicAction("schematic_layer_down", "Layer Down", "Shows the next layer down (Layers setting)", 11));
	public static final SchematicAction MATERIALS = reg(new SchematicAction("schematic_materials", "Materials", "Lists the blocks you still need (and how many you have)", 12));
	public static final AreaTool POS1 = reg(new AreaTool("pos1", "Set Pos A", "Corner A = block you look at (or under you)", 0));
	public static final AreaTool POS2 = reg(new AreaTool("pos2", "Set Pos B", "Corner B = block you look at (or under you)", 1));
	public static final Excavator EXCAVATOR = reg(new Excavator());
	public static final AreaTool FILL = reg(new AreaTool("fill_area", "Fill Area", "Fills Pos 1 - Pos 2 with the block in your hand", 3));
	public static final AreaTool CLEAR_SELECTION = reg(new AreaTool("clear_selection", "Clear Selection", "Removes Pos 1 and Pos 2", 4));
	public static final Tunneller TUNNELLER = reg(new Tunneller());
	public static final Extras.BuildCommand COPY_AREA = reg(new Extras.BuildCommand("copy_area", "Copy Area", "Saves Pos 1 - Pos 2 as a schematic file", 0));
	public static final Extras.BuildCommand REPLACE = reg(new Extras.BuildCommand("replace_blocks", "Replace Blocks", "Off-hand block becomes main-hand block in the area", 1));
	public static final Extras.BuildCommand UNDO = reg(new Extras.BuildCommand("undo", "Undo", "Reverses the last Build / Fill / Replace / Clear", 2));
	public static final Extras.NudgePreview NUDGE = reg(new Extras.NudgePreview());

	static {
		// all the "Auto ..." toggles live together in the Auto category
		// (Auto Build stays with the schematic tools in Build, it's a button for the schematic)
		for (Module m : ALL) {
			String n = m.name.toLowerCase(java.util.Locale.ROOT);
			if ((n.startsWith("auto ") || n.startsWith("autofish")) && m != AUTO_BUILD) m.category = Category.AUTO;
		}
		// every mining tool together
		for (Module m : new Module[]{ORE_MINER, BLOCK_MINER, EXCAVATOR, TUNNELLER, VEIN_MINER, TREE_FELLER}) m.category = Category.MINERS;
	}

	private Modules() {
	}

	private static <T extends Module> T reg(T m) {
		ALL.add(m);
		return m;
	}

	/** The server says a job finished (sent by Reliable Client servers). */
	public static void onJobDone(String kind, int count) {
		switch (kind) {
			case "mine" -> {
				EXCAVATOR.finished();
				SlayerClient.toast("Excavator finished", count + " blocks mined", Toasts.Kind.ON);
			}
			case "build" -> SlayerClient.toast("Auto Build finished", count + " blocks placed", Toasts.Kind.ON);
			case "area" -> SlayerClient.toast("Done", count + " blocks changed", Toasts.Kind.ON);
			case "undo" -> SlayerClient.toast("Undo finished", count + " blocks restored", Toasts.Kind.ON);
			default -> {
			}
		}
	}

	public static List<Module> inCategory(Category c) {
		List<Module> out = new ArrayList<>();
		for (Module m : ALL) if (m.category == c) out.add(m);
		return out;
	}

	private static boolean wasDead;

	public static void tick(Minecraft mc) {
		// deaths: Death Coords (chat) and Death Waypoint each work on their own
		if (mc.player == null || mc.level == null) wasDead = false;
		else {
			boolean dead = mc.player.isDeadOrDying();
			if (dead && !wasDead) {
				if (DEATH_COORDS.isEnabled()) DEATH_COORDS.announce(mc);
				if (DEATH_WAYPOINT.isEnabled()) Waypoints.addDeath(mc);
			}
			wasDead = dead;
		}
		FREECAM.checkRestore(mc);
		for (Module m : ALL) {
			if (m.toggleKey != null) {
				while (m.toggleKey.consumeClick()) {
					m.toggle();
					if (!m.isAction() && !m.isLocked()) {
						SlayerClient.toast(m.name, m.isEnabled() ? "Enabled" : "Disabled", m.isEnabled() ? Toasts.Kind.ON : Toasts.Kind.OFF);
					}
				}
			}
			if (m.isEnabled()) m.onTick(mc);
		}
	}

	// =====================================================================

	public static class Simple extends Module {
		public Simple(String id, String name, String desc, Category cat, boolean defaultOn) {
			super(id, name, desc, cat);
			setEnabledSilently(defaultOn);
		}
	}

	public static class Fullbright extends Module {
		Fullbright() {
			super("fullbright", "Fullbright", "See clearly in caves and at night", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player != null && !mc.player.hasEffect(MobEffects.NIGHT_VISION)) {
				// client-only effect, the server never sees it
				mc.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
			}
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (mc.player != null) mc.player.removeEffect(MobEffects.NIGHT_VISION);
		}
	}

	public static class Zoom extends Module {
		public final SliderSetting fov = add(new SliderSetting("Zoom FOV", 30, 30, 70, 1));
		public final BoolSetting smooth = add(new BoolSetting("Smooth Camera", true));
		public final BoolSetting animate = add(new BoolSetting("Smooth Zoom", true));
		private boolean zooming;
		private int savedFov = -1;
		private boolean savedSmooth;
		private float current = -1;

		Zoom() {
			super("zoom", "Zoom", "Hold the Zoom key (default C) to zoom in", Category.VISUAL);
			setEnabledSilently(true);
		}

		public boolean isZooming() {
			return zooming;
		}

		/** Scroll Zoom: change the zoom while zooming. */
		public void scroll(double amount) {
			fov.value = Math.max(fov.min, Math.min(fov.max, fov.value - amount * 4));
		}

		@Override
		public void onTick(Minecraft mc) {
			boolean held = SlayerClient.zoomKey != null && SlayerClient.zoomKey.isDown() && mc.gui.screen() == null;
			if (held && !zooming) {
				zooming = true;
				if (savedFov < 0) savedFov = mc.options.fov().get();
				savedSmooth = mc.options.smoothCamera;
				if (smooth.value) mc.options.smoothCamera = true;
				if (current < 0) current = savedFov;
			} else if (!held && zooming) {
				zooming = false;
				mc.options.smoothCamera = savedSmooth;
			}
			if (savedFov < 0) return;
			float target = zooming ? fov.intValue() : savedFov;
			current = animate.value ? current + (target - current) * 0.45f : target;
			if (Math.abs(current - target) < 0.6f) current = target;
			mc.options.fov().set(Math.round(current));
			if (!zooming && current == savedFov) { // fully zoomed out again
				savedFov = -1;
				current = -1;
			}
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (savedFov >= 0) {
				mc.options.fov().set(savedFov);
				mc.options.smoothCamera = savedSmooth;
			}
			zooming = false;
			savedFov = -1;
			current = -1;
		}
	}

	public static class NoWeather extends Module {
		NoWeather() {
			super("no_weather", "No Weather", "Hides rain and thunder on your screen", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.level != null) {
				mc.level.setRainLevel(0f);
				mc.level.setThunderLevel(0f);
			}
		}
	}

	public static class AutoSprint extends Module {
		AutoSprint() {
			super("auto_sprint", "Auto Sprint", "Always sprint when walking forward", Category.MOVEMENT);
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null) return;
			if (mc.options.keyUp.isDown() && !p.isSprinting() && !p.isShiftKeyDown()
					&& !p.horizontalCollision && p.getFoodData().getFoodLevel() > 6) {
				p.setSprinting(true);
			}
		}
	}

	public static class ToggleSneak extends Module {
		ToggleSneak() {
			super("toggle_sneak", "Toggle Sneak", "Keeps you sneaking without holding shift", Category.MOVEMENT);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.gui.screen() == null) mc.options.keyShift.setDown(true);
		}

		@Override
		public void onDisable(Minecraft mc) {
			mc.options.keyShift.setDown(false);
		}
	}

	public static class InfoHud extends Module {
		public final BoolSetting fps = add(new BoolSetting("FPS", true));
		public final BoolSetting coords = add(new BoolSetting("Coords", true));
		public final BoolSetting nether = add(new BoolSetting("Nether Coords", false));
		public final BoolSetting direction = add(new BoolSetting("Direction", true));
		public final BoolSetting ping = add(new BoolSetting("Ping", true));
		public final BoolSetting cps = add(new BoolSetting("CPS", true));

		InfoHud() {
			super("info_hud", "Info HUD", "FPS, coords, ping, direction, CPS", Category.HUD);
			setEnabledSilently(true);
		}
	}

	public static class Keystrokes extends Module {
		public final BoolSetting mouse = add(new BoolSetting("Mouse Buttons", true));
		public final BoolSetting space = add(new BoolSetting("Space Bar", true));

		Keystrokes() {
			super("keystrokes", "Keystrokes", "Shows WASD + mouse presses", Category.HUD);
		}
	}

	public static class AutoRespawn extends Module {
		AutoRespawn() {
			super("auto_respawn", "Auto Respawn", "Skips the death screen", Category.UTILITY);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player != null && mc.gui.screen() instanceof DeathScreen) {
				mc.player.respawn();
				mc.gui.setScreen(null);
			}
		}
	}

	public static class DeathCoords extends Module {

		DeathCoords() {
			super("death_coords", "Death Coords", "Tells you where you died (only you see it)", Category.UTILITY);
			setEnabledSilently(true);
		}

		void announce(Minecraft mc) {
			String dim = mc.level.dimension().toString();
			int slash = dim.lastIndexOf(':');
			if (slash >= 0) dim = dim.substring(slash + 1).replace("]", "");
			SlayerClient.chat(String.format("You died at §dX %d  Y %d  Z %d §7(%s)",
					mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ(), dim));
		}
	}

	public static class LowHealthAlert extends Module {
		public final SliderSetting hearts = add(new SliderSetting("Hearts", 4, 1, 10, 1));

		LowHealthAlert() {
			super("low_health_alert", "Low Health Alert", "Flashing warning when your health is low", Category.UTILITY);
			setEnabledSilently(true);
		}
	}

	public static class NoRender extends Module {
		public final BoolSetting fire = add(new BoolSetting("Fire Overlay", true));
		public final BoolSetting pumpkin = add(new BoolSetting("Pumpkin Blur", true));
		public final BoolSetting nausea = add(new BoolSetting("Nausea Wobble", true));
		public final BoolSetting blindness = add(new BoolSetting("Blind / Darkness", false));

		NoRender() {
			super("no_render", "NoRender", "Hides fire, pumpkin blur and nausea on your screen", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null) return;
			if (nausea.value && mc.player.hasEffect(MobEffects.NAUSEA)) mc.player.removeEffect(MobEffects.NAUSEA);
			if (blindness.value) {
				if (mc.player.hasEffect(MobEffects.BLINDNESS)) mc.player.removeEffect(MobEffects.BLINDNESS);
				if (mc.player.hasEffect(MobEffects.DARKNESS)) mc.player.removeEffect(MobEffects.DARKNESS);
			}
		}

		public boolean hideFire() {
			return isEnabled() && fire.value;
		}

		public boolean hidePumpkin() {
			return isEnabled() && pumpkin.value;
		}
	}

	public static class Breadcrumbs extends Module {
		public final SliderSetting length = add(new SliderSetting("Trail Length", 150, 20, 400, 10));
		public final ModeSetting style = add(ModeSetting.of("Style", "Line", "Particles"));
		private final java.util.ArrayDeque<double[]> points = new java.util.ArrayDeque<>();
		private int tick;

		Breadcrumbs() {
			super("breadcrumbs", "Breadcrumbs", "Purple trail showing where you walked", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null || mc.level == null) {
				points.clear();
				return;
			}
			tick++;
			double x = mc.player.getX(), y = mc.player.getY() + 0.1, z = mc.player.getZ();
			double[] last = points.peekLast();
			if (last == null || Math.abs(last[0] - x) + Math.abs(last[1] - y) + Math.abs(last[2] - z) > 0.5) {
				if (last != null && Math.abs(last[0] - x) + Math.abs(last[2] - z) > 20) points.clear(); // teleported
				points.addLast(new double[]{x, y, z});
				while (points.size() > length.intValue()) points.pollFirst();
			}
			if (style.index() == 0) {
				double[] prev = null;
				int i = 0, n = points.size();
				for (double[] p : points) {
					if (prev != null) {
						float age = i / (float) n; // 0 = oldest, 1 = newest
						int col = Theme.alpha(Theme.lerp(Theme.PURPLE_DARK, Theme.PURPLE_LIGHT, age), (int) (60 + 195 * age));
						Gizmos.line(new net.minecraft.world.phys.Vec3(prev[0], prev[1], prev[2]),
								new net.minecraft.world.phys.Vec3(p[0], p[1], p[2]), col, 2.5f);
					}
					prev = p;
					i++;
				}
			} else {
				int i = 0;
				for (double[] p : points) {
					if ((i++ + tick) % 8 == 0) mc.level.addParticle(DUST, p[0], p[1], p[2], 0, 0, 0);
				}
			}
		}

		@Override
		public void onDisable(Minecraft mc) {
			points.clear();
		}

		private static final DustParticleOptions DUST = new DustParticleOptions(0xB040FF, 1.0f);
	}

	public static class Clock extends Module {
		public final BoolSetting realTime = add(new BoolSetting("Real Time", true));
		public final BoolSetting gameTime = add(new BoolSetting("Game Time", true));
		public final BoolSetting session = add(new BoolSetting("Session Timer", true));
		public long sessionStart = System.currentTimeMillis();

		Clock() {
			super("clock", "Clock", "Real time, Minecraft time and how long you've played", Category.HUD);
			setEnabledSilently(true);
		}
	}

	public static class DurabilityAlert extends Module {
		public final SliderSetting percent = add(new SliderSetting("Warn At %", 10, 1, 50, 1));

		DurabilityAlert() {
			super("durability_alert", "Durability Alert", "Warns before your tools or armor break", Category.HUD);
			setEnabledSilently(true);
		}
	}

	/** Elytra Flight: fly where you look; Up/Down arrow keys change speed while gliding. */
	public static class ElytraFlight extends ServerToggle {
		public final SliderSetting speed = add(new SliderSetting("Speed", 3, 1, 10, 1));
		private int lastSent = -1;
		private int stable;

		public final BoolSetting hover = add(new BoolSetting("Hover When No Keys", true));
		public final BoolSetting autoStart = add(new BoolSetting("Auto Start Gliding (hold Space while falling)", true));

		ElytraFlight() {
			super("elytra_flight", "Elytra Flight", "Fly with an elytra: W where you look, Space up, Shift down - Up/Down arrows: speed", "elytra");
			// op (e.g. your Aternos server): we steer the glide ourselves and turn the server's elytra speed check off
			this.opOn = new String[]{"gamerule elytra_movement_check false"};
			this.opOff = new String[]{"gamerule elytra_movement_check true"};
		}

		@Override
		public void onEnable(Minecraft mc) {
			super.onEnable(mc);
			lastSent = -1;
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null) return;
			int before = speed.intValue();
			// while Flight is flying you, the arrow keys belong to Flight's speed instead
			boolean flightUsesKeys = FLY.isEnabled() && mc.player.getAbilities().flying;
			while (!flightUsesKeys && SlayerClient.elytraFaster != null && SlayerClient.elytraFaster.consumeClick()) speed.value = Math.min(10, speed.value + 1);
			while (!flightUsesKeys && SlayerClient.elytraSlower != null && SlayerClient.elytraSlower.consumeClick()) speed.value = Math.max(1, speed.value - 1);
			if (speed.intValue() != before || (mc.player.isFallFlying() && mc.player.tickCount % 40 == 0)) {
				mc.gui.hud.setOverlayMessage(Component.literal("\u00a75\u2726 \u00a7fElytra speed: \u00a7d" + speed.intValue() + "\u00a77 / 10"), false);
			}
			if (opMode()) {
				steer(mc);
				return;
			}
			int now = speed.intValue();
			if (now != lastSent && ++stable > 3) {
				if (SlayerClient.sendCommand("slayer elytraspeed " + now)) lastSent = now;
				stable = 0;
			}
		}

		/** Op mode: full control while gliding. */
		private void steer(Minecraft mc) {
			var p = mc.player;
			var o = mc.options;
			boolean hasElytra = p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).has(net.minecraft.core.component.DataComponents.GLIDER);
			// start gliding by holding jump while falling (no double-tap needed)
			if (autoStart.value && hasElytra && !p.isFallFlying() && !p.onGround() && !p.isInWater() && p.getDeltaMovement().y < -0.1
					&& o.keyJump.isDown() && p.tryToStartFallFlying()) {
				p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p,
						net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
			}
			if (!p.isFallFlying()) return;
			double spd = speed.value * 0.22; // 1 = 4 blocks/s ... 10 = 44 blocks/s
			net.minecraft.world.phys.Vec3 look = p.getLookAngle();
			net.minecraft.world.phys.Vec3 flat = new net.minecraft.world.phys.Vec3(look.x, 0, look.z).normalize();
			net.minecraft.world.phys.Vec3 side = new net.minecraft.world.phys.Vec3(-flat.z, 0, flat.x);
			net.minecraft.world.phys.Vec3 v = net.minecraft.world.phys.Vec3.ZERO;
			if (o.keyUp.isDown()) v = v.add(look);
			if (o.keyDown.isDown()) v = v.subtract(look);
			if (o.keyRight.isDown()) v = v.add(side);
			if (o.keyLeft.isDown()) v = v.subtract(side);
			if (v.lengthSqr() > 0) v = v.normalize().scale(spd);
			double vy = v.y;
			if (o.keyJump.isDown()) vy = spd * 0.8;
			else if (o.keyShift.isDown()) vy = -spd * 0.8;
			else if (v.lengthSqr() == 0) vy = hover.value ? 0 : p.getDeltaMovement().y;
			if (v.lengthSqr() == 0 && !hover.value && !o.keyJump.isDown() && !o.keyShift.isDown()) return; // normal glide
			p.setDeltaMovement(v.x, vy, v.z);
		}
	}

	/** Fly a boat: steer with your view, Space climbs, Ctrl drops. Singleplayer / Reliable Client servers only. */
	public static class BoatFlight extends Module {
		public final SliderSetting speed = add(new SliderSetting("Speed", 1.0, 0.2, 3.0, 0.1));
		public final SliderSetting vertical = add(new SliderSetting("Up/Down Speed", 0.5, 0.1, 1.5, 0.1));
		public final BoolSetting hover = add(new BoolSetting("Hover (no falling)", true));

		BoatFlight() {
			super("boat_flight", "Boat Flight", "Fly in a boat - WASD/look to steer, Space up, Ctrl down", Category.MOVEMENT);
			this.serverSide = true;
			this.opOn = new String[0];
		}

		/** Velocity for the boat the player is steering, or null when Boat Flight shouldn't act. */
		public net.minecraft.world.phys.Vec3 flightVelocity(net.minecraft.world.entity.vehicle.boat.AbstractBoat boat) {
			Minecraft mc = Minecraft.getInstance();
			var p = mc.player;
			if (!isEnabled() || isLocked() || p == null || p.getVehicle() != boat || !boat.level().isClientSide()) return null;
			double yaw = Math.toRadians(p.getYRot());
			double fwd = 0, side = 0;
			if (mc.options.keyUp.isDown()) fwd += 1;
			if (mc.options.keyDown.isDown()) fwd -= 1;
			if (mc.options.keyLeft.isDown()) side += 1;
			if (mc.options.keyRight.isDown()) side -= 1;
			double sp = speed.value;
			double x = (-Math.sin(yaw) * fwd + Math.cos(yaw) * side) * sp;
			double z = (Math.cos(yaw) * fwd + Math.sin(yaw) * side) * sp;
			double y = hover.value ? 0 : boat.getDeltaMovement().y;
			if (mc.options.keyJump.isDown()) y = vertical.value;
			else if (mc.options.keySprint.isDown()) y = -vertical.value;
			return new net.minecraft.world.phys.Vec3(x, y, z);
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || isLocked() || !(p.getVehicle() instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat boat)) return;
			// boat faces where you look
			boat.setYRot(p.getYRot());
		}
	}

	/** Shows the chosen schematic as a see-through ghost build in the world. */
	public static class SchematicPreview extends Module {
		public final ModeSetting file = add(new ModeSetting("File", "", SchematicManager::files));
		public final ModeSetting show = add(ModeSetting.of("Show", "Missing + Wrong", "Everything", "Missing Only", "Wrong Only"));
		public final ModeSetting layers = add(ModeSetting.of("Layers", "All Layers", "Only Current Layer", "Up To Current Layer"));
		public final SliderSetting layer = add(new SliderSetting("Current Layer", 0, 0, 383, 1));
		public final ModeSetting only = add(new ModeSetting("Only Block", SchematicManager.ALL_BLOCKS, SchematicManager::materialNames));
		public final SliderSetting opacity = add(new SliderSetting("Transparency %", 65, 10, 95, 5));
		public final ModeSetting style = add(ModeSetting.of("Style", "Filled + Outline", "Filled", "Outline"));
		public final BoolSetting blockColors = add(new BoolSetting("Block Colors", true));
		public final BoolSetting throughWalls = add(new BoolSetting("See Through Walls", false));
		public final BoolSetting bounds = add(new BoolSetting("Show Outline Box", true));
		public final SliderSetting range = add(new SliderSetting("Preview Range", 32, 8, 160, 8));
		public final SliderSetting maxBlocks = add(new SliderSetting("Max Blocks Shown", 6000, 1000, 20000, 1000));
		public final SliderSetting buildSpeed = add(new SliderSetting("Build Speed", 200, 1, 2000, 10));

		SchematicPreview() {
			super("schematic", "Schematic", "Ghost preview of a .nbt / .schem / .litematic file from .minecraft/schematics", Category.BUILD);
		}

		@Override
		public void onEnable(Minecraft mc) {
			SchematicManager.refresh();
			if (file.value == null || file.value.isEmpty() || !SchematicManager.files().contains(file.value)) file.cycle(1);
			if (file.value.isEmpty()) {
				SlayerClient.chat("No schematics found. Put .nbt or .schem files in \u00a7d.minecraft/schematics\u00a7f then press Reload Files.");
			} else if (SchematicManager.origin == null && mc.player != null) {
				SchematicManager.origin = mc.player.blockPosition();
			}
		}

		@Override
		public void onTick(Minecraft mc) {
			SchematicManager.select(file.value);
			var v = SchematicManager.VIEW;
			v.show = switch (show.index()) {
				case 1 -> 0;
				case 2 -> 1;
				case 3 -> 2;
				default -> 3;
			};
			v.layers = layers.index();
			var s = SchematicManager.current();
			if (s != null && layer.value > s.sizeY - 1) layer.value = s.sizeY - 1;
			v.layer = layer.intValue();
			v.only = only.value;
			v.opacity = 1f - opacity.intValue() / 100f;
			v.style = style.index();
			v.blockColors = blockColors.value;
			v.throughWalls = throughWalls.value;
			v.bounds = bounds.value;
			v.range = range.intValue();
			v.maxBlocks = maxBlocks.intValue();
			SchematicManager.renderPreview(mc);
		}
	}

	public static class SchematicAction extends Module {
		private final int kind;

		SchematicAction(String id, String name, String desc, int kind) {
			super(id, name, desc, Category.BUILD);
			this.kind = kind;
			this.serverSide = kind == 2 || kind == 3;
			if (kind == 2 || kind == 3) this.opOn = new String[0];
			this.action = true;
			this.persistent = false;
		}

		@Override
		public void onEnable(Minecraft mc) {
			switch (kind) {
				case 0 -> {
					if (mc.player == null) return;
					SchematicManager.origin = mc.player.blockPosition();
					SlayerClient.chat("Schematic moved to \u00a7d" + SchematicManager.origin.toShortString());
				}
				case 1 -> {
					SchematicManager.rotation = (SchematicManager.rotation + 1) % 4;
					SlayerClient.chat("Schematic rotation: \u00a7d" + SchematicManager.rotation * 90 + "\u00b0");
				}
				case 2 -> {
					var s = SchematicManager.current();
					if (s == null || SchematicManager.origin == null) {
						SlayerClient.chat("Turn on Schematic and pick a file first.");
						return;
					}
					var o = SchematicManager.origin;
					if (opMode()) {
						// normal server where you're op: place every missing block with /setblock, bottom layer first
						var rot = dev.slayer.client.schematic.Schematic.rotation(SchematicManager.rotation);
						var entries = new java.util.ArrayList<>(s.blocks);
						entries.sort(java.util.Comparator.comparingInt((dev.slayer.client.schematic.Schematic.Entry e) -> e.pos().getY()));
						OpCommands.setRate(Math.max(1, SCHEMATIC.buildSpeed.intValue() / 20));
						dev.slayer.client.tools.Undo.begin("Auto Build");
						var place = new java.util.LinkedHashMap<net.minecraft.core.BlockPos, String>();
						for (var e : entries) {
							var pos = dev.slayer.client.schematic.Schematic.worldPos(o, e.pos(), rot);
							var want = e.state().rotate(rot);
							if (want.isAir() || mc.level.getBlockState(pos) == want) continue;
							dev.slayer.client.tools.Undo.remember(mc, pos);
							place.put(pos.immutable(), net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(want));
						}
						int n = place.size();
						int cmds = OpCommands.queueBlocks(place);
						if (n > 0) SlayerClient.chat("\u00a75Auto Build: \u00a7d" + n + "\u00a7f blocks in \u00a7d" + cmds + "\u00a7f commands");
						SlayerClient.toast("Auto Build", n == 0 ? "Already built!" : n + " blocks to place", n == 0 ? Toasts.Kind.INFO : Toasts.Kind.ON);
						return;
					}
					SlayerClient.sendCommand("slayer build \"" + s.name + "\" " + o.getX() + " " + o.getY() + " " + o.getZ() + " "
							+ SchematicManager.rotation + " " + SCHEMATIC.buildSpeed.intValue());
				}
				case 3 -> {
					if (opMode()) {
						SlayerClient.chat("Stopped (" + OpCommands.pending() + " command(s) cancelled)");
						OpCommands.clear();
					} else SlayerClient.sendCommand("slayer buildstop");
				}
				case 10, 11 -> {
					var s = SchematicManager.current();
					if (s == null) {
						SlayerClient.chat("Turn on Schematic and pick a file first.");
						return;
					}
					if (SCHEMATIC.layers.index() == 0) SCHEMATIC.layers.value = "Only Current Layer";
					int l = Math.max(0, Math.min(s.sizeY - 1, SCHEMATIC.layer.intValue() + (kind == 10 ? 1 : -1)));
					SCHEMATIC.layer.value = l;
					mc.gui.hud.setOverlayMessage(Component.literal("\u00a75\u25a3 \u00a7fSchematic layer \u00a7d" + (l + 1) + "\u00a77 / " + s.sizeY), false);
				}
				case 12 -> {
					if (SchematicManager.current() == null || SchematicManager.origin == null || mc.player == null) {
						SlayerClient.chat("Turn on Schematic and pick a file first.");
						return;
					}
					var need = SchematicManager.missing(mc);
					if (need.isEmpty()) {
						SlayerClient.chat("\u00a7aEverything is built!");
						return;
					}
					int total = 0;
					for (int n : need.values()) total += n;
					SlayerClient.chat("\u00a7dMaterials still needed\u00a7f (" + total + " blocks):");
					var inv = mc.player.getInventory();
					int shown = 0;
					for (var e : need.entrySet()) {
						int have = 0;
						for (int i = 0; i < 36; i++) {
							var st = inv.getItem(i);
							if (!st.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().equals(e.getKey())) have += st.getCount();
						}
						String col = have >= e.getValue() ? "\u00a7a" : have > 0 ? "\u00a7e" : "\u00a7c";
						String stacks = e.getValue() >= 64 ? "\u00a77 (" + (e.getValue() / 64) + " stacks + " + (e.getValue() % 64) + ")" : "";
						SlayerClient.chat(" " + col + e.getValue() + "x \u00a7f" + e.getKey().replace('_', ' ') + stacks + "\u00a77  - you have " + have);
						if (++shown >= 15) {
							SlayerClient.chat("\u00a77 ...and " + (need.size() - shown) + " more kinds");
							break;
						}
					}
				}
				case 4 -> {
					SchematicManager.refresh();
					SlayerClient.chat("Found \u00a7d" + SchematicManager.files().size() + "\u00a7f schematic(s)");
				}
				default -> {
				}
			}
		}
	}

	public static class AreaTool extends Module {
		private final int kind;
		public final SliderSetting speed;
		public final BoolSetting drops;

		AreaTool(String id, String name, String desc, int kind) {
			super(id, name, desc, Category.BUILD);
			this.kind = kind;
			this.action = true;
			this.persistent = false;
			this.serverSide = kind == 2 || kind == 3;
			if (serverSide) this.opOn = new String[0];
			this.speed = kind == 2 || kind == 3 ? add(new SliderSetting("Blocks / Tick", 40, 1, 1000, 1)) : null;
			this.drops = kind == 2 ? add(new BoolSetting("Drop Items", false)) : null;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null) return;
			switch (kind) {
				case 0 -> {
					Selection.pos1 = Selection.target(mc);
					SlayerClient.chat("A: \u00a7d" + Selection.pos1.toShortString() + sizeText());
				}
				case 1 -> {
					Selection.pos2 = Selection.target(mc);
					SlayerClient.chat("B: \u00a7d" + Selection.pos2.toShortString() + sizeText());
				}
				case 2, 3 -> {
					if (!Selection.complete()) {
						SlayerClient.chat("Set Pos A and Pos B first (Build panel).");
						return;
					}
					if (opMode()) {
						String block = "air";
						if (kind == 3) {
							var held = mc.player.getMainHandItem();
							if (!(held.getItem() instanceof net.minecraft.world.item.BlockItem)) {
								SlayerClient.chat("Hold the block you want to fill with.");
								return;
							}
							block = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
						}
						dev.slayer.client.tools.Undo.begin(kind == 2 ? "Clear Area" : "Fill Area");
						dev.slayer.client.tools.Undo.rememberBox(mc, Selection.pos1, Selection.pos2);
						int n = OpCommands.fill(Selection.pos1, Selection.pos2, block, kind == 2 && drops.value ? " destroy" : "");
						SlayerClient.toast(kind == 2 ? "Clearing area" : "Filling area", Selection.volume() + " blocks \u2022 " + n + " command(s)", Toasts.Kind.ON);
						return;
					}
					String cmd = kind == 2
							? "slayer excavate " + Selection.coords() + " " + speed.intValue() + " " + drops.value
							: "slayer fill " + Selection.coords() + " " + speed.intValue();
					SlayerClient.sendCommand(cmd);
				}
				case 4 -> {
					Selection.pos1 = null;
					Selection.pos2 = null;
					SlayerClient.chat("Selection cleared");
				}
				default -> {
				}
			}
		}

		private static String sizeText() {
			return Selection.complete() ? "\u00a7f  (" + Selection.volume() + " blocks selected)" : "";
		}
	}

	/**
	 * Excavator bot: set Pos 1 and Pos 2 (or left-click two corners after turning it on)
	 * and mining bots dig out the whole area. Turn it off to stop.
	 */
	public static class Excavator extends Module {
		public final SliderSetting bots = add(new SliderSetting("Bots", 2, 1, 5, 1));
		public final SliderSetting speed = add(new SliderSetting("Speed Boost", 1, 1, 20, 1));
		public final BoolSetting toInventory = add(new BoolSetting("Items To Inventory", true));
		public final BoolSetting useExisting = add(new BoolSetting("Use Set Pos 1/2", false));
		/** 0 = pick A, 1 = pick B, 2 = mining */
		private int step;
		private boolean opRunning;

		Excavator() {
			super("excavator", "Excavator", "Left-click block A, then block B - bots dig out the box", Category.BUILD);
			this.persistent = false;
			this.serverSide = true;
			this.opOn = new String[0];
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (useExisting.value && Selection.complete()) {
				start();
				return;
			}
			step = 0;
			Selection.pos1 = null;
			Selection.pos2 = null;
			SlayerClient.toast("Excavator", "Left-click block A", Toasts.Kind.INFO);
		}

		private void start() {
			step = 2;
			if (opMode()) {
				// no bots on a normal server: dig it out with /fill (blocks drop as items)
				dev.slayer.client.tools.Undo.begin("Excavator");
				dev.slayer.client.tools.Undo.rememberBox(Minecraft.getInstance(), Selection.pos1, Selection.pos2);
				int n = OpCommands.fill(Selection.pos1, Selection.pos2, "air", " destroy");
				SlayerClient.toast("Excavator started", Selection.volume() + " blocks \u2022 " + n + " command(s)", Toasts.Kind.ON);
				opRunning = true;
				return;
			}
			SlayerClient.toast("Excavator started", Selection.volume() + " blocks \u2022 " + bots.intValue() + " bot(s)", Toasts.Kind.ON);
			if (!SlayerClient.sendCommand("slayer mine " + Selection.coords() + " " + bots.intValue() + " " + speed.intValue() + " " + toInventory.value)) {
				setEnabled(false);
			}
		}

		@Override
		public void onTick(Minecraft mc) {
			if (opRunning && OpCommands.pending() == 0) {
				opRunning = false;
				SlayerClient.toast("Excavator finished", Selection.volume() + " blocks cleared", Toasts.Kind.ON);
				setEnabled(false);
				return;
			}
			if (mc.player == null || mc.level == null || step >= 2) return;
			BlockPos look = mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr
					&& bhr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? bhr.getBlockPos() : null;

			if (step == 0) {
				// cursor on the block you look at, labelled A
				if (look != null) {
					Gizmos.cuboid(look, GizmoStyle.strokeAndFill(0xFFFF66CC, 2.5f, 0x40FF66CC));
					label("A", look, 0xFFFF66CC);
				}
				overlay(mc, "\u00a75\u26cf \u00a7fExcavator: \u00a7dleft-click block A");
			} else {
				// live box from A to the block you look at
				label("A", Selection.pos1, 0xFFFF66CC);
				BlockPos b = look != null ? look : Selection.pos1;
				Selection.drawBox(Selection.pos1, b, 0xFFC77DFF, 0x22A020F0);
				Gizmos.cuboid(b, GizmoStyle.strokeAndFill(0xFF66CCFF, 2.5f, 0x4066CCFF));
				label("B", b, 0xFF66CCFF);
				int sx = Math.abs(Selection.pos1.getX() - b.getX()) + 1;
				int sy = Math.abs(Selection.pos1.getY() - b.getY()) + 1;
				int sz = Math.abs(Selection.pos1.getZ() - b.getZ()) + 1;
				overlay(mc, "\u00a75\u26cf \u00a7fExcavator: \u00a7dleft-click block B  \u00a77" + sx + "\u00d7" + sy + "\u00d7" + sz
						+ " = " + ((long) sx * sy * sz) + " blocks");
			}
		}

		private static void label(String text, BlockPos pos, int color) {
			Gizmos.billboardText(text, new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5),
					net.minecraft.gizmos.TextGizmo.Style.forColorAndCentered(color).withScale(1.2f)).setAlwaysOnTop();
		}

		private static void overlay(Minecraft mc, String text) {
			if (mc.player.tickCount % 5 == 0) mc.gui.hud.setOverlayMessage(Component.literal(text), false);
		}

		/** Called when you left-click a block. Returns true if Excavator used the click. */
		public boolean onBlockClicked(BlockPos pos) {
			if (!isEnabled() || step >= 2) return false;
			if (step == 0) {
				Selection.pos1 = pos;
				Selection.pos2 = null;
				step = 1;
				SlayerClient.toast("A set", pos.toShortString() + "  \u2022  now left-click block B", Toasts.Kind.INFO);
			} else {
				Selection.pos2 = pos;
				start();
			}
			return true;
		}

		/** Server finished digging: switch off without sending a stop command. */
		public void finished() {
			step = 0;
			setEnabledSilently(false);
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (opRunning) OpCommands.clear();
			else if (step == 2) SlayerClient.sendCommand("slayer buildstop");
			else SlayerClient.toast("Excavator", "Cancelled", Toasts.Kind.OFF);
			opRunning = false;
			step = 0;
		}
	}

	/** Tunneller: digs a tunnel in front of you as you walk (server-side). */
	public static class Tunneller extends Module {
		public final ModeSetting size = add(ModeSetting.of("Size", "1x2", "3x3", "5x5"));
		private int lastSize = -1;

		Tunneller() {
			super("tunneller", "Tunneller", "Digs a tunnel in front of you as you walk (singleplayer, Reliable Client servers, or op on any server)", Category.BUILD);
			this.persistent = false;
			this.serverSide = true;
			this.opOn = new String[0]; // op on a normal server: digs with commands
		}

		private int sizeNumber() {
			return size.index() + 1;
		}

		private boolean apply(Minecraft mc, int s) {
			var sp = mc.getSingleplayerServer();
			if (sp != null && mc.player != null) {
				// singleplayer: switch it on straight on your own world (works without cheats)
				java.util.UUID id = mc.player.getUUID();
				sp.execute(() -> dev.slayer.client.SlayerServer.setTunnel(id, s));
				return true;
			}
			if (opMode()) return true; // dug in onTick with commands
			return SlayerClient.sendCommand("slayer tunnel " + s);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (apply(mc, sizeNumber())) lastSize = sizeNumber();
			else setEnabledSilently(false);
		}

		private BlockPos lastDug;

		@Override
		public void onTick(Minecraft mc) {
			if (sizeNumber() != lastSize && apply(mc, sizeNumber())) lastSize = sizeNumber();
			// op on a normal server: break the blocks in front of you as you walk
			if (opMode() && mc.getSingleplayerServer() == null && mc.player != null && mc.level != null && mc.player.tickCount % 3 == 0) {
				var p = mc.player;
				net.minecraft.core.Direction facing = p.getDirection(), side = facing.getClockWise();
				BlockPos feet = p.blockPosition();
				if (feet.equals(lastDug) && p.getDeltaMovement().horizontalDistanceSqr() < 0.0001) return;
				lastDug = feet;
				int s = sizeNumber(), half = s - 1, height = s == 1 ? 2 : s * 2 - 1;
				for (int fwd = 1; fwd <= 2; fwd++)
					for (int sd = -half; sd <= half; sd++)
						for (int up = 0; up < height; up++) {
							BlockPos pos = feet.relative(facing, fwd).relative(side, sd).above(up);
							var st = mc.level.getBlockState(pos);
							if (st.isAir() || !st.getFluidState().isEmpty() || st.getDestroySpeed(mc.level, pos) < 0) continue;
							if (dev.slayer.client.tools.Interactables.is(mc.level, pos, st)) continue; // never chests, furnaces...
							OpCommands.send("setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " minecraft:air destroy");
						}
			}
		}

		@Override
		public void onDisable(Minecraft mc) {
			apply(mc, 0);
			lastSize = -1;
			lastDug = null;
		}
	}

	public static class WaypointsModule extends Module {
		public final ModeSetting selected = add(new ModeSetting("Selected", "", Waypoints::names));
		public final BoolSetting beams = add(new BoolSetting("Beams", true));
		public final BoolSetting otherDim = add(new BoolSetting("Show Nether/Overworld Waypoints", true));
		public final SliderSetting keepDeaths = add(new SliderSetting("Keep Death Waypoints", 3, 1, 20, 1));
		public final SliderSetting labelRange = add(new SliderSetting("Label Range (0 = any)", 0, 0, 5000, 100));

		WaypointsModule() {
			super("waypoints", "Waypoints", "Shows your saved waypoints in the world (Waypoint Manager to edit)", Category.UTILITY);
			setEnabledSilently(true);
		}

		@Override
		public void onTick(Minecraft mc) {
			Waypoints.beams = beams.value;
			Waypoints.otherDimension = otherDim.value;
			Waypoints.keepDeaths = keepDeaths.intValue();
			Waypoints.labelRange = labelRange.intValue() == 0 ? Integer.MAX_VALUE : labelRange.intValue();
			Waypoints.render(mc);
		}
	}

	/** Opens the Waypoint Manager screen. */
	public static class WaypointManager extends Module {
		WaypointManager() {
			super("waypoint_manager", "Waypoint Manager", "Add, rename, recolor, navigate to and delete waypoints", Category.UTILITY);
			this.action = true;
			this.persistent = false;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null) {
				SlayerClient.chat("Join a world first.");
				return;
			}
			mc.gui.setScreen(new dev.slayer.client.gui.WaypointScreen(mc.gui.screen()));
		}
	}

	public static class WaypointAction extends Module {
		private final boolean add;

		WaypointAction(String id, String name, String desc, boolean add) {
			super(id, name, desc, Category.UTILITY);
			this.add = add;
			this.action = true;
			this.persistent = false;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null) return;
			if (add) {
				var p = Waypoints.add(mc);
				WAYPOINTS.selected.value = p.name;
				SlayerClient.toast("Waypoint added", p.name + "  " + p.x + " " + p.y + " " + p.z, dev.slayer.client.hud.Toasts.Kind.ON);
			} else {
				String name = WAYPOINTS.selected.value;
				if (Waypoints.remove(mc, name)) {
					SlayerClient.chat("Deleted \u00a7d" + name);
					WAYPOINTS.selected.value = "";
					WAYPOINTS.selected.cycle(1);
				} else {
					SlayerClient.chat("Pick a waypoint in Waypoints > Selected first.");
				}
			}
		}
	}

	/** Panic: turns every module off at once (HUD stays). */
	public static class Panic extends Module {
		Panic() {
			super("panic", "Panic", "Turns every module off at once (HUD stays on)", Category.UTILITY);
			this.action = true;
			this.persistent = false;
		}

		@Override
		public void onEnable(Minecraft mc) {
			int n = 0;
			for (Module m : ALL) {
				if (m.isEnabled() && !m.isAction() && m.category != Category.HUD) {
					m.setEnabled(false);
					n++;
				}
			}
			SlayerClient.chat("Panic: turned off \u00a7d" + n + "\u00a7f module(s)");
		}
	}

	/** Toggles that run /slayer <cmd> true|false on the server. */
	public static class ServerToggle extends Module {
		protected final String cmd;

		ServerToggle(String id, String name, String desc, String cmd) {
			this(id, name, desc, cmd, Category.SERVER);
		}

		ServerToggle(String id, String name, String desc, String cmd, Category cat) {
			super(id, name, desc, cat);
			this.cmd = cmd;
			this.persistent = false;
			this.serverSide = true;
		}

		private int opTickEvery;
		private String opTickCmd;
		private int opTimer;

		/** A command repeated every few ticks in operator mode (e.g. Magnet). */
		ServerToggle opTick(int every, String command) {
			this.opTickEvery = every;
			this.opTickCmd = command;
			return this;
		}

		private int effectCheck;

		@Override
		public void onTick(Minecraft mc) {
			if (opTickCmd != null && opMode() && ++opTimer >= opTickEvery) {
				opTimer = 0;
				OpCommands.send(opTickCmd);
			}
			// effects are lost when you die or drink milk: give them back while the toggle is on
			if (opOn != null && mc.player != null && mc.player.isAlive() && ++effectCheck >= 40 && opMode()) {
				effectCheck = 0;
				for (String c : opOn) {
					if (!c.startsWith("effect give @s ")) continue;
					String id = c.split(" ")[3];
					if (!hasEffect(mc.player, id)) OpCommands.send(c);
				}
			}
		}

		static boolean hasEffect(net.minecraft.world.entity.LivingEntity p, String id) {
			for (var inst : p.getActiveEffects()) {
				String have = inst.getEffect().unwrapKey().map(k -> k.identifier().toString()).orElse("");
				if (have.equals(id)) return true;
			}
			return false;
		}

		/** Normal Minecraft commands to use on servers where you're an operator. */
		ServerToggle op(String[] on, String[] off) {
			this.opOn = on;
			this.opOff = off;
			return this;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (opMode()) {
				runAll(opOn);
				return;
			}
			if (!SlayerClient.sendCommand("slayer " + cmd + " true")) setEnabledSilently(false);
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (opMode()) {
				runAll(opOff);
				return;
			}
			SlayerClient.sendCommand("slayer " + cmd + " false");
		}
	}

	/** Flight: survival flight like creative (double-tap Space). */
	public static class FlightToggle extends ServerToggle {
		private boolean flyingHere;
		public final SliderSetting speed = add(new SliderSetting("Speed", 1.0, 0.5, 10.0, 0.5));
		public final BoolSetting arrowKeys = add(new BoolSetting("Up/Down Arrows Change Speed", true));
		public final BoolSetting stopInstantly = add(new BoolSetting("Stop Instantly (no drifting)", false));
		public final BoolSetting showSpeed = add(new BoolSetting("Show Speed While Flying", true));
		private boolean speedApplied;

		FlightToggle() {
			super("fly", "Flight", "Creative-style flight - double-tap Space to fly, Space up, Shift down, arrows = speed", "fly");
			// operator mode: no fall damage while flying (the flying itself is done by the game client)
			op(cmds("attribute @s minecraft:safe_fall_distance base set 10000"), cmds());
		}

		@Override
		public void onEnable(Minecraft mc) {
			super.onEnable(mc);
			flyingHere = opMode();
			if (flyingHere) setFly(mc, true);
		}

		@Override
		public void onTick(Minecraft mc) {
			super.onTick(mc);
			// the server can reset abilities (respawn, dimension change) - keep flight on
			if (flyingHere && mc.player != null && !mc.player.getAbilities().mayfly) setFly(mc, true);
			var p = mc.player;
			if (p == null) return;
			boolean flying = p.getAbilities().flying && !p.getAbilities().instabuild;
			if (flying && arrowKeys.value) {
				double before = speed.value;
				while (SlayerClient.elytraFaster.consumeClick()) speed.value = Math.min(10.0, speed.value + 0.5);
				while (SlayerClient.elytraSlower.consumeClick()) speed.value = Math.max(0.5, speed.value - 0.5);
				if (speed.value != before) showSpeed(mc);
			} else if (!ELYTRA_FLIGHT.isEnabled()) {
				// don't let presses pile up while not flying
				while (SlayerClient.elytraFaster.consumeClick()) { }
				while (SlayerClient.elytraSlower.consumeClick()) { }
			}
			if (flying) {
				// flying speed is handled by your own game, vanilla is 0.05
				p.getAbilities().setFlyingSpeed((float) (0.05 * speed.value));
				speedApplied = true;
				if (stopInstantly.value) {
					var o = mc.options;
					boolean moving = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();
					var v = p.getDeltaMovement();
					double vy = o.keyJump.isDown() || o.keyShift.isDown() ? v.y : 0;
					if (!moving) p.setDeltaMovement(0, vy, 0);
					else if (vy == 0) p.setDeltaMovement(v.x, 0, v.z);
				}
				if (showSpeed.value && p.tickCount % 40 == 0) showSpeed(mc);
			} else if (speedApplied) {
				p.getAbilities().setFlyingSpeed(0.05f);
				speedApplied = false;
			}
		}

		private void showSpeed(Minecraft mc) {
			mc.gui.hud.setOverlayMessage(Component.literal("\u00a75\u2726 \u00a7fFlight speed: \u00a7d" + speed.value + "x\u00a77  (\u2191/\u2193 to change)"), false);
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (mc.player != null && speedApplied) {
				mc.player.getAbilities().setFlyingSpeed(0.05f);
				speedApplied = false;
			}
			if (flyingHere) {
				setFly(mc, false);
				if (!NO_FALL.isEnabled()) SlayerClient.sendCommand("attribute @s minecraft:safe_fall_distance base set 3");
				flyingHere = false;
				return;
			}
			super.onDisable(mc);
		}

		private static void setFly(Minecraft mc, boolean on) {
			var p = mc.player;
			if (p == null || p.getAbilities().instabuild) return;
			p.getAbilities().mayfly = on;
			if (!on) p.getAbilities().flying = false;
			p.onUpdateAbilities();
		}
	}

	/** Auto Smelt. Operator mode: raw ores in your inventory are swapped for ingots with /clear + /give. */
	public static class AutoSmeltToggle extends ServerToggle {
		public final BoolSetting extras = add(new BoolSetting("Also Sand, Cobble, Logs (op mode)", false));
		private static final String[][] ORES = {
				{"raw_iron", "iron_ingot"}, {"raw_gold", "gold_ingot"}, {"raw_copper", "copper_ingot"},
				{"raw_iron_block", "iron_block"}, {"raw_gold_block", "gold_block"}, {"raw_copper_block", "copper_block"},
				{"ancient_debris", "netherite_scrap"}};
		private static final String[][] EXTRAS = {
				{"sand", "glass"}, {"red_sand", "glass"}, {"cobblestone", "stone"}, {"cobbled_deepslate", "deepslate"},
				{"oak_log", "charcoal"}, {"birch_log", "charcoal"}, {"spruce_log", "charcoal"}, {"jungle_log", "charcoal"},
				{"acacia_log", "charcoal"}, {"dark_oak_log", "charcoal"}, {"mangrove_log", "charcoal"}, {"cherry_log", "charcoal"}};
		private int timer;

		AutoSmeltToggle() {
			super("auto_smelt", "Auto Smelt", "Ores you mine drop as ingots (op mode: raw ores in your inventory turn into ingots)", "autosmelt");
			op(cmds(), cmds());
		}

		@Override
		public void onTick(Minecraft mc) {
			super.onTick(mc);
			if (!opMode() || mc.player == null || ++timer < 20) return;
			timer = 0;
			convert(mc, ORES);
			if (extras.value) convert(mc, EXTRAS);
		}

		private static void convert(Minecraft mc, String[][] table) {
			var inv = mc.player.getInventory();
			for (String[] pair : table) {
				int n = 0;
				for (int i = 0; i < 36; i++) {
					var st = inv.getItem(i);
					if (!st.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().equals(pair[0])) n += st.getCount();
				}
				if (n > 0) {
					OpCommands.send("clear @s minecraft:" + pair[0] + " " + n);
					OpCommands.send("give @s minecraft:" + pair[1] + " " + n);
				}
			}
		}
	}

	/** Auto Armor. Operator mode: your own game equips the best armor in your inventory (like shift-clicking it). */
	public static class AutoArmorToggle extends ServerToggle {
		public final BoolSetting keepElytra = add(new BoolSetting("Don't Replace Elytra", true));
		private int timer;
		private static final net.minecraft.world.entity.EquipmentSlot[] SLOTS = {
				net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
				net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET};

		AutoArmorToggle() {
			super("auto_armor", "Auto Armor", "Always wears the best armor in your inventory (checks every half second)", "autoarmor");
			op(cmds(), cmds());
			// runs in your own game, so it keeps working the whole time it's on
			this.persistent = true;
		}

		@Override
		public void onEnable(Minecraft mc) {
			timer = 10;
		}

		@Override
		public void onDisable(Minecraft mc) {
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (isLocked() || p == null || mc.gameMode == null || ++timer < 10) return;
			timer = 0;
			// only with no screen open, or your own inventory open
			if (mc.gui.screen() != null && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return;
			if (p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) return;
			var inv = p.getInventory();
			for (int s = 0; s < 4; s++) {
				var slot = SLOTS[s];
				var current = p.getItemBySlot(slot);
				if (slot == net.minecraft.world.entity.EquipmentSlot.CHEST && keepElytra.value && current.is(net.minecraft.world.item.Items.ELYTRA)) continue;
				if (hasCurse(current, "binding_curse")) continue; // can't take it off anyway
				double have = score(current);
				int best = -1;
				double bestScore = have;
				for (int i = 0; i < 36; i++) {
					var st = inv.getItem(i);
					var eq = st.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
					if (eq == null || eq.slot() != slot) continue;
					double sc = score(st);
					if (sc > bestScore) {
						bestScore = sc;
						best = i;
					}
				}
				if (best < 0) continue;
				int menuSlot = best < 9 ? 36 + best : best;
				int armorSlot = 5 + s;
				int id = p.inventoryMenu.containerId;
				var mode = mc.gameMode;
				if (current.isEmpty()) {
					mode.handleContainerInput(id, menuSlot, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
				} else {
					// swap: pick up the new piece, put it on (picks up the old one), put the old one where the new was
					mode.handleContainerInput(id, menuSlot, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, p);
					mode.handleContainerInput(id, armorSlot, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, p);
					mode.handleContainerInput(id, menuSlot, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, p);
				}
				return; // one piece at a time
			}
		}

		/** Armor quality: real armor points + toughness, then enchantments, minus wear. */
		private static double score(net.minecraft.world.item.ItemStack st) {
			if (st.isEmpty()) return 0;
			var eq = st.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
			var mods = st.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
			double armor = 0;
			if (eq != null && mods != null) {
				armor = mods.compute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, 0, eq.slot())
						+ 0.5 * mods.compute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS, 0, eq.slot());
			}
			// not real armour (carved pumpkin, mob heads...): never put it on
			if (armor <= 0) return 0;
			// enchantments count (higher level = more), curses count against it; a nearly broken piece counts less
			var ench = st.get(net.minecraft.core.component.DataComponents.ENCHANTMENTS);
			if (ench != null) {
				for (var h : ench.keySet()) {
					String id = h.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
					armor += id.contains("curse") ? -3.0 : 0.25 * ench.getLevel(h);
				}
			}
			if (st.isDamageableItem()) armor -= 1.5 * st.getDamageValue() / (double) Math.max(1, st.getMaxDamage());
			return Math.max(0.01, armor);
		}

		private static boolean hasCurse(net.minecraft.world.item.ItemStack st, String curse) {
			var ench = st.get(net.minecraft.core.component.DataComponents.ENCHANTMENTS);
			if (ench == null) return false;
			for (var h : ench.keySet()) if (h.unwrapKey().map(k -> k.identifier().getPath()).orElse("").equals(curse)) return true;
			return false;
		}
	}

	/** Magnet: pulls dropped items (and XP) to you, with radius, speed, filters and more. */
	public static class MagnetToggle extends ServerToggle {
		public final SliderSetting radius = add(new SliderSetting("Radius", 12, 2, 64, 1));
		public final SliderSetting every = add(new SliderSetting("Pull Every (ticks)", 4, 1, 40, 1));
		public final ModeSetting mode = add(ModeSetting.of("Mode", "Teleport To Me", "Smooth Pull"));
		public final SliderSetting pullSpeed = add(new SliderSetting("Smooth Pull Speed", 0.8, 0.2, 3.0, 0.1));
		public final ModeSetting filter = add(ModeSetting.of("Items", "All Items", "Only Valuables", "Only What I Already Have", "Not Junk"));
		public final BoolSetting xp = add(new BoolSetting("Pull XP Orbs", true));
		public final BoolSetting arrows = add(new BoolSetting("Pull Arrows & Tridents", false));
		public final BoolSetting ignoreMine = add(new BoolSetting("Ignore Items I Dropped", true));
		public final BoolSetting onlySneaking = add(new BoolSetting("Only While Sneaking", false));
		public final BoolSetting pauseFull = add(new BoolSetting("Pause When Inventory Is Full", true));
		public final SliderSetting maxPerPull = add(new SliderSetting("Max Items Per Pull", 25, 5, 100, 5));

		private int timer;
		private final java.util.Set<java.util.UUID> mine = new java.util.HashSet<>();
		private int dropWatch;
		private boolean clientMode;

		private static final java.util.Set<String> VALUABLE = java.util.Set.of("diamond", "emerald", "netherite_ingot", "netherite_scrap",
				"ancient_debris", "gold_ingot", "iron_ingot", "raw_gold", "raw_iron", "raw_copper", "copper_ingot", "lapis_lazuli", "redstone",
				"coal", "quartz", "amethyst_shard", "totem_of_undying", "enchanted_golden_apple", "golden_apple", "experience_bottle",
				"diamond_block", "emerald_block", "gold_block", "iron_block", "netherite_block", "shulker_shell", "nether_star", "elytra",
				"enchanted_book", "trident", "heart_of_the_sea", "echo_shard", "ender_pearl", "blaze_rod");
		private static final java.util.Set<String> JUNK = java.util.Set.of("rotten_flesh", "poisonous_potato", "spider_eye", "bone",
				"string", "arrow", "dirt", "cobblestone", "cobbled_deepslate", "netherrack", "gravel", "andesite", "diorite", "granite",
				"tuff", "wheat_seeds", "stick", "kelp", "seagrass", "dead_bush");

		MagnetToggle() {
			super("magnet", "Magnet", "Pulls nearby dropped items to you (radius, speed, filters in settings)", "magnet");
			op(cmds(), cmds());
		}

		@Override
		public void onEnable(Minecraft mc) {
			mine.clear();
			// with op / cheats everything runs from your game; otherwise the Reliable Client server's own magnet
			clientMode = SlayerClient.isOperator();
			if (!clientMode) super.onEnable(mc);
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (!clientMode) super.onDisable(mc);
		}

		private boolean wanted(Minecraft mc, net.minecraft.world.entity.item.ItemEntity ie) {
			var st = ie.getItem();
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
			return switch (filter.index()) {
				case 1 -> VALUABLE.contains(id) || st.isEnchanted();
				case 2 -> {
					var inv = mc.player.getInventory();
					boolean has = false;
					for (int i = 0; i < 36 && !has; i++) has = inv.getItem(i).is(st.getItem());
					yield has;
				}
				case 3 -> !JUNK.contains(id);
				default -> true;
			};
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (!clientMode || p == null || mc.level == null || isLocked()) return;
			// remember items you just threw so they don't fly straight back
			if (mc.options.keyDrop.isDown()) dropWatch = 10;
			if (dropWatch > 0) {
				dropWatch--;
				for (var e : mc.level.entitiesForRendering()) {
					if (e instanceof net.minecraft.world.entity.item.ItemEntity && e.tickCount < 12 && e.distanceTo(p) < 3) mine.add(e.getUUID());
				}
			}
			if (++timer < every.intValue()) return;
			timer = 0;
			if (onlySneaking.value && !p.isShiftKeyDown()) return;
			if (pauseFull.value && p.getInventory().getFreeSlot() < 0) return;
			double r2 = radius.value * radius.value;
			String name = p.getName().getString();
			int sent = 0;
			for (var e : mc.level.entitiesForRendering()) {
				if (sent >= maxPerPull.intValue()) break;
				if (!e.isAlive() || e.distanceToSqr(p) > r2 || e.distanceToSqr(p) < 1.5) continue;
				boolean pull;
				if (e instanceof net.minecraft.world.entity.item.ItemEntity ie) {
					pull = !(ignoreMine.value && mine.contains(e.getUUID())) && wanted(mc, ie);
				} else if (e instanceof net.minecraft.world.entity.ExperienceOrb) {
					pull = xp.value;
				} else if (e instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow a) {
					// only arrows stuck in the ground that you're allowed to pick up (not ones flying at you)
					pull = arrows.value && a.pickup == net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.ALLOWED
							&& a.getDeltaMovement().lengthSqr() < 0.01;
				} else continue;
				if (!pull) continue;
				String id = e.getStringUUID();
				if (mode.index() == 1 && !(e instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow)) {
					// throw it toward you in a little arc (smooth, the game moves it; arrows stuck in the ground can't fly, they teleport)
					double dx = p.getX() - e.getX(), dz = p.getZ() - e.getZ(), dy = p.getY() - e.getY();
					double d = Math.sqrt(dx * dx + dz * dz);
					double h = Math.min(d / 14.0, 0.2 + 0.25 * pullSpeed.value);
					double vy = 0.3 + Math.max(0, Math.min(0.5, dy * 0.08));
					OpCommands.send(String.format(java.util.Locale.ROOT, "data merge entity %s {Motion:[%.3fd,%.3fd,%.3fd]}",
							id, d < 0.01 ? 0 : dx / d * h, vy, d < 0.01 ? 0 : dz / d * h));
				} else {
					OpCommands.send("tp " + id + " @s");
				}
				sent++;
			}
			if (mine.size() > 300) mine.clear();
		}
	}

	/** Lunar-style minimap settings (drawing is in hud/Minimap). */
	public static class MinimapModule extends Module {
		static final java.util.List<String> COLORS = java.util.List.of("White", "Black", "Gray", "Blue", "Light Blue", "Purple", "Pink", "Red", "Green", "Gold");

		public int colorOf(String name) {
			return switch (name == null ? "" : name) {
				case "Black" -> 0xFF000000;
				case "Gray" -> 0xFF8A8A8A;
				case "Blue" -> 0xFF0000FF;
				case "Light Blue" -> 0xFF55AAFF;
				case "Purple" -> Theme.PURPLE;
				case "Pink" -> 0xFFFF6EC7;
				case "Red" -> 0xFFE03A3A;
				case "Green" -> 0xFF30C060;
				case "Gold" -> 0xFFFFC14D;
				default -> 0xFFFFFFFF;
			};
		}

		private static ModeSetting colorSetting(String name, String def) {
			return new ModeSetting(name, def, () -> COLORS);
		}

		// ---- size (Lunar: Scale 0.25-5, Map Width / Height 1-16 chunks, Map Zoom 1-2)
		public final ModeSetting shape = add(ModeSetting.of("Shape", "Circle", "Square"));
		public final SliderSetting scale = add(new SliderSetting("Scale", 1.0, 0.25, 5.0, 0.05));
		public final SliderSetting mapWidth = add(new SliderSetting("Map Width (chunks)", 8, 1, 16, 1));
		public final SliderSetting mapHeight = add(new SliderSetting("Map Height (chunks)", 8, 1, 16, 1));
		public final SliderSetting mapZoom = add(new SliderSetting("Map Zoom", 1.0, 0.25, 4.0, 0.25));
		public final BoolSetting rotate = add(new BoolSetting("Rotate With Player", true));
		public final BoolSetting caveMode = add(new BoolSetting("Cave Mode Underground", true));
		public final BoolSetting chunkGrid = add(new BoolSetting("Chunk Grid", false));
		public final BoolSetting nightShade = add(new BoolSetting("Darker At Night", true));
		public final SliderSetting opacity = add(new SliderSetting("Map Opacity %", 100, 30, 100, 5));
		// ---- border (Lunar: on, #9F000000, 1)
		public final BoolSetting border = add(new BoolSetting("Border", true));
		public final ModeSetting borderColor = add(colorSetting("Border Color", "Black"));
		public final SliderSetting borderOpacity = add(new SliderSetting("Border Opacity %", 62, 0, 100, 1));
		public final SliderSetting borderThickness = add(new SliderSetting("Border Thickness", 1, 1, 5, 1));
		// ---- compass (Lunar: on, white, shadow)
		public final BoolSetting compass = add(new BoolSetting("Compass", true));
		public final ModeSetting compassColor = add(colorSetting("Compass Color", "White"));
		public final BoolSetting compassShadow = add(new BoolSetting("Compass Shadow", true));
		public final BoolSetting allLetters = add(new BoolSetting("Show E / S / W Too", true));
		public final BoolSetting redNorth = add(new BoolSetting("Red N", true));
		// ---- player marker (Lunar: blue, size 5)
		public final ModeSetting marker = add(ModeSetting.of("Me On The Map", "Arrow", "My Face"));
		public final ModeSetting markerColor = add(colorSetting("Player Marker Color", "Blue"));
		public final SliderSetting markerSize = add(new SliderSetting("Player Marker Size", 5, 1, 10, 0.5));
		// ---- entity markers (Lunar: opacity 1, size 1, shadow)
		public final BoolSetting mobs = add(new BoolSetting("Show Mobs", true));
		public final BoolSetting hostile = add(new BoolSetting("Hostile Mobs", true));
		public final BoolSetting animals = add(new BoolSetting("Animals", true));
		public final BoolSetting players = add(new BoolSetting("Show Players", true));
		public final SliderSetting entityOpacity = add(new SliderSetting("Entity Marker Opacity %", 100, 0, 100, 5));
		public final SliderSetting entitySize = add(new SliderSetting("Entity Marker Size", 1, 1, 10, 0.5));
		public final BoolSetting entityShadow = add(new BoolSetting("Entity Marker Shadow", true));
		// ---- waypoints
		public final BoolSetting waypoints = add(new BoolSetting("Show Waypoints", true));
		public final BoolSetting waypointNames = add(new BoolSetting("Waypoint Names", true));
		public final BoolSetting distantWaypoints = add(new BoolSetting("Show Distant Waypoints", true));
		// ---- text (Lunar: coordinates on, biome, preset biome colours, clock, AM/PM, military, fit text)
		public final BoolSetting coords = add(new BoolSetting("Show Coordinates", true));
		public final BoolSetting precise = add(new BoolSetting("Exact Coordinates (2 decimals)", true));
		public final BoolSetting biome = add(new BoolSetting("Show Biome", true));
		public final BoolSetting presetBiomeColor = add(new BoolSetting("Preset Biome Colors", true));
		public final BoolSetting time = add(new BoolSetting("Show Clock", true));
		public final BoolSetting amPm = add(new BoolSetting("Show AM / PM", true));
		public final BoolSetting military = add(new BoolSetting("Military Time (24h)", false));
		public final BoolSetting fitText = add(new BoolSetting("Fit Text To Width", true));
		// ---- Lunar's "Minimap Save As Picture File": click to save everything you've explored as a PNG
		public final BoolSetting savePicture = add(new BoolSetting("Save Map As Picture (click)", false));

		MinimapModule() {
			super("minimap", "Minimap", "Lunar-style minimap - every Lunar minimap option: size, zoom (= / -), border, compass, markers, clock, biome, save as picture", Category.HUD);
			setEnabledSilently(false);
		}

		/** Map size on screen: 13 px per chunk at scale 1 (8 chunks = 104 px). */
		public int widthPx() {
			return Math.max(16, (int) Math.round(13 * mapWidth.value * scale.value));
		}

		public int heightPx() {
			return Math.max(16, (int) Math.round(13 * mapHeight.value * scale.value));
		}

		@Override
		public void onTick(Minecraft mc) {
			double before = mapZoom.value;
			while (SlayerClient.minimapZoomIn.consumeClick()) mapZoom.value = Math.min(4.0, mapZoom.value + 0.25);
			while (SlayerClient.minimapZoomOut.consumeClick()) mapZoom.value = Math.max(0.25, mapZoom.value - 0.25);
			if (mapZoom.value != before) mc.gui.hud.setOverlayMessage(Component.literal("\u00a75\u25ce \u00a7fMinimap zoom: \u00a7d"
					+ mapZoom.value + "x \u00a77(" + Math.round(mapWidth.value * 16 / mapZoom.value) + " blocks across)"), false);
		}
	}

	private static String[] cmds(String... c) {
		return c;
	}

	/** Faster Hoppers (singleplayer + Reliable Client servers: needs Reliable Client on the server side). */
	public static class HopperSpeed extends Module {
		public final ModeSetting speed = add(ModeSetting.of("Speed", "4x", "2x", "8x (every tick)"));
		private int lastSent = -1;

		public final SliderSetting opRadius = add(new SliderSetting("Op Mode: Radius", 32, 8, 64, 4));
		public final SliderSetting opMax = add(new SliderSetting("Op Mode: Max Hoppers", 48, 8, 128, 8));
		private final java.util.List<BlockPos> hoppers = new java.util.ArrayList<>();
		private int opTick;

		HopperSpeed() {
			super("faster_hoppers", "Faster Hoppers", "Hoppers move items 2x, 4x or 8x faster - singleplayer & Reliable Client servers: every hopper; op on a normal server: the hoppers near you", Category.WORLD);
			this.persistent = false;
			this.serverSide = true;
			this.opOn = new String[0]; // op on a normal server: speeds up the hoppers near you with commands
		}

		private int mult() {
			return switch (speed.index()) {
				case 1 -> 2;
				case 2 -> 8;
				default -> 4;
			};
		}

		/** Singleplayer: set it straight on your own world (works without cheats). Otherwise the Reliable Client server command. */
		private boolean apply(Minecraft mc, int m) {
			if (mc.getSingleplayerServer() != null) {
				dev.slayer.client.ServerFeatures.hopperSpeed = m;
				return true;
			}
			if (opMode()) return true; // done in onTick
			return SlayerClient.sendCommand("slayer hoppers " + m);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (apply(mc, mult())) {
				lastSent = mult();
				SlayerClient.toast("Faster Hoppers", "Hoppers are " + mult() + "x faster", dev.slayer.client.hud.Toasts.Kind.ON);
			} else setEnabledSilently(false);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mult() != lastSent && apply(mc, mult())) lastSent = mult();
			if (!opMode() || mc.getSingleplayerServer() != null || mc.player == null || mc.level == null) return;
			// op on a normal server: a hopper waits 8 ticks after each item - we keep resetting that wait
			// on the hoppers near you (vanilla /data command), so they move items 2x / 4x / 8x as often
			opTick++;
			if (opTick % 40 == 1) findHoppers(mc);
			int period = Math.max(1, 8 / mult());
			for (int i = 0; i < hoppers.size(); i++) {
				if ((opTick + i) % period != 0) continue;
				BlockPos h = hoppers.get(i);
				OpCommands.send("data merge block " + h.getX() + " " + h.getY() + " " + h.getZ() + " {TransferCooldown:0}");
			}
			if (opTick % 60 == 0) mc.gui.hud.setOverlayMessage(Component.literal("\u00a75\u23ec \u00a7fFaster Hoppers: \u00a7d" + hoppers.size()
					+ "\u00a7f hoppers near you at \u00a7d" + mult() + "x"), false);
		}

		private void findHoppers(Minecraft mc) {
			hoppers.clear();
			BlockPos c = mc.player.blockPosition();
			int r = opRadius.intValue();
			java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> isHopper = st -> st.is(net.minecraft.world.level.block.Blocks.HOPPER);
			for (int cx = (c.getX() - r) >> 4; cx <= (c.getX() + r) >> 4; cx++)
				for (int cz = (c.getZ() - r) >> 4; cz <= (c.getZ() + r) >> 4; cz++) {
					if (!mc.level.hasChunk(cx, cz)) continue;
					var secs = mc.level.getChunk(cx, cz).getSections();
					for (int si = 0; si < secs.length; si++) {
						var sec = secs[si];
						if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(isHopper)) continue;
						int sy = mc.level.getSectionYFromSectionIndex(si) << 4;
						for (int y = 0; y < 16; y++)
							for (int z = 0; z < 16; z++)
								for (int x = 0; x < 16; x++) {
									if (!isHopper.test(sec.getBlockState(x, y, z))) continue;
									BlockPos b = new BlockPos((cx << 4) + x, sy + y, (cz << 4) + z);
									if (b.distSqr(c) <= (double) r * r) hoppers.add(b);
								}
					}
				}
			hoppers.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(c)));
			if (hoppers.size() > opMax.intValue()) hoppers.subList(opMax.intValue(), hoppers.size()).clear();
		}

		@Override
		public void onDisable(Minecraft mc) {
			apply(mc, 1);
			lastSent = -1;
		}
	}

	public static class Speed extends Module {
		public final SliderSetting level = add(new SliderSetting("Level", 3, 1, 10, 1));
		private int lastSent = -1;
		private int stableTicks;
		private int pending = -1;

		Speed() {
			super("speed", "Speed", "Faster walking + flying (server-side)", Category.SERVER);
			this.persistent = false;
			this.serverSide = true;
			this.opOn = new String[0];
		}

		private boolean send(int lvl) {
			if (opMode()) return SlayerClient.sendCommand("effect give @s minecraft:speed infinite " + (lvl - 1) + " true");
			return SlayerClient.sendCommand("slayer speed " + lvl);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (send(level.intValue())) lastSent = level.intValue();
			else setEnabledSilently(false);
		}

		private int effectCheck;

		@Override
		public void onTick(Minecraft mc) {
			// speed is lost when you die or drink milk: give it back
			if (opMode() && mc.player != null && mc.player.isAlive() && ++effectCheck >= 40) {
				effectCheck = 0;
				if (!ServerToggle.hasEffect(mc.player, "minecraft:speed")) send(level.intValue());
			}
			// wait until the slider stops moving before sending, so we don't spam commands
			int now = level.intValue();
			if (now != pending) {
				pending = now;
				stableTicks = 0;
			} else if (now != lastSent && ++stableTicks > 8) {
				if (send(now)) lastSent = now;
			}
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (opMode()) SlayerClient.sendCommand("effect clear @s minecraft:speed");
			else SlayerClient.sendCommand("slayer speed 1");
			lastSent = -1;
		}
	}

	public static class ServerAction extends Module {
		private final String command;

		ServerAction(String id, String name, String desc, String command, Category cat) {
			super(id, name, desc, cat);
			this.command = command;
			this.action = true;
			this.persistent = false;
			this.serverSide = true;
			if (command.equals("slayer heal")) this.opOn = new String[]{"effect give @s minecraft:instant_health 1 10 true"};
			else if (command.equals("slayer feed")) this.opOn = new String[]{"effect give @s minecraft:saturation 1 20 true"};
			else if (!command.startsWith("slayer")) this.opOn = new String[]{command};
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (opMode()) runAll(opOn);
			else SlayerClient.sendCommand(command);
		}
	}
}
