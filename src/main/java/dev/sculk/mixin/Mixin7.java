package dev.sculk.mixin;

import dev.sculk.SculkClient;
import dev.sculk.module.modules.combat.NoVelocity;
import dev.sculk.module.modules.combat.ElytraBooster;
import dev.sculk.util.ServerClock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldTimeUpdateS2CPacket;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientPlayNetworkHandler.class})
public abstract class Mixin7 {
   @Inject(
      method = {"Lnet/minecraft/client/network/ClientPlayNetworkHandler;onWorldTimeUpdate(Lnet/minecraft/network/packet/s2c/play/WorldTimeUpdateS2CPacket;)V"},
      at = {@At("HEAD")}
   )
   private void sculk$trackServerTick(WorldTimeUpdateS2CPacket packet, CallbackInfo ci) {
      ServerClock.record(packet.getTime());
   }

   @Unique
   private Vec3d sculk$velocityBeforeExplosion;

   /**
    * Velocity: remember the player's velocity before the explosion packet is applied (client thread only; the network thread
    * call is skipped so the field is only ever touched by the client thread). require = 0: skipped instead of crashing if the name differs.
    */
   @Inject(
      method = {"Lnet/minecraft/client/network/ClientPlayNetworkHandler;onExplosion(Lnet/minecraft/network/packet/s2c/play/ExplosionS2CPacket;)V"},
      at = {@At("HEAD")},
      require = 0
   )
   private void sculk$explosionHead(ExplosionS2CPacket packet, CallbackInfo ci) {
      MinecraftClient client = MinecraftClient.getInstance();
      this.sculk$velocityBeforeExplosion = null;
      if (!client.isOnThread() || client.player == null) {
         return;
      }

      NoVelocity velocity = SculkClient.get(NoVelocity.class);
      if (velocity != null && velocity.cancelsExplosionPush()) {
         this.sculk$velocityBeforeExplosion = client.player.getVelocity();
      }
   }

   /** Velocity: put the velocity back after the explosion; blocks, particles and sounds were already handled by the packet. */
   @Inject(
      method = {"Lnet/minecraft/client/network/ClientPlayNetworkHandler;onExplosion(Lnet/minecraft/network/packet/s2c/play/ExplosionS2CPacket;)V"},
      at = {@At("RETURN")},
      require = 0
   )
   private void sculk$explosionReturn(ExplosionS2CPacket packet, CallbackInfo ci) {
      MinecraftClient client = MinecraftClient.getInstance();
      if (this.sculk$velocityBeforeExplosion != null && client.isOnThread() && client.player != null) {
         client.player.setVelocity(this.sculk$velocityBeforeExplosion);
      }

      this.sculk$velocityBeforeExplosion = null;
   }

   /**
    * ElytraBooster: the server corrected the player's position (setback). Client thread call only.
    * require = 0: if this method name does not match your mappings the hook is skipped instead of crashing at launch,
    * and ElytraBooster's "corr" counter in Debug then stays 0 even when you are being set back.
    */
   @Inject(
      method = {"Lnet/minecraft/client/network/ClientPlayNetworkHandler;onPlayerPositionLook(Lnet/minecraft/network/packet/s2c/play/PlayerPositionLookS2CPacket;)V"},
      at = {@At("HEAD")},
      require = 0
   )
   private void sculk$elytraSetback(PlayerPositionLookS2CPacket packet, CallbackInfo ci) {
      ElytraBooster booster = SculkClient.get(ElytraBooster.class);
      if (booster != null && booster.isEnabled() && MinecraftClient.getInstance().isOnThread()) {
         booster.onServerCorrection();
      }
   }
}
