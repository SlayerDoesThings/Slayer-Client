package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.SlayerClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** "What's new" page: every version's changes, newest first. */
public class UpdateLogScreen extends Screen {
	private final Screen parent;
	private int scroll, maxScroll;
	private int[] doneBox;

	public UpdateLogScreen(Screen parent) {
		super(Component.literal("Update Log"));
		this.parent = parent;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		if (minecraft != null) minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xB0000000);
		int ww = Math.min(420, width - 20), wh = height - 30, x0 = (width - ww) / 2, y0 = 15;
		g.fill(x0 - 1, y0 - 1, x0 + ww + 1, y0 + wh + 1, Theme.pulse(1.6f));
		g.fill(x0, y0, x0 + ww, y0 + wh, 0xF2090610);
		g.fillGradient(x0, y0, x0 + ww, y0 + 22, 0xFF2A0A4A, 0xFF12061F);
		g.text(font, "✦ UPDATE LOG", x0 + 8, y0 + 7, Theme.PURPLE_LIGHT, true);
		String you = "You have v" + SlayerClient.VERSION;
		g.text(font, you, x0 + ww - 8 - font.width(you), y0 + 7, Theme.TEXT_DIM, false);

		int listY = y0 + 26, listH = wh - 26 - 26, textW = ww - 40;
		g.enableScissor(x0, listY, x0 + ww, listY + listH);
		int y = listY + 4 - scroll, start = y;
		for (UpdateLog.Entry e : UpdateLog.ENTRIES) {
			boolean current = e.shown().equals(SlayerClient.VERSION);
			// version header
			String tag = e.version().equals("Earlier") ? "Earlier" : "v" + e.shown();
			int tw = font.width(tag) + 10;
			g.fill(x0 + 8, y, x0 + 8 + tw, y + 13, current ? Theme.PURPLE : 0xFF2A1A40);
			g.text(font, tag, x0 + 13, y + 3, 0xFFFFFFFF, false);
			g.text(font, e.title(), x0 + 14 + tw, y + 3, Theme.PURPLE_LIGHT, true);
			if (current) g.text(font, "§a● installed", x0 + ww - 14 - font.width("● installed"), y + 3, 0xFFFFFFFF, false);
			y += 17;
			for (String line : e.lines()) {
				char kind = line.charAt(0);
				String text = line.substring(2);
				int col = kind == '+' ? 0xFF6BFF8A : kind == '-' ? 0xFFFF6B6B : 0xFFFFC14D;
				String sym = kind == '+' ? "+" : kind == '-' ? "−" : "•";
				List<String> wrapped = wrap(text, textW);
				g.text(font, sym, x0 + 16, y, col, false);
				for (String part : wrapped) {
					g.text(font, part, x0 + 26, y, 0xFFD8CCE8, false);
					y += 10;
				}
				y += 1;
			}
			y += 4;
			g.fill(x0 + 8, y, x0 + ww - 8, y + 1, 0xFF241238);
			y += 7;
		}
		g.disableScissor();
		int total = y - start;
		maxScroll = Math.max(0, total - listH);
		scroll = Math.min(scroll, maxScroll);
		if (maxScroll > 0) {
			int barH = Math.max(16, listH * listH / total), barY = listY + (listH - barH) * scroll / maxScroll;
			g.fill(x0 + ww - 4, listY, x0 + ww - 2, listY + listH, 0xFF1A1028);
			g.fill(x0 + ww - 4, barY, x0 + ww - 2, barY + barH, Theme.PURPLE);
		}

		// key: + new  • changed  − removed
		int fy = y0 + wh - 20;
		g.text(font, "§a+ new   §6• changed   §c− removed", x0 + 8, fy + 6, 0xFFFFFFFF, false);
		int bw = 50, bx = x0 + ww - 8 - bw;
		boolean hover = mx >= bx && mx < bx + bw && my >= fy && my < fy + 16;
		g.fill(bx, fy, bx + bw, fy + 16, hover ? Theme.PURPLE : Theme.PURPLE_DARK);
		g.text(font, "Done", bx + (bw - font.width("Done")) / 2, fy + 4, 0xFFFFFFFF, false);
		doneBox = new int[]{bx, fy, bw, 16};
	}

	private List<String> wrap(String text, int w) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.isEmpty() ? word : line + " " + word;
			if (font.width(test) > w && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else line = new StringBuilder(test);
		}
		if (!line.isEmpty()) out.add(line.toString());
		return out;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && doneBox != null
				&& event.x() >= doneBox[0] && event.x() < doneBox[0] + doneBox[2] && event.y() >= doneBox[1] && event.y() < doneBox[1] + doneBox[3]) {
			onClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (sy * 22)));
		return true;
	}
}
