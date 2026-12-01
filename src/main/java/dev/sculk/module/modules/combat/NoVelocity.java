package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

/**
 * Velocity, ported from Nursultan (nursultan.fabric.module.combat.NoVelocity) to Fabric 1.21.1 / Yarn, extended.
 *
 * Knockback (Mixin6, Entity.setVelocityClient):
 *  - cancelsKnockback(entity)   : original call. True when the whole velocity should be dropped. Works with the
 *                                 existing mixin unchanged, but only for Type Cancel / Grim and Percent at 0 / 0.
 *  - modifyKnockback(entity, x, y, z) : new call. Returns the velocity to apply instead, or null to leave the
 *                                 packet alone. Needed for partial percentages (see the mixin snippet in the notes).
 *                                 Use one of the two calls in the mixin, not both: each rolls Chance on its own.
 * Explosions (Mixin7, onExplosion): cancelsExplosionPush(), unchanged.
 *
 * Type Grim still behaves like Cancel, as in the original.
 */
public final class NoVelocity extends Module {
   public enum Type { Cancel, Percent, Grim }

   private final ModeSetting<Type> type = new ModeSetting<>("Type", Type.Cancel)
      .describe("Cancel = drop all knockback, Percent = keep the Horizontal/Vertical share, Grim = same as Cancel (kept from the original)");
   private final NumberSetting horizontal = new NumberSetting("Horizontal", 0.0, 0.0, 100.0, 1.0)
      .describe("Type Percent only: share of the horizontal knockback that is kept");
   private final NumberSetting vertical = new NumberSetting("Vertical", 0.0, 0.0, 100.0, 1.0)
      .describe("Type Percent only: share of the vertical knockback that is kept");
   private final NumberSetting chance = new NumberSetting("Chance", 100.0, 0.0, 100.0, 1.0)
      .describe("Chance per hit that the knockback is changed. Otherwise it is left exactly as the server sent it");
   private final BooleanSetting onlyWhenHurt = new BooleanSetting("Only When Hurt", false)
      .describe("Only change velocity that arrives while the hurt animation is running. Leaves launch pads and plugin pushes alone");
   private final BooleanSetting explosions = new BooleanSetting("Explosions", true).describe("Also remove the push from explosions");

   public NoVelocity() {
      super("Velocity", "Ignores or reduces knockback from the server (Nursultan port)", Category.COMBAT);
      this.addSettings(this.type, this.horizontal, this.vertical, this.chance, this.onlyWhenHurt, this.explosions);
   }

   /** True when the velocity the server sent for this entity should be dropped completely. */
   public boolean cancelsKnockback(Entity entity) {
      return this.dropsEverything() && this.applies(entity);
   }

   /**
    * Velocity to apply to the entity instead of the one in the packet, or null when the packet should go through
    * unchanged. For a full cancel the entity's current velocity is returned, so nothing changes.
    */
   public Vec3d modifyKnockback(Entity entity, double x, double y, double z) {
      if (!this.applies(entity)) {
         return null;
      }

      double h = this.dropsEverything() ? 0.0 : this.horizontal.getValue() / 100.0;
      double v = this.dropsEverything() ? 0.0 : this.vertical.getValue() / 100.0;
      if (h >= 1.0 && v >= 1.0) {
         return null;
      }

      Vec3d current = entity.getVelocity();
      return new Vec3d(current.x + (x - current.x) * h, current.y + (y - current.y) * v, current.z + (z - current.z) * h);
   }

   public boolean cancelsExplosionPush() {
      return this.isEnabled() && this.explosions.get() && this.getMC().player != null;
   }

   private boolean dropsEverything() {
      return this.type.getValue() != Type.Percent || (this.horizontal.getValue() <= 0.0 && this.vertical.getValue() <= 0.0);
   }

   private boolean applies(Entity entity) {
      MinecraftClient client = this.getMC();
      if (!this.isEnabled() || client.player == null || entity != client.player) {
         return false;
      }

      if (this.onlyWhenHurt.get() && client.player.hurtTime <= 0) {
         return false;
      }

      double percent = this.chance.getValue();
      return percent >= 100.0 || ThreadLocalRandom.current().nextDouble() * 100.0 < percent;
   }
}
