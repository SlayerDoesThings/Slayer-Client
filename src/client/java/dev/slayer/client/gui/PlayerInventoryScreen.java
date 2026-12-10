package dev.slayer.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.slayer.client.SlayerClient;
import dev.slayer.client.hud.Toasts;
import dev.slayer.client.module.OpCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * See another player's inventory, armour and ender chest (operators), and take things out.
 * Reads them with /data get (the answer is caught from chat and hidden), moves items with /item replace.
 * Left-click = take it, right-click = copy it (they keep theirs).
 */
public class PlayerInventoryScreen extends Screen {
	private static final String[] ARMOR = {"head", "chest", "legs", "feet"};

	private final Screen parent;
	private final String target;
	private final ItemStack[] inv = new ItemStack[36];
	private final ItemStack[] armor = new ItemStack[4];
	private ItemStack offhand = ItemStack.EMPTY;
	private final ItemStack[] ender = new ItemStack[27];
	private boolean showEnder, loaded;
	private int refreshIn, waitTicks;
	private String status = "Loading...";
	private final List<Object[]> hits = new ArrayList<>();

	/** The answers we're waiting for, in order: "inv", "equip", "ender". */
	private static final ArrayDeque<String> WAITING = new ArrayDeque<>();
	private static PlayerInventoryScreen open;

	public PlayerInventoryScreen(Screen parent, String target) {
		super(Component.literal("Inventory of " + target));
		this.parent = parent;
		this.target = target;
		clearAll();
	}

	private void clearAll() {
		java.util.Arrays.fill(inv, ItemStack.EMPTY);
		java.util.Arrays.fill(armor, ItemStack.EMPTY);
		java.util.Arrays.fill(ender, ItemStack.EMPTY);
		offhand = ItemStack.EMPTY;
	}

	@Override
	protected void init() {
		open = this;
		if (!loaded) request();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		open = null;
		WAITING.clear();
		if (minecraft != null) minecraft.gui.setScreen(parent);
	}

	private void request() {
		var sp = minecraft.getSingleplayerServer();
		if (sp != null) {
			readFromWorld(sp);
			return;
		}
		if (!SlayerClient.isOperator()) {
			status = "\u00a7cYou need operator for this";
			return;
		}
		waitTicks = 60;
		status = "\u00a77Asking the server...";
		WAITING.clear();
		WAITING.add("inv");
		WAITING.add("equip");
		WAITING.add("ender");
		OpCommands.send("data get entity " + target + " Inventory");
		OpCommands.send("data get entity " + target + " equipment");
		OpCommands.send("data get entity " + target + " EnderItems");
	}

	// =====================================================================
	// Catching the /data answers from chat (SlayerClient calls this for every chat message)
	// =====================================================================

	/** Returns true if the message was one of our answers (then it's hidden from chat). */
	public static boolean capture(String text) {
		PlayerInventoryScreen s = open;
		if (s == null || WAITING.isEmpty()) return false;
		// "<name> has the following entity data: [...]" (the name can have a team prefix in front)
		String marker = " has the following entity data: ";
		int at = text.indexOf(marker);
		if (at > 0 && text.substring(0, at).contains(s.target)) {
			String kind = WAITING.poll();
			try {
				s.read(kind, text.substring(at + marker.length()));
				s.loaded = true;
				s.status = "";
			} catch (Exception e) {
				s.status = "§cCouldn't read " + kind + " (" + e.getClass().getSimpleName() + ")";
			}
			return true;
		}
		// empty ender chest / no armour gives an error instead of data
		if (text.startsWith("Found no elements matching") || text.startsWith("No entity was found") || text.startsWith("No player was found")) {
			String kind = WAITING.poll();
			if (text.startsWith("No ")) s.status = "§c" + s.target + " isn't online";
			else s.loaded = true;
			if ("inv".equals(kind)) java.util.Arrays.fill(s.inv, ItemStack.EMPTY);
			if ("ender".equals(kind)) java.util.Arrays.fill(s.ender, ItemStack.EMPTY);
			if ("equip".equals(kind)) {
				java.util.Arrays.fill(s.armor, ItemStack.EMPTY);
				s.offhand = ItemStack.EMPTY;
			}
			return true;
		}
		return false;
	}

	private void read(String kind, String snbt) throws Exception {
		var ops = RegistryOps.create(NbtOps.INSTANCE, Minecraft.getInstance().level.registryAccess());
		CompoundTag wrap = TagParser.parseCompoundFully("{v:" + snbt + "}");
		switch (kind) {
			case "inv" -> {
				java.util.Arrays.fill(inv, ItemStack.EMPTY);
				ListTag list = wrap.getListOrEmpty("v");
				for (int i = 0; i < list.size(); i++) {
					if (!(list.get(i) instanceof CompoundTag ct)) continue;
					int slot = ct.getByteOr("Slot", (byte) -1);
					if (slot < 0 || slot >= 36) continue;
					inv[slot] = ItemStack.CODEC.parse(ops, ct).result().orElse(ItemStack.EMPTY);
				}
			}
			case "ender" -> {
				java.util.Arrays.fill(ender, ItemStack.EMPTY);
				ListTag list = wrap.getListOrEmpty("v");
				for (int i = 0; i < list.size(); i++) {
					if (!(list.get(i) instanceof CompoundTag ct)) continue;
					int slot = ct.getByteOr("Slot", (byte) -1);
					if (slot < 0 || slot >= 27) continue;
					ender[slot] = ItemStack.CODEC.parse(ops, ct).result().orElse(ItemStack.EMPTY);
				}
			}
			default -> {
				CompoundTag eq = wrap.getCompoundOrEmpty("v");
				for (int i = 0; i < 4; i++) {
					CompoundTag ct = eq.getCompoundOrEmpty(ARMOR[i]);
					armor[i] = ct.isEmpty() ? ItemStack.EMPTY : ItemStack.CODEC.parse(ops, ct).result().orElse(ItemStack.EMPTY);
				}
				CompoundTag off = eq.getCompoundOrEmpty("offhand");
				offhand = off.isEmpty() ? ItemStack.EMPTY : ItemStack.CODEC.parse(ops, off).result().orElse(ItemStack.EMPTY);
			}
		}
	}

	// =====================================================================
	// Singleplayer / LAN: read and move items straight on your own world (no commands, no cheats needed)
	// =====================================================================

	private void readFromWorld(net.minecraft.server.MinecraftServer sp) {
		sp.execute(() -> {
			var t = sp.getPlayerList().getPlayerByName(target);
			ItemStack[] i2 = new ItemStack[36], a2 = new ItemStack[4], e2 = new ItemStack[27];
			ItemStack off2;
			if (t == null) {
				minecraft.execute(() -> status = "\u00a7c" + target + " isn't online");
				return;
			}
			for (int i = 0; i < 36; i++) i2[i] = t.getInventory().getItem(i).copy();
			for (int i = 0; i < 4; i++) a2[i] = t.getItemBySlot(armorSlot(i)).copy();
			off2 = t.getOffhandItem().copy();
			for (int i = 0; i < 27; i++) e2[i] = t.getEnderChestInventory().getItem(i).copy();
			minecraft.execute(() -> {
				System.arraycopy(i2, 0, inv, 0, 36);
				System.arraycopy(a2, 0, armor, 0, 4);
				System.arraycopy(e2, 0, ender, 0, 27);
				offhand = off2;
				loaded = true;
				status = "";
			});
		});
	}

	private static net.minecraft.world.entity.EquipmentSlot armorSlot(int i) {
		return switch (i) {
			case 0 -> net.minecraft.world.entity.EquipmentSlot.HEAD;
			case 1 -> net.minecraft.world.entity.EquipmentSlot.CHEST;
			case 2 -> net.minecraft.world.entity.EquipmentSlot.LEGS;
			default -> net.minecraft.world.entity.EquipmentSlot.FEET;
		};
	}

	/** Moves (or copies) one stack from them to you on your own world. */
	private void moveInWorld(net.minecraft.server.MinecraftServer sp, String theirSlot, boolean copyOnly) {
		String me = minecraft.player.getName().getString();
		sp.execute(() -> {
			var t = sp.getPlayerList().getPlayerByName(target);
			var m = sp.getPlayerList().getPlayerByName(me);
			if (t == null || m == null) return;
			ItemStack st;
			Runnable clear;
			if (theirSlot.startsWith("container.")) {
				int n = Integer.parseInt(theirSlot.substring(10));
				st = t.getInventory().getItem(n);
				clear = () -> t.getInventory().setItem(n, ItemStack.EMPTY);
			} else if (theirSlot.startsWith("enderchest.")) {
				int n = Integer.parseInt(theirSlot.substring(11));
				st = t.getEnderChestInventory().getItem(n);
				clear = () -> t.getEnderChestInventory().setItem(n, ItemStack.EMPTY);
			} else if (theirSlot.equals("weapon.offhand")) {
				st = t.getOffhandItem();
				clear = () -> t.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			} else {
				int a = java.util.Arrays.asList(ARMOR).indexOf(theirSlot.substring(6));
				var slot = armorSlot(Math.max(0, a));
				st = t.getItemBySlot(slot);
				clear = () -> t.setItemSlot(slot, ItemStack.EMPTY);
			}
			if (st.isEmpty()) return;
			ItemStack give = st.copy();
			boolean all = m.getInventory().add(give);
			// whatever didn't fit in your inventory stays with them (nothing gets lost)
			if (!copyOnly && t != m) {
				if (all) clear.run();
				else st.setCount(give.getCount());
			}
			t.inventoryMenu.broadcastChanges();
			m.inventoryMenu.broadcastChanges();
		});
	}

	// =====================================================================
	// Taking
	// =====================================================================

	/** First empty slot in YOUR inventory (container.0-35), or -1. */
	private int myFreeSlot() {
		var mine = minecraft.player.getInventory();
		for (int i = 0; i < 36; i++) if (mine.getItem(i).isEmpty()) return i;
		return -1;
	}

	private boolean take(String theirSlot, ItemStack shown, boolean copyOnly) {
		if (shown.isEmpty()) return false;
		var sp = minecraft.getSingleplayerServer();
		if (sp != null) {
			moveInWorld(sp, theirSlot, copyOnly);
			refreshIn = 4;
			return true;
		}
		int free = myFreeSlot();
		if (free < 0) {
			status = "§cYour inventory is full";
			return false;
		}
		OpCommands.send("item replace entity @s container." + free + " from entity " + target + " " + theirSlot);
		if (!copyOnly) OpCommands.send("item replace entity " + target + " " + theirSlot + " with minecraft:air");
		// show it right away, the real data comes with the refresh
		minecraft.player.getInventory().setItem(free, shown.copy());
		refreshIn = 6;
		return true;
	}

	private void takeAll() {
		int n = 0;
		for (int i = 0; i < 36; i++) if (take("container." + i, inv[i], false)) { inv[i] = ItemStack.EMPTY; n++; }
		for (int i = 0; i < 4; i++) if (take("armor." + ARMOR[i], armor[i], false)) { armor[i] = ItemStack.EMPTY; n++; }
		if (take("weapon.offhand", offhand, false)) { offhand = ItemStack.EMPTY; n++; }
		SlayerClient.toast("Player Inventory", "Took " + n + " stacks from " + target, Toasts.Kind.ON);
	}

	private void takeAllEnder() {
		int n = 0;
		for (int i = 0; i < 27; i++) if (take("enderchest." + i, ender[i], false)) { ender[i] = ItemStack.EMPTY; n++; }
		SlayerClient.toast("Player Inventory", "Took " + n + " stacks from " + target + "'s ender chest", Toasts.Kind.ON);
	}

	// =====================================================================
	// Giving: your items into their inventory (or ender chest)
	// =====================================================================

	/** Their first empty slot for what's on screen: "container.N" / "enderchest.N", or null. */
	private String theirFreeSlot() {
		if (showEnder) {
			for (int i = 0; i < 27; i++) if (ender[i].isEmpty()) return "enderchest." + i;
			return null;
		}
		for (int i = 9; i < 36; i++) if (inv[i].isEmpty()) return "container." + i;
		for (int i = 0; i < 9; i++) if (inv[i].isEmpty()) return "container." + i;
		return null;
	}

	private void give(int mySlot, boolean copyOnly) {
		ItemStack mine = minecraft.player.getInventory().getItem(mySlot);
		if (mine.isEmpty()) return;
		if (!loaded) {
			status = "§eWait until their items have loaded";
			return;
		}
		String to = theirFreeSlot();
		if (to == null) {
			status = "§c" + target + (showEnder ? "'s ender chest is full" : "'s inventory is full");
			return;
		}
		ItemStack shown = mine.copy();
		var sp = minecraft.getSingleplayerServer();
		if (sp != null) {
			String me = minecraft.player.getName().getString();
			sp.execute(() -> {
				var t = sp.getPlayerList().getPlayerByName(target);
				var m = sp.getPlayerList().getPlayerByName(me);
				if (t == null || m == null) return;
				ItemStack st = m.getInventory().getItem(mySlot);
				if (st.isEmpty()) return;
				int n = Integer.parseInt(to.substring(to.indexOf('.') + 1));
				if (to.startsWith("enderchest.")) t.getEnderChestInventory().setItem(n, st.copy());
				else t.getInventory().setItem(n, st.copy());
				if (!copyOnly && t != m) m.getInventory().setItem(mySlot, ItemStack.EMPTY);
				t.inventoryMenu.broadcastChanges();
				m.inventoryMenu.broadcastChanges();
			});
		} else {
			OpCommands.send("item replace entity " + target + " " + to + " from entity @s container." + mySlot);
			if (!copyOnly) OpCommands.send("item replace entity @s container." + mySlot + " with minecraft:air");
		}
		// show it right away, the real data comes with the refresh
		int n = Integer.parseInt(to.substring(to.indexOf('.') + 1));
		if (to.startsWith("enderchest.")) ender[n] = shown;
		else inv[n] = shown;
		if (!copyOnly) minecraft.player.getInventory().setItem(mySlot, ItemStack.EMPTY);
		refreshIn = 6;
	}

	@Override
	public void tick() {
		if (refreshIn > 0 && --refreshIn == 0) request();
		// the server never answered: tell why instead of loading forever
		if (waitTicks > 0 && --waitTicks == 0 && !WAITING.isEmpty()) {
			WAITING.clear();
			status = "\u00a7cNo answer - turn on command feedback: /gamerule send_command_feedback true";
		}
	}

	// =====================================================================
	// Drawing
	// =====================================================================

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		hits.clear();
		g.fill(0, 0, width, height, 0x90000000);
		int ww = 9 * 20 + 70, wh = 4 * 20 + 92 + 4 * 20 + 22, x0 = (width - ww) / 2, y0 = Math.max(4, (height - wh) / 2);
		g.fill(x0 - 1, y0 - 1, x0 + ww + 1, y0 + wh + 1, Theme.pulse(1.6f));
		g.fill(x0, y0, x0 + ww, y0 + wh, 0xF2090610);
		g.fillGradient(x0, y0, x0 + ww, y0 + 20, 0xFF2A0A4A, 0xFF12061F);
		g.text(font, "✦ " + target + (showEnder ? " • Ender Chest" : " • Inventory"), x0 + 6, y0 + 6, Theme.PURPLE_LIGHT, true);

		ItemStack hovered = ItemStack.EMPTY;
		int gx = x0 + 8, gy = y0 + 26;
		if (!showEnder) {
			// armour + offhand on the left
			for (int i = 0; i < 4; i++) hovered = slot(g, gx, gy + i * 20, armor[i], "armor." + ARMOR[i], mx, my, hovered, i, -2);
			hovered = slot(g, gx, gy + 4 * 20 + 4, offhand, "weapon.offhand", mx, my, hovered, 0, -3);
			// main inventory (3 rows) + hotbar
			int ix = gx + 30;
			for (int r = 0; r < 3; r++)
				for (int c = 0; c < 9; c++) hovered = slot(g, ix + c * 20, gy + r * 20, inv[9 + r * 9 + c], "container." + (9 + r * 9 + c), mx, my, hovered, 9 + r * 9 + c, -1);
			for (int c = 0; c < 9; c++) hovered = slot(g, ix + c * 20, gy + 3 * 20 + 6, inv[c], "container." + c, mx, my, hovered, c, -1);
		} else {
			int ix = gx + 30;
			for (int r = 0; r < 3; r++)
				for (int c = 0; c < 9; c++) hovered = slot(g, ix + c * 20, gy + r * 20, ender[r * 9 + c], "enderchest." + (r * 9 + c), mx, my, hovered, r * 9 + c, -4);
		}

		// your inventory (click to put it in theirs)
		int my0 = gy + 4 * 20 + 18;
		g.text(font, "§dYou §7- click to put it in " + (showEnder ? "their ender chest" : "their inventory"), gx, my0 - 11, 0xFFFFFFFF, false);
		var mine = minecraft.player.getInventory();
		int ix2 = gx + 30;
		for (int r = 0; r < 3; r++)
			for (int c = 0; c < 9; c++) hovered = mySlot(g, ix2 + c * 20, my0 + r * 20, mine.getItem(9 + r * 9 + c), 9 + r * 9 + c, mx, my, hovered);
		for (int c = 0; c < 9; c++) hovered = mySlot(g, ix2 + c * 20, my0 + 3 * 20 + 4, mine.getItem(c), c, mx, my, hovered);

		// buttons
		int by = y0 + wh - 40;
		int bx = x0 + 8;
		bx = button(g, bx, by, showEnder ? "Inventory" : "Ender Chest", mx, my, () -> showEnder = !showEnder);
		bx = button(g, bx, by, "Take All", mx, my, () -> {
			if (showEnder) takeAllEnder();
			else takeAll();
		});
		bx = button(g, bx, by, "Refresh", mx, my, this::request);
		button(g, bx, by, "Done", mx, my, this::onClose);
		String help = status.isEmpty() ? "§7Left-click: move  •  Right-click: copy (both keep it)" : status;
		g.text(font, help, x0 + 8, y0 + wh - 16, 0xFFFFFFFF, false);
		if (!hovered.isEmpty()) g.setTooltipForNextFrame(font, hovered, mx, my);
	}

	/** kind: -1 inventory, -2 armour, -3 offhand, -4 ender chest. */
	private ItemStack slot(GuiGraphicsExtractor g, int x, int y, ItemStack st, String theirSlot, int mx, int my, ItemStack hovered, int index, int kind) {
		boolean hover = mx >= x && mx < x + 18 && my >= y && my < y + 18;
		g.fill(x, y, x + 18, y + 18, hover ? 0xFF3A2456 : 0xFF1A1226);
		g.outline(x, y, 18, 18, 0xFF3A2A50);
		if (!st.isEmpty()) {
			g.item(st, x + 1, y + 1);
			g.itemDecorations(font, st, x + 1, y + 1);
		}
		hits.add(new Object[]{x, y, 18, 18, (java.util.function.Consumer<Boolean>) copy -> {
			if (take(theirSlot, st, copy) && !copy) {
				switch (kind) {
					case -2 -> armor[index] = ItemStack.EMPTY;
					case -3 -> offhand = ItemStack.EMPTY;
					case -4 -> ender[index] = ItemStack.EMPTY;
					default -> inv[index] = ItemStack.EMPTY;
				}
			}
		}});
		return hover && !st.isEmpty() ? st : hovered;
	}

	/** One of YOUR slots: left-click gives it to them, right-click gives them a copy. */
	private ItemStack mySlot(GuiGraphicsExtractor g, int x, int y, ItemStack st, int index, int mx, int my, ItemStack hovered) {
		boolean hover = mx >= x && mx < x + 18 && my >= y && my < y + 18;
		g.fill(x, y, x + 18, y + 18, hover ? 0xFF24365A : 0xFF121A2A);
		g.outline(x, y, 18, 18, 0xFF2A3A55);
		if (!st.isEmpty()) {
			g.item(st, x + 1, y + 1);
			g.itemDecorations(font, st, x + 1, y + 1);
		}
		hits.add(new Object[]{x, y, 18, 18, (java.util.function.Consumer<Boolean>) copy -> give(index, copy)});
		return hover && !st.isEmpty() ? st : hovered;
	}

	private int button(GuiGraphicsExtractor g, int x, int y, String text, int mx, int my, Runnable run) {
		int w = font.width(text) + 12;
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
		g.fill(x, y, x + w, y + 16, hover ? Theme.PURPLE_DARK : 0xFF1A1226);
		g.outline(x, y, w, 16, hover ? Theme.PURPLE_LIGHT : 0xFF3A2A50);
		g.text(font, text, x + 6, y + 4, Theme.TEXT, false);
		hits.add(new Object[]{x, y, w, 16, (java.util.function.Consumer<Boolean>) c -> run.run()});
		return x + w + 4;
	}

	@Override
	@SuppressWarnings("unchecked")
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT, right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (left || right) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Object[] h = hits.get(i);
				int x = (int) h[0], y = (int) h[1], w = (int) h[2], hh = (int) h[3];
				if (event.x() >= x && event.x() < x + w && event.y() >= y && event.y() < y + hh) {
					((java.util.function.Consumer<Boolean>) h[4]).accept(right);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
