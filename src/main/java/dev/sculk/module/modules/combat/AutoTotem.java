package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.util.NsrInventoryUtil;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * AutoTotem, ported from Nursultan (nursultan.fabric.module.combat.AutoTotem) to Fabric 1.21.1 / Yarn.
 * Moves a totem into the offhand when health is low, while falling far, while gliding, or when an end crystal is near,
 * and puts the previous offhand item back when the danger is over. Only acts while the player's own inventory handler is active.
 */
public final class AutoTotem extends Module {
   private final NumberSetting health = new NumberSetting("Health", 6.0, 1.0, 20.0, 0.5).describe("Totem when health + absorption is at or below this");
   private final BooleanSetting crystalCheck = new BooleanSetting("CrystalCheck", true).describe("Totem when an end crystal is within 6 blocks");
   private final BooleanSetting fallCheck = new BooleanSetting("FallCheck", true).describe("Totem after falling more than 5 blocks");
   private final BooleanSetting elytraCheck = new BooleanSetting("ElytraCheck", true).describe("Totem while gliding");

   private int swapBackSlot = -1;

   public AutoTotem() {
      super("AutoTotem", "Keeps a totem of undying in your offhand when it matters (Nursultan port)", Category.COMBAT);
      this.addSettings(this.health, this.crystalCheck, this.fallCheck, this.elytraCheck);
   }

   @Override
   public void onEnable() {
      this.swapBackSlot = -1;
   }

   @Override
   public void onDisable() {
      this.swapBackSlot = -1;
   }

   @Override
   public void onTick() {
      MinecraftClient client = this.getMC();
      ClientPlayerEntity player = client.player;
      if (player == null || client.world == null || client.interactionManager == null) {
         return;
      }

      boolean needTotem = player.getHealth() + player.getAbsorptionAmount() <= this.health.getFloat();
      if (!needTotem && this.fallCheck.get() && player.fallDistance > 5.0F) {
         needTotem = true;
      }

      if (!needTotem && this.elytraCheck.get() && player.isFallFlying()) {
         needTotem = true;
      }

      if (!needTotem && this.crystalCheck.get()) {
         for (Entity e : client.world.getEntities()) {
            if (e instanceof EndCrystalEntity && player.squaredDistanceTo(e) <= 36.0) {
               needTotem = true;
               break;
            }
         }
      }

      ItemStack offhand = player.getOffHandStack();
      if (needTotem) {
         if (offhand.getItem() != Items.TOTEM_OF_UNDYING) {
            int slot = NsrInventoryUtil.findItemInInventory(Items.TOTEM_OF_UNDYING);
            if (slot != -1) {
               if (this.swapBackSlot == -1 && !offhand.isEmpty()) {
                  this.swapBackSlot = slot;
               }

               NsrInventoryUtil.moveToOffhand(slot);
            }
         }
      } else if (this.swapBackSlot != -1) {
         NsrInventoryUtil.moveToOffhand(this.swapBackSlot);
         this.swapBackSlot = -1;
      }
   }
}
