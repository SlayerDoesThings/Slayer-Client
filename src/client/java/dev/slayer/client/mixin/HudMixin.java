package dev.slayer.client.mixin;

import dev.slayer.client.module.Modules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudMixin {
	/** NoRender: hides the pumpkin blur when wearing a carved pumpkin. */
	@Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true, require = 0)
	private void slayer$hidePumpkin(GuiGraphicsExtractor graphics, Identifier texture, float alpha, CallbackInfo ci) {
		if (Modules.NO_RENDER.hidePumpkin() && texture.getPath().contains("pumpkin")) ci.cancel();
	}

	/** Custom Crosshair: hide the vanilla one (ours is drawn by the Reliable HUD). */
	@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
	private void slayer$hideCrosshair(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (Modules.CROSSHAIR.isEnabled()) ci.cancel();
	}
}
