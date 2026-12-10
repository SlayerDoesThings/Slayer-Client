package dev.slayer.client.schematic;

import dev.slayer.client.SlayerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Client side of schematics: file list, the loaded schematic and the ghost preview. */
public final class SchematicManager {
	/** Where the preview / build starts (the schematic's corner). */
	public static BlockPos origin;
	/** Quarter turns clockwise, 0-3. */
	public static int rotation;

	private static List<String> files = new ArrayList<>();
	private static Schematic loaded;
	private static String loadedName = "";
	private static String failedName = "";

	private static final int MAX_GIZMOS = 4000;

	private SchematicManager() {
	}

	public static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("schematics");
	}

	public static List<String> files() {
		return files;
	}

	public static void refresh() {
		files = Schematic.listFiles(folder());
		loadedName = "";
		failedName = "";
		loaded = null;
	}

	private static int refreshIn = -1;

	/** Re-read the folder in ~1 second (after the server saved a file). */
	public static void refreshLater() {
		refreshIn = 20;
	}

	public static void tick() {
		if (refreshIn >= 0 && --refreshIn < 0) {
			String keep = loadedName;
			files = Schematic.listFiles(folder());
			loadedName = keep;
		}
	}

	public static Schematic current() {
		return loaded;
	}

	/** Loads the file if it isn't the one already loaded. */
	public static void select(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (name == null || name.isEmpty() || mc.level == null) {
			loaded = null;
			return;
		}
		if (name.equals(loadedName) || name.equals(failedName)) return;
		try {
			loaded = Schematic.load(folder().resolve(name), mc.level.registryAccess().lookupOrThrow(Registries.BLOCK));
			loadedName = name;
			SlayerClient.chat("Loaded §d" + name + "§f (" + loaded.blocks.size() + " blocks, "
					+ loaded.sizeX + "x" + loaded.sizeY + "x" + loaded.sizeZ + ")");
		} catch (Exception e) {
			loaded = null;
			failedName = name;
			SlayerClient.chat("§cCould not read " + name + ": " + e.getMessage());
		}
	}

	/** What the preview shows (set from the Schematic module's settings). */
	public static final class View {
		/** 0 everything, 1 missing, 2 wrong, 3 missing + wrong */
		public int show = 3;
		/** 0 all layers, 1 only the current layer, 2 up to the current layer */
		public int layers;
		/** Layer counted from the bottom of the schematic (0 = lowest). */
		public int layer;
		/** Block id to show only (empty = all). */
		public String only = "";
		public int range = 32, maxBlocks = 6000;
		public float opacity = 0.35f;
		/** 0 filled + outline, 1 filled, 2 outline */
		public int style;
		public boolean blockColors = true, throughWalls, bounds = true;
	}

	public static final View VIEW = new View();
	public static final String ALL_BLOCKS = "(all blocks)";

	/** Block ids used by the loaded schematic, most-used first (for the "Only Block" setting). */
	public static List<String> materialNames() {
		List<String> out = new ArrayList<>();
		out.add(ALL_BLOCKS);
		for (var e : materials().entrySet()) out.add(e.getKey());
		return out;
	}

	private static java.util.Map<String, Integer> materialCache;
	private static Schematic materialFor;

	/** Count of each block in the loaded schematic (sorted, most-used first). */
	public static java.util.LinkedHashMap<String, Integer> materials() {
		java.util.LinkedHashMap<String, Integer> sorted = new java.util.LinkedHashMap<>();
		if (loaded == null) return sorted;
		if (materialFor != loaded) {
			java.util.Map<String, Integer> m = new java.util.HashMap<>();
			for (Schematic.Entry e : loaded.blocks) m.merge(id(e.state()), 1, Integer::sum);
			materialCache = m;
			materialFor = loaded;
		}
		materialCache.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> sorted.put(e.getKey(), e.getValue()));
		return sorted;
	}

	public static String id(BlockState st) {
		return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
	}

	/** Blocks still missing or wrong in the world, by block id. */
	public static java.util.LinkedHashMap<String, Integer> missing(Minecraft mc) {
		java.util.Map<String, Integer> m = new java.util.HashMap<>();
		if (loaded == null || origin == null || mc.level == null) return new java.util.LinkedHashMap<>();
		Rotation rot = Schematic.rotation(rotation);
		for (Schematic.Entry e : loaded.blocks) {
			BlockPos pos = Schematic.worldPos(origin, e.pos(), rot);
			BlockState want = e.state().rotate(rot);
			if (mc.level.getBlockState(pos).getBlock() != want.getBlock()) m.merge(id(want), 1, Integer::sum);
		}
		java.util.LinkedHashMap<String, Integer> sorted = new java.util.LinkedHashMap<>();
		m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> sorted.put(e.getKey(), e.getValue()));
		return sorted;
	}

	/** Called every client tick: queues see-through boxes for the blocks the View says to show. */
	public static void renderPreview(Minecraft mc) {
		View v = VIEW;
		if (loaded == null || origin == null || mc.level == null || mc.player == null) return;
		Rotation rot = Schematic.rotation(rotation);
		v.layer = Math.max(0, Math.min(loaded.sizeY - 1, v.layer));

		// outline of the whole schematic, plus the current layer when layers are on
		BlockPos far = Schematic.worldPos(origin, new BlockPos(loaded.sizeX - 1, loaded.sizeY - 1, loaded.sizeZ - 1), rot);
		double x1 = Math.min(origin.getX(), far.getX()), z1 = Math.min(origin.getZ(), far.getZ());
		double x2 = Math.max(origin.getX(), far.getX()) + 1, z2 = Math.max(origin.getZ(), far.getZ()) + 1;
		if (v.bounds) Gizmos.cuboid(new AABB(x1, origin.getY(), z1, x2, far.getY() + 1, z2), GizmoStyle.stroke(0xFFC77DFF, 2.0f));
		if (v.layers != 0) {
			int ly = origin.getY() + v.layer;
			Gizmos.cuboid(new AABB(x1, ly, z1, x2, ly + 1, z2), GizmoStyle.strokeAndFill(0xFFFFC14D, 2.0f, 0x10FFC14D));
		}

		double r2 = (double) v.range * v.range;
		BlockPos me = mc.player.blockPosition();
		int fillA = Math.max(8, Math.min(255, (int) (v.opacity * 255))) << 24;
		int lineA = Math.min(255, (int) (v.opacity * 255) + 70) << 24;
		boolean onlyAll = v.only == null || v.only.isEmpty() || v.only.equals(ALL_BLOCKS);
		int count = 0;
		for (Schematic.Entry e : loaded.blocks) {
			int ly = e.pos().getY();
			if (v.layers == 1 && ly != v.layer) continue;
			if (v.layers == 2 && ly > v.layer) continue;
			BlockState want = e.state().rotate(rot);
			if (!onlyAll && !id(want).equals(v.only)) continue;
			BlockPos pos = Schematic.worldPos(origin, e.pos(), rot);
			if (pos.distSqr(me) > r2) continue;
			BlockState have = mc.level.getBlockState(pos);
			boolean done = have.getBlock() == want.getBlock();
			boolean wrong = !done && !have.isAir() && !have.canBeReplaced();
			boolean missing = !done && !wrong;
			boolean show = switch (v.show) {
				case 0 -> true;
				case 1 -> missing;
				case 2 -> wrong;
				default -> missing || wrong;
			};
			if (!show) continue;
			int rgb;
			if (done) rgb = 0x40FF60;
			else if (wrong) rgb = 0xFF4060;
			else if (v.blockColors && want.getMapColor(mc.level, pos) != MapColor.NONE) rgb = want.getMapColor(mc.level, pos).col & 0xFFFFFF;
			else rgb = 0xB040FF;
			GizmoStyle style = switch (v.style) {
				case 1 -> GizmoStyle.fill(fillA | rgb);
				case 2 -> GizmoStyle.stroke(lineA | rgb, 1.5f);
				default -> GizmoStyle.strokeAndFill(lineA | (wrong ? 0xFF4060 : done ? 0x40FF60 : 0xB040FF), 1.0f, fillA | rgb);
			};
			var g = Gizmos.cuboid(pos, style);
			if (v.throughWalls) g.setAlwaysOnTop();
			if (++count >= v.maxBlocks) break;
		}
	}
}
