package dev.slayer.client.tools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.gui.Theme;
import dev.slayer.client.hud.Toasts;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.Vec3;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Saved waypoints: floating labels and beams in the world, a manager screen,
 * and navigation to a target waypoint (arrow on the HUD, toast when you arrive).
 */
public final class Waypoints {
	public static final class Waypoint {
		public String name;
		public String world;
		public String dimension;
		public int x, y, z;
		/** Index into COLORS. */
		public int color;
		public boolean hidden;
		public boolean death;
		public long created;

		public Vec3 center() {
			return new Vec3(x + 0.5, y + 0.5, z + 0.5);
		}
	}

	public static final int[] COLORS = {0xFFC77DFF, 0xFFFF66CC, 0xFF66CCFF, 0xFF7CFF9A, 0xFFFFC14D, 0xFFFF4D4D, 0xFFFFFFFF, 0xFF4DFFF0};
	public static final String[] COLOR_NAMES = {"Purple", "Pink", "Blue", "Green", "Gold", "Red", "White", "Cyan"};
	private static final int DEATH_COLOR = 5;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("slayer-waypoints.json");
	private static List<Waypoint> list = new ArrayList<>();

	/** Name of the waypoint you're navigating to (null = none). */
	public static String target;

	// settings (set from the Waypoints module)
	public static boolean beams = true, otherDimension = true;
	public static int keepDeaths = 3, labelRange = 100000;

	private Waypoints() {
	}

	// =====================================================================
	// Storage
	// =====================================================================

	public static void load() {
		try (Reader r = Files.newBufferedReader(FILE)) {
			List<Waypoint> l = GSON.fromJson(r, new TypeToken<List<Waypoint>>() { }.getType());
			if (l != null) list = l;
			for (Waypoint p : list) {
				if (p.name != null && p.name.startsWith("Death ") && !p.death && p.color == 0) {
					p.death = true;
					p.color = DEATH_COLOR;
				}
			}
		} catch (Exception ignored) {
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer w = Files.newBufferedWriter(FILE)) {
				GSON.toJson(list, w);
			}
		} catch (Exception e) {
			SlayerClient.LOGGER.warn("Could not save waypoints", e);
		}
	}

	/** Name of the world/server you're in, so waypoints from other worlds stay hidden. */
	public static String worldId(Minecraft mc) {
		if (mc.getSingleplayerServer() != null) return "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		if (mc.getCurrentServer() != null) return "mp:" + mc.getCurrentServer().ip;
		return "unknown";
	}

	public static String dim(Minecraft mc) {
		String d = mc.level.dimension().toString();
		int i = d.lastIndexOf(':');
		return i >= 0 ? d.substring(i + 1).replace("]", "") : d;
	}

	/** Every waypoint in the world you're in (all dimensions). */
	public static List<Waypoint> inWorld(Minecraft mc) {
		List<Waypoint> out = new ArrayList<>();
		if (mc.level == null) return out;
		String w = worldId(mc);
		for (Waypoint p : list) if (w.equals(p.world)) out.add(p);
		return out;
	}

	/** Waypoints for the world and dimension you're in. */
	public static List<Waypoint> here(Minecraft mc) {
		List<Waypoint> out = new ArrayList<>();
		if (mc.level == null) return out;
		String d = dim(mc);
		for (Waypoint p : inWorld(mc)) if (d.equals(p.dimension)) out.add(p);
		return out;
	}

	public static List<String> names() {
		List<String> out = new ArrayList<>();
		for (Waypoint p : here(Minecraft.getInstance())) out.add(p.name);
		return out;
	}

	public static Waypoint find(Minecraft mc, String name) {
		if (name == null) return null;
		for (Waypoint p : inWorld(mc)) if (p.name.equals(name)) return p;
		return null;
	}

	public static String freeName(Minecraft mc, String base) {
		List<String> used = new ArrayList<>();
		for (Waypoint p : inWorld(mc)) used.add(p.name);
		if (!used.contains(base)) return base;
		int n = 2;
		while (used.contains(base + " " + n)) n++;
		return base + " " + n;
	}

	public static Waypoint add(Minecraft mc) {
		return add(mc, freeName(mc, "Waypoint " + (inWorld(mc).size() + 1)));
	}

	public static Waypoint add(Minecraft mc, String name) {
		return add(mc, name, mc.player.blockPosition(), 0, false);
	}

	public static Waypoint add(Minecraft mc, String name, BlockPos b, int color, boolean death) {
		Waypoint p = new Waypoint();
		p.name = freeName(mc, name);
		p.world = worldId(mc);
		p.dimension = dim(mc);
		p.x = b.getX();
		p.y = b.getY();
		p.z = b.getZ();
		p.color = color;
		p.death = death;
		p.created = System.currentTimeMillis();
		list.add(p);
		save();
		return p;
	}

	/** Death waypoint; only the newest few deaths per world are kept. */
	public static Waypoint addDeath(Minecraft mc) {
		Waypoint p = add(mc, "Death " + new java.text.SimpleDateFormat("HH:mm").format(new java.util.Date()), mc.player.blockPosition(), DEATH_COLOR, true);
		List<Waypoint> deaths = new ArrayList<>();
		for (Waypoint w : inWorld(mc)) if (w.death) deaths.add(w);
		deaths.sort(Comparator.comparingLong(w -> w.created));
		while (deaths.size() > Math.max(1, keepDeaths)) list.remove(deaths.remove(0));
		save();
		return p;
	}

	public static boolean remove(Minecraft mc, String name) {
		Waypoint found = find(mc, name);
		if (found == null) return false;
		list.remove(found);
		if (name.equals(target)) target = null;
		save();
		return true;
	}

	public static boolean rename(Minecraft mc, Waypoint p, String newName) {
		newName = newName.trim();
		if (newName.isEmpty() || newName.equals(p.name)) return false;
		newName = freeName(mc, newName);
		if (p.name.equals(target)) target = newName;
		p.name = newName;
		save();
		return true;
	}

	public static void clearDeaths(Minecraft mc) {
		list.removeIf(w -> w.death && w.world.equals(worldId(mc)));
		save();
	}

	// =====================================================================
	// Positions across dimensions
	// =====================================================================

	/** Where a waypoint is in the dimension you're in (nether = /8), or null if it can't be shown here. */
	public static Vec3 posHere(Minecraft mc, Waypoint p) {
		String d = dim(mc);
		if (d.equals(p.dimension)) return p.center();
		if (!otherDimension) return null;
		if (d.equals("the_nether") && p.dimension.equals("overworld")) return new Vec3(p.x / 8.0 + 0.5, p.y + 0.5, p.z / 8.0 + 0.5);
		if (d.equals("overworld") && p.dimension.equals("the_nether")) return new Vec3(p.x * 8.0 + 0.5, p.y + 0.5, p.z * 8.0 + 0.5);
		return null;
	}

	public static String distText(double d) {
		return d >= 1000 ? String.format("%.1fkm", d / 1000) : (int) d + "m";
	}

	// =====================================================================
	// World rendering (every tick while Waypoints is on)
	// =====================================================================

	public static void render(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		Vec3 eye = mc.player.getEyePosition();
		Waypoint tgt = find(mc, target);
		for (Waypoint p : inWorld(mc)) {
			if (p.hidden && p != tgt) continue;
			Vec3 c = posHere(mc, p);
			if (c == null) continue;
			boolean other = !p.dimension.equals(dim(mc));
			boolean isTarget = p == tgt;
			Vec3 at = c.add(0, 1.0, 0);
			double dist = eye.distanceTo(at);
			if (dist > labelRange && !isTarget) continue;
			int col = COLORS[Math.floorMod(p.color, COLORS.length)];
			// far away waypoints are drawn 48 blocks out in their direction so they stay readable
			Vec3 drawAt = dist > 48 ? eye.add(at.subtract(eye).normalize().scale(48)) : at;
			String icon = p.death ? "☠ " : isTarget ? "➤ " : "✦ ";
			String label = icon + p.name + "  " + distText(dist) + (other ? (p.dimension.equals("the_nether") ? " (nether)" : " (overworld)") : "");
			float scale = (isTarget ? 1.2f : 1.0f) + (float) Math.min(dist, 48) * 0.035f;
			Gizmos.billboardText(label, drawAt, TextGizmo.Style.forColorAndCentered(isTarget ? 0xFFFFE066 : col).withScale(scale)).setAlwaysOnTop();
			if (beams && dist < 160) {
				Vec3 base = new Vec3(c.x, c.y - 0.5, c.z);
				Gizmos.line(base, base.add(0, 64, 0), (col & 0x00FFFFFF) | (isTarget ? 0xD0000000 : 0x80000000), isTarget ? 5f : 3f);
			}
		}
		// navigation: arrived?
		if (tgt != null) {
			Vec3 c = posHere(mc, tgt);
			if (c != null && mc.player.position().distanceTo(new Vec3(c.x, mc.player.getY(), c.z)) < 3.5 && Math.abs(c.y - mc.player.getY()) < 6) {
				SlayerClient.toast("Arrived", tgt.name, Toasts.Kind.ON);
				target = null;
			}
		}
	}

	// =====================================================================
	// HUD navigation arrow (top middle)
	// =====================================================================

	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

	public static void drawNav(GuiGraphicsExtractor g, Font font, Minecraft mc, int w) {
		Waypoint t = find(mc, target);
		if (t == null || mc.player == null) return;
		Vec3 c = posHere(mc, t);
		if (c == null) return;
		var p = mc.player;
		double dx = c.x - p.getX(), dz = c.z - p.getZ(), dy = c.y - 0.5 - p.getY();
		double wantYaw = Math.toDegrees(Math.atan2(-dx, dz));
		double rel = ((wantYaw - p.getYRot()) % 360 + 540) % 360 - 180; // -180..180, + = to the right
		String arrow = ARROWS[(int) Math.round(((rel + 360) % 360) / 45.0) & 7];
		double dist = Math.sqrt(dx * dx + dz * dz + dy * dy);
		String height = Math.abs(dy) < 3 ? "" : (dy > 0 ? "  §a▲" : "  §c▼") + (int) Math.abs(dy);
		String text = arrow + "  " + t.name + "  §7" + distText(dist) + height;
		int col = COLORS[Math.floorMod(t.color, COLORS.length)];
		int tw = font.width(text) + 16, x = (w - tw) / 2, y = 24;
		g.fill(x, y, x + tw, y + 16, Theme.alpha(Theme.BLACK, 0xC0));
		g.outline(x, y, tw, 16, Theme.alpha(col, 0xE0));
		g.fill(x, y + 15, x + tw, y + 16, col);
		boolean ahead = Math.abs(rel) < 22.5;
		g.text(font, text, x + 8, y + 4, ahead ? 0xFF7CFF9A : Theme.TEXT, true);
	}
}
