package dev.slayer.client.module;

public enum Category {
	VISUAL("Visual", "✦"),
	MOVEMENT("Movement", "➤"),
	HUD("HUD", "▣"),
	UTILITY("Utility", "⚙"),
	/** Every "Auto ..." toggle in one place. */
	AUTO("Auto", "⟳"),
	SERVER("Server", "★"),
	WORLD("World", "☀"),
	BUILD("Build", "⌂"),
	/** Ore Miner, Block Miner, Excavator, Tunneller, Vein Miner, Tree Feller. */
	MINERS("Miners", "⛏"),
	/** Only unlocks when you're an operator (or have cheats on in singleplayer). */
	GOD("God Powers/Tools", "⚡", "God Powers");

	public final String title;
	public final String icon;
	/** Name for narrow places like the menu sidebar. */
	public final String shortTitle;

	Category(String title, String icon) {
		this(title, icon, title);
	}

	Category(String title, String icon, String shortTitle) {
		this.title = title;
		this.icon = icon;
		this.shortTitle = shortTitle;
	}
}
