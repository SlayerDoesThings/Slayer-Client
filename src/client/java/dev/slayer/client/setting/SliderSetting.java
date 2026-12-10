package dev.slayer.client.setting;

public class SliderSetting extends Setting {
	public final double min, max, step;
	public double value;

	public SliderSetting(String name, double value, double min, double max, double step) {
		super(name);
		this.min = min;
		this.max = max;
		this.step = step;
		this.value = value;
	}

	/** Set from a 0..1 fraction of the slider bar, snapped to the step. */
	public void setFraction(double f) {
		f = Math.max(0, Math.min(1, f));
		double raw = min + (max - min) * f;
		value = Math.max(min, Math.min(max, Math.round(raw / step) * step));
	}

	public double fraction() {
		return (value - min) / (max - min);
	}

	public int intValue() {
		return (int) Math.round(value);
	}

	public String display() {
		return step >= 1 ? Integer.toString(intValue()) : String.format("%.1f", value);
	}

	@Override
	public String save() {
		return Double.toString(value);
	}

	@Override
	public void load(String v) {
		try {
			value = Math.max(min, Math.min(max, Double.parseDouble(v)));
		} catch (NumberFormatException ignored) {
		}
	}
}
