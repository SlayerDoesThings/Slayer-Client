package dev.slayer.client.mixin;

import dev.slayer.client.perf.Culling;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** FPS Boost: skip chests, signs, banners, heads... that are hidden or far away. */
@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityCullMixin {
	@Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
	private <E extends BlockEntity, S extends BlockEntityRenderState> void reliable$cull(E be, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling, boolean outline, CallbackInfoReturnable<S> cir) {
		if (crumbling == null && Culling.hideBlockEntity(be)) cir.setReturnValue(null);
	}
}
