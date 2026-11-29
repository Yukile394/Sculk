package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ModeSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;

/**
 * Velocity, ported from Nursultan (nursultan.fabric.module.combat.NoVelocity) to Fabric 1.21.1 / Yarn.
 * Server knockback for the local player is dropped (Mixin6, Entity.setVelocityClient).
 * Explosions: the push is removed while block damage, particles and sounds still apply (Mixin7, onExplosion).
 * As in the original, Type Cancel and Type Grim behave the same.
 */
public final class NoVelocity extends Module {
   public enum Type { Cancel, Grim }

   private final ModeSetting<Type> type = new ModeSetting<>("Type", Type.Cancel).describe("Same behaviour for both values, kept from the original");
   private final BooleanSetting explosions = new BooleanSetting("Explosions", true).describe("Also remove the push from explosions");

   public NoVelocity() {
      super("Velocity", "Ignores knockback from the server (Nursultan port)", Category.COMBAT);
      this.addSettings(this.type, this.explosions);
   }

   /** True when the velocity the server sent for this entity should be dropped. */
   public boolean cancelsKnockback(Entity entity) {
      MinecraftClient client = this.getMC();
      return this.isEnabled() && client.player != null && entity == client.player;
   }

   public boolean cancelsExplosionPush() {
      return this.isEnabled() && this.explosions.get() && this.getMC().player != null;
   }
}
