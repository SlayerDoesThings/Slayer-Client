package dev.slayer.client.module;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Waypoints;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Rope: hold a lead and right-click a boat or minecart to tie it to you (or to the vehicle you're riding).
 * Tied vehicles are PUSHED toward you with real speed (smooth, they bump into walls, minecarts stay on rails).
 * Riders inside come along. Ropes are remembered per world, also after relogging.
 * Moves vehicles with commands, so it needs op / cheats.
 */
public class Rope extends Module {
	public final SliderSetting length = add(new SliderSetting("Rope Length", 4, 2, 12, 1));
	public final SliderSetting pull = add(new SliderSetting("Pull Strength", 1.0, 0.3, 3.0, 0.1));
	public final ModeSetting moveMode = add(ModeSetting.of("Movement", "Smooth Push", "Teleport (old)"));
	public final SliderSetting maxRopes = add(new SliderSetting("Max Ropes", 4, 1, 10, 1));
	public final BoolSetting boats = add(new BoolSetting("Boats", true));
	public final BoolSetting minecarts = add(new BoolSetting("Minecarts", true));
	public final BoolSetting chain = add(new BoolSetting("Chain Them (each follows the one before)", true));
	public final BoolSetting unstick = add(new BoolSetting("Unstick When Stuck", true));
	public final BoolSetting snapFar = add(new BoolSetting("Snap If Too Far", true));
	public final ModeSetting ropeColor = add(ModeSetting.of("Rope Colour", "Brown", "Purple", "White", "Black", "Gold"));

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("slayer-client-ropes.json");
	private static final Gson GSON = new Gson();

	/** Saved ropes: "world|dimension" -> vehicle UUIDs in chain order. */
	private Map<String, List<String>> saved;
	private List<String> tied = new ArrayList<>();
	private String worldKey;
	private final Map<String, Integer> missingTicks = new HashMap<>();
	private final Map<String, Integer> stuckTicks = new HashMap<>();
	private final Map<String, Double> lastDist = new HashMap<>();
	private final Map<UUID, Vec3> lastPos = new HashMap<>();

	Rope() {
		super("rope", "Rope", "Hold a lead and right-click a boat or minecart to tie it to you - it follows you, even while you ride (needs op / cheats)", Category.WORLD);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	// =====================================================================
	// Saving (per world + dimension)
	// =====================================================================

	private void load() {
		if (saved != null) return;
		saved = new HashMap<>();
		try {
			if (Files.exists(FILE)) {
				Map<String, List<String>> m = GSON.fromJson(new java.io.StringReader(Files.readString(FILE)), new TypeToken<Map<String, List<String>>>() {
				}.getType());
				if (m != null) saved.putAll(m);
			}
		} catch (Exception e) {
			SlayerClient.LOGGER.warn("Couldn't read ropes", e);
		}
	}

	private void save() {
		if (saved == null) return;
		if (worldKey != null) {
			if (tied.isEmpty()) saved.remove(worldKey);
			else saved.put(worldKey, new ArrayList<>(tied));
		}
		try {
			java.io.StringWriter w = new java.io.StringWriter();
			GSON.toJson(saved, w);
			Files.writeString(FILE, w.toString());
		} catch (Exception e) {
			SlayerClient.LOGGER.warn("Couldn't save ropes", e);
		}
	}

	private void switchWorld(Minecraft mc) {
		load();
		String key = Waypoints.worldId(mc) + "|" + Waypoints.dim(mc);
		if (key.equals(worldKey)) return;
		worldKey = key;
		tied = new ArrayList<>(saved.getOrDefault(key, List.of()));
		missingTicks.clear();
		stuckTicks.clear();
		lastDist.clear();
		lastPos.clear();
		if (!tied.isEmpty()) SlayerClient.toast("Rope", tied.size() + " rope(s) remembered here", Toasts.Kind.INFO);
	}

	// =====================================================================
	// Tying / untying
	// =====================================================================

	private boolean ropeable(Entity e) {
		return e instanceof AbstractBoat && boats.value || e instanceof AbstractMinecart && minecarts.value;
	}

	/** Called when you right-click an entity. Returns true if the rope handled it (then the click does nothing else). */
	public boolean onUse(Player player, InteractionHand hand, Entity target) {
		if (!isEnabled() || isLocked() || !(target instanceof VehicleEntity) || !ropeable(target)) return false;
		if (!player.getItemInHand(hand).is(Items.LEAD)) return false;
		if (!SlayerClient.isOperator()) {
			SlayerClient.chat("Rope needs cheats on (singleplayer) or op on the server.");
			return true;
		}
		switchWorld(Minecraft.getInstance());
		String what = target instanceof AbstractBoat ? "Boat" : "Minecart";
		String id = target.getStringUUID();
		if (tied.remove(id)) {
			SlayerClient.toast("Rope", what + " untied", Toasts.Kind.OFF);
		} else if (target == player.getVehicle() && tied.isEmpty()) {
			SlayerClient.chat("§eThat's the one you're sitting in - tie other boats / minecarts to it.");
		} else if (tied.size() >= maxRopes.intValue()) {
			SlayerClient.chat("§eYou already have " + tied.size() + " ropes (Max Ropes setting). Untie one first.");
		} else {
			tied.add(id);
			SlayerClient.toast("Rope", what + " tied (" + tied.size() + "/" + maxRopes.intValue() + ")", Toasts.Kind.ON);
		}
		save();
		player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
		return true;
	}

	@Override
	public void onDisable(Minecraft mc) {
		// turning it off lets go of the ropes here (they stay remembered in other worlds)
		if (!tied.isEmpty()) SlayerClient.toast("Rope", "All ropes untied", Toasts.Kind.OFF);
		tied.clear();
		save();
	}

	// =====================================================================
	// Pulling
	// =====================================================================

	@Override
	public void onTick(Minecraft mc) {
		var me = mc.player;
		if (me == null || mc.level == null || isLocked()) return;
		switchWorld(mc);
		if (tied.isEmpty()) return;
		boolean op = SlayerClient.isOperator();
		boolean push = moveMode.index() == 0;

		// when you ride a boat / minecart, ropes are tied to THAT so they keep up with it
		Entity mine = me.getVehicle() != null ? me.getVehicle() : me;
		Entity leader = mine;
		double mineSpeed = speedOf(mine);
		boolean changed = false;

		for (int i = 0; i < tied.size(); i++) {
			String id = tied.get(i);
			Entity v = findEntity(mc, id);
			if (v == null) {
				// not loaded (yet): keep it for a while (after relogging it takes a moment to appear)
				if (missingTicks.merge(id, 1, Integer::sum) > 600) {
					tied.remove(i--);
					changed = true;
				}
				continue;
			}
			missingTicks.remove(id);
			if (!v.isAlive()) {
				tied.remove(i--);
				changed = true;
				continue;
			}
			if (v == mine) continue; // the one you're sitting in leads the line

			Entity anchor = chain.value ? leader : mine;
			Vec3 anchorPos = anchor.position();
			double dist = v.position().distanceTo(anchorPos);
			double leaderSpeed = anchor == mine ? mineSpeed : speedOf(anchor);
			if (snapFar.value && dist > 48) {
				tied.remove(i--);
				changed = true;
				SlayerClient.toast("Rope", "Rope snapped - too far away", Toasts.Kind.WARN);
				continue;
			}

			Vec3 from = anchor == me ? handPos(me) : anchorPos.add(0, anchor.getBbHeight() * 0.6, 0);
			drawRope(from, v.position().add(0, v.getBbHeight() * 0.6, 0), dist);

			double slack = dist - length.value;
			if (op && slack > 0) {
				// fast leader = every tick, otherwise every other tick (less server load)
				if (push) {
					if (leaderSpeed > 0.1 || me.tickCount % 2 == 0) pushToward(v, anchorPos, slack, leaderSpeed, id);
				}
				else if (me.tickCount % 2 == 0 || leaderSpeed > 0.15)
					tpToward(v, anchor, Math.min(slack, pull.value + leaderSpeed * 1.3));
			} else {
				stuckTicks.remove(id);
			}
			lastDist.put(id, dist);
			leader = v;
		}
		if (changed) save();
		if (me.getMainHandItem().is(Items.LEAD) && me.tickCount % 20 == 0)
			mc.gui.hud.setOverlayMessage(Component.literal("§6➰ §fRope: §e" + tied.size() + "§f tied §7(right-click with lead to tie / untie)"), false);
	}

	/**
	 * Gives the vehicle speed toward the anchor, like a real rope pulling it.
	 * The game then moves it itself: smooth, it stops at walls, minecarts follow their rails, riders stay in.
	 */
	private void pushToward(Entity v, Vec3 target, double slack, double leaderSpeed, String id) {
		Vec3 d = target.subtract(v.position());
		double h = Math.sqrt(d.x * d.x + d.z * d.z);
		if (h < 0.01) return;
		// speed: match the leader, plus extra the tighter the rope is
		double speed = Math.min(2.5, leaderSpeed + slack * 0.12 * pull.value + 0.04 * pull.value);
		// boats on land are slow in vanilla: give them a bit more
		if (v instanceof AbstractBoat && !v.isInWater()) speed *= 1.6;
		double vx = d.x / h * speed, vz = d.z / h * speed;
		// a little lift if it needs to go up (out of water onto land, up a rail slope)
		double vy = d.y > 0.6 ? Math.min(0.35, 0.1 + d.y * 0.08) : 0;
		OpCommands.send(String.format(Locale.ROOT, "data merge entity %s {Motion:[%.3fd,%.3fd,%.3fd]}", v.getStringUUID(), vx, vy, vz));

		// stuck behind something (not getting closer for 2 seconds)? hop it a bit closer
		Double before = lastDist.get(id);
		double dist = v.position().distanceTo(target);
		if (before != null && dist >= before - 0.02 && slack > 2) {
			if (stuckTicks.merge(id, 1, Integer::sum) > 40 && unstick.value) {
				stuckTicks.remove(id);
				OpCommands.send(String.format(Locale.ROOT, "execute as %s at @s facing %.2f %.2f %.2f run tp @s ^ ^0.6 ^%.2f",
						v.getStringUUID(), target.x, v.getY(), target.z, Math.min(slack, 3)));
			}
		} else stuckTicks.remove(id);
	}

	/** Old way: teleports it a step toward the anchor. */
	private void tpToward(Entity v, Entity anchor, double step) {
		OpCommands.send(String.format(Locale.ROOT, "execute as %s at @s facing entity %s feet run tp @s ^ ^ ^%.2f",
				v.getStringUUID(), anchor.getStringUUID(), step));
	}

	/** Blocks per tick the entity is moving (works for the boat / minecart you're driving too). */
	private double speedOf(Entity e) {
		Vec3 now = e.position();
		Vec3 before = lastPos.put(e.getUUID(), now);
		if (lastPos.size() > 64) lastPos.clear();
		return before == null ? 0 : Math.min(4, now.subtract(before).horizontalDistance());
	}

	private static Entity findEntity(Minecraft mc, String id) {
		for (Entity e : mc.level.entitiesForRendering()) if (e.getStringUUID().equals(id)) return e;
		return null;
	}

	private static Vec3 handPos(Player p) {
		double yaw = Math.toRadians(p.getYRot());
		return p.position().add(-Math.sin(yaw) * 0.35 - Math.cos(yaw) * 0.3, p.getBbHeight() * 0.55, Math.cos(yaw) * 0.35 - Math.sin(yaw) * 0.3);
	}

	private int[] colours() {
		return switch (ropeColor.value) {
			case "Purple" -> new int[]{0xFFB35CFF, 0xFF7A2FC0};
			case "White" -> new int[]{0xFFF2F2F2, 0xFFBDBDBD};
			case "Black" -> new int[]{0xFF2A2A2A, 0xFF111111};
			case "Gold" -> new int[]{0xFFFFD54D, 0xFFC99A1E};
			default -> new int[]{0xFF8B5A2B, 0xFF6E4520};
		};
	}

	/** A twisted rope that sags when loose and goes straight when tight. */
	private void drawRope(Vec3 a, Vec3 b, double dist) {
		double sag = Math.max(0.05, (length.value - dist) * 0.35 + 0.1);
		int[] c = colours();
		int segs = 14;
		Vec3 prev = a;
		for (int i = 1; i <= segs; i++) {
			double t = i / (double) segs;
			Vec3 p = a.lerp(b, t).subtract(0, sag * 4 * t * (1 - t), 0);
			Gizmos.line(prev, p, c[i % 2], 2.5f);
			prev = p;
		}
	}
}
