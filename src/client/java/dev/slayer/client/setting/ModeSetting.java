package dev.slayer.client.setting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** A setting you click through: left-click = next option, right-click = previous. */
public class ModeSetting extends Setting {
	private final Supplier<List<String>> options;
	public String value;

	public ModeSetting(String name, String value, Supplier<List<String>> options) {
		super(name);
		this.value = value;
		this.options = options;
	}

	public static ModeSetting of(String name, String... fixed) {
		List<String> list = List.of(fixed);
		return new ModeSetting(name, fixed.length > 0 ? fixed[0] : "", () -> list);
	}

	public List<String> options() {
		List<String> o = options.get();
		return o == null ? new ArrayList<>() : o;
	}

	public void cycle(int dir) {
		List<String> o = options();
		if (o.isEmpty()) {
			value = "";
			return;
		}
		int i = o.indexOf(value);
		i = i < 0 ? 0 : Math.floorMod(i + dir, o.size());
		value = o.get(i);
	}

	public int index() {
		return Math.max(0, options().indexOf(value));
	}

	public String display() {
		return value == null || value.isEmpty() ? "(none)" : value;
	}

	@Override
	public String save() {
		return value == null ? "" : value;
	}

	@Override
	public void load(String v) {
		value = v;
	}
}
