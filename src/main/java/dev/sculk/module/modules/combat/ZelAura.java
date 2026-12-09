package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.util.Friends;
import dev.sculk.util.RotationManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import net.minecraft.block.Blocks;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.entity.projectile.ShulkerBulletEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SwordItem;
import net.minecraft.item.TridentItem;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.UseAction;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * ZelAura: the Aura of ZeltrixWare (thunder.hack.features.modules.combat.Aura) ported onto Sculk / Fabric 1.21.1 / Yarn.
 * Same settings names and defaults, same rotation modes (Track, Interact, HvH, Grim, None), same attack gate
 * (cooldown, hit ticks, SmartCrit), same target filters and sorting.
 *
 * Not ported (needs ThunderHack systems that Sculk does not have): Netpot rotation mode, ESP and ESP settings,
 * Resolver, FakeRotation, ClientLook, TPSSync, PauseBaritone, TPDisable, UnpressShield, the Criticals module hook,
 * the ElytraHelper hooks and the notification popups.
 *
 * Silent rotation goes through RotationManager. The original attacks inside EventPostSync (after the rotation packet);
 * Sculk has no such hook, so with GrimRayTrace off the hit is held back and executed at the start of the next tick,
 * when the server already knows the rotation.
 */
public final class ZelAura extends Module {
   public enum Mode { Track, Interact, HvH, Grim, None }
   public enum Sort { LowestDistance, HighestDistance, LowestHealth, HighestHealth, LowestDurability, HighestDurability, FOV }
   public enum WallsBypass { Off, V1, V2, Zeltrix }
   public enum AutoWeapon { None, Normal, Silent }
   public enum RayTrace { OFF, OnlyTarget }
   public enum AttackHand { MainHand, OffHand }
   public enum AccelerateOnHit { Off, Yaw, Pitch, Both }

   private final NumberSetting attackRange = new NumberSetting("Range", 3.1, 1.0, 6.0, 0.1);
   private final NumberSetting targetDistance = new NumberSetting("Distance", 10.0, 0.0, 100.0, 1.0);
   private final NumberSetting wallRange = new NumberSetting("ThroughWallsRange", 3.1, 0.0, 6.0, 0.1);
   private final BooleanSetting elytra = new BooleanSetting("ElytraOverride", false);
   private final NumberSetting elytraAttackRange = new NumberSetting("ElytraRange", 3.1, 1.0, 6.0, 0.1).visibleWhen(() -> this.elytra.get());
   private final NumberSetting elytraWallRange = new NumberSetting("ElytraThroughWallsRange", 3.1, 0.0, 6.0, 0.1).visibleWhen(() -> this.elytra.get());
   private final ModeSetting<WallsBypass> wallsBypass = new ModeSetting<>("WallsBypass", WallsBypass.Off);
   private final NumberSetting fov = new NumberSetting("FOV", 180.0, 1.0, 180.0, 1.0);
   private final ModeSetting<Mode> rotationMode = new ModeSetting<>("RotationMode", Mode.Track);
   private final NumberSetting interactTicks = new NumberSetting("InteractTicks", 3.0, 1.0, 10.0, 1.0).visibleWhen(() -> this.rotationMode.getValue() == Mode.Interact);
   private final ModeSetting<AutoWeapon> switchMode = new ModeSetting<>("AutoWeapon", AutoWeapon.None);
   private final BooleanSetting onlyWeapon = new BooleanSetting("OnlyWeapon", false).visibleWhen(() -> this.switchMode.getValue() != AutoWeapon.Silent);
   private final BooleanSetting smartCrit = new BooleanSetting("SmartCrit", true);
   private final BooleanSetting onlySpace = new BooleanSetting("OnlyCrit", false).visibleWhen(() -> this.smartCrit.get());
   private final BooleanSetting autoJump = new BooleanSetting("AutoJump", false).visibleWhen(() -> this.smartCrit.get());
   private final BooleanSetting shieldBreaker = new BooleanSetting("ShieldBreaker", true);
   private final BooleanSetting pauseWhileEating = new BooleanSetting("PauseWhileEating", false);
   private final BooleanSetting oldDelay = new BooleanSetting("OldDelay", false);
   private final NumberSetting minCPS = new NumberSetting("MinCPS", 7.0, 1.0, 20.0, 1.0).visibleWhen(() -> this.oldDelay.get());
   private final NumberSetting maxCPS = new NumberSetting("MaxCPS", 12.0, 1.0, 20.0, 1.0).visibleWhen(() -> this.oldDelay.get());
   private final ModeSetting<Sort> sort = new ModeSetting<>("Sort", Sort.LowestDistance);
   private final BooleanSetting lockTarget = new BooleanSetting("LockTarget", true);
   private final BooleanSetting elytraTarget = new BooleanSetting("ElytraTarget", true);
   private final NumberSetting elytraMaxTurn = new NumberSetting("ElytraMaxTurn", 40.0, 5.0, 180.0, 1.0).visibleWhen(() -> this.elytraTarget.get());
   // advanced
   private final NumberSetting aimRange = new NumberSetting("AimRange", 3.1, 0.0, 6.0, 0.1);
   private final BooleanSetting randomHitDelay = new BooleanSetting("RandomHitDelay", false);
   private final BooleanSetting pauseInInventory = new BooleanSetting("PauseInInventory", true);
   private final BooleanSetting dropSprint = new BooleanSetting("DropSprint", true);
   private final BooleanSetting returnSprint = new BooleanSetting("ReturnSprint", true).visibleWhen(() -> this.dropSprint.get());
   private final ModeSetting<RayTrace> rayTrace = new ModeSetting<>("RayTrace", RayTrace.OnlyTarget);
   private final BooleanSetting grimRayTrace = new BooleanSetting("GrimRayTrace", true);
   private final BooleanSetting deathDisable = new BooleanSetting("DisableOnDeath", true);
   private final BooleanSetting pullDown = new BooleanSetting("FastFall", false);
   private final BooleanSetting onlyJumpBoost = new BooleanSetting("OnlyJumpBoost", false).visibleWhen(() -> this.pullDown.get());
   private final NumberSetting pullValue = new NumberSetting("PullValue", 3.0, 0.0, 20.0, 0.1).visibleWhen(() -> this.pullDown.get());
   private final ModeSetting<AttackHand> attackHand = new ModeSetting<>("AttackHand", AttackHand.MainHand);
   private final ModeSetting<AccelerateOnHit> accelerateOnHit = new ModeSetting<>("AccelerateOnHit", AccelerateOnHit.Off);
   private final NumberSetting minYawStep = new NumberSetting("MinYawStep", 65.0, 1.0, 180.0, 1.0);
   private final NumberSetting maxYawStep = new NumberSetting("MaxYawStep", 75.0, 1.0, 180.0, 1.0);
   private final NumberSetting aimedPitchStep = new NumberSetting("AimedPitchStep", 1.0, 0.0, 90.0, 0.1);
   private final NumberSetting maxPitchStep = new NumberSetting("MaxPitchStep", 8.0, 1.0, 90.0, 0.1);
   private final NumberSetting pitchAccelerate = new NumberSetting("PitchAccelerate", 1.65, 1.0, 10.0, 0.05);
   private final NumberSetting attackCooldown = new NumberSetting("AttackCooldown", 0.9, 0.5, 1.0, 0.01);
   private final NumberSetting attackBaseTime = new NumberSetting("AttackBaseTime", 0.5, 0.0, 2.0, 0.05);
   private final NumberSetting attackTickLimit = new NumberSetting("AttackTickLimit", 11.0, 0.0, 20.0, 1.0);
   private final NumberSetting critFallDistance = new NumberSetting("CritFallDistance", 0.0, 0.0, 1.0, 0.01);
   // targets
   private final BooleanSetting players = new BooleanSetting("Players", true);
   private final BooleanSetting mobs = new BooleanSetting("Mobs", true);
   private final BooleanSetting animals = new BooleanSetting("Animals", true);
   private final BooleanSetting villagers = new BooleanSetting("Villagers", true);
   private final BooleanSetting slimes = new BooleanSetting("Slimes", true);
   private final BooleanSetting hostiles = new BooleanSetting("Hostiles", true);
   private final BooleanSetting onlyAngry = new BooleanSetting("OnlyAngryHostiles", true).visibleWhen(() -> this.hostiles.get());
   private final BooleanSetting projectiles = new BooleanSetting("Projectiles", true);
   private final BooleanSetting ignoreInvisible = new BooleanSetting("IgnoreInvisibleEntities", false);
   private final BooleanSetting ignoreNamed = new BooleanSetting("IgnoreNamed", false);
   private final BooleanSetting ignoreTeam = new BooleanSetting("IgnoreTeam", false);
   private final BooleanSetting ignoreCreative = new BooleanSetting("IgnoreCreative", true);
   private final BooleanSetting ignoreNaked = new BooleanSetting("IgnoreNaked", false);
   private final BooleanSetting ignoreShield = new BooleanSetting("AttackShieldingEntities", true);

   public static Entity target;

   private float rotationYaw;
   private float rotationPitch;
   private float pitchAcceleration = 1.0F;
   private Vec3d rotationPoint = Vec3d.ZERO;
   private Vec3d rotationMotion = Vec3d.ZERO;
   private int hitTicks;
   private int trackTicks;
   private int elytraTicks;
   private boolean lookingAtHitbox;
   private boolean applyRotation;
   private boolean pendingAttack;
   private int lastAttackAge = -1;
   private Entity lastLogicTarget;
   private long pausedUntilMs;

   public ZelAura() {
      super("ZelAura", "Automatically targets and attacks entities (ZeltrixWare port)", Category.COMBAT);
      this.addSettings(
         this.attackRange, this.targetDistance, this.wallRange, this.elytra, this.elytraAttackRange, this.elytraWallRange, this.wallsBypass,
         this.fov, this.rotationMode, this.interactTicks, this.switchMode, this.onlyWeapon, this.smartCrit, this.onlySpace, this.autoJump,
         this.shieldBreaker, this.pauseWhileEating, this.oldDelay, this.minCPS, this.maxCPS, this.sort, this.lockTarget, this.elytraTarget,
         this.elytraMaxTurn, this.aimRange, this.randomHitDelay, this.pauseInInventory, this.dropSprint, this.returnSprint, this.rayTrace,
         this.grimRayTrace, this.deathDisable, this.pullDown, this.onlyJumpBoost, this.pullValue, this.attackHand, this.accelerateOnHit,
         this.minYawStep, this.maxYawStep, this.aimedPitchStep, this.maxPitchStep, this.pitchAccelerate, this.attackCooldown,
         this.attackBaseTime, this.attackTickLimit, this.critFallDistance, this.players, this.mobs, this.animals, this.villagers,
         this.slimes, this.hostiles, this.onlyAngry, this.projectiles, this.ignoreInvisible, this.ignoreNamed, this.ignoreTeam,
         this.ignoreCreative, this.ignoreNaked, this.ignoreShield
      );
   }

   // ------------------------------------------------------------------ lifecycle

   @Override
   public void onEnable() {
      this.resetState();
      ClientPlayerEntity player = this.getMC().player;
      if (player != null) {
         this.rotationYaw = player.getYaw();
         this.rotationPitch = player.getPitch();
      }
   }

   @Override
   public void onDisable() {
      RotationManager.release();
      this.resetState();
   }

   private void resetState() {
      target = null;
      this.lastLogicTarget = null;
      this.pendingAttack = false;
      this.lookingAtHitbox = false;
      this.applyRotation = false;
      this.rotationPoint = Vec3d.ZERO;
      this.rotationMotion = Vec3d.ZERO;
      this.trackTicks = 0;
      this.hitTicks = 0;
      this.elytraTicks = 0;
      this.pitchAcceleration = 1.0F;
      this.lastAttackAge = -1;
   }

   /** Other modules can hold the aura back for one second (same as Aura.pause() in the original). */
   public void pause() {
      this.pausedUntilMs = System.currentTimeMillis() + 1000L;
   }

   @Override
   public void onTick() {
      ClientPlayerEntity player = this.getMC().player;
      if (player == null || this.getMC().world == null || this.getMC().interactionManager == null) {
         target = null;
         return;
      }

      if (this.deathDisable.get() && (!player.isAlive() || player.getHealth() <= 0.0F)) {
         this.setEnabled(false);
         return;
      }

      if (System.currentTimeMillis() < this.pausedUntilMs || player.isUsingItem() && this.pauseWhileEating.get()) {
         return;
      }

      this.elytraTicks = player.isFallFlying() ? this.elytraTicks + 1 : 0;
      this.runPendingAttack();
      this.auraLogic();
      this.applyRotationOrSync();
      this.hitTicks--;
   }

   // ------------------------------------------------------------------ main logic

   private void auraLogic() {
      this.pendingAttack = false;
      this.applyRotation = false;
      if (!this.haveWeapon()) {
         target = null;
         this.onTargetChanged();
         return;
      }

      this.updateTarget();
      if (target != this.lastLogicTarget) {
         this.onTargetChanged();
      }

      if (target == null) {
         this.lookingAtHitbox = false;
         return;
      }

      ClientPlayerEntity player = this.getMC().player;
      if (!this.getMC().options.jumpKey.isPressed() && player.isOnGround() && this.autoJump.get() && this.smartCrit.get()) {
         player.jump();
      }

      boolean withinAttackRange = this.isInAttackReach(target);
      boolean zeltrixWallHit = this.wallsBypass.getValue() == WallsBypass.Zeltrix
         && !player.canSee(target)
         && player.distanceTo(target) <= this.getWallRange()
         && this.autoCrit();
      boolean readyForAttack;
      if (this.grimRayTrace.get()) {
         readyForAttack = withinAttackRange && this.autoCrit() && (this.lookingAtHitbox || this.skipRayTraceCheck() || zeltrixWallHit);
         this.calcRotations(withinAttackRange && this.autoCrit() || zeltrixWallHit);
      } else {
         this.calcRotations(withinAttackRange && this.autoCrit() || zeltrixWallHit);
         readyForAttack = withinAttackRange && this.autoCrit() && (this.lookingAtHitbox || this.skipRayTraceCheck() || zeltrixWallHit);
      }

      if (readyForAttack && player.age != this.lastAttackAge) {
         if (!this.grimRayTrace.get() && this.canDeferAttack()) {
            // the rotation of this tick is sent with this tick's movement packet; the hit goes out at the start of the next tick
            this.pendingAttack = true;
         } else {
            this.executeAttack();
         }
      }
   }

   private void runPendingAttack() {
      if (!this.pendingAttack) {
         return;
      }

      this.pendingAttack = false;
      ClientPlayerEntity player = this.getMC().player;
      if (target == null || !target.isAlive() || player.age == this.lastAttackAge || !this.isInAttackReach(target) || !this.autoCrit()) {
         return;
      }

      boolean aimed = this.skipRayTraceCheck() || this.lookingAt(this.rotationYaw, this.rotationPitch, this.getRange(), this.getWallRange());
      if (aimed) {
         this.executeAttack();
      }
   }

   private void applyRotationOrSync() {
      ClientPlayerEntity player = this.getMC().player;
      if (!this.haveWeapon()) {
         return;
      }

      Mode mode = this.rotationMode.getValue();
      if (target != null && mode != Mode.None && mode != Mode.Grim && this.applyRotation) {
         RotationManager.set(this.rotationYaw, this.rotationPitch, true, true);
      } else {
         this.rotationYaw = player.getYaw();
         this.rotationPitch = player.getPitch();
      }

      if (this.oldDelay.get() && this.minCPS.getValue() > this.maxCPS.getValue()) {
         this.minCPS.setValue(this.maxCPS.getValue());
      }

      if (target != null && this.pullDown.get() && (player.hasStatusEffect(StatusEffects.JUMP_BOOST) || !this.onlyJumpBoost.get())) {
         player.addVelocity(0.0, -this.pullValue.getValue() / 1000.0, 0.0);
      }
   }

   private void onTargetChanged() {
      this.lastLogicTarget = target;
      this.lookingAtHitbox = false;
      this.pendingAttack = false;
      this.trackTicks = 0;
      this.pitchAcceleration = 1.0F;
      this.rotationPoint = Vec3d.ZERO;
      this.rotationMotion = Vec3d.ZERO;
      ClientPlayerEntity player = this.getMC().player;
      if (player != null) {
         this.rotationYaw = player.getYaw();
         this.rotationPitch = player.getPitch();
      }
   }

   private boolean canDeferAttack() {
      return this.rotationMode.getValue() != Mode.None && this.rotationMode.getValue() != Mode.Grim;
   }

   private boolean skipRayTraceCheck() {
      Mode mode = this.rotationMode.getValue();
      return mode == Mode.None
         || this.rayTrace.getValue() == RayTrace.OFF
         || mode == Mode.Grim
         || mode == Mode.HvH
         || mode == Mode.Interact && (this.interactTicks.getInt() <= 1 || this.headBlocked());
   }

   private boolean headBlocked() {
      ClientPlayerEntity player = this.getMC().player;
      return this.getMC().world.getBlockCollisions(player, player.getBoundingBox().expand(-0.25, 0.0, -0.25).offset(0.0, 1.0, 0.0)).iterator().hasNext();
   }

   // ------------------------------------------------------------------ attack

   private void executeAttack() {
      if (target == null) {
         return;
      }

      if (this.shieldBreaker(false)) {
         return;
      }

      boolean[] state = this.preAttack();
      boolean shielded = target instanceof PlayerEntity pl && pl.isUsingItem() && pl.getOffHandStack().getItem() == Items.SHIELD;
      if (!shielded || this.ignoreShield.get()) {
         this.attack();
      }

      this.postAttack(state[1]);
   }

   private void attack() {
      if (target == null) {
         return;
      }

      ClientPlayerEntity player = this.getMC().player;
      int previousSlot = this.switchWeapon();
      this.getMC().interactionManager.attackEntity(player, target);
      this.swingHand();
      this.hitTicks = this.getHitTicks();
      this.lastAttackAge = player.age;
      if (previousSlot != -1) {
         player.getInventory().selectedSlot = previousSlot;
      }
   }

   private boolean[] preAttack() {
      ClientPlayerEntity player = this.getMC().player;
      boolean blocking = player.isUsingItem() && player.getActiveItem().getItem().getUseAction(player.getActiveItem()) == UseAction.BLOCK;
      boolean sprint = player.isSprinting();
      if (sprint && this.dropSprint.get()) {
         this.setSprint(false);
      }

      if (this.rotationMode.getValue() == Mode.Grim && this.getMC().getNetworkHandler() != null) {
         this.getMC().getNetworkHandler().sendPacket(
            new PlayerMoveC2SPacket.Full(player.getX(), player.getY(), player.getZ(), this.rotationYaw, this.rotationPitch, player.isOnGround())
         );
      }

      return new boolean[]{blocking, sprint};
   }

   private void postAttack(boolean sprint) {
      ClientPlayerEntity player = this.getMC().player;
      if (sprint && this.returnSprint.get() && this.dropSprint.get()) {
         this.setSprint(true);
      }

      if (this.rotationMode.getValue() == Mode.Grim && this.getMC().getNetworkHandler() != null) {
         this.getMC().getNetworkHandler().sendPacket(
            new PlayerMoveC2SPacket.Full(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch(), player.isOnGround())
         );
      }
   }

   private void setSprint(boolean on) {
      ClientPlayerEntity player = this.getMC().player;
      player.setSprinting(on);
      this.getMC().options.sprintKey.setPressed(on);
      if (this.getMC().getNetworkHandler() != null) {
         this.getMC().getNetworkHandler().sendPacket(
            new ClientCommandC2SPacket(player, on ? ClientCommandC2SPacket.Mode.START_SPRINTING : ClientCommandC2SPacket.Mode.STOP_SPRINTING)
         );
      }
   }

   private boolean shieldBreaker(boolean instant) {
      if (!this.shieldBreaker.get() || !(target instanceof PlayerEntity victim)) {
         return false;
      }

      int axeSlot = this.findHotbar(stack -> stack.getItem() instanceof AxeItem);
      if (axeSlot == -1 || !victim.isUsingItem() && !instant) {
         return false;
      }

      if (victim.getOffHandStack().getItem() != Items.SHIELD && victim.getMainHandStack().getItem() != Items.SHIELD) {
         return false;
      }

      ClientPlayerEntity player = this.getMC().player;
      int previous = player.getInventory().selectedSlot;
      if (this.getMC().getNetworkHandler() == null) {
         return false;
      }

      this.getMC().getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(axeSlot));
      this.getMC().interactionManager.attackEntity(player, target);
      this.swingHand();
      this.getMC().getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(previous));
      this.hitTicks = 10;
      return true;
   }

   private int switchWeapon() {
      if (this.switchMode.getValue() == AutoWeapon.None) {
         return -1;
      }

      int sword = this.findHotbar(stack -> stack.getItem() instanceof SwordItem);
      if (sword == -1) {
         return -1;
      }

      ClientPlayerEntity player = this.getMC().player;
      int previous = this.switchMode.getValue() == AutoWeapon.Silent ? player.getInventory().selectedSlot : -1;
      player.getInventory().selectedSlot = sword;
      return previous;
   }

   private int findHotbar(Predicate<ItemStack> test) {
      ClientPlayerEntity player = this.getMC().player;
      for (int slot = 0; slot < 9; slot++) {
         ItemStack stack = player.getInventory().getStack(slot);
         if (!stack.isEmpty() && test.test(stack)) {
            return slot;
         }
      }

      return -1;
   }

   private void swingHand() {
      this.getMC().player.swingHand(this.attackHand.getValue() == AttackHand.OffHand ? Hand.OFF_HAND : Hand.MAIN_HAND);
   }

   private boolean haveWeapon() {
      if (!this.onlyWeapon.get()) {
         return true;
      }

      if (this.switchMode.getValue() == AutoWeapon.None) {
         Item hand = this.getMC().player.getMainHandStack().getItem();
         return hand instanceof SwordItem || hand instanceof AxeItem || hand instanceof TridentItem;
      }

      return this.findHotbar(stack -> stack.getItem() instanceof SwordItem) != -1 || this.findHotbar(stack -> stack.getItem() instanceof AxeItem) != -1;
   }

   private int getHitTicks() {
      if (this.oldDelay.get()) {
         return 1 + (int)(20.0F / rnd((float)this.minCPS.getInt(), (float)this.maxCPS.getInt()));
      }

      return this.shouldRandomizeDelay() ? (int)rnd(11.0F, 13.0F) : this.attackTickLimit.getInt();
   }

   private boolean shouldRandomizeDelay() {
      ClientPlayerEntity player = this.getMC().player;
      return this.randomHitDelay.get() && (player.isOnGround() || player.fallDistance < 0.12F || player.isSwimming() || player.isFallFlying());
   }

   private boolean shouldRandomizeFallDistance() {
      return this.randomHitDelay.get() && !this.shouldRandomizeDelay();
   }

   // ------------------------------------------------------------------ crit gate

   private float getAttackCooldown() {
      return this.getMC().player.getAttackCooldownProgress(this.attackBaseTime.getFloat());
   }

   private boolean autoCrit() {
      ClientPlayerEntity player = this.getMC().player;
      boolean reasonForSkipCrit = !this.smartCrit.get()
         || player.getAbilities().flying
         || player.isFallFlying()
         || player.hasStatusEffect(StatusEffects.BLINDNESS)
         || player.hasStatusEffect(StatusEffects.SLOW_FALLING)
         || this.isInWeb();
      if (this.hitTicks > 0) {
         return false;
      }

      if (this.pauseInInventory.get() && this.getMC().currentScreen instanceof InventoryScreen) {
         return false;
      }

      if (this.getAttackCooldown() < this.attackCooldown.getFloat() && !this.oldDelay.get()) {
         return false;
      }

      boolean jumpHeld = this.getMC().options.jumpKey.isPressed();
      if (!jumpHeld && player.isOnGround() && !this.onlySpace.get() && !this.autoJump.get()) {
         return true;
      }

      if (player.isInLava() || player.isSubmergedInWater()) {
         return true;
      }

      if (!jumpHeld && this.isAboveWater()) {
         return true;
      }

      double fall = player.fallDistance;
      if (fall > 1.0 && fall < 1.14) {
         return false;
      }

      if (reasonForSkipCrit) {
         return true;
      }

      double needed = this.shouldRandomizeFallDistance() ? (double)rnd(0.15F, 0.7F) : (double)this.critFallDistance.getFloat();
      return !player.isOnGround() && fall > needed;
   }

   private boolean isAboveWater() {
      ClientPlayerEntity player = this.getMC().player;
      return player.isSubmergedInWater()
         || this.getMC().world.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(player.getPos().add(0.0, -0.4, 0.0))).getBlock() == Blocks.WATER;
   }

   private boolean isInWeb() {
      ClientPlayerEntity player = this.getMC().player;
      return this.getMC().world.getBlockState(player.getBlockPos()).isOf(Blocks.COBWEB);
   }

   // ------------------------------------------------------------------ range and rays

   private float getRange() {
      return this.elytra.get() && this.getMC().player.isFallFlying() ? this.elytraAttackRange.getFloat() : this.attackRange.getFloat();
   }

   private float getWallRange() {
      ClientPlayerEntity player = this.getMC().player;
      return this.elytra.get() && player != null && player.isFallFlying() ? this.elytraWallRange.getFloat() : this.wallRange.getFloat();
   }

   private boolean isInAttackReach(Entity entity) {
      ClientPlayerEntity player = this.getMC().player;
      if (entity == null || player == null) {
         return false;
      }

      Vec3d eye = player.getEyePos();
      Box b = entity.getBoundingBox();
      double dx = Math.max(Math.max(b.minX - eye.x, 0.0), eye.x - b.maxX);
      double dy = Math.max(Math.max(b.minY - eye.y, 0.0), eye.y - b.maxY);
      double dz = Math.max(Math.max(b.minZ - eye.z, 0.0), eye.z - b.maxZ);
      double range = (double)this.getRange();
      return dx * dx + dy * dy + dz * dz <= range * range;
   }

   private float getSquaredRotateDistance() {
      float dst = this.targetDistance.getFloat() + this.aimRange.getFloat();
      if (this.getMC().player.isFallFlying() && target != null) {
         dst += 4.0F;
      }

      Mode mode = this.rotationMode.getValue();
      if (mode != Mode.Track && mode != Mode.HvH || this.rayTrace.getValue() == RayTrace.OFF) {
         dst = this.targetDistance.getFloat();
      }

      return dst * dst;
   }

   private double squaredDistanceFromEyes(Vec3d point) {
      return this.getMC().player.getEyePos().squaredDistanceTo(point);
   }

   private static Vec3d lookVector(float yaw, float pitch) {
      float pr = pitch * (float)(Math.PI / 180.0);
      float yr = -yaw * (float)(Math.PI / 180.0);
      float cy = MathHelper.cos(yr);
      float sy = MathHelper.sin(yr);
      float cp = MathHelper.cos(pr);
      float sp = MathHelper.sin(pr);
      return new Vec3d((double)(sy * cp), (double)(-sp), (double)(cy * cp));
   }

   /** Yaw and pitch from one point to another (Minecraft convention). Pure. */
   private static float[] anglesTo(Vec3d from, Vec3d to) {
      double dx = to.x - from.x;
      double dy = to.y - from.y;
      double dz = to.z - from.z;
      double horizontal = Math.sqrt(dx * dx + dz * dz);
      float yaw = (float)MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float pitch = (float)MathHelper.clamp(-Math.toDegrees(Math.atan2(dy, horizontal)), -90.0, 90.0);
      return new float[]{yaw, pitch};
   }

   /** Port of PlayerManager.checkRtx(yaw, pitch, distance, wallDistance, RayTrace): does the look ray reach the target. */
   private boolean lookingAt(float yaw, float pitch, float distance, float wallDistance) {
      if (this.rayTrace.getValue() == RayTrace.OFF) {
         return true;
      }

      ClientPlayerEntity player = this.getMC().player;
      Vec3d start = player.getEyePos();
      Vec3d rotationVector = lookVector(yaw, pitch).multiply((double)distance);
      Vec3d end = start.add(rotationVector);
      HitResult block = this.getMC().world.raycast(new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player));
      boolean wallMissing = block == null || block.getType() == HitResult.Type.MISS;
      double distanceSq = wallMissing ? (double)(distance * distance) : start.squaredDistanceTo(block.getPos());
      Box area = player.getBoundingBox().stretch(rotationVector).expand(1.0, 1.0, 1.0);
      double maxDistance = Math.max(distanceSq, (double)(wallDistance * wallDistance));
      Entity wanted = target;
      EntityHitResult hit = ProjectileUtil.raycast(player, start, end, area, e -> !e.isSpectator() && e.canHit() && (wanted == null || e == wanted), maxDistance);
      if (hit == null) {
         return false;
      }

      double hitSq = start.squaredDistanceTo(hit.getPos());
      boolean allowWallHit = wallMissing || hitSq <= (double)(wallDistance * wallDistance) || hitSq < distanceSq;
      return allowWallHit && hitSq <= (double)(distance * distance);
   }

   private boolean canSeePoint(Vec3d point, float maxDist) {
      float[] rot = anglesTo(this.getMC().player.getEyePos(), point);
      return this.lookingAt(rot[0], rot[1], maxDist, this.getWallRange());
   }

   private boolean isInRange(Entity entity) {
      if (entity == null) {
         return false;
      }

      double maxDistSq = (double)this.getSquaredRotateDistance();
      if (this.squaredDistanceFromEyes(entity.getEyePos()) > maxDistSq + 16.0 && this.squaredDistanceFromEyes(entity.getPos()) > maxDistSq + 16.0) {
         return false;
      }

      if (this.rayTrace.getValue() == RayTrace.OFF || this.getWallRange() >= this.getRange()) {
         return this.squaredDistanceFromEyes(entity.getEyePos()) <= maxDistSq || this.squaredDistanceFromEyes(entity.getPos()) <= maxDistSq;
      }

      float maxDist = (float)Math.sqrt(maxDistSq);
      List<Vec3d> points = new ArrayList<>();
      points.add(entity.getEyePos());
      points.add(entity.getBoundingBox().getCenter());
      points.add(entity.getPos().add(0.0, (double)entity.getEyeHeight(entity.getPose()) * 0.5, 0.0));
      Box bb = entity.getBoundingBox();
      points.add(new Vec3d(bb.minX, bb.maxY, bb.minZ));
      points.add(new Vec3d(bb.maxX, bb.maxY, bb.maxZ));
      points.add(new Vec3d(bb.minX, bb.minY + 0.3, bb.maxZ));
      points.add(new Vec3d(bb.maxX, bb.minY + 0.3, bb.minZ));
      for (Vec3d point : points) {
         if (this.squaredDistanceFromEyes(point) <= maxDistSq && this.canSeePoint(point, maxDist)) {
            return true;
         }
      }

      return false;
   }

   // ------------------------------------------------------------------ targets

   private void updateTarget() {
      Entity candidate = this.findTarget();
      if (target == null) {
         target = candidate;
         return;
      }

      if (this.sort.getValue() == Sort.FOV || !this.lockTarget.get()) {
         target = candidate;
      }

      if (candidate != null && this.isBullet(candidate)) {
         target = candidate;
      }

      if (target != null && this.skipEntity(target)) {
         target = null;
      }
   }

   private Entity findTarget() {
      List<LivingEntity> candidates = new ArrayList<>();
      ClientPlayerEntity player = this.getMC().player;
      for (Entity ent : this.getMC().world.getEntities()) {
         if ((ent instanceof ShulkerBulletEntity || ent instanceof FireballEntity) && ent.isAlive() && this.isInRange(ent) && this.projectiles.get()) {
            return ent;
         }

         if (ent instanceof LivingEntity living && !this.skipEntity(ent)) {
            candidates.add(living);
         }
      }

      Comparator<LivingEntity> byDistance = Comparator.comparingDouble(e -> player.squaredDistanceTo(e.getPos()));
      Comparator<LivingEntity> byHealth = Comparator.comparingDouble(e -> (double)(e.getHealth() + e.getAbsorptionAmount()));
      Comparator<LivingEntity> byDurability = Comparator.comparingDouble(ZelAura::armorDurability);
      Comparator<LivingEntity> byFov = Comparator.comparingDouble(this::fovAngle);
      Comparator<LivingEntity> comparator = switch (this.sort.getValue()) {
         case LowestDistance -> byDistance;
         case HighestDistance -> byDistance.reversed();
         case LowestHealth -> byHealth;
         case HighestHealth -> byHealth.reversed();
         case LowestDurability -> byDurability;
         case HighestDurability -> byDurability.reversed();
         case FOV -> byFov;
      };
      return candidates.stream().min(comparator).orElse(null);
   }

   private static double armorDurability(LivingEntity e) {
      float v = 0.0F;
      for (ItemStack armor : e.getArmorItems()) {
         if (armor != null && !armor.isEmpty() && armor.getMaxDamage() > 0) {
            v += (float)(armor.getMaxDamage() - armor.getDamage()) / (float)armor.getMaxDamage();
         }
      }

      return (double)v;
   }

   private double fovAngle(LivingEntity e) {
      ClientPlayerEntity player = this.getMC().player;
      double difX = e.getX() - player.getX();
      double difZ = e.getZ() - player.getZ();
      float yaw = (float)MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(difZ, difX)) - 90.0);
      return (double)Math.abs(yaw - MathHelper.wrapDegrees(this.cameraYaw()));
   }

   /** The camera yaw: while a silent rotation is active the player entity carries the aim yaw, not the camera's. */
   private float cameraYaw() {
      return RotationManager.active() ? RotationManager.camYaw() : this.getMC().player.getYaw();
   }

   private boolean isInFov(Vec3d pos) {
      ClientPlayerEntity player = this.getMC().player;
      double dx = pos.x - player.getX();
      double dz = pos.z - player.getZ();
      float yawDelta = MathHelper.wrapDegrees((float)MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90.0) - MathHelper.wrapDegrees(this.cameraYaw()));
      return Math.abs(yawDelta) <= (float)this.fov.getInt();
   }

   private boolean isBullet(Entity entity) {
      return (entity instanceof ShulkerBulletEntity || entity instanceof FireballEntity)
         && entity.isAlive()
         && this.squaredDistanceFromEyes(entity.getPos()) < (double)this.getSquaredRotateDistance()
         && this.projectiles.get();
   }

   private boolean skipEntity(Entity entity) {
      if (this.isBullet(entity)) {
         return false;
      }

      if (!(entity instanceof LivingEntity living) || living.isDead() || !entity.isAlive()) {
         return true;
      }

      if (entity instanceof ArmorStandEntity || entity instanceof CatEntity || this.skipNotSelected(entity)) {
         return true;
      }

      if (!this.isInFov(living.getPos())) {
         return true;
      }

      ClientPlayerEntity self = this.getMC().player;
      if (entity instanceof PlayerEntity other) {
         if (other == self || Friends.isAlly(other)) {
            return true;
         }

         if (other.isCreative() && this.ignoreCreative.get()) {
            return true;
         }

         if (other.getArmor() == 0 && this.ignoreNaked.get()) {
            return true;
         }

         if (other.isInvisible() && this.ignoreInvisible.get()) {
            return true;
         }

         if (other.getTeamColorValue() == self.getTeamColorValue() && this.ignoreTeam.get() && self.getTeamColorValue() != 16777215) {
            return true;
         }
      }

      return !this.isInRange(entity) || entity.hasCustomName() && this.ignoreNamed.get();
   }

   private boolean skipNotSelected(Entity entity) {
      if (entity instanceof SlimeEntity && !this.slimes.get()) {
         return true;
      }

      if (entity instanceof HostileEntity hostile) {
         if (!this.hostiles.get()) {
            return true;
         }

         if (this.onlyAngry.get()) {
            return !hostile.isAngryAt(this.getMC().player);
         }
      }

      if (entity instanceof PlayerEntity && !this.players.get()) {
         return true;
      }

      if (entity instanceof VillagerEntity && !this.villagers.get()) {
         return true;
      }

      return entity instanceof MobEntity && !this.mobs.get() || entity instanceof AnimalEntity && !this.animals.get();
   }

   // ------------------------------------------------------------------ rotations

   private void calcRotations(boolean ready) {
      Mode mode = this.rotationMode.getValue();
      if (mode == Mode.None || target == null) {
         return;
      }

      if (mode == Mode.HvH) {
         this.calcHvHRotations(ready);
         return;
      }

      ClientPlayerEntity player = this.getMC().player;
      if (ready) {
         this.trackTicks = this.headBlocked() ? 1 : this.interactTicks.getInt();
      } else if (this.trackTicks > 0) {
         this.trackTicks--;
      }

      Vec3d targetVec = player.isFallFlying() ? target.getEyePos() : this.getLegitLook(target);
      if (targetVec == null) {
         return;
      }

      this.pitchAcceleration = this.lookingAt(this.rotationYaw, this.rotationPitch, this.getRange() + this.aimRange.getFloat(), this.getRange() + this.aimRange.getFloat())
         ? this.aimedPitchStep.getFloat()
         : (this.pitchAcceleration < this.maxPitchStep.getFloat() ? this.pitchAcceleration * this.pitchAccelerate.getFloat() : this.maxPitchStep.getFloat());
      float deltaYaw = MathHelper.wrapDegrees(
         (float)MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(targetVec.z - player.getZ(), targetVec.x - player.getX())) - 90.0) - this.rotationYaw
      ) + (this.wallsBypass.getValue() == WallsBypass.V2 && !ready && !player.canSee(target) ? 20.0F : 0.0F);
      double horizontal = Math.sqrt(Math.pow(targetVec.x - player.getX(), 2.0) + Math.pow(targetVec.z - player.getZ(), 2.0));
      float deltaPitch = (float)(-Math.toDegrees(Math.atan2(targetVec.y - (player.getY() + (double)player.getEyeHeight(player.getPose())), horizontal))) - this.rotationPitch;

      boolean track = mode == Mode.Track;
      float yawStep = track ? rnd(this.minYawStep.getFloat(), this.maxYawStep.getFloat()) : 360.0F;
      float pitchStep = track ? (this.elytraTicks > 5 ? 180.0F : this.pitchAcceleration + rnd(-1.0F, 1.0F)) : 180.0F;
      if (ready) {
         switch (this.accelerateOnHit.getValue()) {
            case Yaw -> yawStep = 180.0F;
            case Pitch -> pitchStep = 90.0F;
            case Both -> {
               yawStep = 180.0F;
               pitchStep = 90.0F;
            }
            default -> {
            }
         }
      }

      if (player.isFallFlying() && this.elytraTarget.get()) {
         float turnCap = this.elytraMaxTurn.getFloat();
         yawStep = Math.min(yawStep, turnCap);
         pitchStep = Math.min(pitchStep, turnCap * 0.6F);
      }

      float stepYaw = MathHelper.clamp(MathHelper.abs(deltaYaw), 0.0F, yawStep);
      float stepPitch = MathHelper.clamp(deltaPitch, -pitchStep, pitchStep);
      float newYaw = this.rotationYaw + (deltaYaw > 0.0F ? stepYaw : (deltaYaw < 0.0F ? -stepYaw : 0.0F));
      float newPitch = MathHelper.clamp(this.rotationPitch + stepPitch, -90.0F, 90.0F);
      float gcd = this.mouseStep();
      if (this.trackTicks <= 0 && !track) {
         this.rotationYaw = player.getYaw();
         this.rotationPitch = player.getPitch();
         this.applyRotation = false;
      } else if (gcd > 1.0E-4F) {
         this.quantizeInto(newYaw, newPitch, gcd, true);
         this.applyRotation = mode != Mode.Grim;
      } else {
         this.rotationYaw = newYaw;
         this.rotationPitch = newPitch;
         this.applyRotation = mode != Mode.Grim;
      }

      this.lookingAtHitbox = this.lookingAt(this.rotationYaw, this.rotationPitch, this.getRange(), this.getWallRange());
   }

   private void calcHvHRotations(boolean ready) {
      ClientPlayerEntity player = this.getMC().player;
      Vec3d eye = player.getEyePos();
      Vec3d aimPoint;
      if (!player.isFallFlying()) {
         Box bb = target.getBoundingBox();
         aimPoint = new Vec3d(
            MathHelper.clamp(eye.x, bb.minX + 0.05, bb.maxX - 0.05),
            MathHelper.clamp(eye.y, bb.minY + 0.1, bb.maxY - 0.1),
            MathHelper.clamp(eye.z, bb.minZ + 0.05, bb.maxZ - 0.05)
         );
         Vec3d velocity = new Vec3d(target.getX() - target.prevX, target.getY() - target.prevY, target.getZ() - target.prevZ);
         if (velocity.lengthSquared() > 1.0E-4) {
            aimPoint = aimPoint.add(velocity.multiply(1.5));
         }
      } else {
         aimPoint = target.getEyePos();
      }

      float[] wanted = anglesTo(eye, aimPoint);
      float yawStep = ready ? 360.0F : 180.0F;
      float pitchStep = ready ? 180.0F : 90.0F;
      float deltaYaw = MathHelper.clamp(MathHelper.wrapDegrees(wanted[0] - this.rotationYaw), -yawStep, yawStep);
      float deltaPitch = MathHelper.clamp(wanted[1] - this.rotationPitch, -pitchStep, pitchStep);
      float newYaw = this.rotationYaw + deltaYaw;
      float newPitch = MathHelper.clamp(this.rotationPitch + deltaPitch, -90.0F, 90.0F);
      float gcd = this.mouseStep();
      if (gcd > 1.0E-4F) {
         this.quantizeInto(newYaw, newPitch, gcd, false);
      } else {
         this.rotationYaw = newYaw;
         this.rotationPitch = newPitch;
      }

      this.applyRotation = true;
      this.lookingAtHitbox = this.lookingAt(this.rotationYaw, this.rotationPitch, this.getRange(), this.getWallRange()) || ready;
   }

   /** One mouse step in degrees at the current sensitivity. */
   private float mouseStep() {
      double sensitivity = this.getMC().options.getMouseSensitivity().getValue();
      return (float)(Math.pow(sensitivity * 0.6 + 0.2, 3.0) * 1.2);
   }

   /** Moves the rotation toward (newYaw, newPitch) in whole mouse steps; never stays at zero while a real delta exists. */
   private void quantizeInto(float newYaw, float newPitch, float gcd, boolean floorSteps) {
      float rawYaw = newYaw - this.rotationYaw;
      float rawPitch = newPitch - this.rotationPitch;
      float stepYaw = floorSteps
         ? (float)(Math.floor((double)(Math.abs(rawYaw) / gcd)) * (double)gcd * (double)Math.signum(rawYaw))
         : (float)Math.round(rawYaw / gcd) * gcd;
      float stepPitch = floorSteps
         ? (float)(Math.floor((double)(Math.abs(rawPitch) / gcd)) * (double)gcd * (double)Math.signum(rawPitch))
         : (float)Math.round(rawPitch / gcd) * gcd;
      if (stepYaw == 0.0F && Math.abs(rawYaw) > 1.0E-4F) {
         stepYaw = gcd * Math.signum(rawYaw);
      }

      if (stepPitch == 0.0F && Math.abs(rawPitch) > 1.0E-4F) {
         stepPitch = gcd * Math.signum(rawPitch);
      }

      this.rotationYaw += stepYaw;
      this.rotationPitch = MathHelper.clamp(this.rotationPitch + stepPitch, -90.0F, 90.0F);
   }

   /** Port of Aura.getLegitLook: a slowly drifting aim point inside the hitbox, moved to a visible spot when the current one is blocked. */
   private Vec3d getLegitLook(Entity entity) {
      float minXZ = 0.003F;
      float maxXZ = 0.03F;
      float minY = 0.001F;
      float maxY = 0.03F;
      Box bb = entity.getBoundingBox();
      double lengthX = bb.getLengthX();
      double lengthY = bb.getLengthY();
      double lengthZ = bb.getLengthZ();
      if (this.rotationMotion.equals(Vec3d.ZERO)) {
         this.rotationMotion = new Vec3d((double)rnd(-0.05F, 0.05F), (double)rnd(-0.05F, 0.05F), (double)rnd(-0.05F, 0.05F));
      }

      this.rotationPoint = this.rotationPoint.add(this.rotationMotion);
      if (this.rotationPoint.x >= (lengthX - 0.05) / 2.0) {
         this.rotationMotion = new Vec3d((double)(-rnd(minXZ, maxXZ)), this.rotationMotion.y, this.rotationMotion.z);
      }

      if (this.rotationPoint.y >= lengthY) {
         this.rotationMotion = new Vec3d(this.rotationMotion.x, (double)(-rnd(minY, maxY)), this.rotationMotion.z);
      }

      if (this.rotationPoint.z >= (lengthZ - 0.05) / 2.0) {
         this.rotationMotion = new Vec3d(this.rotationMotion.x, this.rotationMotion.y, (double)(-rnd(minXZ, maxXZ)));
      }

      if (this.rotationPoint.x <= -(lengthX - 0.05) / 2.0) {
         this.rotationMotion = new Vec3d((double)rnd(minXZ, 0.03F), this.rotationMotion.y, this.rotationMotion.z);
      }

      if (this.rotationPoint.y <= 0.05) {
         this.rotationMotion = new Vec3d(this.rotationMotion.x, (double)rnd(minY, maxY), this.rotationMotion.z);
      }

      if (this.rotationPoint.z <= -(lengthZ - 0.05) / 2.0) {
         this.rotationMotion = new Vec3d(this.rotationMotion.x, this.rotationMotion.y, (double)rnd(minXZ, maxXZ));
      }

      ClientPlayerEntity player = this.getMC().player;
      if (!player.canSee(entity)) {
         if (this.wallsBypass.getValue() == WallsBypass.V1) {
            return entity.getPos().add((double)rnd(-0.15F, 0.15F), lengthY, (double)rnd(-0.15F, 0.15F));
         }

         if (this.wallsBypass.getValue() == WallsBypass.Zeltrix) {
            return entity.getPos().add((double)rnd(-0.08F, 0.08F), lengthY * 0.92 + (double)rnd(-0.04F, 0.04F), (double)rnd(-0.08F, 0.08F));
         }
      }

      float range = this.getRange();
      double rangeSq = (double)(this.attackRange.getFloat() * this.attackRange.getFloat());
      if (!this.lookingAt(this.rotationYaw, this.rotationPitch, range, this.getWallRange())) {
         float eyeHeight = entity.getEyeHeight(entity.getPose());
         Vec3d center = entity.getPos().add(0.0, (double)(eyeHeight / 2.0F), 0.0);
         float[] centerRot = anglesTo(player.getEyePos(), center);
         if (this.squaredDistanceFromEyes(center) <= rangeSq && this.lookingAt(centerRot[0], centerRot[1], range, 0.0F)) {
            this.rotationPoint = new Vec3d((double)rnd(-0.1F, 0.1F), (double)(eyeHeight / rnd(1.8F, 2.5F)), (double)rnd(-0.1F, 0.1F));
         } else {
            Vec3d eye = entity.getEyePos();
            float[] eyeRot = anglesTo(player.getEyePos(), eye);
            if (this.squaredDistanceFromEyes(eye) <= rangeSq && this.lookingAt(eyeRot[0], eyeRot[1], range, 0.0F)) {
               this.rotationPoint = new Vec3d(0.0, (double)(eyeHeight * 0.9F), 0.0);
            } else {
               float half = (float)(lengthX / 2.0);
               float[] xs = new float[]{-half * 0.8F, 0.0F, half * 0.8F};
               float[] ys = new float[]{0.3F, eyeHeight * 0.5F, eyeHeight * 0.85F};
               for (float x : xs) {
                  for (float z : xs) {
                     for (float y : ys) {
                        Vec3d candidate = new Vec3d(entity.getX() + (double)x, entity.getY() + (double)y, entity.getZ() + (double)z);
                        if (this.squaredDistanceFromEyes(candidate) <= rangeSq) {
                           float[] rot = anglesTo(player.getEyePos(), candidate);
                           if (this.lookingAt(rot[0], rot[1], range, 0.0F)) {
                              this.rotationPoint = new Vec3d((double)x, (double)y, (double)z);
                              return entity.getPos().add(this.rotationPoint);
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return entity.getPos().add(this.rotationPoint);
   }

   private static float rnd(float min, float max) {
      return min >= max ? min : min + ThreadLocalRandom.current().nextFloat() * (max - min);
   }
}
