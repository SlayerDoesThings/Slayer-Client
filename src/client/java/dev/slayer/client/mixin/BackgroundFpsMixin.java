package dev.slayer.client.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.slayer.client.perf.Culling;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** FPS Boost: low frame rate while you're tabbed out - your PC (and GPU fans) get a break. */
@Mixin(FramerateLimitTracker.class)
public class BackgroundFpsMixin {
	@Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true, require = 0)
	private void reliable$bg(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(Culling.limitFps(cir.getReturnValueI()));
	}
}
