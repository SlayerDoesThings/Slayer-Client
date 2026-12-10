package dev.slayer.client;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-side toggles: Magnet, Auto Smelt, Vein Miner, Tree Feller, Infinite Food, Respawn Here + the client handshake. */
public final class ServerFeatures {
	/** Sent to players who have Reliable Client so their menu knows this server supports the server panels. */
	public record Hello() implements CustomPacketPayload {
		public static final Type<Hello> TYPE = new Type<>(Identifier.fromNamespaceAndPath(SlayerServer.MOD_ID, "hello"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hello> CODEC = StreamCodec.unit(new Hello());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Tells the client a job (mine/build/area/undo) finished, so the menu can switch off and show a toast. */
	public record JobDone(String kind, int count) implements CustomPacketPayload {
		public static final Type<JobDone> TYPE = new Type<>(Identifier.fromNamespaceAndPath(SlayerServer.MOD_ID, "job_done"));
		public static final StreamCodec<RegistryFriendlyByteBuf, JobDone> CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, JobDone::kind, ByteBufCodecs.VAR_INT, JobDone::count, JobDone::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Sends JobDone if the player has Reliable Client, otherwise a chat message. Returns nothing. */
	public static void jobDone(ServerPlayer p, String kind, int count, String fallback) {
		if (ServerPlayNetworking.canSend(p, JobDone.TYPE)) ServerPlayNetworking.send(p, new JobDone(kind, count));
		else p.sendSystemMessage(net.minecraft.network.chat.Component.literal(fallback));
	}

	/** Faster Hoppers: 1 = normal, 2..8 = that many times faster (whole server). */
	public static volatile int hopperSpeed = 1;

	public static final Set<UUID> MAGNET = new HashSet<>();
	public static final Set<UUID> AUTO_SMELT = new HashSet<>();
	public static final Set<UUID> VEIN_MINER = new HashSet<>();
	public static final Set<UUID> TREE_FELLER = new HashSet<>();
	public static final Set<UUID> INFINITE_FOOD = new HashSet<>();
	public static final Set<UUID> RESPAWN_HERE = new HashSet<>();
	private static final Map<UUID, double[]> DEATH_POS = new HashMap<>();
	private static boolean breakingChain;

	private ServerFeatures() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Hello.TYPE, Hello.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(JobDone.TYPE, JobDone.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (ServerPlayNetworking.canSend(handler, Hello.TYPE)) sender.sendPacket(new Hello());
		});

		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
			if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp) || sp.isCreative()) return true;
			if (!AUTO_SMELT.contains(sp.getUUID()) || !sp.hasCorrectToolForDrops(state)) return true;
			// Auto Smelt: drop the smelted item instead
			if (!dropSmelted(sl, sp, pos, state)) return true;
			sl.destroyBlock(pos, false, sp);
			damageTool(sp);
			chain(sl, sp, pos, state);
			return false;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp && !sp.isCreative()) chain(sl, sp, pos, state);
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p && RESPAWN_HERE.contains(p.getUUID())) {
				DEATH_POS.put(p.getUUID(), new double[]{p.getX(), p.getY(), p.getZ()});
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			double[] at = DEATH_POS.remove(newPlayer.getUUID());
			if (at != null && !alive && oldPlayer.level() == newPlayer.level()) newPlayer.teleportTo(at[0], at[1], at[2]);
		});
	}

	public static void tick(MinecraftServer server, int tickCount) {
		if (MAGNET.isEmpty() && INFINITE_FOOD.isEmpty()) return;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (INFINITE_FOOD.contains(p.getUUID())) {
				p.getFoodData().setFoodLevel(20);
				p.getFoodData().setSaturation(5f);
			}
			if (MAGNET.contains(p.getUUID()) && tickCount % 2 == 0) {
				for (ItemEntity item : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(8))) {
					if (!item.hasPickUpDelay()) item.teleportTo(p.getX(), p.getY() + 0.2, p.getZ());
				}
			}
		}
	}

	// ---------------- helpers ----------------
	private static boolean isOre(BlockState st) {
		String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
		return id.endsWith("_ore") || id.equals("ancient_debris");
	}

	/** Drops smelted versions of the block's drops. Returns false if nothing could be smelted. */
	private static boolean dropSmelted(ServerLevel level, ServerPlayer p, BlockPos pos, BlockState st) {
		List<ItemStack> drops = Block.getDrops(st, level, pos, level.getBlockEntity(pos), p, p.getMainHandItem());
		boolean any = false;
		List<ItemStack> out = new ArrayList<>();
		for (ItemStack d : drops) {
			ItemStack smelted = smelt(level, d);
			if (smelted != null) {
				any = true;
				out.add(smelted);
			} else {
				out.add(d);
			}
		}
		if (!any) return false;
		for (ItemStack s : out) Block.popResource(level, pos, s);
		return true;
	}

	private static ItemStack smelt(ServerLevel level, ItemStack in) {
		var recipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(in), level);
		if (recipe.isEmpty()) return null;
		ItemStack result = recipe.get().value().assemble(new SingleRecipeInput(in));
		if (result.isEmpty()) return null;
		result.setCount(result.getCount() * in.getCount());
		return result;
	}

	private static boolean damageTool(ServerPlayer p) {
		ItemStack tool = p.getMainHandItem();
		if (!tool.isDamageableItem()) return true;
		tool.hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
		return !p.getMainHandItem().isEmpty();
	}

	/** Vein Miner / Tree Feller: break every connected block of the same kind. */
	private static void chain(ServerLevel level, ServerPlayer p, BlockPos start, BlockState st) {
		if (breakingChain) return;
		boolean ore = VEIN_MINER.contains(p.getUUID()) && isOre(st);
		boolean log = TREE_FELLER.contains(p.getUUID()) && st.is(BlockTags.LOGS);
		if (!ore && !log) return;
		int limit = ore ? 64 : 256;
		boolean smelt = AUTO_SMELT.contains(p.getUUID());
		Block block = st.getBlock();
		breakingChain = true;
		try {
			ArrayDeque<BlockPos> queue = new ArrayDeque<>();
			Set<BlockPos> seen = new HashSet<>();
			queue.add(start);
			seen.add(start);
			int broken = 0;
			while (!queue.isEmpty() && broken < limit) {
				BlockPos cur = queue.poll();
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						for (int dz = -1; dz <= 1; dz++) {
							BlockPos n = cur.offset(dx, dy, dz);
							if (!seen.add(n)) continue;
							BlockState ns = level.getBlockState(n);
							boolean same = log ? ns.is(BlockTags.LOGS) : ns.getBlock() == block;
							if (!same) continue;
							queue.add(n);
							if (smelt && p.hasCorrectToolForDrops(ns) && dropSmelted(level, p, n, ns)) level.destroyBlock(n, false, p);
							else level.destroyBlock(n, p.hasCorrectToolForDrops(ns), p);
							broken++;
							if (!damageTool(p) || broken >= limit) return;
						}
					}
				}
			}
		} finally {
			breakingChain = false;
		}
	}
}
