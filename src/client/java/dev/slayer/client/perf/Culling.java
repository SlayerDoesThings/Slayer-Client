package dev.slayer.client.perf;

import dev.slayer.client.module.Modules;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Occlusion + distance culling with a small cache: each mob / block entity is re-checked every few ticks
 * (staggered), so the cost stays tiny even with hundreds of them. Results: value = (tick << 1) | visibleBit.
 */
public final class Culling {
	private static final HashMap<Integer, Long> ENTITIES = new HashMap<>(512);
	private static final HashMap<Long, Long> BLOCKS = new HashMap<>(1024);
	private static Level lastLevel;
	private static int particlesThisTick;
	private static final int RECHECK = 5;

	private Culling() {}

	private static boolean on() {
		return Modules.FPS_BOOST.isEnabled();
	}

	private static long tick(Minecraft mc) {
		return mc.level == null ? 0 : mc.level.getGameTime();
	}

	private static void levelCheck(Minecraft mc) {
		if (mc.level != lastLevel) {
			lastLevel = mc.level;
			ENTITIES.clear();
			BLOCKS.clear();
		}
		if (ENTITIES.size() > 8192) ENTITIES.clear();
		if (BLOCKS.size() > 16384) BLOCKS.clear();
	}

	/** true = don't draw this mob this frame. */
	public static boolean hideEntity(Entity e, double camX, double camY, double camZ) {
		if (!on()) return false;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || e == mc.getCameraEntity() || e == mc.player) return false;
		if (mc.player != null && (e.hasPassenger(mc.player) || mc.player.getVehicle() == e || e.getVehicle() == mc.player)) return false;
		if (e.isCurrentlyGlowing() || Modules.ESP.isEnabled()) return false;
		double dx = e.getX() - camX, dy = e.getY() - camY, dz = e.getZ() - camZ;
		double d2 = dx * dx + dy * dy + dz * dz;
		double max = Modules.FPS_BOOST.entityDistance.value;
		boolean player = e instanceof Player;
		if (!player && d2 > max * max) return true;
		if (!Modules.FPS_BOOST.entityCulling.value || d2 < 10 * 10) return false;
		levelCheck(mc);
		long now = tick(mc);
		long c = ENTITIES.getOrDefault(e.getId(), -1L);
		if (c >= 0 && now - (c >> 1) < RECHECK + (e.getId() & 3)) return (c & 1) == 0;
		boolean visible = canSee(mc, new Vec3(camX, camY, camZ), e.getBoundingBox());
		ENTITIES.put(e.getId(), (now << 1) | (visible ? 1 : 0));
		return !visible;
	}

	/** true = don't draw this chest / sign / banner / etc. this frame. */
	public static boolean hideBlockEntity(BlockEntity be) {
		if (!on() || be instanceof BeaconBlockEntity || be instanceof TheEndGatewayBlockEntity) return false;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return false;
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		var pos = be.getBlockPos();
		double dx = pos.getX() + 0.5 - cam.x, dy = pos.getY() + 0.5 - cam.y, dz = pos.getZ() + 0.5 - cam.z;
		double d2 = dx * dx + dy * dy + dz * dz;
		double max = Modules.FPS_BOOST.blockEntityDistance.value;
		if (d2 > max * max) return true;
		if (!Modules.FPS_BOOST.blockEntityCulling.value || d2 < 8 * 8) return false;
		levelCheck(mc);
		long now = tick(mc);
		long key = pos.asLong();
		long c = BLOCKS.getOrDefault(key, -1L);
		if (c >= 0 && now - (c >> 1) < RECHECK + (int) (key & 3)) return (c & 1) == 0;
		boolean visible = canSee(mc, cam, new AABB(pos).inflate(0.05));
		BLOCKS.put(key, (now << 1) | (visible ? 1 : 0));
		return !visible;
	}

	/** Visible if a straight line from the camera reaches the box centre, top, or one of its top corners. */
	private static boolean canSee(Minecraft mc, Vec3 from, AABB box) {
		Vec3 c = box.getCenter();
		Vec3[] pts = {
			c, new Vec3(c.x, box.maxY - 0.05, c.z),
			new Vec3(box.minX, box.maxY - 0.05, box.minZ), new Vec3(box.maxX, box.maxY - 0.05, box.maxZ),
			new Vec3(box.minX, box.minY + 0.05, box.maxZ), new Vec3(box.maxX, box.minY + 0.05, box.minZ),
		};
		for (Vec3 to : pts) {
			var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.MISS || box.inflate(0.1).contains(hit.getLocation())) return true;
		}
		return false;
	}

	// ---- particles: stop huge bursts (explosions, farms) from freezing the game
	public static void particleTick() {
		particlesThisTick = 0;
	}

	public static boolean dropParticle() {
		if (!on()) return false;
		return ++particlesThisTick > Modules.FPS_BOOST.particleCap.value;
	}

	// ---- background FPS
	public static int limitFps(int limit) {
		if (!on() || !Modules.FPS_BOOST.backgroundFps.value) return limit;
		Minecraft mc = Minecraft.getInstance();
		if (mc.isWindowActive()) return limit;
		return Math.min(limit, (int) Modules.FPS_BOOST.backgroundLimit.value);
	}
}
