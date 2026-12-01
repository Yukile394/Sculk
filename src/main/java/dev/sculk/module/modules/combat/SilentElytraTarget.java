package dev.sculk.module.modules.combat;

import dev.sculk.SculkClient;
import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.util.Friends;
import dev.sculk.util.NsrInventoryUtil;
import dev.sculk.util.NsrRotationUtil;
import dev.sculk.util.RotationManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * SilentElytraTarget, ported from Nursultan (nursultan.fabric.module.movement.ElytraTarget) to Fabric 1.21.1 / Yarn.
 * While gliding with Aura enabled it steers towards the Aura target (or the best entity inside Chase Distance),
 * optionally aiming ahead of it (Outrun), and fires rockets (Smart / Delay). Needs Aura enabled.
 * When Aura already holds a silent rotation, Aura's aim steers the flight and only the rocket logic of this module runs.
 */
public final class SilentElytraTarget extends Module {
   public enum Firework { None, Smart, Delay }

   private final NumberSetting chaseDistance = new NumberSetting("ChaseDistance", 50.0, 10.0, 100.0, 5.0).describe("Maximum distance to chase a target");
   private final ModeSetting<Firework> useFirework = new ModeSetting<>("UseFirework", Firework.Smart).describe("When to fire rockets");
   private final BooleanSetting outrun = new BooleanSetting("Outrun", true).describe("Aim ahead of the target's movement");
   private final NumberSetting overshoot = new NumberSetting("Overshoot", 5.0, 0.0, 6.0, 1.0)
      .describe("How many ticks of target movement to lead")
      .visibleWhen(() -> this.outrun.get());
   private final NumberSetting delayTicks = new NumberSetting("DelayTicks", 20.0, 2.0, 60.0, 1.0)
      .describe("Ticks between rockets")
      .visibleWhen(() -> this.useFirework.is(Firework.Delay));

   private int fireworkTicks;

   public SilentElytraTarget() {
      super("SilentElytraTarget", "Chases the Aura target while gliding and fires rockets (Nursultan port)", Category.COMBAT);
      this.addSettings(this.chaseDistance, this.useFirework, this.outrun, this.overshoot, this.delayTicks);
   }

   @Override
   public void onEnable() {
      this.fireworkTicks = 0;
   }

   @Override
   public void onTick() {
      MinecraftClient client = this.getMC();
      ClientPlayerEntity player = client.player;
      if (player == null || client.world == null || !player.isFallFlying() || client.currentScreen != null) {
         return;
      }

      NsrAttackAura attack = SculkClient.get(NsrAttackAura.class);
      Aura aura = SculkClient.get(Aura.class);
      boolean attackOn = attack != null && attack.isEnabled();
      boolean auraOn = aura != null && aura.isEnabled();
      if (!attackOn && !auraOn) {
         return;
      }

      Entity current = attackOn ? attack.currentTarget() : null;
      if (current == null && auraOn) {
         current = aura.currentTarget();
      }

      LivingEntity target = current instanceof LivingEntity living && living.isAlive() ? living : null;
      if (target == null) {
         target = this.findChaseTarget(client, player, this.chaseDistance.getValue());
      }

      if (target == null) {
         return;
      }

      double dist = player.distanceTo(target);
      if (dist > this.chaseDistance.getValue()) {
         return;
      }

      if (!RotationManager.active()) {
         Vec3d predicted = target.getPos().add(0.0, target.getHeight() * 0.5, 0.0);
         if (this.outrun.get()) {
            predicted = predicted.add(target.getVelocity().multiply(this.overshoot.getValue()));
         }

         float[] rot = NsrRotationUtil.getRotations(predicted);
         float yawDiff = MathHelper.wrapDegrees(rot[0] - player.getYaw());
         float pitchDiff = rot[1] - player.getPitch();
         float nextYaw = player.getYaw() + MathHelper.clamp(yawDiff, -35.0F, 35.0F);
         float nextPitch = MathHelper.clamp(player.getPitch() + MathHelper.clamp(pitchDiff, -25.0F, 25.0F), -89.0F, 89.0F);
         float[] gcd = NsrRotationUtil.applyGCD(player.getYaw(), player.getPitch(), nextYaw, nextPitch);
         player.setYaw(gcd[0]);
         player.setPitch(gcd[1]);
      }

      this.fireworkTicks++;
      if (this.useFirework.is(Firework.Smart)) {
         if ((player.getVelocity().length() < 1.5 || dist > 15.0) && this.fireworkTicks % 5 == 0) {
            this.triggerFirework(client, player);
         }
      } else if (this.useFirework.is(Firework.Delay)) {
         if (this.fireworkTicks >= this.delayTicks.getInt()) {
            this.triggerFirework(client, player);
            this.fireworkTicks = 0;
         }
      }
   }

   private LivingEntity findChaseTarget(MinecraftClient client, ClientPlayerEntity player, double range) {
      double rangeSq = range * range;
      LivingEntity best = null;
      double bestSq = Double.MAX_VALUE;
      for (Entity e : client.world.getEntities()) {
         if (!(e instanceof LivingEntity living) || e == player || !e.isAlive() || e.isSpectator() || e instanceof ArmorStandEntity || Friends.isAlly(e)) {
            continue;
         }

         double d = player.squaredDistanceTo(e);
         if (d <= rangeSq && d < bestSq) {
            best = living;
            bestSq = d;
         }
      }

      return best;
   }

   private void triggerFirework(MinecraftClient client, ClientPlayerEntity player) {
      if (client.interactionManager == null) {
         return;
      }

      if (player.getOffHandStack().getItem() == Items.FIREWORK_ROCKET) {
         client.interactionManager.interactItem(player, Hand.OFF_HAND);
         return;
      }

      int slot = NsrInventoryUtil.findItemInHotbar(Items.FIREWORK_ROCKET);
      if (slot != -1) {
         int previous = player.getInventory().selectedSlot;
         player.getInventory().selectedSlot = slot;
         client.interactionManager.interactItem(player, Hand.MAIN_HAND);
         player.getInventory().selectedSlot = previous;
      }
   }
}
