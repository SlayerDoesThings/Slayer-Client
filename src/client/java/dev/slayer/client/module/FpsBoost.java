package dev.slayer.client.module;

import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.SliderSetting;

/**
 * FPS Boost - Reliable Client's own speed-ups (no extra mods needed):
 * skips drawing mobs and chests you can't see or that are far away, caps particle floods,
 * and drops the frame rate while the game is in the background.
 * Works with any other mod; the heavy lifting is in dev.slayer.client.perf.Culling.
 */
public class FpsBoost extends Module {
	public final BoolSetting entityCulling = add(new BoolSetting("Hide Mobs Behind Walls", true));
	public final SliderSetting entityDistance = add(new SliderSetting("Mob Draw Distance", 64, 16, 160, 8));
	public final BoolSetting blockEntityCulling = add(new BoolSetting("Hide Chests/Signs Behind Walls", true));
	public final SliderSetting blockEntityDistance = add(new SliderSetting("Chest/Sign Draw Distance", 48, 16, 128, 8));
	public final SliderSetting particleCap = add(new SliderSetting("Max New Particles per Tick", 300, 50, 2000, 50));
	public final BoolSetting backgroundFps = add(new BoolSetting("Low FPS In Background", true));
	public final SliderSetting backgroundLimit = add(new SliderSetting("Background FPS", 15, 5, 60, 5));

	FpsBoost() {
		super("fps_boost", "FPS Boost", "Built-in speed-ups: skips mobs, chests and signs you can't see, stops particle lag and saves power in the background", Category.VISUAL);
		setEnabledSilently(true); // on by default - your saved setting wins
	}
}
