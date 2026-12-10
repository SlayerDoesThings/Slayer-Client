package dev.slayer.client.module;

import dev.slayer.client.MobControl;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Mob AI Control (God Power):
 * - Follow Me: the chosen mobs stop doing their own thing and walk to you with real pathfinding.
 * - Freeze Mobs: the chosen mobs stand completely still; turning it off unfreezes them.
 * Pick all mobs, hostile, passive, or one kind (cow, zombie...).
 * Singleplayer + Reliable Client servers use the game's real mob AI; on a normal server (op) it uses commands
 * (freeze works the same, follow pulls them straight to you without pathfinding).
 */
public class MobAiControl extends Module {
	static final String ALL = "All Mobs", HOSTILE = "Hostile Mobs", PASSIVE = "Animals & Passive";

	static List<String> mobChoices() {
		List<String> l = new ArrayList<>(List.of(ALL, HOSTILE, PASSIVE));
		l.addAll(AdminTools.MobSpawner.allMobs());
		return l;
	}

	public final ModeSetting mode = add(ModeSetting.of("Mode", "Follow Me (pathfinding)", "Freeze Mobs"));
	public final ModeSetting mobs = add(new ModeSetting("Mobs", ALL, MobAiControl::mobChoices));
	public final SliderSetting radius = add(new SliderSetting("Radius", 100, 10, 300, 10));
	public final BoolSetting keepFreezing = add(new BoolSetting("Freeze New Mobs That Come Close", true));

	private String running; // what's currently applied: mode|mobs|radius
	private final Set<UUID> frozenByCommand = new HashSet<>();
	private int timer;

	MobAiControl() {
		super("mob_ai_control", "Mob AI Control", "Mobs walk to you (pathfinding) or freeze in place - all mobs or one kind like cows", Category.GOD);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	private String filter() {
		return switch (mobs.value) {
			case ALL -> "all";
			case HOSTILE -> "hostile";
			case PASSIVE -> "passive";
			default -> mobs.value.toLowerCase(Locale.ROOT);
		};
	}

	private String key() {
		return mode.index() + "|" + mobs.value + "|" + radius.intValue();
	}

	private boolean follow() {
		return mode.index() == 0;
	}

	// =====================================================================

	@Override
	public void onEnable(Minecraft mc) {
		running = null;
		timer = 0;
	}

	@Override
	public void onDisable(Minecraft mc) {
		stop(mc);
		running = null;
	}

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || isLocked()) return;
		String k = key();
		if (!k.equals(running)) {
			// settings changed: undo the old, start the new
			if (running != null) stop(mc);
			start(mc);
			running = k;
			timer = 0;
			return;
		}
		timer++;
		boolean onServerSide = mc.getSingleplayerServer() != null || SlayerClient.serverFeaturesAllowed();
		if (!follow() && keepFreezing.value && timer % 40 == 0) freeze(mc, true);
		// normal server (op): pull them over with commands every few ticks
		if (follow() && !onServerSide && timer % 4 == 0) pullWithCommands(mc);
		if (timer % 40 == 0) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(
				"§5⚙ §fMob AI Control: §d" + (follow() ? "following you" : "frozen") + "§f • " + mobs.value + " within " + radius.intValue()), false);
	}

	private void start(Minecraft mc) {
		if (follow()) setFollow(mc, radius.intValue());
		else freeze(mc, true);
		SlayerClient.toast("Mob AI Control", (follow() ? "Mobs follow you: " : "Froze: ") + mobs.value, Toasts.Kind.ON);
	}

	private void stop(Minecraft mc) {
		if (running == null) return;
		if (running.startsWith("0|")) setFollow(mc, 0);
		else freeze(mc, false);
	}

	// =====================================================================

	private void setFollow(Minecraft mc, int r) {
		var sp = mc.getSingleplayerServer();
		String f = filter();
		if (sp != null && mc.player != null) {
			UUID id = mc.player.getUUID();
			sp.execute(() -> {
				var sp2 = sp.getPlayerList().getPlayer(id);
				if (sp2 != null) MobControl.setFollow(sp2, r, f);
			});
		} else if (SlayerClient.serverFeaturesAllowed()) {
			SlayerClient.sendCommand("slayer mobfollow " + r + " " + f);
		}
		// normal server: nothing to start or stop, onTick pulls them
	}

	private void freeze(Minecraft mc, boolean on) {
		var sp = mc.getSingleplayerServer();
		String f = filter();
		int r = radius.intValue();
		if (sp != null && mc.player != null) {
			UUID id = mc.player.getUUID();
			sp.execute(() -> {
				var sp2 = sp.getPlayerList().getPlayer(id);
				if (sp2 != null) MobControl.freeze(sp2, r, f, on);
			});
		} else if (SlayerClient.serverFeaturesAllowed()) {
			SlayerClient.sendCommand("slayer mobfreeze " + r + " " + on + " " + f);
		} else if (on) {
			// normal server (op): turn their AI off one by one
			for (Mob m : nearbyMobs(mc)) {
				if (frozenByCommand.add(m.getUUID())) OpCommands.send("data merge entity " + m.getStringUUID() + " {NoAI:1b}");
			}
		} else {
			for (UUID id : frozenByCommand) OpCommands.send("data merge entity " + id + " {NoAI:0b}");
			frozenByCommand.clear();
		}
	}

	/** Normal server: no pathfinding there, so push them toward you (they stop at walls). */
	private void pullWithCommands(Minecraft mc) {
		var p = mc.player;
		int sent = 0;
		for (Mob m : nearbyMobs(mc)) {
			double dx = p.getX() - m.getX(), dz = p.getZ() - m.getZ();
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d < 2.5) continue;
			double s = Math.min(0.45, 0.12 + d * 0.01);
			double vy = p.getY() > m.getY() + 0.6 && m.onGround() ? 0.42 : 0; // hop up steps
			OpCommands.send(String.format(Locale.ROOT, "data merge entity %s {Motion:[%.3fd,%.3fd,%.3fd]}", m.getStringUUID(), dx / d * s, vy, dz / d * s));
			if (++sent >= 40) break;
		}
	}

	private List<Mob> nearbyMobs(Minecraft mc) {
		List<Mob> out = new ArrayList<>();
		double r = radius.value;
		String f = filter();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof Mob m) || !m.isAlive() || m.distanceTo(mc.player) > r) continue;
			boolean ok = switch (f) {
				case "all" -> true;
				case "hostile" -> m instanceof Enemy;
				case "passive" -> !(m instanceof Enemy);
				default -> {
					var key = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
					yield key.getPath().equals(f) || key.toString().equals(f);
				}
			};
			if (ok) out.add(m);
		}
		return out;
	}
}
