package dev.slayer.client.tools;

import dev.slayer.client.module.Modules;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;

/**
 * Chest Sort: buttons next to chests, double chests, barrels, ender chests and shulker boxes.
 * Sort, Take All, Put All, Put Matching. Works like clicking the slots yourself.
 */
public final class ChestSort {
	private ChestSort() {
	}

	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!Modules.CHEST_SORT.isEnabled()) return;
			if (!(screen instanceof AbstractContainerScreen<?> cs)) return;
			AbstractContainerMenu menu = cs.getMenu();
			// your own inventory (E): a Sort button that also sorts the hotbar, and follows the recipe book
			if (screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
				var acc = (dev.slayer.client.mixin.ContainerScreenAccessor) cs;
				Button b = button(0, 0, 52, 14, "✦ Sort", "Sort your inventory and hotbar: weapons, tools and food go in the hotbar",
						() -> sortPlayer(mc, menu, 9, 36));
				Runnable place = () -> {
					int bx = acc.slayer$left() + acc.slayer$width() + 3;
					if (bx + 52 > screen.width) bx = acc.slayer$left() + acc.slayer$width() - 52;
					b.setX(bx);
					b.setY(bx > acc.slayer$left() + acc.slayer$width() ? acc.slayer$top() + 4 : acc.slayer$top() - 16);
				};
				place.run();
				Screens.getWidgets(screen).add(b);
				ScreenEvents.beforeTick(screen).register(s -> place.run());
				return;
			}
			int rows;
			int imageH;
			if (menu instanceof ChestMenu chest) {
				rows = chest.getRowCount();
				imageH = 114 + rows * 18;
			} else if (menu instanceof ShulkerBoxMenu) {
				rows = 3;
				imageH = 167;
			} else return;
			int left = (w - 176) / 2, top = (h - imageH) / 2;
			int bw = 62, bh = 14;
			// right of the chest, or on the left if the screen is too narrow
			int x = left + 176 + bw + 4 <= w ? left + 176 + 3 : Math.max(2, left - bw - 3);
			int y = top + 4;
			var widgets = Screens.getWidgets(screen);
			widgets.add(button(x, y, bw, bh, "✦ Sort", "Sort the chest: same items together, stacks merged", () -> sort(mc, menu, rows * 9)));
			widgets.add(button(x, y + bh + 2, bw, bh, "↓ Take All", "Move everything into your inventory", () -> takeAll(mc, menu, rows * 9)));
			widgets.add(button(x, y + 2 * (bh + 2), bw, bh, "↑ Put All", "Move your inventory into the chest (not the hotbar)", () -> putAll(mc, menu, rows * 9, false)));
			widgets.add(button(x, y + 3 * (bh + 2), bw, bh, "↑ Matching", "Only put in items the chest already has", () -> putAll(mc, menu, rows * 9, true)));
			widgets.add(button(x, y + 4 * (bh + 2), bw, bh, "✦ Sort Inv", "Sort your inventory and hotbar: weapons, tools and food go in the hotbar", () -> sortInventory(mc, menu, rows * 9)));
			// take only some things: the ⚙ button picks the filter
			Button take = button(x, y + 5 * (bh + 2), bw - 16, bh, takeLabel(), "Take only what the filter allows (change it with ⚙)",
					() -> takeFiltered(mc, menu, rows * 9));
			widgets.add(take);
			widgets.add(button(x + bw - 14, y + 5 * (bh + 2), 14, bh, "⚙", "Change what ↓ Take takes", () -> {
				filter = (filter + 1) % FILTERS.length;
				take.setMessage(Component.literal(takeLabel()));
			}));
		});
	}

	// =====================================================================
	// Take with a filter
	// =====================================================================

	private static final String[] FILTERS = {"Matching", "Valuables", "Ores", "Food", "Blocks", "Gear", "Like Hand"};
	private static int filter;

	private static String takeLabel() {
		return "↓ " + FILTERS[filter];
	}

	private static boolean allowed(Minecraft mc, ItemStack s) {
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		return switch (filter) {
			// things you already carry
			case 0 -> {
				var inv = mc.player.getInventory();
				for (int i = 0; i < 36; i++) if (ItemStack.isSameItemSameComponents(inv.getItem(i), s)) yield true;
				yield false;
			}
			case 1 -> id.contains("diamond") || id.contains("emerald") || id.contains("netherite") || id.contains("gold")
					|| id.equals("enchanted_book") || id.equals("totem_of_undying") || id.equals("elytra") || id.equals("enchanted_golden_apple")
					|| id.contains("ancient_debris") || id.equals("nether_star") || id.equals("heart_of_the_sea") || id.endsWith("_smithing_template")
					|| s.isEnchanted();
			case 2 -> id.contains("ore") || id.contains("ingot") || id.startsWith("raw_") || id.contains("nugget") || id.equals("diamond")
					|| id.equals("emerald") || id.equals("lapis_lazuli") || id.equals("redstone") || id.equals("coal") || id.equals("quartz")
					|| id.equals("netherite_scrap") || id.equals("amethyst_shard");
			case 3 -> s.has(net.minecraft.core.component.DataComponents.FOOD);
			case 4 -> s.getItem() instanceof net.minecraft.world.item.BlockItem;
			case 5 -> s.isDamageableItem();
			default -> !mc.player.getMainHandItem().isEmpty() && s.is(mc.player.getMainHandItem().getItem());
		};
	}

	public static void takeFiltered(Minecraft mc, AbstractContainerMenu menu, int size) {
		if (mc.player == null || mc.gameMode == null) return;
		for (int i = 0; i < size; i++) {
			ItemStack s = at(menu, i);
			if (!s.isEmpty() && allowed(mc, s)) click(mc, menu, i, ContainerInput.QUICK_MOVE);
		}
	}

	private static Button button(int x, int y, int w, int h, String text, String tip, Runnable run) {
		return Button.builder(Component.literal(text), b -> run.run()).bounds(x, y, w, h).tooltip(Tooltip.create(Component.literal(tip))).build();
	}

	private static void click(Minecraft mc, AbstractContainerMenu menu, int slot, ContainerInput input) {
		mc.gameMode.handleContainerInput(menu.containerId, slot, 0, input, mc.player);
	}

	private static ItemStack at(AbstractContainerMenu menu, int slot) {
		return menu.getSlot(slot).getItem();
	}

	/** Item order: by the game's own item order (groups blocks, tools, food...), then name, then count. */
	private static final Comparator<ItemStack> ORDER = Comparator
			.comparingInt((ItemStack s) -> BuiltInRegistries.ITEM.getId(s.getItem()))
			.thenComparing(s -> s.getHoverName().getString())
			.thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed());

	public static void sort(Minecraft mc, AbstractContainerMenu menu, int size) {
		sortRange(mc, menu, 0, size);
	}

	/** Your inventory + hotbar inside a chest screen = the 36 slots after the chest's (27 main, then 9 hotbar). */
	public static void sortInventory(Minecraft mc, AbstractContainerMenu menu, int size) {
		sortPlayer(mc, menu, size, size + 27);
	}

	/**
	 * Sorts your whole inventory including the hotbar. The hotbar is filled first, so weapons, tools
	 * and food end up there, then blocks and everything else in the inventory.
	 */
	public static void sortPlayer(Minecraft mc, AbstractContainerMenu menu, int mainStart, int hotbarStart) {
		int[] slots = new int[36];
		for (int i = 0; i < 9; i++) slots[i] = hotbarStart + i;
		for (int i = 0; i < 27; i++) slots[9 + i] = mainStart + i;
		sortSlots(mc, menu, slots, Comparator.comparingInt(ChestSort::hotbarRank).thenComparing(ORDER));
	}

	/** What deserves a hotbar spot most: weapons, tools, ranged, food, torches, blocks, the rest. */
	private static int hotbarRank(ItemStack s) {
		if (s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.world.item.Items.MACE)) return 0;
		if (s.is(net.minecraft.tags.ItemTags.AXES)) return 1;
		if (s.is(net.minecraft.tags.ItemTags.PICKAXES)) return 2;
		if (s.is(net.minecraft.tags.ItemTags.SHOVELS)) return 3;
		if (s.is(net.minecraft.world.item.Items.BOW) || s.is(net.minecraft.world.item.Items.CROSSBOW) || s.is(net.minecraft.world.item.Items.TRIDENT)) return 4;
		if (s.is(net.minecraft.tags.ItemTags.HOES)) return 5;
		if (s.has(net.minecraft.core.component.DataComponents.FOOD)) return 6;
		if (s.is(net.minecraft.world.item.Items.TORCH) || s.is(net.minecraft.world.item.Items.SOUL_TORCH) || s.is(net.minecraft.world.item.Items.WATER_BUCKET)) return 7;
		if (s.getItem() instanceof net.minecraft.world.item.BlockItem) return 8;
		return 9;
	}

	private static void sortRange(Minecraft mc, AbstractContainerMenu menu, int from, int to) {
		int[] slots = new int[to - from];
		for (int i = 0; i < slots.length; i++) slots[i] = from + i;
		sortSlots(mc, menu, slots, ORDER);
	}

	/** Sorts the items in these slots (in this order), merging part stacks first. Empty slots go last. */
	private static void sortSlots(Minecraft mc, AbstractContainerMenu menu, int[] slots, Comparator<ItemStack> order) {
		if (mc.player == null || mc.gameMode == null || !menu.getCarried().isEmpty()) return;
		int n = slots.length;
		// 1) merge part stacks of the same item
		for (int i = 0; i < n; i++) {
			ItemStack a = at(menu, slots[i]);
			if (a.isEmpty() || a.getCount() >= a.getMaxStackSize()) continue;
			for (int j = i + 1; j < n && at(menu, slots[i]).getCount() < at(menu, slots[i]).getMaxStackSize(); j++) {
				ItemStack b = at(menu, slots[j]);
				if (b.isEmpty() || !ItemStack.isSameItemSameComponents(at(menu, slots[i]), b)) continue;
				click(mc, menu, slots[j], ContainerInput.PICKUP);
				click(mc, menu, slots[i], ContainerInput.PICKUP);
				if (!menu.getCarried().isEmpty()) click(mc, menu, slots[j], ContainerInput.PICKUP);
			}
		}
		// 2) selection sort with swaps
		for (int t = 0; t < n; t++) {
			int best = -1;
			for (int k = t; k < n; k++) {
				ItemStack s = at(menu, slots[k]);
				if (s.isEmpty()) continue;
				if (best < 0 || order.compare(s, at(menu, slots[best])) < 0) best = k;
			}
			if (best < 0) break; // only empty slots left
			if (best == t) continue;
			ItemStack target = at(menu, slots[t]);
			if (!target.isEmpty() && ItemStack.isSameItemSameComponents(target, at(menu, slots[best]))) continue;
			click(mc, menu, slots[best], ContainerInput.PICKUP);
			click(mc, menu, slots[t], ContainerInput.PICKUP);
			if (!menu.getCarried().isEmpty()) click(mc, menu, slots[best], ContainerInput.PICKUP);
			if (!menu.getCarried().isEmpty()) return; // something went wrong - stop instead of making a mess
		}
	}

	public static void takeAll(Minecraft mc, AbstractContainerMenu menu, int size) {
		if (mc.player == null || mc.gameMode == null) return;
		for (int i = 0; i < size; i++) if (!at(menu, i).isEmpty()) click(mc, menu, i, ContainerInput.QUICK_MOVE);
	}

	public static void putAll(Minecraft mc, AbstractContainerMenu menu, int size, boolean matchingOnly) {
		if (mc.player == null || mc.gameMode == null) return;
		for (int i = size; i < size + 27; i++) {
			ItemStack s = at(menu, i);
			if (s.isEmpty()) continue;
			if (matchingOnly) {
				boolean has = false;
				for (int c = 0; c < size && !has; c++) has = ItemStack.isSameItemSameComponents(at(menu, c), s);
				if (!has) continue;
			}
			click(mc, menu, i, ContainerInput.QUICK_MOVE);
		}
	}
}
