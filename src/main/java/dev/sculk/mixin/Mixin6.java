package dev.sculk.mixin;

import dev.sculk.SculkClient;
import dev.sculk.module.modules.combat.NoVelocity;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Entity.class})
public abstract class Mixin6 {
   /** Velocity: the server's knockback packet ends up here (ClientPlayNetworkHandler.onEntityVelocityUpdate). */
   @Inject(
      method = {"setVelocityClient"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void sculk$noVelocity(double x, double y, double z, CallbackInfo ci) {
      NoVelocity velocity = SculkClient.get(NoVelocity.class);
      if (velocity != null && velocity.cancelsKnockback((Entity)(Object)this)) {
         ci.cancel();
      }
   }
}
