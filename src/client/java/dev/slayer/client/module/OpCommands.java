package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Operator mode helpers: normal Minecraft commands for servers without Reliable Client
 * where you are op. Big jobs are split up and sent a few per tick.
 */
public final class OpCommands {
	private static final Deque<String> QUEUE = new ArrayDeque<>();
	/** /fill can change at most 32768 blocks per command. */
	private static final int MAX_FILL = 32768;

	private OpCommands() {
	}

	/** When the client last sent a command on its own (its chat feedback gets hidden). */
	private static long lastAutoCommand;

	/** Commands sent per tick (Auto Build sets this from its Build Speed). */
	private static int rate = 4;

	public static void setRate(int perTick) {
		rate = Math.max(1, Math.min(100, perTick));
	}

	public static void tick() {
		for (int i = 0; i < rate && !QUEUE.isEmpty(); i++) send(QUEUE.pollFirst());
		if (QUEUE.isEmpty()) rate = 4;
	}

	/** Sends a command whose "Teleported ..." / "Successfully filled ..." reply should not spam chat. */
	public static void send(String command) {
		lastAutoCommand = System.currentTimeMillis();
		SlayerClient.sendCommand(command);
	}

	/** Hides the server's replies to commands the client sent by itself. */
	public static boolean hideFeedback(String text) {
		if (System.currentTimeMillis() - lastAutoCommand > 2000) return false;
		return text.startsWith("Teleported ") || text.startsWith("Successfully filled ") || text.startsWith("No blocks were filled")
				|| text.startsWith("Applied effect ") || text.startsWith("Removed effect ") || text.startsWith("Removed every effect")
				|| text.startsWith("Set base value ") || text.startsWith("No entity was found") || text.startsWith("Gamerule ")
				|| text.startsWith("Successfully cloned") || text.startsWith("Summoned new") || text.startsWith("Applied ") || text.startsWith("Unlocked ") || text.startsWith("Removed ") || text.startsWith("Gave ") || text.startsWith("Changed the block") || text.startsWith("Could not set the block") || text.startsWith("Set the difficulty") || text.startsWith("Set own game mode") || text.startsWith("Modified entity data") || text.startsWith("Modified block data") || text.startsWith("Nothing changed") || text.startsWith("Dropped ");
	}

	public static void queue(String command) {
		QUEUE.add(command);
	}

	/** Progress shown above the hotbar while a big job runs. */
	public static void showProgress(net.minecraft.client.Minecraft mc) {
		if (QUEUE.size() > 20 && mc.player != null && mc.player.tickCount % 10 == 0)
			mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a75\u2692 \u00a7fWorking: \u00a7d" + QUEUE.size() + "\u00a7f commands left \u00a77(Stop Build to cancel)"), false);
	}

	public static int pending() {
		return QUEUE.size();
	}

	public static void clear() {
		QUEUE.clear();
	}

	/**
	 * Queues the given blocks using as few commands as possible: neighbouring blocks that are the same
	 * get merged into one /fill box (up to 32x32x32), lone blocks use /setblock. Builds bottom layer first.
	 * Returns how many commands were queued.
	 */
	public static int queueBlocks(java.util.Map<BlockPos, String> blocks) {
		java.util.HashMap<Long, String> left = new java.util.HashMap<>();
		for (var e : blocks.entrySet()) left.put(e.getKey().asLong(), e.getValue());
		java.util.List<BlockPos> order = new java.util.ArrayList<>(blocks.keySet());
		order.sort(java.util.Comparator.<BlockPos>comparingInt(b -> b.getY()).thenComparingInt(b -> b.getZ()).thenComparingInt(b -> b.getX()));
		final int MAX_SIDE = 32;
		int count = 0;
		for (BlockPos p : order) {
			String st = left.get(p.asLong());
			if (st == null) continue;
			int x1 = p.getX(), y1 = p.getY(), z1 = p.getZ(), x2 = x1, y2 = y1, z2 = z1;
			while (x2 - x1 + 1 < MAX_SIDE && st.equals(left.get(BlockPos.asLong(x2 + 1, y1, z1)))) x2++;
			while (z2 - z1 + 1 < MAX_SIDE && rowSame(left, st, x1, x2, y1, y1, z2 + 1, z2 + 1)) z2++;
			while (y2 - y1 + 1 < MAX_SIDE && rowSame(left, st, x1, x2, y2 + 1, y2 + 1, z1, z2)) y2++;
			for (int y = y1; y <= y2; y++)
				for (int z = z1; z <= z2; z++)
					for (int x = x1; x <= x2; x++) left.remove(BlockPos.asLong(x, y, z));
			if (x1 == x2 && y1 == y2 && z1 == z2) QUEUE.add("setblock " + x1 + " " + y1 + " " + z1 + " " + st);
			else QUEUE.add("fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " " + st);
			count++;
		}
		return count;
	}

	private static boolean rowSame(java.util.Map<Long, String> left, String st, int x1, int x2, int y1, int y2, int z1, int z2) {
		for (int y = y1; y <= y2; y++)
			for (int z = z1; z <= z2; z++)
				for (int x = x1; x <= x2; x++) if (!st.equals(left.get(BlockPos.asLong(x, y, z)))) return false;
		return true;
	}

	/** Queues /clone commands copying box a..b so its lowest corner lands at dest (split under the size limit). */
	public static int cloneBox(BlockPos a, BlockPos b, BlockPos dest) {
		int x1 = Math.min(a.getX(), b.getX()), x2 = Math.max(a.getX(), b.getX());
		int y1 = Math.min(a.getY(), b.getY()), y2 = Math.max(a.getY(), b.getY());
		int z1 = Math.min(a.getZ(), b.getZ()), z2 = Math.max(a.getZ(), b.getZ());
		int layer = (x2 - x1 + 1) * (z2 - z1 + 1);
		if (layer > MAX_FILL) return -1;
		int ys = Math.max(1, MAX_FILL / layer), count = 0;
		for (int bottom = y1; bottom <= y2; bottom += ys) {
			int top = Math.min(y2, bottom + ys - 1);
			QUEUE.add(String.format("clone %d %d %d %d %d %d %d %d %d", x1, bottom, z1, x2, top, z2, dest.getX(), dest.getY() + (bottom - y1), dest.getZ()));
			count++;
		}
		return count;
	}

	/** Queues /fill commands covering a..b, top layer first, each under the vanilla size limit. */
	public static int fill(BlockPos a, BlockPos b, String block, String mode) {
		int x1 = Math.min(a.getX(), b.getX()), x2 = Math.max(a.getX(), b.getX());
		int y1 = Math.min(a.getY(), b.getY()), y2 = Math.max(a.getY(), b.getY());
		int z1 = Math.min(a.getZ(), b.getZ()), z2 = Math.max(a.getZ(), b.getZ());
		int sx = x2 - x1 + 1, sz = z2 - z1 + 1;
		// layers per command, and if one layer is too big, split it along x
		int layer = sx * sz;
		int count = 0;
		if (layer <= MAX_FILL) {
			int ys = Math.max(1, MAX_FILL / layer);
			for (int top = y2; top >= y1; top -= ys) {
				int bottom = Math.max(y1, top - ys + 1);
				QUEUE.add(String.format("fill %d %d %d %d %d %d %s%s", x1, bottom, z1, x2, top, z2, block, mode));
				count++;
			}
		} else {
			int xs = Math.max(1, MAX_FILL / sz);
			for (int y = y2; y >= y1; y--) {
				for (int x = x1; x <= x2; x += xs) {
					int xe = Math.min(x2, x + xs - 1);
					QUEUE.add(String.format("fill %d %d %d %d %d %d %s%s", x, y, z1, xe, y, z2, block, mode));
					count++;
				}
			}
		}
		return count;
	}
}
