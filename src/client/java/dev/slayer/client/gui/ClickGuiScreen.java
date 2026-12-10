package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.Config;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.module.Category;
import dev.slayer.client.module.Module;
import dev.slayer.client.module.Modules;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.Setting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Reliable Client menu (Right Shift).
 * One window that scales to your screen: categories on the left, module cards on the right,
 * settings open in a drawer. Type to search, scroll with the mouse wheel.
 */
public class ClickGuiScreen extends Screen {
	/** Kept for the config file (old floating-panel layout). */
	public static final Map<Category, int[]> PANEL_POS = new EnumMap<>(Category.class);

	private enum Tab {MODULES, KEYBINDS}

	private static Tab tab = Tab.MODULES;
	private static Category selected = Category.VISUAL;
	private static float scrollTarget, scrollSmooth;
	/** y offset of each category header inside the module list (for the jump list). */
	private final Map<Category, Integer> sectionY = new EnumMap<>(Category.class);
	private static Module drawer;
	private static final Map<Category, Integer> SCROLL = new EnumMap<>(Category.class);

	private static final int HEADER_H = 26, SIDEBAR_W = 104, FOOTER_H = 16, CARD_H = 24, CARD_MIN_W = 132, GAP = 4;

	private enum Kind {CATEGORY, MODULE, BOOL, SLIDER, MODE, CLOSE, TAB_MODULES, TAB_KEYS, EDIT_HUD, WAYPOINTS, UPDATES, KEY}

	private record KeyRow(String section, String name, KeyMapping key) {
	}

	private record Hit(Kind kind, int x, int y, int w, int h, Category cat, Module mod, Setting set, KeyMapping key, String label) {
		Hit(Kind kind, int x, int y, int w, int h, Category cat, Module mod, Setting set) {
			this(kind, x, y, w, h, cat, mod, set, null, null);
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final List<Hit> hits = new ArrayList<>();
	/** Smooth animations: hover glow and toggle-knob position per module. */
	private static final Map<Module, float[]> ANIM = new java.util.HashMap<>();
	private static final Map<Category, Float> SMOOTH_SCROLL = new EnumMap<>(Category.class);
	private long lastFrame = System.currentTimeMillis();
	private long categoryChangedAt = 0;
	private float frameDt = 0.016f;
	private float sidebarY = -1;
	private static int drawerScroll;
	private int drawerMaxScroll;

	// dropdown for "pick one" settings
	private ModeSetting dropdown;
	private int ddX, ddY, ddW, ddScroll, ddMaxScroll;
	private String ddFilter = "";
	private final java.util.List<Object[]> ddRows = new java.util.ArrayList<>(); // {y, value}
	private int[] ddBox;
	private int drawerX = -1;
	private final Screen parent;
	private final long openedAt = System.currentTimeMillis();
	private Hit sliderDrag;
	private Module hovered;
	/** Key waiting to be bound (from the Keybinds page or a middle-clicked card). */
	private KeyMapping bindingKey;
	private String bindingName;
	/** The key that finished a binding also arrives as a typed character: ignore it. */
	private boolean swallowChar;
	private static String search = "";
	private int contentMaxScroll;

	// window rectangle (computed every frame so it always fits the screen)
	private int wx, wy, ww, wh;

	public ClickGuiScreen() {
		this(null);
	}

	public ClickGuiScreen(Screen parent) {
		super(Component.literal(SlayerClient.NAME));
		this.parent = parent;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		// Minecraft 26.3 only sends typed letters while text input is switched on (needed for search)
		if (minecraft != null) minecraft.textInputManager().startTextInput(this);
	}

	@Override
	public void removed() {
		if (minecraft != null) minecraft.textInputManager().stopTextInput(this);
		super.removed();
	}

	@Override
	public void onClose() {
		Config.save();
		if (parent != null && minecraft != null) minecraft.gui.setScreen(parent);
		else super.onClose();
	}

	// =====================================================================
	// Remember where you were (also after restarting the game)
	// =====================================================================

	public static com.google.gson.JsonObject saveState() {
		var o = new com.google.gson.JsonObject();
		o.addProperty("tab", tab.name());
		o.addProperty("category", selected.name());
		o.addProperty("scroll", scrollTarget);
		o.addProperty("drawer", drawer == null ? "" : drawer.id);
		o.addProperty("drawerScroll", drawerScroll);
		o.addProperty("search", search);
		return o;
	}

	public static void loadState(com.google.gson.JsonObject o) {
		try {
			if (o.has("tab")) tab = Tab.valueOf(o.get("tab").getAsString());
			if (o.has("category")) selected = Category.valueOf(o.get("category").getAsString());
			if (o.has("scroll")) scrollTarget = scrollSmooth = o.get("scroll").getAsFloat();
			if (o.has("drawer")) {
				String id = o.get("drawer").getAsString();
				drawer = null;
				for (Module m : Modules.ALL) if (m.id.equals(id)) drawer = m;
			}
			if (o.has("drawerScroll")) drawerScroll = o.get("drawerScroll").getAsInt();
			if (o.has("search")) search = o.get("search").getAsString();
		} catch (Exception ignored) {
			// old or broken value: just start fresh
		}
	}

	private void layout() {
		ww = Math.min(width - 16, Math.max(360, Math.min(700, width - 60)));
		wh = Math.min(height - 16, Math.max(220, Math.min(420, height - 50)));
		wx = (width - ww) / 2;
		wy = (height - wh) / 2;
	}

	// =====================================================================
	// Drawing
	// =====================================================================

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		layout();
		long nowMs = System.currentTimeMillis();
		frameDt = Math.min(0.1f, (nowMs - lastFrame) / 1000f);
		lastFrame = nowMs;
		float t = Math.min(1f, (System.currentTimeMillis() - openedAt) / 200f);
		float ease = 1 - (1 - t) * (1 - t);

		g.fill(0, 0, width, height, Theme.alpha(0xFF000000, (int) (0x90 * ease)));
		if (sliderDrag != null && sliderDrag.set() instanceof SliderSetting sl) {
			sl.setFraction((mouseX - sliderDrag.x()) / (double) sliderDrag.w());
		}

		hits.clear();
		hovered = null;

		int slide = (int) ((1 - ease) * 12);
		int x0 = wx, y0 = wy + slide;

		// window + glowing border
		g.fill(x0 - 1, y0 - 1, x0 + ww + 1, y0 + wh + 1, Theme.pulse(1.6f));
		g.fill(x0, y0, x0 + ww, y0 + wh, 0xF2090610);

		drawHeader(g, x0, y0);
		drawSidebar(g, x0, y0 + HEADER_H, mouseX, mouseY);
		int cx = x0 + SIDEBAR_W, cy = y0 + HEADER_H, cw = ww - SIDEBAR_W, ch = wh - HEADER_H - FOOTER_H;
		int drawerW = drawer != null ? Math.min(170, cw / 2) : 0;
		drawContent(g, cx, cy, cw - drawerW, ch, mouseX, mouseY);
		drawerX = drawer != null ? cx + cw - drawerW : -1;
		if (drawer != null) drawDrawer(g, cx + cw - drawerW, cy, drawerW, ch, mouseX, mouseY);
		drawFooter(g, x0, y0 + wh - FOOTER_H);
		if (dropdown != null) drawDropdown(g, mouseX, mouseY);
		dev.slayer.client.hud.Toasts.draw(g, width, height);
	}

	/** Moves value toward target smoothly (frame-rate independent). */
	private float approach(float value, float target, float speed) {
		float k = 1f - (float) Math.exp(-speed * frameDt);
		return value + (target - value) * k;
	}

	private float[] anim(Module m) {
		return ANIM.computeIfAbsent(m, k -> new float[]{0f, k.isEnabled() ? 1f : 0f});
	}

	private void drawHeader(GuiGraphicsExtractor g, int x0, int y0) {
		g.fillGradient(x0, y0, x0 + ww, y0 + HEADER_H, 0xFF2A0A4A, 0xFF12061F);
		g.fill(x0, y0 + HEADER_H - 1, x0 + ww, y0 + HEADER_H, Theme.PURPLE_DARK);
		String title = "RELIABLE CLIENT";
		int tx = x0 + 10, ty = y0 + 9;
		for (int i = 0; i < title.length(); i++) {
			String ch = String.valueOf(title.charAt(i));
			g.text(font, ch, tx, ty, Theme.wave(i), true);
			tx += font.width(ch);
		}
		g.text(font, " v" + SlayerClient.VERSION, tx, ty, Theme.TEXT_DIM, false);

		// search box (top right)
		int sw = Math.min(150, ww / 3), sx = x0 + ww - sw - 8, sy = y0 + 5, sh = 16;
		boolean active = !search.isEmpty();
		g.fill(sx, sy, sx + sw, sy + sh, 0xFF07050B);
		g.outline(sx, sy, sw, sh, active ? Theme.PURPLE_LIGHT : Theme.PURPLE_DARK);
		String shown = active ? search : "Type to search...";
		while (font.width(shown) > sw - 22 && shown.length() > 1) shown = shown.substring(1);
		boolean caret = active && (System.currentTimeMillis() / 500) % 2 == 0;
		g.text(font, "⌕", sx + 4, sy + 4, Theme.PURPLE_LIGHT, false);
		g.text(font, shown + (caret ? "_" : ""), sx + 15, sy + 4, active ? Theme.TEXT : Theme.TEXT_DIM, false);
	}

	private void drawSidebar(GuiGraphicsExtractor g, int x0, int y0, int mx, int my) {
		int h = wh - HEADER_H - FOOTER_H;
		g.fill(x0, y0, x0 + SIDEBAR_W, y0 + h, 0xFF0C0814);
		g.fill(x0 + SIDEBAR_W - 1, y0, x0 + SIDEBAR_W, y0 + h, 0xFF241238);
		// shrink the top buttons / hide the "Jump to" label on small screens so every category fits
		int cats = Category.values().length;
		int rowH = h >= 5 * 20 + 19 + cats * 11 + 22 ? 20 : 15;
		boolean jumpLabel = h >= 5 * rowH + 19 + cats * 10 + 22;
		int y = y0 + 4;

		int on = 0;
		for (Module m : Modules.ALL) if (m.isEnabled()) on++;
		// sliding highlight behind the active tab
		float targetY = y0 + 4 + (tab == Tab.MODULES ? 0 : rowH);
		sidebarY = sidebarY < 0 ? targetY : approach(sidebarY, targetY, 20f);
		int hy = Math.round(sidebarY);
		g.fillGradient(x0, hy, x0 + SIDEBAR_W - 1, hy + rowH, Theme.PURPLE_DARK, Theme.PURPLE_DEEP);
		g.fill(x0, hy, x0 + 2, hy + rowH, Theme.PURPLE_LIGHT);

		y = sideRow(g, x0, y, rowH, "\u2605", "All Modules", on > 0 ? Integer.toString(on) : "", tab == Tab.MODULES, Kind.TAB_MODULES, mx, my);
		y = sideRow(g, x0, y, rowH, "\u2261", "Keybinds", "", tab == Tab.KEYBINDS, Kind.TAB_KEYS, mx, my);
		y = sideRow(g, x0, y, rowH, "\u270e", "Edit HUD", "", false, Kind.EDIT_HUD, mx, my);
		y = sideRow(g, x0, y, rowH, "\u2726", "Waypoints", "", false, Kind.WAYPOINTS, mx, my);
		y = sideRow(g, x0, y, rowH, "\u2709", "Update Log", "v" + SlayerClient.VERSION, false, Kind.UPDATES, mx, my);

		// jump list: click a category to scroll to it
		y += 4;
		g.fill(x0 + 6, y, x0 + SIDEBAR_W - 7, y + 1, 0xFF241238);
		y += 4;
		if (jumpLabel) {
			g.text(font, "Jump to", x0 + 7, y, 0xFF6B5F7A, false);
			y += 11;
		}
		int small = Math.min(15, Math.max(9, (y0 + h - 18 - y) / cats));
		for (Category c : Category.values()) {
			if (y + small > y0 + h - 16) break;
			boolean hover = mx >= x0 && mx < x0 + SIDEBAR_W && my >= y && my < y + small;
			int cnt = 0;
			for (Module m : Modules.inCategory(c)) if (m.isEnabled()) cnt++;
			int col = hover ? Theme.TEXT : 0xFFB8A8CC;
			g.text(font, c.icon, x0 + 9, y + (small - 8) / 2, Theme.PURPLE_LIGHT, false);
			g.text(font, c.shortTitle, x0 + 21, y + (small - 8) / 2, col, false);
			if (cnt > 0) g.text(font, Integer.toString(cnt), x0 + SIDEBAR_W - 8 - font.width(Integer.toString(cnt)), y + (small - 8) / 2, Theme.PURPLE_LIGHT, false);
			hits.add(new Hit(Kind.CATEGORY, x0, y, SIDEBAR_W, small, c, null, null));
			y += small;
		}

		// connection status
		Minecraft mc = Minecraft.getInstance();
		String status;
		int col;
		if (mc.level == null) {
			status = "\u25cf Menu";
			col = Theme.TEXT_DIM;
		} else if (mc.hasSingleplayerServer()) {
			status = "\u25cf Singleplayer";
			col = 0xFF7CFF9A;
		} else if (SlayerClient.serverHasMod) {
			status = "\u25cf Reliable Client server";
			col = 0xFF7CFF9A;
		} else if (SlayerClient.isOperator()) {
			status = "\u25cf Server (op)";
			col = 0xFFC8FF7C;
		} else {
			status = "\u25cf Server (locked)";
			col = 0xFFFFB86B;
		}
		g.text(font, status, x0 + 7, y0 + h - 12, col, false);
	}

	private int sideRow(GuiGraphicsExtractor g, int x0, int y, int rowH, String icon, String title, String count, boolean sel,
			Kind kind, int mx, int my) {
		boolean hover = mx >= x0 && mx < x0 + SIDEBAR_W && my >= y && my < y + rowH;
		if (!sel && hover) g.fill(x0 + 2, y, x0 + SIDEBAR_W - 1, y + rowH, 0x701C1028);
		int ty = y + (rowH - font.lineHeight) / 2 + 1;
		g.text(font, icon, x0 + 7, ty, sel ? Theme.TEXT : Theme.PURPLE_LIGHT, false);
		g.text(font, title, x0 + 19, ty, sel ? Theme.TEXT : (hover ? 0xFFE0D4F0 : 0xFFB8A8CC), false);
		if (!count.isEmpty()) g.text(font, count, x0 + SIDEBAR_W - 8 - font.width(count), ty, Theme.PURPLE_LIGHT, false);
		hits.add(new Hit(kind, x0, y, SIDEBAR_W, rowH, null, null, null));
		return y + rowH;
	}

	private boolean matches(Module m) {
		if (search.isEmpty()) return true;
		String q = search.toLowerCase();
		return m.name.toLowerCase().contains(q) || m.description.toLowerCase().contains(q) || m.category.title.toLowerCase().contains(q);
	}

	private void drawContent(GuiGraphicsExtractor g, int x0, int y0, int w, int h, int mx, int my) {
		if (tab == Tab.KEYBINDS) {
			drawKeybinds(g, x0, y0, w, h, mx, my);
			return;
		}
		int listY = y0 + 2, listH = h - 4;
		int cols = Math.max(1, (w - 12 + GAP) / (CARD_MIN_W + GAP));
		int cardW = (w - 12 - (cols - 1) * GAP) / cols;
		int headerH = 18;

		// measure
		int total = 0;
		sectionY.clear();
		for (Category c : Category.values()) {
			List<Module> mods = new ArrayList<>();
			for (Module m : Modules.inCategory(c)) if (matches(m)) mods.add(m);
			if (mods.isEmpty()) continue;
			sectionY.put(c, total);
			total += headerH + ((mods.size() + cols - 1) / cols) * (CARD_H + GAP) + 4;
		}
		contentMaxScroll = Math.max(0, total - listH);
		scrollTarget = Math.max(0, Math.min(scrollTarget, contentMaxScroll));
		scrollSmooth = approach(scrollSmooth, scrollTarget, 18f);
		int scroll = Math.round(scrollSmooth);
		float switchT = Math.min(1f, (System.currentTimeMillis() - categoryChangedAt) / 180f);
		int switchOffset = (int) ((1 - switchT) * (1 - switchT) * 8);

		g.enableScissor(x0, listY, x0 + w, listY + listH);
		int y = listY - scroll + switchOffset;
		if (total == 0) g.text(font, "No modules match \"" + search + "\"", x0 + 10, listY + 10, Theme.TEXT_DIM, false);
		for (Category c : Category.values()) {
			List<Module> mods = new ArrayList<>();
			for (Module m : Modules.inCategory(c)) if (matches(m)) mods.add(m);
			if (mods.isEmpty()) continue;
			// section header
			if (y + headerH > listY && y < listY + listH) {
				int on = 0;
				for (Module m : mods) if (m.isEnabled()) on++;
				g.text(font, c.icon + " " + c.title, x0 + 8, y + 6, Theme.PURPLE_LIGHT, true);
				int tx = x0 + 14 + font.width(c.icon + " " + c.title);
				g.fill(tx, y + 10, x0 + w - 40, y + 11, 0xFF2A1D3A);
				String cnt = on + "/" + mods.size();
				g.text(font, cnt, x0 + w - 10 - font.width(cnt), y + 6, Theme.TEXT_DIM, false);
			}
			y += headerH;
			for (int i = 0; i < mods.size(); i++) {
				Module m = mods.get(i);
				int cx = x0 + 6 + (i % cols) * (cardW + GAP);
				int cy = y + (i / cols) * (CARD_H + GAP);
				if (cy + CARD_H < listY || cy > listY + listH) continue;
				boolean hover = mx >= cx && mx < cx + cardW && my >= cy && my < cy + CARD_H && my >= listY && my < listY + listH;
				if (hover) hovered = m;
				drawCard(g, m, cx, cy, cardW, hover);
				int hy = Math.max(cy, listY), hh = Math.min(cy + CARD_H, listY + listH) - hy;
				if (hh > 0) hits.add(new Hit(Kind.MODULE, cx, hy, cardW, hh, m.category, m, null));
			}
			y += ((mods.size() + cols - 1) / cols) * (CARD_H + GAP) + 4;
		}
		g.disableScissor();
		drawScrollbar(g, x0 + w - 3, listY, listH, total, scroll);
	}

	private void drawScrollbar(GuiGraphicsExtractor g, int x, int y, int h, int total, int scroll) {
		if (contentMaxScroll <= 0) return;
		int barH = Math.max(16, h * h / Math.max(1, total));
		int barY = y + (int) ((h - barH) * (scroll / (double) contentMaxScroll));
		g.fill(x, y, x + 2, y + h, 0xFF1C1028);
		g.fill(x, barY, x + 2, barY + barH, Theme.PURPLE);
	}

	/** Every key Reliable Client uses, grouped. */
	private List<KeyRow> keyRows() {
		List<KeyRow> rows = new ArrayList<>();
		rows.add(new KeyRow("General", "Open Reliable Client menu", SlayerClient.menuKey));
		rows.add(new KeyRow("General", "Zoom (hold)", SlayerClient.zoomKey));
		rows.add(new KeyRow("General", "Minimap zoom in", SlayerClient.minimapZoomIn));
		rows.add(new KeyRow("General", "Minimap zoom out", SlayerClient.minimapZoomOut));
		rows.add(new KeyRow("General", "Elytra Flight: faster", SlayerClient.elytraFaster));
		rows.add(new KeyRow("General", "Elytra Flight: slower", SlayerClient.elytraSlower));
		String[] nudge = {"forward", "back", "left", "right", "up", "down"};
		for (int i = 0; i < 6; i++) rows.add(new KeyRow("General", "Nudge preview " + nudge[i], SlayerClient.nudgeKeys[i]));
		for (Category c : Category.values()) {
			for (Module m : Modules.inCategory(c)) {
				if (m.toggleKey != null) rows.add(new KeyRow(c.title, (m.isAction() ? "Run " : "Toggle ") + m.name, m.toggleKey));
			}
		}
		if (!search.isEmpty()) {
			String q = search.toLowerCase();
			rows.removeIf(r -> !r.name().toLowerCase().contains(q) && !r.section().toLowerCase().contains(q));
		}
		return rows;
	}

	private boolean conflicts(KeyMapping k) {
		if (k == null || k.isUnbound() || minecraft == null) return false;
		for (KeyMapping other : minecraft.options.keyMappings) {
			if (other != k && !other.isUnbound() && other.same(k)) return true;
		}
		return false;
	}

	private void drawKeybinds(GuiGraphicsExtractor g, int x0, int y0, int w, int h, int mx, int my) {
		int listY = y0 + 2, listH = h - 4, rowH = 17, headerH = 16;
		List<KeyRow> rows = keyRows();
		int total = 0;
		String last = null;
		for (KeyRow r : rows) {
			if (!r.section().equals(last)) {
				total += headerH;
				last = r.section();
			}
			total += rowH;
		}
		contentMaxScroll = Math.max(0, total - listH);
		scrollTarget = Math.max(0, Math.min(scrollTarget, contentMaxScroll));
		scrollSmooth = approach(scrollSmooth, scrollTarget, 18f);
		int scroll = Math.round(scrollSmooth);

		g.enableScissor(x0, listY, x0 + w, listY + listH);
		int y = listY - scroll;
		last = null;
		int boxW = Math.min(110, w / 3);
		for (KeyRow r : rows) {
			if (!r.section().equals(last)) {
				if (y + headerH > listY && y < listY + listH) g.text(font, r.section(), x0 + 8, y + 5, Theme.PURPLE_LIGHT, true);
				y += headerH;
				last = r.section();
			}
			if (y + rowH > listY && y < listY + listH) {
				boolean rowHover = mx >= x0 && mx < x0 + w && my >= y && my < y + rowH && my >= listY && my < listY + listH;
				if (rowHover) g.fill(x0 + 4, y, x0 + w - 6, y + rowH - 1, 0xFF1A1028);
				g.text(font, font.plainSubstrByWidth(r.name(), w - boxW - 24), x0 + 10, y + 5, 0xFFD8CCE8, false);
				int bx = x0 + w - boxW - 10;
				boolean waiting = r.key() == bindingKey;
				boolean boxHover = mx >= bx && mx < bx + boxW && my >= y && my < y + rowH - 1;
				g.fill(bx, y + 1, bx + boxW, y + rowH - 2, waiting ? Theme.PURPLE_DARK : boxHover ? 0xFF2A1A40 : 0xFF130C1D);
				g.outline(bx, y + 1, boxW, rowH - 3, waiting ? Theme.PURPLE_LIGHT : 0xFF3A2A50);
				String keyText = waiting ? "> press a key <" : r.key().isUnbound() ? "\u2014" : r.key().getTranslatedKeyMessage().getString();
				int keyCol = waiting ? 0xFFFFC14D : r.key().isUnbound() ? 0xFF6B5F7A : conflicts(r.key()) ? 0xFFFFB86B : Theme.TEXT;
				keyText = font.plainSubstrByWidth(keyText, boxW - 6);
				g.text(font, keyText, bx + (boxW - font.width(keyText)) / 2, y + 5, keyCol, false);
				int hy = Math.max(y, listY), hh = Math.min(y + rowH, listY + listH) - hy;
				if (hh > 0) hits.add(new Hit(Kind.KEY, bx, hy, boxW, hh, null, null, null, r.key(), r.name()));
			}
			y += rowH;
		}
		g.disableScissor();
		drawScrollbar(g, x0 + w - 3, listY, listH, total, scroll);
	}

	private void drawCard(GuiGraphicsExtractor g, Module m, int x, int y, int w, boolean hover) {
		boolean on = m.isEnabled();
		boolean locked = m.isLocked();
		boolean open = m == drawer;
		float[] a = anim(m);
		a[0] = approach(a[0], hover ? 1f : 0f, 16f);   // hover glow
		a[1] = approach(a[1], on ? 1f : 0f, 14f);      // toggle knob
		float hv = a[0], tg = a[1];

		int base = Theme.lerp(0xFF130C1D, 0xFF2E0A52, tg);
		int bg = Theme.lerp(base, Theme.lerp(0xFF221536, 0xFF451279, tg), hv);
		g.fill(x + 1, y, x + w - 1, y + CARD_H, bg);           // cut corners = softer look
		g.fill(x, y + 1, x + 1, y + CARD_H - 1, bg);
		g.fill(x + w - 1, y + 1, x + w, y + CARD_H - 1, bg);
		g.fillGradient(x + 1, y, x + w - 1, y + CARD_H / 2, Theme.alpha(0xFFFFFFFF, (int) (10 + 14 * hv)), 0x00FFFFFF);
		int border = open ? Theme.PURPLE_LIGHT : Theme.lerp(Theme.lerp(0xFF2A1D3A, Theme.PURPLE_DARK, hv), Theme.PURPLE, tg);
		g.fill(x + 1, y, x + w - 1, y + 1, border);
		g.fill(x + 1, y + CARD_H - 1, x + w - 1, y + CARD_H, border);
		g.fill(x, y + 1, x + 1, y + CARD_H - 1, border);
		g.fill(x + w - 1, y + 1, x + w, y + CARD_H - 1, border);
		if (tg > 0.02f) g.fill(x + 1, y + 3, x + 3, y + CARD_H - 3, Theme.alpha(Theme.PURPLE_LIGHT, (int) (255 * tg)));

		boolean waiting = m.toggleKey != null && m.toggleKey == bindingKey;
		String label = waiting ? "Press a key..." : m.name;
		int nameCol = waiting ? 0xFFFFC14D : locked ? 0xFF6B5F7A : Theme.lerp(0xFFCFC4DC, Theme.TEXT, Math.max(tg, hv));
		int right = 26;
		String shown = font.plainSubstrByWidth(label, w - 12 - right);
		g.text(font, shown, x + 7 + (int) (hv * 2), y + 8, nameCol, tg > 0.5f);

		int rx = x + w - 6;
		if (locked) {
			drawLock(g, rx - 8, y + 7, 0xFFFFB86B);
		} else if (m.isAction()) {
			String run = "\u25b6";
			g.text(font, run, rx - font.width(run) - (int) (hv * 2), y + 8, Theme.lerp(Theme.PURPLE, Theme.PURPLE_LIGHT, hv), false);
		} else {
			int sw = 18, sh = 8, sx = rx - sw, sy = y + 8;
			int track = Theme.lerp(0xFF2A2233, Theme.PURPLE, tg);
			g.fill(sx + 1, sy, sx + sw - 1, sy + sh, track);
			g.fill(sx, sy + 1, sx + sw, sy + sh - 1, track);
			int kx = sx + (int) ((sw - 8) * tg);
			int knob = Theme.lerp(0xFF6B5F7A, Theme.TEXT, tg);
			g.fill(kx + 1, sy - 1, kx + 7, sy + sh + 1, knob);
			g.fill(kx, sy, kx + 8, sy + sh, knob);
		}
		if (!m.settings.isEmpty() && !locked) {
			g.text(font, "\u2699", rx - 30, y + 8, open ? Theme.PURPLE_LIGHT : Theme.lerp(0xFF4E4360, 0xFFB8A8CC, hv), false);
		}
	}

	/** Small padlock made of rectangles (the font has no lock symbol). */
	private static void drawLock(GuiGraphicsExtractor g, int x, int y, int col) {
		g.fill(x + 2, y, x + 6, y + 1, col);      // shackle top
		g.fill(x + 1, y + 1, x + 2, y + 4, col);  // shackle left
		g.fill(x + 6, y + 1, x + 7, y + 4, col);  // shackle right
		g.fill(x, y + 4, x + 8, y + 10, col);     // body
		g.fill(x + 3, y + 6, x + 5, y + 8, 0xFF130C1D); // keyhole
	}

	private void drawDrawer(GuiGraphicsExtractor g, int x0, int y0, int w, int h, int mx, int my) {
		Module m = drawer;
		g.fill(x0, y0, x0 + w, y0 + h, 0xFF0E0918);
		g.fill(x0, y0, x0 + 1, y0 + h, Theme.PURPLE_DARK);
		g.text(font, font.plainSubstrByWidth(m.name, w - 24), x0 + 8, y0 + 7, Theme.PURPLE_LIGHT, true);
		g.text(font, "✕", x0 + w - 12, y0 + 7, 0xFFB8A8CC, false);
		hits.add(new Hit(Kind.CLOSE, x0 + w - 16, y0 + 3, 14, 14, null, m, null));

		int y = y0 + 20;
		int descH = font.split(Component.literal(m.description), w - 14).size() * font.lineHeight;
		g.textWithWordWrap(font, Component.literal(m.description), x0 + 8, y, w - 14, 0xFF9A8FA8);
		y += descH + 5;
		String key = m.toggleKey == null || m.toggleKey.isUnbound() ? "none" : m.toggleKey.getTranslatedKeyMessage().getString();
		g.text(font, font.plainSubstrByWidth("Key: " + key, w - 14), x0 + 8, y, 0xFF7A6E8A, false);
		y += 12;
		if (m.isLocked()) {
			String lockMsg = m.category == dev.slayer.client.module.Category.GOD
					? "\u00a76\u26a1 God Power: needs operator (or cheats on in singleplayer)."
					: "\u00a76Needs singleplayer or a Reliable Client server.";
			int lh = font.split(Component.literal(lockMsg), w - 14).size() * font.lineHeight;
			g.textWithWordWrap(font, Component.literal(lockMsg), x0 + 8, y, w - 14, 0xFFFFB86B);
			y += lh + 4;
		}
		g.fill(x0 + 6, y, x0 + w - 6, y + 1, 0xFF241238);
		y += 5;
		// settings scroll if they don't fit
		int listTop = y, listBottom = y0 + h - 2;
		int total = m.settings.size() * 18;
		drawerMaxScroll = Math.max(0, total - (listBottom - listTop));
		drawerScroll = Math.max(0, Math.min(drawerScroll, drawerMaxScroll));
		y -= drawerScroll;
		g.enableScissor(x0 + 1, listTop, x0 + w, listBottom);
		for (Setting st : m.settings) {
			int rowH = 16;
			drawSetting(g, st, x0 + 8, y, w - 16, mx, my);
			if (y + rowH > listTop && y < listBottom) {
				Kind k = st instanceof BoolSetting ? Kind.BOOL : st instanceof ModeSetting ? Kind.MODE : Kind.SLIDER;
				int hy = Math.max(y, listTop), hh = Math.min(y + rowH, listBottom) - hy;
				if (hh > 0) hits.add(new Hit(k, x0 + 8, y, w - 16, rowH, m.category, m, st));
			}
			y += rowH + 2;
		}
		g.disableScissor();
		if (drawerMaxScroll > 0) {
			int trackH = listBottom - listTop;
			int barH = Math.max(12, trackH * trackH / total);
			int barY = listTop + (int) ((trackH - barH) * (drawerScroll / (double) drawerMaxScroll));
			g.fill(x0 + w - 3, barY, x0 + w - 1, barY + barH, Theme.PURPLE);
		}
		if (m.settings.isEmpty()) g.text(font, "No settings", x0 + 8, y, Theme.TEXT_DIM, false);
	}

	private java.util.List<String> ddOptions() {
		java.util.List<String> all = dropdown.options();
		if (ddFilter.isEmpty()) return all;
		String q = ddFilter.toLowerCase();
		java.util.List<String> out = new java.util.ArrayList<>();
		for (String o : all) if (o.toLowerCase().contains(q)) out.add(o);
		return out;
	}

	private void drawDropdown(GuiGraphicsExtractor g, int mx, int my) {
		java.util.List<String> opts = ddOptions();
		boolean searchable = dropdown.options().size() > 8;
		int rowH = 12, head = searchable ? 16 : 0;
		int w = Math.max(ddW, 120);
		for (String o : opts) w = Math.max(w, Math.min(240, font.width(o) + 16));
		int listH = Math.min(opts.size(), 14) * rowH;
		int h = head + Math.max(rowH, listH) + 4;
		int x = Math.min(ddX, width - w - 4);
		int y = ddY;
		if (y + h > height - 4) y = Math.max(4, ddY - h - 16); // open upwards if no room below
		ddBox = new int[]{x, y, w, h};
		ddMaxScroll = Math.max(0, opts.size() * rowH - listH);
		ddScroll = Math.max(0, Math.min(ddScroll, ddMaxScroll));
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.PURPLE);
		g.fill(x, y, x + w, y + h, 0xFA0C0814);
		if (searchable) {
			g.fill(x + 2, y + 2, x + w - 2, y + 14, 0xFF07050B);
			boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
			String txt = ddFilter.isEmpty() ? "\u2315 type to search..." : "\u2315 " + ddFilter + (caret ? "_" : "");
			g.text(font, font.plainSubstrByWidth(txt, w - 8), x + 5, y + 4, ddFilter.isEmpty() ? 0xFF6B5F7A : Theme.TEXT, false);
		}
		ddRows.clear();
		int top = y + head + 2;
		g.enableScissor(x, top, x + w, top + listH + 1);
		int ry = top - ddScroll;
		if (opts.isEmpty()) g.text(font, "no matches", x + 6, top + 2, Theme.TEXT_DIM, false);
		for (String o : opts) {
			if (ry + rowH > top && ry < top + listH) {
				boolean sel = o.equals(dropdown.value);
				boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + rowH && my >= top && my < top + listH;
				if (sel) g.fill(x + 1, ry, x + w - 1, ry + rowH, Theme.PURPLE_DARK);
				else if (hover) g.fill(x + 1, ry, x + w - 1, ry + rowH, 0xFF2A1A40);
				if (sel) g.fill(x + 1, ry, x + 3, ry + rowH, Theme.PURPLE_LIGHT);
				g.text(font, font.plainSubstrByWidth(o, w - 12), x + 6, ry + 2, sel ? Theme.TEXT : hover ? 0xFFF0E6FF : 0xFFCFC4DC, false);
				ddRows.add(new Object[]{Math.max(ry, top), Math.min(ry + rowH, top + listH), o});
			}
			ry += rowH;
		}
		g.disableScissor();
		if (ddMaxScroll > 0) {
			int barH = Math.max(10, listH * listH / Math.max(1, opts.size() * rowH));
			int barY = top + (int) ((listH - barH) * (ddScroll / (double) ddMaxScroll));
			g.fill(x + w - 3, barY, x + w - 1, barY + barH, Theme.PURPLE);
		}
	}

	private void closeDropdown() {
		dropdown = null;
		ddFilter = "";
		ddScroll = 0;
	}

	private void drawSetting(GuiGraphicsExtractor g, Setting s, int x, int y, int w, int mx, int my) {
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
		if (s instanceof BoolSetting b) {
			g.outline(x, y + 3, 9, 9, b.value ? Theme.PURPLE_LIGHT : Theme.TEXT_DIM);
			if (b.value) g.fill(x + 2, y + 5, x + 7, y + 10, Theme.PURPLE);
			g.text(font, font.plainSubstrByWidth(s.name, w - 14), x + 13, y + 4, hover ? Theme.TEXT : 0xFFCFC4DC, false);
		} else if (s instanceof ModeSetting md) {
			String label = s.name + ": ";
			String val = font.plainSubstrByWidth(md.display(), Math.max(10, w - font.width(label) - 10));
			g.fill(x, y, x + w, y + 15, hover ? 0xFF1E1230 : 0xFF130C1D);
			g.text(font, label, x + 3, y + 4, 0xFFCFC4DC, false);
			g.text(font, val, x + 3 + font.width(label), y + 4, Theme.PURPLE_LIGHT, false);
			g.text(font, dropdown == md ? "\u25b4" : "\u25be", x + w - 8, y + 4, dropdown == md ? Theme.PURPLE_LIGHT : Theme.TEXT_DIM, false);
		} else if (s instanceof SliderSetting sl) {
			String label = s.name + ": ";
			g.text(font, label, x, y, 0xFFCFC4DC, false);
			g.text(font, sl.display(), x + font.width(label), y, Theme.PURPLE_LIGHT, false);
			int by = y + 11;
			g.fill(x, by, x + w, by + 3, 0xFF2A2233);
			int fillW = (int) (w * sl.fraction());
			g.fillGradient(x, by, x + fillW, by + 3, Theme.PURPLE_LIGHT, Theme.PURPLE);
			g.fill(x + fillW - 1, by - 1, x + fillW + 2, by + 4, Theme.TEXT);
		}
	}

	private void drawFooter(GuiGraphicsExtractor g, int x0, int y0) {
		g.fill(x0, y0, x0 + ww, y0 + FOOTER_H, 0xFF07050B);
		g.fill(x0, y0, x0 + ww, y0 + 1, Theme.PURPLE_DARK);
		String text;
		int col = Theme.TEXT_DIM;
		if (bindingKey != null) {
			text = "Press a key for " + bindingName + "  •  Esc = no key";
			col = 0xFFFFC14D;
		} else if (hovered != null) {
			String bind = hovered.toggleKey != null && !hovered.toggleKey.isUnbound() ? " [" + hovered.toggleKey.getTranslatedKeyMessage().getString() + "]" : "";
			text = hovered.name + bind + " » " + hovered.description;
			col = hovered.isLocked() ? 0xFFFFB86B : Theme.TEXT;
		} else {
			text = tab == Tab.KEYBINDS
					? "Click a box, press a key  •  Right-click: default  •  Orange: key used twice"
					: "Left-click: toggle  •  Right-click: settings  •  Middle-click: bind key  •  Scroll: more";
		}
		g.text(font, font.plainSubstrByWidth(text, ww - 12), x0 + 6, y0 + 5, col, false);
	}

	// =====================================================================
	// Input
	// =====================================================================

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		int button = event.button();
		boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
		boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
		boolean middle = button == InputConstants.MOUSE_BUTTON_MIDDLE;
		bindingKey = null;

		if (dropdown != null) {
			if (left && ddBox != null && mx >= ddBox[0] && mx < ddBox[0] + ddBox[2] && my >= ddBox[1] && my < ddBox[1] + ddBox[3]) {
				for (Object[] r : ddRows) {
					if (my >= (int) r[0] && my < (int) r[1]) {
						dropdown.value = (String) r[2];
						dev.slayer.client.Config.save();
						closeDropdown();
						return true;
					}
				}
				return true; // clicked the search box / empty space
			}
			closeDropdown();
			return true;
		}

		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (!h.contains(mx, my)) continue;
			switch (h.kind()) {
				case TAB_MODULES, TAB_KEYS -> {
					Tab next = h.kind() == Kind.TAB_MODULES ? Tab.MODULES : Tab.KEYBINDS;
					if (next != tab) {
						tab = next;
						scrollTarget = 0;
						scrollSmooth = 0;
						drawer = null;
						categoryChangedAt = System.currentTimeMillis();
					}
				}
				case WAYPOINTS -> {
					if (minecraft != null && minecraft.player != null) minecraft.gui.setScreen(new WaypointScreen(this));
					else SlayerClient.chat("Join a world first.");
				}
				case UPDATES -> {
					if (minecraft != null) minecraft.gui.setScreen(new UpdateLogScreen(this));
				}
				case EDIT_HUD -> {
					if (minecraft != null) minecraft.gui.setScreen(new HudEditorScreen(this));
				}
				case CATEGORY -> {
					selected = h.cat();
					search = "";
					if (tab != Tab.MODULES) {
						tab = Tab.MODULES;
						drawer = null;
					}
					// measured on the next frame if needed; use last known offsets
					Integer off = sectionY.get(h.cat());
					scrollTarget = off == null ? 0 : off;
				}
				case KEY -> {
					if (left) {
						bindingKey = h.key();
						bindingName = h.label();
					} else if (right) {
						h.key().setKey(h.key().getDefaultKey());
						KeyMapping.resetMapping();
						if (minecraft != null) minecraft.options.save();
						SlayerClient.chat(h.label() + " reset to \u00a7d" + h.key().getTranslatedKeyMessage().getString());
					}
				}
				case MODULE -> {
					Module m = h.mod();
					if (left) m.toggle();
					else if (right) {
						drawer = drawer == m ? null : m;
						drawerScroll = 0;
					}
					else if (middle && m.toggleKey != null) {
						bindingKey = m.toggleKey;
						bindingName = m.name;
					}
				}
				case CLOSE -> drawer = null;
				case BOOL -> {
					if (left) ((BoolSetting) h.set()).toggle();
				}
				case MODE -> {
					if (left) {
						dropdown = (ModeSetting) h.set();
						ddFilter = "";
						ddX = h.x();
						ddY = h.y() + h.h() + 1;
						ddW = h.w();
						// start scrolled to the current choice
						int idx = dropdown.options().indexOf(dropdown.value);
						ddScroll = Math.max(0, idx * 12 - 60);
					} else if (right) ((ModeSetting) h.set()).cycle(-1);
				}
				case SLIDER -> {
					if (left) {
						sliderDrag = h;
						((SliderSetting) h.set()).setFraction((mx - h.x()) / (double) h.w());
					}
				}
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (sliderDrag != null) {
			sliderDrag = null;
			Config.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (dropdown != null) {
			ddScroll = Math.max(0, Math.min(ddMaxScroll, ddScroll - (int) (scrollY * 24)));
			return true;
		}
		if (drawerX >= 0 && mouseX >= drawerX) {
			drawerScroll = Math.max(0, Math.min(drawerMaxScroll, drawerScroll - (int) (scrollY * 14)));
			return true;
		}
		if (mouseX >= wx + SIDEBAR_W && mouseX < wx + ww) {
			scrollTarget = Math.max(0, Math.min(contentMaxScroll, scrollTarget - (float) scrollY * 24));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (swallowChar) {
			swallowChar = false;
			return true;
		}
		if (dropdown != null && event.isAllowedChatCharacter()) {
			if (ddFilter.length() < 24) ddFilter += event.codepointAsString();
			ddScroll = 0;
			return true;
		}
		if (bindingKey == null && event.isAllowedChatCharacter()) {
			if (search.length() < 32) search += event.codepointAsString();
			scrollTarget = 0;
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		swallowChar = false;
		if (dropdown != null) {
			int k = event.key();
			if (k == InputConstants.KEY_ESCAPE) {
				closeDropdown();
				return true;
			}
			if (k == InputConstants.KEY_BACKSPACE) {
				if (!ddFilter.isEmpty()) ddFilter = ddFilter.substring(0, ddFilter.length() - 1);
				return true;
			}
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
				var opts = ddOptions();
				if (!opts.isEmpty()) {
					dropdown.value = opts.get(0);
					dev.slayer.client.Config.save();
				}
				closeDropdown();
				return true;
			}
			return true;
		}
		if (bindingKey != null) {
			if (event.key() == InputConstants.KEY_ESCAPE) {
				bindingKey.setKey(InputConstants.UNKNOWN);
				SlayerClient.chat(bindingName + ": no key");
			} else {
				bindingKey.setKey(InputConstants.getKey(event));
				SlayerClient.chat(bindingName + " \u2192 \u00a7d" + bindingKey.getTranslatedKeyMessage().getString());
			}
			KeyMapping.resetMapping();
			if (minecraft != null) minecraft.options.save();
			bindingKey = null;
			swallowChar = true;
			return true;
		}
		if (!search.isEmpty()) {
			if (event.key() == InputConstants.KEY_BACKSPACE) {
				search = search.substring(0, search.length() - 1);
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE) {
				search = "";
				return true;
			}
		}
		if (drawer != null && event.key() == InputConstants.KEY_ESCAPE) {
			drawer = null;
			return true;
		}
		return super.keyPressed(event);
	}
}
