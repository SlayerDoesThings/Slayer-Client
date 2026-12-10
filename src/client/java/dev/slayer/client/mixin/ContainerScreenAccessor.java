package dev.slayer.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Chest Sort needs to know where the inventory window is (it moves when the recipe book opens). */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("leftPos")
	int slayer$left();

	@Accessor("topPos")
	int slayer$top();

	@Accessor("imageWidth")
	int slayer$width();
}
