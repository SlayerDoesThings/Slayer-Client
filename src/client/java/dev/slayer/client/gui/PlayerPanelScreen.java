package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.module.OpCommands;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Player Panel (operators): one row per online player with admin buttons. */
public class PlayerPanelScreen extends Screen {
	private final Screen parent;
	private final List<Object[]> hits = new ArrayList<>();
	private static final Set<String> FROZEN = new HashSet<>();
	private int scroll, maxScroll;

	public PlayerPanelScreen(Screen parent) {
		super(Component.literal("Player Panel"));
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

	private void cmd(String c) {
		OpCommands.send(c);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		hits.clear();
		g.fill(0, 0, width, height, 0x90000000);
		int ww = Math.min(530, width - 20), wh = height - 30, x0 = (width - ww) / 2, y0 = 15;
		g.fill(x0 - 1, y0 - 1, x0 + ww + 1, y0 + wh + 1, Theme.pulse(1.6f));
		g.fill(x0, y0, x0 + ww, y0 + wh, 0xF2090610);
		g.fillGradient(x0, y0, x0 + ww, y0 + 22, 0xFF2A0A4A, 0xFF12061F);
		g.text(font, "✦ PLAYER PANEL", x0 + 8, y0 + 7, Theme.PURPLE_LIGHT, true);
		String note = SlayerClient.isOperator() ? "● op" : "● not op - buttons won't work";
		g.text(font, note, x0 + ww - 8 - font.width(note), y0 + 7, SlayerClient.isOperator() ? 0xFF7CFF9A : 0xFFFF6B6B, false);

		List<PlayerInfo> players = new ArrayList<>(minecraft.getConnection() == null ? List.of() : minecraft.getConnection().getOnlinePlayers());
		players.sort((a, b) -> a.getProfile().name().compareToIgnoreCase(b.getProfile().name()));
		int listY = y0 + 28, listH = wh - 52, rowH = 24;
		maxScroll = Math.max(0, players.size() * rowH - listH);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		g.enableScissor(x0, listY, x0 + ww, listY + listH);
		int y = listY - scroll;
		String me = minecraft.player.getName().getString();
		for (PlayerInfo info : players) {
			String name = info.getProfile().name();
			boolean isMe = name.equals(me);
			boolean hover = mx >= x0 + 6 && mx < x0 + ww - 6 && my >= y && my < y + rowH - 2;
			g.fill(x0 + 6, y, x0 + ww - 6, y + rowH - 2, hover ? 0xFF1A1028 : 0xFF110B19);
			g.fill(x0 + 6, y, x0 + 8, y + rowH - 2, isMe ? 0xFF7CFF9A : Theme.PURPLE);
			String mode = info.getGameMode() == null ? "?" : info.getGameMode().getName();
			g.text(font, name + (isMe ? " §7(you)" : ""), x0 + 14, y + 3, Theme.TEXT, false);
			g.text(font, mode + " • " + info.getLatency() + "ms" + (FROZEN.contains(name) ? " • §bfrozen" : ""), x0 + 14, y + 12, 0xFF8A7F98, false);
			int bx = x0 + ww - 10;
			if (!isMe) bx = small(g, bx, y + 4, FROZEN.contains(name) ? "Unfreeze" : "Freeze", 0xFF66CCFF, mx, my, listY, listH, () -> {
				boolean f = FROZEN.contains(name);
				cmd("attribute " + name + " minecraft:movement_speed base set " + (f ? "0.1" : "0"));
				cmd("attribute " + name + " minecraft:jump_strength base set " + (f ? "0.42" : "0"));
				if (f) FROZEN.remove(name);
				else FROZEN.add(name);
			});
			bx = small(g, bx, y + 4, "Mode", 0xFFFFC14D, mx, my, listY, listH, () -> {
				String next = switch (mode) {
					case "survival" -> "creative";
					case "creative" -> "spectator";
					case "spectator" -> "adventure";
					default -> "survival";
				};
				cmd("gamemode " + next + " " + name);
			});
			bx = small(g, bx, y + 4, "Feed", 0xFFFFB86B, mx, my, listY, listH, () -> cmd("effect give " + name + " minecraft:saturation 1 20 true"));
			bx = small(g, bx, y + 4, "Heal", 0xFFFF6B8B, mx, my, listY, listH, () -> cmd("effect give " + name + " minecraft:instant_health 1 10 true"));
			// inventory viewer works on everyone (yourself too: handy for your ender chest)
			bx = small(g, bx, y + 4, "Inventory", 0xFFC77DFF, mx, my, listY, listH, () -> minecraft.gui.setScreen(new PlayerInventoryScreen(this, name)));
			if (!isMe) {
				bx = small(g, bx, y + 4, "Bring", 0xFF7CFF9A, mx, my, listY, listH, () -> cmd("tp " + name + " @s"));
				small(g, bx, y + 4, "Go To", 0xFF7CFF9A, mx, my, listY, listH, () -> cmd("tp @s " + name));
			}
			y += rowH;
		}
		g.disableScissor();
		int fy = y0 + wh - 20;
		g.fill(x0, fy - 2, x0 + ww, fy - 1, 0xFF241238);
		int doneW = font.width("Done") + 16;
		chip(g, x0 + ww - 8 - doneW, fy, doneW, "Done", mx, my, this::onClose);
		int allW = font.width("Bring Everyone") + 12;
		chip(g, x0 + 8, fy, allW, "Bring Everyone", mx, my, () -> {
			cmd("tp @a[name=!" + me + "] @s");
			SlayerClient.toast("Player Panel", "Everyone is here", Toasts.Kind.ON);
		});
		int healW = font.width("Heal Everyone") + 12;
		chip(g, x0 + 12 + allW, fy, healW, "Heal Everyone", mx, my, () -> cmd("effect give @a minecraft:instant_health 1 10 true"));
	}

	private int small(GuiGraphicsExtractor g, int right, int y, String text, int col, int mx, int my, int clipY, int clipH, Runnable run) {
		int w = font.width(text) + 10, x = right - w;
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14 && my >= clipY && my < clipY + clipH;
		g.fill(x, y, x + w, y + 14, hover ? 0xFF2A1A40 : 0xFF1A1226);
		g.outline(x, y, w, 14, hover ? col : 0xFF3A2A50);
		g.text(font, text, x + 5, y + 3, col, false);
		int top = Math.max(y, clipY), bottom = Math.min(y + 14, clipY + clipH);
		if (bottom > top) hits.add(new Object[]{x, top, w, bottom - top, run});
		return x - 3;
	}

	private void chip(GuiGraphicsExtractor g, int x, int y, int w, String text, int mx, int my, Runnable run) {
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
		g.fill(x, y, x + w, y + 16, hover ? Theme.PURPLE_DARK : 0xFF1A1226);
		g.outline(x, y, w, 16, hover ? Theme.PURPLE_LIGHT : 0xFF3A2A50);
		g.text(font, text, x + (w - font.width(text)) / 2, y + 4, Theme.TEXT, false);
		hits.add(new Object[]{x, y, w, 16, run});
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
		scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (sy * 24)));
		return true;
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
