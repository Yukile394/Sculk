package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.util.Friends;
import dev.sculk.util.NsrRotationUtil;
import dev.sculk.util.RotationManager;
import java.util.Comparator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * NsrAttackAura (module name "AttackAura"), ported from Nursultan (nursultan.fabric.module.combat.AttackAura) to Fabric 1.21.1 / Yarn.
 * Same settings, aim types, target priorities, crit gate, shield breaker and sprint reset as the original.
 * Silent aim goes through Sculk's RotationManager (camera stays free, movement packets carry the aim rotation).
 * Not ported: AntiBot (not part of Sculk) and the ShowTarget setting (Sculk's own Target ESP module draws the target).
 */
public final class NsrAttackAura extends Module {
   public enum AimType { Grim, FunTime, Matrix, Smooth, Snap }

   public enum Priority { Distance, Health, Armor }

   private final NumberSetting attackRadius = new NumberSetting("AttackRadius", 3.5, 2.5, 6.0, 0.1).describe("Reach in blocks");
   private final ModeSetting<AimType> aimType = new ModeSetting<>("AimType", AimType.Grim).describe("How fast and how the aim moves");
   private final ModeSetting<Priority> priorityBy = new ModeSetting<>("PriorityBy", Priority.Distance).describe("Which entity in range is hit first");
   private final BooleanSetting playersOnly = new BooleanSetting("PlayersOnly", false).describe("Ignore mobs and animals");
   private final BooleanSetting onlyCrits = new BooleanSetting("OnlyCrits", true).describe("Only swing when the hit would be a critical");
   private final BooleanSetting silentAim = new BooleanSetting("SilentAim", false).describe("Rotate only in the packets, not the camera");
   private final BooleanSetting moveFix = new BooleanSetting("MoveFix", true)
      .describe("Correct movement input towards the camera while rotating silently")
      .visibleWhen(() -> this.silentAim.get());
   private final BooleanSetting shieldBreaker = new BooleanSetting("ShieldBreaker", true).describe("Swap to an axe for a hit when the target blocks");
   private final BooleanSetting resetSprint = new BooleanSetting("ResetSprint", true).describe("Stop sprinting right before the hit");
   private final BooleanSetting throughWalls = new BooleanSetting("ThroughWalls", false).describe("Also target entities behind blocks");

   private LivingEntity target;
   private float serverYaw;
   private float serverPitch;
   private boolean hasRotation;

   public NsrAttackAura() {
      super("AttackAura", "Targets and attacks the nearest entity (Nursultan port)", Category.COMBAT);
      this.addSettings(this.attackRadius, this.aimType, this.priorityBy, this.playersOnly, this.onlyCrits, this.silentAim, this.moveFix,
         this.shieldBreaker, this.resetSprint, this.throughWalls);
   }

   /** Current target, or null. Used by the HUD, Target ESP and ElytraBooster. */
   public Entity currentTarget() {
      return this.target;
   }

   public LivingEntity getTarget() {
      return this.target;
   }

   public boolean hasActiveRotation() {
      return this.isEnabled() && this.hasRotation;
   }

   /** Nearest/best target inside {@code range} blocks, ignoring the attack radius. Used by ElytraTarget. */
   public LivingEntity findChaseTarget(double range) {
      return this.findTarget(range * range);
   }

   @Override
   public void onEnable() {
      this.target = null;
      this.hasRotation = false;
   }

   @Override
   public void onDisable() {
      this.target = null;
      this.hasRotation = false;
      RotationManager.release();
   }

   @Override
   public void onTick() {
      MinecraftClient client = this.getMC();
      ClientPlayerEntity player = client.player;
      if (player == null || client.world == null || client.interactionManager == null || !player.isAlive()) {
         this.target = null;
         this.hasRotation = false;
         return;
      }

      if (client.currentScreen != null) {
         this.target = null;
         this.hasRotation = false;
         return;
      }

      if (!this.hasRotation) {
         this.serverYaw = RotationManager.active() ? RotationManager.camYaw() : player.getYaw();
         this.serverPitch = RotationManager.active() ? RotationManager.camPitch() : player.getPitch();
      }

      double radius = this.attackRadius.getValue();
      this.target = this.findTarget(radius * radius);
      if (this.target == null) {
         this.hasRotation = false;
         return;
      }

      this.updateRotation(player, this.target);
      if (this.silentAim.get()) {
         RotationManager.set(this.serverYaw, this.serverPitch, true, this.moveFix.get());
      } else {
         RotationManager.release();
         player.setYaw(this.serverYaw);
         player.setPitch(this.serverPitch);
      }

      if (player.getAttackCooldownProgress(0.5F) >= 0.9F && (!this.onlyCrits.get() || this.isCritReady(player))) {
         this.performAttack(client, player, this.target);
      }
   }

   private void updateRotation(ClientPlayerEntity player, LivingEntity entity) {
      Vec3d point = entity.getPos().add(0.0, MathHelper.clamp(player.getEyeY() - entity.getY(), 0.2, entity.getHeight() - 0.15), 0.0);
      float[] ideal = NsrRotationUtil.getRotations(point);
      float yawDiff = MathHelper.wrapDegrees(ideal[0] - this.serverYaw);
      float pitchDiff = ideal[1] - this.serverPitch;

      float maxYawStep;
      float maxPitchStep;
      switch (this.aimType.getValue()) {
         case Snap -> {
            maxYawStep = 180.0F;
            maxPitchStep = 90.0F;
         }
         case FunTime -> {
            yawDiff += (float)(Math.sin(System.currentTimeMillis() * 0.025) * 1.8);
            maxYawStep = 65.0F;
            maxPitchStep = 35.0F;
         }
         case Matrix -> {
            maxYawStep = 55.0F;
            maxPitchStep = 30.0F;
         }
         case Grim -> {
            maxYawStep = 85.0F;
            maxPitchStep = 45.0F;
         }
         default -> {
            maxYawStep = 45.0F;
            maxPitchStep = 25.0F;
         }
      }

      float nextYaw = player.getYaw() + MathHelper.wrapDegrees(this.serverYaw + MathHelper.clamp(yawDiff, -maxYawStep, maxYawStep) - player.getYaw());
      float nextPitch = MathHelper.clamp(this.serverPitch + MathHelper.clamp(pitchDiff, -maxPitchStep, maxPitchStep), -90.0F, 90.0F);
      float[] gcd = NsrRotationUtil.applyGCD(this.serverYaw, this.serverPitch, nextYaw, nextPitch);
      this.serverYaw = gcd[0];
      this.serverPitch = MathHelper.clamp(gcd[1], -90.0F, 90.0F);
      this.hasRotation = true;
   }

   private void performAttack(MinecraftClient client, ClientPlayerEntity player, LivingEntity entity) {
      int previousSlot = player.getInventory().selectedSlot;
      boolean swappedAxe = false;

      if (this.shieldBreaker.get() && entity.isBlocking()) {
         int axeSlot = this.findAxeHotbar(player);
         if (axeSlot != -1 && axeSlot != previousSlot) {
            player.getInventory().selectedSlot = axeSlot;
            swappedAxe = true;
         }
      }

      if (this.resetSprint.get() && player.isSprinting() && client.getNetworkHandler() != null) {
         client.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(player, ClientCommandC2SPacket.Mode.STOP_SPRINTING));
         player.setSprinting(false);
      }

      client.interactionManager.attackEntity(player, entity);
      player.swingHand(Hand.MAIN_HAND);

      if (swappedAxe) {
         player.getInventory().selectedSlot = previousSlot;
      }
   }

   private int findAxeHotbar(ClientPlayerEntity player) {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = player.getInventory().getStack(i);
         if (!stack.isEmpty() && stack.getItem() instanceof AxeItem) {
            return i;
         }
      }

      return -1;
   }

   private LivingEntity findTarget(double rangeSq) {
      MinecraftClient client = this.getMC();
      ClientPlayerEntity player = client.player;
      if (client.world == null || player == null) {
         return null;
      }

      Comparator<LivingEntity> order;
      switch (this.priorityBy.getValue()) {
         case Health -> order = Comparator.comparingDouble(LivingEntity::getHealth);
         case Armor -> order = Comparator.comparingInt(LivingEntity::getArmor);
         default -> order = Comparator.comparingDouble(e -> player.squaredDistanceTo(e));
      }

      LivingEntity best = null;
      for (Entity e : client.world.getEntities()) {
         if (!(e instanceof LivingEntity living) || e == player || !e.isAlive() || e instanceof ArmorStandEntity) {
            continue;
         }

         if (this.playersOnly.get() && !(e instanceof PlayerEntity)) {
            continue;
         }

         if (Friends.isAlly(e)) {
            continue;
         }

         if (player.squaredDistanceTo(e) > rangeSq) {
            continue;
         }

         if (!this.throughWalls.get() && !this.canSeeEntity(client, player, e)) {
            continue;
         }

         if (best == null || order.compare(living, best) < 0) {
            best = living;
         }
      }

      return best;
   }

   private boolean canSeeEntity(MinecraftClient client, ClientPlayerEntity player, Entity e) {
      Vec3d start = player.getCameraPosVec(1.0F);
      Vec3d end = e.getPos().add(0.0, e.getHeight() * 0.5, 0.0);
      return client.world.raycast(new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player)).getType()
         == HitResult.Type.MISS;
   }

   private boolean isCritReady(ClientPlayerEntity player) {
      if (player.isFallFlying()) {
         return true;
      }

      if (player.isOnGround() && !this.getMC().options.jumpKey.isPressed()) {
         return true;
      }

      if (player.isTouchingWater() || player.isInLava() || player.isClimbing() || player.hasStatusEffect(StatusEffects.BLINDNESS)) {
         return true;
      }

      return !player.isOnGround() && player.fallDistance > 0.05F;
   }
}
