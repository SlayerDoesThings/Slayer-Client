package dev.slayer.client.mixin;

import dev.slayer.client.module.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Scroll Zoom: the mouse wheel changes the zoom while the Zoom key is held. */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true, require = 0)
	private void slayer$scrollZoom(long window, double xOffset, double yOffset, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() == null && Modules.SCROLL_ZOOM.isEnabled() && Modules.ZOOM.isZooming() && yOffset != 0) {
			Modules.ZOOM.scroll(yOffset);
			ci.cancel();
		}
	}
}
