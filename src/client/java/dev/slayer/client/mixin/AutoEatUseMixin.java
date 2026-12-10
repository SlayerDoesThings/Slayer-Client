package dev.slayer.client.mixin;

import dev.slayer.client.module.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While Auto Eat is eating, holding "use" only eats: it never right-clicks the block or mob
 * you're looking at (so no crafting tables, chests, furnaces or villager trades pop open).
 */
@Mixin(Minecraft.class)
public abstract class AutoEatUseMixin {
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void slayer$onlyEat(CallbackInfo ci) {
		if (!Modules.AUTO_EAT.isEatingNow()) return;
		ci.cancel();
		Minecraft mc = (Minecraft) (Object) this;
		if (mc.player == null || mc.gameMode == null || mc.player.isUsingItem()) return;
		((MinecraftAccessor) mc).slayer$setRightClickDelay(4);
		mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
	}
}
