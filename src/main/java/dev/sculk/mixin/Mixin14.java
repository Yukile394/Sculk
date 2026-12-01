package dev.sculk.mixin;

import dev.sculk.SculkClient;
import dev.sculk.module.modules.combat.ElytraBooster;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ElytraBooster hooks: captures the player's velocity before a rocket ticks and amplifies the rocket's push afterwards. */
@Mixin({FireworkRocketEntity.class})
public abstract class Mixin14 {
   @Inject(method = {"tick"}, at = {@At("HEAD")})
   private void sculk$boosterHead(CallbackInfo ci) {
      ClientPlayerEntity player = MinecraftClient.getInstance().player;
      if (player != null && ((FireworkRocketEntity)(Object)this).getOwner() == player) {
         ElytraBooster booster = SculkClient.get(ElytraBooster.class);
         if (booster != null) {
            booster.captureVelocity(player);
         }
      }
   }

   @Inject(method = {"tick"}, at = {@At("TAIL")})
   private void sculk$boosterTail(CallbackInfo ci) {
      ClientPlayerEntity player = MinecraftClient.getInstance().player;
      if (player != null && ((FireworkRocketEntity)(Object)this).getOwner() == player) {
         ElytraBooster booster = SculkClient.get(ElytraBooster.class);
         if (booster != null) {
            booster.amplifyBoost(player);
         }
      }
   }
}
