package dev.slayer.client.mixin;

import dev.slayer.client.gui.Theme;
import dev.slayer.client.module.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Shulker Preview: hovering a shulker box (or any item with contents) shows its slots. */
@Mixin(AbstractContainerScreen.class)
public abstract class ShulkerPreviewMixin {
	@Shadow
	protected Slot hoveredSlot;

	@Inject(method = "extractTooltip", at = @At("TAIL"))
	private void slayer$shulkerPreview(GuiGraphicsExtractor g, int mx, int my, CallbackInfo ci) {
		if (!Modules.SHULKER_PREVIEW.isEnabled() || hoveredSlot == null || !hoveredSlot.hasItem()) return;
		ItemStack st = hoveredSlot.getItem();
		var contents = st.get(DataComponents.CONTAINER);
		if (contents == null) return;
		List<ItemStack> items = contents.itemCopies().toList();
		if (items.stream().allMatch(ItemStack::isEmpty)) return;
		var mc = Minecraft.getInstance();
		int cols = 9, rows = Math.max(1, (items.size() + cols - 1) / cols);
		int w = cols * 18 + 6, h = rows * 18 + 6;
		int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
		int x = Math.min(mx + 12, sw - w - 2), y = my - h - 8;
		if (y < 2) y = Math.min(my + 16, sh - h - 2);
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.PURPLE);
		g.fill(x, y, x + w, y + h, 0xF0100818);
		for (int i = 0; i < items.size(); i++) {
			ItemStack it = items.get(i);
			int ix = x + 3 + (i % cols) * 18, iy = y + 3 + (i / cols) * 18;
			g.fill(ix, iy, ix + 16, iy + 16, 0x40FFFFFF);
			if (!it.isEmpty()) {
				g.item(it, ix, iy);
				g.itemDecorations(mc.font, it, ix, iy);
			}
		}
	}
}
