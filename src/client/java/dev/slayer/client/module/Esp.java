package dev.slayer.client.module;

import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ESP: boxes (and optional tracer lines) through walls for players, mobs, items and storage.
 * Only works in singleplayer, on Reliable Client servers and on servers where you're an operator.
 */
public class Esp extends Module {
	public final BoolSetting players = add(new BoolSetting("Players", true));
	public final BoolSetting hostile = add(new BoolSetting("Hostile Mobs", true));
	public final BoolSetting passive = add(new BoolSetting("Passive Mobs", false));
	public final BoolSetting items = add(new BoolSetting("Dropped Items", false));
	public final BoolSetting storage = add(new BoolSetting("Chests / Barrels / Shulkers", true));
	public final BoolSetting spawners = add(new BoolSetting("Spawners", true));
	public final BoolSetting storageCarts = add(new BoolSetting("Chest & Hopper Carts / Chest Boats", true));
	public final BoolSetting tntCarts = add(new BoolSetting("TNT Minecarts", true));
	public final BoolSetting vehicles = add(new BoolSetting("Other Boats & Minecarts", false));
	public final BoolSetting decor = add(new BoolSetting("Item Frames & Armor Stands", false));
	public final BoolSetting crystals = add(new BoolSetting("End Crystals", true));
	public final BoolSetting entityLabels = add(new BoolSetting("Labels On Carts & Boats", true));
	public final BoolSetting tracers = add(new BoolSetting("Tracer Lines", false));
	public final BoolSetting names = add(new BoolSetting("Player Names", true));
	public final SliderSetting range = add(new SliderSetting("Entity Range", 64, 16, 256, 16));
	public final SliderSetting chunkRange = add(new SliderSetting("Storage Range (chunks)", 4, 1, 10, 1));

	static final int PLAYER = 0xFFFF4D6D, HOSTILE = 0xFFFF9F40, PASSIVE = 0xFF7CFF9A, ITEM = 0xFFFFFFFF,
			CHEST = 0xFFFFC14D, ENDER = 0xFFC77DFF, SHULKER = 0xFFFF66CC, BARREL = 0xFFC08A55, SPAWNER = 0xFFFF3B3B;

	private int scanTimer;
	private final java.util.List<Object[]> storageHits = new java.util.ArrayList<>();

	Esp() {
		super("esp", "ESP", "See players, mobs and chests through walls (your own worlds / servers you're op on)", Category.VISUAL);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	@Override
	public void onTick(Minecraft mc) {
		var me = mc.player;
		if (me == null || mc.level == null || isLocked()) return;
		Vec3 eye = me.getEyePosition().add(me.getLookAngle().scale(0.6));
		double r2 = range.value * range.value;

		for (Entity e : mc.level.entitiesForRendering()) {
			if (e == me || !e.isAlive() || e.distanceToSqr(me) > r2) continue;
			int col;
			if (e instanceof Player) {
				if (!players.value) continue;
				col = PLAYER;
			} else if (e instanceof Enemy) {
				if (!hostile.value) continue;
				col = HOSTILE;
			} else if (e instanceof Mob) {
				if (!passive.value) continue;
				col = PASSIVE;
			} else if (e instanceof ItemEntity) {
				if (!items.value) continue;
				col = ITEM;
			} else {
				col = otherColor(e);
				if (col == 0) continue;
			}
			AABB box = e.getBoundingBox();
			Gizmos.cuboid(box, GizmoStyle.strokeAndFill(col, 2.0f, (col & 0x00FFFFFF) | 0x22000000)).setAlwaysOnTop();
			if (tracers.value) Gizmos.line(eye, box.getCenter(), col, 1.5f).setAlwaysOnTop();
			String label = col == CART_STORAGE || col == CART_TNT || col == VEHICLE ? labelFor(e) : null;
			if (label != null && entityLabels.value)
				Gizmos.billboardText(label + String.format(" §7%.0fm", Math.sqrt(e.distanceToSqr(me))), new Vec3(e.getX(), box.maxY + 0.4, e.getZ()),
						TextGizmo.Style.forColorAndCentered(col).withScale(0.8f)).setAlwaysOnTop();
			if (names.value && e instanceof Player pl) {
				String text = pl.getName().getString() + String.format(" §7%.0fm", Math.sqrt(e.distanceToSqr(me)));
				Gizmos.billboardText(text, new Vec3(e.getX(), box.maxY + 0.5, e.getZ()), TextGizmo.Style.forColorAndCentered(col).withScale(1.0f)).setAlwaysOnTop();
			}
		}

		// storage blocks: rescan chunks twice a second, draw every tick
		if (storage.value || spawners.value) {
			if (--scanTimer <= 0) {
				scanTimer = 10;
				scanStorage(mc);
			}
			for (Object[] h : storageHits) {
				int col = (int) h[1];
				Gizmos.cuboid((BlockPos) h[0], GizmoStyle.strokeAndFill(col, 2.0f, (col & 0x00FFFFFF) | 0x28000000)).setAlwaysOnTop();
				if (tracers.value) Gizmos.line(eye, Vec3.atCenterOf((BlockPos) h[0]), col, 1.0f).setAlwaysOnTop();
			}
		}
	}

	static final int CART_STORAGE = 0xFFFFB347, CART_TNT = 0xFFFF2E2E, VEHICLE = 0xFF6FC3FF, DECOR = 0xFFD9D9D9, CRYSTAL = 0xFFE07BFF;

	/** Colour for non-mob entities (carts, boats, frames...), or 0 to skip it. */
	private int otherColor(Entity e) {
		String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
		if (id.equals("chest_minecart") || id.equals("hopper_minecart") || id.endsWith("_chest_boat") || id.endsWith("_chest_raft"))
			return storageCarts.value ? CART_STORAGE : 0;
		if (id.equals("tnt_minecart")) return tntCarts.value ? CART_TNT : 0;
		if (id.endsWith("minecart") || id.endsWith("_boat") || id.endsWith("_raft")) return vehicles.value ? VEHICLE : 0;
		if (id.equals("item_frame") || id.equals("glow_item_frame") || id.equals("armor_stand")) return decor.value ? DECOR : 0;
		if (id.equals("end_crystal")) return crystals.value ? CRYSTAL : 0;
		return 0;
	}

	private static String labelFor(Entity e) {
		String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
		if (id.equals("chest_minecart")) return "Chest Cart";
		if (id.equals("hopper_minecart")) return "Hopper Cart";
		if (id.equals("tnt_minecart")) return "TNT Cart";
		if (id.endsWith("_chest_boat") || id.endsWith("_chest_raft")) return "Chest Boat";
		return e.getName().getString();
	}

	private void scanStorage(Minecraft mc) {
		storageHits.clear();
		int cr = chunkRange.intValue();
		int pcx = mc.player.blockPosition().getX() >> 4, pcz = mc.player.blockPosition().getZ() >> 4;
		for (int cx = pcx - cr; cx <= pcx + cr; cx++) {
			for (int cz = pcz - cr; cz <= pcz + cr; cz++) {
				var chunk = mc.level.getChunkSource().getChunk(cx, cz, false);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					int col = colorFor(be);
					if (col != 0) storageHits.add(new Object[]{be.getBlockPos(), col});
					if (storageHits.size() > 600) return;
				}
			}
		}
	}

	private int colorFor(BlockEntity be) {
		if (storage.value) {
			if (be instanceof ChestBlockEntity) return CHEST;
			if (be instanceof EnderChestBlockEntity) return ENDER;
			if (be instanceof ShulkerBoxBlockEntity) return SHULKER;
			if (be instanceof BarrelBlockEntity) return BARREL;
		}
		if (spawners.value && be instanceof SpawnerBlockEntity) return SPAWNER;
		return 0;
	}

	@Override
	public void onDisable(Minecraft mc) {
		storageHits.clear();
	}
}
