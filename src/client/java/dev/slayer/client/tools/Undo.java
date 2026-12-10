package dev.slayer.client.tools;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.module.OpCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Undo for operator-mode jobs (Fill, Excavator, Replace, Paste, Ore Miner, Tree Feller, Auto Build).
 * Before a job changes blocks, the old blocks are remembered; Undo puts them back with /setblock.
 */
public final class Undo {
	/** One job: the commands that restore what it changed. */
	private record Job(String name, java.util.LinkedHashMap<BlockPos, String> restore) {
	}

	private static final Deque<Job> HISTORY = new ArrayDeque<>();
	private static final int MAX_JOBS = 10, MAX_BLOCKS = 150_000;
	private static Job open;

	private Undo() {
	}

	/** Start remembering a new job. */
	public static void begin(String name) {
		open = new Job(name, new java.util.LinkedHashMap<>());
		HISTORY.push(open);
		while (HISTORY.size() > MAX_JOBS) HISTORY.removeLast();
	}

	/** Remember the block at pos as it is right now (call before changing it). */
	public static void remember(Minecraft mc, BlockPos pos) {
		if (open == null || mc.level == null || open.restore.size() >= MAX_BLOCKS) return;
		// keep the FIRST state seen: that's what the block was before the job touched it
		open.restore.putIfAbsent(pos.immutable(), BlockStateParser.serialize(mc.level.getBlockState(pos)));
	}

	/** Remember every block in a box (skips air only if the job can't create blocks there). */
	public static boolean rememberBox(Minecraft mc, BlockPos a, BlockPos b) {
		long vol = (long) (Math.abs(a.getX() - b.getX()) + 1) * (Math.abs(a.getY() - b.getY()) + 1) * (Math.abs(a.getZ() - b.getZ()) + 1);
		if (vol > MAX_BLOCKS) {
			SlayerClient.chat("§eArea too big to undo (" + vol + " blocks, max " + MAX_BLOCKS + ") - Undo won't cover this one.");
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(a, b)) remember(mc, p);
		return true;
	}

	public static void undo() {
		Job j = HISTORY.poll();
		if (j == null) {
			SlayerClient.toast("Undo", "Nothing to undo", Toasts.Kind.WARN);
			return;
		}
		if (j == open) open = null;
		OpCommands.clear();
		OpCommands.setRate(40);
		int cmds = OpCommands.queueBlocks(j.restore);
		SlayerClient.toast("Undo", j.name + " • " + j.restore.size() + " blocks in " + cmds + " command(s)", Toasts.Kind.INFO);
	}

	public static int size() {
		return HISTORY.size();
	}
}
