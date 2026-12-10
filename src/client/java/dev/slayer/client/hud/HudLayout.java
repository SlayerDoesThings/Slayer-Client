package dev.slayer.client.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.gui.Theme;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where every HUD element sits, how big it is and whether it has a background.
 * Positions are stored as fractions of the screen so they survive window resizes:
 * elements on the left/top are anchored by their left/top edge, centred ones by
 * their centre and right/bottom ones by their right/bottom edge.
 */
public final class HudLayout {
	public static final class Entry {
		public float ax, ay;      // anchor point, 0..1 of the screen
		public float scale = 1f;
		public boolean background = true;
		final float defAx, defAy;
		/** Size in GUI pixels last frame (before scale). */
		public int lastW, lastH;

		Entry(float ax, float ay) {
			this.ax = this.defAx = ax;
			this.ay = this.defAy = ay;
		}

		static float factor(float a) {
			return a < 0.34f ? 0f : a > 0.66f ? 1f : 0.5f;
		}

		/** Top-left corner on screen. */
		public int x(int screenW) {
			return Math.round(ax * screenW - lastW * scale * factor(ax));
		}

		public int y(int screenH) {
			return Math.round(ay * screenH - lastH * scale * factor(ay));
		}

		/** Store a new top-left position (from dragging in the editor). */
		public void moveTo(float left, float top, int screenW, int screenH) {
			float w = lastW * scale, h = lastH * scale;
			float cx = (left + w / 2f) / screenW, cy = (top + h / 2f) / screenH;
			float fx = factor(cx), fy = factor(cy);
			ax = clamp((left + w * fx) / screenW);
			ay = clamp((top + h * fy) / screenH);
		}

		public void reset() {
			ax = defAx;
			ay = defAy;
			scale = 1f;
			background = true;
		}
	}

	public static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
	public static int accent = 0;

	static {
		ENTRIES.put("watermark", new Entry(0.006f, 0.01f));
		ENTRIES.put("info", new Entry(0.006f, 0.075f));
		ENTRIES.put("modules", new Entry(1f, 0f));
		ENTRIES.put("potions", new Entry(1f, 0.42f));
		ENTRIES.put("keystrokes", new Entry(0.006f, 0.5f));
		ENTRIES.put("compass", new Entry(0.5f, 0.006f));
		ENTRIES.put("clock", new Entry(0.006f, 0.9f));
		ENTRIES.put("armor", new Entry(1f, 0.92f));
		ENTRIES.put("inventory", new Entry(1f, 0.6f));
		ENTRIES.put("packs", new Entry(1f, 0.74f));
		ENTRIES.put("target", new Entry(0.58f, 0.56f));
		ENTRIES.put("durability", new Entry(0.5f, 0.8f));
		ENTRIES.put("minimap", new Entry(0.006f, 0.27f));
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("slayer-hud.json");

	private HudLayout() {
	}

	public static Entry get(String id) {
		return ENTRIES.get(id);
	}

	private static float clamp(float v) {
		return Math.max(0f, Math.min(1f, v));
	}

	public static void resetAll() {
		for (Entry e : ENTRIES.values()) e.reset();
	}

	public static void load() {
		if (Files.exists(FILE)) {
			try (Reader r = Files.newBufferedReader(FILE)) {
				JsonObject root = GSON.fromJson(r, JsonObject.class);
				if (root != null) {
					if (root.has("accent")) accent = root.get("accent").getAsInt();
					JsonObject els = root.has("elements") ? root.getAsJsonObject("elements") : new JsonObject();
					for (var e : ENTRIES.entrySet()) {
						if (!els.has(e.getKey())) continue;
						JsonObject o = els.getAsJsonObject(e.getKey());
						Entry en = e.getValue();
						if (o.has("ax")) en.ax = clamp(o.get("ax").getAsFloat());
						if (o.has("ay")) en.ay = clamp(o.get("ay").getAsFloat());
						if (o.has("scale")) en.scale = Math.max(0.5f, Math.min(2.5f, o.get("scale").getAsFloat()));
						if (o.has("background")) en.background = o.get("background").getAsBoolean();
					}
				}
			} catch (Exception ex) {
				SlayerClient.LOGGER.warn("Could not load HUD layout", ex);
			}
		}
		Theme.setAccent(accent);
	}

	public static void save() {
		try {
			JsonObject root = new JsonObject();
			root.addProperty("accent", accent);
			JsonObject els = new JsonObject();
			for (var e : ENTRIES.entrySet()) {
				JsonObject o = new JsonObject();
				o.addProperty("ax", e.getValue().ax);
				o.addProperty("ay", e.getValue().ay);
				o.addProperty("scale", e.getValue().scale);
				o.addProperty("background", e.getValue().background);
				els.add(e.getKey(), o);
			}
			root.add("elements", els);
			Files.createDirectories(FILE.getParent());
			try (Writer w = Files.newBufferedWriter(FILE)) {
				GSON.toJson(root, w);
			}
		} catch (Exception ex) {
			SlayerClient.LOGGER.warn("Could not save HUD layout", ex);
		}
	}
}
