package dev.slayer.client.tools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Two corners (Pos 1 / Pos 2) used by Excavator and Fill Area. */
public final class Selection {
	public static BlockPos pos1, pos2;

	private Selection() {
	}

	/** The block you're looking at, or the block under your feet. */
	public static BlockPos target(Minecraft mc) {
		if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) return bhr.getBlockPos();
		return mc.player.blockPosition().below();
	}

	public static boolean complete() {
		return pos1 != null && pos2 != null;
	}

	public static long volume() {
		if (!complete()) return 0;
		return (long) (Math.abs(pos1.getX() - pos2.getX()) + 1) * (Math.abs(pos1.getY() - pos2.getY()) + 1) * (Math.abs(pos1.getZ() - pos2.getZ()) + 1);
	}

	public static String coords() {
		return pos1.getX() + " " + pos1.getY() + " " + pos1.getZ() + " " + pos2.getX() + " " + pos2.getY() + " " + pos2.getZ();
	}

	/** Box covering both corners (inclusive). */
	public static void drawBox(BlockPos a, BlockPos b, int stroke, int fill) {
		AABB box = new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
				Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
		Gizmos.cuboid(box, GizmoStyle.strokeAndFill(stroke, 2.0f, fill));
	}

	private static void label(String text, BlockPos pos, int color) {
		Gizmos.billboardText(text, new Vec3(pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5),
				TextGizmo.Style.forColorAndCentered(color).withScale(1.2f)).setAlwaysOnTop();
	}

	/** Called every tick: A / B corners and the box between them. */
	public static void render() {
		if (pos1 != null) {
			Gizmos.cuboid(pos1, GizmoStyle.strokeAndFill(0xFFFF66CC, 2.0f, 0x30FF66CC));
			label("A", pos1, 0xFFFF66CC);
		}
		if (pos2 != null) {
			Gizmos.cuboid(pos2, GizmoStyle.strokeAndFill(0xFF66CCFF, 2.0f, 0x3066CCFF));
			label("B", pos2, 0xFF66CCFF);
		}
		if (complete()) drawBox(pos1, pos2, 0xFFC77DFF, 0x18A020F0);
	}
}
