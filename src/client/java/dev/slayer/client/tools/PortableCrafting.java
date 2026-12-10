package dev.slayer.client.tools;

import dev.slayer.client.module.Modules;
import dev.slayer.client.module.OpCommands;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A 3x3 crafting table you carry with you: opens when you turn on Auto Craft, and from a button in your inventory.
 * Singleplayer: opened straight on the game's own server (no block needed).
 * Op on a normal server: a crafting table is put above your head for as long as the menu is open, then removed again.
 */
public final class PortableCrafting {
	private static BlockPos temp;      // op mode: where our temporary crafting table is
	private static int waitTicks;
	private static boolean opened;

	private PortableCrafting() {
	}

	public static void open(Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null) return;
		var sp = mc.getSingleplayerServer();
		if (sp != null) {
			UUID id = p.getUUID();
			sp.execute(() -> {
				var spl = sp.getPlayerList().getPlayer(id);
				if (spl == null) return;
				var access = ContainerLevelAccess.create(spl.level(), spl.blockPosition());
				spl.openMenu(new net.minecraft.world.SimpleMenuProvider((cid, inv, pl) -> new CraftingMenu(cid, inv, access) {
					@Override
					public boolean stillValid(net.minecraft.world.entity.player.Player player) {
						return true; // no table block needed
					}
				}, Component.translatable("container.crafting")));
			});
			return;
		}
		if (!dev.slayer.client.SlayerClient.isOperator()) {
			dev.slayer.client.SlayerClient.chat("§cPortable crafting table: needs singleplayer or op");
			return;
		}
		if (temp != null) return;
		BlockPos spot = freeSpot(mc);
		if (spot == null) {
			dev.slayer.client.SlayerClient.chat("§cPortable crafting table: no free space next to you");
			return;
		}
		temp = spot;
		waitTicks = 0;
		opened = false;
		OpCommands.send("setblock " + spot.getX() + " " + spot.getY() + " " + spot.getZ() + " minecraft:crafting_table");
	}

	/** An empty block you can reach but that isn't where you stand. */
	private static BlockPos freeSpot(Minecraft mc) {
		BlockPos f = mc.player.blockPosition();
		BlockPos[] tries = {f.above(2), f.above(2).north(), f.above(2).south(), f.above(2).east(), f.above(2).west(),
				f.north(2).above(), f.south(2).above(), f.east(2).above(), f.west(2).above()};
		for (BlockPos b : tries) if (mc.level.getBlockState(b).isAir()) return b;
		return null;
	}

	/** Op mode: open the table once it shows up, and take it away when the menu closes. */
	public static void tick(Minecraft mc) {
		if (temp == null) return;
		if (mc.player == null || mc.level == null) {
			temp = null;
			return;
		}
		if (!opened) {
			if (mc.level.getBlockState(temp).is(Blocks.CRAFTING_TABLE)) {
				if (mc.player.isShiftKeyDown()) return;
				mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(temp), Direction.DOWN, temp, false));
				opened = true;
				waitTicks = 0;
			} else if (++waitTicks > 60) {
				temp = null; // server didn't place it
			}
			return;
		}
		// give the menu a moment to open, then remove the table as soon as it closes
		if (++waitTicks < 10 || mc.gui.screen() instanceof CraftingScreen) return;
		if (mc.level.getBlockState(temp).is(Blocks.CRAFTING_TABLE)) {
			OpCommands.send("setblock " + temp.getX() + " " + temp.getY() + " " + temp.getZ() + " minecraft:air");
		}
		temp = null;
	}

	/** A "Crafting Table" button in your inventory while Auto Craft is on. */
	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof InventoryScreen inv) || !Modules.AUTO_CRAFT.isEnabled()) return;
			var acc = (dev.slayer.client.mixin.ContainerScreenAccessor) inv;
			Button b = Button.builder(Component.literal("§d⚒ §f3x3"), x -> open(mc))
					.tooltip(Tooltip.create(Component.literal("Open a crafting table (Auto Craft can then make 3x3 recipes)")))
					.bounds(0, 0, 40, 14).build();
			Runnable place = () -> {
				int bx = acc.slayer$left() - 43;
				if (bx < 0) bx = acc.slayer$left();
				b.setX(bx);
				b.setY(bx < acc.slayer$left() ? acc.slayer$top() + 4 : acc.slayer$top() - 16);
			};
			place.run();
			Screens.getWidgets(screen).add(b);
			ScreenEvents.beforeTick(screen).register(s -> place.run());
		});
	}
}
