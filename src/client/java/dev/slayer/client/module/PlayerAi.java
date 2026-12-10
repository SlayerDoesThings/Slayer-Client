package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Player AI - a Baritone-style walking bot. It finds a path with A* through the blocks your client knows
 * (walking, jumping up, dropping down, swimming, and digging through blocks if allowed) and walks it for you.
 * Goes to: a player by name (and keeps following), a biome you pick, or a portal you pick.
 * Far-away biomes and structures are found with /locate (singleplayer, or op) - the same answers the
 * Chunkbase seed map gives for your seed, but straight from your own world.
 */
public class PlayerAi extends Module {
	// ------------------------------------------------------------------ settings

	static final String[] BIOMES = {
			"plains", "sunflower_plains", "snowy_plains", "ice_spikes", "desert", "swamp", "mangrove_swamp",
			"forest", "flower_forest", "birch_forest", "old_growth_birch_forest", "dark_forest", "pale_garden",
			"taiga", "snowy_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga",
			"savanna", "savanna_plateau", "windswept_savanna", "windswept_hills", "windswept_gravelly_hills", "windswept_forest",
			"jungle", "sparse_jungle", "bamboo_jungle", "badlands", "eroded_badlands", "wooded_badlands",
			"meadow", "cherry_grove", "grove", "snowy_slopes", "frozen_peaks", "jagged_peaks", "stony_peaks",
			"river", "frozen_river", "beach", "snowy_beach", "stony_shore", "mushroom_fields",
			"ocean", "deep_ocean", "warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "cold_ocean", "deep_cold_ocean",
			"frozen_ocean", "deep_frozen_ocean", "dripstone_caves", "lush_caves", "deep_dark",
			"nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas",
			"the_end", "end_highlands", "end_midlands", "small_end_islands", "end_barrens"};
	static final java.util.Set<String> CAVE_BIOMES = java.util.Set.of("dripstone_caves", "lush_caves", "deep_dark");

	static final String NETHER_PORTAL = "Nether Portal (nearest)", RUINED_PORTAL = "Ruined Portal", END_PORTAL = "End Portal (Stronghold)";

	static String pretty(String id) {
		StringBuilder b = new StringBuilder();
		for (String w : id.split("_")) b.append(b.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		return b.toString();
	}

	static List<String> biomeNames() {
		List<String> l = new ArrayList<>();
		for (String b : BIOMES) l.add(pretty(b));
		return l;
	}

	static List<String> playerNames() {
		Minecraft mc = Minecraft.getInstance();
		List<String> l = new ArrayList<>();
		if (mc.getConnection() != null) {
			for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
				String n = info.getProfile().name();
				if (mc.player == null || !n.equals(mc.player.getGameProfile().name())) l.add(n);
			}
		}
		l.sort(String.CASE_INSENSITIVE_ORDER);
		if (l.isEmpty()) l.add("(nobody online)");
		return l;
	}

	public final ModeSetting mode = add(ModeSetting.of("Go To", "Player", "Biome", "Portal"));
	public final ModeSetting player = add(new ModeSetting("Player", "", PlayerAi::playerNames));
	public final ModeSetting biome = add(new ModeSetting("Biome", "Cherry Grove", PlayerAi::biomeNames));
	public final ModeSetting portal = add(ModeSetting.of("Portal", NETHER_PORTAL, RUINED_PORTAL, END_PORTAL));
	public final BoolSetting dig = add(new BoolSetting("Dig Through Blocks", true));
	public final BoolSetting sprint = add(new BoolSetting("Sprint", true));
	public final BoolSetting keepFollowing = add(new BoolSetting("Keep Following The Player", true));
	public final BoolSetting showPath = add(new BoolSetting("Show Path", true));
	public final SliderSetting searchSpeed = add(new SliderSetting("Search Speed (nodes / tick)", 3000, 500, 10000, 500));

	public PlayerAi() {
		super("player_ai", "Player AI", "Walks like a bot (pathfinding, like Baritone) to a player, a biome or a portal", Category.MOVEMENT);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	// ------------------------------------------------------------------ goal

	/** Where we're going. y == null: any height. */
	private record Goal(int x, Integer y, int z, double radius) {
		double dist(BlockPos p) {
			double dx = p.getX() + 0.5 - (x + 0.5), dz = p.getZ() + 0.5 - (z + 0.5);
			double h = Math.sqrt(dx * dx + dz * dz);
			return y == null ? h : Math.sqrt(h * h + Math.pow(p.getY() - y, 2));
		}

		boolean done(BlockPos p) {
			return dist(p) <= radius;
		}

		double heuristic(BlockPos p) {
			double dx = Math.abs(p.getX() - x), dz = Math.abs(p.getZ() - z);
			double h = Math.max(dx, dz) + 0.414 * Math.min(dx, dz);
			return y == null ? h : h + Math.abs(p.getY() - y) * 1.2;
		}
	}

	private Goal goal;
	private String goalText = "";
	private String waitingFor; // "locate" / "pos" while a command answer is on its way
	private long askedAt;
	private int lastAskTick;
	private String configKey;
	private boolean arrived;
	private String strongholdPhase; // End Portal: walking to the stronghold, then to the frames

	// ------------------------------------------------------------------ path state

	private static final class Node {
		final long pos;
		double g, f;
		Node parent;
		boolean closed;

		Node(long pos) {
			this.pos = pos;
		}
	}

	private PriorityQueue<Node> open;
	private HashMap<Long, Node> nodes;
	private Node bestNode;
	private double bestH;
	private Goal searchGoal;
	private BlockPos searchStart;
	private int searched;

	private List<BlockPos> path;
	private int idx;
	private BlockPos mining;
	private int stuckTicks, miningTicks;
	private Vec3 lastPos = Vec3.ZERO;
	private int tick;
	private int prevSlot = -1;

	// ==================================================================

	@Override
	public void onEnable(Minecraft mc) {
		resetAll();
	}

	@Override
	public void onDisable(Minecraft mc) {
		release(mc);
		resetAll();
		if (prevSlot >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
		prevSlot = -1;
	}

	private void resetAll() {
		goal = null;
		goalText = "";
		waitingFor = null;
		configKey = null;
		arrived = false;
		strongholdPhase = null;
		clearPath();
	}

	private void clearPath() {
		open = null;
		nodes = null;
		path = null;
		idx = 0;
		mining = null;
		stuckTicks = 0;
		miningTicks = 0;
	}

	private void release(Minecraft mc) {
		mc.options.keyUp.setDown(false);
		mc.options.keyJump.setDown(false);
		mc.options.keySprint.setDown(false);
		if (mining != null && mc.gameMode != null) mc.gameMode.stopDestroyBlock();
	}

	private String key() {
		return mode.value + "|" + player.value + "|" + biome.value + "|" + portal.value;
	}

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || isLocked()) return;
		tick++;
		if (!key().equals(configKey)) {
			// picked something else: start over
			release(mc);
			resetAll();
			configKey = key();
			lastAskTick = -1000;
		}
		if (mc.gui.screen() != null) {
			release(mc);
			return;
		}

		updateGoal(mc);
		if (showPath.value) draw();

		if (goal == null) {
			release(mc);
			if (tick % 20 == 0) status(mc, waitingFor != null ? "§7finding " + goalText + "..." : "§7" + goalText);
			return;
		}

		BlockPos feet = feet(p);
		if (goal.done(feet)) {
			release(mc);
			clearPath();
			if (!arrived) {
				arrived = true;
				SlayerClient.toast("Player AI", "Arrived: " + goalText, dev.slayer.client.hud.Toasts.Kind.ON);
			}
			if (tick % 20 == 0) status(mc, "§aarrived §f• " + goalText);
			return;
		}
		arrived = false;

		// searching for a path (a little every tick so the game doesn't freeze)
		if (path == null) {
			release(mc);
			if (open == null) startSearch(mc, feet);
			searchStep(mc);
			if (tick % 10 == 0) status(mc, "§7thinking... §f" + goalText + " §8(" + searched + " spots checked)");
			return;
		}
		walk(mc, p, feet);
		if (tick % 10 == 0) status(mc, "§d" + goalText + " §f• " + (int) goal.dist(feet) + " blocks" + (mining != null ? " §7(digging)" : ""));
	}

	private void status(Minecraft mc, String s) {
		mc.gui.hud.setOverlayMessage(Component.literal("§5✦ §fPlayer AI: " + s), false);
	}

	private static BlockPos feet(Player p) {
		return BlockPos.containing(p.getX(), p.getY() + 0.2, p.getZ());
	}

	// ------------------------------------------------------------------ choosing the goal

	private void updateGoal(Minecraft mc) {
		var p = mc.player;
		if (waitingFor != null && System.currentTimeMillis() - askedAt > 15000) {
			// no answer (not op?) - say so and try again later
			waitingFor = null;
			if (goal == null) goalText = goalText.replace(" (asking the server where they are)", "") + " - the server didn't answer (op needed for far targets)";
		}
		switch (mode.value) {
			case "Player" -> {
				String name = player.value;
				goalText = name;
				if (name == null || name.isEmpty() || name.startsWith("(")) {
					goalText = "pick a player in the settings";
					goal = null;
					return;
				}
				Player target = null;
				for (Player o : mc.level.players()) if (o != p && o.getGameProfile().name().equalsIgnoreCase(name)) target = o;
				if (target != null) {
					BlockPos t = target.blockPosition();
					if (goal == null || Math.abs(goal.x - t.getX()) + Math.abs(goal.z - t.getZ()) + Math.abs((goal.y == null ? t.getY() : goal.y) - t.getY()) > 3) {
						boolean wasDone = goal != null && goal.done(feet(p));
						goal = new Goal(t.getX(), t.getY(), t.getZ(), 2.5);
						if (path != null && (!wasDone || keepFollowing.value)) repathSoon();
					}
					if (arrived && !keepFollowing.value) setEnabled(false);
					return;
				}
				// too far to see: ask the server where they are (singleplayer / op)
				if (tick - lastAskTick > 60 && waitingFor == null) {
					ask(mc, "data get entity " + name + " Pos", "pos");
				}
				if (goal == null) goalText = name + " (asking the server where they are)";
			}
			case "Biome" -> {
				String id = biome.value.toLowerCase(Locale.ROOT).replace(' ', '_');
				goalText = biome.value;
				var here = mc.level.getBiome(p.blockPosition()).unwrapKey();
				if (here.isPresent() && here.get().identifier().getPath().equals(id) && goal == null) {
					goal = new Goal(p.getBlockX(), null, p.getBlockZ(), 1000);
					return;
				}
				if (goal == null && waitingFor == null && tick - lastAskTick > 200) ask(mc, "locate biome minecraft:" + id, "locate");
			}
			case "Portal" -> {
				goalText = portal.value;
				if (portal.value.equals(NETHER_PORTAL)) {
					if (goal == null || tick % 100 == 0) {
						BlockPos found = nearestBlock(mc, s -> s.is(Blocks.NETHER_PORTAL));
						if (found != null) {
							goal = new Goal(found.getX(), found.getY(), found.getZ(), 1.0);
							return;
						}
					}
					if (goal == null && waitingFor == null && tick - lastAskTick > 200) ask(mc, "locate structure #minecraft:ruined_portal", "locate");
				} else if (portal.value.equals(RUINED_PORTAL)) {
					if (goal == null && waitingFor == null && tick - lastAskTick > 200) ask(mc, "locate structure #minecraft:ruined_portal", "locate");
				} else {
					// End Portal: frames you can already "see" in loaded chunks (also underground), otherwise /locate the stronghold
					if (tick % 40 == 0 || goal == null) {
						BlockPos frame = nearestBlock(mc, s -> s.is(Blocks.END_PORTAL_FRAME));
						if (frame != null && !"frames".equals(strongholdPhase)) {
							strongholdPhase = "frames";
							goal = new Goal(frame.getX(), frame.getY() + 1, frame.getZ(), 2.0);
							goalText = "End Portal frames";
							clearPath();
							return;
						}
					}
					if (goal == null && waitingFor == null && tick - lastAskTick > 200) {
						strongholdPhase = "walk";
						ask(mc, "locate structure minecraft:stronghold", "locate");
					}
				}
			}
			default -> goal = null;
		}
	}

	private void repathSoon() {
		// keep walking the old path while a new one is searched
		open = null;
		path = null;
	}

	private void ask(Minecraft mc, String command, String what) {
		lastAskTick = tick;
		askedAt = System.currentTimeMillis();
		waitingFor = what;
		var sp = mc.getSingleplayerServer();
		if (sp != null && mc.player != null) {
			UUID id = mc.player.getUUID();
			sp.execute(() -> {
				var spl = sp.getPlayerList().getPlayer(id);
				if (spl != null) sp.getCommands().performPrefixedCommand(
						spl.createCommandSourceStack().withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER), command);
			});
		} else {
			SlayerClient.sendCommand(command);
		}
	}

	private static final Pattern LOCATED = Pattern.compile("is at \\[(-?\\d+), (~|-?\\d+), (-?\\d+)\\]");
	private static final Pattern POS = Pattern.compile("entity data: \\[(-?[\\d.E-]+)d, (-?[\\d.E-]+)d, (-?[\\d.E-]+)d\\]");

	/** Answers to /locate and /data get (hidden from chat). */
	public static boolean capture(String text) {
		PlayerAi m = Modules.PLAYER_AI;
		if (m == null || m.waitingFor == null || System.currentTimeMillis() - m.askedAt > 15000) return false;
		if (m.waitingFor.equals("locate")) {
			Matcher x = LOCATED.matcher(text);
			if (x.find()) {
				int gx = Integer.parseInt(x.group(1)), gz = Integer.parseInt(x.group(3));
				Integer gy = x.group(2).equals("~") ? null : Integer.parseInt(x.group(2));
				boolean cave = m.mode.value.equals("Biome") && CAVE_BIOMES.contains(m.biome.value.toLowerCase(Locale.ROOT).replace(' ', '_'));
				boolean structure = m.mode.value.equals("Portal");
				m.goal = new Goal(gx, cave ? gy : null, gz, structure ? 6 : 4);
				m.goalText += " at " + gx + ", " + gz;
				m.waitingFor = null;
				m.clearPath();
				return true;
			}
			if (text.startsWith("Could not find") || text.contains("could not be found") || text.startsWith("Unknown or incomplete command")
					|| text.startsWith("There is no")) {
				m.waitingFor = null;
				m.goalText = "couldn't find " + m.goalText + " nearby";
				SlayerClient.chat("§cPlayer AI: " + text);
				return true;
			}
		} else if (m.waitingFor.equals("pos")) {
			Matcher x = POS.matcher(text);
			if (x.find()) {
				int gx = (int) Math.floor(Double.parseDouble(x.group(1)));
				int gy = (int) Math.floor(Double.parseDouble(x.group(2)));
				int gz = (int) Math.floor(Double.parseDouble(x.group(3)));
				if (m.goal == null || Math.abs(m.goal.x - gx) + Math.abs(m.goal.z - gz) > 8) {
					m.goal = new Goal(gx, gy, gz, 2.5);
					m.goalText = m.player.value;
					m.repathSoon();
				}
				m.waitingFor = null;
				return true;
			}
			if (text.startsWith("No entity was found") || text.startsWith("Found no elements")) {
				m.waitingFor = null;
				m.goalText = m.player.value + " isn't online";
				return true;
			}
		}
		return false;
	}

	/** Nearest block of a kind in the chunks your client has loaded (fast: skips chunk sections without it). */
	private BlockPos nearestBlock(Minecraft mc, Predicate<BlockState> want) {
		BlockPos c = mc.player.blockPosition();
		int r = Math.min(mc.options.getEffectiveRenderDistance(), 16);
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int cx = (c.getX() >> 4) - r; cx <= (c.getX() >> 4) + r; cx++)
			for (int cz = (c.getZ() >> 4) - r; cz <= (c.getZ() >> 4) + r; cz++) {
				if (!mc.level.hasChunk(cx, cz)) continue;
				var secs = mc.level.getChunk(cx, cz).getSections();
				for (int si = 0; si < secs.length; si++) {
					var sec = secs[si];
					if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(want)) continue;
					int sy = mc.level.getSectionYFromSectionIndex(si) << 4;
					for (int y = 0; y < 16; y++)
						for (int z = 0; z < 16; z++)
							for (int x = 0; x < 16; x++) {
								if (!want.test(sec.getBlockState(x, y, z))) continue;
								BlockPos b = new BlockPos((cx << 4) + x, sy + y, (cz << 4) + z);
								double d = b.distSqr(c);
								if (d < bestD) {
									bestD = d;
									best = b;
								}
							}
				}
			}
		return best;
	}

	// ------------------------------------------------------------------ A* search

	private void startSearch(Minecraft mc, BlockPos start) {
		open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
		nodes = new HashMap<>();
		searchGoal = goal;
		searchStart = start;
		Node s = new Node(start.asLong());
		s.g = 0;
		s.f = goal.heuristic(start);
		open.add(s);
		nodes.put(s.pos, s);
		bestNode = s;
		bestH = s.f;
		searched = 0;
	}

	private void searchStep(Minecraft mc) {
		Level lvl = mc.level;
		int budget = searchSpeed.intValue();
		int maxNodes = 120_000;
		while (budget-- > 0 && !open.isEmpty()) {
			Node n = open.poll();
			if (n.closed) continue;
			n.closed = true;
			searched++;
			BlockPos p = BlockPos.of(n.pos);
			double h = searchGoal.heuristic(p);
			if (searchGoal.done(p)) {
				finish(n);
				return;
			}
			if (h < bestH) {
				bestH = h;
				bestNode = n;
			}
			if (searched > maxNodes) break;
			expand(lvl, n, p);
		}
		if (open.isEmpty() || searched > maxNodes) {
			// couldn't reach it within the loaded world: walk to the closest spot we found, then look again
			if (bestNode != null && searchGoal.heuristic(searchStart) - bestH > 4) {
				finish(bestNode);
			} else {
				open = null;
				SlayerClient.chat("§cPlayer AI: no way found to " + goalText + (dig.value ? "" : " (try turning on Dig Through Blocks)"));
				setEnabled(false);
			}
		}
	}

	private void finish(Node end) {
		List<BlockPos> list = new ArrayList<>();
		for (Node x = end; x != null; x = x.parent) list.add(0, BlockPos.of(x.pos));
		path = list;
		idx = 1;
		open = null;
		nodes = null;
		stuckTicks = 0;
	}

	private void link(Node from, BlockPos to, double cost) {
		long k = to.asLong();
		Node n = nodes.get(k);
		double g = from.g + cost;
		if (n == null) {
			n = new Node(k);
			nodes.put(k, n);
		} else if (n.closed || g >= n.g) {
			return;
		}
		n.g = g;
		n.parent = from;
		n.f = g + searchGoal.heuristic(to) * 1.3;
		open.add(n);
	}

	private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

	private void expand(Level lvl, Node n, BlockPos p) {
		boolean inWater = isWater(lvl, p);
		for (int[] d : DIRS) {
			boolean diag = d[0] != 0 && d[1] != 0;
			BlockPos q = p.offset(d[0], 0, d[1]);
			if (!loaded(lvl, q)) continue;
			if (diag) {
				BlockPos a = p.offset(d[0], 0, 0), b = p.offset(0, 0, d[1]);
				if (!(passable(lvl, a) && passable(lvl, a.above()) && passable(lvl, b) && passable(lvl, b.above()))) continue;
			}
			// walk / swim
			if (standable(lvl, q)) {
				double c = diag ? 1.414 : 1;
				if (isWater(lvl, q)) c *= 2.5;
				link(n, q, c);
				continue;
			}
			// jump up one block
			if (!diag && passable(lvl, p.above(2))) {
				BlockPos up = q.above();
				if (standable(lvl, up)) {
					link(n, up, 2);
					continue;
				}
			}
			// drop down (up to 3 blocks)
			if (!diag && passable(lvl, q) && passable(lvl, q.above())) {
				boolean ok = false;
				for (int k = 1; k <= 3 && !ok; k++) {
					BlockPos down = q.below(k);
					if (!passable(lvl, down)) break;
					if (standable(lvl, down)) {
						link(n, down, 1 + k * 0.6);
						ok = true;
					}
				}
				if (ok) continue;
			}
			// dig
			if (dig.value && !diag && !inWater) {
				// straight ahead: break what's at feet / head height
				if (solidFloor(lvl, q.below())) {
					double c = breakCost(lvl, q) + breakCost(lvl, q.above());
					if (c < 1000) link(n, q, 1 + c);
				}
				// a step up: break the block above your head and the two in front, one higher
				if (solidFloor(lvl, q) && !isWater(lvl, q)) {
					double c = breakCost(lvl, p.above(2)) + breakCost(lvl, q.above()) + breakCost(lvl, q.above(2));
					if (c < 1000) link(n, q.above(), 2 + c);
				}
				// a step down: break the block in front at your feet and the one below it
				if (solidFloor(lvl, q.below(2))) {
					double c = breakCost(lvl, q.above()) + breakCost(lvl, q) + breakCost(lvl, q.below());
					if (c < 1000) link(n, q.below(), 2 + c);
				}
			}
		}
		// dig straight down (only onto solid ground, never into a cave or lava)
		if (dig.value && !inWater) {
			BlockPos down = p.below();
			if (solidFloor(lvl, down.below())) {
				double c = breakCost(lvl, down);
				if (c > 0 && c < 1000) link(n, down, 2 + c);
			}
		}
		// swim up
		if (inWater && passable(lvl, p.above()) && (isWater(lvl, p.above()) || standable(lvl, p.above()))) link(n, p.above(), 2);
	}

	private static boolean loaded(Level lvl, BlockPos p) {
		return lvl.hasChunk(p.getX() >> 4, p.getZ() >> 4) && p.getY() > lvl.getMinY() && p.getY() < lvl.getMaxY();
	}

	private static boolean danger(BlockState s) {
		Block b = s.getBlock();
		return b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.CACTUS || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.POWDER_SNOW
				|| b == Blocks.MAGMA_BLOCK || b == Blocks.CAMPFIRE || b == Blocks.SOUL_CAMPFIRE || b == Blocks.WITHER_ROSE || b == Blocks.COBWEB
				|| b == Blocks.POINTED_DRIPSTONE || s.getFluidState().is(FluidTags.LAVA);
	}

	private static boolean isWater(Level lvl, BlockPos p) {
		return lvl.getBlockState(p).getFluidState().is(FluidTags.WATER);
	}

	private static boolean passable(Level lvl, BlockPos p) {
		BlockState s = lvl.getBlockState(p);
		return !danger(s) && s.getCollisionShape(lvl, p).isEmpty();
	}

	private static boolean solidFloor(Level lvl, BlockPos p) {
		BlockState s = lvl.getBlockState(p);
		return !danger(s) && !s.getCollisionShape(lvl, p).isEmpty();
	}

	private static boolean standable(Level lvl, BlockPos p) {
		if (!passable(lvl, p) || !passable(lvl, p.above())) return false;
		return isWater(lvl, p) || solidFloor(lvl, p.below());
	}

	/** 0 = nothing to break, >= 1000 = can't / shouldn't break it. */
	private double breakCost(Level lvl, BlockPos p) {
		BlockState s = lvl.getBlockState(p);
		if (s.getCollisionShape(lvl, p).isEmpty()) return danger(s) ? 1000 : 0;
		float hard = s.getDestroySpeed(lvl, p);
		if (hard < 0 || hard > 20 || s.hasBlockEntity() || danger(s)) return 1000;
		if (dev.slayer.client.tools.Interactables.is(lvl, p, s)) return 1000; // never break doors, crafting tables, beds...
		if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock || s.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock) return 1000;
		for (Direction d : Direction.values()) {
			// never open a hole into lava or water, and never break the block holding up sand / gravel onto us
			if (!lvl.getBlockState(p.relative(d)).getFluidState().isEmpty()) return 1000;
		}
		Block above = lvl.getBlockState(p.above()).getBlock();
		if (above == Blocks.SAND || above == Blocks.RED_SAND || above == Blocks.GRAVEL) return 1000;
		return 3 + hard * 4;
	}

	// ------------------------------------------------------------------ walking the path

	private void walk(Minecraft mc, Player p, BlockPos feet) {
		// skip ahead if we're already further along
		for (int j = Math.min(path.size() - 1, idx + 6); j >= idx; j--) {
			if (onNode(p, path.get(j))) {
				idx = j + 1;
				break;
			}
		}
		if (idx >= path.size()) {
			// end of this part of the trip: look again from here
			release(mc);
			path = null;
			return;
		}
		BlockPos next = path.get(idx);
		BlockPos prev = path.get(idx - 1);

		// knocked off the path
		Vec3 c = Vec3.atBottomCenterOf(next);
		if (p.position().distanceTo(c) > 4.5) {
			release(mc);
			path = null;
			return;
		}

		// blocks in the way -> dig them first
		BlockPos block = blockInWay(mc.level, prev, next);
		if (block != null) {
			mc.options.keyUp.setDown(false);
			mc.options.keyJump.setDown(false);
			digBlock(mc, p, block);
			return;
		}
		if (mining != null) {
			mc.gameMode.stopDestroyBlock();
			mining = null;
		}

		// face the next spot and walk
		double dx = c.x - p.getX(), dz = c.z - p.getZ();
		float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
		p.setYRot(lerpAngle(p.getYRot(), yaw, 0.6f));
		if (Math.abs(p.getXRot()) > 30) p.setXRot(p.getXRot() * 0.8f);
		mc.options.keyUp.setDown(true);
		boolean up = next.getY() > feet.getY();
		boolean water = p.isInWater();
		mc.options.keyJump.setDown(water || (up && p.onGround()) || (p.horizontalCollision && p.onGround()));
		mc.options.keySprint.setDown(sprint.value && !water && !up && straightAhead());
		if (!sprint.value || water) p.setSprinting(false);

		// stuck?
		if (p.position().distanceToSqr(lastPos) < 0.0025) {
			if (++stuckTicks > 50) {
				release(mc);
				path = null;
				stuckTicks = 0;
			}
		} else {
			stuckTicks = 0;
		}
		lastPos = p.position();
	}

	private boolean onNode(Player p, BlockPos n) {
		double dx = p.getX() - (n.getX() + 0.5), dz = p.getZ() - (n.getZ() + 0.5);
		return dx * dx + dz * dz < 0.16 && Math.abs(p.getY() - n.getY()) < 1.1;
	}

	private boolean straightAhead() {
		if (idx + 2 >= path.size()) return false;
		BlockPos a = path.get(idx), b = path.get(idx + 1), c = path.get(idx + 2);
		return a.getY() == b.getY() && b.getY() == c.getY()
				&& Integer.signum(b.getX() - a.getX()) == Integer.signum(c.getX() - b.getX())
				&& Integer.signum(b.getZ() - a.getZ()) == Integer.signum(c.getZ() - b.getZ());
	}

	/** First solid block between where we stand and the next step (feet, head, and room to jump / drop). */
	private BlockPos blockInWay(Level lvl, BlockPos from, BlockPos to) {
		List<BlockPos> check = new ArrayList<>();
		if (to.getY() > from.getY()) check.add(from.above(2));
		if (to.getX() == from.getX() && to.getZ() == from.getZ() && to.getY() < from.getY()) {
			check.add(to); // digging straight down
		} else {
			if (to.getY() < from.getY()) check.add(to.above(2));
			check.add(to.above());
			check.add(to);
		}
		for (BlockPos b : check) {
			BlockState s = lvl.getBlockState(b);
			if (!s.getCollisionShape(lvl, b).isEmpty()) return b;
		}
		return null;
	}

	private void digBlock(Minecraft mc, Player p, BlockPos b) {
		Vec3 eye = p.getEyePosition();
		Vec3 t = Vec3.atCenterOf(b);
		double dx = t.x - eye.x, dy = t.y - eye.y, dz = t.z - eye.z;
		p.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90));
		p.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
		selectBest(mc, mc.level.getBlockState(b));
		Direction face = Direction.getApproximateNearest(eye.subtract(t));
		if (!b.equals(mining)) {
			mining = b.immutable();
			miningTicks = 0;
			mc.gameMode.startDestroyBlock(mining, face);
		} else {
			mc.gameMode.continueDestroyBlock(mining, face);
		}
		p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		if (++miningTicks > 400) {
			// taking forever (no tool / protected): try another way
			mc.gameMode.stopDestroyBlock();
			mining = null;
			path = null;
		}
	}

	private void selectBest(Minecraft mc, BlockState st) {
		var inv = mc.player.getInventory();
		int best = -1;
		float speed = 1f;
		for (int i = 0; i < 9; i++) {
			float s = inv.getItem(i).getDestroySpeed(st);
			if (s > speed) {
				speed = s;
				best = i;
			}
		}
		if (best >= 0 && best != inv.getSelectedSlot()) {
			if (prevSlot < 0) prevSlot = inv.getSelectedSlot();
			inv.setSelectedSlot(best);
		}
	}

	private static float lerpAngle(float from, float to, float t) {
		float d = ((to - from) % 360 + 540) % 360 - 180;
		return from + d * t;
	}

	// ------------------------------------------------------------------ drawing

	private void draw() {
		if (path != null) {
			int end = Math.min(path.size(), idx + 300);
			for (int i = Math.max(1, idx); i < end; i++) {
				Vec3 a = Vec3.atBottomCenterOf(path.get(i - 1)).add(0, 0.1, 0), b = Vec3.atBottomCenterOf(path.get(i)).add(0, 0.1, 0);
				Gizmos.line(a, b, 0xFFC77DFF, 2.5f);
			}
		}
		if (mining != null) Gizmos.cuboid(mining, GizmoStyle.strokeAndFill(0xFFFF5CA8, 2f, 0x30FF5CA8)).setAlwaysOnTop();
		if (goal != null && goal.y != null) {
			Gizmos.cuboid(new BlockPos(goal.x, goal.y, goal.z), GizmoStyle.strokeAndFill(0xFFFFC14D, 2f, 0x30FFC14D)).setAlwaysOnTop();
		}
	}
}
