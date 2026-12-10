package dev.slayer.client.mixin;

import dev.slayer.client.perf.Culling;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** FPS Boost: cap how many particles can spawn in one tick (explosions, mob farms...). */
@Mixin(ParticleEngine.class)
public class ParticleCapMixin {
	@Inject(method = "tick", at = @At("HEAD"), require = 0)
	private void reliable$reset(CallbackInfo ci) {
		Culling.particleTick();
	}

	@Inject(method = "add", at = @At("HEAD"), cancellable = true, require = 0)
	private void reliable$cap(Particle particle, CallbackInfo ci) {
		if (Culling.dropParticle()) ci.cancel();
	}
}
