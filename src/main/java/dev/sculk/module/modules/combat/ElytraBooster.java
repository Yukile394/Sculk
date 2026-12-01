package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.NumberSetting;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

/**
 * ElytraBooster, ported from ZeltrixWare. Only changes the magnitude of the horizontal speed. The heading is owned by
 * Aura / ElytraTarget, so the booster never rotates the velocity and never boosts while the heading is changing quickly.
 * The rocket hooks (captureVelocity / amplifyBoost) are called from Mixin14 around FireworkRocketEntity.tick.
 */
public final class ElytraBooster extends Module {
   private static final double STABLE_COS = Math.cos(Math.toRadians(20.0));

   private final NumberSetting boost = new NumberSetting("Boost", 1.0, 0.0, 2.0, 0.05);
   private final NumberSetting maxSpeed = new NumberSetting("Max Speed", 3.5, 1.0, 8.0, 0.1);

   private Vec3d capturedVelocity = null;
   private Vec3d lastHeading = null;

   public ElytraBooster() {
      super("ElytraBooster", "Scales the horizontal speed gained from firework rockets and while gliding (ZeltrixWare port)", Category.COMBAT);
      this.addSettings(this.boost, this.maxSpeed);
   }

   @Override
   public void onDisable() {
      this.capturedVelocity = null;
      this.lastHeading = null;
   }

   public void captureVelocity(ClientPlayerEntity player) {
      if (this.isEnabled()) {
         this.capturedVelocity = player.getVelocity();
      }
   }

   public void amplifyBoost(ClientPlayerEntity player) {
      if (!this.isEnabled() || this.capturedVelocity == null) {
         return;
      }

      float b = this.boost.getFloat();
      if (b <= 0.01F) {
         player.setVelocity(this.capturedVelocity);
         this.capturedVelocity = null;
         return;
      }

      Vec3d velAfter = player.getVelocity();
      Vec3d delta = velAfter.subtract(this.capturedVelocity);
      double nx = this.capturedVelocity.x + delta.x * (double)b;
      double nz = this.capturedVelocity.z + delta.z * (double)b;
      double hSpeed = Math.sqrt(nx * nx + nz * nz);
      double cap = (double)this.maxSpeed.getFloat();
      double before = Math.sqrt(this.capturedVelocity.x * this.capturedVelocity.x + this.capturedVelocity.z * this.capturedVelocity.z);
      if (hSpeed > cap && hSpeed > before) {
         double k = Math.max(cap, before) / hSpeed;
         nx *= k;
         nz *= k;
      }

      player.setVelocity(nx, this.capturedVelocity.y + delta.y * (double)b, nz);
      this.capturedVelocity = null;
   }

   @Override
   public void onTick() {
      ClientPlayerEntity player = this.getMC().player;
      if (player == null || !player.isFallFlying()) {
         this.lastHeading = null;
         this.capturedVelocity = null;
         return;
      }

      Vec3d vel = player.getVelocity();
      double hSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
      if (hSpeed < 0.05) {
         this.lastHeading = null;
         return;
      }

      Vec3d heading = new Vec3d(vel.x / hSpeed, 0.0, vel.z / hSpeed);
      boolean stable = this.lastHeading == null || heading.dotProduct(this.lastHeading) >= STABLE_COS;
      this.lastHeading = heading;
      float b = this.boost.getFloat();
      if (!stable || Math.abs(b - 1.0F) < 0.01F) {
         return;
      }

      double multiplier;
      if (b > 1.0F) {
         double cap = (double)this.maxSpeed.getFloat();
         if (hSpeed >= cap) {
            return;
         }

         multiplier = Math.min(1.0 + (double)(b - 1.0F) * 0.005, cap / hSpeed);
      } else {
         multiplier = 1.0 - (double)(1.0F - b) * 0.06;
      }

      player.setVelocity(vel.x * multiplier, vel.y, vel.z * multiplier);
   }
}
