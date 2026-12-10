package dev.slayer.client.module;

import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Interactables;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Auto Place:
 * 1. Concrete: puts concrete powder into water next to you (it turns into concrete) and mines it back = a concrete farm.
 * 2. Blocks & Flowers: flowers / saplings / mushrooms get planted on every free spot around you,
 *    normal blocks fill the holes in the floor around you.
 */
public class AutoPlace extends Module {
	public final ModeSetting what = add(ModeSetting.of("Category", "Concrete Powder Into Water", "Blocks & Flowers"));
	public final SliderSetting perTick = add(new SliderSetting("Places Per Tick", 2, 1, 8, 1));
	public final BoolSetting mineBack = add(new BoolSetting("Concrete: Mine It Back", true));
	public final SliderSetting concreteSpacing = add(new SliderSetting("Concrete: Every N Blocks", 2, 1, 4, 1));
	public final SliderSetting depth = add(new SliderSetting("Concrete: Blocks Under Surface", 1, 1, 3, 1));
	public final SliderSetting spacing = add(new SliderSetting("Flowers: Spacing", 1, 1, 4, 1));
	public final BoolSetting switchBack = add(new BoolSetting("Switch Back", true));

	private BlockPos mining;
	private final java.util.ArrayDeque<BlockPos> toMine = new java.util.ArrayDeque<>();
	private Direction miningFace;
	private int made, prevSlot = -1, stuck;

	AutoPlace() {
		super("auto_place", "Auto Place", "Concrete powder into water (and mines it back), or plants flowers / fills floor holes with the block in your hand", Category.BUILD);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	@Override
	public void onEnable(Minecraft mc) {
		made = 0;
		mining = null;
	}

	@Override
	public void onDisable(Minecraft mc) {
		if (mining != null && mc.gameMode != null) mc.gameMode.stopDestroyBlock();
		mining = null;
		toMine.clear();
		restore(mc);
	}

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null || isLocked() || mc.gui.screen() != null) return;
		if (what.index() == 0) concrete(mc);
		else blocksAndFlowers(mc);
	}

	// =====================================================================
	// 1. Concrete powder -> concrete
	// =====================================================================

	private static boolean isPowder(ItemStack s) {
		return s.getItem() instanceof BlockItem bi && BuiltInRegistries.BLOCK.getKey(bi.getBlock()).getPath().endsWith("_concrete_powder");
	}

	private static boolean isConcrete(BlockState s) {
		String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
		return id.endsWith("_concrete") && !id.endsWith("_powder");
	}

	private void concrete(Minecraft mc) {
		var p = mc.player;
		var inv = p.getInventory();

		// mining the concrete we just made
		if (mining != null) {
			BlockState st = mc.level.getBlockState(mining);
			if (!isConcrete(st) || ++stuck > 200) {
				mining = null;
				stuck = 0;
				// next one we placed
				while (!toMine.isEmpty() && mining == null) {
					BlockPos n = toMine.poll();
					if (isConcrete(mc.level.getBlockState(n))) startMining(mc, n);
				}
				if (mining == null) restore(mc);
				return;
			} else {
				Gizmos.cuboid(mining, GizmoStyle.stroke(0xFFC77DFF, 2f));
				selectBest(mc, st);
				mc.gameMode.continueDestroyBlock(mining, miningFace);
				p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
				return;
			}
		}

		int powder = -1;
		for (int i = 0; i < 9; i++) if (isPowder(inv.getItem(i))) { powder = i; break; }
		if (powder < 0) {
			if (p.tickCount % 60 == 0) mc.gui.hud.setOverlayMessage(Component.literal("§eAuto Place: put concrete powder in your hotbar"), false);
			return;
		}

		List<BlockHitResult> spots = waterSpots(mc);
		if (spots.isEmpty()) {
			if (p.tickCount % 60 == 0) mc.gui.hud.setOverlayMessage(Component.literal("§eAuto Place: stand next to water"), false);
			return;
		}
		if (prevSlot < 0) prevSlot = inv.getSelectedSlot();
		inv.setSelectedSlot(powder);
		int n = perTick.intValue();
		for (int i = 0; i < Math.min(n, spots.size()); i++) {
			BlockHitResult hit = spots.get(i);
			if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit).consumesAction()) {
				p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
				made++;
				if (mineBack.value) toMine.add(hit.getBlockPos());
			}
		}
		if (mineBack.value && !toMine.isEmpty()) startMining(mc, toMine.poll());
		if (!mineBack.value && switchBack.value) restore(mc);
		mc.gui.hud.setOverlayMessage(Component.literal("§5■ §fAuto Place: §d" + made + "§f concrete made"), false);
	}

	private void startMining(Minecraft mc, BlockPos pos) {
		mining = pos.immutable();
		miningFace = Direction.getApproximateNearest(mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
		stuck = 0;
		selectBest(mc, mc.level.getBlockState(pos));
		mc.gameMode.startDestroyBlock(mining, miningFace);
	}

	/**
	 * Water spots for the powder: in a grid (every N blocks) so there's always water left between them,
	 * and N blocks under the water's surface. The powder goes straight into the water block.
	 */
	private List<BlockHitResult> waterSpots(Minecraft mc) {
		var lvl = mc.level;
		Vec3 eye = mc.player.getEyePosition();
		BlockPos c = mc.player.blockPosition();
		int every = concreteSpacing.intValue(), under = depth.intValue();
		List<BlockHitResult> out = new ArrayList<>();
		for (BlockPos w : BlockPos.betweenClosed(c.offset(-4, -4, -4), c.offset(4, 2, 4))) {
			if (Vec3.atCenterOf(w).distanceTo(eye) > 4.4) continue;
			if (every > 1 && (Math.floorMod(w.getX(), every) != 0 || Math.floorMod(w.getZ(), every) != 0)) continue;
			if (!isWater(mc, w)) continue;
			// exactly "under" blocks below the surface: water above it up to the surface, then no water
			boolean ok = true;
			for (int i = 1; i <= under; i++) if (!isWater(mc, w.above(i))) { ok = false; break; }
			if (!ok || isWater(mc, w.above(under + 1))) continue;
			if (w.equals(c) || w.equals(c.above())) continue; // not where you stand
			out.add(new BlockHitResult(Vec3.atCenterOf(w), Direction.UP, w.immutable(), false));
		}
		out.sort(Comparator.comparingDouble(h -> h.getLocation().distanceTo(eye)));
		return out;
	}

	private static boolean isWater(Minecraft mc, BlockPos pos) {
		return mc.level.getFluidState(pos).is(FluidTags.WATER) && mc.level.getBlockState(pos).canBeReplaced();
	}

	private static boolean touchesWater(Minecraft mc, BlockPos pos) {
		for (Direction d : Direction.values()) if (mc.level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) return true;
		return false;
	}

	// =====================================================================
	// 2. Blocks & flowers
	// =====================================================================

	private void blocksAndFlowers(Minecraft mc) {
		var p = mc.player;
		ItemStack held = p.getMainHandItem();
		if (!(held.getItem() instanceof BlockItem bi)) {
			if (p.tickCount % 60 == 0) mc.gui.hud.setOverlayMessage(Component.literal("§eAuto Place: hold a block, flower or sapling"), false);
			return;
		}
		Block block = bi.getBlock();
		BlockState want = block.defaultBlockState();
		var lvl = mc.level;
		Vec3 eye = p.getEyePosition();
		BlockPos c = p.blockPosition();
		// plants = anything that needs special ground (flowers, saplings, mushrooms, cactus, sugar cane...)
		boolean plant = !want.isCollisionShapeFullBlock(lvl, c) && !want.canSurvive(lvl, c.above(64));
		int sp = spacing.intValue();
		List<BlockHitResult> spots = new ArrayList<>();
		for (BlockPos a : BlockPos.betweenClosed(c.offset(-4, -2, -4), c.offset(4, 1, 4))) {
			if (Vec3.atCenterOf(a).distanceTo(eye) > 4.4) continue;
			BlockState here = lvl.getBlockState(a);
			if (!here.canBeReplaced() || !here.getFluidState().isEmpty()) continue;
			if (plant) {
				// every free spot the plant can grow on (with spacing)
				if (sp > 1 && (Math.floorMod(a.getX(), sp) != 0 || Math.floorMod(a.getZ(), sp) != 0)) continue;
				if (!want.canSurvive(lvl, a)) continue;
				BlockPos below = a.below();
				if (Interactables.is(lvl, below)) continue;
				spots.add(new BlockHitResult(new Vec3(a.getX() + 0.5, a.getY(), a.getZ() + 0.5), Direction.UP, below.immutable(), false));
			} else {
				// normal blocks: fill the holes in the floor around you (the layer you stand on)
				if (a.getY() != c.getY() - 1 || a.equals(c.below())) continue;
				for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
					BlockPos n = a.relative(d);
					BlockState ns = lvl.getBlockState(n);
					if (!ns.isFaceSturdy(lvl, n, d.getOpposite()) || Interactables.is(lvl, n, ns)) continue;
					Vec3 aim = Vec3.atCenterOf(n).add(-d.getStepX() * 0.5, -d.getStepY() * 0.5, -d.getStepZ() * 0.5);
					spots.add(new BlockHitResult(aim, d.getOpposite(), n.immutable(), false));
					break;
				}
			}
		}
		if (spots.isEmpty()) return;
		spots.sort(Comparator.comparingDouble(h -> h.getLocation().distanceTo(eye)));
		int placedNow = 0;
		for (BlockHitResult hit : spots) {
			if (placedNow >= perTick.intValue() || p.getMainHandItem().isEmpty()) break;
			if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit).consumesAction()) {
				placedNow++;
				made++;
			}
		}
		if (placedNow > 0) {
			p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			mc.gui.hud.setOverlayMessage(Component.literal("§5✿ §fAuto Place: §d" + made + "§f placed"
					+ (plant ? "" : " §7(filling floor holes)")), false);
		}
	}

	// =====================================================================

	private interface Test {
		boolean ok(BlockPos pos, BlockState st);
	}

	private static BlockPos findNear(Minecraft mc, Test t) {
		Vec3 eye = mc.player.getEyePosition();
		BlockPos c = mc.player.blockPosition();
		BlockPos best = null;
		double bd = 99;
		for (BlockPos b : BlockPos.betweenClosed(c.offset(-4, -3, -4), c.offset(4, 2, 4))) {
			double d = Vec3.atCenterOf(b).distanceTo(eye);
			if (d > 4.4 || d >= bd) continue;
			if (t.ok(b, mc.level.getBlockState(b))) {
				best = b.immutable();
				bd = d;
			}
		}
		return best;
	}

	/** Holds the best pickaxe from the hotbar while mining. */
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

	private void restore(Minecraft mc) {
		if (prevSlot >= 0 && switchBack.value && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
		prevSlot = -1;
	}
}
