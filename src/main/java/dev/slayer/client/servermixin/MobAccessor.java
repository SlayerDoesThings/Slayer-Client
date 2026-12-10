package dev.slayer.client.servermixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Mob AI Control switches a mob's own walking / targeting off and back on. */
@Mixin(Mob.class)
public interface MobAccessor {
	@Accessor("goalSelector")
	GoalSelector slayer$goals();

	@Accessor("targetSelector")
	GoalSelector slayer$targets();
}
