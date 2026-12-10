package dev.slayer.client.module;

import dev.slayer.client.mixin.FishingHookAccessor;
import dev.slayer.client.setting.BoolSetting;
import dev.slayer.client.setting.SliderSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Set;

/**
 * Auto Tool, Auto Eat and AutoFish.
 * They work in singleplayer, on Reliable Client servers and on servers where you're an operator.
 */
public final class AutoModules {
	private AutoModules() {
	}

	/** Unlocks on servers where you are op (no commands to send). */
	private static final String[] OP_UNLOCK = new String[0];

	// =====================================================================

	/** Switches to the fastest tool in your hotbar while you mine. */
	public static class AutoTool extends Module {
		public final BoolSetting switchBack = add(new BoolSetting("Switch Back", true));
		public final BoolSetting saveTools = add(new BoolSetting("Don't Use Almost-Broken Tools", true));
		private int previousSlot = -1;

		AutoTool() {
			super("auto_tool", "Auto Tool", "Picks the best tool in your hotbar for the block you mine", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || isLocked() || mc.gui.screen() != null) return;
			var inv = p.getInventory();
			boolean mining = mc.options.keyAttack.isDown() && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
			if (!mining) {
				if (previousSlot >= 0 && switchBack.value) inv.setSelectedSlot(previousSlot);
				previousSlot = -1;
				return;
			}
			BlockState state = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos());
			if (state.isAir()) return;
			int current = inv.getSelectedSlot();
			int best = current;
			float bestScore = score(inv.getItem(current), state);
			for (int i = 0; i < 9; i++) {
				float s = score(inv.getItem(i), state);
				if (s > bestScore + 0.01f) {
					bestScore = s;
					best = i;
				}
			}
			if (best != current) {
				if (previousSlot < 0) previousSlot = current;
				inv.setSelectedSlot(best);
			}
		}

		private float score(ItemStack st, BlockState state) {
			if (saveTools.value && st.isDamageableItem() && st.getMaxDamage() - st.getDamageValue() <= 3) return -1;
			float s = st.getDestroySpeed(state);
			if (st.isCorrectToolForDrops(state)) s += 0.5f;
			return s;
		}

		@Override
		public void onDisable(Minecraft mc) {
			previousSlot = -1;
		}
	}

	// =====================================================================

	/** Eats food from your hotbar when you get hungry. */
	public static class AutoEat extends Module {
		public final SliderSetting hunger = add(new SliderSetting("Eat Below (hunger)", 14, 2, 19, 1));
		public final BoolSetting switchBack = add(new BoolSetting("Switch Back", true));
		public final SliderSetting gappleHearts = add(new SliderSetting("Golden Apple Below Hearts (0 = off)", 4, 0, 10, 1));
		private static final Set<net.minecraft.world.item.Item> BAD = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO,
				Items.PUFFERFISH, Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW, Items.CHICKEN,
				// too valuable to eat just for hunger (see the golden apple setting)
				Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_CARROT);
		private int previousSlot = -1;
		private boolean eating, eatingGapple;
		private int stuckTicks;

		AutoEat() {
			super("auto_eat", "Auto Eat", "Eats food from your hotbar when you get hungry", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || isLocked()) return;
			var inv = p.getInventory();
			if (eating) {
				// keep holding use until the food is gone or we're full
				boolean done = eatingGapple
						? !isGapple(inv.getSelectedItem()) || p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION) && stuckTicks > 5
						: p.getFoodData().getFoodLevel() >= 20 || !isGoodFood(inv.getSelectedItem());
				done = done || mc.gui.screen() != null || ++stuckTicks > 80;
				if (done) stop(mc);
				else mc.options.keyUse.setDown(true);
				return;
			}
			if (mc.gui.screen() != null || p.isUsingItem() || p.getAbilities().instabuild) return;
			// low health: eat a golden apple (enchanted first), even when not hungry
			if (gappleHearts.intValue() > 0 && p.getHealth() <= gappleHearts.intValue() * 2
					&& !p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION)) {
				int g = -1;
				for (int i = 0; i < 9; i++) if (inv.getItem(i).is(Items.ENCHANTED_GOLDEN_APPLE)) g = i;
				for (int i = 0; i < 9 && g < 0; i++) if (inv.getItem(i).is(Items.GOLDEN_APPLE)) g = i;
				if (g >= 0) {
					previousSlot = inv.getSelectedSlot();
					inv.setSelectedSlot(g);
					eating = true;
					eatingGapple = true;
					stuckTicks = 0;
					mc.options.keyUse.setDown(true);
					return;
				}
			}
			if (p.getFoodData().getFoodLevel() >= hunger.intValue()) return;
			// food in your hand first, otherwise the first good food in the hotbar
			int slot = isGoodFood(inv.getSelectedItem()) ? inv.getSelectedSlot() : -1;
			for (int i = 0; i < 9 && slot < 0; i++) {
				if (isGoodFood(inv.getItem(i))) slot = i;
			}
			if (slot < 0) return;
			previousSlot = inv.getSelectedSlot();
			inv.setSelectedSlot(slot);
			eating = true;
			eatingGapple = false;
			stuckTicks = 0;
			mc.options.keyUse.setDown(true);
		}

		private static boolean isGapple(ItemStack st) {
			return st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE);
		}

		/** True while Auto Eat is holding "use" to eat (the AutoEatUseMixin then blocks clicking blocks / mobs). */
		public boolean isEatingNow() {
			return eating && isEnabled();
		}

		private boolean isGoodFood(ItemStack st) {
			return !st.isEmpty() && st.has(DataComponents.FOOD) && !BAD.contains(st.getItem());
		}

		private void stop(Minecraft mc) {
			mc.options.keyUse.setDown(false);
			if (switchBack.value && previousSlot >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(previousSlot);
			previousSlot = -1;
			eating = false;
			eatingGapple = false;
		}

		@Override
		public void onDisable(Minecraft mc) {
			if (eating) stop(mc);
		}
	}

	// =====================================================================

	/** Reels in when a fish bites and casts again. */
	public static class AutoFish extends Module {
		public final SliderSetting recastDelay = add(new SliderSetting("Recast Delay (ticks)", 15, 5, 60, 1));
		public final SliderSetting maxWait = add(new SliderSetting("Recast If Nothing Bites (sec)", 45, 10, 120, 5));
		public final BoolSetting saveRod = add(new BoolSetting("Don't Break My Rod (switch to another)", true));
		private int cooldown;
		private int recastIn = -1;
		private int caughtCount, hookTicks;

		AutoFish() {
			super("auto_fish", "AutoFish", "Reels in when a fish bites, then casts again", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		@Override
		public void onEnable(Minecraft mc) {
			cooldown = 0;
			recastIn = -1;
			caughtCount = 0;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.gameMode == null || isLocked() || mc.gui.screen() != null) return;
			if (!p.getMainHandItem().is(Items.FISHING_ROD)) {
				recastIn = -1;
				return;
			}
			if (cooldown > 0) cooldown--;
			// rod almost broken: swap to another rod in the hotbar, or stop
			ItemStack rod = p.getMainHandItem();
			if (saveRod.value && rod.isDamageableItem() && rod.getMaxDamage() - rod.getDamageValue() <= 3 && p.fishing == null) {
				var inv = p.getInventory();
				for (int i = 0; i < 9; i++) {
					ItemStack o = inv.getItem(i);
					if (o.is(Items.FISHING_ROD) && o.getMaxDamage() - o.getDamageValue() > 3) {
						inv.setSelectedSlot(i);
						return;
					}
				}
				if (p.tickCount % 40 == 0) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a7eAutoFish paused: your rod is about to break"), false);
				return;
			}
			var hook = p.fishing;
			hookTicks = hook == null ? 0 : hookTicks + 1;
			// nothing biting for a long time (or the hook got stuck): reel in and try again
			if (hook != null && cooldown == 0 && hookTicks > maxWait.intValue() * 20) {
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				recastIn = recastDelay.intValue();
				cooldown = 10;
				return;
			}
			// no line out: cast (also starts fishing as soon as you turn it on)
			if (hook == null && recastIn < 0 && cooldown == 0) {
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				cooldown = 20;
				return;
			}
			if (hook != null && cooldown == 0 && ((FishingHookAccessor) hook).slayer$isBiting()) {
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				caughtCount++;
				mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("§5✦ §fAutoFish: §d" + caughtCount + "§f caught"), false);
				recastIn = recastDelay.intValue();
				cooldown = 10;
				return;
			}
			if (recastIn > 0 && --recastIn == 0 && p.fishing == null) {
				mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
				recastIn = -1;
				cooldown = 10;
			}
		}
	}

	// =====================================================================

	/**
	 * Mob Aura: fights mobs for you. Never attacks players.
	 * Picks targets by priority, can switch to your best weapon, look at the target,
	 * land criticals, hit several mobs at once and (with op) reach further.
	 */
	public static class MobAura extends Module {
		// --- what to hit
		public final BoolSetting hostile = add(new BoolSetting("Hostile Mobs", true));
		public final BoolSetting passive = add(new BoolSetting("Passive Mobs (animals)", false));
		// --- never hit (each can be switched off)
		public final BoolSetting noZombifiedPiglins = add(new BoolSetting("Never Hit Zombified Piglins", true));
		public final BoolSetting noPiglins = add(new BoolSetting("Never Hit Piglins", true));
		public final BoolSetting noEndermen = add(new BoolSetting("Never Hit Endermen (unless angry)", true));
		public final BoolSetting noGolems = add(new BoolSetting("Never Hit Iron & Snow Golems", true));
		public final BoolSetting noVillagers = add(new BoolSetting("Never Hit Villagers & Traders", true));
		public final BoolSetting noNeutralAnimals = add(new BoolSetting("Never Hit Wolves, Bees, Llamas, Goats, Bears", true));
		public final BoolSetting noSpiders = add(new BoolSetting("Never Hit Spiders In Daylight", false));
		public final BoolSetting skipBabies = add(new BoolSetting("Skip Baby Animals", true));
		// --- shulkers
		public final BoolSetting shulkerBullets = add(new BoolSetting("Knock Away Shulker Bullets", true));
		public final BoolSetting shulkerWait = add(new BoolSetting("Only Hit Shulkers When Open", true));
		public final dev.slayer.client.setting.ModeSetting priority = add(dev.slayer.client.setting.ModeSetting.of("Priority",
				"Nearest", "Lowest Health", "Most Dangerous First"));
		public final SliderSetting targets = add(new SliderSetting("Mobs Per Hit", 4, 1, 10, 1));
		// --- how to hit
		public final SliderSetting range = add(new SliderSetting("Range", 3.0, 2.0, 6.0, 0.25));
		public final BoolSetting extendedReach = add(new BoolSetting("Extended Reach (op: lets Range go past 3)", false));
		public final dev.slayer.client.setting.ModeSetting criticals = add(dev.slayer.client.setting.ModeSetting.of("Criticals",
				"Every Hit (no jump)", "Jump", "Off"));
		public final BoolSetting autoWeapon = add(new BoolSetting("Switch To Best Weapon", true));
		public final BoolSetting lookAt = add(new BoolSetting("Look At Target", false));
		public final BoolSetting needSight = add(new BoolSetting("Only Mobs I Can See", true));
		public final BoolSetting onlyWithWeapon = add(new BoolSetting("Only With Sword/Axe In Hand", false));
		public final BoolSetting highlight = add(new BoolSetting("Highlight Targets", true));
		public final BoolSetting showKills = add(new BoolSetting("Show Fight Info Above Hotbar", true));

		private int previousSlot = -1, idleTicks, kills, bulletsHit;
		private boolean reachSet;
		private final java.util.Set<java.util.UUID> hitRecently = new java.util.HashSet<>();

		MobAura() {
			super("mob_aura", "Mob Aura", "Fights mobs for you - priority, best weapon, crits, several mobs at once (never players)", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		@Override
		public void onEnable(Minecraft mc) {
			kills = 0;
			bulletsHit = 0;
			hitRecently.clear();
		}

		@Override
		public void onDisable(Minecraft mc) {
			restoreSlot(mc);
			if (reachSet) {
				dev.slayer.client.module.OpCommands.send("attribute @s minecraft:entity_interaction_range base set 3");
				reachSet = false;
			}
		}

		private void restoreSlot(Minecraft mc) {
			if (previousSlot >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(previousSlot);
			previousSlot = -1;
		}

		/** Mobs that are never targets: players, pets, named animals, and neutral mobs that aren't angry. */
		private boolean valid(net.minecraft.world.entity.player.Player p, net.minecraft.world.entity.Entity e) {
			if (e instanceof net.minecraft.world.entity.player.Player) return false;
			if (!(e instanceof net.minecraft.world.entity.Mob mob) || !mob.isAlive() || mob.isInvulnerable() || mob.isDeadOrDying()) return false;
			if (mob instanceof net.minecraft.world.entity.OwnableEntity own && own.getOwnerReference() != null) return false;
			boolean hostileMob = mob instanceof net.minecraft.world.entity.monster.Enemy;
			if (hostileMob && !hostile.value) return false;
			if (!hostileMob && !passive.value) return false;
			if (!hostileMob && mob.hasCustomName()) return false;
			if (!hostileMob && skipBabies.value && mob.isBaby()) return false;
			String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
			switch (id) {
				case "zombified_piglin" -> {
					if (noZombifiedPiglins.value) return false;
				}
				case "piglin" -> {
					if (noPiglins.value) return false;
				}
				case "enderman" -> {
					// angry endermen shake and scream - those are fair game
					if (noEndermen.value && !(mob instanceof net.minecraft.world.entity.monster.Enderman em && em.isCreepy())) return false;
				}
				case "iron_golem", "snow_golem" -> {
					if (noGolems.value) return false;
				}
				case "villager", "wandering_trader" -> {
					if (noVillagers.value) return false;
				}
				case "wolf", "bee", "llama", "trader_llama", "goat", "polar_bear", "panda", "dolphin", "fox" -> {
					if (noNeutralAnimals.value) return false;
				}
				case "shulker" -> {
					// closed shell = +20 armour: wait until it opens to shoot, then hit
					if (shulkerWait.value && mob instanceof net.minecraft.world.entity.monster.Shulker sh && sh.getClientPeekAmount(1f) <= 0.05f) return false;
				}
				case "spider", "cave_spider" -> {
					// spiders don't attack in daylight
					if (noSpiders.value && p.level().isBrightOutside()) return false;
				}
				default -> {
				}
			}
			return true;
		}

		private static int danger(net.minecraft.world.entity.Entity e) {
			String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
			return switch (id) {
				case "creeper" -> 100;
				case "warden", "wither", "ravager", "evoker", "vindicator", "piglin_brute" -> 90;
				case "shulker" -> 80;
				case "witch", "blaze", "ghast", "breeze" -> 70;
				case "skeleton", "stray", "bogged", "pillager", "wither_skeleton" -> 60;
				case "spider", "cave_spider", "phantom", "vex" -> 50;
				default -> e instanceof net.minecraft.world.entity.monster.Enemy ? 40 : 0;
			};
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null || isLocked()) return;
			if (mc.gui.screen() != null || p.isSpectator() || p.isUsingItem() || p.isSleeping()) return;
			boolean op = dev.slayer.client.SlayerClient.isOperator();

			// extended reach (op): raise your attack reach while Mob Aura is on
			if (extendedReach.value && op && !reachSet) {
				dev.slayer.client.module.OpCommands.send("attribute @s minecraft:entity_interaction_range base set 6");
				reachSet = true;
			} else if ((!extendedReach.value || !op) && reachSet) {
				dev.slayer.client.module.OpCommands.send("attribute @s minecraft:entity_interaction_range base set 3");
				reachSet = false;
			}
			double r = reachSet ? range.value : Math.min(3.0, range.value);

			// shulker bullets: one hit destroys them, so knock the nearest one away first (no full swing needed)
			if (shulkerBullets.value) {
				net.minecraft.world.entity.projectile.ShulkerBullet bullet = null;
				double bd = Double.MAX_VALUE;
				for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
					if (!(e instanceof net.minecraft.world.entity.projectile.ShulkerBullet b) || !b.isAlive()) continue;
					double d = p.distanceTo(b);
					if (d > Math.max(r, 3.0) || d >= bd) continue;
					if (needSight.value && !p.hasLineOfSight(b)) continue;
					bullet = b;
					bd = d;
				}
				if (bullet != null) {
					if (highlight.value)
						net.minecraft.gizmos.Gizmos.cuboid(bullet.getBoundingBox().inflate(0.1), net.minecraft.gizmos.GizmoStyle.strokeAndFill(0xFFFFE066, 1.5f, 0x33FFE066)).setAlwaysOnTop();
					if (lookAt.value) lookAtPoint(p, bullet.getBoundingBox().getCenter());
					mc.gameMode.attack(p, bullet);
					p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
					bulletsHit++;
					if (showKills.value) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(
							"\u00a7e\u2716 \u00a7fMob Aura: knocked away shulker bullet \u00a77(" + bulletsHit + " this fight)"), false);
					return; // one thing per tick; the sword cooldown barely matters for bullets
				}
			}

			// find targets
			java.util.List<net.minecraft.world.entity.LivingEntity> found = new java.util.ArrayList<>();
			for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
				if (!valid(p, e)) continue;
				if (p.distanceTo(e) > r) continue;
				if (needSight.value && !p.hasLineOfSight(e)) continue;
				found.add((net.minecraft.world.entity.LivingEntity) e);
			}
			java.util.Comparator<net.minecraft.world.entity.LivingEntity> order = switch (priority.index()) {
				case 1 -> java.util.Comparator.comparingDouble(net.minecraft.world.entity.LivingEntity::getHealth);
				case 2 -> java.util.Comparator.comparingInt((net.minecraft.world.entity.LivingEntity e) -> -danger(e)).thenComparingDouble(p::distanceTo);
				default -> java.util.Comparator.comparingDouble(p::distanceTo);
			};
			found.sort(order);

			if (highlight.value) {
				for (int i = 0; i < Math.min(found.size(), targets.intValue()); i++) {
					net.minecraft.gizmos.Gizmos.cuboid(found.get(i).getBoundingBox(), net.minecraft.gizmos.GizmoStyle.strokeAndFill(0xFFFF4D6D, 1.5f, 0x22FF4D6D));
				}
			}

			if (found.isEmpty()) {
				// nothing to fight for a second: put your old item back
				if (++idleTicks > 20) {
					restoreSlot(mc);
					bulletsHit = 0;
				}
				return;
			}
			idleTicks = 0;
			var best = found.get(0);

			// best weapon from the hotbar
			if (autoWeapon.value) {
				var inv = p.getInventory();
				int bestSlot = inv.getSelectedSlot();
				double bestDmg = weaponDamage(inv.getItem(bestSlot));
				for (int i = 0; i < 9; i++) {
					double d = weaponDamage(inv.getItem(i));
					if (d > bestDmg + 0.01) {
						bestDmg = d;
						bestSlot = i;
					}
				}
				if (bestSlot != inv.getSelectedSlot()) {
					if (previousSlot < 0) previousSlot = inv.getSelectedSlot();
					inv.setSelectedSlot(bestSlot);
				}
			}
			if (onlyWithWeapon.value) {
				ItemStack held = p.getMainHandItem();
				if (!held.is(net.minecraft.tags.ItemTags.SWORDS) && !held.is(net.minecraft.tags.ItemTags.AXES)) return;
			}

			if (lookAt.value) lookAtPoint(p, best.getBoundingBox().getCenter());

			// wait for a full-strength swing
			if (p.getAttackStrengthScale(0f) < 1f) return;

			boolean canCrit = !p.isInWater() && !p.isInLava() && !p.onClimbable() && !p.isPassenger() && !p.getAbilities().flying;
			int mode = criticals.index();
			if (mode == 1 && canCrit) {
				// jump crits: hop, then hit on the way down
				if (p.onGround()) {
					p.jumpFromGround();
					return;
				}
				if (p.getDeltaMovement().y >= 0) return;
			}
			if (mode == 0 && canCrit && p.onGround() && mc.getConnection() != null) {
				// tell the server we're a tiny bit in the air and falling, so the hit counts as a critical
				double x = p.getX(), y = p.getY(), z = p.getZ();
				boolean hc = p.horizontalCollision;
				mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, hc));
				mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos(x, y, z, false, hc));
			}
			boolean wasSprinting = p.isSprinting();
			// sprinting cancels criticals
			if (mode != 2 && wasSprinting) p.setSprinting(false);
			mc.gameMode.attack(p, best);
			p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
			if (mode != 2 && wasSprinting) p.setSprinting(true);
			hitRecently.add(best.getUUID());
			if (best.getHealth() <= 0) kills++;

			// more mobs at once (the next closest / best targets, up to "Mobs Per Hit")
			int extra = Math.min(targets.intValue() - 1, found.size() - 1);
			if (extra > 0) {
				double dmg = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
				if (mode != 2 && canCrit) dmg *= 1.5;
				float amount = (float) Math.max(1.0, dmg);
				var sp = mc.getSingleplayerServer();
				for (int i = 1; i <= extra; i++) {
					var e = found.get(i);
					if (op) {
						// op / cheats: same damage as your real hit
						dev.slayer.client.module.OpCommands.send(String.format(java.util.Locale.ROOT,
								"damage %s %.1f minecraft:player_attack by @s", e.getStringUUID(), amount));
					} else if (sp != null) {
						// singleplayer without cheats: hit it on your own world's server directly (full damage)
						java.util.UUID id = e.getUUID(), me = p.getUUID();
						sp.execute(() -> {
							var sPlayer = sp.getPlayerList().getPlayer(me);
							if (sPlayer == null) return;
							var lvl = sPlayer.level();
							var target = lvl.getEntity(id);
							if (target instanceof net.minecraft.world.entity.LivingEntity le && le.isAlive())
								le.hurtServer(lvl, lvl.damageSources().playerAttack(sPlayer), amount);
						});
					} else {
						// Reliable Client server: a real extra swing (the game only gives the first swing full power)
						mc.gameMode.attack(p, e);
					}
					hitRecently.add(e.getUUID());
				}
			}
			if (hitRecently.size() > 200) hitRecently.clear();
			if (showKills.value) {
				mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a7c\u2694 \u00a7fMob Aura: \u00a7d" + found.size()
						+ "\u00a7f in range \u2022 target \u00a7d" + best.getName().getString() + " \u00a77(" + (int) Math.ceil(best.getHealth()) + "\u2764)"), false);
			}
		}

		private static void lookAtPoint(net.minecraft.client.player.LocalPlayer p, net.minecraft.world.phys.Vec3 c) {
			var eye = p.getEyePosition();
			double dx = c.x - eye.x, dy = c.y - eye.y, dz = c.z - eye.z;
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			p.setYRot(yaw);
			p.setYHeadRot(yaw);
			p.setXRot(pitch);
		}

		/** Attack damage the item gives in the main hand (0 for non-weapons). */
		private static double weaponDamage(ItemStack st) {
			if (st.isEmpty()) return 0;
			var mods = st.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
			if (mods == null) return 0;
			double d = mods.compute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, 0, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
			if (st.isDamageableItem() && st.getMaxDamage() - st.getDamageValue() <= 2) return 0; // about to break
			var ench = st.get(net.minecraft.core.component.DataComponents.ENCHANTMENTS);
			if (ench != null) d += 0.3 * ench.size();
			return d;
		}
	}

	// =====================================================================

	/** Air Place: right-click with a block while looking at nothing to place it in mid-air. */
	public static class AirPlace extends Module {
		public final SliderSetting distance = add(new SliderSetting("Distance", 4.0, 1.0, 4.5, 0.5));
		public final SliderSetting delay = add(new SliderSetting("Repeat Delay (ticks)", 4, 1, 10, 1));
		public final BoolSetting preview = add(new BoolSetting("Show Preview", true));
		private int cooldown;
		private boolean wasDown;

		AirPlace() {
			super("air_place", "Air Place", "Place blocks in mid-air - right-click with a block while looking at the sky", Category.BUILD);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		/** Where the block would go, or null if Air Place shouldn't act right now. */
		private net.minecraft.core.BlockPos target(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || mc.gui.screen() != null || p.isSpectator()) return null;
			if (!(p.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem)) return null;
			// only when you're NOT looking at a block or mob (normal placing handles that)
			if (mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.MISS) return null;
			var eye = p.getEyePosition();
			var pos = net.minecraft.core.BlockPos.containing(eye.add(p.getLookAngle().scale(distance.value)));
			if (!mc.level.getBlockState(pos).canBeReplaced()) return null;
			// don't place inside yourself
			if (p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos))) return null;
			return pos;
		}

		@Override
		public void onTick(Minecraft mc) {
			if (isLocked()) return;
			var pos = target(mc);
			boolean down = mc.options.keyUse.isDown();
			if (pos != null && preview.value) {
				net.minecraft.gizmos.Gizmos.cuboid(pos, net.minecraft.gizmos.GizmoStyle.strokeAndFill(0xC0C77DFF, 1.5f, 0x22A020F0));
			}
			if (cooldown > 0) cooldown--;
			if (pos != null && down && (!wasDown || cooldown == 0)) {
				var p = mc.player;
				var face = net.minecraft.core.Direction.getApproximateNearest(p.getLookAngle()).getOpposite();
				var hit = new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), face, pos, false);
				if (dev.slayer.client.tools.Interactables.is(mc.level, pos)) {
					wasDown = down;
					return;
				}
				var result = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
				if (result.consumesAction()) p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
				cooldown = delay.intValue();
			}
			wasDown = down;
		}
	}

	// =====================================================================

	/** Enderman Look: turns your head to the nearest enderman's eyes so it gets angry and comes to you. */
	public static class EndermanLook extends Module {
		public final SliderSetting radius = add(new SliderSetting("Radius", 100, 16, 128, 8));
		public final BoolSetting skipAngry = add(new BoolSetting("Skip Ones Already Angry", true));
		public final BoolSetting onlyVisible = add(new BoolSetting("Only Endermen I Can See", true));
		public final BoolSetting silent = add(new BoolSetting("Keep My Camera Still", true));

		EndermanLook() {
			super("enderman_look", "Enderman Look", "Looks at the nearest enderman (up to 100m) so it comes to you - great with Mob Aura", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || isLocked() || mc.gui.screen() != null) return;
			double r2 = radius.value * radius.value;
			net.minecraft.world.entity.monster.Enderman best = null;
			double bestD = Double.MAX_VALUE;
			for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof net.minecraft.world.entity.monster.Enderman em) || !em.isAlive()) continue;
				if (skipAngry.value && em.isCreepy()) continue;
				double d = em.distanceToSqr(p);
				if (d > r2 || d >= bestD) continue;
				if (onlyVisible.value && !p.hasLineOfSight(em)) continue;
				best = em;
				bestD = d;
			}
			if (best == null) return;
			// aim at its head
			var eye = p.getEyePosition();
			double dx = best.getX() - eye.x, dy = best.getEyeY() - eye.y, dz = best.getZ() - eye.z;
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			if (silent.value && mc.getConnection() != null) {
				// only the server is told where you look - your own camera doesn't move
				mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(yaw, pitch, p.onGround(), p.horizontalCollision));
			} else {
				p.setYRot(yaw);
				p.setYHeadRot(yaw);
				p.setXRot(pitch);
			}
			if (p.tickCount % 20 == 0) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(
					"\u00a75\u25c9 \u00a7fLooking at an enderman \u00a7d" + (int) Math.sqrt(bestD) + "m\u00a7f away"), false);
		}
	}

	// =====================================================================

	/** Auto Craft: while a crafting table (or your inventory) is open, crafts the chosen item over and over. */
	public static class AutoCraft extends Module {
		public static final String OFFHAND = "Item In My Offhand", PLANKS = "Planks (any)";
		/** Everything you can craft (from your recipe book), by name. Rebuilt every few seconds. */
		private static java.util.Map<String, net.minecraft.world.item.Item> craftable = new java.util.LinkedHashMap<>();
		private static java.util.List<String> names = java.util.List.of(OFFHAND, PLANKS);
		private static long builtAt;

		static java.util.List<String> craftableNames() {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || mc.level == null) return names;
			if (System.currentTimeMillis() - builtAt < 5000 && names.size() > 2) return names;
			builtAt = System.currentTimeMillis();
			var ctx = net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(mc.level);
			java.util.TreeMap<String, net.minecraft.world.item.Item> sorted = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
			for (var col : mc.player.getRecipeBook().getCollections()) {
				for (var entry : col.getRecipes()) {
					// only crafting-table / inventory recipes
					var display = entry.display();
					if (!(display instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay)
							&& !(display instanceof net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay)) continue;
					var results = entry.resultItems(ctx);
					if (results.isEmpty() || results.get(0).isEmpty()) continue;
					var item = results.get(0).getItem();
					sorted.putIfAbsent(results.get(0).getHoverName().getString(), item);
				}
			}
			craftable = new java.util.LinkedHashMap<>(sorted);
			java.util.List<String> list = new java.util.ArrayList<>();
			list.add(OFFHAND);
			list.add(PLANKS);
			list.addAll(sorted.keySet());
			names = list;
			return names;
		}

		static final String NONE = "None";

		static java.util.List<String> withNone() {
			java.util.List<String> l = new java.util.ArrayList<>();
			l.add(NONE);
			l.addAll(craftableNames());
			return l;
		}

		/** Results "Compress To Blocks" makes (only from full 3x3 recipes, so it never breaks blocks back apart). */
		private static final java.util.Set<String> COMPRESS = java.util.Set.of("iron_block", "gold_block", "diamond_block", "emerald_block",
				"lapis_block", "redstone_block", "coal_block", "copper_block", "netherite_block", "raw_iron_block", "raw_gold_block",
				"raw_copper_block", "hay_block", "slime_block", "bone_block", "dried_kelp_block", "iron_ingot", "gold_ingot", "copper_ingot",
				"snow_block", "resin_block");

		public final dev.slayer.client.setting.ModeSetting mode = add(dev.slayer.client.setting.ModeSetting.of("Mode", "Chosen Items", "Compress To Blocks"));
		public final dev.slayer.client.setting.ModeSetting item = add(new dev.slayer.client.setting.ModeSetting("Craft", OFFHAND, AutoCraft::craftableNames));
		public final dev.slayer.client.setting.ModeSetting item2 = add(new dev.slayer.client.setting.ModeSetting("Also Craft", NONE, AutoCraft::withNone));
		public final dev.slayer.client.setting.ModeSetting item3 = add(new dev.slayer.client.setting.ModeSetting("And Also Craft", NONE, AutoCraft::withNone));
		public final SliderSetting keep = add(new SliderSetting("Stop When I Have (0 = never)", 0, 0, 2304, 64));
		public final SliderSetting perTick = add(new SliderSetting("Batches Per Tick", 4, 1, 10, 1));
		public final BoolSetting background = add(new BoolSetting("Craft Without Opening (2x2 recipes)", false));
		public final SliderSetting delay = add(new SliderSetting("Delay (ticks)", 1, 1, 20, 1));
		public final BoolSetting stopWhenFull = add(new BoolSetting("Stop When Inventory Is Full", true));
		public final BoolSetting unlockAll = add(new BoolSetting("Unlock Every Recipe (op/cheats)", true));
		public final BoolSetting openTable = add(new BoolSetting("Open Crafting Table When Turned On", true));
		private int timer, crafted;

		AutoCraft() {
			super("auto_craft", "Auto Craft", "Open a crafting table (or your inventory) and it crafts the chosen item until you run out - pick from every recipe you know", Category.UTILITY);
			this.serverSide = true;
			this.opOn = OP_UNLOCK;
		}

		private boolean wants(Minecraft mc, ItemStack result, net.minecraft.world.item.crafting.display.RecipeDisplay d) {
			if (mode.index() == 1) {
				String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(result.getItem()).getPath();
				if (!COMPRESS.contains(id)) return false;
				// only 3x3 "nine of the same" recipes (nuggets -> ingot, ingots -> block), never the other way
				if (d instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay s) return s.width() == 3 && s.height() == 3;
				if (d instanceof net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay s) return s.ingredients().size() == 9;
				return false;
			}
			return matches(mc, item.value, result) || matches(mc, item2.value, result) || matches(mc, item3.value, result);
		}

		/** Have we already got enough of this? */
		private boolean enough(Minecraft mc, ItemStack result) {
			int k = keep.intValue();
			if (k <= 0) return false;
			int have = 0;
			var inv = mc.player.getInventory();
			for (int i = 0; i < 36; i++) if (inv.getItem(i).is(result.getItem())) have += inv.getItem(i).getCount();
			return have >= k;
		}

		private boolean matches(Minecraft mc, String choice, ItemStack result) {
			if (choice.equals(NONE)) return false;
			if (choice.equals(OFFHAND)) {
				ItemStack off = mc.player.getOffhandItem();
				return !off.isEmpty() && result.is(off.getItem());
			}
			if (choice.equals(PLANKS)) return result.is(net.minecraft.tags.ItemTags.PLANKS);
			craftableNames();
			var it = craftable.get(choice);
			return it != null && result.is(it);
		}

		private static boolean fits2x2(net.minecraft.world.item.crafting.display.RecipeDisplay d) {
			if (d instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay s) return s.width() <= 2 && s.height() <= 2;
			if (d instanceof net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay s) return s.ingredients().size() <= 4;
			return false;
		}

		@Override
		public void onEnable(Minecraft mc) {
			crafted = 0;
			// a crafting table pops up right away (no block needed) so 3x3 recipes work anywhere
			if (openTable.value && mc.player != null) dev.slayer.client.tools.PortableCrafting.open(mc);
			// so the Craft list has every item in the game, not just what you've unlocked
			if (unlockAll.value && mc.player != null && dev.slayer.client.SlayerClient.isOperator()) {
				dev.slayer.client.module.OpCommands.send("recipe give @s *");
				builtAt = 0;
			}
		}

		@Override
		public void onTick(Minecraft mc) {
			var p = mc.player;
			if (p == null || mc.level == null || mc.gameMode == null || isLocked()) return;
			var menu = p.containerMenu;
			boolean table = menu instanceof net.minecraft.world.inventory.CraftingMenu;
			boolean invOpen = menu == p.inventoryMenu && mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
			// background: your inventory's 2x2 grid works even with no screen open
			boolean bg = background.value && mc.gui.screen() == null && menu == p.inventoryMenu;
			boolean inv = invOpen || bg;
			if (!table && !inv) return;
			if (++timer < delay.intValue()) return;
			timer = 0;
			if (!menu.getCarried().isEmpty()) return;
			if (mode.index() == 0 && item.value.equals(OFFHAND) && p.getOffhandItem().isEmpty() && item2.value.equals(NONE) && item3.value.equals(NONE)) {
				if (p.tickCount % 40 == 0) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a7eAuto Craft: put the item you want in your offhand"), false);
				return;
			}
			var ctx = net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(mc.level);
			String last = null;
			// several full batches per tick
			for (int b = 0; b < perTick.intValue(); b++) {
				if (stopWhenFull.value && p.getInventory().getFreeSlot() < 0) break;
				// find a recipe for one of the chosen items that you have the materials for
				var contents = new net.minecraft.world.entity.player.StackedItemContents();
				p.getInventory().fillStackedContents(contents);
				net.minecraft.world.item.crafting.display.RecipeDisplayEntry pick = null;
				ItemStack pickResult = ItemStack.EMPTY;
				for (var col : p.getRecipeBook().getCollections()) {
					for (var entry : col.getRecipes()) {
						var results = entry.resultItems(ctx);
						if (results.isEmpty() || !wants(mc, results.get(0), entry.display())) continue;
						if (inv && !fits2x2(entry.display())) continue;
						if (enough(mc, results.get(0))) continue;
						if (!entry.canCraft(contents)) continue;
						pick = entry;
						pickResult = results.get(0);
						break;
					}
					if (pick != null) break;
				}
				if (pick == null) {
					if (b == 0 && invOpen && p.tickCount % 60 == 0) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(
							"\u00a7eAuto Craft: nothing to craft here - big recipes need a crafting table"), false);
					break;
				}
				// put the ingredients in (as many as fit), then shift-click the result out
				mc.gameMode.handlePlaceRecipe(menu.containerId, pick.id(), true);
				mc.gameMode.handleContainerInput(menu.containerId, 0, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, p);
				crafted++;
				last = pickResult.getHoverName().getString();
			}
			if (last != null)
				mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("\u00a75\u2692 \u00a7fAuto Craft: \u00a7d" + last + "\u00a7f \u2022 \u00a7d" + crafted + "\u00a7f batches"), false);
		}
	}
}
