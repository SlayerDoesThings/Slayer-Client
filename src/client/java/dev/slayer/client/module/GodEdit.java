package dev.slayer.client.module;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Selection;
import dev.slayer.client.tools.Undo;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.blocks.BlockInput;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * World Edit (God Power): a simple, fast WorldEdit.
 * Wand: left-click = corner 1, right-click = corner 2. Then chat commands like //set stone.
 * Everything is done with big /fill and /clone commands (up to 32768 blocks each), so it's fast,
 * and every edit can be undone with //undo.
 */
public class GodEdit extends Module {
	public final ModeSetting wand = add(ModeSetting.of("Wand Item", "Wooden Axe", "Stick", "Blaze Rod", "Golden Hoe"));
	public final SliderSetting speed = add(new SliderSetting("Speed (commands/tick)", 20, 1, 100, 1));
	public final BoolSetting showBox = add(new BoolSetting("Always Show Selection", true));

	private static BlockPos copyA, copyB, copyOffset;

	GodEdit() {
		super("god_edit", "World Edit", "Wand: left-click corner 1, right-click corner 2, then //set stone, //replace, //walls, //copy, //paste, //undo (type //help)", Category.GOD);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	private Item wandItem() {
		return switch (wand.index()) {
			case 1 -> Items.STICK;
			case 2 -> Items.BLAZE_ROD;
			case 3 -> Items.GOLDEN_HOE;
			default -> Items.WOODEN_AXE;
		};
	}

	private boolean holdingWand(Player p) {
		return isEnabled() && !isLocked() && p.getMainHandItem().is(wandItem());
	}

	// =====================================================================
	// Wand clicks (called from SlayerClient). true = we used the click.
	// =====================================================================

	public boolean onLeftClick(Player p, BlockPos pos) {
		if (!holdingWand(p)) return false;
		Selection.pos1 = pos.immutable();
		SlayerClient.chat("§d① §fCorner 1: §d" + pos.toShortString() + sizeText());
		return true;
	}

	public boolean onRightClick(Player p, BlockPos pos) {
		if (!holdingWand(p)) return false;
		Selection.pos2 = pos.immutable();
		SlayerClient.chat("§b② §fCorner 2: §b" + pos.toShortString() + sizeText());
		return true;
	}

	private static String sizeText() {
		if (!Selection.complete()) return "";
		return "§7  (" + sx() + "×" + sy() + "×" + sz() + " = " + Selection.volume() + " blocks)";
	}

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || isLocked()) return;
		boolean holding = p.getMainHandItem().is(wandItem());
		if (Selection.complete() && (showBox.value || holding)) Selection.drawBox(Selection.pos1, Selection.pos2, 0xFFC77DFF, 0x1EA020F0);
		if (holding && p.tickCount % 10 == 0) {
			String t = Selection.complete() ? "§5✎ §fSelected §d" + sx() + "×" + sy() + "×" + sz() + "§f = §d" + Selection.volume() + "§f blocks §7(type //help)"
					: "§5✎ §fWorld Edit: §dleft-click§f corner 1, §bright-click§f corner 2";
			mc.gui.hud.setOverlayMessage(Component.literal(t), false);
		}
	}

	// =====================================================================
	// Commands: //set, //replace, //walls, //clear, //copy, //paste, //undo, //expand, //pos1, //pos2, //wand, //size, //help
	// =====================================================================

	public static void registerCommands(CommandDispatcher<FabricClientCommandSource> d, CommandBuildContext ctx) {
		d.register(ClientCommands.literal("/help").executes(c -> help()));
		d.register(ClientCommands.literal("/wand").executes(c -> run(() -> {
			OpCommands.send("give @s " + BuiltInRegistries.ITEM.getKey(Modules.GOD_EDIT.wandItem()));
			if (!Modules.GOD_EDIT.isEnabled()) Modules.GOD_EDIT.setEnabled(true);
			SlayerClient.chat("§dLeft-click§f a block for corner 1, §bright-click§f for corner 2.");
		})));
		d.register(ClientCommands.literal("/pos1").executes(c -> run(() -> {
			Selection.pos1 = Minecraft.getInstance().player.blockPosition();
			SlayerClient.chat("§d① §fCorner 1 at your feet" + sizeText());
		})));
		d.register(ClientCommands.literal("/pos2").executes(c -> run(() -> {
			Selection.pos2 = Minecraft.getInstance().player.blockPosition();
			SlayerClient.chat("§b② §fCorner 2 at your feet" + sizeText());
		})));
		d.register(ClientCommands.literal("/size").executes(c -> run(() -> {
			if (needSelection()) SlayerClient.chat("§fSelection: " + sizeText().replace("§7", "§d"));
		})));
		d.register(ClientCommands.literal("/set")
				.executes(c -> run(() -> setBlocks(held(), "Set")))
				.then(ClientCommands.argument("block", BlockStateArgument.block(ctx))
						.executes(c -> run(() -> setBlocks(block(c, "block"), "Set")))));
		d.register(ClientCommands.literal("/clear").executes(c -> run(() -> setBlocks("minecraft:air", "Clear"))));
		d.register(ClientCommands.literal("/replace")
				.then(ClientCommands.argument("from", BlockStateArgument.block(ctx))
						.then(ClientCommands.argument("to", BlockStateArgument.block(ctx))
								.executes(c -> run(() -> replace(blockId(c, "from"), block(c, "to")))))));
		d.register(ClientCommands.literal("/walls")
				.executes(c -> run(() -> walls(held())))
				.then(ClientCommands.argument("block", BlockStateArgument.block(ctx))
						.executes(c -> run(() -> walls(block(c, "block"))))));
		d.register(ClientCommands.literal("/copy").executes(c -> run(GodEdit::copy)));
		d.register(ClientCommands.literal("/paste").executes(c -> run(GodEdit::paste)));
		d.register(ClientCommands.literal("/undo").executes(c -> run(Undo::undo)));
		d.register(ClientCommands.literal("/expand")
				.then(ClientCommands.argument("blocks", IntegerArgumentType.integer(1, 500))
						.executes(c -> run(() -> expand(IntegerArgumentType.getInteger(c, "blocks"))))));
	}

	private static int help() {
		String[] lines = {
				"§5§l✎ World Edit §7(God Power - op only)",
				"§d//wand §7- get the wand (left-click = corner 1, right-click = corner 2)",
				"§d//pos1 §7/ §d//pos2 §7- corner at your feet",
				"§d//set stone §7- fill the selection (no block = the block in your hand)",
				"§d//replace dirt grass_block §7- swap one block for another",
				"§d//walls stone_bricks §7- only the 4 walls",
				"§d//clear §7- make it all air",
				"§d//copy §7then §d//paste §7- paste where you stand",
				"§d//expand 5 §7- grow the selection the way you're looking",
				"§d//size §7- how big it is  •  §d//undo §7- take back the last edit"};
		var me = Minecraft.getInstance().player;
		if (me != null) for (String l : lines) me.sendSystemMessage(Component.literal(l));
		return 1;
	}

	/** Runs a command action only for operators. */
	private static int run(Runnable r) {
		if (!SlayerClient.isOperator()) {
			SlayerClient.chat("§c⚡ World Edit is a God Power - you need operator (or cheats on in singleplayer).");
			return 0;
		}
		OpCommands.setRate(Modules.GOD_EDIT.speed.intValue());
		r.run();
		return 1;
	}

	private static boolean needSelection() {
		if (Selection.complete()) return true;
		SlayerClient.chat("§eSelect an area first: //wand, then left-click and right-click two corners.");
		return false;
	}

	private static String block(CommandContext<FabricClientCommandSource> c, String name) {
		BlockInput in = c.getArgument(name, BlockInput.class);
		return BlockStateParser.serialize(in.getState());
	}

	private static String blockId(CommandContext<FabricClientCommandSource> c, String name) {
		BlockInput in = c.getArgument(name, BlockInput.class);
		return BuiltInRegistries.BLOCK.getKey(in.getState().getBlock()).toString();
	}

	/** The block in your hand, or null (with a message). */
	private static String held() {
		var st = Minecraft.getInstance().player.getMainHandItem();
		if (st.getItem() instanceof BlockItem bi) return BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString();
		SlayerClient.chat("§eHold a block, or type one: //set stone");
		return null;
	}

	private static void setBlocks(String block, String what) {
		if (block == null || !needSelection()) return;
		Undo.begin("World Edit " + what);
		Undo.rememberBox(Minecraft.getInstance(), Selection.pos1, Selection.pos2);
		int n = OpCommands.fill(Selection.pos1, Selection.pos2, block, "");
		SlayerClient.toast("✎ " + what, Selection.volume() + " blocks • " + n + " command(s)", Toasts.Kind.ON);
	}

	private static void replace(String from, String to) {
		if (!needSelection()) return;
		Undo.begin("World Edit Replace");
		Undo.rememberBox(Minecraft.getInstance(), Selection.pos1, Selection.pos2);
		int n = OpCommands.fill(Selection.pos1, Selection.pos2, to, " replace " + from);
		SlayerClient.toast("✎ Replace", from.replace("minecraft:", "") + " → " + to.replace("minecraft:", "") + " • " + n + " command(s)", Toasts.Kind.ON);
	}

	private static void walls(String block) {
		if (block == null || !needSelection()) return;
		BlockPos a = Selection.pos1, b = Selection.pos2;
		int x1 = Math.min(a.getX(), b.getX()), x2 = Math.max(a.getX(), b.getX());
		int y1 = Math.min(a.getY(), b.getY()), y2 = Math.max(a.getY(), b.getY());
		int z1 = Math.min(a.getZ(), b.getZ()), z2 = Math.max(a.getZ(), b.getZ());
		Undo.begin("World Edit Walls");
		var mc = Minecraft.getInstance();
		BlockPos[][] sides = {
				{new BlockPos(x1, y1, z1), new BlockPos(x1, y2, z2)}, {new BlockPos(x2, y1, z1), new BlockPos(x2, y2, z2)},
				{new BlockPos(x1, y1, z1), new BlockPos(x2, y2, z1)}, {new BlockPos(x1, y1, z2), new BlockPos(x2, y2, z2)}};
		int n = 0;
		for (BlockPos[] s : sides) {
			Undo.rememberBox(mc, s[0], s[1]);
			n += OpCommands.fill(s[0], s[1], block, "");
		}
		SlayerClient.toast("✎ Walls", block.replace("minecraft:", "") + " • " + n + " command(s)", Toasts.Kind.ON);
	}

	private static void copy() {
		if (!needSelection()) return;
		var me = Minecraft.getInstance().player.blockPosition();
		copyA = Selection.pos1;
		copyB = Selection.pos2;
		// paste keeps the same position relative to you, like WorldEdit
		BlockPos min = new BlockPos(Math.min(copyA.getX(), copyB.getX()), Math.min(copyA.getY(), copyB.getY()), Math.min(copyA.getZ(), copyB.getZ()));
		copyOffset = min.subtract(me);
		SlayerClient.toast("✎ Copied", Selection.volume() + " blocks - stand somewhere and type //paste", Toasts.Kind.ON);
	}

	private static void paste() {
		if (copyA == null) {
			SlayerClient.chat("§eUse //copy first.");
			return;
		}
		var mc = Minecraft.getInstance();
		BlockPos dest = mc.player.blockPosition().offset(copyOffset);
		int dx = Math.abs(copyA.getX() - copyB.getX()), dy = Math.abs(copyA.getY() - copyB.getY()), dz = Math.abs(copyA.getZ() - copyB.getZ());
		Undo.begin("World Edit Paste");
		Undo.rememberBox(mc, dest, dest.offset(dx, dy, dz));
		int n = OpCommands.cloneBox(copyA, copyB, dest);
		if (n < 0) SlayerClient.chat("§eToo big to paste in one go (a layer is over 32768 blocks).");
		else SlayerClient.toast("✎ Pasted", (long) (dx + 1) * (dy + 1) * (dz + 1) + " blocks • " + n + " command(s)", Toasts.Kind.ON);
	}

	/** Grows the selection in the direction you're looking (up / down too). */
	private static void expand(int n) {
		if (!needSelection()) return;
		Direction d = Minecraft.getInstance().player.getNearestViewDirection();
		BlockPos a = Selection.pos1, b = Selection.pos2;
		// move whichever corner is further that way
		boolean aIsFurther = switch (d.getAxis()) {
			case X -> d.getStepX() > 0 ? a.getX() >= b.getX() : a.getX() <= b.getX();
			case Y -> d.getStepY() > 0 ? a.getY() >= b.getY() : a.getY() <= b.getY();
			case Z -> d.getStepZ() > 0 ? a.getZ() >= b.getZ() : a.getZ() <= b.getZ();
		};
		if (aIsFurther) Selection.pos1 = a.relative(d, n);
		else Selection.pos2 = b.relative(d, n);
		SlayerClient.chat("§fExpanded §d" + n + "§f " + d.getName() + sizeText().replace("§7", "§d"));
	}

	private static int sx() {
		return Math.abs(Selection.pos1.getX() - Selection.pos2.getX()) + 1;
	}

	private static int sy() {
		return Math.abs(Selection.pos1.getY() - Selection.pos2.getY()) + 1;
	}

	private static int sz() {
		return Math.abs(Selection.pos1.getZ() - Selection.pos2.getZ()) + 1;
	}
}
