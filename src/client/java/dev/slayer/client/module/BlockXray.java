package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Block X-Ray: outlines every block of the type you pick, seen through walls.
 * Same rule as ESP: singleplayer, Reliable Client servers and servers where you're op.
 */
public class BlockXray extends Module {
	static final String LOOK = "Block I'm Looking At";
	private static final Map<String, Set<Block>> TABLE = new LinkedHashMap<>();

	static {
		// special finds first
		TABLE.put("End Portal Frames", Set.of(net.minecraft.world.level.block.Blocks.END_PORTAL_FRAME));
		// chests, trapped chests and every copper chest (all oxidized / waxed kinds)
		Set<Block> chests = new java.util.HashSet<>();
		for (Block b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
			String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
			if (id.equals("chest") || id.equals("trapped_chest") || id.endsWith("copper_chest")) chests.add(b);
		}
		TABLE.put("Chests", chests);
		TABLE.putAll(OreMiner.ORES);
		TABLE.putAll(OreMiner.BlockMiner.BLOCKS);
	}

	public final ModeSetting block;
	public final ModeSetting color = add(ModeSetting.of("Outline Colour", "Purple", "Yellow", "Red", "Green", "Aqua", "White", "Block's Own Colour"));
	public final SliderSetting radius = add(new SliderSetting("Radius", 32, 8, 64, 8));
	public final SliderSetting maxShown = add(new SliderSetting("Max Outlines", 500, 50, 2000, 50));
	public final BoolSetting fill = add(new BoolSetting("Fill Boxes", true));
	public final BoolSetting tracers = add(new BoolSetting("Tracer Lines", false));
	public final BoolSetting nearestTracer = add(new BoolSetting("Line To Nearest Only", true));
	public final BoolSetting count = add(new BoolSetting("Show Count", true));

	private final List<BlockPos> found = new ArrayList<>();
	private Block looked;
	private int scanTimer;

	BlockXray() {
		super("block_xray", "Block X-Ray", "Outlines the block you pick through walls (your own worlds / servers you're op on)", Category.VISUAL);
		this.serverSide = true;
		this.opOn = new String[0];
		List<String> options = new ArrayList<>();
		options.add(LOOK);
		options.addAll(TABLE.keySet());
		block = add(new ModeSetting("Block", "Diamond", () -> options));
	}

	@Override
	public void onEnable(Minecraft mc) {
		looked = null;
		scanTimer = 0;
	}

	@Override
	public void onDisable(Minecraft mc) {
		found.clear();
	}

	private Set<Block> wanted(Minecraft mc) {
		if (block.value.equals(LOOK)) {
			if (looked == null && mc.hitResult instanceof BlockHitResult bhr && mc.hitResult.getType() == HitResult.Type.BLOCK)
				looked = mc.level.getBlockState(bhr.getBlockPos()).getBlock();
			return looked == null ? Set.of() : Set.of(looked);
		}
		looked = null;
		return TABLE.getOrDefault(block.value, Set.of());
	}

	private int colour(Minecraft mc, BlockPos pos) {
		return switch (color.value) {
			case "Yellow" -> 0xFFFFD84D;
			case "Red" -> 0xFFFF4D4D;
			case "Green" -> 0xFF5CFF7A;
			case "Aqua" -> 0xFF4DE8FF;
			case "White" -> 0xFFFFFFFF;
			case "Block's Own Colour" -> 0xFF000000 | mc.level.getBlockState(pos).getMapColor(mc.level, pos).col;
			default -> 0xFFC77DFF;
		};
	}

	@Override
	public void onTick(Minecraft mc) {
		var me = mc.player;
		if (me == null || mc.level == null || isLocked()) return;
		Set<Block> want = wanted(mc);
		if (want.isEmpty()) {
			if (block.value.equals(LOOK)) mc.gui.hud.setOverlayMessage(Component.literal("§5◈ §fBlock X-Ray: §dlook at a block to search for it"), false);
			return;
		}
		if (--scanTimer <= 0) {
			scanTimer = 20;
			scan(mc, want);
		}
		Vec3 eye = me.getEyePosition().add(me.getLookAngle().scale(0.6));
		for (int i = 0; i < found.size(); i++) {
			BlockPos b = found.get(i);
			int col = colour(mc, b);
			GizmoStyle style = fill.value ? GizmoStyle.strokeAndFill(col, 2.0f, (col & 0x00FFFFFF) | 0x30000000) : GizmoStyle.stroke(col, 2.0f);
			Gizmos.cuboid(b, style).setAlwaysOnTop();
			if (tracers.value && (!nearestTracer.value || i == 0)) Gizmos.line(eye, Vec3.atCenterOf(b), col, 1.5f).setAlwaysOnTop();
		}
		if (count.value) {
			String what = block.value.equals(LOOK) ? looked.getName().getString() : block.value;
			String near = found.isEmpty() ? "" : String.format(" §7(nearest %.0fm)", Math.sqrt(found.get(0).distToCenterSqr(me.position())));
			if (block.value.equals("End Portal Frames") && !found.isEmpty()) {
				// how many already have an Eye of Ender in them (12 = the portal is complete)
				long eyes = found.stream().filter(b -> {
					var st = mc.level.getBlockState(b);
					return st.hasProperty(net.minecraft.world.level.block.EndPortalFrameBlock.HAS_EYE) && st.getValue(net.minecraft.world.level.block.EndPortalFrameBlock.HAS_EYE);
				}).count();
				near += " §5◉ §f" + eyes + "/" + found.size() + " have eyes";
			}
			mc.gui.hud.setOverlayMessage(Component.literal("§5◈ §f" + what + ": §d" + found.size() + "§f found" + near), false);
		}
	}

	private void scan(Minecraft mc, Set<Block> want) {
		found.clear();
		BlockPos c = mc.player.blockPosition();
		int r = radius.intValue();
		int minY = Math.max(mc.level.getMinY(), c.getY() - r), maxY = Math.min(mc.level.getMaxY(), c.getY() + r);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = c.getX() - r; x <= c.getX() + r; x++) {
			for (int z = c.getZ() - r; z <= c.getZ() + r; z++) {
				if (!mc.level.hasChunk(x >> 4, z >> 4)) continue;
				for (int y = minY; y <= maxY; y++) {
					m.set(x, y, z);
					if (want.contains(mc.level.getBlockState(m).getBlock())) found.add(m.immutable());
				}
			}
		}
		found.sort(Comparator.comparingDouble(b -> b.distSqr(c)));
		int max = maxShown.intValue();
		if (found.size() > max) found.subList(max, found.size()).clear();
	}
}
