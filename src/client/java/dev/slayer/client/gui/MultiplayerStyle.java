package dev.slayer.client.gui;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Purple & black Multiplayer menu: animated background, Reliable Client title, purple buttons,
 * a glowing outline on the picked server, a "Rejoin" button for the last server you played on.
 * Also: "join this server" requests from the Reliable Client Launcher.
 */
public final class MultiplayerStyle {
	private static final Path LAST = FabricLoader.getInstance().getConfigDir().resolve("slayer-client-lastserver.txt");
	private static final Path QUICK_JOIN = FabricLoader.getInstance().getConfigDir().resolve("slayer-client-quickjoin.txt");
	private static final long START = System.currentTimeMillis();
	private static boolean quickJoinChecked;

	private MultiplayerStyle() {
	}

	/** Remember the server you join (for the Rejoin button). */
	public static void onJoin(Minecraft mc) {
		ServerData s = mc.getCurrentServer();
		if (s == null || s.isLan()) return;
		try {
			Files.writeString(LAST, s.name + "\n" + s.ip, StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	private static String[] lastServer() {
		try {
			String[] p = Files.readString(LAST, StandardCharsets.UTF_8).split("\n", 2);
			return p.length == 2 && !p[1].isBlank() ? new String[]{p[0].trim(), p[1].trim()} : null;
		} catch (Exception e) {
			return null;
		}
	}

	private static final Path SERVER = FabricLoader.getInstance().getConfigDir().resolve("slayer-client-server.txt");
	static long startedAt;

	/** {start page, server address} - set in the launcher's Settings. */
	private static String[] myServer() {
		String url = "https://aternos.org/server/", addr = "";
		try {
			String[] p = Files.readString(SERVER, StandardCharsets.UTF_8).split("\n", 2);
			if (p[0].trim().startsWith("https://")) url = p[0].trim();
			if (p.length > 1) addr = p[1].trim();
		} catch (Exception ignored) {
		}
		return new String[]{url, addr};
	}

	private static void connect(Minecraft mc, Screen parent, String name, String ip) {
		ServerData data = new ServerData(name, ip, ServerData.Type.OTHER);
		ConnectScreen.startConnecting(parent, mc, ServerAddress.parseString(ip), data, false, null);
	}

	/** The launcher's "Join server when the game opens" - checked once, on the first title screen. */
	public static void onTitleScreen(Minecraft mc, Screen screen) {
		if (quickJoinChecked || !(screen instanceof TitleScreen)) return;
		quickJoinChecked = true;
		try {
			if (!Files.exists(QUICK_JOIN)) return;
			String ip = Files.readString(QUICK_JOIN, StandardCharsets.UTF_8).trim();
			Files.deleteIfExists(QUICK_JOIN);
			if (ip.isEmpty()) return;
			mc.execute(() -> connect(mc, new JoinMultiplayerScreen(screen), ip, ip));
		} catch (Exception ignored) {
		}
	}

	// ======================================================================

	public static void style(Minecraft mc, JoinMultiplayerScreen screen, int w, int h) {
		// title
		for (var wd : Screens.getWidgets(screen)) {
			if (wd instanceof StringWidget sw && sw.getMessage().getString().equals(screen.getTitle().getString())) {
				sw.setMessage(Component.literal("§5✦ §d§lRELIABLE CLIENT §8│ §fMultiplayer"));
			}
		}
		// top-left: menu + rejoin
		Screens.getWidgets(screen).add(Button.builder(Component.literal("✦ Menu"),
				b -> mc.gui.setScreen(new ClickGuiScreen(screen))).bounds(6, 6, 56, 20).build());
		// Start Server: opens your Aternos page (you press Start there); the server list shows it green once it's up
		String[] srv = myServer();
		Screens.getWidgets(screen).add(Button.builder(Component.literal("\u00a7a\u25b6 \u00a7fStart Server"),
				b -> {
					startedAt = System.currentTimeMillis();
					net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(screen, java.net.URI.create(srv[0]));
				}).bounds(screen.width - 96, 6, 90, 20).build());
		Screens.getWidgets(screen).add(Button.builder(Component.literal("\u00a79\u25cf \u00a7fDiscord"),
				b -> dev.slayer.client.SlayerClient.openDiscord(screen)).bounds(screen.width - 164, 6, 64, 20).build());
		String[] last = lastServer();
		if (last != null) {
			String label = last[0].length() > 16 ? last[0].substring(0, 15) + "…" : last[0];
			Screens.getWidgets(screen).add(Button.builder(Component.literal("↻ Rejoin " + label),
					b -> connect(mc, screen, last[0], last[1])).bounds(66, 6, 130, 20).build());
		}

		styleMenu(mc, screen, false);
	}

	/** Is this one of Minecraft's own menus outside a world (title screen, worlds, options, servers...)? */
	public static boolean isMenu(Minecraft mc, Screen screen) {
		if (mc.level != null) return false;
		String cls = screen.getClass().getName();
		return !cls.startsWith("dev.slayer.") && !(screen instanceof net.minecraft.client.gui.screens.LevelLoadingScreen);
	}

	/** The purple & black look for any menu: background, purple buttons, glowing list selection, purple title. */
	public static void styleMenu(Minecraft mc, Screen screen, boolean title) {
		if (title) {
			for (var wd : Screens.getWidgets(screen)) {
				if (wd instanceof StringWidget sw && !screen.getTitle().getString().isEmpty()
						&& sw.getMessage().getString().equals(screen.getTitle().getString())) {
					sw.setMessage(Component.literal("\u00a7d\u00a7l" + screen.getTitle().getString()));
				}
			}
		}
		ScreenEvents.afterBackground(screen).register((s, g, mx, my, d) -> background(g, s.width, s.height));
		ScreenEvents.afterExtract(screen).register((s, g, mx, my, d) -> foreground(mc, s, g, mx, my));
	}

	private static void background(GuiGraphicsExtractor g, int w, int h) {
		float t = (System.currentTimeMillis() - START) / 1000f;
		g.fillGradient(0, 0, w, h, 0xF01A0830, 0xF805030A);
		// soft glow behind the list
		int cx = w / 2, cy = h / 2;
		for (int i = 6; i >= 1; i--) {
			int rw = w * i / 12, rh = h * i / 14;
			g.fill(cx - rw, cy - rh, cx + rw, cy + rh, Theme.alpha(Theme.PURPLE_DEEP, 10));
		}
		// drifting purple squares
		for (int i = 0; i < 28; i++) {
			float speed = 6 + (i * 37 % 11) * 2.2f;
			int size = 2 + (i * 13 % 5);
			int x = (int) ((i * 97.3f + Math.sin(t * 0.4f + i) * 12) % w);
			if (x < 0) x += w;
			int y = (int) (h + 20 - ((t * speed + i * 53) % (h + 40)));
			int a = 40 + (i * 29 % 70);
			g.fill(x, y, x + size, y + size, Theme.alpha(Theme.PURPLE_LIGHT, a));
		}
	}

	private static void foreground(Minecraft mc, Screen screen, GuiGraphicsExtractor g, int mx, int my) {
		var font = mc.font;
		g.nextStratum(); // draw over the normal buttons

		// glowing lines at the top and bottom of every list (servers, worlds, packs...) + outline on the picked entry
		for (var wd : Screens.getWidgets(screen)) {
			if (!(wd instanceof net.minecraft.client.gui.components.AbstractSelectionList<?> list)) continue;
			int x0 = list.getX(), x1 = list.getRight(), top = list.getY(), bot = list.getBottom();
			int glow = Theme.pulse(1.5f);
			g.fillGradient(x0, top - 1, x1, top, Theme.alpha(glow, 200), Theme.alpha(glow, 200));
			g.fill(x0, bot, x1, bot + 1, Theme.alpha(glow, 200));
			if (list.getSelected() instanceof net.minecraft.client.gui.layouts.LayoutElement sel) {
				int ey = sel.getY(), eh = sel.getHeight();
				if (ey + eh > top && ey < bot) {
					g.enableScissor(x0, top, x1, bot);
					int ex = sel.getX(), ew = sel.getWidth();
					g.fill(ex - 2, ey - 2, ex + ew + 2, ey + eh + 2, Theme.alpha(Theme.PURPLE, 34));
					g.outline(ex - 2, ey - 2, ew + 4, eh + 4, Theme.pulse(2f));
					g.disableScissor();
				}
			}
		}

		// purple buttons
		for (var wd : Screens.getWidgets(screen)) {
			if (!(wd instanceof net.minecraft.client.gui.components.AbstractButton b) || !b.visible) continue;
			// icon buttons (language, accessibility), the copyright text, checkboxes and lock icons keep their own look
			if (b instanceof net.minecraft.client.gui.components.SpriteIconButton || b instanceof net.minecraft.client.gui.components.ImageButton
					|| b instanceof net.minecraft.client.gui.components.PlainTextButton || b instanceof net.minecraft.client.gui.components.Checkbox
					|| b instanceof net.minecraft.client.gui.components.LockIconButton || b.getMessage().getString().isEmpty()) continue;
			drawButton(g, font, b);
		}
	}

	private static void drawButton(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, AbstractWidget b) {
		int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
		boolean on = b.active;
		boolean hot = on && b.isHoveredOrFocused();
		int top = !on ? 0xFF1A1422 : hot ? Theme.PURPLE : Theme.PURPLE_DARK;
		int bottom = !on ? 0xFF120D18 : hot ? Theme.PURPLE_DARK : Theme.PURPLE_DEEP;
		g.fillGradient(x, y, x + w, y + h, top, bottom);
		g.fill(x, y, x + w, y + 1, on ? Theme.alpha(Theme.PURPLE_LIGHT, hot ? 255 : 150) : 0xFF2A2234);
		g.outline(x, y, w, h, on ? (hot ? Theme.PURPLE_LIGHT : Theme.alpha(Theme.PURPLE_LIGHT, 110)) : 0xFF2A2234);
		g.enableScissor(x + 2, y, x + w - 2, y + h);
		g.centeredText(font, b.getMessage(), x + w / 2, y + (h - 8) / 2, on ? (hot ? 0xFFFFFFFF : 0xFFEADCFF) : 0xFF6E6478);
		g.disableScissor();
	}
}
