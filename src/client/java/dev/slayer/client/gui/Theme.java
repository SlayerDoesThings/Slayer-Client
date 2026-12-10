package dev.slayer.client.gui;

/** Purple & black palette used by the menu and HUD (ARGB). */
public final class Theme {
	// accent colours - changed by the HUD editor's "Accent" button (whole client recolours)
	public static int PURPLE = 0xFFA020F0;
	public static int PURPLE_LIGHT = 0xFFC77DFF;
	public static int PURPLE_DARK = 0xFF5A189A;
	public static int PURPLE_DEEP = 0xFF240046;

	public static final String[] ACCENT_NAMES = {"Purple", "Pink", "Blue", "Cyan", "Green", "Red", "Gold", "White"};
	private static final int[][] ACCENTS = {
			{0xFFA020F0, 0xFFC77DFF, 0xFF5A189A, 0xFF240046},
			{0xFFE0409A, 0xFFFF8CC8, 0xFF8A1E5C, 0xFF3A0A26},
			{0xFF3A6FF0, 0xFF8CB0FF, 0xFF1E3A8A, 0xFF0A163A},
			{0xFF20C8D8, 0xFF8AF0F8, 0xFF0E6E78, 0xFF06303A},
			{0xFF30C060, 0xFF8CF0A8, 0xFF16703A, 0xFF08301A},
			{0xFFE03A3A, 0xFFFF8C8C, 0xFF8A1E1E, 0xFF3A0A0A},
			{0xFFE0A020, 0xFFFFD27A, 0xFF8A5E10, 0xFF3A2806},
			{0xFFD0D0D8, 0xFFFFFFFF, 0xFF6A6A74, 0xFF2A2A30},
	};

	public static void setAccent(int index) {
		int[] a = ACCENTS[Math.floorMod(index, ACCENTS.length)];
		PURPLE = a[0];
		PURPLE_LIGHT = a[1];
		PURPLE_DARK = a[2];
		PURPLE_DEEP = a[3];
	}
	public static final int BLACK = 0xFF07050B;
	public static final int PANEL_BG = 0xE60C0812;
	public static final int ROW_HOVER = 0xFF1C1028;
	public static final int ROW_ON = 0xFF3C096C;
	public static final int TEXT = 0xFFFFFFFF;
	public static final int TEXT_DIM = 0xFF9A8FA8;
	public static final int SCREEN_TINT = 0xB0000000;

	private Theme() {
	}

	/** Purple that slowly pulses brighter/darker, for glowing borders. */
	public static int pulse(float speed) {
		double t = (Math.sin(System.currentTimeMillis() / 1000.0 * speed) + 1) / 2;
		return lerp(PURPLE_DARK, PURPLE_LIGHT, (float) t);
	}

	/** A purple wave that shifts along a list (used by the module list). */
	public static int wave(int index) {
		double t = (Math.sin(System.currentTimeMillis() / 600.0 - index * 0.45) + 1) / 2;
		return lerp(PURPLE_DARK, PURPLE_LIGHT, (float) t);
	}

	public static int lerp(int a, int b, float t) {
		int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
				| ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	public static int alpha(int color, int alpha) {
		return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
	}
}
