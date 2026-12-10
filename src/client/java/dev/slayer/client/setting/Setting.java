package dev.slayer.client.setting;

/** Base class for a module option shown when you right-click a module in the menu. */
public abstract class Setting {
	public final String name;

	protected Setting(String name) {
		this.name = name;
	}

	public abstract String save();

	public abstract void load(String value);
}
