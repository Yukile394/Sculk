package dev.sculk.module.modules.misc;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.KeySetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.render.Toasts;
import dev.sculk.util.Timer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/**
 * ElytraHelper, ported from ZeltrixWare: chest/elytra swap bind, firework bind and AutoFirework with the
 * Normal / Silent / Legit / HvH rocket modes.
 */
public final class ElytraHelper extends Module {
   public enum FireWorkMode { Normal, Silent, Legit, HvH }

   private final KeySetting switchButton = new KeySetting("SwitchButton", -1);
   private final KeySetting fireWorkButton = new KeySetting("FireWorkButton", -1);
   private final ModeSetting<FireWorkMode> fireWorkMode = new ModeSetting<>("FireWorkMode", FireWorkMode.Normal);
   private final BooleanSetting autoFirework = new BooleanSetting("AutoFirework", false);
   private final KeySetting legitFireworkKey = new KeySetting("Legit Key", -1).visibleWhen(() -> this.fireWorkMode.is(FireWorkMode.Legit));
   private final BooleanSetting slotReturn = new BooleanSetting("SlotReturn", true).visibleWhen(() -> this.fireWorkMode.is(FireWorkMode.Normal));
   private final NumberSetting delay = new NumberSetting("Delay", 100.0, 1.0, 1000.0, 1.0)
      .visibleWhen(() -> this.fireWorkMode.is(FireWorkMode.Normal) && this.slotReturn.get() || this.autoFirework.get());
   private final BooleanSetting delayBypass = new BooleanSetting("Delay-Bypass", false)
      .visibleWhen(() -> this.fireWorkMode.is(FireWorkMode.Normal) && this.slotReturn.get() || this.autoFirework.get());
   private final NumberSetting overshoot = new NumberSetting("Overshoot", 3.5, 3.0, 15.0, 0.1).visibleWhen(() -> this.autoFirework.get());
   private final BooleanSetting swing = new BooleanSetting("Swing", true);
   private final BooleanSetting fakeRotation = new BooleanSetting("Fake Rotation", false);
   private final BooleanSetting predict = new BooleanSetting("Predict", false).visibleWhen(() -> this.autoFirework.get());
   private final NumberSetting predictTicks = new NumberSetting("Predict Ticks", 2.0, 1.0, 5.0, 1.0)
      .visibleWhen(() -> this.autoFirework.get() && this.predict.get());
   private final NumberSetting predictLength = new NumberSetting("Predict Length", 2.0, 1.0, 20.0, 1.0)
      .visibleWhen(() -> this.autoFirework.get() && this.predict.get());
   private final NumberSetting driveBoost = new NumberSetting("Drive Boost", 1.5, 0.1, 5.0, 0.1)
      .visibleWhen(() -> this.autoFirework.get() && this.predict.get());

   private final Timer fireworkTimer = new Timer();
   private final Timer returnTimer = new Timer();
   private int returnSlot = -1;
   private int returnInvSlot = -1;
   private int bypassDelayOffset = 0;
   private int fakeRotState = 0;
   private int predictTimer = 0;
   private double currentOverrun = 0.0;

   public static boolean hasUsedFirework = false;

   public ElytraHelper() {
      super("ElytraHelper", "Elytra / chestplate swap bind and firework helper (ZeltrixWare port)", Category.MISC);
      this.addSettings(this.switchButton, this.fireWorkButton, this.fireWorkMode, this.autoFirework, this.legitFireworkKey, this.slotReturn,
         this.delay, this.delayBypass, this.overshoot, this.swing, this.fakeRotation, this.predict, this.predictTicks, this.predictLength,
         this.driveBoost);
   }

   @Override
   public void onEnable() {
      this.fireworkTimer.reset();
      this.returnTimer.reset();
   }

   @Override
   public void onDisable() {
      hasUsedFirework = false;
      this.predictTimer = 0;
      this.currentOverrun = 0.0;
   }

   private boolean keyDown(KeySetting key) {
      int k = key.getKey();
      MinecraftClient mc = this.getMC();
      return k >= 0 && mc.getWindow() != null && InputUtil.isKeyPressed(mc.getWindow().getHandle(), k);
   }

   @Override
   public void onTick() {
      MinecraftClient mc = this.getMC();
      ClientPlayerEntity player = mc.player;
      if (player == null || mc.world == null) {
         return;
      }

      if (mc.currentScreen == null) {
         if (this.keyDown(this.switchButton)) {
            this.swapChest(false);
         }

         if (player.isFallFlying() && (this.keyDown(this.fireWorkButton) || this.keyDown(this.legitFireworkKey))) {
            this.useFireWork();
         }
      }

      if (!player.isFallFlying()) {
         hasUsedFirework = false;
      }

      if (this.autoFirework.get() && player.isFallFlying() && mc.currentScreen == null) {
         long baseDelay = (long)this.delay.getInt();
         long syncedDelay = this.delayBypass.get() ? baseDelay + (long)this.bypassDelayOffset : baseDelay;
         Vec3d vel = player.getVelocity();
         double horizSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
         if (this.predict.get()) {
            this.predictTimer++;
            if (this.predictTimer >= this.predictLength.getInt()) {
               this.predictTimer = 0;
               this.currentOverrun = (double)(this.overshoot.getFloat() * this.driveBoost.getFloat());
            }

            double prevSpeed = Math.sqrt(Math.pow(player.getX() - player.prevX, 2.0) + Math.pow(player.getZ() - player.prevZ, 2.0));
            double accel = horizSpeed - prevSpeed;
            if (accel < 0.0) {
               horizSpeed += accel * (double)this.predictTicks.getInt();
            }
         } else {
            this.predictTimer = 0;
            this.currentOverrun = (double)this.overshoot.getFloat();
         }

         if (horizSpeed <= this.currentOverrun && this.fireworkTimer.elapsed() >= syncedDelay) {
            this.useFireWork();
            this.fireworkTimer.reset();
         }
      }

      if (this.returnSlot != -1 && this.returnTimer.elapsed() >= (long)this.delay.getInt() + (long)(this.delayBypass.get() ? this.bypassDelayOffset : 0)) {
         if (this.returnInvSlot != -1) {
            mc.interactionManager.clickSlot(player.playerScreenHandler.syncId, this.returnInvSlot, player.getInventory().selectedSlot,
               SlotActionType.SWAP, player);
            this.sendPacket(new CloseHandledScreenC2SPacket(player.playerScreenHandler.syncId));
            this.returnInvSlot = -1;
         }

         this.returnSlot = -1;
      }
   }

   // ───────────────────────────── helpers ─────────────────────────────

   private void sendPacket(net.minecraft.network.packet.Packet<?> packet) {
      MinecraftClient mc = this.getMC();
      if (mc.getNetworkHandler() != null) {
         mc.getNetworkHandler().sendPacket(packet);
      }
   }

   private void msg(String text) {
      Toasts.show(text);
   }

   private void clickSlot(int id) {
      MinecraftClient mc = this.getMC();
      if (id != -1 && mc.interactionManager != null && mc.player != null) {
         mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, id, 0, SlotActionType.PICKUP, mc.player);
      }
   }

   /** Screen handler slot id (hotbar 36-44, main 9-35) of the item, searched like ZeltrixWare (hotbar last), or -1. */
   private int findInInventory(Item item) {
      ClientPlayerEntity player = this.getMC().player;
      for (int i = 36; i >= 0; i--) {
         if (player.getInventory().getStack(i).isOf(item)) {
            return i < 9 ? i + 36 : i;
         }
      }

      return -1;
   }

   /** Hotbar index 0-8 of the item, or -1. */
   private int findInHotbar(Item item) {
      ClientPlayerEntity player = this.getMC().player;
      for (int i = 8; i >= 0; i--) {
         if (player.getInventory().getStack(i).isOf(item)) {
            return i;
         }
      }

      return -1;
   }

   private void swingMain(Hand hand) {
      if (this.swing.get()) {
         this.getMC().player.swingHand(hand);
      }
   }

   private void interact(Hand hand) {
      MinecraftClient mc = this.getMC();
      mc.interactionManager.interactItem(mc.player, hand);
   }

   /** Select hotbar slot {@code slot} on the client and tell the server (interactItem syncs it too). */
   private void selectSlot(int slot) {
      this.getMC().player.getInventory().selectedSlot = slot;
      this.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
   }

   // ───────────────────────────── firework ─────────────────────────────

   public void useFireWork() {
      MinecraftClient mc = this.getMC();
      ClientPlayerEntity player = mc.player;
      if (player == null || mc.interactionManager == null) {
         return;
      }

      hasUsedFirework = true;
      int fireWorkSlot = this.findInInventory(Items.FIREWORK_ROCKET);
      if (fireWorkSlot == -1) {
         this.msg("You've got no fireworks!");
         return;
      }

      float oldYaw = player.getYaw();
      float oldPitch = player.getPitch();
      boolean applyFakeRot = this.fakeRotation.get() && !this.swing.get();
      if (applyFakeRot) {
         float fireYaw = oldYaw;
         float firePitch = oldPitch;
         switch (this.fakeRotState) {
            case 0 -> fireYaw = oldYaw - 25.0F;
            case 1 -> fireYaw = oldYaw + 25.0F;
            case 2 -> fireYaw = oldYaw;
            case 3 -> {
               fireYaw = oldYaw - 25.0F;
               firePitch = oldPitch - 20.0F;
            }
            default -> {
               fireYaw = oldYaw + 25.0F;
               firePitch = oldPitch - 20.0F;
            }
         }

         this.fakeRotState = (this.fakeRotState + 1) % 5;
         player.setYaw(fireYaw);
         player.setPitch(firePitch);
      }

      FireWorkMode mode = this.fireWorkMode.getValue();
      int syncId = player.playerScreenHandler.syncId;
      if (mode == FireWorkMode.HvH) {
         if (player.getOffHandStack().getItem() == Items.FIREWORK_ROCKET) {
            this.interact(Hand.OFF_HAND);
            this.swingMain(Hand.OFF_HAND);
         } else {
            int hotbar = this.findInHotbar(Items.FIREWORK_ROCKET);
            if (hotbar != -1) {
               int current = player.getInventory().selectedSlot;
               this.selectSlot(hotbar);
               this.interact(Hand.MAIN_HAND);
               this.swingMain(Hand.MAIN_HAND);
               player.getInventory().selectedSlot = current;
               this.sendPacket(new UpdateSelectedSlotC2SPacket(current));
            } else {
               mc.interactionManager.clickSlot(syncId, fireWorkSlot, 40, SlotActionType.SWAP, player);
               this.interact(Hand.OFF_HAND);
               this.swingMain(Hand.OFF_HAND);
               mc.interactionManager.clickSlot(syncId, fireWorkSlot, 40, SlotActionType.SWAP, player);
            }
         }
      } else if (mode == FireWorkMode.Legit) {
         int current = player.getInventory().selectedSlot;
         if (fireWorkSlot == current + 36) {
            this.interact(Hand.MAIN_HAND);
            this.swingMain(Hand.MAIN_HAND);
         } else {
            mc.interactionManager.clickSlot(syncId, fireWorkSlot, current, SlotActionType.SWAP, player);
            this.interact(Hand.MAIN_HAND);
            this.swingMain(Hand.MAIN_HAND);
            mc.interactionManager.clickSlot(syncId, fireWorkSlot, current, SlotActionType.SWAP, player);
         }
      } else {
         int hotbar = this.findInHotbar(Items.FIREWORK_ROCKET);
         if (mode == FireWorkMode.Normal && this.slotReturn.get()) {
            this.returnSlot = player.getInventory().selectedSlot;
            this.returnInvSlot = hotbar != -1 ? -1 : fireWorkSlot;
            this.returnTimer.reset();
         }

         int saved = player.getInventory().selectedSlot;
         if (hotbar != -1) {
            this.selectSlot(hotbar);
         } else {
            mc.interactionManager.clickSlot(syncId, fireWorkSlot, player.getInventory().selectedSlot, SlotActionType.SWAP, player);
            this.sendPacket(new CloseHandledScreenC2SPacket(syncId));
         }

         this.interact(Hand.MAIN_HAND);
         this.swingMain(Hand.MAIN_HAND);
         if (mode == FireWorkMode.Silent) {
            if (hotbar != -1) {
               this.selectSlot(saved);
            } else {
               mc.interactionManager.clickSlot(syncId, fireWorkSlot, player.getInventory().selectedSlot, SlotActionType.SWAP, player);
               this.sendPacket(new CloseHandledScreenC2SPacket(syncId));
            }
         }
      }

      if (applyFakeRot) {
         player.setYaw(oldYaw);
         player.setPitch(oldPitch);
      }

      if (this.delayBypass.get()) {
         this.bypassDelayOffset++;
         if (this.bypassDelayOffset > 100) {
            this.bypassDelayOffset = 0;
         }
      }
   }

   // ───────────────────────────── chest swap ─────────────────────────────

   public static int getChestPlateSlot(ElytraHelper helper) {
      for (Item item : new Item[]{
         Items.NETHERITE_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.GOLDEN_CHESTPLATE, Items.IRON_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.LEATHER_CHESTPLATE
      }) {
         int slot = helper.findInInventory(item);
         if (slot != -1) {
            return slot;
         }
      }

      return -1;
   }

   private void swapChest(boolean disable) {
      ClientPlayerEntity player = this.getMC().player;
      int syncId = player.playerScreenHandler.syncId;
      if (player.getInventory().getStack(38).getItem() == Items.ELYTRA) {
         int slot = getChestPlateSlot(this);
         if (slot == -1) {
            this.msg("You don't have a chestplate!");
            return;
         }

         this.clickSlot(slot);
         this.clickSlot(6);
         this.clickSlot(slot);
         this.sendPacket(new CloseHandledScreenC2SPacket(syncId));
      } else {
         int slot = this.findInInventory(Items.ELYTRA);
         if (slot == -1) {
            this.msg("You don't have an elytra!");
            return;
         }

         this.clickSlot(slot);
         this.clickSlot(6);
         this.clickSlot(slot);
         this.sendPacket(new CloseHandledScreenC2SPacket(syncId));
      }
   }
}
