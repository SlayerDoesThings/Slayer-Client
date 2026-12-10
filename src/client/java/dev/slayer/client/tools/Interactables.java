package dev.slayer.client.tools;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks that do something when you right-click them (open a menu, toggle, eat...).
 * Auto toggles never right-click these, so they never open a crafting table, chest, furnace, door...
 */
public final class Interactables {
	private Interactables() {
	}

	public static boolean is(Level lvl, BlockPos pos) {
		return is(lvl, pos, lvl.getBlockState(pos));
	}

	public static boolean is(Level lvl, BlockPos pos, BlockState s) {
		// chests, furnaces, hoppers, barrels, beds, signs, shulkers, brewing stands, lecterns, beacons, campfires...
		if (s.hasBlockEntity()) return true;
		// crafting table, anvils, grindstone, stonecutter, loom, cartography & smithing tables...
		if (s.getMenuProvider(lvl, pos) != null) return true;
		Block b = s.getBlock();
		return b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock || b instanceof ButtonBlock
				|| b instanceof LeverBlock || b instanceof DiodeBlock || b instanceof NoteBlock || b instanceof CakeBlock
				|| b instanceof RespawnAnchorBlock || b instanceof ComposterBlock || b instanceof AbstractCauldronBlock
				|| b instanceof DragonEggBlock || b instanceof FlowerPotBlock || b instanceof CraftingTableBlock
				|| b instanceof AnvilBlock || b instanceof CandleBlock || b instanceof SweetBerryBushBlock || b instanceof CaveVinesBlock
				|| b instanceof BeehiveBlock;
	}
}
