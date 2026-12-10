package dev.slayer.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.slayer.client.module.Modules;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectRendererMixin {
	/** NoRender: hides the fire overlay; Low Fire: moves it down. */
	@Inject(method = "submitFire", at = @At("HEAD"), cancellable = true, require = 0)
	private static void slayer$fireStart(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
		if (Modules.NO_RENDER.hideFire()) {
			ci.cancel();
			return;
		}
		if (Modules.LOW_FIRE.isEnabled()) {
			pose.pushPose();
			pose.translate(0f, (float) -Modules.LOW_FIRE.amount.value, 0f);
		}
	}

	@Inject(method = "submitFire", at = @At("RETURN"), require = 0)
	private static void slayer$fireEnd(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
		if (Modules.LOW_FIRE.isEnabled() && !Modules.NO_RENDER.hideFire()) pose.popPose();
	}
}
