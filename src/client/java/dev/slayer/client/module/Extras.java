package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.schematic.SchematicManager;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import dev.slayer.client.tools.Selection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/** Modules added in the "suggestions" update. */
public final class Extras {
	private Extras() {
	}

	// ======================= VISUAL =======================

	public static class CustomCrosshair extends Module {
		public final ModeSetting style = add(ModeSetting.of("Style", "Cross", "Dot", "Circle", "Cross + Dot"));
		public final SliderSetting size = add(new SliderSetting("Size", 5, 2, 12, 1));
		public final SliderSetting gap = add(new SliderSetting("Gap", 2, 0, 6, 1));
		public final BoolSetting outline = add(new BoolSetting("Black Outline", true));

		CustomCrosshair() {
			super("custom_crosshair", "Custom Crosshair", "Purple crosshair - pick the style, size and gap", Category.VISUAL);
		}
	}

	public static class BlockOutline extends Module {
		public final SliderSetting width = add(new SliderSetting("Line Width", 3, 1, 8, 1));
		public final BoolSetting fill = add(new BoolSetting("Fill", true));

		BlockOutline() {
			super("block_outline", "Block Outline", "Thick purple outline on the block you look at", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
				GizmoStyle style = fill.value
						? GizmoStyle.strokeAndFill(0xFFC77DFF, (float) width.value, 0x30A020F0)
						: GizmoStyle.stroke(0xFFC77DFF, (float) width.value);
				Gizmos.cuboid(bhr.getBlockPos(), style);
			}
		}
	}

	public static class HitParticles extends Module {
		private final Set<Integer> hurtLastTick = new HashSet<>();
		private static final DustParticleOptions PURPLE = new DustParticleOptions(0xC040FF, 1.2f);

		HitParticles() {
			super("hit_particles", "Hit Particles", "Purple burst when a mob or player gets hit", Category.VISUAL);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.level == null || mc.player == null) return;
			Set<Integer> now = new HashSet<>();
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof LivingEntity le) || le.hurtTime <= 0 || le.distanceTo(mc.player) > 48) continue;
				now.add(le.getId());
				if (hurtLastTick.contains(le.getId())) continue;
				for (int i = 0; i < 14; i++) {
					double ox = (Math.random() - 0.5) * le.getBbWidth() * 1.4;
					double oy = Math.random() * le.getBbHeight();
					double oz = (Math.random() - 0.5) * le.getBbWidth() * 1.4;
					mc.level.addParticle(PURPLE, le.getX() + ox, le.getY() + oy, le.getZ() + oz, 0, 0.05, 0);
				}
			}
			hurtLastTick.clear();
			hurtLastTick.addAll(now);
		}
	}

	public static class LowFire extends Module {
		public final SliderSetting amount = add(new SliderSetting("Lower By", 0.3, 0.1, 0.6, 0.05));

		LowFire() {
			super("low_fire", "Low Fire", "Moves the fire on your screen down so you can see", Category.VISUAL);
		}
	}

	public static class TimeChanger extends Module {
		public final ModeSetting time = add(ModeSetting.of("Time", "Day", "Sunset", "Night", "Sunrise"));

		TimeChanger() {
			super("time_changer", "Time Changer", "Changes how the sky looks (only for you)", Category.VISUAL);
		}

		/** Fraction of the day measured from noon: 0 = noon, 0.25 = sunset, 0.5 = midnight, 0.75 = sunrise. */
		public float dayFraction() {
			return switch (time.index()) {
				case 1 -> 0.23f;
				case 2 -> 0.5f;
				case 3 -> 0.77f;
				default -> 0f;
			};
		}
	}

	public static class SkyColor extends Module {
		public final ModeSetting color = add(ModeSetting.of("Color", "Purple", "Pink", "Dark", "Red", "Green", "Gold"));

		SkyColor() {
			super("sky_color", "Sky Color", "Paints the sky a custom colour", Category.VISUAL);
		}

		public float[] rgb() {
			return switch (color.index()) {
				case 1 -> new float[]{0.95f, 0.45f, 0.8f};
				case 2 -> new float[]{0.04f, 0.02f, 0.07f};
				case 3 -> new float[]{0.7f, 0.12f, 0.15f};
				case 4 -> new float[]{0.25f, 0.75f, 0.4f};
				case 5 -> new float[]{0.95f, 0.7f, 0.25f};
				default -> new float[]{0.45f, 0.18f, 0.75f};
			};
		}
	}

	// ======================= HUD =======================

	public static class ArmorStatus extends Module {
		public final BoolSetting icons = add(new BoolSetting("Item Icons", true));

		ArmorStatus() {
			super("armor_status", "Armor Status", "Shows armor durability", Category.HUD);
		}
	}

	// ======================= MOVEMENT =======================

	public static class AutoWalk extends Module {
		AutoWalk() {
			super("auto_walk", "Auto Walk", "Keeps walking forward without holding W", Category.MOVEMENT);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.gui.screen() == null) mc.options.keyUp.setDown(true);
		}

		@Override
		public void onDisable(Minecraft mc) {
			mc.options.keyUp.setDown(false);
		}
	}

	// ======================= UTILITY =======================

	public static class AutoReconnect extends Module {
		public final SliderSetting delay = add(new SliderSetting("Delay (sec)", 5, 1, 30, 1));
		private ServerData lastServer;
		private int ticksLeft = -1;
		private Button button;

		AutoReconnect() {
			super("auto_reconnect", "Auto Reconnect", "Rejoins the server if you get disconnected", Category.UTILITY);
		}

		/** Remember the server we joined (called every tick). */
		public void track(Minecraft mc) {
			if (mc.getCurrentServer() != null && mc.player != null) lastServer = mc.getCurrentServer();
		}

		/** Called when a DisconnectedScreen opens. */
		public void onDisconnectScreen(DisconnectedScreen screen, java.util.List<net.minecraft.client.gui.components.AbstractWidget> widgets) {
			if (!isEnabled() || lastServer == null) return;
			ticksLeft = delay.intValue() * 20;
			button = Button.builder(Component.literal("Reconnecting..."), b -> {
				ticksLeft = -1;
				b.setMessage(Component.literal("§7Auto Reconnect cancelled"));
			}).bounds(screen.width / 2 - 100, screen.height - 30, 200, 20).build();
			widgets.add(button);
		}

		public void tickScreen(Minecraft mc) {
			if (ticksLeft < 0 || !(mc.gui.screen() instanceof DisconnectedScreen)) {
				if (!(mc.gui.screen() instanceof DisconnectedScreen)) ticksLeft = -1;
				return;
			}
			if (button != null) button.setMessage(Component.literal("§dReconnecting in " + (ticksLeft / 20 + 1) + "s §7(click to cancel)"));
			if (--ticksLeft <= 0) {
				ticksLeft = -1;
				ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(lastServer.ip), lastServer, false, null);
			}
		}
	}

	public static class ScreenshotHelper extends Module {
		private long newest;

		ScreenshotHelper() {
			super("screenshot_helper", "Screenshot Copy", "Copies new screenshots (F2) to your clipboard", Category.UTILITY);
		}

		@Override
		public void onEnable(Minecraft mc) {
			newest = latest(mc) == null ? System.currentTimeMillis() : latest(mc).lastModified();
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null || mc.player.tickCount % 10 != 0) return;
			File f = latest(mc);
			if (f == null || f.lastModified() <= newest) return;
			newest = f.lastModified();
			if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return;
			try {
				new ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command",
						"Set-Clipboard -Path '" + f.getAbsolutePath().replace("'", "''") + "'").start();
				SlayerClient.chat("Screenshot copied - paste it anywhere (Ctrl+V)");
			} catch (Exception e) {
				SlayerClient.chat("§cCould not copy the screenshot");
			}
		}

		private static File latest(Minecraft mc) {
			File dir = new File(mc.gameDirectory, "screenshots");
			File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith(".png"));
			if (files == null || files.length == 0) return null;
			File best = files[0];
			for (File f : files) if (f.lastModified() > best.lastModified()) best = f;
			return best;
		}
	}

	public static class CopyCoords extends Module {
		CopyCoords() {
			super("copy_coords", "Copy Coords", "Copies your coordinates to the clipboard", Category.UTILITY);
			this.action = true;
			this.persistent = false;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (mc.player == null) return;
			String c = mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ();
			mc.keyboardHandler.setClipboard(c);
			SlayerClient.chat("Copied §d" + c);
		}
	}

	// ======================= SERVER / WORLD =======================

	/** A /slayer toggle where "on" in the menu means "false" on the server (e.g. No Mob Spawning). */
	public static class InvertedRule extends Modules.ServerToggle {
		InvertedRule(String id, String name, String desc, String cmd, String[] opOnCmds, String[] opOffCmds) {
			super(id, name, desc, cmd, Category.WORLD);
			this.opOn = opOnCmds;
			this.opOff = opOffCmds;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (opMode()) {
				runAll(opOn);
				return;
			}
			if (!SlayerClient.sendCommand("slayer " + cmd + " false")) setEnabledSilently(false);
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (opMode()) {
				runAll(opOff);
				return;
			}
			SlayerClient.sendCommand("slayer " + cmd + " true");
		}
	}

	public static class Difficulty extends Module {
		public final ModeSetting level = add(ModeSetting.of("Level", "Peaceful", "Easy", "Normal", "Hard"));

		Difficulty() {
			super("difficulty", "Difficulty", "Right-click to pick, left-click to apply", Category.WORLD);
			this.action = true;
			this.persistent = false;
			this.serverSide = true;
			this.opOn = new String[0];
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (opMode()) {
				SlayerClient.sendCommand("difficulty " + new String[]{"peaceful", "easy", "normal", "hard"}[level.index()]);
				return;
			}
			SlayerClient.sendCommand("slayer difficulty " + level.index());
		}
	}

	// ======================= BUILD =======================

	public static class BuildCommand extends Module {
		private final int kind;
		public final SliderSetting speed;

		BuildCommand(String id, String name, String desc, int kind) {
			super(id, name, desc, Category.BUILD);
			this.kind = kind;
			this.action = true;
			this.persistent = false;
			this.serverSide = true;
			this.opOn = new String[0];
			this.speed = kind == 1 ? add(new SliderSetting("Blocks / Tick", 60, 1, 1000, 1)) : null;
		}

		@Override
		public void onEnable(Minecraft mc) {
			if (kind != 2 && !Selection.complete()) {
				SlayerClient.chat("Set Pos A and Pos B first.");
				return;
			}
			if (opMode()) {
				// normal server where you're op
				switch (kind) {
					case 0 -> AdminTools.copy(Selection.pos1, Selection.pos2);
					case 1 -> AdminTools.replace(mc);
					case 2 -> dev.slayer.client.tools.Undo.undo();
					default -> {
					}
				}
				return;
			}
			switch (kind) {
				case 0 -> {
					String name = "copy_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss").format(new java.util.Date());
					SlayerClient.sendCommand("slayer copy " + Selection.coords() + " \"" + name + "\"");
					SchematicManager.refreshLater();
				}
				case 1 -> SlayerClient.sendCommand("slayer replace " + Selection.coords() + " " + speed.intValue());
				case 2 -> SlayerClient.sendCommand("slayer undo");
				default -> {
				}
			}
		}
	}

	/** Moves the schematic preview with the number pad (8/2/4/6 = forward/back/left/right, 9/3 = up/down). */
	public static class NudgePreview extends Module {
		NudgePreview() {
			super("nudge_preview", "Nudge Preview", "Numpad 8/2/4/6 move the preview, 9/3 up/down", Category.BUILD);
		}

		@Override
		public void onTick(Minecraft mc) {
			if (mc.player == null || SchematicManager.origin == null) return;
			Direction f = mc.player.getDirection();
			move(SlayerClient.nudgeKeys[0], f, 1);
			move(SlayerClient.nudgeKeys[1], f.getOpposite(), 1);
			move(SlayerClient.nudgeKeys[2], f.getCounterClockWise(), 1);
			move(SlayerClient.nudgeKeys[3], f.getClockWise(), 1);
			move(SlayerClient.nudgeKeys[4], Direction.UP, 1);
			move(SlayerClient.nudgeKeys[5], Direction.DOWN, 1);
		}

		private static void move(net.minecraft.client.KeyMapping key, Direction d, int n) {
			boolean moved = false;
			while (key != null && key.consumeClick()) {
				SchematicManager.origin = SchematicManager.origin.relative(d, n);
				moved = true;
			}
			if (moved) {
				Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal("§5✦ §fPreview at §d"
						+ SchematicManager.origin.toShortString()), false);
			}
		}
	}

	/** Helper so BlockPos import is used even if nothing else needs it. */
	static BlockPos none() {
		return BlockPos.ZERO;
	}
}
