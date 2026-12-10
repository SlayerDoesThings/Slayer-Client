package dev.slayer.client.hud;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.gui.Theme;
import dev.slayer.client.module.Category;
import dev.slayer.client.module.Module;
import dev.slayer.client.module.Modules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws every Reliable Client HUD element.
 * Each element draws itself at (0,0) and returns its size; HudLayout decides where it goes
 * and how big it is. The HUD editor uses the same code with preview content.
 */
public final class SlayerHud {
	/** One movable HUD element. */
	public record Element(String id, String name, Module module) {
	}

	public static final List<Element> ELEMENTS = List.of(
			new Element("watermark", "Watermark", Modules.WATERMARK),
			new Element("info", "Info HUD", Modules.INFO_HUD),
			new Element("modules", "Module List", Modules.MODULE_LIST),
			new Element("potions", "Potion Timers", Modules.POTION_TIMERS),
			new Element("keystrokes", "Keystrokes", Modules.KEYSTROKES),
			new Element("compass", "Compass", Modules.COMPASS),
			new Element("clock", "Clock", Modules.CLOCK),
			new Element("armor", "Armor Status", Modules.ARMOR_STATUS),
			new Element("inventory", "Inventory Viewer", Modules.INVENTORY_VIEWER),
			new Element("packs", "Pack Display", Modules.PACK_DISPLAY),
			new Element("target", "Target HUD", Modules.TARGET_HUD),
			new Element("durability", "Durability Alert", Modules.DURABILITY_ALERT),
			new Element("minimap", "Minimap", Modules.MINIMAP));

	private static final Deque<Long> LEFT_CLICKS = new ArrayDeque<>();
	private static final Deque<Long> RIGHT_CLICKS = new ArrayDeque<>();
	private static boolean leftWasDown, rightWasDown;
	private static long lastFrame = System.currentTimeMillis();
	private static float dt = 0.016f;

	private SlayerHud() {
	}

	static float approach(float v, float target, float speed) {
		return v + (target - v) * (1f - (float) Math.exp(-speed * dt));
	}

	// =====================================================================
	// Entry point (every frame)
	// =====================================================================

	public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.hud.isHidden()) return;
		// the HUD editor draws its own copy of every element
		if (mc.gui.screen() instanceof dev.slayer.client.gui.HudEditorScreen) return;
		long nowMs = System.currentTimeMillis();
		dt = Math.min(0.1f, (nowMs - lastFrame) / 1000f);
		lastFrame = nowMs;
		trackClicks(mc);
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();

		for (Element e : ELEMENTS) {
			if (visible(e)) drawPlaced(g, mc, e, false, w, h);
		}
		if (Modules.WAYPOINTS.isEnabled()) dev.slayer.client.tools.Waypoints.drawNav(g, mc.font, mc, w);
		if (Modules.LOW_HEALTH.isEnabled()) lowHealth(g, mc.font, mc, w, h);
		if (Modules.CROSSHAIR.isEnabled() && mc.options.getCameraType().isFirstPerson()) crosshair(g, w, h);
		Toasts.draw(g, w, h);
	}

	/** Should the element show in game? */
	public static boolean visible(Element e) {
		if (e.id().equals("info")) return Modules.INFO_HUD.isEnabled() || anyExtra();
		return e.module().isEnabled();
	}

	private static boolean anyExtra() {
		return Modules.SPEEDOMETER.isEnabled() || Modules.BIOME.isEnabled() || Modules.LIGHT_LEVEL.isEnabled()
				|| Modules.MOB_COUNTER.isEnabled() || Modules.ITEM_COUNTER.isEnabled() || Modules.SPRINT_INDICATOR.isEnabled();
	}

	/** Draws an element where the layout says. Returns its screen box {x, y, w, h}. */
	public static int[] drawPlaced(GuiGraphicsExtractor g, Minecraft mc, Element e, boolean preview, int w, int h) {
		HudLayout.Entry L = HudLayout.get(e.id());
		int x = L.x(w), y = L.y(h);
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(L.scale, L.scale);
		int[] size = draw(g, mc.font, mc, e.id(), preview, L.background);
		g.pose().popMatrix();
		L.lastW = size[0];
		L.lastH = size[1];
		return new int[]{x, y, Math.round(size[0] * L.scale), Math.round(size[1] * L.scale)};
	}

	private static int[] draw(GuiGraphicsExtractor g, Font f, Minecraft mc, String id, boolean preview, boolean bg) {
		return switch (id) {
			case "watermark" -> watermark(g, f, bg);
			case "info" -> info(g, f, mc, bg);
			case "modules" -> moduleList(g, f, preview, bg);
			case "potions" -> potions(g, f, mc, preview, bg);
			case "keystrokes" -> keystrokes(g, f, mc, bg);
			case "compass" -> compass(g, f, mc, bg);
			case "clock" -> clock(g, f, mc, bg);
			case "armor" -> armor(g, f, mc, preview, bg);
			case "inventory" -> inventory(g, mc, bg);
			case "packs" -> packs(g, f, mc, preview, bg);
			case "target" -> target(g, f, mc, preview, bg);
			case "durability" -> durability(g, f, mc, preview);
			case "minimap" -> Minimap.draw(g, f, mc, bg);
			default -> new int[]{0, 0};
		};
	}

	// =====================================================================
	// Elements (all draw at 0,0)
	// =====================================================================

	private static int[] watermark(GuiGraphicsExtractor g, Font font, boolean bg) {
		String a = "Reliable", b = " Client", v = " v" + SlayerClient.VERSION;
		int bw = font.width(a + b + v) + 12, bh = 16;
		if (bg) g.fill(0, 0, bw, bh, Theme.alpha(Theme.BLACK, 0xD0));
		g.fill(0, 0, 2, bh, Theme.pulse(2f));
		g.fillGradient(0, bh - 1, bw, bh, Theme.PURPLE, Theme.PURPLE_DARK);
		int tx = 7;
		g.text(font, a, tx, 4, Theme.PURPLE_LIGHT, true);
		tx += font.width(a);
		g.text(font, b, tx, 4, Theme.TEXT, true);
		tx += font.width(b);
		g.text(font, v, tx, 4, Theme.TEXT_DIM, true);
		return new int[]{bw, bh};
	}

	private static Vec3 lastPos;
	private static double speed;

	private static int[] info(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean bg) {
		List<String[]> lines = new ArrayList<>();
		var p = mc.player;
		if (Modules.INFO_HUD.isEnabled() && p != null) {
			var s = Modules.INFO_HUD;
			if (s.fps.value) lines.add(new String[]{"FPS", Integer.toString(mc.getFps())});
			if (s.coords.value) lines.add(new String[]{"XYZ", p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ()});
			if (s.nether.value) {
				boolean inNether = mc.level != null && mc.level.dimension().toString().contains("the_nether");
				double k = inNether ? 8 : 0.125;
				lines.add(new String[]{inNether ? "Overworld" : "Nether", (int) Math.floor(p.getX() * k) + " " + (int) Math.floor(p.getZ() * k)});
			}
			if (s.direction.value) lines.add(new String[]{"Facing", facing(p.getYRot())});
			if (s.ping.value) {
				PlayerInfo pi = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(p.getUUID()) : null;
				lines.add(new String[]{"Ping", (pi != null ? pi.getLatency() : 0) + "ms"});
			}
			if (s.cps.value) lines.add(new String[]{"CPS", LEFT_CLICKS.size() + " | " + RIGHT_CLICKS.size()});
		}
		if (p != null) extraLines(mc, lines);
		if (lines.isEmpty()) lines.add(new String[]{"Info", "(turn on Info HUD)"});
		int maxW = 0;
		for (String[] l : lines) maxW = Math.max(maxW, font.width(l[0] + ": " + l[1]));
		int lh = font.lineHeight + 2, bw = maxW + 10, bh = lines.size() * lh + 4;
		if (bg) g.fill(0, 0, bw, bh, Theme.alpha(Theme.BLACK, 0x90));
		g.fill(0, 0, 1, bh, Theme.PURPLE_DARK);
		int ty = 3;
		for (String[] l : lines) {
			g.text(font, l[0] + ": ", 5, ty, Theme.PURPLE_LIGHT, true);
			g.text(font, l[1], 5 + font.width(l[0] + ": "), ty, Theme.TEXT, true);
			ty += lh;
		}
		return new int[]{bw, bh};
	}

	private static void extraLines(Minecraft mc, List<String[]> lines) {
		var p = mc.player;
		if (Modules.SPEEDOMETER.isEnabled()) {
			Vec3 now = p.position();
			if (lastPos != null && p.tickCount % 2 == 0) {
				double dx = now.x - lastPos.x, dy = now.y - lastPos.y, dz = now.z - lastPos.z;
				speed = speed * 0.6 + Math.sqrt(dx * dx + dy * dy + dz * dz) * 10 * 0.4;
			}
			if (p.tickCount % 2 == 0) lastPos = now;
			lines.add(new String[]{"Speed", String.format("%.1f b/s", speed)});
		}
		if (Modules.BIOME.isEnabled() && mc.level != null) {
			String biome = mc.level.getBiome(p.blockPosition()).unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
			lines.add(new String[]{"Biome", pretty(biome)});
		}
		if (Modules.LIGHT_LEVEL.isEnabled() && mc.level != null) {
			int block = mc.level.getLightEngine().getLayerListener(LightLayer.BLOCK).getLightValue(p.blockPosition());
			int sky = mc.level.getLightEngine().getLayerListener(LightLayer.SKY).getLightValue(p.blockPosition());
			lines.add(new String[]{"Light", (block == 0 ? "§c" : "§a") + block + "§7 (sky " + sky + ")"});
		}
		if (Modules.MOB_COUNTER.isEnabled() && mc.level != null) {
			int mobs = 0;
			for (var e : mc.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.Mob && e.distanceTo(p) <= 32) mobs++;
			lines.add(new String[]{"Mobs", Integer.toString(mobs)});
		}
		if (Modules.ITEM_COUNTER.isEnabled()) {
			ItemStack held = p.getMainHandItem();
			if (!held.isEmpty()) {
				int total = 0;
				var inv = p.getInventory();
				for (int i = 0; i < inv.getContainerSize(); i++) {
					ItemStack st = inv.getItem(i);
					if (ItemStack.isSameItemSameComponents(st, held)) total += st.getCount();
				}
				lines.add(new String[]{"Held", total + "x " + held.getHoverName().getString()});
			}
		}
		if (Modules.SPRINT_INDICATOR.isEnabled()) {
			List<String> on = new ArrayList<>();
			if (Modules.AUTO_SPRINT.isEnabled() || p.isSprinting()) on.add("Sprint");
			if (Modules.TOGGLE_SNEAK.isEnabled()) on.add("Sneak");
			if (Modules.AUTO_WALK.isEnabled()) on.add("Walk");
			lines.add(new String[]{"Toggled", on.isEmpty() ? "§7none" : String.join(", ", on)});
		}
	}

	private static String facing(float yaw) {
		yaw = ((yaw % 360) + 360) % 360;
		String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
		return dirs[(int) Math.round(yaw / 45.0) & 7] + String.format(" (%.0f°)", yaw);
	}

	private static String pretty(String id) {
		StringBuilder b = new StringBuilder();
		for (String part : id.split("_")) {
			if (!part.isEmpty()) b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
		}
		return b.toString().trim();
	}

	/** Slide amount per module (0 hidden .. 1 shown) for the animated module list. */
	private static final Map<Module, Float> SLIDE = new HashMap<>();

	private static int[] moduleList(GuiGraphicsExtractor g, Font font, boolean preview, boolean bg) {
		List<Module> shown = new ArrayList<>();
		for (Module m : Modules.ALL) {
			if (m.category == Category.HUD || m.isAction()) continue;
			float next = approach(SLIDE.getOrDefault(m, 0f), m.isEnabled() ? 1f : 0f, 12f);
			if (next < 0.01f && !m.isEnabled()) {
				SLIDE.remove(m);
				continue;
			}
			SLIDE.put(m, next);
			shown.add(m);
		}
		shown.sort((a, b) -> font.width(b.name) - font.width(a.name));
		List<String> names = new ArrayList<>();
		for (Module m : shown) names.add(m.name);
		if (names.isEmpty() && preview) names = List.of("Fullbright", "Auto Sprint", "Zoom");
		int lh = font.lineHeight + 3;
		int maxW = 0;
		for (String n : names) maxW = Math.max(maxW, font.width(n) + 8);
		float y = 0;
		for (int i = 0; i < names.size(); i++) {
			float t = i < shown.size() ? SLIDE.get(shown.get(i)) : 1f;
			float e = 1 - (1 - t) * (1 - t) * (1 - t);
			String n = names.get(i);
			int tw = font.width(n);
			int x = maxW - (int) ((tw + 8) * e);
			int col = Theme.alpha(Theme.wave(i), (int) (255 * e));
			int yy = Math.round(y);
			if (bg) g.fill(x - 3, yy, maxW - 2, yy + lh, Theme.alpha(Theme.BLACK, (int) (0xA0 * e)));
			g.fill(maxW - 2, yy, maxW, yy + lh, col);
			if (e > 0.05f) g.text(font, n, x, yy + 2, col, true);
			y += lh * e;
		}
		return new int[]{Math.max(maxW, 20), Math.max(Math.round(y), lh)};
	}

	private static int[] potions(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean preview, boolean bg) {
		List<String[]> rows = new ArrayList<>();
		List<Integer> colors = new ArrayList<>();
		if (mc.player != null) {
			var effects = new ArrayList<>(mc.player.getActiveEffects());
			effects.sort((a, b) -> Integer.compare(a.getDuration(), b.getDuration()));
			for (MobEffectInstance e : effects) {
				String name = e.getEffect().value().getDisplayName().getString();
				if (e.getAmplifier() > 0) name += " " + (e.getAmplifier() + 1);
				boolean ending = !e.isInfiniteDuration() && e.getDuration() < 200 && (System.currentTimeMillis() / 250) % 2 == 0;
				rows.add(new String[]{name, e.isInfiniteDuration() ? "∞" : formatTicks(e.getDuration()), ending ? "1" : "0"});
				colors.add(0xFF000000 | e.getEffect().value().getColor());
			}
		}
		if (rows.isEmpty() && preview) {
			rows.add(new String[]{"Speed 2", "1:30", "0"});
			colors.add(0xFF33EBFF);
		}
		int lh = font.lineHeight + 3, maxW = 0;
		for (String[] r : rows) maxW = Math.max(maxW, font.width(r[0] + "  " + r[1]) + 8);
		int y = 0;
		for (int i = 0; i < rows.size(); i++) {
			String[] r = rows.get(i);
			int x = maxW - font.width(r[0] + "  " + r[1]) - 6;
			if (bg) g.fill(x - 3, y, maxW - 2, y + lh, Theme.alpha(Theme.BLACK, 0xA0));
			g.fill(maxW - 2, y, maxW, y + lh, colors.get(i));
			g.text(font, r[0], x, y + 2, Theme.TEXT, true);
			g.text(font, r[1], x + font.width(r[0] + "  "), y + 2, r[2].equals("1") ? 0xFFFF5A5A : Theme.PURPLE_LIGHT, true);
			y += lh;
		}
		return new int[]{Math.max(maxW, 20), Math.max(y, lh)};
	}

	private static String formatTicks(int ticks) {
		int sec = ticks / 20;
		return String.format("%d:%02d", sec / 60, sec % 60);
	}

	private static int[] keystrokes(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean bg) {
		var o = mc.options;
		int s = 20, gap = 2;
		key(g, font, "W", o.keyUp, s + gap, 0, s, s, bg);
		key(g, font, "A", o.keyLeft, 0, s + gap, s, s, bg);
		key(g, font, "S", o.keyDown, s + gap, s + gap, s, s, bg);
		key(g, font, "D", o.keyRight, (s + gap) * 2, s + gap, s, s, bg);
		int row = (s + gap) * 2, full = s * 3 + gap * 2;
		if (Modules.KEYSTROKES.mouse.value) {
			int half = (full - gap) / 2;
			key(g, font, "LMB " + LEFT_CLICKS.size(), o.keyAttack, 0, row, half, s, bg);
			key(g, font, "RMB " + RIGHT_CLICKS.size(), o.keyUse, half + gap, row, half, s, bg);
			row += s + gap;
		}
		if (Modules.KEYSTROKES.space.value) {
			key(g, font, "——", o.keyJump, 0, row, full, 12, bg);
			row += 12;
		}
		return new int[]{full, row};
	}

	private static void key(GuiGraphicsExtractor g, Font font, String label, KeyMapping k, int x, int y, int w, int h, boolean bg) {
		boolean down = k.isDown();
		if (down || bg) g.fill(x, y, x + w, y + h, down ? Theme.alpha(Theme.PURPLE, 0xD0) : Theme.alpha(Theme.BLACK, 0x90));
		g.outline(x, y, w, h, down ? Theme.PURPLE_LIGHT : Theme.alpha(Theme.PURPLE_DARK, 0xC0));
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - font.lineHeight) / 2 + 1, down ? Theme.BLACK : Theme.TEXT, !down);
	}

	private static int[] compass(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean bg) {
		float yaw = mc.player == null ? 0 : ((mc.player.getYRot() % 360) + 360) % 360;
		int bw = 180, bh = 14;
		if (bg) g.fill(0, 0, bw, bh, Theme.alpha(Theme.BLACK, 0xA0));
		g.outline(0, 0, bw, bh, Theme.alpha(Theme.PURPLE_DARK, 0xC0));
		String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
		for (int deg = 0; deg < 360; deg += 15) {
			float diff = deg - yaw;
			if (diff > 180) diff -= 360;
			if (diff < -180) diff += 360;
			int px = (int) (bw / 2 + diff * 2f);
			if (px < 3 || px > bw - 3) continue;
			if (deg % 45 == 0) {
				String n = names[deg / 45];
				g.text(font, n, px - font.width(n) / 2, 3, n.length() == 1 ? Theme.PURPLE_LIGHT : Theme.TEXT_DIM, true);
			} else {
				g.fill(px, 5, px + 1, bh - 4, Theme.alpha(Theme.TEXT_DIM, 0x90));
			}
		}
		g.fill(bw / 2, bh, bw / 2 + 1, bh + 4, Theme.PURPLE);
		return new int[]{bw, bh + 4};
	}

	private static int[] clock(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean bg) {
		var c = Modules.CLOCK;
		List<String> lines = new ArrayList<>();
		if (c.realTime.value) lines.add(java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
		if (c.gameTime.value && mc.level != null) {
			long t = (mc.level.getOverworldClockTime() + 6000) % 24000;
			lines.add(String.format("MC %02d:%02d %s", t / 1000, t % 1000 * 60 / 1000, (t >= 6000 && t < 18000) ? "☀" : "☽"));
		}
		if (c.session.value) {
			long s = (System.currentTimeMillis() - c.sessionStart) / 1000;
			lines.add(String.format("Played %d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60));
		}
		if (lines.isEmpty()) lines.add("Clock");
		int lh = font.lineHeight + 2, maxW = 0;
		for (String l : lines) maxW = Math.max(maxW, font.width(l));
		int bh = lines.size() * lh + 2;
		if (bg) g.fill(0, 0, maxW + 8, bh, Theme.alpha(Theme.BLACK, 0x90));
		g.fill(0, 0, 1, bh, Theme.PURPLE_DARK);
		int y = 2;
		for (String l : lines) {
			g.text(font, l, 4, y, Theme.PURPLE_LIGHT, true);
			y += lh;
		}
		return new int[]{maxW + 8, bh};
	}

	private static int[] armor(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean preview, boolean bg) {
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		String[] tags = {"Helm", "Chest", "Legs", "Boots"};
		boolean icons = Modules.ARMOR_STATUS.icons.value;
		int rowH = icons ? 19 : font.lineHeight + 2;
		List<String> vals = new ArrayList<>();
		List<Integer> cols = new ArrayList<>();
		List<ItemStack> stacks = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			ItemStack st = mc.player != null ? mc.player.getItemBySlot(slots[i]) : ItemStack.EMPTY;
			// sample armor only when a world is loaded (items can't be made on the title screen)
			if (st.isEmpty() && preview && mc.level != null) st = new ItemStack(i == 0 ? Items.DIAMOND_HELMET : i == 1 ? Items.DIAMOND_CHESTPLATE : i == 2 ? Items.DIAMOND_LEGGINGS : Items.DIAMOND_BOOTS);
			stacks.add(st);
			if (st.isEmpty() && preview && mc.level == null) {
				vals.add(i == 0 ? "363/363" : i == 1 ? "528/528" : i == 2 ? "495/495" : "429/429");
				cols.add(Theme.PURPLE_LIGHT);
			} else if (st.isEmpty()) {
				vals.add("-");
				cols.add(Theme.TEXT_DIM);
			} else if (st.isDamageableItem()) {
				int left = st.getMaxDamage() - st.getDamageValue();
				float pct = left / (float) st.getMaxDamage();
				vals.add(left + "/" + st.getMaxDamage());
				cols.add(pct > 0.5f ? Theme.PURPLE_LIGHT : pct > 0.2f ? 0xFFFFC14D : 0xFFFF4D4D);
			} else {
				vals.add("∞");
				cols.add(Theme.PURPLE_LIGHT);
			}
		}
		int maxW = 0;
		for (int i = 0; i < 4; i++) maxW = Math.max(maxW, icons ? font.width(vals.get(i)) + 26 : font.width(tags[i] + "  " + vals.get(i)) + 8);
		int y = 0;
		for (int i = 0; i < 4; i++) {
			if (bg) g.fill(0, y, maxW, y + rowH - 1, Theme.alpha(Theme.BLACK, 0x90));
			if (icons) {
				if (!stacks.get(i).isEmpty()) g.item(stacks.get(i), 2, y + 1);
				g.text(font, vals.get(i), 22, y + 6, cols.get(i), true);
			} else {
				g.text(font, tags[i] + "  ", 4, y + 1, Theme.TEXT_DIM, true);
				g.text(font, vals.get(i), 4 + font.width(tags[i] + "  "), y + 1, cols.get(i), true);
			}
			y += rowH;
		}
		return new int[]{maxW, y};
	}

	private static int[] inventory(GuiGraphicsExtractor g, Minecraft mc, boolean bg) {
		int cell = 18, cols = 9, rows = 3, bw = cols * cell + 4, bh = rows * cell + 4;
		if (bg) g.fill(0, 0, bw, bh, Theme.alpha(Theme.BLACK, 0xA0));
		g.outline(0, 0, bw, bh, Theme.PURPLE_DARK);
		if (mc.player != null) {
			var inv = mc.player.getInventory();
			for (int r = 0; r < rows; r++) {
				for (int c = 0; c < cols; c++) {
					ItemStack st = inv.getItem(9 + r * 9 + c);
					int ix = 3 + c * cell, iy = 3 + r * cell;
					if (!st.isEmpty()) {
						g.item(st, ix, iy);
						g.itemDecorations(mc.font, st, ix, iy);
					}
				}
			}
		}
		return new int[]{bw, bh};
	}

	private static int[] packs(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean preview, boolean bg) {
		List<String> names = new ArrayList<>();
		for (var pack : mc.getResourcePackRepository().getSelectedPacks()) {
			String id = pack.getId();
			if (id.equals("vanilla") || id.startsWith("fabric") || id.equals("slayerclient")) continue;
			names.add(pack.getTitle().getString());
		}
		if (names.isEmpty()) names.add(preview ? "My Resource Pack" : "No packs");
		int lh = font.lineHeight + 2, maxW = 0;
		for (String n : names) maxW = Math.max(maxW, font.width("▣ " + n) + 8);
		int y = 0;
		for (String n : names) {
			String line = "▣ " + n;
			int x = maxW - font.width(line) - 4;
			if (bg) g.fill(x - 3, y, maxW, y + lh, Theme.alpha(Theme.BLACK, 0x80));
			g.text(font, line, x, y + 1, Theme.PURPLE_LIGHT, true);
			y += lh;
		}
		return new int[]{maxW, y};
	}

	private static float targetFade, targetHealth = -1;
	private static LivingEntity lastTarget;

	private static int[] target(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean preview, boolean bg) {
		LivingEntity e = mc.crosshairPickEntity instanceof LivingEntity le && le.isAlive() ? le : null;
		if (e != null) {
			if (e != lastTarget) targetHealth = e.getHealth();
			lastTarget = e;
		}
		targetFade = approach(targetFade, e != null ? 1f : 0f, 14f);
		float fade = preview ? 1f : targetFade;
		String name = preview && lastTarget == null ? "Zombie" : lastTarget == null ? "" : lastTarget.getName().getString();
		float hp = lastTarget == null ? 14 : lastTarget.getHealth(), max = lastTarget == null ? 20 : lastTarget.getMaxHealth();
		if (lastTarget != null) targetHealth = approach(targetHealth < 0 ? hp : targetHealth, hp, 8f);
		String hpText = String.format("%.1f / %.0f ❤", hp, max);
		String dist = lastTarget == null || mc.player == null ? "3.0m" : String.format("%.1fm", mc.player.distanceTo(lastTarget));
		int bw = Math.max(110, Math.max(font.width(name), font.width(hpText + "  " + dist)) + 12), bh = 32;
		if (fade < 0.02f || (lastTarget == null && !preview)) return new int[]{bw, bh};
		int a = (int) (255 * fade);
		if (bg) g.fill(0, 0, bw, bh, Theme.alpha(Theme.BLACK, (int) (0xC0 * fade)));
		g.outline(0, 0, bw, bh, Theme.alpha(Theme.pulse(2f), a));
		if (a > 8) {
			g.text(font, name, 6, 4, Theme.alpha(Theme.TEXT, a), true);
			g.text(font, hpText, 6, 15, Theme.alpha(0xFFFF7A9A, a), true);
			g.text(font, dist, bw - 6 - font.width(dist), 15, Theme.alpha(Theme.TEXT_DIM, a), true);
		}
		float trail = Math.max(0, Math.min(1, (targetHealth < 0 ? hp : targetHealth) / max));
		float real = Math.max(0, Math.min(1, hp / max));
		int barW = bw - 12;
		g.fill(6, bh - 5, 6 + barW, bh - 3, Theme.alpha(0xFF2A2233, a));
		g.fill(6, bh - 5, 6 + (int) (barW * trail), bh - 3, Theme.alpha(0xFFFF6B8B, a));
		g.fillGradient(6, bh - 5, 6 + (int) (barW * real), bh - 3, Theme.alpha(Theme.PURPLE_LIGHT, a), Theme.alpha(Theme.PURPLE, a));
		return new int[]{bw, bh};
	}

	private static int[] durability(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean preview) {
		double limit = Modules.DURABILITY_ALERT.percent.value / 100.0;
		EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		List<String> warn = new ArrayList<>();
		if (mc.player != null) {
			for (EquipmentSlot s : slots) {
				ItemStack st = mc.player.getItemBySlot(s);
				if (st.isEmpty() || !st.isDamageableItem()) continue;
				int left = st.getMaxDamage() - st.getDamageValue();
				if (left / (double) st.getMaxDamage() <= limit) warn.add(st.getHoverName().getString() + " (" + left + " left)");
			}
		}
		if (warn.isEmpty() && preview) warn.add("Diamond Pickaxe (12 left)");
		boolean flash = (System.currentTimeMillis() / 400) % 2 == 0;
		int maxW = 0;
		for (String s : warn) maxW = Math.max(maxW, font.width("⚠ " + s));
		int y = 0;
		for (String s : warn) {
			String msg = "⚠ " + s;
			g.text(font, msg, (maxW - font.width(msg)) / 2, y, flash ? 0xFFFFB84D : Theme.PURPLE_LIGHT, true);
			y += font.lineHeight + 2;
		}
		return new int[]{Math.max(maxW, 40), Math.max(y, font.lineHeight)};
	}

	// =====================================================================
	// Fixed overlays
	// =====================================================================

	private static void lowHealth(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h) {
		float hp = mc.player.getHealth();
		if (hp <= 0 || hp > Modules.LOW_HEALTH.hearts.value * 2) return;
		boolean flash = (System.currentTimeMillis() / 300) % 2 == 0;
		int edge = flash ? 0x80B00030 : 0x405A189A;
		g.fillGradient(0, 0, w, 30, edge, 0x00000000);
		g.fillGradient(0, h - 30, w, h, 0x00000000, edge);
		String msg = "⚠ LOW HEALTH ⚠";
		g.text(font, msg, (w - font.width(msg)) / 2, h / 2 - 30, flash ? 0xFFFF3B5C : Theme.PURPLE_LIGHT, true);
	}

	private static void crosshair(GuiGraphicsExtractor g, int w, int h) {
		var c = Modules.CROSSHAIR;
		int cx = w / 2, cy = h / 2, size = c.size.intValue(), gap = c.gap.intValue();
		int col = Theme.PURPLE_LIGHT, out = 0xC0000000, style = c.style.index();
		if (style == 0 || style == 3) {
			int[][] arms = {{cx - gap - size, cy, cx - gap, cy + 1}, {cx + gap + 1, cy, cx + gap + 1 + size, cy + 1},
					{cx, cy - gap - size, cx + 1, cy - gap}, {cx, cy + gap + 1, cx + 1, cy + gap + 1 + size}};
			if (c.outline.value) for (int[] a : arms) g.fill(a[0] - 1, a[1] - 1, a[2] + 1, a[3] + 1, out);
			for (int[] a : arms) g.fill(a[0], a[1], a[2], a[3], col);
		}
		if (style == 1 || style == 3) {
			if (c.outline.value) g.fill(cx - 2, cy - 2, cx + 3, cy + 3, out);
			g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
		}
		if (style == 2) {
			int r = size + gap;
			for (int pass = 0; pass < 2; pass++) {
				for (int i = 0; i < 48; i++) {
					double a = i * Math.PI * 2 / 48;
					int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
					if (pass == 0 && c.outline.value) g.fill(px - 1, py - 1, px + 2, py + 2, out);
					if (pass == 1) g.fill(px, py, px + 1, py + 1, col);
				}
			}
			g.fill(cx, cy, cx + 1, cy + 1, col);
		}
	}

	private static void trackClicks(Minecraft mc) {
		long now = System.currentTimeMillis();
		boolean l = mc.options.keyAttack.isDown(), r = mc.options.keyUse.isDown();
		if (l && !leftWasDown) LEFT_CLICKS.add(now);
		if (r && !rightWasDown) RIGHT_CLICKS.add(now);
		leftWasDown = l;
		rightWasDown = r;
		while (!LEFT_CLICKS.isEmpty() && now - LEFT_CLICKS.peekFirst() > 1000) LEFT_CLICKS.pollFirst();
		while (!RIGHT_CLICKS.isEmpty() && now - RIGHT_CLICKS.peekFirst() > 1000) RIGHT_CLICKS.pollFirst();
	}
}
