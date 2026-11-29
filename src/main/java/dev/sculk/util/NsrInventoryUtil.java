package dev.sculk.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Inventory helpers ported from Nursultan (nursultan.fabric.util.InventoryUtil) to 1.21.1.
 * Inventory index convention: 0-8 hotbar, 9-35 main inventory. Container slot ids of the player screen handler:
 * 9-35 main inventory, 36-44 hotbar, 45 offhand.
 */
public final class NsrInventoryUtil {
   private NsrInventoryUtil() {
   }

   public static int findItemInHotbar(Item item) {
      ClientPlayerEntity player = MinecraftClient.getInstance().player;
      if (player == null) {
         return -1;
      }

      for (int i = 0; i < 9; i++) {
         ItemStack stack = player.getInventory().getStack(i);
         if (!stack.isEmpty() && stack.getItem() == item) {
            return i;
         }
      }

      return -1;
   }

   public static int findItemInInventory(Item item) {
      ClientPlayerEntity player = MinecraftClient.getInstance().player;
      if (player == null) {
         return -1;
      }

      for (int i = 0; i < 36; i++) {
         ItemStack stack = player.getInventory().getStack(i);
         if (!stack.isEmpty() && stack.getItem() == item) {
            return i;
         }
      }

      return -1;
   }

   /** Swaps the given inventory slot with the offhand (button 40). Only valid while the player's own screen handler is active. */
   public static void moveToOffhand(int slot) {
      MinecraftClient mc = MinecraftClient.getInstance();
      ClientPlayerEntity player = mc.player;
      if (player == null || mc.interactionManager == null || slot < 0 || slot > 35) {
         return;
      }

      if (player.currentScreenHandler != player.playerScreenHandler) {
         return;
      }

      int containerSlot = slot < 9 ? slot + 36 : slot;
      mc.interactionManager.clickSlot(player.playerScreenHandler.syncId, containerSlot, 40, SlotActionType.SWAP, player);
   }
}
