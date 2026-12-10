package dev.slayer.client.mixin;

import dev.slayer.client.module.Modules;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Boat Flight: replaces the boat's movement right when it moves, after friction and gravity. */
@Mixin(AbstractBoat.class)
public class BoatMixin {
	@ModifyArg(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),
			index = 1, require = 0)
	private Vec3 slayer$boatFlight(Vec3 original) {
		AbstractBoat self = (AbstractBoat) (Object) this;
		Vec3 fly = Modules.BOAT_FLIGHT.flightVelocity(self);
		if (fly == null) return original;
		self.setDeltaMovement(fly);
		return fly;
	}
}
