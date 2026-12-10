package dev.slayer.client.hud;

import dev.slayer.client.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** Small purple notifications that slide in at the bottom-right and fade away. */
public final class Toasts {
	public enum Kind {
		ON(0xFF7CFF9A), OFF(0xFFFF6B8B), INFO(0xFFC77DFF), WARN(0xFFFFB86B);
		final int color;

		Kind(int color) {
			this.color = color;
		}
	}

	private record Toast(String title, String text, Kind kind, long born) {
	}

	private static final List<Toast> LIST = new ArrayList<>();
	private static final long LIFE = 2600, ANIM = 220;

	private Toasts() {
	}

	public static void show(String title, String text, Kind kind) {
		// same title again: replace it instead of stacking
		LIST.removeIf(t -> t.title.equals(title));
		LIST.add(new Toast(title, text, kind, System.currentTimeMillis()));
		while (LIST.size() > 5) LIST.remove(0);
	}

	public static void draw(GuiGraphicsExtractor g, int screenW, int screenH) {
		if (LIST.isEmpty()) return;
		Font font = Minecraft.getInstance().font;
		long now = System.currentTimeMillis();
		LIST.removeIf(t -> now - t.born > LIFE);
		int y = screenH - 34;
		for (int i = LIST.size() - 1; i >= 0; i--) {
			Toast t = LIST.get(i);
			long age = now - t.born;
			float in = Math.min(1f, age / (float) ANIM);
			float out = Math.min(1f, (LIFE - age) / (float) ANIM);
			float vis = ease(Math.min(in, out));
			int w = Math.max(font.width(t.title), font.width(t.text)) + 22;
			int h = t.text.isEmpty() ? 16 : 26;
			int x = screenW - (int) ((w + 6) * vis);
			int alpha = (int) (255 * vis);
			g.fill(x, y - h, x + w, y, Theme.alpha(0xFF0C0814, (int) (0xE8 * vis)));
			g.fill(x, y - h, x + 2, y, Theme.alpha(t.kind.color, alpha));
			g.fill(x, y - 1, x + (int) (w * (1 - age / (float) LIFE)), y, Theme.alpha(Theme.PURPLE, alpha));
			if (alpha > 8) {
				g.text(font, t.title, x + 8, y - h + 4, Theme.alpha(t.kind.color, alpha), true);
				if (!t.text.isEmpty()) g.text(font, t.text, x + 8, y - h + 14, Theme.alpha(0xFFD8CCE8, alpha), false);
			}
			y -= h + 4;
		}
	}

	private static float ease(float t) {
		t = Math.max(0, Math.min(1, t));
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}
}
