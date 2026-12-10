package dev.slayer.client.module;

import dev.slayer.client.SlayerClient;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.ModeSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Villager helpers: Auto Trade (sell for emeralds) and Auto Book Finder (re-roll a librarian for the book you want). */
public final class AutoTrade {
	private AutoTrade() {
	}

	/** Buys trade {@code index} as many times as you can afford (what clicking + shift-clicking the result does). */
	static void doTrade(Minecraft mc, MerchantMenu menu, int index) {
		menu.setSelectionHint(index);
		menu.tryMoveItems(index);
		mc.getConnection().send(new ServerboundSelectTradePacket(index));
		mc.gameMode.handleContainerInput(menu.containerId, 2, 0, ContainerInput.QUICK_MOVE, mc.player);
	}

	static int countInInventory(Minecraft mc, ItemStack like) {
		int n = 0;
		var inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty() && s.is(like.getItem())) n += s.getCount();
		}
		return n;
	}

	static boolean canAfford(Minecraft mc, MerchantMenu menu, MerchantOffer o) {
		// what's already sitting in the two payment slots counts too
		ItemStack a = o.getCostA(), b = o.getCostB();
		int haveA = countInInventory(mc, a) + slotCount(menu, 0, a) + slotCount(menu, 1, a);
		if (haveA < a.getCount()) return false;
		if (b.isEmpty()) return true;
		int haveB = countInInventory(mc, b) + slotCount(menu, 0, b) + slotCount(menu, 1, b);
		return haveB >= b.getCount();
	}

	private static int slotCount(MerchantMenu menu, int slot, ItemStack like) {
		ItemStack s = menu.getSlot(slot).getItem();
		return !s.isEmpty() && s.is(like.getItem()) ? s.getCount() : 0;
	}

	/** Resets a villager's trades so they're never sold out (singleplayer: directly; op: /data). */
	static void resetStock(Minecraft mc, Villager v) {
		var sp = mc.getSingleplayerServer();
		if (sp != null && mc.player != null) {
			UUID me = mc.player.getUUID();
			int id = v.getId(); // same id on the singleplayer server
			sp.execute(() -> {
				var spl = sp.getPlayerList().getPlayer(me);
				if (spl == null) return;
				if (spl.level().getEntity(id) instanceof net.minecraft.world.entity.npc.villager.AbstractVillager av) {
					for (MerchantOffer o : av.getOffers()) o.resetUses();
				}
			});
		} else {
			OpCommands.send("data modify entity " + v.getStringUUID() + " Offers.Recipes[].uses set value 0");
		}
	}

	static void close(Minecraft mc) {
		if (mc.gui.screen() != null) mc.gui.screen().onClose();
	}

	static boolean open(Minecraft mc, Villager v) {
		var r = mc.gameMode.interact(mc.player, v, new EntityHitResult(v), InteractionHand.MAIN_HAND);
		return r.consumesAction();
	}

	// =====================================================================
	// Auto Trade
	// =====================================================================

	public static class Trader extends Module {
		public final BoolSetting openNearby = add(new BoolSetting("Open Villagers Near Me", true));
		public final SliderSetting reach = add(new SliderSetting("Reach", 4, 2, 5, 0.5));
		public final SliderSetting cooldown = add(new SliderSetting("Wait Before Same Villager Again (s)", 30, 5, 300, 5));
		public final BoolSetting buyToo = add(new BoolSetting("Also Do Trades That Cost Emeralds", false));
		public final BoolSetting unlimited = add(new BoolSetting("Unlimited Trades (reset sold-out trades)", true));

		private final Map<UUID, Long> visited = new HashMap<>();
		private Villager current, reopen;
		private int wait, idle, total;

		public Trader() {
			super("auto_trade", "Auto Trade", "Trades with villagers by itself for emeralds (opens the villagers around you)", Category.AUTO);
			this.serverSide = true;
			this.opOn = new String[0];
		}

		@Override
		public void onEnable(Minecraft mc) {
			visited.clear();
			current = null;
			total = 0;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || isLocked()) return;
			if (wait > 0) {
				wait--;
				return;
			}
			if (mc.gui.screen() instanceof MerchantScreen ms) {
				MerchantMenu menu = ms.getMenu();
				if (menu.getOffers().isEmpty()) return; // trades not here yet
				for (int i = 0; i < menu.getOffers().size(); i++) {
					MerchantOffer o = menu.getOffers().get(i);
					if (o.isOutOfStock()) continue;
					boolean sell = o.getResult().is(Items.EMERALD);
					if (!sell && !(buyToo.value && (o.getCostA().is(Items.EMERALD) || o.getCostB().is(Items.EMERALD)))) continue;
					if (!canAfford(mc, menu, o)) continue;
					doTrade(mc, menu, i);
					if (sell) total += o.getResult().getCount();
					idle = 0;
					wait = 3;
					mc.gui.hud.setOverlayMessage(Component.literal("§5✦ §fAuto Trade: §a" + total + "§f emeralds so far"), false);
					return;
				}
				// sold out but you still have the items: reset the villager's trades and open it again
				if (unlimited.value && current != null && ++idle > 4) {
					boolean soldOutButAffordable = false;
					for (MerchantOffer o : menu.getOffers()) {
						boolean sell = o.getResult().is(Items.EMERALD);
						boolean ok = sell || (buyToo.value && (o.getCostA().is(Items.EMERALD) || o.getCostB().is(Items.EMERALD)));
						if (ok && o.isOutOfStock() && canAfford(mc, menu, o)) soldOutButAffordable = true;
					}
					if (soldOutButAffordable) {
						resetStock(mc, current);
						Villager again = current;
						close(mc);
						idle = 0;
						wait = 8;
						reopen = again;
						return;
					}
				}
				// nothing left to do with this one
				if (++idle > 6 && current != null) {
					visited.put(current.getUUID(), System.currentTimeMillis());
					current = null;
					idle = 0;
					close(mc);
					wait = 10;
				}
				return;
			}
			if (reopen != null && mc.gui.screen() == null) {
				// open the same villager again after its trades were reset
				Villager v = reopen;
				reopen = null;
				if (v.isAlive() && v.distanceTo(p) < 6) {
					current = v;
					idle = 0;
					open(mc, v);
					wait = 10;
					return;
				}
			}
			if (mc.gui.screen() != null || !openNearby.value) return;
			// open the next villager around you
			long now = System.currentTimeMillis();
			Villager best = null;
			double bestD = reach.value * reach.value;
			for (var e : mc.level.entitiesForRendering()) {
				if (!(e instanceof Villager v) || !v.isAlive() || v.isBaby()) continue;
				if (v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.NITWIT)) continue;
				Long last = visited.get(v.getUUID());
				if (last != null && now - last < cooldown.value * 1000) continue;
				double d = v.distanceToSqr(p.getEyePosition());
				if (d < bestD) {
					bestD = d;
					best = v;
				}
			}
			if (best != null) {
				current = best;
				idle = 0;
				if (!open(mc, best)) visited.put(best.getUUID(), now);
				wait = 10;
			}
		}
	}

	// =====================================================================
	// Auto Book Finder (librarian re-rolling)
	// =====================================================================

	static final String[] ENCHANTS = {
			"mending", "unbreaking", "efficiency", "fortune", "silk_touch", "sharpness", "smite", "bane_of_arthropods", "looting",
			"fire_aspect", "knockback", "sweeping_edge", "protection", "fire_protection", "blast_protection", "projectile_protection",
			"feather_falling", "respiration", "aqua_affinity", "thorns", "depth_strider", "frost_walker", "soul_speed", "swift_sneak",
			"power", "punch", "flame", "infinity", "luck_of_the_sea", "lure", "loyalty", "impaling", "riptide", "channeling",
			"multishot", "quick_charge", "piercing", "density", "breach", "wind_burst", "lunge"};

	static List<String> enchantNames() {
		List<String> l = new ArrayList<>();
		for (String e : ENCHANTS) l.add(PlayerAi.pretty(e));
		return l;
	}

	public static class BookFinder extends Module {
		public final ModeSetting want = add(new ModeSetting("Book I Want", "Mending", AutoTrade::enchantNames));
		public final ModeSetting want2 = add(new ModeSetting("Or This One", "(none)", () -> {
			List<String> l = new ArrayList<>(List.of("(none)"));
			l.addAll(enchantNames());
			return l;
		}));
		public final BoolSetting maxLevel = add(new BoolSetting("Max Level Only", true));
		public final SliderSetting maxPrice = add(new SliderSetting("Max Price (emeralds)", 64, 5, 64, 1));
		public final BoolSetting lockIn = add(new BoolSetting("Buy It Once To Lock The Trade", true));

		private enum Step {FIND, OPEN, CHECK, BREAK, WAIT_JOBLESS, PLACE, WAIT_JOB}

		private Step step = Step.FIND;
		private Villager villager;
		private BlockPos lectern;
		private int timer, rolls;
		private BlockPos mining;
		private int prevSlot = -1;

		public BookFinder() {
			super("auto_book_finder", "Auto Book Finder", "Re-rolls a librarian (breaks + puts back the lectern) until it sells the book you want", Category.AUTO);
			this.serverSide = true;
			this.opOn = new String[0];
		}

		@Override
		public void onEnable(Minecraft mc) {
			step = Step.FIND;
			villager = null;
			lectern = null;
			rolls = 0;
			timer = 0;
			mining = null;
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (mining != null && mc.gameMode != null) mc.gameMode.stopDestroyBlock();
			mining = null;
			if (prevSlot >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(prevSlot);
			prevSlot = -1;
		}

		private void say(Minecraft mc, String s) {
			mc.gui.hud.setOverlayMessage(Component.literal("§5✦ §fBook Finder: " + s), false);
		}

		private void stop(Minecraft mc, String chat) {
			SlayerClient.chat(chat);
			setEnabled(false);
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || isLocked()) return;
			timer++;
			if (villager != null && !villager.isAlive()) {
				stop(mc, "§cBook Finder: the villager is gone");
				return;
			}
			switch (step) {
				case FIND -> find(mc);
				case OPEN -> {
					if (mc.gui.screen() instanceof MerchantScreen) {
						step = Step.CHECK;
						timer = 0;
					} else if (timer % 20 == 1) {
						say(mc, "§7opening the villager... (roll " + rolls + ")");
						open(mc, villager);
					}
				}
				case CHECK -> check(mc);
				case BREAK -> breakLectern(mc);
				case WAIT_JOBLESS -> {
					if (villager.getVillagerData().profession().is(VillagerProfession.NONE)) {
						step = Step.PLACE;
						timer = 0;
					} else if (timer > 200) {
						stop(mc, "§cBook Finder: the villager kept its job - it was probably traded with already (then its trades never change)");
					} else if (timer % 10 == 0) say(mc, "§7waiting for the villager to lose its job...");
				}
				case PLACE -> place(mc);
				case WAIT_JOB -> {
					if (villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)) {
						step = Step.OPEN;
						timer = 0;
					} else if (timer > 400) {
						// didn't take the lectern: break and try again
						step = Step.BREAK;
						timer = 0;
					} else if (timer % 10 == 0) say(mc, "§7waiting for the villager to take the lectern...");
				}
			}
		}

		private void find(Minecraft mc) {
			var p = mc.player;
			Villager best = null;
			double bestD = 36;
			for (var e : mc.level.entitiesForRendering()) {
				if (!(e instanceof Villager v) || !v.isAlive() || v.isBaby()) continue;
				var prof = v.getVillagerData().profession();
				if (!prof.is(VillagerProfession.NONE) && !prof.is(VillagerProfession.LIBRARIAN)) continue;
				double d = v.distanceToSqr(p);
				if (d < bestD) {
					bestD = d;
					best = v;
				}
			}
			if (best == null) {
				if (timer % 20 == 0) say(mc, "§cstand next to a librarian (or a villager without a job) and its lectern");
				return;
			}
			BlockPos lec = null;
			double lecD = Double.MAX_VALUE;
			for (BlockPos b : BlockPos.betweenClosed(best.blockPosition().offset(-5, -2, -5), best.blockPosition().offset(5, 2, 5))) {
				if (!mc.level.getBlockState(b).is(Blocks.LECTERN)) continue;
				double d = b.distSqr(best.blockPosition());
				if (d < lecD && Vec3.atCenterOf(b).distanceTo(p.getEyePosition()) < 4.5) {
					lecD = d;
					lec = b.immutable();
				}
			}
			villager = best;
			if (lec == null) {
				// no lectern yet: put one down where you're looking, or tell the user
				if (findLectern(mc) < 0) {
					if (timer % 20 == 0) say(mc, "§cput a lectern next to the villager (within your reach), or carry one");
					return;
				}
				if (mc.hitResult instanceof BlockHitResult bh && !mc.level.getBlockState(bh.getBlockPos()).isAir()) {
					lectern = bh.getBlockPos().relative(bh.getDirection()).immutable();
					step = Step.PLACE;
					timer = 0;
				} else if (timer % 20 == 0) say(mc, "§7look at the spot where the lectern should go");
				return;
			}
			lectern = lec;
			step = best.getVillagerData().profession().is(VillagerProfession.LIBRARIAN) ? Step.OPEN : Step.WAIT_JOB;
			timer = 0;
		}

		private boolean wanted(String choice, String id, int level, int max) {
			if (choice == null || choice.startsWith("(")) return false;
			if (!id.equals(choice.toLowerCase(java.util.Locale.ROOT).replace(' ', '_'))) return false;
			return !maxLevel.value || level >= max;
		}

		private void check(Minecraft mc) {
			if (!(mc.gui.screen() instanceof MerchantScreen ms)) {
				step = Step.OPEN;
				timer = 0;
				return;
			}
			MerchantMenu menu = ms.getMenu();
			if (menu.getOffers().isEmpty()) {
				if (timer > 40) {
					close(mc);
					step = Step.OPEN;
					timer = 0;
				}
				return;
			}
			rolls++;
			String seen = "nothing";
			for (int i = 0; i < menu.getOffers().size(); i++) {
				MerchantOffer o = menu.getOffers().get(i);
				ItemStack res = o.getResult();
				if (!res.is(Items.ENCHANTED_BOOK)) continue;
				ItemEnchantments en = res.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
				for (var holder : en.keySet()) {
					String id = holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
					int lvl = en.getLevel(holder);
					int max = holder.value().getMaxLevel();
					int price = o.getCostA().is(Items.EMERALD) ? o.getCostA().getCount() : 0;
					seen = PlayerAi.pretty(id) + " " + roman(lvl) + " for " + price;
					if ((wanted(want.value, id, lvl, max) || wanted(want2.value, id, lvl, max)) && price <= maxPrice.intValue()) {
						String msg = "§a✦ Book Finder: found §d" + PlayerAi.pretty(id) + " " + roman(lvl) + "§a for §f" + price + " emeralds§a after " + rolls + " rolls!";
						if (lockIn.value && canAfford(mc, menu, o)) {
							doTrade(mc, menu, i); // trading once locks this librarian's offers forever
							msg += " §7(bought once - the trade is locked in)";
						} else if (lockIn.value) {
							msg += " §e(buy it once to lock it in - you need " + price + " emeralds" + (o.getCostB().isEmpty() ? "" : " + a book") + ")";
						}
						mc.player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1f, 1.2f);
						stop(mc, msg);
						return;
					}
				}
			}
			if (menu.getTraderXp() > 0) {
				stop(mc, "§cBook Finder: this librarian was already traded with, so its trades can't change any more (it has " + seen + ")");
				return;
			}
			say(mc, "roll " + rolls + ": §7" + seen + " §8- re-rolling");
			close(mc);
			step = Step.BREAK;
			timer = 0;
		}

		private static String roman(int n) {
			return switch (n) {
				case 1 -> "I";
				case 2 -> "II";
				case 3 -> "III";
				case 4 -> "IV";
				case 5 -> "V";
				default -> String.valueOf(n);
			};
		}

		private void breakLectern(Minecraft mc) {
			var p = mc.player;
			if (!mc.level.getBlockState(lectern).is(Blocks.LECTERN)) {
				if (mining != null) mc.gameMode.stopDestroyBlock();
				mining = null;
				step = Step.WAIT_JOBLESS;
				timer = 0;
				return;
			}
			look(p, Vec3.atCenterOf(lectern));
			selectBest(mc);
			Direction face = Direction.getApproximateNearest(p.getEyePosition().subtract(Vec3.atCenterOf(lectern)));
			if (!lectern.equals(mining)) {
				mining = lectern;
				mc.gameMode.startDestroyBlock(lectern, face);
			} else {
				mc.gameMode.continueDestroyBlock(lectern, face);
			}
			p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			if (timer > 200) stop(mc, "§cBook Finder: couldn't break the lectern");
		}

		private int findLectern(Minecraft mc) {
			var inv = mc.player.getInventory();
			for (int i = 0; i < 9; i++) if (inv.getItem(i).is(Items.LECTERN)) return i;
			return -1;
		}

		private void place(Minecraft mc) {
			var p = mc.player;
			if (mc.level.getBlockState(lectern).is(Blocks.LECTERN)) {
				step = Step.WAIT_JOB;
				timer = 0;
				return;
			}
			int slot = findLectern(mc);
			if (slot < 0) {
				// the broken lectern is still flying to you
				if (timer > 100) stop(mc, "§cBook Finder: no lectern in your hotbar");
				else if (timer % 10 == 0) say(mc, "§7picking the lectern back up...");
				return;
			}
			if (timer < 4) return; // let the villager notice the lectern is gone
			var inv = p.getInventory();
			if (prevSlot < 0) prevSlot = inv.getSelectedSlot();
			inv.setSelectedSlot(slot);
			BlockPos below = lectern.below();
			Vec3 hit = Vec3.atCenterOf(below).add(0, 0.5, 0);
			look(p, hit);
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, below, false));
			p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			step = Step.WAIT_JOB;
			timer = 0;
		}

		private void selectBest(Minecraft mc) {
			var inv = mc.player.getInventory();
			var st = mc.level.getBlockState(lectern);
			int best = -1;
			float speed = 1f;
			for (int i = 0; i < 9; i++) {
				float s = inv.getItem(i).getDestroySpeed(st);
				if (s > speed) {
					speed = s;
					best = i;
				}
			}
			if (best >= 0 && best != inv.getSelectedSlot()) {
				if (prevSlot < 0) prevSlot = inv.getSelectedSlot();
				inv.setSelectedSlot(best);
			}
		}

		private static void look(net.minecraft.world.entity.player.Player p, Vec3 t) {
			Vec3 eye = p.getEyePosition();
			double dx = t.x - eye.x, dy = t.y - eye.y, dz = t.z - eye.z;
			p.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90));
			p.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
		}
	}
}
