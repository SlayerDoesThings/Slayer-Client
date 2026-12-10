package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.tools.Waypoints;
import dev.slayer.client.tools.Waypoints.Waypoint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Waypoint Manager: add, rename, recolor, hide, navigate to, teleport to and delete waypoints. */
public class WaypointScreen extends Screen {
	private final Screen parent;
	private String input = "";
	/** Waypoint being renamed (null = typing a name for a new one). */
	private Waypoint renaming;
	private int scroll, maxScroll;
	private final List<Object[]> hits = new ArrayList<>(); // {x, y, w, h, Runnable}

	public WaypointScreen(Screen parent) {
		super(Component.literal("Waypoints"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		super.init();
		if (minecraft != null) minecraft.textInputManager().startTextInput(this);
	}

	@Override
	public void removed() {
		if (minecraft != null) minecraft.textInputManager().stopTextInput(this);
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		Waypoints.save();
		if (minecraft != null) minecraft.gui.setScreen(parent);
	}

	private boolean canTeleport() {
		return SlayerClient.serverFeaturesAllowed() || SlayerClient.isOperator();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		hits.clear();
		g.fill(0, 0, width, height, 0x90000000);
		int ww = Math.min(440, width - 20), wh = height - 30, x0 = (width - ww) / 2, y0 = 15;
		g.fill(x0 - 1, y0 - 1, x0 + ww + 1, y0 + wh + 1, Theme.pulse(1.6f));
		g.fill(x0, y0, x0 + ww, y0 + wh, 0xF2090610);

		// header
		g.fillGradient(x0, y0, x0 + ww, y0 + 22, 0xFF2A0A4A, 0xFF12061F);
		g.text(font, "✦ WAYPOINTS", x0 + 8, y0 + 7, Theme.PURPLE_LIGHT, true);
		if (minecraft.level != null) {
			String where = Waypoints.worldId(minecraft).substring(3) + " • " + Waypoints.dim(minecraft).replace('_', ' ');
			where = font.plainSubstrByWidth(where, ww - 110);
			g.text(font, where, x0 + ww - 8 - font.width(where), y0 + 7, Theme.TEXT_DIM, false);
		}

		// name box + add buttons
		int iy = y0 + 28;
		int bw1 = font.width("+ Here") + 12, bw2 = font.width("+ Where I Look") + 12;
		int fieldW = ww - 16 - bw1 - bw2 - 8;
		g.fill(x0 + 8, iy, x0 + 8 + fieldW, iy + 16, 0xFF07050B);
		g.outline(x0 + 8, iy, fieldW, 16, renaming != null ? 0xFFFFC14D : Theme.PURPLE_DARK);
		boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
		String shown = input.isEmpty() ? (renaming != null ? "New name for " + renaming.name : "Name (optional)") : input;
		while (font.width(shown) > fieldW - 12 && shown.length() > 1) shown = shown.substring(1);
		g.text(font, shown + (caret && !input.isEmpty() ? "_" : ""), x0 + 13, iy + 4, input.isEmpty() ? 0xFF6B5F7A : Theme.TEXT, false);
		if (renaming != null) {
			chip(g, x0 + 8 + fieldW + 4, iy, bw1, "Save", 0xFFFFC14D, mx, my, this::saveRename);
			chip(g, x0 + 8 + fieldW + 8 + bw1, iy, bw2, "Cancel", Theme.TEXT_DIM, mx, my, () -> {
				renaming = null;
				input = "";
			});
		} else {
			chip(g, x0 + 8 + fieldW + 4, iy, bw1, "+ Here", 0xFF7CFF9A, mx, my, () -> addAt(minecraft.player.blockPosition()));
			chip(g, x0 + 8 + fieldW + 8 + bw1, iy, bw2, "+ Where I Look", 0xFF7CFF9A, mx, my, () -> {
				HitResult hr = minecraft.player.pick(256, 0, false);
				if (hr instanceof BlockHitResult b && hr.getType() == HitResult.Type.BLOCK) addAt(b.getBlockPos().above());
				else SlayerClient.chat("Look at a block (up to 256 blocks away).");
			});
		}

		// list
		int listY = iy + 22, listH = wh - (listY - y0) - 24, rowH = 22;
		List<Waypoint> all = new ArrayList<>(Waypoints.inWorld(minecraft));
		Vec3 me = minecraft.player.position();
		all.sort(Comparator.comparingDouble(w -> {
			Vec3 c = Waypoints.posHere(minecraft, w);
			return c == null ? 1e12 : c.distanceTo(me);
		}));
		maxScroll = Math.max(0, all.size() * rowH - listH);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		g.enableScissor(x0, listY, x0 + ww, listY + listH);
		if (all.isEmpty()) g.text(font, "No waypoints in this world yet - type a name and press + Here.", x0 + 10, listY + 8, Theme.TEXT_DIM, false);
		int y = listY - scroll;
		for (Waypoint w : all) {
			if (y + rowH > listY && y < listY + listH) row(g, w, x0 + 6, y, ww - 12, rowH, mx, my, listY, listH);
			y += rowH;
		}
		g.disableScissor();

		// footer
		int fy = y0 + wh - 20;
		g.fill(x0, fy - 2, x0 + ww, fy - 1, 0xFF241238);
		int doneW = font.width("Done") + 16;
		chip(g, x0 + ww - 8 - doneW, fy, doneW, "Done", Theme.PURPLE_LIGHT, mx, my, this::onClose);
		int cdW = font.width("Clear Deaths") + 12;
		chip(g, x0 + 8, fy, cdW, "Clear Deaths", 0xFFFF6B6B, mx, my, () -> {
			Waypoints.clearDeaths(minecraft);
			SlayerClient.toast("Waypoints", "Death waypoints cleared", Toasts.Kind.OFF);
		});
		String hint = "Click the color dot to recolor • click a name to rename";
		hint = font.plainSubstrByWidth(hint, ww - cdW - doneW - 40);
		g.text(font, hint, x0 + 16 + cdW, fy + 4, 0xFF6B5F7A, false);
	}

	private void row(GuiGraphicsExtractor g, Waypoint w, int x, int y, int rw, int rh, int mx, int my, int clipY, int clipH) {
		boolean hover = mx >= x && mx < x + rw && my >= y && my < y + rh - 2 && my >= clipY && my < clipY + clipH;
		boolean isTarget = w.name.equals(Waypoints.target);
		g.fill(x, y, x + rw, y + rh - 2, isTarget ? 0xFF2A2010 : hover ? 0xFF1A1028 : 0xFF110B19);
		int col = Waypoints.COLORS[Math.floorMod(w.color, Waypoints.COLORS.length)];
		g.fill(x, y, x + 2, y + rh - 2, col);

		// color dot
		g.fill(x + 7, y + 6, x + 15, y + 14, col);
		g.outline(x + 6, y + 5, 10, 10, 0xFF000000);
		hit(x + 4, y + 3, 14, 14, clipY, clipH, () -> {
			w.color = (w.color + 1) % Waypoints.COLORS.length;
			Waypoints.save();
		});

		// buttons on the right
		int bx = x + rw - 4;
		bx = small(g, bx, y + 3, "✕", 0xFFFF6B6B, mx, my, clipY, clipH, () -> {
			Waypoints.remove(minecraft, w.name);
			SlayerClient.toast("Deleted", w.name, Toasts.Kind.OFF);
		});
		if (canTeleport()) {
			bx = small(g, bx, y + 3, "TP", 0xFF66CCFF, mx, my, clipY, clipH, () -> teleport(w));
		}
		bx = small(g, bx, y + 3, w.hidden ? "Show" : "Hide", Theme.TEXT_DIM, mx, my, clipY, clipH, () -> {
			w.hidden = !w.hidden;
			Waypoints.save();
		});
		bx = small(g, bx, y + 3, isTarget ? "Stop" : "Go", isTarget ? 0xFFFFC14D : 0xFF7CFF9A, mx, my, clipY, clipH, () -> {
			Waypoints.target = isTarget ? null : w.name;
			if (!isTarget) SlayerClient.toast("Navigating", w.name, Toasts.Kind.INFO);
		});

		// name + info
		Vec3 c = Waypoints.posHere(minecraft, w);
		String dist = c == null ? "other dimension" : Waypoints.distText(c.distanceTo(minecraft.player.position()));
		String dimTag = w.dimension.equals(Waypoints.dim(minecraft)) ? "" : (w.dimension.equals("the_nether") ? "  [Nether]" : w.dimension.equals("the_end") ? "  [End]" : "  [Overworld]");
		String name = (w.death ? "☠ " : "") + w.name + (w.hidden ? " §8(hidden)" : "");
		int textW = bx - (x + 22) - 6;
		g.text(font, font.plainSubstrByWidth(name, textW), x + 22, y + 2, w.hidden ? Theme.TEXT_DIM : Theme.TEXT, false);
		String info = w.x + " " + w.y + " " + w.z + "  •  " + dist + dimTag;
		g.text(font, font.plainSubstrByWidth(info, textW), x + 22, y + 11, 0xFF8A7F98, false);
		hit(x + 20, y, Math.max(10, textW), rh - 2, clipY, clipH, () -> {
			renaming = w;
			input = w.name;
		});
	}

	private int small(GuiGraphicsExtractor g, int right, int y, String text, int col, int mx, int my, int clipY, int clipH, Runnable run) {
		int w = font.width(text) + 10, x = right - w;
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14 && my >= clipY && my < clipY + clipH;
		g.fill(x, y, x + w, y + 14, hover ? 0xFF2A1A40 : 0xFF1A1226);
		g.outline(x, y, w, 14, hover ? col : 0xFF3A2A50);
		g.text(font, text, x + 5, y + 3, col, false);
		hit(x, y, w, 14, clipY, clipH, run);
		return x - 3;
	}

	private void chip(GuiGraphicsExtractor g, int x, int y, int w, String text, int col, int mx, int my, Runnable run) {
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
		g.fill(x, y, x + w, y + 16, hover ? Theme.PURPLE_DARK : 0xFF1A1226);
		g.outline(x, y, w, 16, hover ? Theme.PURPLE_LIGHT : 0xFF3A2A50);
		g.text(font, text, x + (w - font.width(text)) / 2, y + 4, col, false);
		hits.add(new Object[]{x, y, w, 16, run});
	}

	private void hit(int x, int y, int w, int h, int clipY, int clipH, Runnable run) {
		int top = Math.max(y, clipY), bottom = Math.min(y + h, clipY + clipH);
		if (bottom > top) hits.add(new Object[]{x, top, w, bottom - top, run});
	}

	private void addAt(BlockPos pos) {
		String name = input.trim().isEmpty() ? "Waypoint " + (Waypoints.inWorld(minecraft).size() + 1) : input.trim();
		Waypoint w = Waypoints.add(minecraft, name, pos, 0, false);
		input = "";
		SlayerClient.toast("Waypoint added", w.name + "  " + w.x + " " + w.y + " " + w.z, Toasts.Kind.ON);
	}

	private void saveRename() {
		if (renaming != null && Waypoints.rename(minecraft, renaming, input)) SlayerClient.toast("Renamed", renaming.name, Toasts.Kind.INFO);
		renaming = null;
		input = "";
	}

	private void teleport(Waypoint w) {
		Vec3 c = Waypoints.posHere(minecraft, w);
		if (c == null) {
			SlayerClient.chat("That waypoint is in another dimension.");
			return;
		}
		SlayerClient.sendCommand(String.format("tp @s %.1f %d %.1f", c.x, w.y, c.z));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Object[] h = hits.get(i);
				int x = (int) h[0], y = (int) h[1], w = (int) h[2], hh = (int) h[3];
				if (event.x() >= x && event.x() < x + w && event.y() >= y && event.y() < y + hh) {
					((Runnable) h[4]).run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (sy * 22)));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (event.isAllowedChatCharacter() && input.length() < 32) {
			input += event.codepointAsString();
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_BACKSPACE && !input.isEmpty()) {
			input = input.substring(0, input.length() - 1);
			return true;
		}
		if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
			if (renaming != null) saveRename();
			else if (!input.isEmpty()) addAt(minecraft.player.blockPosition());
			return true;
		}
		if (k == InputConstants.KEY_ESCAPE) {
			if (renaming != null || !input.isEmpty()) {
				renaming = null;
				input = "";
			} else onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
