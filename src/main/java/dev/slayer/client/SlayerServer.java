package dev.slayer.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.slayer.client.schematic.Schematic;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Server side of Reliable Client.
 * Adds the /slayer command. Only operators (gamemaster permission) can use it,
 * so it is safe to install on your own server or use in singleplayer with cheats on.
 * The client menu's "Server" panel sends these commands for you.
 */
public class SlayerServer implements ModInitializer {
	public static final String MOD_ID = "slayerclient";

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
		ServerTickEvents.END_SERVER_TICK.register(SlayerServer::tick);
		ServerFeatures.init();
	}

	private static final Set<UUID> WATER_WALK = new HashSet<>();
	private static final Set<UUID> ELYTRA_BOOST = new HashSet<>();
	private static final Set<UUID> AUTO_ARMOR = new HashSet<>();
	/** Elytra Flight speed level (1-10) per player. */
	private static final Map<UUID, Integer> ELYTRA_SPEED = new HashMap<>();
	private static final List<BuildJob> BUILDS = new ArrayList<>();
	private static final List<AreaJob> AREA_JOBS = new ArrayList<>();
	/** Tunneller: player -> tunnel size (1 = 1x2, 2 = 3x3, 3 = 5x5). */
	private static final Map<UUID, Integer> TUNNELLER = new HashMap<>();
	private static final int MAX_AREA = 2_000_000;
	private static final List<MineJob> MINE_JOBS = new ArrayList<>();
	/** Netherite pickaxe speed (9) + Efficiency V bonus (5*5+1 = 26). */
	private static final float BOT_TOOL_SPEED = 35f;
	/** Created on first use - items don't exist yet while the mod is starting up. */
	private static ItemStack botTool;

	private static ItemStack botTool() {
		if (botTool == null) {
			botTool = new ItemStack(Items.NETHERITE_PICKAXE);
			botTool.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		}
		return botTool;
	}

	// ---------------- Undo ----------------
	private static final int MAX_UNDO = 1_000_000;

	private static final class Undo {
		final ServerLevel level;
		final java.util.LinkedHashMap<BlockPos, BlockState> before = new java.util.LinkedHashMap<>();
		boolean overflow;

		Undo(ServerLevel level) {
			this.level = level;
		}
	}

	private static final Map<UUID, Undo> UNDO = new HashMap<>();

	private static final class Restore {
		final UUID owner;
		final ServerLevel level;
		final List<Map.Entry<BlockPos, BlockState>> list;
		int next;

		Restore(UUID owner, Undo u) {
			this.owner = owner;
			this.level = u.level;
			this.list = new ArrayList<>(u.before.entrySet());
		}
	}

	private static final List<Restore> RESTORES = new ArrayList<>();

	private static void startUndo(UUID owner, ServerLevel level) {
		UNDO.put(owner, new Undo(level));
	}

	private static void remember(UUID owner, BlockPos pos, BlockState old) {
		Undo u = UNDO.get(owner);
		if (u == null || u.overflow) return;
		if (u.before.size() >= MAX_UNDO) {
			u.overflow = true;
			return;
		}
		u.before.putIfAbsent(pos.immutable(), old);
	}

	private static void runRestores() {
		if (RESTORES.isEmpty()) return;
		var it = RESTORES.iterator();
		while (it.hasNext()) {
			Restore r = it.next();
			for (int i = 0; i < 800 && r.next < r.list.size(); i++) {
				var e = r.list.get(r.next++);
				r.level.setBlock(e.getKey(), e.getValue(), 3, 512);
			}
			if (r.next >= r.list.size()) {
				ServerPlayer owner = r.level.getServer().getPlayerList().getPlayer(r.owner);
				if (owner != null) ServerFeatures.jobDone(owner, "undo", r.list.size(), "\u00a75[Reliable] \u00a7fUndo finished");
				it.remove();
			}
		}
	}

	/**
	 * Excavator bot: glowing "Reliable Miner" bots fly to each block of the area and mine it
	 * like a player would - crack animation, real break time based on your held tool,
	 * drops into your inventory and your tool takes durability.
	 */
	private static final class MineJob {
		final UUID owner;
		final ServerLevel level;
		final AreaJob area; // reused as a top-down position iterator
		final float speed;
		final boolean toInventory;
		final List<Bot> bots = new ArrayList<>();
		int mined;
		boolean exhausted;

		MineJob(UUID owner, ServerLevel level, BlockPos a, BlockPos b, int botCount, float speed, boolean toInventory) {
			this.owner = owner;
			this.level = level;
			this.area = new AreaJob(owner, level, a, b, null, false, 1);
			this.speed = speed;
			this.toInventory = toInventory;
			for (int i = 0; i < botCount; i++) bots.add(new Bot(0x51A7E000 + (owner.hashCode() & 0xFFF) * 8 + i));
		}

		void discardBots() {
			for (Bot b : bots) {
				if (b.target != null) level.destroyBlockProgress(b.breakerId, b.target, -1);
				if (b.stand != null) b.stand.discard();
			}
		}
	}

	private static final class Bot {
		final int breakerId;
		ArmorStand stand;
		BlockPos target;
		float progress;

		Bot(int breakerId) {
			this.breakerId = breakerId;
		}
	}

	/** Excavator / Fill: works through a box a few blocks per tick, top layer first. */
	private static final class AreaJob {
		final UUID owner;
		final ServerLevel level;
		final int minX, minY, minZ, maxX, maxY, maxZ;
		final BlockState fill; // null = excavate
		Block onlyReplace;      // Replace Blocks: only change this block
		final boolean drops;
		final int perTick;
		final long total;
		long done;
		int x, y, z;

		AreaJob(UUID owner, ServerLevel level, BlockPos a, BlockPos b, BlockState fill, boolean drops, int perTick) {
			this.owner = owner;
			this.level = level;
			this.minX = Math.min(a.getX(), b.getX());
			this.minY = Math.min(a.getY(), b.getY());
			this.minZ = Math.min(a.getZ(), b.getZ());
			this.maxX = Math.max(a.getX(), b.getX());
			this.maxY = Math.max(a.getY(), b.getY());
			this.maxZ = Math.max(a.getZ(), b.getZ());
			this.fill = fill;
			this.drops = drops;
			this.perTick = perTick;
			this.total = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
			this.x = minX;
			this.z = minZ;
			// excavate from the top down, fill from the bottom up
			this.y = fill == null ? maxY : minY;
		}

		/** Next position, or null when finished. */
		BlockPos next() {
			if (done >= total) return null;
			BlockPos pos = new BlockPos(x, y, z);
			done++;
			if (++x > maxX) {
				x = minX;
				if (++z > maxZ) {
					z = minZ;
					y += fill == null ? -1 : 1;
				}
			}
			return pos;
		}
	}
	private static int tickCount;

	/** A schematic being built a few blocks per tick, so you can watch it go up. */
	private static final class BuildJob {
		final UUID owner;
		final ServerLevel level;
		final List<Schematic.Entry> todo;
		final BlockPos origin;
		final Rotation rot;
		final int perTick;
		int next;

		BuildJob(UUID owner, ServerLevel level, Schematic schem, BlockPos origin, Rotation rot, int perTick) {
			this.owner = owner;
			this.level = level;
			this.origin = origin;
			this.rot = rot;
			this.perTick = perTick;
			// bottom layer first so it builds upwards
			this.todo = new ArrayList<>(schem.blocks);
			this.todo.sort((a, b) -> Integer.compare(a.pos().getY(), b.pos().getY()));
		}
	}

	private static void tick(MinecraftServer server) {
		tickCount++;
		runBuilds(server);
		runAreaJobs(server);
		runMineJobs(server);
		runRestores();
		ServerFeatures.tick(server, tickCount);
		MobControl.tick(server, tickCount);
		if (MINE_JOBS.isEmpty() && tickCount % 200 == 0) removeLeftoverBots(server);
		if (WATER_WALK.isEmpty() && ELYTRA_BOOST.isEmpty() && AUTO_ARMOR.isEmpty() && TUNNELLER.isEmpty()) return;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (AUTO_ARMOR.contains(p.getUUID()) && tickCount % 10 == 0) equipBestArmor(p);
			Integer tunnel = TUNNELLER.get(p.getUUID());
			if (tunnel != null && tickCount % 2 == 0) digTunnel(p, tunnel);
			UUID id = p.getUUID();
			boolean changed = false;
			if (WATER_WALK.contains(id) && p.isInWater() && !p.isShiftKeyDown() && !p.isFallFlying()) {
				Vec3 v = p.getDeltaMovement();
				if (v.y < 0.12) {
					p.setDeltaMovement(v.x, 0.12, v.z);
					changed = true;
				}
			}
			if (ELYTRA_BOOST.contains(id) && p.isFallFlying()) {
				// Elytra Flight: fly where you look at the chosen speed (Up/Down arrows = speed, Space/Ctrl = up/down)
				int level = ELYTRA_SPEED.getOrDefault(id, 3);
				Vec3 target = p.getLookAngle().scale(0.35 * level);
				// Space = climb, Ctrl = dive (straight up/down on top of the look direction)
				var in = p.getLastClientInput();
				double lift = 0.12 + 0.06 * level;
				if (in.jump() && !in.sprint()) target = new Vec3(target.x * 0.8, Math.max(target.y, 0) + lift, target.z * 0.8);
				else if (in.sprint() && !in.jump()) target = new Vec3(target.x * 0.8, Math.min(target.y, 0) - lift, target.z * 0.8);
				Vec3 v = p.getDeltaMovement();
				p.setDeltaMovement(v.add(target.subtract(v).scale(0.2)));
				changed = true;
			}
			if (changed) p.connection.send(new ClientboundSetEntityMotionPacket(p));
		}
	}

	private static int setAttr(CommandContext<CommandSourceStack> ctx, String what, Holder<Attribute> attr, double onValue, double offValue, boolean on) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		AttributeInstance inst = p.getAttribute(attr);
		if (inst != null) inst.setBaseValue(on ? onValue : offValue);
		return reply(ctx, what, on);
	}

	private static int setFlag(CommandContext<CommandSourceStack> ctx, String what, Set<UUID> set, boolean on) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		if (on) set.add(p.getUUID());
		else set.remove(p.getUUID());
		return reply(ctx, what, on);
	}

	private static int keepInventory(CommandContext<CommandSourceStack> ctx, boolean on) {
		var server = ctx.getSource().getServer();
		server.overworld().getGameRules().set(GameRules.KEEP_INVENTORY, on, server);
		return reply(ctx, "Keep Inventory", on);
	}

	private static int autoArmor(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		if (on) {
			AUTO_ARMOR.add(p.getUUID());
			equipBestArmor(p);
		} else {
			AUTO_ARMOR.remove(p.getUUID());
		}
		return reply(ctx, "Auto Armor", on);
	}

	/** Puts on the best armor found in the inventory. Returns how many pieces changed. */
	private static int equipBestArmor(ServerPlayer p) {
		Inventory inv = p.getInventory();
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		int swapped = 0;
		for (EquipmentSlot slot : slots) {
			int bestIndex = -1;
			int bestScore = armorScore(p.getItemBySlot(slot));
			int size = inv.getNonEquipmentItems().size();
			for (int i = 0; i < size; i++) {
				ItemStack st = inv.getItem(i);
				if (st.isEmpty() || st.is(Items.ELYTRA) || !st.has(DataComponents.EQUIPPABLE)) continue;
				if (p.getEquipmentSlotForItem(st) != slot) continue;
				int score = armorScore(st);
				if (score > bestScore) {
					bestScore = score;
					bestIndex = i;
				}
			}
			if (bestIndex >= 0) {
				ItemStack best = inv.getItem(bestIndex);
				ItemStack old = p.getItemBySlot(slot);
				inv.setItem(bestIndex, old.copy());
				p.setItemSlot(slot, best.copy());
				swapped++;
			}
		}
		if (swapped > 0) {
			p.sendOverlayMessage(Component.literal("\u00a75[Reliable] \u00a7fAuto Armor equipped \u00a7d" + swapped + "\u00a7f piece(s)"));
		}
		return swapped;
	}

	// ---------------- Auto Build ----------------
	private static void runBuilds(MinecraftServer server) {
		if (BUILDS.isEmpty()) return;
		var it = BUILDS.iterator();
		while (it.hasNext()) {
			BuildJob job = it.next();
			int placed = 0;
			while (job.next < job.todo.size() && placed < job.perTick) {
				Schematic.Entry e = job.todo.get(job.next++);
				BlockPos pos = Schematic.worldPos(job.origin, e.pos(), job.rot);
				BlockState st = e.state().rotate(job.rot);
				BlockState old = job.level.getBlockState(pos);
				if (old != st) {
					remember(job.owner, pos, old);
					job.level.setBlock(pos, st, 3, 512);
				}
				placed++;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(job.owner);
			if (job.next >= job.todo.size()) {
				if (owner != null) ServerFeatures.jobDone(owner, "build", job.todo.size(), "\u00a75[Reliable] \u00a7fAuto Build finished \u00a7d(" + job.todo.size() + " blocks)");
				it.remove();
			} else if (owner != null && tickCount % 10 == 0) {
				int pct = job.next * 100 / job.todo.size();
				owner.sendOverlayMessage(Component.literal("\u00a75[Reliable] \u00a7fBuilding... \u00a7d" + pct + "%"));
			}
		}
	}

	private static int build(CommandContext<CommandSourceStack> ctx, String file, int x, int y, int z, int rot, int speed) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		MinecraftServer server = ctx.getSource().getServer();
		Path folder = server.getFile("schematics");
		Path path = folder.resolve(file).normalize();
		if (!path.startsWith(folder.normalize()) || !Files.isRegularFile(path)) {
			ctx.getSource().sendFailure(Component.literal("Schematic not found on this server: " + file + " (put it in the server's schematics folder)"));
			return 0;
		}
		Schematic schem;
		try {
			schem = Schematic.load(path, p.level().registryAccess().lookupOrThrow(Registries.BLOCK));
		} catch (Exception e) {
			ctx.getSource().sendFailure(Component.literal("Could not read " + file + ": " + e.getMessage()));
			return 0;
		}
		BUILDS.removeIf(j -> j.owner.equals(p.getUUID()));
		startUndo(p.getUUID(), p.level());
		BUILDS.add(new BuildJob(p.getUUID(), p.level(), schem, new BlockPos(x, y, z), Schematic.rotation(rot), speed));
		ctx.getSource().sendSuccess(() -> Component.literal("\u00a75[Reliable] \u00a7fBuilding \u00a7d" + file + "\u00a7f (" + schem.blocks.size() + " blocks)"), false);
		return 1;
	}

	// ---------------- Excavator / Fill / Tunneller ----------------
	private static boolean canBreak(ServerLevel level, BlockPos pos, BlockState st) {
		return !st.isAir() && st.getDestroySpeed(level, pos) >= 0; // never bedrock, barriers, end portal frames...
	}

	private static void runAreaJobs(MinecraftServer server) {
		if (AREA_JOBS.isEmpty()) return;
		var it = AREA_JOBS.iterator();
		while (it.hasNext()) {
			AreaJob job = it.next();
			int work = 0, scanned = 0;
			while (work < job.perTick && scanned < job.perTick * 20) {
				BlockPos pos = job.next();
				if (pos == null) break;
				scanned++;
				if (!job.level.isLoaded(pos)) continue;
				BlockState have = job.level.getBlockState(pos);
				if (job.fill == null) {
					if (canBreak(job.level, pos, have)) {
						remember(job.owner, pos, have);
						job.level.destroyBlock(pos, job.drops);
						work++;
					}
				} else if (job.onlyReplace != null) {
					if (have.getBlock() == job.onlyReplace) {
						remember(job.owner, pos, have);
						job.level.setBlock(pos, job.fill, 3, 512);
						work++;
					}
				} else if (have != job.fill && (have.isAir() || have.canBeReplaced() || canBreak(job.level, pos, have))) {
					remember(job.owner, pos, have);
					job.level.setBlock(pos, job.fill, 3, 512);
					work++;
				}
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(job.owner);
			if (job.done >= job.total) {
				if (owner != null) ServerFeatures.jobDone(owner, "area", (int) job.total, "\u00a75[Reliable] \u00a7f" + (job.fill == null ? "Clear" : "Fill") + " finished");
				it.remove();
			} else if (owner != null && tickCount % 10 == 0) {
				owner.sendOverlayMessage(Component.literal("\u00a75[Reliable] \u00a7f" + (job.fill == null ? "Excavating" : "Filling") + "... \u00a7d" + (job.done * 100 / job.total) + "%"));
			}
		}
	}

	private static int area(CommandContext<CommandSourceStack> ctx, boolean excavate) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		BlockPos a = new BlockPos(IntegerArgumentType.getInteger(ctx, "x1"), IntegerArgumentType.getInteger(ctx, "y1"), IntegerArgumentType.getInteger(ctx, "z1"));
		BlockPos b = new BlockPos(IntegerArgumentType.getInteger(ctx, "x2"), IntegerArgumentType.getInteger(ctx, "y2"), IntegerArgumentType.getInteger(ctx, "z2"));
		int speed = IntegerArgumentType.getInteger(ctx, "speed");
		long volume = (long) (Math.abs(a.getX() - b.getX()) + 1) * (Math.abs(a.getY() - b.getY()) + 1) * (Math.abs(a.getZ() - b.getZ()) + 1);
		if (volume > MAX_AREA) {
			ctx.getSource().sendFailure(Component.literal("Area too big (" + volume + " blocks, max " + MAX_AREA + ")"));
			return 0;
		}
		BlockState fill = null;
		boolean drops = false;
		if (excavate) {
			drops = BoolArgumentType.getBool(ctx, "drops");
		} else {
			ItemStack held = p.getMainHandItem();
			if (!(held.getItem() instanceof BlockItem bi)) {
				ctx.getSource().sendFailure(Component.literal("Hold the block you want to fill with"));
				return 0;
			}
			fill = bi.getBlock().defaultBlockState();
		}
		AREA_JOBS.removeIf(j -> j.owner.equals(p.getUUID()));
		startUndo(p.getUUID(), p.level());
		AREA_JOBS.add(new AreaJob(p.getUUID(), p.level(), a, b, fill, drops, speed));
		String what = excavate ? "Clearing" : "Filling with " + fill.getBlock().getName().getString();
		ctx.getSource().sendSuccess(() -> Component.literal("\u00a75[Reliable] \u00a7f" + what + " \u00a7d" + volume + "\u00a7f blocks"), false);
		return 1;
	}

	private static boolean minable(ServerLevel level, BlockPos pos, BlockState st) {
		return canBreak(level, pos, st) && st.getFluidState().isEmpty();
	}

	private static void runMineJobs(MinecraftServer server) {
		if (MINE_JOBS.isEmpty()) return;
		var it = MINE_JOBS.iterator();
		while (it.hasNext()) {
			MineJob job = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(job.owner);
			if (p == null || p.level() != job.level) { // owner left / changed dimension: stop
				job.discardBots();
				it.remove();
				continue;
			}
			boolean anyWorking = false;
			for (Bot bot : job.bots) {
				// pick the next block
				if (bot.target == null && !job.exhausted) {
					BlockPos next;
					while ((next = job.area.next()) != null) {
						if (!job.level.isLoaded(next)) continue;
						if (!minable(job.level, next, job.level.getBlockState(next))) continue;
						boolean taken = false;
						for (Bot o : job.bots) if (next.equals(o.target)) taken = true;
						if (taken) continue;
						bot.target = next;
						bot.progress = 0;
						break;
					}
					if (next == null) job.exhausted = true;
				}
				if (bot.target == null) continue;
				anyWorking = true;

				// spawn / move the bot next to its block
				double bx = bot.target.getX() + 0.5, by = bot.target.getY() + 1.0, bz = bot.target.getZ() + 0.5;
				if (bot.stand == null || bot.stand.isRemoved()) {
					bot.stand = new ArmorStand(job.level, bx, by, bz);
					bot.stand.setShowArms(true);
					bot.stand.setNoBasePlate(true);
					bot.stand.setNoGravity(true);
					bot.stand.setSilent(true);
					bot.stand.setGlowingTag(true);
					bot.stand.addTag("slayer_miner");
					bot.stand.setCustomName(Component.literal("\u00a75\u26cf \u00a7dReliable Miner"));
					bot.stand.setCustomNameVisible(true);
					bot.stand.setItemSlot(EquipmentSlot.MAINHAND, botTool().copy());
					job.level.addFreshEntity(bot.stand);
				} else {
					// glide toward the block instead of jumping there
					double nx = bot.stand.getX() + (bx - bot.stand.getX()) * 0.35;
					double ny = bot.stand.getY() + (by - bot.stand.getY()) * 0.35;
					double nz = bot.stand.getZ() + (bz - bot.stand.getZ()) * 0.35;
					bot.stand.teleportTo(nx, ny, nz);
				}

				BlockState st = job.level.getBlockState(bot.target);
				if (!minable(job.level, bot.target, st)) { // someone else broke it
					job.level.destroyBlockProgress(bot.breakerId, bot.target, -1);
					bot.target = null;
					continue;
				}

				// bots mine like a Netherite Pickaxe with Efficiency V (they always have the right tool)
				float hardness = st.getDestroySpeed(job.level, bot.target);
				float perTick = hardness <= 0 ? 1f : BOT_TOOL_SPEED / hardness / 30f;
				bot.progress += perTick * job.speed;

				if (bot.progress < 1f) {
					job.level.destroyBlockProgress(bot.breakerId, bot.target, (int) (bot.progress * 10));
					continue;
				}

				// mined! drops as if broken with a netherite pickaxe (no Fortune / Silk Touch)
				for (ItemStack drop : Block.getDrops(st, job.level, bot.target, job.level.getBlockEntity(bot.target), p, botTool())) {
					if (!job.toInventory || !p.getInventory().add(drop)) Block.popResource(job.level, bot.target, drop);
				}
				job.level.destroyBlockProgress(bot.breakerId, bot.target, -1);
				job.level.destroyBlock(bot.target, false, p);
				job.mined++;
				bot.target = null;
			}

			if (!anyWorking && job.exhausted) {
				ServerFeatures.jobDone(p, "mine", job.mined, "\u00a75[Reliable] \u00a7fExcavator bot finished - mined \u00a7d" + job.mined + "\u00a7f blocks");
				job.discardBots();
				it.remove();
			} else if (tickCount % 10 == 0) {
				long pct = job.area.done * 100 / Math.max(1, job.area.total);
				p.sendOverlayMessage(Component.literal("\u00a75\u26cf \u00a7fExcavator bot: \u00a7d" + pct + "%\u00a7f  (" + job.mined + " mined)"));
			}
		}
	}

	private static int mine(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		BlockPos a = new BlockPos(IntegerArgumentType.getInteger(ctx, "x1"), IntegerArgumentType.getInteger(ctx, "y1"), IntegerArgumentType.getInteger(ctx, "z1"));
		BlockPos b = new BlockPos(IntegerArgumentType.getInteger(ctx, "x2"), IntegerArgumentType.getInteger(ctx, "y2"), IntegerArgumentType.getInteger(ctx, "z2"));
		long volume = (long) (Math.abs(a.getX() - b.getX()) + 1) * (Math.abs(a.getY() - b.getY()) + 1) * (Math.abs(a.getZ() - b.getZ()) + 1);
		if (volume > MAX_AREA) {
			ctx.getSource().sendFailure(Component.literal("Area too big (" + volume + " blocks, max " + MAX_AREA + ")"));
			return 0;
		}
		int bots = IntegerArgumentType.getInteger(ctx, "bots");
		int speed = IntegerArgumentType.getInteger(ctx, "speed");
		boolean toInv = BoolArgumentType.getBool(ctx, "toinventory");
		stopJobs(p.getUUID());
		MINE_JOBS.add(new MineJob(p.getUUID(), p.level(), a, b, bots, speed, toInv));
		p.sendOverlayMessage(Component.literal("\u00a75\u26cf \u00a7fExcavator bot started: \u00a7d" + volume + "\u00a7f blocks"));
		return 1;
	}

	private static int replace(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		BlockPos a = new BlockPos(IntegerArgumentType.getInteger(ctx, "x1"), IntegerArgumentType.getInteger(ctx, "y1"), IntegerArgumentType.getInteger(ctx, "z1"));
		BlockPos b = new BlockPos(IntegerArgumentType.getInteger(ctx, "x2"), IntegerArgumentType.getInteger(ctx, "y2"), IntegerArgumentType.getInteger(ctx, "z2"));
		if (!(p.getOffhandItem().getItem() instanceof BlockItem from) || !(p.getMainHandItem().getItem() instanceof BlockItem to)) {
			ctx.getSource().sendFailure(Component.literal("Hold the block to REPLACE in your off hand and the NEW block in your main hand"));
			return 0;
		}
		AREA_JOBS.removeIf(j -> j.owner.equals(p.getUUID()));
		startUndo(p.getUUID(), p.level());
		AreaJob job = new AreaJob(p.getUUID(), p.level(), a, b, to.getBlock().defaultBlockState(), false, IntegerArgumentType.getInteger(ctx, "speed"));
		job.onlyReplace = from.getBlock();
		AREA_JOBS.add(job);
		ctx.getSource().sendSuccess(() -> Component.literal("\u00a75[Reliable] \u00a7fReplacing \u00a7d" + from.getBlock().getName().getString()
				+ "\u00a7f with \u00a7d" + to.getBlock().getName().getString()), false);
		return 1;
	}

	private static int undo(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		stopJobs(p.getUUID());
		Undo u = UNDO.remove(p.getUUID());
		if (u == null || u.before.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("Nothing to undo"));
			return 0;
		}
		RESTORES.add(new Restore(p.getUUID(), u));
		int n = u.before.size();
		ctx.getSource().sendSuccess(() -> Component.literal("\u00a75[Reliable] \u00a7fUndoing \u00a7d" + n + "\u00a7f block change(s)"
				+ (u.overflow ? " (only the first " + MAX_UNDO + " could be saved)" : "")), false);
		return 1;
	}

	private static int copy(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		BlockPos a = new BlockPos(IntegerArgumentType.getInteger(ctx, "x1"), IntegerArgumentType.getInteger(ctx, "y1"), IntegerArgumentType.getInteger(ctx, "z1"));
		BlockPos b = new BlockPos(IntegerArgumentType.getInteger(ctx, "x2"), IntegerArgumentType.getInteger(ctx, "y2"), IntegerArgumentType.getInteger(ctx, "z2"));
		String name = StringArgumentType.getString(ctx, "name").replaceAll("[^A-Za-z0-9_ -]", "");
		if (name.isEmpty()) name = "copy";
		BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
		var size = new net.minecraft.core.Vec3i(Math.abs(a.getX() - b.getX()) + 1, Math.abs(a.getY() - b.getY()) + 1, Math.abs(a.getZ() - b.getZ()) + 1);
		try {
			var template = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate();
			template.fillFromWorld(p.level(), min, size, false, List.of());
			Path folder = ctx.getSource().getServer().getFile("schematics");
			Files.createDirectories(folder);
			Path file = folder.resolve(name + ".nbt");
			net.minecraft.nbt.NbtIo.writeCompressed(template.save(new net.minecraft.nbt.CompoundTag()), file);
			String fname = file.getFileName().toString();
			ctx.getSource().sendSuccess(() -> Component.literal("\u00a75[Reliable] \u00a7fSaved \u00a7d" + fname
					+ "\u00a7f to the schematics folder (Build > Reload Files)"), false);
			return 1;
		} catch (Exception e) {
			ctx.getSource().sendFailure(Component.literal("Could not save: " + e.getMessage()));
			return 0;
		}
	}

	private static int setRule(CommandContext<CommandSourceStack> ctx, String rule, boolean on) {
		var server = ctx.getSource().getServer();
		var rules = server.overworld().getGameRules();
		switch (rule) {
			case "freezetime" -> rules.set(GameRules.ADVANCE_TIME, !on, server);
			case "mobspawning" -> rules.set(GameRules.SPAWN_MOBS, on, server);
			case "firespread" -> rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, on ? 128 : 0, server);
			default -> {
			}
		}
		return reply(ctx, rule, on);
	}

	private static int setFeature(CommandContext<CommandSourceStack> ctx, String what, Set<UUID> set, boolean on) throws CommandSyntaxException {
		return setFlag(ctx, what, set, on);
	}

	/** Removes miner bots left behind (e.g. the world closed while a job was running). */
	private static void removeLeftoverBots(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			List<net.minecraft.world.entity.Entity> old = new ArrayList<>();
			for (var e : level.getAllEntities()) if (e.entityTags().contains("slayer_miner")) old.add(e);
			old.forEach(net.minecraft.world.entity.Entity::discard);
		}
	}

	/** Stops every build / area / mining job of a player. Returns true if something was running. */
	private static boolean stopJobs(UUID id) {
		boolean had = BUILDS.removeIf(j -> j.owner.equals(id));
		had |= AREA_JOBS.removeIf(j -> j.owner.equals(id));
		var it = MINE_JOBS.iterator();
		while (it.hasNext()) {
			MineJob j = it.next();
			if (j.owner.equals(id)) {
				j.discardBots();
				it.remove();
				had = true;
			}
		}
		return had;
	}

	/** Digs the blocks in front of the player while they walk. */
	/** Singleplayer: the client turns the Tunneller on / off directly (no command, no cheats needed). */
	public static void setTunnel(UUID id, int size) {
		if (size <= 0) TUNNELLER.remove(id);
		else TUNNELLER.put(id, size);
	}

	private static void digTunnel(ServerPlayer p, int size) {
		ServerLevel level = p.level();
		Direction facing = p.getDirection();
		Direction side = facing.getClockWise();
		BlockPos feet = p.blockPosition();
		int half = size - 1;             // 0, 1, 2 blocks to each side
		int height = size == 1 ? 2 : size * 2 - 1; // 2, 3, 5 tall
		for (int fwd = 1; fwd <= 2; fwd++) {
			for (int s = -half; s <= half; s++) {
				for (int up = 0; up < height; up++) {
					BlockPos pos = feet.relative(facing, fwd).relative(side, s).above(up);
					BlockState st = level.getBlockState(pos);
					if (canBreak(level, pos, st) && st.getFluidState().isEmpty()) level.destroyBlock(pos, true, p);
				}
			}
		}
	}

	private static int stopBuild(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		boolean had = stopJobs(p.getUUID());
		if (had) p.sendOverlayMessage(Component.literal("\u00a75[Reliable] \u00a7fStopped"));
		return 1;
	}

	/** Durability is a good stand-in for armor tier (netherite > diamond > iron > chain > gold > leather). */
	private static int armorScore(ItemStack st) {
		if (st.isEmpty()) return -1;
		return st.getMaxDamage();
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		var slayerNode = dispatcher.register(Commands.literal("slayer")
				.requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
				.then(Commands.literal("fly")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> fly(ctx, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("god")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> god(ctx, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("nightvision")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> nightVision(ctx, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("speed")
						.then(Commands.argument("level", IntegerArgumentType.integer(1, 10)).executes(ctx -> speed(ctx, IntegerArgumentType.getInteger(ctx, "level")))))
				.then(Commands.literal("step")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> setAttr(ctx, "Step", Attributes.STEP_HEIGHT, 1.25, 0.6, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("nofall")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> setAttr(ctx, "No Fall Damage", Attributes.FALL_DAMAGE_MULTIPLIER, 0.0, 1.0, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("instamine")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> setAttr(ctx, "Instant Mine", Attributes.BLOCK_BREAK_SPEED, 60.0, 1.0, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("waterwalk")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> setFlag(ctx, "Water Walk", WATER_WALK, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("elytra")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> setFlag(ctx, "Elytra Boost", ELYTRA_BOOST, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("keepinv")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> keepInventory(ctx, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("autoarmor")
						.then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> autoArmor(ctx, BoolArgumentType.getBool(ctx, "on")))))
				.then(Commands.literal("elytraspeed")
						.then(Commands.argument("level", IntegerArgumentType.integer(1, 10)).executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							ELYTRA_SPEED.put(p.getUUID(), IntegerArgumentType.getInteger(ctx, "level"));
							return 1;
						})))
				.then(Commands.literal("build")
						.then(Commands.argument("file", StringArgumentType.string())
								.then(Commands.argument("x", IntegerArgumentType.integer())
										.then(Commands.argument("y", IntegerArgumentType.integer())
												.then(Commands.argument("z", IntegerArgumentType.integer())
														.then(Commands.argument("rotation", IntegerArgumentType.integer(0, 3))
																.then(Commands.argument("speed", IntegerArgumentType.integer(1, 1000))
																		.executes(ctx -> build(ctx,
																				StringArgumentType.getString(ctx, "file"),
																				IntegerArgumentType.getInteger(ctx, "x"),
																				IntegerArgumentType.getInteger(ctx, "y"),
																				IntegerArgumentType.getInteger(ctx, "z"),
																				IntegerArgumentType.getInteger(ctx, "rotation"),
																				IntegerArgumentType.getInteger(ctx, "speed"))))))))))
				.then(Commands.literal("buildstop").executes(SlayerServer::stopBuild))
				.then(Commands.literal("excavate").then(areaArgs(
						Commands.argument("drops", BoolArgumentType.bool()).executes(ctx -> area(ctx, true)))))
				.then(Commands.literal("fill").then(areaArgs(null)))
				.then(Commands.literal("mine").then(corners(
						Commands.argument("bots", IntegerArgumentType.integer(1, 5))
								.then(Commands.argument("speed", IntegerArgumentType.integer(1, 20))
										.then(Commands.argument("toinventory", BoolArgumentType.bool()).executes(SlayerServer::mine))))))
				.then(Commands.literal("replace").then(corners(
						Commands.argument("speed", IntegerArgumentType.integer(1, 5000)).executes(SlayerServer::replace))))
				.then(Commands.literal("copy").then(corners(
						Commands.argument("name", StringArgumentType.string()).executes(SlayerServer::copy))))
				.then(Commands.literal("undo").executes(SlayerServer::undo))
				.then(toggle("magnet", "Magnet", ServerFeatures.MAGNET))
				.then(toggle("autosmelt", "Auto Smelt", ServerFeatures.AUTO_SMELT))
				.then(toggle("veinminer", "Vein Miner", ServerFeatures.VEIN_MINER))
				.then(toggle("treefeller", "Tree Feller", ServerFeatures.TREE_FELLER))
				.then(toggle("infinitefood", "Infinite Food", ServerFeatures.INFINITE_FOOD))
				.then(toggle("respawnhere", "Respawn Here", ServerFeatures.RESPAWN_HERE))
				.then(rule("freezetime"))
				.then(rule("mobspawning"))
				.then(rule("firespread"))
				.then(Commands.literal("difficulty")
						.then(Commands.argument("level", IntegerArgumentType.integer(0, 3)).executes(ctx -> {
							var d = net.minecraft.world.Difficulty.byId(IntegerArgumentType.getInteger(ctx, "level"));
							ctx.getSource().getServer().setDifficulty(d, true);
							ctx.getSource().sendSuccess(() -> Component.literal("\u00a75[Reliable] \u00a7fDifficulty: \u00a7d" + d.getDisplayName().getString()), false);
							return 1;
						})))
				.then(Commands.literal("tunnel")
						.then(Commands.argument("size", IntegerArgumentType.integer(0, 3)).executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							int size = IntegerArgumentType.getInteger(ctx, "size");
							if (size == 0) TUNNELLER.remove(p.getUUID());
							else TUNNELLER.put(p.getUUID(), size);
							return reply(ctx, "Tunneller", size > 0);
						})))
				.then(Commands.literal("mobfollow")
						.then(Commands.argument("radius", IntegerArgumentType.integer(0, 300))
								.then(Commands.argument("mobs", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
									ServerPlayer p = ctx.getSource().getPlayerOrException();
									int r = IntegerArgumentType.getInteger(ctx, "radius");
									MobControl.setFollow(p, r, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "mobs"));
									return reply(ctx, "Mobs follow you", r > 0);
								}))))
				.then(Commands.literal("mobfreeze")
						.then(Commands.argument("radius", IntegerArgumentType.integer(1, 300))
								.then(Commands.argument("on", BoolArgumentType.bool())
										.then(Commands.argument("mobs", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
											ServerPlayer p = ctx.getSource().getPlayerOrException();
											boolean on = BoolArgumentType.getBool(ctx, "on");
											int n = MobControl.freeze(p, IntegerArgumentType.getInteger(ctx, "radius"),
													com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "mobs"), on);
											p.sendOverlayMessage(Component.literal("\u00a75[Reliable] \u00a7f" + (on ? "Froze " : "Unfroze ") + "\u00a7d" + n + "\u00a7f mobs"));
											return 1;
										})))))
				.then(Commands.literal("hoppers")
						.then(Commands.argument("speed", IntegerArgumentType.integer(1, 8)).executes(ctx -> {
							int s = IntegerArgumentType.getInteger(ctx, "speed");
							ServerFeatures.hopperSpeed = s;
							return reply(ctx, "Faster Hoppers " + (s > 1 ? s + "x" : ""), s > 1);
						})))
				.then(Commands.literal("heal").executes(SlayerServer::heal))
				.then(Commands.literal("feed").executes(SlayerServer::feed))
		);
		// same commands as /reliable (the new name)
		dispatcher.register(Commands.literal("reliable")
				.requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
				.redirect(slayerNode));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> toggle(String cmd, String name, Set<UUID> set) {
		return Commands.literal(cmd).then(Commands.argument("on", BoolArgumentType.bool())
				.executes(ctx -> setFlag(ctx, name, set, BoolArgumentType.getBool(ctx, "on"))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> rule(String cmd) {
		return Commands.literal(cmd).then(Commands.argument("on", BoolArgumentType.bool())
				.executes(ctx -> setRule(ctx, cmd, BoolArgumentType.getBool(ctx, "on"))));
	}

	/** x1 y1 z1 x2 y2 z2 then whatever comes next */
	private static RequiredArgumentBuilder<CommandSourceStack, Integer> corners(RequiredArgumentBuilder<CommandSourceStack, ?> next) {
		return Commands.argument("x1", IntegerArgumentType.integer())
				.then(Commands.argument("y1", IntegerArgumentType.integer())
						.then(Commands.argument("z1", IntegerArgumentType.integer())
								.then(Commands.argument("x2", IntegerArgumentType.integer())
										.then(Commands.argument("y2", IntegerArgumentType.integer())
												.then(Commands.argument("z2", IntegerArgumentType.integer())
														.then(next))))));
	}

	/** x1 y1 z1 x2 y2 z2 speed [extra] */
	private static RequiredArgumentBuilder<CommandSourceStack, Integer> areaArgs(RequiredArgumentBuilder<CommandSourceStack, Boolean> extra) {
		var speed = Commands.argument("speed", IntegerArgumentType.integer(1, 5000));
		if (extra != null) speed.then(extra);
		else speed.executes(ctx -> area(ctx, false));
		return Commands.argument("x1", IntegerArgumentType.integer())
				.then(Commands.argument("y1", IntegerArgumentType.integer())
						.then(Commands.argument("z1", IntegerArgumentType.integer())
								.then(Commands.argument("x2", IntegerArgumentType.integer())
										.then(Commands.argument("y2", IntegerArgumentType.integer())
												.then(Commands.argument("z2", IntegerArgumentType.integer())
														.then(speed))))));
	}

	private static int fly(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		p.getAbilities().mayfly = on || p.isCreative() || p.isSpectator();
		if (!p.getAbilities().mayfly) p.getAbilities().flying = false;
		p.onUpdateAbilities();
		return reply(ctx, "Flight", on);
	}

	private static int god(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		p.getAbilities().invulnerable = on || p.isCreative() || p.isSpectator();
		p.onUpdateAbilities();
		return reply(ctx, "God Mode", on);
	}

	private static int nightVision(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		if (on) {
			p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		} else {
			p.removeEffect(MobEffects.NIGHT_VISION);
		}
		return reply(ctx, "Night Vision", on);
	}

	private static int speed(CommandContext<CommandSourceStack> ctx, int level) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		// Vanilla defaults: walk 0.1, fly 0.05. Level 1 = normal.
		float mult = 1.0f + (level - 1) * 0.35f;
		AttributeInstance move = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (move != null) move.setBaseValue(0.1 * mult);
		p.getAbilities().setFlyingSpeed(0.05f * mult);
		p.onUpdateAbilities();
		ctx.getSource().sendSuccess(() -> Component.literal("§5[Reliable] §fSpeed set to §d" + level), false);
		return 1;
	}

	private static int heal(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		p.setHealth(p.getMaxHealth());
		p.clearFire();
		ctx.getSource().sendSuccess(() -> Component.literal("§5[Reliable] §fHealed"), false);
		return 1;
	}

	private static int feed(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		p.getFoodData().setFoodLevel(20);
		p.getFoodData().setSaturation(20.0f);
		ctx.getSource().sendSuccess(() -> Component.literal("§5[Reliable] §fFed"), false);
		return 1;
	}

	private static int reply(CommandContext<CommandSourceStack> ctx, String what, boolean on) {
		Component msg = Component.literal("\u00a75[Reliable] \u00a7f" + what + " " + (on ? "\u00a7aON" : "\u00a7cOFF"));
		ServerPlayer p = ctx.getSource().getPlayer();
		if (p != null) p.sendOverlayMessage(msg);
		else ctx.getSource().sendSuccess(() -> msg, false);
		return 1;
	}
}
