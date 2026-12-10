package dev.slayer.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.slayer.client.gui.ClickGuiScreen;
import dev.slayer.client.module.Category;
import dev.slayer.client.module.Module;
import dev.slayer.client.module.Modules;
import dev.slayer.client.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saves toggles, settings and menu panel positions to config/slayer-client.json */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("slayer-client.json");

	/** Bump when panels change a lot, so old saved positions are reset once. */
	private static final int LAYOUT_VERSION = 2;

	private Config() {
	}

	public static void save() {
		try {
			JsonObject root = new JsonObject();
			JsonObject mods = new JsonObject();
			for (Module m : Modules.ALL) {
				JsonObject o = new JsonObject();
				if (m.isPersistent()) o.addProperty("enabled", m.isEnabled());
				for (Setting s : m.settings) o.addProperty(s.name, s.save());
				mods.add(m.id, o);
			}
			root.add("modules", mods);

			JsonObject panels = new JsonObject();
			for (Category c : Category.values()) {
				int[] p = ClickGuiScreen.PANEL_POS.get(c);
				if (p == null) continue;
				JsonObject o = new JsonObject();
				o.addProperty("x", p[0]);
				o.addProperty("y", p[1]);
				o.addProperty("open", p[2]);
				panels.add(c.name(), o);
			}
			root.add("panels", panels);
			root.add("menu", ClickGuiScreen.saveState());
			root.addProperty("layoutVersion", LAYOUT_VERSION);

			Files.createDirectories(FILE.getParent());
			try (Writer w = Files.newBufferedWriter(FILE)) {
				GSON.toJson(root, w);
			}
		} catch (Exception e) {
			SlayerClient.LOGGER.warn("Could not save Reliable Client config", e);
		}
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader r = Files.newBufferedReader(FILE)) {
			JsonObject root = GSON.fromJson(r, JsonObject.class);
			if (root == null) return;
			JsonObject mods = root.has("modules") ? root.getAsJsonObject("modules") : new JsonObject();
			for (Module m : Modules.ALL) {
				if (!mods.has(m.id)) continue;
				JsonObject o = mods.getAsJsonObject(m.id);
				if (m.isPersistent() && o.has("enabled")) m.setEnabledSilently(o.get("enabled").getAsBoolean());
				for (Setting s : m.settings) if (o.has(s.name)) s.load(o.get(s.name).getAsString());
			}
			if (root.has("menu")) ClickGuiScreen.loadState(root.getAsJsonObject("menu"));
			if (root.has("panels") && root.has("layoutVersion") && root.get("layoutVersion").getAsInt() == LAYOUT_VERSION) {
				JsonObject panels = root.getAsJsonObject("panels");
				for (Category c : Category.values()) {
					if (!panels.has(c.name())) continue;
					JsonObject o = panels.getAsJsonObject(c.name());
					ClickGuiScreen.PANEL_POS.put(c, new int[]{o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("open").getAsInt()});
				}
			}
		} catch (Exception e) {
			SlayerClient.LOGGER.warn("Could not load Reliable Client config", e);
		}
	}
}
