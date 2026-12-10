package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Teleport Here (operators): brings players or mobs to you with /tp.
 * Works in singleplayer, on Reliable Client servers and on servers where you're op.
 */
public class TeleportHere extends Module {
	public final ModeSetting target = add(ModeSetting.of("Bring",
			"Entity I'm looking at", "All of that mob type", "All mobs nearby", "Hostile mobs nearby", "Passive mobs nearby",
			"Player (pick below)", "All players"));
	public final ModeSetting player = add(new ModeSetting("Player", "", TeleportHere::onlinePlayers));
	public final SliderSetting radius = add(new SliderSetting("Mob Radius", 32, 4, 128, 4));
	public final SliderSetting max = add(new SliderSetting("Max Mobs", 25, 1, 100, 1));

	TeleportHere() {
		super("teleport_here", "Teleport Here", "Bring players or mobs to you (right-click: choose who)", Category.GOD);
		this.action = true;
		this.persistent = false;
		this.serverSide = true;
		this.opOn = new String[0];
	}

	private static List<String> onlinePlayers() {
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

	@Override
	public void onEnable(Minecraft mc) {
		var me = mc.player;
		if (me == null || mc.level == null) return;
		Entity looked = mc.hitResult instanceof EntityHitResult ehr ? ehr.getEntity() : mc.crosshairPickEntity;
		switch (target.index()) {
			case 0 -> {
				if (looked == null) {
					SlayerClient.chat("Look at a mob or player first.");
					return;
				}
				SlayerClient.sendCommand("tp " + looked.getStringUUID() + " @s");
				SlayerClient.toast("Teleported", looked.getName().getString() + " is here", Toasts.Kind.ON);
			}
			case 1 -> {
				if (looked == null || looked instanceof net.minecraft.world.entity.player.Player) {
					SlayerClient.chat("Look at a mob first - all mobs of that type get brought to you.");
					return;
				}
				String type = BuiltInRegistries.ENTITY_TYPE.getKey(looked.getType()).toString();
				SlayerClient.sendCommand("tp @e[type=" + type + ",distance=.." + radius.intValue() + ",limit=" + max.intValue() + ",sort=nearest] @s");
				SlayerClient.toast("Teleported", "All " + looked.getName().getString() + " nearby", Toasts.Kind.ON);
			}
			case 2, 3, 4 -> {
				// pick the mobs on this side, then /tp each one by its id
				int mode = target.index();
				double r2 = radius.value * radius.value;
				int n = 0;
				for (Entity e : mc.level.entitiesForRendering()) {
					if (!(e instanceof Mob) || !e.isAlive() || e.distanceToSqr(me) > r2) continue;
					boolean hostile = e instanceof Enemy;
					if (mode == 3 && !hostile || mode == 4 && hostile) continue;
					OpCommands.queue("tp " + e.getStringUUID() + " @s");
					if (++n >= max.intValue()) break;
				}
				SlayerClient.toast("Teleported", n == 0 ? "No mobs nearby" : n + " mob(s) on the way", n == 0 ? Toasts.Kind.WARN : Toasts.Kind.ON);
			}
			case 5 -> {
				String name = player.value;
				if (name == null || name.isEmpty() || !onlinePlayers().contains(name)) {
					SlayerClient.chat("Right-click Teleport Here and pick a player first.");
					return;
				}
				SlayerClient.sendCommand("tp " + name + " @s");
				SlayerClient.toast("Teleported", name + " is here", Toasts.Kind.ON);
			}
			case 6 -> {
				SlayerClient.sendCommand("tp @a[name=!" + me.getName().getString() + "] @s");
				SlayerClient.toast("Teleported", "Everyone is here", Toasts.Kind.ON);
			}
			default -> {
			}
		}
	}
}
