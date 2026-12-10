package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.module.OpCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.gamerules.GameRule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every Minecraft game rule in one menu (operators): switches for on/off rules, a number box for number rules.
 * Current values are read with /gamerule (answers caught from chat and hidden), or straight from your world in singleplayer.
 * Right-click a rule to put it back to its default.
 */
public class GameRulesScreen extends Screen {
	private record Rule(GameRule<?> rule, String id, String name, String desc, String category, boolean bool) {
	}

	private final Screen parent;
	private final List<Rule> rules = new ArrayList<>();
	private static final Map<String, String> VALUES = new HashMap<>();
	private static GameRulesScreen open;
	private final List<Object[]> hits = new ArrayList<>();
	private String search = "";
	private String editing; // rule id whose number box is being typed in
	private String input = "";
	private int scroll, maxScroll;

	public GameRulesScreen(Screen parent) {
		super(Component.literal("Game Rules"));
		this.parent = parent;
		for (GameRule<?> r : BuiltInRegistries.GAME_RULE) {
			var key = r.getIdentifier();
			String id = key.getNamespace().equals("minecraft") ? key.getPath() : key.toString();
			String name = Component.translatable(r.getDescriptionId()).getString();
			String dk = r.getDescriptionId() + ".description";
			String desc = Component.translatable(dk).getString();
			if (desc.equals(dk)) desc = "";
			String cat = r.category().label().getString();
			rules.add(new Rule(r, id, name, desc, cat, r.valueClass() == Boolean.class));
		}
		rules.sort((a, b) -> a.category.equals(b.category) ? a.name.compareToIgnoreCase(b.name) : a.category.compareToIgnoreCase(b.category));
	}

	@Override
	protected void init() {
		open = this;
		refresh();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		open = null;
		if (minecraft != null) minecraft.gui.setScreen(parent);
	}

	/** Reads every rule's current value. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private void refresh() {
		var sp = minecraft.getSingleplayerServer();
		if (sp != null) {
			// singleplayer: read them straight from your world
			sp.execute(() -> {
				var gr = sp.overworld().getGameRules();
				for (Rule r : rules) VALUES.put(r.id, String.valueOf(gr.get((GameRule) r.rule)));
			});
			return;
		}
		for (Rule r : rules) OpCommands.send("gamerule " + r.id);
	}

	private void set(Rule r, String value) {
		OpCommands.send("gamerule " + r.id + " " + value);
		VALUES.put(r.id, value);
	}

	// =====================================================================
	// Catching "/gamerule" answers from chat (SlayerClient calls this for every chat message)
	// =====================================================================

	public static boolean capture(String text) {
		if (open == null || !text.startsWith("Gamerule ")) return false;
		int is = text.indexOf(" is currently set to: "), now = text.indexOf(" is now set to: ");
		int at = is > 0 ? is : now;
		if (at < 0) return false;
		String id = text.substring("Gamerule ".length(), at).replace("minecraft:", "").trim();
		String value = text.substring(at + (is > 0 ? " is currently set to: ".length() : " is now set to: ".length())).trim();
		VALUES.put(id, value);
		return true;
	}

	// =====================================================================
	// Drawing
	// =====================================================================

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		hits.clear();
		g.fill(0, 0, width, height, 0x90000000);
		int ww = Math.min(440, width - 20), wh = height - 30, x0 = (width - ww) / 2, y0 = 15;
		g.fill(x0 - 1, y0 - 1, x0 + ww + 1, y0 + wh + 1, Theme.pulse(1.6f));
		g.fill(x0, y0, x0 + ww, y0 + wh, 0xF2090610);
		g.fillGradient(x0, y0, x0 + ww, y0 + 22, 0xFF2A0A4A, 0xFF12061F);
		g.text(font, "⚡ GAME RULES", x0 + 8, y0 + 7, Theme.PURPLE_LIGHT, true);
		String s = search.isEmpty() ? "§7type to search..." : "§f" + search + "_";
		g.text(font, s, x0 + ww - 8 - font.width(s), y0 + 7, 0xFFFFFFFF, false);

		List<Rule> shown = new ArrayList<>();
		String q = search.toLowerCase(Locale.ROOT);
		for (Rule r : rules)
			if (q.isEmpty() || r.name.toLowerCase(Locale.ROOT).contains(q) || r.id.contains(q) || r.desc.toLowerCase(Locale.ROOT).contains(q)) shown.add(r);

		int listY = y0 + 26, listH = wh - 50, rowH = 26;
		g.enableScissor(x0, listY, x0 + ww, listY + listH);
		int y = listY - scroll, total = 0;
		String lastCat = null;
		String tip = null;
		for (Rule r : shown) {
			if (!r.category.equals(lastCat)) {
				lastCat = r.category;
				g.text(font, "§l" + r.category, x0 + 8, y + 4, Theme.PURPLE_LIGHT, false);
				y += 16;
				total += 16;
			}
			boolean hover = mx >= x0 + 6 && mx < x0 + ww - 6 && my >= y && my < y + rowH - 2 && my >= listY && my < listY + listH;
			g.fill(x0 + 6, y, x0 + ww - 6, y + rowH - 2, hover ? 0xFF1A1028 : 0xFF110B19);
			g.text(font, r.name, x0 + 12, y + 3, Theme.TEXT, false);
			g.text(font, "§8" + r.id, x0 + 12, y + 13, 0xFF6E6380, false);
			if (hover && !r.desc.isEmpty()) tip = r.desc;
			String val = VALUES.get(r.id);
			String def = String.valueOf(r.rule.defaultValue());
			int right = x0 + ww - 12;
			if (r.bool) {
				// on / off switch
				boolean on = "true".equals(val);
				int sw = 34, sx = right - sw, sy = y + 6;
				g.fill(sx, sy, sx + sw, sy + 12, val == null ? 0xFF2A2235 : on ? 0xFF2F9E55 : 0xFF5A2030);
				int knob = on ? sx + sw - 12 : sx;
				g.fill(knob, sy, knob + 12, sy + 12, 0xFFEDE6F5);
				g.text(font, val == null ? "..." : on ? "ON" : "OFF", sx - 4 - font.width(on ? "ON" : "OFF"), sy + 2, on ? 0xFF7CFF9A : 0xFFFF7B8B, false);
				hit(sx, sy, sw, 12, listY, listH, right2 -> {
					if (right2) set(r, def);
					else set(r, on ? "false" : "true");
				});
			} else {
				// number: [-] [ value ] [+], click the value to type a number, Enter to apply
				int bw = 14, boxW = 54;
				int px = right - bw, bx = px - 2 - boxW, mxx = bx - 2 - bw, by = y + 5;
				boolean typing = r.id.equals(editing);
				smallBtn(g, mxx, by, bw, "-", mx, my);
				hit(mxx, by, bw, 14, listY, listH, rc -> set(r, String.valueOf(num(val, def) - 1)));
				g.fill(bx, by, bx + boxW, by + 14, typing ? 0xFF2A1A40 : 0xFF0C0814);
				g.outline(bx, by, boxW, 14, typing ? Theme.PURPLE_LIGHT : 0xFF3A2A50);
				String shownVal = typing ? input + ((System.currentTimeMillis() / 400) % 2 == 0 ? "_" : "") : val == null ? "..." : val;
				g.text(font, shownVal, bx + (boxW - font.width(shownVal)) / 2, by + 3, typing ? 0xFFFFFFFF : Theme.TEXT, false);
				hit(bx, by, boxW, 14, listY, listH, rc -> {
					if (rc) {
						set(r, def);
						return;
					}
					editing = r.id;
					input = val == null ? "" : val;
				});
				smallBtn(g, px, by, bw, "+", mx, my);
				hit(px, by, bw, 14, listY, listH, rc -> set(r, String.valueOf(num(val, def) + 1)));
			}
			y += rowH;
			total += rowH;
		}
		g.disableScissor();
		maxScroll = Math.max(0, total - listH);
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		int fy = y0 + wh - 20;
		g.fill(x0, fy - 2, x0 + ww, fy - 1, 0xFF241238);
		String help = editing != null ? "§dType a number, Enter = apply, Esc = cancel"
				: "§7Click to change • right-click = back to default • " + shown.size() + " rules";
		g.text(font, help, x0 + 8, fy + 4, 0xFFFFFFFF, false);
		int rw = font.width("Refresh") + 12;
		int doneW = font.width("Done") + 16;
		btn(g, x0 + ww - 8 - doneW, fy, doneW, "Done", mx, my, this::onClose);
		btn(g, x0 + ww - 12 - doneW - rw, fy, rw, "Refresh", mx, my, this::refresh);
		if (tip != null) g.setTooltipForNextFrame(Component.literal(tip), mx, my);
	}

	private static int num(String val, String def) {
		try {
			return Integer.parseInt(val != null ? val : def);
		} catch (Exception e) {
			return 0;
		}
	}

	private void smallBtn(GuiGraphicsExtractor g, int x, int y, int w, String t, int mx, int my) {
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14;
		g.fill(x, y, x + w, y + 14, hover ? Theme.PURPLE_DARK : 0xFF1A1226);
		g.outline(x, y, w, 14, 0xFF3A2A50);
		g.text(font, t, x + (w - font.width(t)) / 2, y + 3, Theme.TEXT, false);
	}

	private void btn(GuiGraphicsExtractor g, int x, int y, int w, String text, int mx, int my, Runnable run) {
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
		g.fill(x, y, x + w, y + 16, hover ? Theme.PURPLE_DARK : 0xFF1A1226);
		g.outline(x, y, w, 16, hover ? Theme.PURPLE_LIGHT : 0xFF3A2A50);
		g.text(font, text, x + (w - font.width(text)) / 2, y + 4, Theme.TEXT, false);
		hits.add(new Object[]{x, y, w, 16, (java.util.function.Consumer<Boolean>) rc -> run.run()});
	}

	private void hit(int x, int y, int w, int h, int clipY, int clipH, java.util.function.Consumer<Boolean> run) {
		int top = Math.max(y, clipY), bottom = Math.min(y + h, clipY + clipH);
		if (bottom > top) hits.add(new Object[]{x, top, w, bottom - top, run});
	}

	// =====================================================================
	// Input
	// =====================================================================

	@Override
	@SuppressWarnings("unchecked")
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT, right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (left || right) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Object[] h = hits.get(i);
				int x = (int) h[0], y = (int) h[1], w = (int) h[2], hh = (int) h[3];
				if (event.x() >= x && event.x() < x + w && event.y() >= y && event.y() < y + hh) {
					String before = editing;
					((java.util.function.Consumer<Boolean>) h[4]).accept(right);
					if (before != null && before.equals(editing)) applyInput();
					return true;
				}
			}
			applyInput();
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void applyInput() {
		if (editing == null) return;
		for (Rule r : rules) {
			if (!r.id.equals(editing)) continue;
			try {
				set(r, String.valueOf(Integer.parseInt(input.trim())));
			} catch (NumberFormatException e) {
				SlayerClient.chat("§eThat's not a whole number.");
			}
		}
		editing = null;
		input = "";
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		String c = event.codepointAsString();
		if (editing != null) {
			if ((c.matches("[0-9]") || (c.equals("-") && input.isEmpty())) && input.length() < 10) input += c;
			return true;
		}
		if (event.isAllowedChatCharacter() && search.length() < 30) {
			search += c;
			scroll = 0;
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (editing != null) {
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) applyInput();
			else if (k == InputConstants.KEY_ESCAPE) {
				editing = null;
				input = "";
			} else if (k == InputConstants.KEY_BACKSPACE && !input.isEmpty()) input = input.substring(0, input.length() - 1);
			return true;
		}
		if (k == InputConstants.KEY_BACKSPACE && !search.isEmpty()) {
			search = search.substring(0, search.length() - 1);
			return true;
		}
		if (k == InputConstants.KEY_ESCAPE) {
			if (!search.isEmpty()) search = "";
			else onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (sy * 26)));
		return true;
	}
}
