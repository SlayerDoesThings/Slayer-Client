package dev.slayer.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mob AI Control (server side, used in singleplayer directly and on Reliable Client servers by command):
 * - Follow: the mobs' own walking / attacking is switched off and they pathfind to you.
 * - Freeze: the mobs' AI is turned off (they stand still), unfreeze turns it back on.
 * Filter: "all", "hostile", "passive" or an entity id like "cow" / "minecraft:cow".
 */
public final class MobControl {
	private record Follow(int radius, String filter, Set<UUID> mobs) {
	}

	private static final Map<UUID, Follow> FOLLOW = new HashMap<>();
	/** Mobs each player froze, so unfreeze only touches those. */
	private static final Map<UUID, Set<UUID>> FROZEN = new HashMap<>();

	private MobControl() {
	}

	public static boolean matches(Mob m, String filter) {
		if (filter == null || filter.equals("all")) return true;
		if (filter.equals("hostile")) return m instanceof Enemy;
		if (filter.equals("passive")) return !(m instanceof Enemy);
		var key = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
		return key.getPath().equals(filter) || key.toString().equals(filter);
	}

	// ---------------------------------------------------------------- follow

	public static void setFollow(ServerPlayer p, int radius, String filter) {
		stopFollow(p);
		if (radius > 0) FOLLOW.put(p.getUUID(), new Follow(radius, filter, new HashSet<>()));
	}

	public static void stopFollow(ServerPlayer p) {
		Follow f = FOLLOW.remove(p.getUUID());
		if (f == null) return;
		for (UUID id : f.mobs) {
			Entity e = p.level().getEntity(id);
			if (e instanceof Mob m) release(m);
		}
	}

	private static net.minecraft.world.entity.ai.goal.GoalSelector goals(Mob m) {
		return ((dev.slayer.client.servermixin.MobAccessor) m).slayer$goals();
	}

	private static net.minecraft.world.entity.ai.goal.GoalSelector targets(Mob m) {
		return ((dev.slayer.client.servermixin.MobAccessor) m).slayer$targets();
	}

	private static void release(Mob m) {
		goals(m).enableControlFlag(Goal.Flag.MOVE);
		goals(m).enableControlFlag(Goal.Flag.JUMP);
		targets(m).enableControlFlag(Goal.Flag.TARGET);
		m.getNavigation().stop();
	}

	// ---------------------------------------------------------------- freeze

	public static int freeze(ServerPlayer p, int radius, String filter, boolean on) {
		ServerLevel level = p.level();
		int n = 0;
		Set<UUID> mine = FROZEN.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
		if (on) {
			for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(radius), m -> matches(m, filter))) {
				if (m.distanceTo(p) > radius) continue;
				if (!m.isNoAi()) {
					m.setNoAi(true);
					mine.add(m.getUUID());
					n++;
				}
			}
		} else {
			for (UUID id : mine) {
				Entity e = level.getEntity(id);
				if (e instanceof Mob m) {
					m.setNoAi(false);
					n++;
				}
			}
			mine.clear();
		}
		return n;
	}

	// ---------------------------------------------------------------- tick (called every server tick)

	public static void tick(MinecraftServer server, int tickCount) {
		if (FOLLOW.isEmpty() || tickCount % 5 != 0) return;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Follow f = FOLLOW.get(p.getUUID());
			if (f == null) continue;
			for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(f.radius), m -> matches(m, f.filter))) {
				if (m.isNoAi() || m.distanceTo(p) > f.radius) continue;
				if (f.mobs.add(m.getUUID())) {
					// their own walking + picking targets is switched off: only we move them now
					goals(m).disableControlFlag(Goal.Flag.MOVE);
					goals(m).disableControlFlag(Goal.Flag.JUMP);
					targets(m).disableControlFlag(Goal.Flag.TARGET);
					m.setTarget(null);
				}
				if (m.distanceTo(p) > 2.5) m.getNavigation().moveTo(p, 1.2);
				else m.getNavigation().stop();
			}
		}
	}
}
