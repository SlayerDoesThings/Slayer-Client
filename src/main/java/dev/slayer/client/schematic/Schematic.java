package dev.slayer.client.schematic;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A loaded schematic. Supports:
 * - .nbt   vanilla structure files (saved with a Structure Block)
 * - .schem WorldEdit / Sponge schematics (version 2 and 3)
 * Files go in the "schematics" folder inside .minecraft (and on a server, the server folder).
 */
public final class Schematic {
	public record Entry(BlockPos pos, BlockState state) {
	}

	public final String name;
	public final int sizeX, sizeY, sizeZ;
	public final List<Entry> blocks;

	private Schematic(String name, int sx, int sy, int sz, List<Entry> blocks) {
		this.name = name;
		this.sizeX = sx;
		this.sizeY = sy;
		this.sizeZ = sz;
		this.blocks = blocks;
	}

	public static boolean isSchematicFile(Path p) {
		String n = p.getFileName().toString().toLowerCase();
		return n.endsWith(".nbt") || n.endsWith(".schem") || n.endsWith(".litematic");
	}

	/** File names in the folder, sorted. Creates the folder if missing. */
	public static List<String> listFiles(Path folder) {
		List<String> out = new ArrayList<>();
		try {
			Files.createDirectories(folder);
			try (Stream<Path> s = Files.list(folder)) {
				s.filter(Files::isRegularFile).filter(Schematic::isSchematicFile)
						.map(p -> p.getFileName().toString()).sorted(String.CASE_INSENSITIVE_ORDER).forEach(out::add);
			}
		} catch (IOException ignored) {
		}
		return out;
	}

	public static Schematic load(Path file, HolderLookup<Block> blocks) throws IOException {
		CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
		String name = file.getFileName().toString();
		if (name.toLowerCase().endsWith(".schem")) return loadSponge(name, root, blocks);
		if (name.toLowerCase().endsWith(".litematic")) return loadLitematic(name, root, blocks);
		return loadStructure(name, root, blocks);
	}

	// ---------------- vanilla structure (.nbt) ----------------
	private static Schematic loadStructure(String name, CompoundTag root, HolderLookup<Block> lookup) {
		ListTag size = root.getListOrEmpty("size");
		int sx = size.getIntOr(0, 0), sy = size.getIntOr(1, 0), sz = size.getIntOr(2, 0);

		ListTag paletteTag = root.getListOrEmpty("palette");
		if (paletteTag.size() == 0) {
			ListTag palettes = root.getListOrEmpty("palettes");
			if (palettes.size() > 0 && palettes.get(0) instanceof ListTag first) paletteTag = first;
		}
		BlockState[] palette = new BlockState[paletteTag.size()];
		for (int i = 0; i < palette.length; i++) {
			palette[i] = NbtUtils.readBlockState(lookup, paletteTag.getCompoundOrEmpty(i));
		}

		List<Entry> out = new ArrayList<>();
		ListTag blocks = root.getListOrEmpty("blocks");
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompoundOrEmpty(i);
			int idx = b.getIntOr("state", -1);
			if (idx < 0 || idx >= palette.length) continue;
			BlockState st = palette[idx];
			if (st.isAir() || st.is(Blocks.STRUCTURE_VOID)) continue;
			ListTag pos = b.getListOrEmpty("pos");
			out.add(new Entry(new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), st));
		}
		return new Schematic(name, sx, sy, sz, out);
	}

	// ---------------- Sponge / WorldEdit (.schem) ----------------
	private static Schematic loadSponge(String name, CompoundTag root, HolderLookup<Block> lookup) {
		CompoundTag s = root.contains("Schematic") ? root.getCompoundOrEmpty("Schematic") : root;
		int w = s.getShortOr("Width", (short) 0) & 0xFFFF;
		int h = s.getShortOr("Height", (short) 0) & 0xFFFF;
		int l = s.getShortOr("Length", (short) 0) & 0xFFFF;

		// v3 keeps palette + data inside "Blocks", v2 at the top level
		CompoundTag container = s.contains("Blocks") ? s.getCompoundOrEmpty("Blocks") : s;
		CompoundTag paletteTag = container.getCompoundOrEmpty("Palette");
		byte[] data = container.getByteArray(s.contains("Blocks") ? "Data" : "BlockData").orElse(new byte[0]);

		int max = 0;
		for (String key : paletteTag.keySet()) max = Math.max(max, paletteTag.getIntOr(key, 0));
		BlockState[] palette = new BlockState[max + 1];
		for (String key : paletteTag.keySet()) {
			BlockState st;
			try {
				st = BlockStateParser.parseForBlock(lookup, key, false).blockState();
			} catch (Exception e) {
				st = Blocks.AIR.defaultBlockState();
			}
			palette[paletteTag.getIntOr(key, 0)] = st;
		}

		List<Entry> out = new ArrayList<>();
		int index = 0, i = 0;
		while (i < data.length) {
			int value = 0, shift = 0, b;
			do {
				b = data[i++];
				value |= (b & 0x7F) << shift;
				shift += 7;
			} while ((b & 0x80) != 0 && i < data.length);
			int y = index / (w * l);
			int rem = index % (w * l);
			int z = rem / w, x = rem % w;
			index++;
			if (value < 0 || value >= palette.length || palette[value] == null) continue;
			BlockState st = palette[value];
			if (st.isAir() || st.is(Blocks.STRUCTURE_VOID)) continue;
			out.add(new Entry(new BlockPos(x, y, z), st));
		}
		return new Schematic(name, w, h, l, out);
	}

	// ---------------- Litematica (.litematic) ----------------
	private static Schematic loadLitematic(String name, CompoundTag root, HolderLookup<Block> lookup) {
		CompoundTag regions = root.getCompoundOrEmpty("Regions");
		record Placed(int x, int y, int z, BlockState st) {
		}
		List<Placed> all = new ArrayList<>();
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

		for (String key : regions.keySet()) {
			CompoundTag r = regions.getCompoundOrEmpty(key);
			CompoundTag pos = r.getCompoundOrEmpty("Position");
			CompoundTag size = r.getCompoundOrEmpty("Size");
			int sx = size.getIntOr("x", 0), sy = size.getIntOr("y", 0), sz = size.getIntOr("z", 0);
			// negative sizes mean the region grows the other way from its position
			int ox = pos.getIntOr("x", 0) + (sx < 0 ? sx + 1 : 0);
			int oy = pos.getIntOr("y", 0) + (sy < 0 ? sy + 1 : 0);
			int oz = pos.getIntOr("z", 0) + (sz < 0 ? sz + 1 : 0);
			sx = Math.abs(sx);
			sy = Math.abs(sy);
			sz = Math.abs(sz);
			if (sx == 0 || sy == 0 || sz == 0) continue;

			ListTag paletteTag = r.getListOrEmpty("BlockStatePalette");
			BlockState[] palette = new BlockState[paletteTag.size()];
			for (int i = 0; i < palette.length; i++) palette[i] = NbtUtils.readBlockState(lookup, paletteTag.getCompoundOrEmpty(i));
			long[] data = r.getLongArray("BlockStates").orElse(new long[0]);
			int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, palette.length - 1)));
			long mask = (1L << bits) - 1;
			long volume = (long) sx * sy * sz;

			for (long index = 0; index < volume; index++) {
				long bitStart = index * bits;
				int longIndex = (int) (bitStart >> 6);
				int offset = (int) (bitStart & 63);
				if (longIndex >= data.length) break;
				long value = data[longIndex] >>> offset;
				if (offset + bits > 64 && longIndex + 1 < data.length) value |= data[longIndex + 1] << (64 - offset);
				int id = (int) (value & mask);
				if (id <= 0 || id >= palette.length) continue; // 0 is air
				BlockState st = palette[id];
				if (st.isAir() || st.is(Blocks.STRUCTURE_VOID)) continue;
				int x = (int) (index % sx);
				int z = (int) ((index / sx) % sz);
				int y = (int) (index / ((long) sx * sz));
				int wx = ox + x, wy = oy + y, wz = oz + z;
				all.add(new Placed(wx, wy, wz, st));
				minX = Math.min(minX, wx);
				minY = Math.min(minY, wy);
				minZ = Math.min(minZ, wz);
				maxX = Math.max(maxX, wx);
				maxY = Math.max(maxY, wy);
				maxZ = Math.max(maxZ, wz);
			}
		}
		List<Entry> out = new ArrayList<>();
		if (all.isEmpty()) return new Schematic(name, 0, 0, 0, out);
		for (Placed p : all) out.add(new Entry(new BlockPos(p.x() - minX, p.y() - minY, p.z() - minZ), p.st()));
		return new Schematic(name, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1, out);
	}

	// ---------------- placing ----------------
	public static Rotation rotation(int quarterTurns) {
		return switch (Math.floorMod(quarterTurns, 4)) {
			case 1 -> Rotation.CLOCKWISE_90;
			case 2 -> Rotation.CLOCKWISE_180;
			case 3 -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	/** World position of a schematic block placed with its corner at origin. */
	public static BlockPos worldPos(BlockPos origin, BlockPos local, Rotation rot) {
		return origin.offset(local.rotate(rot));
	}
}
