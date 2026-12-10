package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.HudLayout;
import dev.slayer.client.hud.SlayerHud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * HUD editor: drag elements to move them, scroll on one to resize it,
 * right-click toggles its background, middle-click turns it on/off.
 */
public class HudEditorScreen extends Screen {
	private final Screen parent;
	private final Map<String, int[]> boxes = new HashMap<>();
	private SlayerHud.Element dragging;
	private float dragOffX, dragOffY;
	private SlayerHud.Element hovered;
	private static final int SNAP = 4;

	// toolbar buttons {x, y, w, h}
	private int[] accentBtn, resetBtn, doneBtn;

	public HudEditorScreen(Screen parent) {
		super(Component.literal("Edit HUD"));
		this.parent = parent;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		HudLayout.save();
		if (minecraft != null) minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0x50000000);
		// centre guide lines
		g.fill(width / 2, 0, width / 2 + 1, height, 0x22FFFFFF);
		g.fill(0, height / 2, width, height / 2 + 1, 0x22FFFFFF);

		if (dragging != null) {
			HudLayout.Entry L = HudLayout.get(dragging.id());
			float w = L.lastW * L.scale, h = L.lastH * L.scale;
			float nx = mx - dragOffX, ny = my - dragOffY;
			// snap to edges and centre
			if (Math.abs(nx) < SNAP) nx = 0;
			if (Math.abs(nx + w - width) < SNAP) nx = width - w;
			if (Math.abs(nx + w / 2 - width / 2f) < SNAP) nx = width / 2f - w / 2;
			if (Math.abs(ny) < SNAP) ny = 0;
			if (Math.abs(ny + h - height) < SNAP) ny = height - h;
			if (Math.abs(ny + h / 2 - height / 2f) < SNAP) ny = height / 2f - h / 2;
			nx = Math.max(0, Math.min(width - w, nx));
			ny = Math.max(0, Math.min(height - h, ny));
			L.moveTo(nx, ny, width, height);
		}

		hovered = null;
		for (SlayerHud.Element e : SlayerHud.ELEMENTS) {
			boolean on = e.module().isEnabled();
			int[] b = SlayerHud.drawPlaced(g, minecraft, e, true, width, height);
			boxes.put(e.id(), b);
			boolean hover = mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
			if (hover && dragging == null) hovered = e;
			int col = e == dragging ? Theme.PURPLE_LIGHT : hover ? Theme.PURPLE : on ? Theme.alpha(Theme.PURPLE_DARK, 0xC0) : 0x80FF6B6B;
			g.outline(b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, col);
			if (!on) {
				g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], 0x90000000);
				g.text(font, "off", b[0] + 2, b[1] + 2, 0xFFFF6B6B, true);
			}
			if (hover || e == dragging) {
				String label = e.name() + "  " + Math.round(HudLayout.get(e.id()).scale * 100) + "%";
				int ly = b[1] > 12 ? b[1] - 11 : b[1] + b[3] + 2;
				g.fill(b[0] - 1, ly - 1, b[0] + font.width(label) + 3, ly + 9, 0xE0000000);
				g.text(font, label, b[0] + 1, ly, Theme.PURPLE_LIGHT, false);
			}
		}

		drawToolbar(g, mx, my);
	}

	private void drawToolbar(GuiGraphicsExtractor g, int mx, int my) {
		String accent = "Accent: " + Theme.ACCENT_NAMES[Math.floorMod(HudLayout.accent, Theme.ACCENT_NAMES.length)];
		String reset = "Reset Layout", done = "Done";
		int pad = 6, h = 16;
		int w1 = font.width(accent) + pad * 2, w2 = font.width(reset) + pad * 2, w3 = font.width(done) + pad * 2;
		int total = w1 + w2 + w3 + 8;
		int x = (width - total) / 2, y = 26;
		accentBtn = new int[]{x, y, w1, h};
		resetBtn = new int[]{x + w1 + 4, y, w2, h};
		doneBtn = new int[]{x + w1 + w2 + 8, y, w3, h};
		button(g, accentBtn, accent, mx, my);
		button(g, resetBtn, reset, mx, my);
		button(g, doneBtn, done, mx, my);
		String hint = hovered != null
				? hovered.name() + "  \u2022  Drag: move  \u2022  Scroll: size  \u2022  Right: background  \u2022  Middle: on/off"
				: "Drag: move  \u2022  Scroll: size  \u2022  Right-click: background  \u2022  Middle-click: on/off";
		hint = font.plainSubstrByWidth(hint, width - 12);
		int hw = font.width(hint);
		g.fill((width - hw) / 2 - 4, y + 20, (width + hw) / 2 + 4, y + 32, 0xD0000000);
		g.text(font, hint, (width - hw) / 2, y + 22, Theme.TEXT, false);
	}

	private void button(GuiGraphicsExtractor g, int[] b, String text, int mx, int my) {
		boolean hover = inside(b, mx, my);
		g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], hover ? Theme.PURPLE_DARK : 0xE00C0814);
		g.outline(b[0], b[1], b[2], b[3], hover ? Theme.PURPLE_LIGHT : Theme.PURPLE);
		g.text(font, text, b[0] + (b[2] - font.width(text)) / 2, b[1] + 4, Theme.TEXT, false);
	}

	private static boolean inside(int[] b, double mx, double my) {
		return b != null && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		int btn = event.button();
		if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
			if (inside(accentBtn, mx, my)) {
				HudLayout.accent = Math.floorMod(HudLayout.accent + 1, Theme.ACCENT_NAMES.length);
				Theme.setAccent(HudLayout.accent);
				return true;
			}
			if (inside(resetBtn, mx, my)) {
				HudLayout.resetAll();
				SlayerClient.toast("HUD reset", "Everything is back in its default place", dev.slayer.client.hud.Toasts.Kind.INFO);
				return true;
			}
			if (inside(doneBtn, mx, my)) {
				onClose();
				return true;
			}
		}
		// topmost element first
		for (int i = SlayerHud.ELEMENTS.size() - 1; i >= 0; i--) {
			SlayerHud.Element e = SlayerHud.ELEMENTS.get(i);
			int[] b = boxes.get(e.id());
			if (b == null || !inside(b, mx, my)) continue;
			if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
				dragging = e;
				dragOffX = (float) (mx - b[0]);
				dragOffY = (float) (my - b[1]);
			} else if (btn == InputConstants.MOUSE_BUTTON_RIGHT) {
				HudLayout.Entry L = HudLayout.get(e.id());
				L.background = !L.background;
			} else if (btn == InputConstants.MOUSE_BUTTON_MIDDLE) {
				e.module().toggle();
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			dragging = null;
			HudLayout.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		for (int i = SlayerHud.ELEMENTS.size() - 1; i >= 0; i--) {
			SlayerHud.Element e = SlayerHud.ELEMENTS.get(i);
			int[] b = boxes.get(e.id());
			if (b == null || !inside(b, mx, my)) continue;
			HudLayout.Entry L = HudLayout.get(e.id());
			L.scale = Math.max(0.5f, Math.min(2.5f, Math.round((L.scale + (float) sy * 0.1f) * 10) / 10f));
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
