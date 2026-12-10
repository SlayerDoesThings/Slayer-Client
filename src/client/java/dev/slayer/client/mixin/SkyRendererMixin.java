package dev.slayer.client.mixin;

import dev.slayer.client.module.Modules;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Time Changer + Sky Color: change how the sky is drawn (only on your screen). */
@Mixin(SkyRenderer.class)
public class SkyRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
	private void slayer$sky(ClientLevel level, float partialTick, Camera camera, SkyRenderState state, CallbackInfo ci) {
		if (Modules.TIME_CHANGER.isEnabled()) {
			float f = Modules.TIME_CHANGER.dayFraction();
			float angle = f * (float) (Math.PI * 2);
			state.sunAngle = angle;
			state.moonAngle = angle;
			state.starAngle = angle;
			boolean night = f > 0.3f && f < 0.7f;
			state.starBrightness = night ? 0.5f : 0f;
			state.skyColor = switch (Modules.TIME_CHANGER.time.index()) {
				case 1 -> new Vector3f(0.55f, 0.35f, 0.4f);
				case 2 -> new Vector3f(0.01f, 0.01f, 0.03f);
				case 3 -> new Vector3f(0.5f, 0.45f, 0.55f);
				default -> new Vector3f(0.47f, 0.65f, 1.0f);
			};
		}
		if (Modules.SKY_COLOR.isEnabled()) {
			float[] c = Modules.SKY_COLOR.rgb();
			state.skyColor = new Vector3f(c[0], c[1], c[2]);
		}
	}
}
