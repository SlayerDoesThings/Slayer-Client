package dev.slayer.client.module;

import dev.slayer.client.setting.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** One toggle in the Reliable Client menu. */
public abstract class Module {
	public final String id;
	public final String name;
	public final String description;
	/** Not final: Modules moves every "Auto ..." toggle into the Auto category after they're all made. */
	public Category category;
	public final List<Setting> settings = new ArrayList<>();

	/** Optional key you can bind in Options > Controls > Reliable Client. */
	public KeyMapping toggleKey;

	/** One-shot buttons (Heal, Feed) run once and never stay on. */
	protected boolean action = false;
	/** Saved to the config file and restored next launch. */
	protected boolean persistent = true;
	/** Needs Reliable Client on the server (always fine in singleplayer). */
	protected boolean serverSide = false;

	private boolean enabled;

	protected Module(String id, String name, String description, Category category) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.category = category;
	}

	protected <T extends Setting> T add(T setting) {
		settings.add(setting);
		return setting;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public boolean isAction() {
		return action;
	}

	public boolean isPersistent() {
		return persistent;
	}

	public boolean isServerSide() {
		return serverSide;
	}

	/** True when this is a server feature and the current server doesn't have Reliable Client. */
	/** Vanilla operator commands used on servers without Reliable Client (null = none). */
	protected String[] opOn, opOff;

	public boolean isLocked() {
		// God Powers / Tools: only for operators (or singleplayer with cheats on), never anywhere else
		if (category == Category.GOD) return !dev.slayer.client.SlayerClient.isOperator();
		return serverSide && !dev.slayer.client.SlayerClient.serverFeaturesAllowed() && !(opOn != null && dev.slayer.client.SlayerClient.isOperator());
	}

	/** Use vanilla operator commands instead of Reliable Client's own server code. */
	public boolean opMode() {
		return opOn != null && !dev.slayer.client.SlayerClient.serverFeaturesAllowed() && dev.slayer.client.SlayerClient.isOperator();
	}

	protected static void runAll(String[] cmds) {
		if (cmds != null) for (String c : cmds) OpCommands.send(c);
	}

	public void toggle() {
		setEnabled(!enabled);
	}

	public void setEnabled(boolean on) {
		if (on && isLocked() && category == Category.GOD) {
			dev.slayer.client.SlayerClient.chat("\u00a7c\u26a1 " + name + " is a God Power - you need operator (or cheats on in singleplayer).");
			return;
		}
		if (on && isLocked()) {
			dev.slayer.client.SlayerClient.chat("\u00a7c" + name + " only works in singleplayer, on servers with Reliable Client, or (for some toggles) on servers where you are an operator.");
			return;
		}
		if (action) {
			if (on) onEnable(Minecraft.getInstance());
			return;
		}
		if (on == enabled) return;
		enabled = on;
		if (on) onEnable(Minecraft.getInstance());
		else onDisable(Minecraft.getInstance());
	}

	/** Change state without running enable/disable logic (used when loading config / leaving a world). */
	public void setEnabledSilently(boolean on) {
		enabled = on;
	}

	public void onEnable(Minecraft mc) {
	}

	public void onDisable(Minecraft mc) {
	}

	/** Called every client tick while enabled. */
	public void onTick(Minecraft mc) {
	}
}
