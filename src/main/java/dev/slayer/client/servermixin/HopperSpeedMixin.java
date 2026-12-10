package dev.slayer.client.servermixin;

import dev.slayer.client.ServerFeatures;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Faster Hoppers: hoppers normally wait 8 ticks between items (2.5 items / second).
 * With /slayer hoppers 2..8 the wait is divided by that number (8 = one item every tick).
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperSpeedMixin {
	@Shadow
	private int cooldownTime;

	@Inject(method = "setCooldown", at = @At("TAIL"))
	private void slayer$faster(int time, CallbackInfo ci) {
		int f = ServerFeatures.hopperSpeed;
		if (f > 1 && cooldownTime > 0) cooldownTime = Math.max(1, Math.round(cooldownTime / (float) f));
	}
}
