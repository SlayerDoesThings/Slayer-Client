package dev.slayer.client.module;

import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Auto Torch: places a torch from your hotbar whenever it gets too dark around you,
 * so torches end up evenly spaced (every N blocks). Spacing 12 = the fewest torches that still stop mobs spawning.
 */
public class AutoTorch extends Module {
	public final ModeSetting mode = add(ModeSetting.of("Mode", "Light Up Area", "As I Walk"));
	public final SliderSetting spacing = add(new SliderSetting("Torch Spacing (blocks)", 6, 3, 12, 1));
	public final SliderSetting areaRadius = add(new SliderSetting("Area Radius", 16, 4, 32, 2));
	public final SliderSetting perTick = add(new SliderSetting("Torches Per Tick", 4, 1, 10, 1));
	public final ModeSetting torch = add(ModeSetting.of("Torch", "Any", "Torch", "Soul Torch", "Copper Torch"));
	public final BoolSetting skipSky = add(new BoolSetting("Skip Open Sky (only caves & inside)", true));
	public final BoolSetting walls = add(new BoolSetting("Use Walls If No Floor", true));
	public final BoolSetting switchBack = add(new BoolSetting("Switch Back", true));
	public final BoolSetting showSpots = add(new BoolSetting("Show Dark Spots Too", false));

	private int cooldown, placed;

	AutoTorch() {
		super("auto_torch", "Auto Torch", "Places torches evenly as you walk (every N blocks) so caves and bases stay lit", Category.UTILITY);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	@Override
	public void onEnable(Minecraft mc) {
		placed = 0;
	}

	private boolean isTorch(net.minecraft.world.item.ItemStack st) {
		return switch (torch.index()) {
			case 1 -> st.is(Items.TORCH);
			case 2 -> st.is(Items.SOUL_TORCH);
			case 3 -> st.is(Items.COPPER_TORCH);
			default -> st.is(Items.TORCH) || st.is(Items.SOUL_TORCH) || st.is(Items.COPPER_TORCH);
		};
	}

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || mc.gameMode == null || isLocked()) return;
		if (showSpots.value && !Modules.DARK_SPOTS.isEnabled()) DarkSpots.draw(mc, 12, Modules.DARK_SPOTS);
		if (mc.gui.screen() != null || p.isSpectator() || --cooldown > 0) return;
		cooldown = 3;
		if (mode.index() == 0) {
			lightArea(mc);
			return;
		}

		// a torch gives light 14 and it drops by 1 per block: light under (14 - spacing) here = time for a new torch
		BlockPos feet = p.blockPosition();
		int need = 14 - spacing.intValue();
		if (mc.level.getBrightness(LightLayer.BLOCK, feet) >= need) return;
		if (skipSky.value && mc.level.getBrightness(LightLayer.SKY, feet) >= 8) return;

		int slot = -1;
		var inv = p.getInventory();
		for (int i = 0; i < 9; i++) if (isTorch(inv.getItem(i))) { slot = i; break; }
		if (slot < 0) {
			if (p.tickCount % 100 == 0) mc.gui.hud.setOverlayMessage(Component.literal("§eAuto Torch: no torches in your hotbar"), false);
			return;
		}

		BlockHitResult hit = findSpot(mc, feet);
		if (hit == null) return;
		int prev = inv.getSelectedSlot();
		inv.setSelectedSlot(slot);
		if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit).consumesAction()) {
			p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			placed++;
			cooldown = 8;
		}
		if (switchBack.value) inv.setSelectedSlot(prev);
	}

	// =====================================================================
	// Light Up Area: every dark spot in the radius gets lit, several torches at once
	// =====================================================================

	private void lightArea(Minecraft mc) {
		var p = mc.player;
		var lvl = mc.level;
		int r = areaRadius.intValue();
		boolean op = dev.slayer.client.SlayerClient.isOperator();
		BlockPos c = p.blockPosition();
		Vec3 eye = p.getEyePosition();

		// 1. every floor spot where mobs could spawn (no block light)
		List<BlockPos> dark = new ArrayList<>();
		var m = new BlockPos.MutableBlockPos();
		for (int dy = -6; dy <= 6; dy++)
			for (int dx = -r; dx <= r; dx++)
				for (int dz = -r; dz <= r; dz++) {
					m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
					if (!lvl.getBlockState(m).isAir()) continue;
					BlockPos below = m.below();
					if (!lvl.getBlockState(below).isFaceSturdy(lvl, below, Direction.UP)) continue;
					if (dev.slayer.client.tools.Interactables.is(lvl, below)) continue;
					if (lvl.getBrightness(LightLayer.BLOCK, m) > 0) continue;
					if (skipSky.value && lvl.getBrightness(LightLayer.SKY, m) >= 8) continue;
					// without op we can only reach close spots
					if (!op && Vec3.atBottomCenterOf(m).distanceTo(eye) > 4.3) continue;
					dark.add(m.immutable());
				}
		if (dark.isEmpty()) {
			if (p.tickCount % 40 == 0) mc.gui.hud.setOverlayMessage(Component.literal("§a✔ §fAuto Torch: all lit up here §7(" + placed + " placed)"), false);
			return;
		}

		// 2. pick torch spots: closest dark spot first, then skip everything that torch will light (spacing apart)
		dark.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(c)));
		List<BlockPos> torches = new ArrayList<>();
		int sp = spacing.intValue();
		for (BlockPos d : dark) {
			boolean covered = false;
			for (BlockPos t : torches) if (t.distManhattan(d) <= sp) { covered = true; break; }
			if (!covered) torches.add(d);
			if (torches.size() >= perTick.intValue()) break;
		}

		// 3. place them
		String torchId = switch (torch.index()) {
			case 2 -> "minecraft:soul_torch";
			case 3 -> "minecraft:copper_torch";
			default -> "minecraft:torch";
		};
		int slot = -1;
		var inv = p.getInventory();
		for (int i = 0; i < 9; i++) if (isTorch(inv.getItem(i))) { slot = i; break; }
		if (slot < 0 && !op) {
			if (p.tickCount % 60 == 0) mc.gui.hud.setOverlayMessage(Component.literal("§eAuto Torch: no torches in your hotbar"), false);
			return;
		}
		int prev = inv.getSelectedSlot();
		for (BlockPos t : torches) {
			boolean close = Vec3.atBottomCenterOf(t).distanceTo(eye) <= 4.3;
			if (close && slot >= 0) {
				// real torch from your hotbar
				inv.setSelectedSlot(slot);
				BlockHitResult hit = new BlockHitResult(new Vec3(t.getX() + 0.5, t.getY(), t.getZ() + 0.5), Direction.UP, t.below(), false);
				if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit).consumesAction()) placed++;
			} else if (op) {
				// op: far away spots (or no torches on you) get one by command
				OpCommands.send("setblock " + t.getX() + " " + t.getY() + " " + t.getZ() + " " + torchId + " keep");
				placed++;
			}
		}
		if (switchBack.value) inv.setSelectedSlot(prev);
		p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
		mc.gui.hud.setOverlayMessage(Component.literal("§6🔥 §fAuto Torch: §d" + dark.size() + "§f dark spots left • §d" + placed + "§f placed"), false);
		cooldown = 6; // let the light update before checking again
	}

	/** Best place for a torch near you: on the floor first (closest to where you stand), otherwise on a wall. */
	private BlockHitResult findSpot(Minecraft mc, BlockPos feet) {
		var lvl = mc.level;
		Vec3 eye = mc.player.getEyePosition();
		BlockHitResult best = null;
		double bestD = Double.MAX_VALUE;
		for (int dy = -1; dy <= 1; dy++)
			for (int dx = -2; dx <= 2; dx++)
				for (int dz = -2; dz <= 2; dz++) {
					BlockPos spot = feet.offset(dx, dy, dz);
					BlockState here = lvl.getBlockState(spot);
					if (!here.isAir()) continue;
					BlockPos below = spot.below();
					if (!lvl.getBlockState(below).isFaceSturdy(lvl, below, Direction.UP)) continue;
					if (dev.slayer.client.tools.Interactables.is(lvl, below)) continue; // never click a crafting table, furnace...
					Vec3 aim = new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5);
					double d = aim.distanceTo(eye);
					if (d > 4.3) continue;
					// prefer right next to you (keeps the spacing even), not the block you're standing in
					double score = d + (dx == 0 && dz == 0 ? 0.6 : 0);
					if (score < bestD) {
						bestD = score;
						best = new BlockHitResult(aim, Direction.UP, below, false);
					}
				}
		if (best != null || !walls.value) return best;
		// no floor (ladder shaft, water...): stick it on a wall at head height
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos spot = feet.above();
			BlockPos wall = spot.relative(d);
			if (!lvl.getBlockState(spot).isAir() || !lvl.getBlockState(wall).isFaceSturdy(lvl, wall, d.getOpposite())) continue;
			if (dev.slayer.client.tools.Interactables.is(lvl, wall)) continue;
			Vec3 aim = Vec3.atCenterOf(wall).add(-d.getStepX() * 0.5, 0, -d.getStepZ() * 0.5);
			return new BlockHitResult(aim, d.getOpposite(), wall, false);
		}
		return null;
	}

	// =====================================================================

	/**
	 * Dark Spots: shows every floor block near you where mobs can spawn.
	 * Red = dark (mobs can spawn any time), yellow = only dark at night (open sky).
	 */
	public static class DarkSpots extends Module {
		public final SliderSetting radius = add(new SliderSetting("Radius", 16, 4, 32, 2));
		public final BoolSetting night = add(new BoolSetting("Show Night-Only Spots (yellow)", true));
		public final SliderSetting max = add(new SliderSetting("Max Shown", 1500, 200, 4000, 100));

		private static final List<long[]> SPOTS = new ArrayList<>(); // {pos, yellow?1:0}
		private static int scanTimer;
		private static int lastRadius;

		DarkSpots() {
			super("dark_spots", "Dark Spots", "Shows where it's dark enough for mobs to spawn (red = always, yellow = at night)", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null || mc.level == null) return;
			draw(mc, radius.intValue(), this);
		}

		@Override
		public void onDisable(Minecraft mc) {
			SPOTS.clear();
		}

		static void draw(Minecraft mc, int r, DarkSpots s) {
			if (--scanTimer <= 0 || r != lastRadius) {
				scanTimer = 10;
				lastRadius = r;
				scan(mc, r, s.night.value, s.max.intValue());
			}
			for (long[] e : SPOTS) {
				BlockPos b = BlockPos.of(e[0]);
				int col = e[1] == 1 ? 0xFFFFD84D : 0xFFFF3B3B;
				AABB box = new AABB(b.getX() + 0.05, b.getY() + 0.01, b.getZ() + 0.05, b.getX() + 0.95, b.getY() + 0.04, b.getZ() + 0.95);
				Gizmos.cuboid(box, GizmoStyle.strokeAndFill(col, 1.0f, (col & 0x00FFFFFF) | 0x55000000));
			}
			if (mc.player.tickCount % 20 == 0 && s.isEnabled()) {
				long red = SPOTS.stream().filter(e -> e[1] == 0).count();
				if (red > 0) mc.gui.hud.setOverlayMessage(Component.literal("§c■ §f" + red + " dark spots nearby where mobs can spawn"), false);
			}
		}

		private static void scan(Minecraft mc, int r, boolean night, int max) {
			SPOTS.clear();
			var lvl = mc.level;
			BlockPos c = mc.player.blockPosition();
			var m = new BlockPos.MutableBlockPos();
			var below = new BlockPos.MutableBlockPos();
			for (int dy = -8; dy <= 8; dy++)
				for (int dx = -r; dx <= r; dx++)
					for (int dz = -r; dz <= r; dz++) {
						if (SPOTS.size() >= max) return;
						m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
						BlockState st = lvl.getBlockState(m);
						// mobs need air (or something see-through like grass) to stand in, on a solid floor
						if (!st.isAir() && !(st.canBeReplaced() && st.getFluidState().isEmpty())) continue;
						below.set(m.getX(), m.getY() - 1, m.getZ());
						BlockState fl = lvl.getBlockState(below);
						if (!fl.isFaceSturdy(lvl, below, Direction.UP) || fl.is(net.minecraft.world.level.block.Blocks.BEDROCK)) continue;
						if (lvl.getBrightness(LightLayer.BLOCK, m) > 0) continue; // any block light = no monster spawns
						boolean sky = lvl.getBrightness(LightLayer.SKY, m) > 7;
						if (sky && !night) continue;
						SPOTS.add(new long[]{m.asLong(), sky ? 1 : 0});
					}
		}
	}
}
