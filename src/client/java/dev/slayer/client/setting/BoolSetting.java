package dev.slayer.client.setting;

public class BoolSetting extends Setting {
	public boolean value;

	public BoolSetting(String name, boolean value) {
		super(name);
		this.value = value;
	}

	public void toggle() {
		value = !value;
	}

	@Override
	public String save() {
		return Boolean.toString(value);
	}

	@Override
	public void load(String v) {
		value = Boolean.parseBoolean(v);
	}
}
