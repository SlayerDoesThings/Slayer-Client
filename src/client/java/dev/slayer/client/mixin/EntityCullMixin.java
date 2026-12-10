package dev.slayer.client.mixin;

import dev.slayer.client.perf.Culling;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** FPS Boost: skip mobs that are hidden behind walls or too far away. */
@Mixin(EntityRenderDispatcher.class)
public class EntityCullMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
	private <E extends Entity> void reliable$cull(E entity, Frustum frustum, double camX, double camY, double camZ, float partialTick, CallbackInfoReturnable<Boolean> cir) {
		if (Culling.hideEntity(entity, camX, camY, camZ)) cir.setReturnValue(false);
	}
}
