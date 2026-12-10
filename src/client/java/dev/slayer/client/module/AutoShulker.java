package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Auto Shulker: items you pick (gold ingots, diamonds, ores...) are moved from your inventory
 * straight into a shulker box you carry - no placing it down.
 * Singleplayer: done on the game's own server. Op on a normal server: the shulker is rewritten with /item replace,
 * and the items are only taken out of your inventory once the shulker really has them (nothing can get lost).
 */
public class AutoShulker extends Module {
	static final String NONE = "(none)", VALUABLES = "Valuables (ingots, gems, ores)", ORES = "Ores & Raw Ores", INGOTS = "Ingots & Nuggets";

	static List<String> choices(boolean withNone) {
		List<String> l = new ArrayList<>();
		if (withNone) l.add(NONE);
		l.add(VALUABLES);
		l.add(ORES);
		l.add(INGOTS);
		List<String> items = new ArrayList<>();
		for (var key : BuiltInRegistries.ITEM.keySet()) {
			String id = key.getPath();
			if (id.equals("air") || id.endsWith("shulker_box")) continue;
			items.add(PlayerAi.pretty(id));
		}
		items.sort(String.CASE_INSENSITIVE_ORDER);
		l.addAll(items);
		return l;
	}

	public final ModeSetting item = add(new ModeSetting("Put In", VALUABLES, () -> choices(false)));
	public final ModeSetting item2 = add(new ModeSetting("Also Put In", NONE, () -> choices(true)));
	public final ModeSetting item3 = add(new ModeSetting("And Also", NONE, () -> choices(true)));
	public final SliderSetting keep = add(new SliderSetting("Keep In Inventory", 0, 0, 64, 1));
	public final BoolSetting onlyWhenFull = add(new BoolSetting("Only When Inventory Is Full", false));
	public final BoolSetting hotbar = add(new BoolSetting("Take From Hotbar Too", true));
	public final SliderSetting delay = add(new SliderSetting("Delay (ticks)", 10, 1, 40, 1));

	private int timer;
	// op mode: waiting for the server to confirm the new shulker before taking the items out
	private Pending pending;

	private record Pending(int shulkerSlot, ItemContainerContents expect, List<int[]> removals, long at) {
	}

	public AutoShulker() {
		super("auto_shulker", "Auto Shulker", "Puts the items you pick (gold ingots, diamonds...) into a shulker box in your inventory", Category.AUTO);
		this.serverSide = true;
		this.opOn = new String[0];
	}

	@Override
	public void onEnable(Minecraft mc) {
		pending = null;
		timer = 0;
	}

	// ------------------------------------------------------------------ which items

	private static boolean matches(String choice, ItemStack s) {
		if (choice == null || choice.equals(NONE) || s.isEmpty()) return false;
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		return switch (choice) {
			case VALUABLES -> isIngotLike(id) || isOre(id) || id.equals("diamond") || id.equals("emerald") || id.equals("lapis_lazuli")
					|| id.equals("netherite_scrap") || id.equals("ancient_debris") || id.equals("quartz") || id.equals("amethyst_shard")
					|| id.equals("redstone") || id.equals("coal") || isMaterialBlock(id);
			case ORES -> isOre(id) || id.startsWith("raw_") || id.equals("ancient_debris");
			case INGOTS -> isIngotLike(id);
			default -> id.equals(choice.toLowerCase(Locale.ROOT).replace(' ', '_'));
		};
	}

	private static boolean isOre(String id) {
		return id.endsWith("_ore") || id.equals("ancient_debris");
	}

	private static boolean isIngotLike(String id) {
		return id.endsWith("_ingot") || id.endsWith("_nugget") || (id.startsWith("raw_") && !id.endsWith("_block"));
	}

	private static boolean isMaterialBlock(String id) {
		return id.equals("iron_block") || id.equals("gold_block") || id.equals("diamond_block") || id.equals("emerald_block")
				|| id.equals("netherite_block") || id.equals("coal_block") || id.equals("redstone_block") || id.equals("lapis_block")
				|| id.equals("copper_block") || id.startsWith("raw_") && id.endsWith("_block");
	}

	private Predicate<ItemStack> wanted() {
		String a = item.value, b = item2.value, c = item3.value;
		return s -> !s.isEmpty() && s.getItem().canFitInsideContainerItems() && !isShulker(s) && (matches(a, s) || matches(b, s) || matches(c, s));
	}

	static boolean isShulker(ItemStack s) {
		return s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
	}

	// ------------------------------------------------------------------ the plan (same for singleplayer and op)

	/** What to do: new contents for one shulker, and how many to take from which slots. */
	record Plan(int shulkerSlot, NonNullList<ItemStack> contents, List<int[]> takes, int moved) {
	}

	/** Works out how much fits. Doesn't change the inventory. */
	static Plan plan(Inventory inv, Predicate<ItemStack> want, int keep, boolean useHotbar) {
		int first = useHotbar ? 0 : 9;
		for (int sh = 0; sh < 36; sh++) {
			ItemStack box = inv.getItem(sh);
			if (!isShulker(box) || box.getCount() != 1) continue;
			NonNullList<ItemStack> contents = NonNullList.withSize(27, ItemStack.EMPTY);
			box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(contents);
			List<int[]> takes = new ArrayList<>();
			int movedTotal = 0;
			// how many of each kind you have, so "Keep In Inventory" can leave some
			java.util.Map<String, Integer> have = new java.util.HashMap<>();
			for (int i = 0; i < 36; i++) {
				ItemStack s = inv.getItem(i);
				if (want.test(s)) have.merge(kind(s), s.getCount(), Integer::sum);
			}
			for (int i = 35; i >= first; i--) {
				if (i == sh) continue;
				ItemStack s = inv.getItem(i);
				if (!want.test(s)) continue;
				int allowed = Math.min(s.getCount(), have.getOrDefault(kind(s), 0) - keep);
				if (allowed <= 0) continue;
				int put = insert(contents, s, allowed);
				if (put > 0) {
					takes.add(new int[]{i, put});
					have.merge(kind(s), -put, Integer::sum);
					movedTotal += put;
				}
			}
			if (movedTotal > 0) return new Plan(sh, contents, takes, movedTotal);
		}
		return null;
	}

	private static String kind(ItemStack s) {
		return BuiltInRegistries.ITEM.getKey(s.getItem()) + "#" + s.getComponentsPatch().hashCode();
	}

	/** Puts up to {@code amount} of {@code s} into the 27 slots: first onto matching stacks, then into empty slots. */
	private static int insert(NonNullList<ItemStack> slots, ItemStack s, int amount) {
		int left = amount;
		for (int i = 0; i < slots.size() && left > 0; i++) {
			ItemStack t = slots.get(i);
			if (t.isEmpty() || !ItemStack.isSameItemSameComponents(t, s)) continue;
			int room = t.getMaxStackSize() - t.getCount();
			int n = Math.min(room, left);
			if (n > 0) {
				t.grow(n);
				left -= n;
			}
		}
		for (int i = 0; i < slots.size() && left > 0; i++) {
			if (!slots.get(i).isEmpty()) continue;
			int n = Math.min(s.getMaxStackSize(), left);
			slots.set(i, s.copyWithCount(n));
			left -= n;
		}
		return amount - left;
	}

	// ------------------------------------------------------------------ running it

	@Override
	public void onTick(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || isLocked()) return;
		if (mc.gui.screen() != null && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return;

		if (pending != null) {
			confirmPending(mc);
			return;
		}
		if (++timer < delay.intValue()) return;
		timer = 0;

		Inventory inv = p.getInventory();
		if (onlyWhenFull.value) {
			boolean full = true;
			for (int i = 0; i < 36; i++) if (inv.getItem(i).isEmpty()) full = false;
			if (!full) return;
		}
		Predicate<ItemStack> want = wanted();
		int keepN = keep.intValue();
		boolean useHotbar = hotbar.value;

		var sp = mc.getSingleplayerServer();
		if (sp != null) {
			UUID id = p.getUUID();
			sp.execute(() -> {
				var spl = sp.getPlayerList().getPlayer(id);
				if (spl == null) return;
				Inventory sinv = spl.getInventory();
				Plan plan = plan(sinv, want, keepN, useHotbar);
				if (plan == null) return;
				sinv.getItem(plan.shulkerSlot()).set(DataComponents.CONTAINER, ItemContainerContents.fromItems(plan.contents()));
				for (int[] t : plan.takes()) sinv.getItem(t[0]).shrink(t[1]);
				sinv.setChanged();
				int moved = plan.moved();
				mc.execute(() -> notify(mc, moved));
			});
			return;
		}

		// op on a normal server
		Plan plan = plan(inv, want, keepN, useHotbar);
		if (plan == null) return;
		ItemStack newBox = inv.getItem(plan.shulkerSlot()).copy();
		ItemContainerContents expect = ItemContainerContents.fromItems(plan.contents());
		newBox.set(DataComponents.CONTAINER, expect);
		String arg = itemArgument(mc, newBox);
		if (arg == null || arg.length() > 30000) {
			if (p.tickCount % 100 == 0) SlayerClient.chat("§cAuto Shulker: that shulker is too full of fancy items to rewrite with commands");
			return;
		}
		OpCommands.send("item replace entity @s container." + plan.shulkerSlot() + " with " + arg);
		pending = new Pending(plan.shulkerSlot(), expect, plan.takes(), System.currentTimeMillis());
	}

	/** Op mode, step 2: the shulker now really holds the items -> take them out of the inventory. */
	private void confirmPending(Minecraft mc) {
		Inventory inv = mc.player.getInventory();
		ItemStack box = inv.getItem(pending.shulkerSlot());
		ItemContainerContents now = box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
		if (isShulker(box) && now.equals(pending.expect())) {
			int moved = 0;
			for (int[] t : pending.removals()) {
				ItemStack s = inv.getItem(t[0]);
				int left = s.getCount() - t[1];
				if (left <= 0) {
					OpCommands.send("item replace entity @s container." + t[0] + " with minecraft:air");
				} else {
					String arg = itemArgument(mc, s.copyWithCount(1));
					if (arg != null) OpCommands.send("item replace entity @s container." + t[0] + " with " + arg + " " + left);
				}
				moved += t[1];
			}
			pending = null;
			timer = -10; // give the server a moment to send the inventory back
			notify(mc, moved);
		} else if (System.currentTimeMillis() - pending.at() > 3000) {
			// the server didn't take the new shulker: nothing was taken out, so nothing is lost
			pending = null;
			timer = -40;
		}
	}

	private void notify(Minecraft mc, int moved) {
		mc.gui.hud.setOverlayMessage(Component.literal("§5▣ §fAuto Shulker: §d" + moved + "§f items put in your shulker"), false);
	}

	/** An item with all its data, written the way /item and /give understand it: id[component=value,...] */
	static String itemArgument(Minecraft mc, ItemStack stack) {
		try {
			var ops = RegistryOps.create(NbtOps.INSTANCE, mc.level.registryAccess());
			var tag = ItemStack.CODEC.encodeStart(ops, stack).result().orElse(null);
			if (!(tag instanceof CompoundTag ct)) return null;
			String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			StringBuilder b = new StringBuilder(id);
			if (ct.get("components") instanceof CompoundTag comps && !comps.keySet().isEmpty()) {
				b.append('[');
				boolean firstC = true;
				for (String k : comps.keySet()) {
					if (!firstC) b.append(',');
					firstC = false;
					if (k.startsWith("!")) b.append(k);
					else b.append(k).append('=').append(comps.get(k));
				}
				b.append(']');
			}
			return b.toString();
		} catch (Exception e) {
			return null;
		}
	}
}
