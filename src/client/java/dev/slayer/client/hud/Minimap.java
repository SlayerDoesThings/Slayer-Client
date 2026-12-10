package dev.slayer.client.hud;

import dev.slayer.client.gui.Theme;
import dev.slayer.client.module.Modules;
import dev.slayer.client.tools.Waypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lunar-style minimap.
 * - The world around you (128x128 blocks) is read into a colour array twice a second.
 * - Each frame that array is resampled (zoom + rotation + circle mask) into one small picture and shown.
 * So the expensive world reading is rare and the per-frame work is just array lookups.
 */
public final class Minimap {
	private static final int WORLD = 192, HALF = WORLD / 2, VIEW = 256;
	private static final int[] COLORS = new int[WORLD * WORLD];
	private static final int[] HEIGHTS = new int[WORLD * WORLD];
	private static int originX, originZ;
	private static long worldUpdated;
	private static boolean caveNow;

	private static final Identifier VIEW_ID = Identifier.fromNamespaceAndPath("slayerclient", "minimap_view");
	private static DynamicTexture viewTexture;
	private static float lastYaw = 999;
	private static double lastPx, lastPz;
	private static long viewUpdated;
	private static int lastSettingsHash;


	private Minimap() {
	}

	// =====================================================================
	// World scan
	// =====================================================================

	private static void scanWorld(Minecraft mc, boolean caveMode) {
		var p = mc.player;
		var lvl = mc.level;
		originX = p.getBlockX() - HALF;
		originZ = p.getBlockZ() - HALF;
		boolean nether = lvl.dimensionType().hasCeiling();
		BlockPos head = p.blockPosition().above(2);
		caveNow = nether || (caveMode && !lvl.canSeeSky(head) && head.getY() < lvl.getHeight(Heightmap.Types.WORLD_SURFACE, head.getX(), head.getZ()) - 4);
		int py = p.getBlockY();
		var m = new BlockPos.MutableBlockPos();
		for (int dz = 0; dz < WORLD; dz++) {
			for (int dx = 0; dx < WORLD; dx++) {
				int x = originX + dx, z = originZ + dz, i = dz * WORLD + dx;
				if (!lvl.hasChunk(x >> 4, z >> 4)) {
					COLORS[i] = 0;
					HEIGHTS[i] = Integer.MIN_VALUE;
					continue;
				}
				int y;
				if (caveNow) {
					// look down from just above your head to the first floor
					y = py + 3;
					m.set(x, y, z);
					int stop = py - 24;
					if (!lvl.getBlockState(m).isAir()) {
						// solid at head height: show it as dark rock
						COLORS[i] = 0xFF26222B;
						HEIGHTS[i] = y;
						continue;
					}
					while (y > stop && lvl.getBlockState(m).isAir()) m.set(x, --y, z);
					y++;
				} else {
					y = lvl.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
				}
				m.set(x, y - 1, z);
				var st = lvl.getBlockState(m);
				int col;
				if (st.getFluidState().is(Fluids.WATER) || st.getFluidState().is(Fluids.FLOWING_WATER)) {
					// water: darker the deeper it is
					int depth = 0;
					var d = new BlockPos.MutableBlockPos(x, y - 1, z);
					while (depth < 12 && !lvl.getBlockState(d).getFluidState().isEmpty()) {
						d.move(0, -1, 0);
						depth++;
					}
					// the biome's real water colour (swamps green, warm oceans light blue...), darker when deep
					int wc = net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(lvl, m);
					col = shade(wc, 1.0f - depth * 0.045f);
				} else {
					MapColor mc2 = st.getMapColor(lvl, m);
					// grass and leaves take the biome's tint like in the real world (Lunar / VoxelMap style)
					if (mc2 == MapColor.GRASS) col = shade(net.minecraft.client.renderer.BiomeColors.getAverageGrassColor(lvl, m), 0.86f);
					else if (mc2 == MapColor.PLANT) col = shade(net.minecraft.client.renderer.BiomeColors.getAverageFoliageColor(lvl, m), 0.72f);
					else col = mc2 == MapColor.NONE ? 0x1A1A1A : mc2.col;
				}
				COLORS[i] = 0xFF000000 | col;
				HEIGHTS[i] = y;
			}
		}
		// soft relief shading: lit from the north-west, stronger on steeper slopes (Lunar / VoxelMap look)
		for (int dz = WORLD - 1; dz >= 1; dz--) {
			for (int dx = WORLD - 1; dx >= 1; dx--) {
				int i = dz * WORLD + dx;
				if (COLORS[i] == 0) continue;
				int hn = HEIGHTS[i - WORLD], hw = HEIGHTS[i - 1];
				if (hn == Integer.MIN_VALUE && hw == Integer.MIN_VALUE) continue;
				double ref = hn == Integer.MIN_VALUE ? hw : hw == Integer.MIN_VALUE ? hn : (hn + hw) / 2.0;
				double diff = HEIGHTS[i] - ref;
				if (diff == 0) continue;
				float f = (float) (1 + Math.max(-0.34, Math.min(0.22, diff * 0.09)));
				COLORS[i] = 0xFF000000 | shade(COLORS[i] & 0xFFFFFF, f);
			}
		}
		worldUpdated = System.currentTimeMillis();
		remember(mc);
	}

	private static int shade(int rgb, float f) {
		int r = Math.max(0, Math.min(255, (int) (((rgb >> 16) & 255) * f)));
		int g = Math.max(0, Math.min(255, (int) (((rgb >> 8) & 255) * f)));
		int b = Math.max(0, Math.min(255, (int) ((rgb & 255) * f)));
		return (r << 16) | (g << 8) | b;
	}

	// =====================================================================
	// View (resampled each frame when something changed)
	// =====================================================================

	/** w x h = the map's size on screen; bpp = blocks per screen pixel. */
	private static void buildView(Minecraft mc, Modules.MinimapModule s, double angle, double bpp, int w, int h, boolean circle) {
		if (viewTexture == null) {
			viewTexture = new DynamicTexture(() -> "slayer minimap", VIEW, VIEW, false);
			mc.getTextureManager().register(VIEW_ID, viewTexture);
		}
		var img = viewTexture.getPixels();
		if (img == null) return;
		double px = mc.player.getX(), pz = mc.player.getZ();
		double cos = Math.cos(angle), sin = Math.sin(angle);
		double sx = w / (double) VIEW, sz = h / (double) VIEW; // texture pixel -> screen pixel
		boolean grid = s.chunkGrid.value;
		float light = brightness(mc, s);
		int alpha = (int) (255 * s.opacity.value / 100.0) << 24;
		double R = VIEW / 2.0;
		for (int j = 0; j < VIEW; j++) {
			for (int i = 0; i < VIEW; i++) {
				double ti = i + 0.5 - R, tj = j + 0.5 - R;
				if (circle) {
					double d = Math.sqrt(ti * ti + tj * tj);
					if (d > R) {
						img.setPixel(i, j, 0);
						continue;
					}
					if (d > R - 1) {
						// soft round edge
						int a = (int) (255 * (R - d));
						int col = sampleColor(px, pz, ti * sx, tj * sz, cos, sin, bpp, grid);
						img.setPixel(i, j, (Math.max(0, Math.min(255, a)) << 24) | (col & 0xFFFFFF));
						continue;
					}
				}
				int col = sampleColor(px, pz, ti * sx, tj * sz, cos, sin, bpp, grid);
				if (light < 0.99f) col = shade(col & 0xFFFFFF, light);
				img.setPixel(i, j, (col & 0x00FFFFFF) | alpha);
			}
		}
		viewTexture.upload();
	}

	private static int sampleColor(double px, double pz, double u, double v, double cos, double sin, double bpp, boolean grid) {
		// screen -> world (undo the map rotation)
		double dx = (u * cos + v * sin) * bpp, dz = (-u * sin + v * cos) * bpp;
		int wx = (int) Math.floor(px + dx), wz = (int) Math.floor(pz + dz);
		int ix = wx - originX, iz = wz - originZ;
		int col = ix < 0 || iz < 0 || ix >= WORLD || iz >= WORLD ? 0 : COLORS[iz * WORLD + ix];
		if (col == 0) return 0xFF0C0912;
		if (grid && ((wx & 15) == 0 || (wz & 15) == 0)) return 0xFF000000 | shade(col & 0xFFFFFF, 1.25f);
		return col;
	}

	/** World position -> map position (pixels from the map's centre), using the same zoom + rotation. */
	private static double[] toMap(double wx, double wz, double px, double pz, double angle, double scale) {
		double dx = wx - px, dz = wz - pz;
		double u = dx * Math.cos(angle) - dz * Math.sin(angle);
		double v = dx * Math.sin(angle) + dz * Math.cos(angle);
		return new double[]{u * scale, v * scale};
	}

	private static boolean inside(double[] m, boolean circle, double hw, double hh) {
		return circle ? Math.hypot(m[0], m[1]) <= hw : Math.abs(m[0]) <= hw && Math.abs(m[1]) <= hh;
	}

	/** Pulls a point that's off the map back onto its edge. Returns true if it was moved. */
	private static boolean clampToEdge(double[] m, boolean circle, double hw, double hh) {
		if (inside(m, circle, hw, hh)) return false;
		double k = circle ? hw / Math.hypot(m[0], m[1]) : Math.min(hw / Math.max(1e-6, Math.abs(m[0])), hh / Math.max(1e-6, Math.abs(m[1])));
		m[0] *= k;
		m[1] *= k;
		return true;
	}

	// =====================================================================
	// Drawing (called by the HUD at the element's position)
	// =====================================================================

	public static int[] draw(GuiGraphicsExtractor g, Font font, Minecraft mc, boolean bg) {
		Modules.MinimapModule s = Modules.MINIMAP;
		boolean circle = "Circle".equals(s.shape.value);
		int w = s.widthPx(), h = circle ? w : s.heightPx();
		if (mc.player == null || mc.level == null) {
			g.fill(0, 0, w, h, 0xC0101010);
			g.text(font, "Minimap", 4, 4, Theme.TEXT_DIM, false);
			return new int[]{w, h + 30};
		}
		var p = mc.player;
		// Lunar: the map shows "map width" chunks across, zoom 1.0 - 2.0 (we allow 0.25 - 4)
		double blocksAcross = s.mapWidth.value * 16 / s.mapZoom.value;
		double bpp = blocksAcross / w;     // blocks per screen pixel
		double scale = 1 / bpp;            // screen pixels per block
		float yaw = p.getYRot();
		double angle = s.rotate.value ? Math.toRadians(180 - yaw) : 0;

		long now = System.currentTimeMillis();
		boolean moved = Math.abs(p.getBlockX() - (originX + HALF)) > 8 || Math.abs(p.getBlockZ() - (originZ + HALF)) > 8;
		long every = mc.level.dimensionType().hasCeiling() || caveNow ? 1000 : 500;
		if (worldUpdated == 0 || now - worldUpdated > every || (moved && now - worldUpdated > 200)) scanWorld(mc, s.caveMode.value);
		if (s.savePicture.value) {
			s.savePicture.value = false;
			savePicture(mc);
		}

		int hash = (int) (blocksAcross * 10) * 31 + w * 7 + h * 13 + (circle ? 1 : 2) + (s.chunkGrid.value ? 1 : 0) + s.opacity.intValue() * 131
				+ Math.round(brightness(mc, s) * 20) * 7919;
		boolean changed = Math.abs(yaw - lastYaw) > 0.4f && s.rotate.value || Math.abs(p.getX() - lastPx) > 0.15 || Math.abs(p.getZ() - lastPz) > 0.15
				|| hash != lastSettingsHash || now - viewUpdated > 250 || viewTexture == null;
		if (changed && now - viewUpdated > 16) {
			buildView(mc, s, angle, bpp, w, h, circle);
			lastYaw = yaw;
			lastPx = p.getX();
			lastPz = p.getZ();
			lastSettingsHash = hash;
			viewUpdated = now;
		}

		int cx = w / 2, cz = h / 2;
		int borderCol = Theme.alpha(s.colorOf(s.borderColor.value), (int) (255 * s.borderOpacity.value / 100.0));
		int bt = s.borderThickness.intValue();
		// border (Lunar: on, #9F000000, 1 px)
		if (s.border.value && !circle) {
			g.fill(-bt, -bt, w + bt, 0, borderCol);
			g.fill(-bt, h, w + bt, h + bt, borderCol);
			g.fill(-bt, 0, 0, h, borderCol);
			g.fill(w, 0, w + bt, h, borderCol);
		}
		// the map picture
		g.pose().pushMatrix();
		g.pose().scale(w / (float) VIEW, h / (float) VIEW);
		g.blit(RenderPipelines.GUI_TEXTURED, VIEW_ID, 0, 0, 0f, 0f, VIEW, VIEW, VIEW, VIEW);
		g.pose().popMatrix();
		if (s.border.value && circle) ring(g, cx, cz, cx, bt, borderCol);
		double hw = (circle ? cx : cx) - 3, hh = cz - 3;
		double px = p.getX(), pz = p.getZ();

		// waypoints (far ones stick to the edge if "Show Distant Waypoints" is on)
		if (s.waypoints.value) {
			for (var wp : Waypoints.here(mc)) {
				if (wp.hidden) continue;
				double[] m = toMap(wp.x + 0.5, wp.z + 0.5, px, pz, angle, scale);
				boolean edge = clampToEdge(m, circle, hw, hh);
				if (edge && !s.distantWaypoints.value) continue;
				int wx = cx + (int) m[0], wz = cz + (int) m[1];
				int col = Waypoints.COLORS[Math.floorMod(wp.color, Waypoints.COLORS.length)];
				g.fill(wx - 3, wz - 3, wx + 4, wz + 4, 0xFF000000);
				g.fill(wx - 2, wz - 2, wx + 3, wz + 3, col);
				if (!edge && s.waypointNames.value) tinyText(g, font, wp.name, wx, wz + 5, col);
			}
		}

		// entity markers: mob heads (size, opacity and shadow like Lunar's entity markers)
		float es = (float) s.entitySize.value;
		int ea = (int) (255 * s.entityOpacity.value / 100.0);
		if (s.mobs.value && ea > 0) {
			int shown = 0;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof Mob) || !e.isAlive()) continue;
				boolean hostile = e instanceof Enemy;
				if (hostile && !s.hostile.value || !hostile && !s.animals.value) continue;
				double[] m = toMap(e.getX(), e.getZ(), px, pz, angle, scale);
				if (!inside(m, circle, hw, hh)) continue;
				if (++shown > 50) break;
				int ex = cx + (int) m[0], ez = cz + (int) m[1];
				int r = Math.round(5 * es);
				if (s.entityShadow.value) g.fill(ex - r + 1, ez - r + 1, ex + r + 1, ez + r + 1, Theme.alpha(0xFF000000, ea / 2));
				g.fill(ex - r, ez - r, ex + r, ez + r, Theme.alpha(hostile ? 0xFFFF3B3B : 0xFF4CFF6A, ea * 208 / 255));
				g.pose().pushMatrix();
				g.pose().translate(ex - 4 * es, ez - 4 * es);
				g.pose().scale(0.5f * es, 0.5f * es);
				g.item(mobIcon(e), 0, 0);
				g.pose().popMatrix();
			}
		}

		// other players: skin faces + names
		if (s.players.value && mc.getConnection() != null) {
			for (var other : mc.level.players()) {
				if (other == p) continue;
				double[] m = toMap(other.getX(), other.getZ(), px, pz, angle, scale);
				if (!inside(m, circle, hw, hh)) continue;
				int ox = cx + (int) m[0], oz = cz + (int) m[1];
				var info = mc.getConnection().getPlayerInfo(other.getUUID());
				if (s.entityShadow.value) g.fill(ox - 5, oz - 5, ox + 7, oz + 7, 0x60000000);
				g.fill(ox - 6, oz - 6, ox + 6, oz + 6, 0xFFFFFFFF);
				if (info != null) PlayerFaceExtractor.extractRenderState(g, info.getSkin(), ox - 5, oz - 5, 10);
				tinyText(g, font, other.getName().getString(), ox, oz + 7, 0xFFFFFFFF);
			}
		}

		// compass (Lunar: on, white, with shadow) - letters turn with the map
		if (s.compass.value) {
			String[] letters = {"N", "E", "S", "W"};
			double[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
			int cc = s.colorOf(s.compassColor.value);
			for (int k = 0; k < 4; k++) {
				if (k != 0 && !s.allLetters.value) continue;
				double[] m = toMap(px + dirs[k][0] * 1000, pz + dirs[k][1] * 1000, px, pz, angle, 1);
				double len = Math.hypot(m[0], m[1]);
				double ux = m[0] / len, uz = m[1] / len;
				double rr = circle ? cx + 5 : Math.min(cx / Math.max(1e-6, Math.abs(ux)), cz / Math.max(1e-6, Math.abs(uz)));
				int lx = cx + (int) Math.round(ux * rr), lz = cz + (int) Math.round(uz * rr);
				int col = k == 0 && s.redNorth.value ? 0xFFFF5555 : cc;
				g.text(font, letters[k], lx - font.width(letters[k]) / 2, lz - 4, col, s.compassShadow.value);
			}
		}

		// you: an arrow in your marker colour (Lunar default blue), or your face
		if (s.marker.index() == 0) {
			double rot = s.rotate.value ? 0 : Math.toRadians(yaw + 180);
			float ms = (float) s.markerSize.value / 5f;
			g.pose().pushMatrix();
			g.pose().translate(cx, cz);
			g.pose().rotate((float) rot);
			g.pose().scale(ms, ms);
			for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) arrow(g, o[0], o[1], 0xFF000000);
			arrow(g, 0, 0, s.colorOf(s.markerColor.value));
			g.pose().popMatrix();
		} else {
			var myInfo = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
			g.fill(cx - 7, cz - 7, cx + 7, cz + 7, s.colorOf(s.markerColor.value));
			PlayerFaceExtractor.extractRenderState(g, myInfo != null ? myInfo.getSkin() : p.getSkin(), cx - 6, cz - 6, 12);
		}

		// info under the map: coordinates, clock, biome (Lunar options, text scaled to fit the width)
		int y = h + (circle && s.compass.value ? 8 : 4);
		List<String[]> lines = new ArrayList<>(); // {text, colour}
		if (s.coords.value) {
			String xyz = s.precise.value ? String.format(java.util.Locale.ROOT, "%.2f, %.2f, %.2f", p.getX(), p.getY(), p.getZ())
					: p.getBlockX() + ", " + p.getBlockY() + ", " + p.getBlockZ();
			lines.add(new String[]{xyz, "FFFFFFFF"});
		}
		if (s.time.value) {
			String t = dayTime(mc, s.amPm.value, s.military.value);
			if (t != null) lines.add(new String[]{t, "FFFFFFFF"});
		}
		if (s.biome.value) {
			String id = mc.level.getBiome(p.blockPosition()).unwrapKey().map(k -> k.identifier().getPath()).orElse("unknown");
			int bc = s.presetBiomeColor.value ? biomeColor(id) : 0xFFFFFFFF;
			lines.add(new String[]{pretty(id), Integer.toHexString(bc)});
		}
		for (String[] l : lines) {
			int col = (int) Long.parseLong(l[1], 16);
			int tw = font.width(l[0]);
			float k = s.fitText.value && tw > w ? w / (float) tw : 1f;
			if (bg && !circle) g.fill(-bt, y - 1, w + bt, y + Math.round(9 * k), 0x70000000);
			g.pose().pushMatrix();
			g.pose().translate(w / 2f, y);
			g.pose().scale(k, k);
			g.text(font, l[0], -tw / 2, 0, col, true);
			g.pose().popMatrix();
			y += Math.round(10 * k);
		}
		return new int[]{w, y};
	}

	/** Lunar's "preset biome colours" for the biome name. */
	private static int biomeColor(String id) {
		if (id.contains("ocean") || id.contains("river")) return 0xFF55AAFF;
		if (id.contains("frozen") || id.contains("snow") || id.contains("ice") || id.contains("grove")) return 0xFFD8F0FF;
		if (id.contains("desert") || id.contains("beach")) return 0xFFF2DC86;
		if (id.contains("badlands")) return 0xFFE0803A;
		if (id.contains("jungle") || id.contains("bamboo")) return 0xFF3BD84A;
		if (id.contains("cherry")) return 0xFFFFA8D8;
		if (id.contains("pale")) return 0xFFC8C8C0;
		if (id.contains("swamp")) return 0xFF8FA65A;
		if (id.contains("forest") || id.contains("taiga")) return 0xFF5CC85C;
		if (id.contains("savanna")) return 0xFFC8C060;
		if (id.contains("plains") || id.contains("meadow")) return 0xFF9BE05A;
		if (id.contains("peaks") || id.contains("hills") || id.contains("stony") || id.contains("slopes")) return 0xFFB8B8B8;
		if (id.contains("mushroom")) return 0xFFD070E0;
		if (id.contains("caves") || id.contains("deep_dark")) return 0xFF8A7FA0;
		if (id.contains("nether") || id.contains("crimson") || id.contains("basalt") || id.contains("soul")) return 0xFFFF6A4A;
		if (id.contains("warped")) return 0xFF3FD8C8;
		if (id.contains("end")) return 0xFFC890FF;
		return 0xFFFFFFFF;
	}

	/** Darker map at night (not underground or in the Nether). */
	private static float brightness(Minecraft mc, Modules.MinimapModule s) {
		if (!s.nightShade.value || caveNow || mc.level == null || mc.level.dimensionType().hasCeiling()) return 1f;
		return 1f - Math.min(11, mc.level.getSkyDarken()) / 11f * 0.5f;
	}

	/** "Day 22, 02:07 AM" (or 14:07 in military time) from the world's clock - null where there's no day. */
	private static String dayTime(Minecraft mc, boolean amPm, boolean military) {
		try {
			var clock = mc.level.dimensionType().defaultClock();
			if (clock.isEmpty()) return null;
			long t = mc.level.clockManager().getInstance(clock.get()).totalTicks();
			long day = t / 24000 + 1;
			int tod = (int) (t % 24000);
			int hours = (tod / 1000 + 6) % 24, minutes = (tod % 1000) * 60 / 1000;
			if (military) return String.format(java.util.Locale.ROOT, "Day %d, %02d:%02d", day, hours, minutes);
			int h12 = hours % 12 == 0 ? 12 : hours % 12;
			return String.format(java.util.Locale.ROOT, "Day %d, %02d:%02d%s", day, h12, minutes, amPm ? (hours < 12 ? " AM" : " PM") : "");
		} catch (Exception e) {
			return null;
		}
	}

	// =====================================================================
	// "Save as picture": everything you've had on the map is remembered (per world + dimension)
	// =====================================================================

	private static final Map<String, Map<Long, int[]>> EXPLORED = new HashMap<>();

	private static String dimKey(Minecraft mc) {
		String server = mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "singleplayer";
		return server + "|" + mc.level.dimension().identifier();
	}

	/** Called after each world scan: keeps a copy of every chunk that was fully on the scan. */
	private static void remember(Minecraft mc) {
		var map = EXPLORED.computeIfAbsent(dimKey(mc), k -> new HashMap<>());
		int c0x = Math.floorDiv(originX + 15, 16), c0z = Math.floorDiv(originZ + 15, 16);
		int c1x = Math.floorDiv(originX + WORLD, 16) - 1, c1z = Math.floorDiv(originZ + WORLD, 16) - 1;
		for (int cx = c0x; cx <= c1x; cx++)
			for (int cz = c0z; cz <= c1z; cz++) {
				int[] px = new int[256];
				boolean any = false;
				for (int z = 0; z < 16; z++)
					for (int x = 0; x < 16; x++) {
						int ix = cx * 16 + x - originX, iz = cz * 16 + z - originZ;
						int col = COLORS[iz * WORLD + ix];
						px[z * 16 + x] = col;
						if (col != 0) any = true;
					}
				if (any) map.put(((long) cx << 32) ^ (cz & 0xFFFFFFFFL), px);
			}
		if (map.size() > 40000) map.clear(); // keep memory sane on huge trips
	}

	private static void savePicture(Minecraft mc) {
		var map = EXPLORED.get(dimKey(mc));
		if (map == null || map.isEmpty()) {
			dev.slayer.client.SlayerClient.chat("§cMinimap: nothing explored yet");
			return;
		}
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (long k : map.keySet()) {
			int cx = (int) (k >> 32), cz = (int) k;
			minX = Math.min(minX, cx); maxX = Math.max(maxX, cx);
			minZ = Math.min(minZ, cz); maxZ = Math.max(maxZ, cz);
		}
		// at most 4096 x 4096 pixels, centred on you
		int pcx = mc.player.getBlockX() >> 4, pcz = mc.player.getBlockZ() >> 4;
		minX = Math.max(minX, pcx - 128); maxX = Math.min(maxX, pcx + 127);
		minZ = Math.max(minZ, pcz - 128); maxZ = Math.min(maxZ, pcz + 127);
		int wpx = (maxX - minX + 1) * 16, hpx = (maxZ - minZ + 1) * 16;
		var img = new java.awt.image.BufferedImage(wpx, hpx, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		for (var e : map.entrySet()) {
			int cx = (int) (e.getKey() >> 32), cz = (int) (long) e.getKey();
			if (cx < minX || cx > maxX || cz < minZ || cz > maxZ) continue;
			int[] px = e.getValue();
			for (int z = 0; z < 16; z++)
				for (int x = 0; x < 16; x++) img.setRGB((cx - minX) * 16 + x, (cz - minZ) * 16 + z, px[z * 16 + x]);
		}
		try {
			java.nio.file.Path dir;
			var sp = mc.getSingleplayerServer();
			if (sp != null) dir = sp.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
			else dir = mc.gameDirectory.toPath().resolve("slayer-maps");
			java.nio.file.Files.createDirectories(dir);
			String name = "slayer-map-" + mc.level.dimension().identifier().getPath() + "-" + new java.text.SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new java.util.Date()) + ".png";
			var file = dir.resolve(name);
			javax.imageio.ImageIO.write(img, "png", file.toFile());
			dev.slayer.client.SlayerClient.chat("§aMinimap picture saved: §f" + file);
		} catch (Exception ex) {
			dev.slayer.client.SlayerClient.chat("§cMinimap: couldn't save the picture (" + ex.getMessage() + ")");
		}
	}

	/** Arrow pointing up, with a notch at the back (drawn around 0,0). */
	private static void arrow(GuiGraphicsExtractor g, int ox, int oy, int col) {
		for (int y = -6; y <= 4; y++) {
			int hw = (y + 7) / 2;
			int gap = y >= 1 ? y - 1 : -1;
			if (gap < 0) g.fill(ox - hw, oy + y, ox + hw + 1, oy + y + 1, col);
			else {
				g.fill(ox - hw, oy + y, ox - gap, oy + y + 1, col);
				g.fill(ox + gap + 1, oy + y, ox + hw + 1, oy + y + 1, col);
			}
		}
	}

	/** A round border, {@code t} pixels thick. */
	private static void ring(GuiGraphicsExtractor g, int cx, int cy, int r, int t, int col) {
		for (int k = 0; k < t; k++) {
			int rr = r + k;
			int steps = Math.max(64, rr * 7);
			for (int i = 0; i < steps; i++) {
				double a = i * Math.PI * 2 / steps;
				int x = cx + (int) Math.floor(Math.cos(a) * (rr + 0.5)), y = cy + (int) Math.floor(Math.sin(a) * (rr + 0.5));
				g.fill(x, y, x + 1, y + 1, col);
			}
		}
	}

	private static void tinyText(GuiGraphicsExtractor g, Font font, String s, int x, int y, int col) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(0.5f, 0.5f);
		g.text(font, s, -font.width(s) / 2, 0, col, true);
		g.pose().popMatrix();
	}

	private static String pretty(String id) {
		StringBuilder b = new StringBuilder();
		for (String part : id.split("_")) if (!part.isEmpty()) b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
		return b.toString().trim();
	}

	private static final Map<EntityType<?>, ItemStack> MOB_ICONS = new HashMap<>();

	/** Head item for mobs that have one, otherwise the mob's spawn egg. */
	private static ItemStack mobIcon(Entity e) {
		return MOB_ICONS.computeIfAbsent(e.getType(), type -> {
			String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
			var head = switch (id) {
				case "zombie", "husk", "drowned", "zombie_villager" -> Items.ZOMBIE_HEAD;
				case "skeleton", "stray", "bogged" -> Items.SKELETON_SKULL;
				case "wither_skeleton" -> Items.WITHER_SKELETON_SKULL;
				case "creeper" -> Items.CREEPER_HEAD;
				case "piglin", "piglin_brute", "zombified_piglin" -> Items.PIGLIN_HEAD;
				case "ender_dragon" -> Items.DRAGON_HEAD;
				default -> null;
			};
			if (head != null) return new ItemStack(head);
			var egg = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id + "_spawn_egg"));
			return egg == null || egg == Items.AIR ? new ItemStack(Items.BARRIER) : new ItemStack(egg);
		});
	}
}
