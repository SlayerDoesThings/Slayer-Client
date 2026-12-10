package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Undo;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Infection (God Power): place the seed block and the land around it slowly turns into
 * purple and black "infected" blocks, creeping outward like a living blob up to 100 blocks away.
 * Works with operator commands, can be undone with Undo.
 */
public class Infection extends Module {
	public final ModeSetting seed = add(ModeSetting.of("Seed Block", "Crying Obsidian", "Purple Concrete", "Black Concrete", "Sculk Catalyst", "Any Block I Place"));
	public final ModeSetting palette = add(ModeSetting.of("Infection Look", "Purple & Black", "Dark Void", "Sculk Rot", "Amethyst Crystal"));
	public final SliderSetting radius = add(new SliderSetting("Spread Radius", 100, 10, 100, 5));
	public final SliderSetting speed = add(new SliderSetting("Spread Speed (blocks/tick)", 20, 1, 100, 1));
	public final SliderSetting depth = add(new SliderSetting("Depth (blocks into the ground)", 2, 1, 6, 1));
	public final SliderSetting maxBlocks = add(new SliderSetting("Max Blocks", 30000, 1000, 100000, 1000));
	public final BoolSetting killPlants = add(new BoolSetting("Kill Grass & Flowers", true));
	public final BoolSetting leaves = add(new BoolSetting("Infect Trees", true));
	public final BoolSetting skipChests = add(new BoolSetting("Skip Chests & Machines", true));
	public final BoolSetting particles = add(new BoolSetting("Purple Particles", true));

	private static final DustParticleOptions DUST = new DustParticleOptions(0x9B30FF, 1.3f);

	/** A block waiting to be infected. Lower priority = sooner. */
	private record Node(int x, int y, int z, int depth, int seed, double priority) {
	}

	private final PriorityQueue<Node> frontier = new PriorityQueue<>((a, b) -> Double.compare(a.priority, b.priority));
	private final Set<Long> seen = new HashSet<>();
	private final List<BlockPos> seeds = new ArrayList<>();
	private BlockPos pending, pendingAlt;
	private Block pendingBlock;
	private int pendingTicks, infected, maxReached;
	private long noiseSeed = System.nanoTime();

	Infection() {
		super("infection", "Infection", "Place the seed block (Crying Obsidian) and the land around it gets infected purple and black, spreading up to 100 blocks", Category.GOD);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	// =====================================================================
	// Starting: you place the seed block
	// =====================================================================

	private boolean isSeedItem(net.minecraft.world.item.ItemStack st) {
		if (!(st.getItem() instanceof BlockItem bi)) return false;
		String id = BuiltInRegistries.BLOCK.getKey(bi.getBlock()).getPath();
		return switch (seed.index()) {
			case 0 -> id.equals("crying_obsidian");
			case 1 -> id.equals("purple_concrete");
			case 2 -> id.equals("black_concrete");
			case 3 -> id.equals("sculk_catalyst");
			default -> true;
		};
	}

	/** Called when you right-click a block. Never blocks the click: the seed still gets placed normally. */
	public void onPlace(Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
		if (!isEnabled() || isLocked()) return;
		var st = player.getItemInHand(hand);
		if (!isSeedItem(st)) return;
		pending = hit.getBlockPos().relative(hit.getDirection());
		pendingAlt = hit.getBlockPos(); // placing into grass / snow replaces that block instead
		pendingBlock = ((BlockItem) st.getItem()).getBlock();
		pendingTicks = 30;
	}

	private void start(Minecraft mc, BlockPos at) {
		if (seeds.isEmpty()) {
			Undo.begin("Infection");
			infected = 0;
			maxReached = 0;
			noiseSeed = System.nanoTime();
		}
		seeds.add(at.immutable());
		int idx = seeds.size() - 1;
		seen.add(at.asLong());
		// the blocks touching the seed are the first to get infected
		for (Direction d : Direction.values()) addNode(mc, at.relative(d), 1, idx);
		SlayerClient.toast("⚡ Infection", "It's spreading... (up to " + radius.intValue() + " blocks)", Toasts.Kind.ON);
		if (particles.value) burst(mc, at, 30);
	}

	// =====================================================================
	// Spreading
	// =====================================================================

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || isLocked()) return;

		// did the seed get placed?
		if (pending != null) {
			BlockPos at = mc.level.getBlockState(pending).getBlock() == pendingBlock ? pending
					: mc.level.getBlockState(pendingAlt).getBlock() == pendingBlock ? pendingAlt : null;
			if (at != null) {
				start(mc, at);
				pending = null;
			} else if (--pendingTicks <= 0) pending = null;
		}
		if (frontier.isEmpty()) return;

		OpCommands.setRate(Math.min(100, speed.intValue() + 5));
		int budget = speed.intValue();
		while (budget > 0 && !frontier.isEmpty()) {
			if (infected >= maxBlocks.intValue()) {
				finish("Reached the Max Blocks limit (" + infected + ")");
				return;
			}
			Node n = frontier.poll();
			BlockPos pos = new BlockPos(n.x, n.y, n.z);
			BlockState st = mc.level.getBlockState(pos);
			if (!infectable(mc, pos, st)) continue;
			// turn it
			Undo.remember(mc, pos);
			OpCommands.queue("setblock " + n.x + " " + n.y + " " + n.z + " " + pick(n.x, n.y, n.z, n.depth));
			infected++;
			budget--;
			int dist = (int) Math.sqrt(pos.distSqr(seeds.get(n.seed)));
			maxReached = Math.max(maxReached, dist);
			if (particles.value && p.distanceToSqr(n.x, n.y, n.z) < 64 * 64 && infected % 3 == 0) burst(mc, pos, 2);
			// plants on top die
			if (killPlants.value) {
				BlockPos up = pos.above();
				BlockState us = mc.level.getBlockState(up);
				if (!us.isAir() && us.canBeReplaced() && us.getFluidState().isEmpty() && seen.add(up.asLong())) {
					Undo.remember(mc, up);
					OpCommands.queue("setblock " + up.getX() + " " + up.getY() + " " + up.getZ() + " minecraft:air");
				}
			}
			// spread to neighbours (diagonals too, so it climbs hills and creeps around corners)
			for (int dx = -1; dx <= 1; dx++)
				for (int dy = -1; dy <= 1; dy++)
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dy == 0 && dz == 0) continue;
						addNode(mc, pos.offset(dx, dy, dz), n.depth, n.seed);
					}
		}
		if (p.tickCount % 10 == 0)
			mc.gui.hud.setOverlayMessage(Component.literal("§5☣ §fInfection: §d" + infected + "§f blocks • §d"
					+ maxReached + "§7/" + radius.intValue() + "§f blocks out"), false);
		if (frontier.isEmpty()) finish("Done - " + infected + " blocks infected");
	}

	private void addNode(Minecraft mc, BlockPos pos, int parentDepth, int seedIdx) {
		long key = pos.asLong();
		if (seen.contains(key)) return;
		BlockPos center = seeds.get(seedIdx);
		double dist = Math.sqrt(pos.distSqr(center));
		if (dist > radius.value) return;
		if (!mc.level.hasChunkAt(pos)) return;
		BlockState st = mc.level.getBlockState(pos);
		if (!infectable(mc, pos, st)) return;
		// how deep is it? blocks touching air are the surface (depth 1)
		int d = exposed(mc, pos) ? 1 : parentDepth + 1;
		if (d > depth.intValue()) return;
		seen.add(key);
		// spreads roughly in a circle, with random "tendrils" so it looks alive
		double wobble = noise(pos.getX(), pos.getY(), pos.getZ()) * 9 + Math.random() * 3;
		frontier.add(new Node(pos.getX(), pos.getY(), pos.getZ(), d, seedIdx, dist + wobble));
	}

	private boolean infectable(Minecraft mc, BlockPos pos, BlockState st) {
		if (st.isAir() || !st.getFluidState().isEmpty()) return false;
		if (st.getDestroySpeed(mc.level, pos) < 0) return false; // bedrock, barriers, portals...
		if (isInfectedBlock(st.getBlock()) && st.getBlock() != Blocks.AIR) return false;
		if (skipChests.value && st.hasBlockEntity()) return false;
		boolean leaf = st.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock;
		if (leaf) return leaves.value;
		if (st.is(net.minecraft.tags.BlockTags.LOGS)) return leaves.value;
		// only full blocks (not flowers, torches, rails, slabs...)
		return st.isCollisionShapeFullBlock(mc.level, pos);
	}

	private static boolean exposed(Minecraft mc, BlockPos pos) {
		for (Direction d : Direction.values()) {
			BlockState n = mc.level.getBlockState(pos.relative(d));
			if (n.isAir() || !n.isCollisionShapeFullBlock(mc.level, pos.relative(d))) return true;
		}
		return false;
	}

	// =====================================================================
	// Looks
	// =====================================================================

	private static final String[][] PALETTES = {
			// Purple & Black
			{"purple_concrete", "purple_concrete", "black_concrete", "black_concrete", "crying_obsidian", "obsidian", "purple_terracotta", "black_terracotta", "amethyst_block"},
			// Dark Void
			{"black_concrete", "black_concrete", "obsidian", "obsidian", "crying_obsidian", "crying_obsidian", "purple_concrete", "blackstone", "black_concrete_powder"},
			// Sculk Rot
			{"sculk", "sculk", "sculk", "black_concrete", "purple_concrete", "crying_obsidian", "sculk", "black_terracotta", "deepslate_tiles"},
			// Amethyst Crystal
			{"amethyst_block", "amethyst_block", "purple_stained_glass", "crying_obsidian", "black_concrete", "purple_concrete", "obsidian", "amethyst_block", "purpur_block"}};

	private static final Set<String> ALL_INFECTED = new HashSet<>();

	static {
		for (String[] pal : PALETTES) for (String s : pal) ALL_INFECTED.add(s);
	}

	private static boolean isInfectedBlock(Block b) {
		return ALL_INFECTED.contains(BuiltInRegistries.BLOCK.getKey(b).getPath());
	}

	/** Patches of colour (not random noise), with deeper blocks a bit darker. */
	private String pick(int x, int y, int z, int d) {
		String[] pal = PALETTES[palette.index()];
		double cluster = noise(x >> 2, y >> 2, z >> 2);
		int i = Math.random() < 0.7 ? (int) (cluster * pal.length) : (int) (Math.random() * pal.length);
		i = Math.max(0, Math.min(pal.length - 1, i));
		String b = pal[i];
		// glass deeper than the surface would look odd: use black there
		if (d > 1 && b.contains("glass")) b = "black_concrete";
		return "minecraft:" + b;
	}

	/** Smooth-ish 0..1 value from a position (same input = same output). */
	private double noise(int x, int y, int z) {
		long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L ^ noiseSeed;
		h ^= (h >>> 13);
		h *= 0x5bd1e995L;
		h ^= (h >>> 15);
		return (h & 0xFFFF) / 65535.0;
	}

	private static void burst(Minecraft mc, BlockPos pos, int n) {
		for (int i = 0; i < n; i++)
			mc.level.addParticle(DUST, pos.getX() + Math.random(), pos.getY() + 1.05, pos.getZ() + Math.random(), 0, 0.04, 0);
	}

	// =====================================================================

	private void finish(String why) {
		SlayerClient.toast("⚡ Infection", why + "  •  Undo puts it back", Toasts.Kind.INFO);
		frontier.clear();
		seen.clear();
		seeds.clear();
	}

	@Override
	public void onDisable(Minecraft mc) {
		if (!frontier.isEmpty()) {
			SlayerClient.toast("⚡ Infection", "Stopped at " + infected + " blocks", Toasts.Kind.OFF);
			OpCommands.clear();
		}
		frontier.clear();
		seen.clear();
		seeds.clear();
		pending = null;
	}
}
