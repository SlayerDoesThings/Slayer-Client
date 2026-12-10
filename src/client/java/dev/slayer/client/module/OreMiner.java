package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ore Miner: finds the chosen ore around you, breaks it (normal drops) and brings the drops to you.
 * Block Miner (below) does the same for any other block.
 * Uses normal commands, so it needs singleplayer with cheats or op on a server.
 */
public class OreMiner extends Module {
	/** Ore Miner's list: ores only. */
	static final Map<String, Set<Block>> ORES = new LinkedHashMap<>();

	static {
		ORES.put("Diamond", Set.of(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE));
		ORES.put("Ancient Debris", Set.of(Blocks.ANCIENT_DEBRIS));
		ORES.put("Emerald", Set.of(Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE));
		ORES.put("Gold", Set.of(Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE));
		ORES.put("Iron", Set.of(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE));
		ORES.put("Redstone", Set.of(Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE));
		ORES.put("Lapis", Set.of(Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE));
		ORES.put("Copper", Set.of(Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE));
		ORES.put("Coal", Set.of(Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE));
		ORES.put("Quartz", Set.of(Blocks.NETHER_QUARTZ_ORE));
	}

	private static final String[] VALUABLE = {"Diamond", "Ancient Debris", "Emerald", "Gold", "Iron", "Redstone", "Lapis"};

	public final ModeSetting choice;
	public BoolSetting allOres;
	public final SliderSetting radius;
	public final SliderSetting speed;
	public final BoolSetting bringDrops;
	public final ModeSetting drops;
	public final ModeSetting area;
	public final ModeSetting protect;
	public final BoolSetting showProtected;
	public final BoolSetting protectWaypoints;
	public final SliderSetting waypointRadius;
	/** Blocks of the kind you're mining that sit in a protected area (outlined green, never mined). */
	private final List<BlockPos> protectedFound = new ArrayList<>();
	/** Chunks with base blocks in them (found in the last scan): the miners never touch these. */
	private final java.util.Set<Long> protectedChunks = new java.util.HashSet<>();
	public final SliderSetting chunks;
	public final BoolSetting toInventory;
	private double budget;

	private final Map<String, Set<Block>> table;
	private final String label;
	private final Deque<BlockPos> todo = new ArrayDeque<>();
	private int scanTimer, mineTimer, mined;
	/** Set up (undo job, counters) the first time it ticks in a world after being turned on. */
	private boolean started, saidEmpty;
	private Object lastLevel;

	OreMiner() {
		this("ore_miner", "Ore Miner", "Mines the ore you pick around you and brings it to you (needs op / cheats)", ORES, "Ore");
		allOres = add(new BoolSetting("All Valuable Ores", false));
	}

	protected OreMiner(String id, String name, String desc, Map<String, Set<Block>> table, String label) {
		super(id, name, desc, Category.BUILD);
		this.table = table;
		this.label = name;
		this.persistent = true; // stays on until YOU turn it off (also after leaving / restarting)
		this.serverSide = true;
		this.opOn = new String[0];
		List<String> options = new ArrayList<>(table.keySet());
		if (this instanceof BlockMiner) {
			options.add(0, BlockMiner.LOOK);
			options.add(1, BlockMiner.CARTS);
		}
		this.choice = add(new ModeSetting(label, options.get(0), () -> options));
		this.area = add(ModeSetting.of("Search Area", "Radius Around Me", "Whole Chunks (top to bottom)"));
		this.radius = add(new SliderSetting("Radius", 32, 8, 96, 4));
		this.chunks = add(new SliderSetting("Chunks Around Me (0 = just mine)", 1, 0, 6, 1));
		this.protect = add(ModeSetting.of("Safeguard: Chunks With Chests/Beds", "Only Near My Waypoints", "Everywhere", "Off"));
		this.showProtected = add(new BoolSetting("Show Protected Areas", true));
		this.protectWaypoints = add(new BoolSetting("Safeguard: Protect Around Waypoints", true));
		this.waypointRadius = add(new SliderSetting("Waypoint Protection Radius", 250, 50, 1000, 25));
		this.speed = add(new SliderSetting("Blocks / Second", 20, 1, 400, 5));
		this.drops = add(ModeSetting.of("Drops", "Fortune III", "Normal", "Silk Touch", "My Held Tool"));
		this.toInventory = add(new BoolSetting("Drops Straight Into Inventory", true));
		this.bringDrops = add(new BoolSetting("Bring Drops To Me", true));
	}

	/** Blocks to mine right now. */
	protected Set<Block> wanted() {
		if (allOres != null && allOres.value) {
			Set<Block> all = new HashSet<>();
			for (String k : VALUABLE) all.addAll(table.get(k));
			return all;
		}
		return table.getOrDefault(choice.value, Set.of());
	}

	/** What the toast says it's looking for. */
	protected String describe() {
		return allOres != null && allOres.value ? "valuable ores" : choice.value;
	}

	@Override
	public void onEnable(Minecraft mc) {
		started = false;
		if (mc.player != null && !SlayerClient.isOperator())
			SlayerClient.chat(label + " stays on and starts as soon as you have op / cheats.");
	}

	@Override
	public void onDisable(Minecraft mc) {
		started = false;
		todo.clear();
	}

	/** Runs once per world while on: never turns the module off. */
	private boolean start(Minecraft mc) {
		if (!prepare(mc)) return false;
		todo.clear();
		mined = 0;
		scanTimer = 0;
		saidEmpty = false;
		dev.slayer.client.tools.Undo.begin(label);
		SlayerClient.toast(label, "Looking for " + describe(), Toasts.Kind.ON);
		return true;
	}

	/** Lets Block Miner pick up the block you're looking at. Return false to cancel. */
	protected boolean prepare(Minecraft mc) {
		return true;
	}

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || isLocked() || (!SlayerClient.isOperator() && mc.getSingleplayerServer() == null)) return;
		if (mc.level != lastLevel) {
			// new world / dimension: start fresh but stay on
			lastLevel = mc.level;
			started = false;
		}
		if (!started && !(started = start(mc))) return;
		if (--scanTimer <= 0) {
			scanTimer = 40;
			scan(mc);
		}
		if (showProtected.value && (!protectedChunks.isEmpty() || !protectedFound.isEmpty() || !zones.isEmpty())) drawProtected(mc);
		int shown = 0;
		for (BlockPos b : todo) {
			Gizmos.cuboid(b, GizmoStyle.strokeAndFill(0xFFFFC14D, 1.5f, 0x22FFC14D)).setAlwaysOnTop();
			if (++shown > 400) break;
		}
		if (todo.isEmpty()) return;
		// several blocks per tick when the speed is high (400 / second = 20 every tick)
		budget = Math.min(budget + speed.value / 20.0, 40);
		Set<Block> want = wanted();
		while (budget >= 1 && !todo.isEmpty()) {
			BlockPos b = todo.pollFirst();
			if (!want.contains(mc.level.getBlockState(b).getBlock()) || isProtected(b)) continue;
			budget--;
			dev.slayer.client.tools.Undo.remember(mc, b);
			mineOne(b);
			mined++;
		}
		mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("§5⛏ §f" + label + ": §d" + mined + "§f mined • §d" + todo.size() + "§f left"), false);
	}

	// =====================================================================
	// Safeguard: chunks with chests, beds, furnaces, crafting tables... are someone's base: never mine there
	// =====================================================================

	private static final java.util.Map<Block, Boolean> BASE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

	static boolean isBaseBlock(Block b) {
		return BASE_CACHE.computeIfAbsent(b, blk -> {
			String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blk).getPath();
			return id.endsWith("chest") || id.equals("barrel") || id.endsWith("shulker_box") || id.endsWith("_bed")
					|| id.contains("furnace") || id.equals("smoker") || id.equals("crafting_table") || id.equals("enchanting_table")
					|| id.contains("anvil") || id.equals("brewing_stand") || id.equals("hopper") || id.equals("dropper")
					|| id.equals("dispenser") || id.equals("crafter") || id.equals("smithing_table") || id.equals("beacon");
		});
	}

	private static boolean hasBaseBlocks(net.minecraft.world.level.chunk.LevelChunkSection[] sections) {
		for (var sec : sections) {
			if (sec == null || sec.hasOnlyAir()) continue;
			// the palette check is cheap: only look closer if the section could have one
			if (sec.maybeHas(st -> isBaseBlock(st.getBlock()))) {
				for (int y = 0; y < 16; y++)
					for (int z = 0; z < 16; z++)
						for (int x = 0; x < 16; x++) if (isBaseBlock(sec.getBlockState(x, y, z).getBlock())) return true;
			}
		}
		return false;
	}

	public boolean isProtected(BlockPos b) {
		return protectedChunks.contains(net.minecraft.world.level.ChunkPos.pack(b.getX() >> 4, b.getZ() >> 4)) || nearWaypoint(b);
	}

	/**
	 * Should chests / beds / furnaces in this chunk stop the miner? Only near your waypoints by default
	 * (a bit past the protected circle, so the edge of your base is safe too), so dungeons, villages
	 * and mineshafts far away can still be mined.
	 */
	protected boolean baseCheckHere(int cx, int cz) {
		return switch (protect.index()) {
			case 1 -> true;
			case 2 -> false;
			default -> {
				long r = waypointRadius.intValue() + 64L;
				int x = (cx << 4) + 8, z = (cz << 4) + 8;
				for (int[] w : zones) {
					long dx = x - w[0], dz = z - w[1];
					if (dx * dx + dz * dz <= r * r) yield true;
				}
				yield false;
			}
		};
	}

	/** Waypoints (not death points) in this world + dimension: nothing within the radius gets mined. */
	protected List<int[]> zones = List.of();

	private static List<int[]> zones(Minecraft mc) {
		List<int[]> out = new ArrayList<>();
		for (var w : dev.slayer.client.tools.Waypoints.here(mc)) if (!w.death) out.add(new int[]{w.x, w.z});
		return out;
	}

	protected boolean nearWaypoint(BlockPos b) {
		if (!protectWaypoints.value) return false;
		long r2 = (long) waypointRadius.intValue() * waypointRadius.intValue();
		for (int[] z : zones) {
			long dx = b.getX() - z[0], dz = b.getZ() - z[1];
			if (dx * dx + dz * dz <= r2) return true; // whole height: from bedrock to the sky
		}
		return false;
	}

	/** Green square around every protected chunk, at your feet height. */
	private void drawProtected(Minecraft mc) {
		double y = mc.player.getY() + 0.05;
		// every block of the kind you're mining that's protected: green outline
		int n = 0;
		for (BlockPos b : protectedFound) {
			Gizmos.cuboid(b, GizmoStyle.strokeAndFill(0xFF5CFF7A, 1.5f, 0x225CFF7A)).setAlwaysOnTop();
			if (++n > 800) break;
		}
		// the edge of each waypoint's protected circle
		if (protectWaypoints.value) {
			double r = waypointRadius.value;
			for (int[] z : zones) {
				double dx = mc.player.getX() - z[0], dz = mc.player.getZ() - z[1];
				if (Math.sqrt(dx * dx + dz * dz) > r + 96) continue;
				var prev = new net.minecraft.world.phys.Vec3(z[0] + 0.5 + r, y, z[1] + 0.5);
				int segs = 96;
				for (int i = 1; i <= segs; i++) {
					double a = i * Math.PI * 2 / segs;
					var p = new net.minecraft.world.phys.Vec3(z[0] + 0.5 + Math.cos(a) * r, y, z[1] + 0.5 + Math.sin(a) * r);
					Gizmos.line(prev, p, 0xFF5CFF7A, 3f);
					prev = p;
				}
			}
		}
		for (long key : protectedChunks) {
			int cx = net.minecraft.world.level.ChunkPos.getX(key) << 4, cz = net.minecraft.world.level.ChunkPos.getZ(key) << 4;
			var a = new net.minecraft.world.phys.Vec3(cx, y, cz);
			var b = new net.minecraft.world.phys.Vec3(cx + 16, y, cz);
			var c = new net.minecraft.world.phys.Vec3(cx + 16, y, cz + 16);
			var d = new net.minecraft.world.phys.Vec3(cx, y, cz + 16);
			int col = 0xFF5CFF7A;
			Gizmos.line(a, b, col, 2f);
			Gizmos.line(b, c, col, 2f);
			Gizmos.line(c, d, col, 2f);
			Gizmos.line(d, a, col, 2f);
		}
		if (mc.player.tickCount % 40 == 0 && todo.isEmpty())
			mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("§a\u26e8 §f" + label + ": §a" + protectedFound.size()
					+ "§f blocks protected (" + protectedChunks.size() + " base chunks, " + zones.size() + " waypoint areas)"), false);
	}

	/** The tool the drops are worked out with. null = break it normally. */
	private String tool() {
		return switch (drops.index()) {
			case 0 -> "minecraft:netherite_pickaxe[enchantments={\"minecraft:fortune\":3}]";
			case 2 -> "minecraft:netherite_pickaxe[enchantments={\"minecraft:silk_touch\":1}]";
			case 3 -> "mainhand";
			default -> toInventory.value ? "minecraft:netherite_pickaxe" : null;
		};
	}

	private void mineOne(BlockPos b) {
		Minecraft mc = Minecraft.getInstance();
		// singleplayer: break it on the game's own server - drops are worked out exactly like a real pickaxe,
		// and anything that doesn't fit in your inventory lands at your feet instead of vanishing
		var sp = mc.getSingleplayerServer();
		if (sp != null && mc.player != null) {
			java.util.UUID id = mc.player.getUUID();
			int mode = drops.index();
			boolean inv = toInventory.value, bringIt = bringDrops.value;
			BlockPos pos = b.immutable();
			sp.execute(() -> serverMine(sp, id, pos, mode, inv, bringIt));
			return;
		}
		String xyz = b.getX() + " " + b.getY() + " " + b.getZ();
		String tool = tool();
		if (tool == null) {
			// normal break where it is, then bring the drops + XP over
			OpCommands.send("setblock " + xyz + " minecraft:air destroy");
			if (bringDrops.value) bring(b);
			return;
		}
		if (toInventory.value && mc.player != null) {
			// drops (with Fortune / Silk Touch / your tool) appear right on you and get picked up at once.
			// ("loot give" threw away whatever didn't fit when your inventory was full - this never loses anything)
			var me = mc.player.position();
			OpCommands.send(String.format(java.util.Locale.ROOT, "loot spawn %.2f %.2f %.2f mine %s %s", me.x, me.y + 0.2, me.z, xyz, tool));
		} else {
			OpCommands.send(String.format(java.util.Locale.ROOT, "loot spawn %.1f %.1f %.1f mine %s %s", b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, xyz, tool));
		}
		OpCommands.send("setblock " + xyz + " minecraft:air");
		if (!toInventory.value && bringDrops.value) bring(b);
	}

	/** Runs on the singleplayer server thread. */
	static void serverMine(net.minecraft.server.MinecraftServer sp, java.util.UUID id, BlockPos b, int mode, boolean toInv, boolean bringIt) {
		var pl = sp.getPlayerList().getPlayer(id);
		if (pl == null) return;
		var lvl = (net.minecraft.server.level.ServerLevel) pl.level();
		var st = lvl.getBlockState(b);
		if (st.isAir()) return;
		net.minecraft.world.item.ItemStack tool;
		if (mode == 3) {
			tool = pl.getMainHandItem().copy();
		} else {
			tool = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_PICKAXE);
			var ench = lvl.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
			if (mode == 0) tool.enchant(ench.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE), 3);
			if (mode == 2) tool.enchant(ench.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
		}
		var be = lvl.getBlockEntity(b);
		java.util.List<net.minecraft.world.item.ItemStack> list = Block.getDrops(st, lvl, b, be, pl, tool);
		BlockPos at = (toInv || bringIt) ? pl.blockPosition() : b;
		lvl.levelEvent(2001, b, Block.getId(st)); // break particles + sound
		lvl.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
		st.spawnAfterBreak(lvl, at, tool, true); // XP
		for (var stack : list) {
			if (stack.isEmpty()) continue;
			if (toInv) pl.getInventory().add(stack); // takes what fits
			if (!stack.isEmpty()) Block.popResource(lvl, at, stack); // the rest lands on you / at the block
		}
	}

	private static void bring(BlockPos b) {
		String at = "x=" + (b.getX() + 0.5) + ",y=" + (b.getY() + 0.5) + ",z=" + (b.getZ() + 0.5) + ",distance=..2";
		OpCommands.send("tp @e[type=minecraft:item," + at + "] @s");
		OpCommands.send("tp @e[type=minecraft:experience_orb," + at + "] @s");
	}

	private void scan(Minecraft mc) {
		Set<Block> want = wanted();
		if (want.isEmpty()) return;
		BlockPos c = mc.player.blockPosition();
		boolean whole = area.index() == 1;
		int r = whole ? (chunks.intValue() * 16 + 16) : radius.intValue();
		// whole chunks: every block from the bottom of the world to the top
		int minY = whole ? mc.level.getMinY() : Math.max(mc.level.getMinY(), c.getY() - r);
		int maxY = whole ? mc.level.getMaxY() : Math.min(mc.level.getMaxY(), c.getY() + r);
		int pcx = c.getX() >> 4, pcz = c.getZ() >> 4, n = chunks.intValue();
		List<BlockPos> found = new ArrayList<>();
		protectedChunks.clear();
		protectedFound.clear();
		zones = zones(mc);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		long r2 = (long) r * r;
		java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> has = st -> want.contains(st.getBlock());
		// go chunk section by section (16x16x16) and skip every section that doesn't have the block at all = very fast
		int cx1 = whole ? pcx - n : (c.getX() - r) >> 4, cx2 = whole ? pcx + n : (c.getX() + r) >> 4;
		int cz1 = whole ? pcz - n : (c.getZ() - r) >> 4, cz2 = whole ? pcz + n : (c.getZ() + r) >> 4;
		for (int cx = cx1; cx <= cx2; cx++) {
			for (int cz = cz1; cz <= cz2; cz++) {
				if (!mc.level.hasChunk(cx, cz)) continue;
				var chunk = mc.level.getChunk(cx, cz);
				var sections = chunk.getSections();
				boolean chunkSafe = baseCheckHere(cx, cz) && hasBaseBlocks(sections);
				if (chunkSafe) protectedChunks.add(net.minecraft.world.level.ChunkPos.pack(cx, cz));
				for (int si = 0; si < sections.length; si++) {
					var sec = sections[si];
					if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(has)) continue;
					int sy = mc.level.getSectionYFromSectionIndex(si) << 4;
					if (sy + 15 < minY || sy > maxY) continue;
					for (int ly = 0; ly < 16; ly++)
						for (int lz = 0; lz < 16; lz++)
							for (int lx = 0; lx < 16; lx++) {
								if (!has.test(sec.getBlockState(lx, ly, lz))) continue;
								int x = (cx << 4) + lx, y = sy + ly, z = (cz << 4) + lz;
								long dx = x - c.getX(), dy = y - c.getY(), dz = z - c.getZ();
								if (!whole && dx * dx + dy * dy + dz * dz > r2) continue;
								BlockPos hitPos = m.set(x, y, z).immutable();
								if (chunkSafe || nearWaypoint(hitPos)) {
									if (protectedFound.size() < 3000) protectedFound.add(hitPos);
								} else found.add(hitPos);
							}
				}
			}
		}
		// don't dig out the block you're standing on
		found.remove(c.below());
		found.sort(Comparator.comparingDouble(b -> b.distSqr(c)));
		todo.clear();
		todo.addAll(found);
		if (found.isEmpty()) {
			// nothing here: stay on and keep looking as you move around
			if (!saidEmpty && mined > 0) SlayerClient.toast(label, mined + " mined - none left here, still searching", Toasts.Kind.ON);
			saidEmpty = true;
			mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("§5⛏ §f" + label + ": §7searching for " + describe() + "..."), false);
		} else saidEmpty = false;
	}

	// =====================================================================

	/** Block Miner: same as Ore Miner, for every other kind of block (or exactly the block you look at). */
	public static class BlockMiner extends OreMiner {
		static final String LOOK = "Block I'm Looking At";
		static final String CARTS = "Chest Minecarts & Chest Boats";
		private final java.util.List<net.minecraft.world.entity.Entity> carts = new ArrayList<>();
		private int cartScan, cartTimer, cartsBroken;
		static final Map<String, Set<Block>> BLOCKS = new LinkedHashMap<>();
		private Block looked;

		static {
			BLOCKS.put("Logs", Set.of(Blocks.OAK_LOG, Blocks.BIRCH_LOG, Blocks.SPRUCE_LOG, Blocks.JUNGLE_LOG, Blocks.ACACIA_LOG,
					Blocks.DARK_OAK_LOG, Blocks.MANGROVE_LOG, Blocks.CHERRY_LOG, Blocks.PALE_OAK_LOG, Blocks.CRIMSON_STEM, Blocks.WARPED_STEM));
			BLOCKS.put("Leaves", Set.of(Blocks.OAK_LEAVES, Blocks.BIRCH_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.JUNGLE_LEAVES, Blocks.ACACIA_LEAVES,
					Blocks.DARK_OAK_LEAVES, Blocks.MANGROVE_LEAVES, Blocks.CHERRY_LEAVES, Blocks.PALE_OAK_LEAVES, Blocks.AZALEA_LEAVES,
					Blocks.FLOWERING_AZALEA_LEAVES, Blocks.NETHER_WART_BLOCK, Blocks.WARPED_WART_BLOCK));
			BLOCKS.put("Dirt & Grass", Set.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.ROOTED_DIRT, Blocks.MYCELIUM, Blocks.DIRT_PATH));
			BLOCKS.put("Mud", Set.of(Blocks.MUD, Blocks.MUDDY_MANGROVE_ROOTS));
			BLOCKS.put("Sand", Set.of(Blocks.SAND, Blocks.RED_SAND, Blocks.SUSPICIOUS_SAND));
			BLOCKS.put("Sandstone", Set.of(Blocks.SANDSTONE, Blocks.RED_SANDSTONE));
			BLOCKS.put("Gravel", Set.of(Blocks.GRAVEL, Blocks.SUSPICIOUS_GRAVEL));
			BLOCKS.put("Clay", Set.of(Blocks.CLAY));
			BLOCKS.put("Stone", Set.of(Blocks.STONE));
			BLOCKS.put("Cobblestone", Set.of(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE));
			BLOCKS.put("Deepslate", Set.of(Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE));
			BLOCKS.put("Granite / Diorite / Andesite", Set.of(Blocks.GRANITE, Blocks.DIORITE, Blocks.ANDESITE));
			BLOCKS.put("Tuff & Calcite", Set.of(Blocks.TUFF, Blocks.CALCITE));
			BLOCKS.put("Dripstone", Set.of(Blocks.DRIPSTONE_BLOCK, Blocks.POINTED_DRIPSTONE));
			BLOCKS.put("Amethyst", Set.of(Blocks.AMETHYST_BLOCK, Blocks.AMETHYST_CLUSTER, Blocks.BUDDING_AMETHYST));
			BLOCKS.put("Obsidian", Set.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN));
			BLOCKS.put("Netherrack", Set.of(Blocks.NETHERRACK));
			BLOCKS.put("Basalt & Blackstone", Set.of(Blocks.BASALT, Blocks.SMOOTH_BASALT, Blocks.BLACKSTONE));
			BLOCKS.put("Soul Sand & Soil", Set.of(Blocks.SOUL_SAND, Blocks.SOUL_SOIL));
			BLOCKS.put("Glowstone", Set.of(Blocks.GLOWSTONE));
			BLOCKS.put("Magma", Set.of(Blocks.MAGMA_BLOCK));
			BLOCKS.put("End Stone", Set.of(Blocks.END_STONE));
			BLOCKS.put("Ice", Set.of(Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE));
			BLOCKS.put("Snow", Set.of(Blocks.SNOW_BLOCK, Blocks.SNOW, Blocks.POWDER_SNOW));
			Set<Block> terracotta = new HashSet<>(Blocks.DYED_TERRACOTTA.asList());
			terracotta.add(Blocks.TERRACOTTA);
			BLOCKS.put("Terracotta", terracotta);
			BLOCKS.put("Moss", Set.of(Blocks.MOSS_BLOCK, Blocks.MOSS_CARPET));
			BLOCKS.put("Mushroom Blocks", Set.of(Blocks.RED_MUSHROOM_BLOCK, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM));
			BLOCKS.put("Pumpkins & Melons", Set.of(Blocks.PUMPKIN, Blocks.MELON));
			BLOCKS.put("Sugar Cane & Bamboo", Set.of(Blocks.SUGAR_CANE, Blocks.BAMBOO));
			BLOCKS.put("Cactus", Set.of(Blocks.CACTUS));
			BLOCKS.put("Sculk", Set.of(Blocks.SCULK, Blocks.SCULK_VEIN, Blocks.SCULK_CATALYST, Blocks.SCULK_SENSOR));
			BLOCKS.put("Cobwebs", Set.of(Blocks.COBWEB));
			BLOCKS.put("Prismarine", Set.of(Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE, Blocks.SEA_LANTERN));
		}

		BlockMiner() {
			super("block_miner", "Block Miner", "Mines the block type you pick (or the block you look at) around you and brings it to you (needs op / cheats)", BLOCKS, "Mine");
		}

		/** Chest / hopper minecarts and chest boats are entities, not blocks: handled separately. */
		@Override
		public void onTick(Minecraft mc) {
			if (!choice.value.equals(CARTS)) {
				super.onTick(mc);
				return;
			}
			var p = mc.player;
			if (p == null || mc.level == null || isLocked() || (!SlayerClient.isOperator() && mc.getSingleplayerServer() == null)) return;
			if (--cartScan <= 0) {
				cartScan = 20;
				carts.clear();
				zones = zones(mc);
				double r = radius.value;
				for (var e : mc.level.entitiesForRendering()) {
					if (!e.isAlive() || e == p.getVehicle() || e.distanceTo(p) > r) continue;
					String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
					if (!(id.equals("chest_minecart") || id.equals("hopper_minecart") || id.endsWith("_chest_boat") || id.endsWith("_chest_raft"))) continue;
					// safeguard: carts / boats sitting in a chunk with a base aren't touched
					int ecx = e.getBlockX() >> 4, ecz = e.getBlockZ() >> 4;
					if (baseCheckHere(ecx, ecz) && mc.level.hasChunk(ecx, ecz) && hasBaseBlocks(mc.level.getChunk(ecx, ecz).getSections())) continue;
					if (nearWaypoint(e.blockPosition())) continue;
					carts.add(e);
				}
				carts.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
				if (carts.isEmpty()) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(
						"§5⛏ §fBlock Miner: §7searching for chest minecarts & chest boats..."), false);
			}
			for (var e : carts) if (e.isAlive()) Gizmos.cuboid(e.getBoundingBox(), GizmoStyle.strokeAndFill(0xFFFFB347, 1.5f, 0x22FFB347)).setAlwaysOnTop();
			if (--cartTimer > 0 || carts.isEmpty()) return;
			cartTimer = Math.max(2, 20 / speed.intValue());
			var e = carts.remove(0);
			if (!e.isAlive()) return;
			// break it like a player would (drops the cart / boat and everything inside). No attacker, so it drops even in creative.
			OpCommands.send("damage " + e.getStringUUID() + " 1000 minecraft:generic");
			if (bringDrops.value) {
				String at = String.format(java.util.Locale.ROOT, "x=%.2f,y=%.2f,z=%.2f,distance=..3", e.getX(), e.getY() + 0.5, e.getZ());
				OpCommands.send("tp @e[type=minecraft:item," + at + "] @s");
			}
			cartsBroken++;
			mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("§5⛏ §fBlock Miner: §d" + cartsBroken + "§f chest carts / boats broken • §d"
					+ carts.size() + "§f left"), false);
		}

		@Override
		protected boolean prepare(Minecraft mc) {
			if (!choice.value.equals(LOOK)) return true;
			if (!(mc.hitResult instanceof BlockHitResult bhr) || mc.hitResult.getType() != HitResult.Type.BLOCK) {
				// stay on and wait until you look at a block
				mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("§5⛏ §fBlock Miner: §dlook at the block you want mined"), false);
				return false;
			}
			looked = mc.level.getBlockState(bhr.getBlockPos()).getBlock();
			return true;
		}

		@Override
		protected Set<Block> wanted() {
			if (choice.value.equals(LOOK)) return looked == null ? Set.of() : Set.of(looked);
			return super.wanted();
		}

		@Override
		protected String describe() {
			return choice.value.equals(LOOK) && looked != null ? looked.getName().getString() : choice.value;
		}
	}
}
