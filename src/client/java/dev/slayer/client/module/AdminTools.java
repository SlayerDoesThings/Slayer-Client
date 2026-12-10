package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Selection;
import dev.slayer.client.tools.Undo;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BeetrootBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Admin and building tools. All of them work in singleplayer (cheats on), on Reliable Client servers
 * and on servers where you're op, because they use normal Minecraft commands.
 */
public final class AdminTools {
	private AdminTools() {
	}

	static final String[] OP = new String[0];

	static abstract class OpAction extends Module {
		OpAction(String id, String name, String desc, Category cat) {
			super(id, name, desc, cat);
			this.action = true;
			this.persistent = false;
			this.serverSide = true;
			this.opOn = OP;
		}

		boolean needOp() {
			if (SlayerClient.isOperator()) return true;
			SlayerClient.chat("This needs cheats on (singleplayer) or op on the server.");
			return false;
		}
	}

	// =====================================================================
	// Player Panel
	// =====================================================================

	/** Game Rules: every game rule as switches / number boxes. */
	public static class GameRulesMenu extends OpAction {
		GameRulesMenu() {
			super("game_rules", "Game Rules", "Every game rule in one menu: switches for on/off, number boxes for numbers", Category.GOD);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null || !needOp()) return;
			mc.gui.setScreen(new dev.slayer.client.gui.GameRulesScreen(mc.gui.screen()));
		}
	}

	public static class PlayerPanel extends OpAction {
		PlayerPanel() {
			super("player_panel", "Player Panel", "Teleport, heal, feed, freeze or change gamemode of any player", Category.GOD);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null || !needOp()) return;
			mc.gui.setScreen(new dev.slayer.client.gui.PlayerPanelScreen(mc.gui.screen()));
		}
	}

	/** Online player names (shared helper). */
	static final class TeleportHereNames {
		static List<String> online() {
			Minecraft mc = Minecraft.getInstance();
			List<String> out = new ArrayList<>();
			if (mc.getConnection() == null || mc.player == null) return out;
			String me = mc.player.getName().getString();
			for (var info : mc.getConnection().getOnlinePlayers()) {
				String n = info.getProfile().name();
				if (!n.equals(me)) out.add(n);
			}
			out.sort(String.CASE_INSENSITIVE_ORDER);
			return out;
		}
	}

	// =====================================================================
	// Mob Spawner
	// =====================================================================

	public static class MobSpawner extends OpAction {
		public final ModeSetting mob = add(new ModeSetting("Mob", "zombie", MobSpawner::allMobs));

		private static List<String> allMobsCache;

		/** Every mob in the game (not items, arrows, boats...), A-Z. */
		static List<String> allMobs() {
			if (allMobsCache != null) return allMobsCache;
			List<String> out = new ArrayList<>();
			for (var type : BuiltInRegistries.ENTITY_TYPE) {
				var key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
				// golems and villagers count as "misc" in the game, but they're mobs
				boolean miscMob = Set.of("iron_golem", "snow_golem", "copper_golem", "villager", "wandering_trader").contains(key.getPath());
				if (type.getCategory() == net.minecraft.world.entity.MobCategory.MISC && !miscMob) continue;
				if (!type.canSummon()) continue;
				out.add(key.getNamespace().equals("minecraft") ? key.getPath() : key.toString());
			}
			out.sort(String.CASE_INSENSITIVE_ORDER);
			return allMobsCache = out;
		}
		public final SliderSetting amount = add(new SliderSetting("Amount", 1, 1, 50, 1));

		MobSpawner() {
			super("mob_spawner", "Mob Spawner", "Spawns the chosen mob where you look (right-click to choose)", Category.GOD);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null || !needOp()) return;
			HitResult hr = mc.player.pick(64, 0, false);
			Vec3 at = hr.getType() == HitResult.Type.BLOCK ? Vec3.atBottomCenterOf(((BlockHitResult) hr).getBlockPos().above()) : mc.player.position().add(mc.player.getLookAngle().scale(3));
			for (int i = 0; i < amount.intValue(); i++) {
				String id = mob.value.contains(":") ? mob.value : "minecraft:" + mob.value;
				OpCommands.queue(String.format(java.util.Locale.ROOT, "summon %s %.2f %.2f %.2f", id, at.x, at.y, at.z));
			}
			SlayerClient.toast("Mob Spawner", amount.intValue() + "x " + mob.value.replace('_', ' '), Toasts.Kind.ON);
		}
	}

	// =====================================================================
	// Undo / Copy / Paste / Replace
	// =====================================================================

	private static BlockPos copyA, copyB;

	/** Copy Area (operator mode): remembers the box for Paste Here. */
	static void copy(BlockPos a, BlockPos b) {
		copyA = a;
		copyB = b;
		SlayerClient.toast("Copied", Selection.volume() + " blocks - now use Paste Here", Toasts.Kind.ON);
	}

	public static class PasteArea extends OpAction {
		PasteArea() {
			super("paste_area", "Paste Here", "Pastes the area from Copy Area with its corner at your feet (op servers)", Category.BUILD);
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null || !needOp()) return;
			if (copyA == null) {
				SlayerClient.chat("Use Copy Area first.");
				return;
			}
			BlockPos dest = mc.player.blockPosition();
			int sx = Math.abs(copyA.getX() - copyB.getX()), sy = Math.abs(copyA.getY() - copyB.getY()), sz = Math.abs(copyA.getZ() - copyB.getZ());
			Undo.begin("Paste");
			Undo.rememberBox(mc, dest, dest.offset(sx, sy, sz));
			int n = OpCommands.cloneBox(copyA, copyB, dest);
			if (n < 0) SlayerClient.chat("Area is too wide to paste (one layer is over 32768 blocks).");
			else SlayerClient.toast("Pasted", (sx + 1) * (sy + 1) * (sz + 1) + " blocks", Toasts.Kind.ON);
		}
	}

	/** Replace Blocks (operator mode): off-hand block becomes the main-hand block inside A-B. */
	static void replace(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		ItemStack off = mc.player.getOffhandItem(), main = mc.player.getMainHandItem();
		if (!(off.getItem() instanceof BlockItem fromItem) || !(main.getItem() instanceof BlockItem toItem)) {
			SlayerClient.chat("Hold the OLD block in your off-hand and the NEW block in your main hand.");
			return;
		}
		Block from = fromItem.getBlock(), to = toItem.getBlock();
		Undo.begin("Replace");
		int found = 0;
		for (BlockPos p : BlockPos.betweenClosed(Selection.pos1, Selection.pos2)) {
			if (mc.level.getBlockState(p).getBlock() == from) {
				Undo.remember(mc, p);
				found++;
			}
		}
		OpCommands.fill(Selection.pos1, Selection.pos2, BuiltInRegistries.BLOCK.getKey(to).toString(), " replace " + BuiltInRegistries.BLOCK.getKey(from));
		SlayerClient.toast("Replace", found + "x " + from.getName().getString() + " \u2192 " + to.getName().getString(), Toasts.Kind.ON);
	}

	// =====================================================================
	// Bridge Builder / Fast Place
	// =====================================================================

	public static class BridgeBuilder extends Module {
		public final BoolSetting onlyWhenSneaking = add(new BoolSetting("Only While Sneaking", false));

		BridgeBuilder() {
			super("bridge_builder", "Bridge Builder", "Places the block in your hand under your feet as you walk off edges", Category.BUILD);
			this.serverSide = true;
			this.opOn = OP;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null || isLocked() || mc.gui.screen() != null) return;
			if (!(p.getMainHandItem().getItem() instanceof BlockItem) || p.getAbilities().flying) return;
			if (onlyWhenSneaking.value && !p.isShiftKeyDown()) return;
			// a bit ahead of where you're going, so the block is there before you fall
			Vec3 v = p.getDeltaMovement();
			Vec3 ahead = p.position().add(v.x * 2, 0, v.z * 2);
			for (Vec3 at : new Vec3[]{p.position(), ahead}) {
				BlockPos below = BlockPos.containing(at.x, p.getY() - 0.5, at.z);
				if (!mc.level.getBlockState(below).canBeReplaced()) continue;
				if (dev.slayer.client.tools.Interactables.is(mc.level, below)) continue;
				var hit = new BlockHitResult(Vec3.atCenterOf(below), Direction.UP, below, false);
				if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit).consumesAction()) {
					p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
					return;
				}
			}
		}
	}

	public static class FastPlace extends Module {
		FastPlace() {
			super("fast_place", "Fast Place", "No delay between placing blocks while holding right-click", Category.BUILD);
			this.serverSide = true;
			this.opOn = OP;
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null || isLocked()) return;
			if (mc.player.getMainHandItem().getItem() instanceof BlockItem) ((dev.slayer.client.mixin.MinecraftAccessor) mc).slayer$setRightClickDelay(0);
		}
	}

	// =====================================================================
	// Auto Farm
	// =====================================================================

	public static class AutoFarm extends Module {
		public final BoolSetting replant = add(new BoolSetting("Replant", true));
		public final BoolSetting melons = add(new BoolSetting("Melons & Pumpkins", true));
		public final BoolSetting extras = add(new BoolSetting("Cocoa & Sweet Berries", true));
		public final SliderSetting perTick = add(new SliderSetting("Crops Per Tick", 4, 1, 10, 1));
		private int timer;

		AutoFarm() {
			super("auto_farm", "Auto Farm", "Harvests grown crops near you and replants them", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP;
		}

		private boolean ripe(Minecraft mc, BlockPos b, BlockState s) {
			if (s.getBlock() instanceof CropBlock crop) return crop.isMaxAge(s);
			if (s.getBlock() instanceof NetherWartBlock) return s.getValue(NetherWartBlock.AGE) >= 3;
			if (extras.value && s.getBlock() instanceof net.minecraft.world.level.block.CocoaBlock)
				return s.getValue(net.minecraft.world.level.block.CocoaBlock.AGE) >= 2;
			if (melons.value && (s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN))) {
				// only melons / pumpkins grown from a stem (not ones you placed)
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockState n = mc.level.getBlockState(b.relative(d));
					if (n.is(Blocks.ATTACHED_MELON_STEM) || n.is(Blocks.ATTACHED_PUMPKIN_STEM)) return true;
				}
			}
			return false;
		}

		private static net.minecraft.world.item.Item seedFor(Block farmland) {
			return farmland == Blocks.SOUL_SAND ? Items.NETHER_WART : null;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null || isLocked() || mc.gui.screen() != null || ++timer < 3) return;
			timer = 0;
			BlockPos c = p.blockPosition();
			int left = perTick.intValue();
			boolean swung = false;
			// harvest ripe crops (several at once: crops break instantly)
			for (BlockPos b : BlockPos.betweenClosed(c.offset(-4, -2, -4), c.offset(4, 2, 4))) {
				if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4.4) continue;
				BlockState st = mc.level.getBlockState(b);
				if (extras.value && st.is(Blocks.SWEET_BERRY_BUSH) && st.getValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE) >= 3) {
					// berries are picked with right-click, the bush stays
					mc.gameMode.useItemOn(p, InteractionHand.OFF_HAND, new BlockHitResult(Vec3.atCenterOf(b), Direction.UP, b.immutable(), false));
					swung = true;
					if (--left <= 0) break;
					continue;
				}
				if (ripe(mc, b, st)) {
					mc.gameMode.startDestroyBlock(b.immutable(), Direction.UP);
					swung = true;
					// melons / pumpkins take a moment to break: one at a time for those
					if (st.getDestroySpeed(mc.level, b) > 0) {
						p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
						return;
					}
					if (--left <= 0) break;
				}
			}
			if (swung) p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			if (!replant.value) return;
			// replant empty farmland / soul sand with seeds from the hotbar (several at once)
			left = perTick.intValue();
			var inv = p.getInventory();
			for (BlockPos b : BlockPos.betweenClosed(c.offset(-4, -2, -4), c.offset(4, 1, 4))) {
				if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4.4) continue;
				Block ground = mc.level.getBlockState(b).getBlock();
				if ((ground != Blocks.FARMLAND && ground != Blocks.SOUL_SAND) || !mc.level.getBlockState(b.above()).isAir()) continue;
				if (dev.slayer.client.tools.Interactables.is(mc.level, b)) continue;
				int slot = -1;
				for (int i = 0; i < 9 && slot < 0; i++) {
					var it = inv.getItem(i).getItem();
					boolean seed = ground == Blocks.SOUL_SAND ? it == seedFor(ground)
							: it == Items.WHEAT_SEEDS || it == Items.CARROT || it == Items.POTATO || it == Items.BEETROOT_SEEDS;
					if (seed) slot = i;
				}
				if (slot < 0) return;
				int prev = inv.getSelectedSlot();
				inv.setSelectedSlot(slot);
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(b).add(0, 0.5, 0), Direction.UP, b.immutable(), false));
				inv.setSelectedSlot(prev);
				if (--left <= 0) return;
			}
		}
	}

	// =====================================================================
	// Auto Totem
	// =====================================================================

	public static class AutoTotem extends Module {
		AutoTotem() {
			super("auto_totem", "Auto Totem", "Keeps a Totem of Undying in your offhand", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.gameMode == null || isLocked()) return;
			if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
			if (mc.gui.screen() != null && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return;
			if (p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) return;
			var inv = p.getInventory();
			for (int i = 0; i < 36; i++) {
				if (!inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) continue;
				int menuSlot = i < 9 ? 36 + i : i, id = p.inventoryMenu.containerId;
				// swap the totem into the offhand (menu slot 45)
				mc.gameMode.handleContainerInput(id, menuSlot, 40, ContainerInput.SWAP, p);
				return;
			}
		}
	}

	// =====================================================================
	// Freecam (spectator peek)
	// =====================================================================

	public static class Freecam extends Module {
		private Vec3 pos;
		private float yaw, pitch;
		private String mode, worldKey;

		Freecam() {
			super("freecam", "Freecam", "Fly through walls as a spectator; turning it off puts you back exactly where you were", Category.VISUAL);
			this.persistent = false;
			this.serverSide = true;
			this.opOn = OP;
		}

		@Override
		public void onEnable(Minecraft mc) {
			var p = mc.player;
			if (p == null) return;
			if (!SlayerClient.isOperator()) {
				SlayerClient.chat("Freecam needs cheats on (singleplayer) or op on the server.");
				setEnabledSilently(false);
				return;
			}
			pos = p.position();
			yaw = p.getYRot();
			pitch = p.getXRot();
			worldKey = dev.slayer.client.tools.Waypoints.worldId(mc) + "|" + dev.slayer.client.tools.Waypoints.dim(mc);
			mode = mc.gameMode == null ? "survival" : mc.gameMode.getPlayerMode().getName();
			OpCommands.send("gamemode spectator");
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (pos == null || mc.player == null) return;
			putBack();
		}

		private void putBack() {
			OpCommands.send(String.format(java.util.Locale.ROOT, "tp @s %.3f %.3f %.3f %.1f %.1f", pos.x, pos.y, pos.z, yaw, pitch));
			OpCommands.send("gamemode " + mode);
			pos = null;
		}

		/** You left the world while in Freecam (so you were still a spectator there): put you back when you return. */
		public void checkRestore(Minecraft mc) {
			if (isEnabled() || pos == null || mc.player == null || mc.level == null || mc.player.tickCount < 40) return;
			String key = dev.slayer.client.tools.Waypoints.worldId(mc) + "|" + dev.slayer.client.tools.Waypoints.dim(mc);
			if (!key.equals(worldKey) || !SlayerClient.isOperator()) return;
			putBack();
			SlayerClient.toast("Freecam", "Put you back where you were", Toasts.Kind.INFO);
		}
	}

	// =====================================================================
	// Spyglass Tools
	// =====================================================================

	/** Look through a spyglass and left-click: teleport there, or drop one TNT there. */
	public static class SpyglassTools extends Module {
		public final ModeSetting mode = add(ModeSetting.of("Left-Click Does", "Teleport There", "Spawn 1 TNT", "Lightning"));
		public final SliderSetting range = add(new SliderSetting("Range", 256, 32, 512, 32));
		public final SliderSetting fuse = add(new SliderSetting("TNT Fuse (seconds)", 4, 0, 10, 1));
		private boolean wasDown;
		private int cooldown;

		SpyglassTools() {
			super("spyglass_tools", "Spyglass Tools", "Zoom with a spyglass, then left-click to teleport there or spawn TNT (right-click to choose)", Category.GOD);
			this.serverSide = true;
			this.opOn = OP;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || isLocked() || mc.gui.screen() != null) return;
			if (cooldown > 0) cooldown--;
			boolean down = mc.options.keyAttack.isDown();
			boolean pressed = down && !wasDown;
			wasDown = down;
			if (!pressed || cooldown > 0 || !p.isScoping()) return;
			HitResult hr = p.pick(range.value, 0, false);
			if (hr.getType() != HitResult.Type.BLOCK) {
				mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a7cToo far - nothing to aim at"), false);
				return;
			}
			BlockHitResult b = (BlockHitResult) hr;
			BlockPos top = b.getBlockPos().relative(b.getDirection());
			double x = top.getX() + 0.5, y = top.getY(), z = top.getZ() + 0.5;
			String at = String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", x, y, z);
			switch (mode.index()) {
				case 0 -> {
					OpCommands.send("tp @s " + at);
					SlayerClient.toast("Teleported", top.getX() + " " + top.getY() + " " + top.getZ(), Toasts.Kind.ON);
				}
				case 1 -> {
					OpCommands.send("summon minecraft:tnt " + at + " {fuse:" + fuse.intValue() * 20 + "}");
					mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a7c\u2739 \u00a7fTNT dropped"), false);
				}
				default -> OpCommands.send("summon minecraft:lightning_bolt " + at);
			}
			cooldown = 10;
		}
	}

	// =====================================================================
	// Tree Feller / Vein Miner for operator mode
	// =====================================================================

	private static final Set<Block> ORE_BLOCKS = Set.of(Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
			Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, Blocks.DIAMOND_ORE,
			Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
			Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.NETHER_QUARTZ_ORE, Blocks.NETHER_GOLD_ORE, Blocks.ANCIENT_DEBRIS);

	/** Called after you break a block yourself. */
	public static void afterBreak(Minecraft mc, BlockPos pos, BlockState state) {
		if (mc.level == null || mc.player == null) return;
		Block b = state.getBlock();
		boolean log = state.is(net.minecraft.tags.BlockTags.LOGS);
		boolean ore = ORE_BLOCKS.contains(b);
		if (log && Modules.TREE_FELLER.isEnabled() && Modules.TREE_FELLER.opMode()) breakConnected(mc, pos, s -> s.getBlock() == b, 256, "Tree Feller");
		else if (ore && Modules.VEIN_MINER.isEnabled() && Modules.VEIN_MINER.opMode()) {
			String group = oreGroup(b);
			breakConnected(mc, pos, s -> ORE_BLOCKS.contains(s.getBlock()) && oreGroup(s.getBlock()).equals(group), 64, "Vein Miner");
		}
	}

	/** "deepslate_iron_ore" and "iron_ore" are the same vein. */
	private static String oreGroup(Block b) {
		return BuiltInRegistries.BLOCK.getKey(b).getPath().replace("deepslate_", "");
	}

	private static boolean hasNaturalLeaves(Minecraft mc, List<BlockPos> logs) {
		for (BlockPos l : logs) {
			for (Direction d : Direction.values()) {
				BlockState s = mc.level.getBlockState(l.relative(d));
				if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
						&& !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) return true;
			}
		}
		return false;
	}

	private static void breakConnected(Minecraft mc, BlockPos start, java.util.function.Predicate<BlockState> same, int max, String name) {
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		List<BlockPos> found = new ArrayList<>();
		q.add(start);
		seen.add(start);
		while (!q.isEmpty() && found.size() < max) {
			BlockPos c = q.poll();
			for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
				BlockPos n = c.offset(dx, dy, dz);
				if (!seen.add(n)) continue;
				if (same.test(mc.level.getBlockState(n))) {
					found.add(n);
					q.add(n);
				}
			}
		}
		if (found.isEmpty()) return;
		if (name.equals("Tree Feller") && !hasNaturalLeaves(mc, found)) {
			// no natural leaves touching it: probably a house or something you built, so leave it alone
			SlayerClient.chat("\u00a7eTree Feller: that doesn't look like a tree (no leaves) - skipped so your builds are safe.");
			return;
		}
		Undo.begin(name);
		for (BlockPos p : found) {
			Undo.remember(mc, p);
			OpCommands.queue("setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " minecraft:air destroy");
		}
		BlockPos s = start;
		OpCommands.queue(String.format(java.util.Locale.ROOT, "tp @e[type=minecraft:item,x=%d,y=%d,z=%d,distance=..12] @s", s.getX(), s.getY(), s.getZ()));
		OpCommands.queue(String.format(java.util.Locale.ROOT, "tp @e[type=minecraft:experience_orb,x=%d,y=%d,z=%d,distance=..12] @s", s.getX(), s.getY(), s.getZ()));
	}
}
