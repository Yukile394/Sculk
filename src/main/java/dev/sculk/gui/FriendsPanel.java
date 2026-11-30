package dev.sculk.gui;

import dev.sculk.render.Gfx;
import dev.sculk.render.SculkFont;
import dev.sculk.util.Friends;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

/** Friends list in the same style as the other floating panels. */
public final class FriendsPanel {
   public static final float W = 120.0F;
   private static final int MAX_ROWS = 9;
   public boolean nameFocused;
   public String name = "";
   private List<String> friends = new ArrayList<>();
   private List<String> online = new ArrayList<>();
   private long refreshedAt;

   private void refresh() {
      long now = System.currentTimeMillis();
      if (now - this.refreshedAt < 500L) {
         return;
      }

      this.refreshedAt = now;
      this.friends = Friends.names();
      List<String> quick = new ArrayList<>();
      try {
         MinecraftClient mc = MinecraftClient.getInstance();
         if (mc.player != null && mc.getNetworkHandler() != null) {
            String self = mc.player.getName().getString();
            for (PlayerListEntry entry : mc.getNetworkHandler().getPlayerList()) {
               String n = entry.getProfile().getName();
               if (n != null && !n.equalsIgnoreCase(self) && Friends.isAddable(n) && !Friends.contains(n) && !quick.contains(n) && quick.size() < 5) {
                  quick.add(n);
               }
            }
         }
      } catch (Throwable ignored) {
         // player list not available
      }

      this.online = quick;
   }

   public float height() {
      this.refresh();
      int rows = Math.min(MAX_ROWS, Math.max(1, this.friends.size()));
      float h = 46.0F + (float)rows * 18.5F + 8.0F;
      if (!this.online.isEmpty()) {
         h += 14.0F + (float)this.online.size() * 18.5F;
      }

      return h;
   }

   public void render(float x, float y) {
      this.refresh();
      float h = this.height();
      Gfx.roundedRectBorder(x, y, W, h, 8.5F, 0.5F, GuiPalette.basic, GuiPalette.outline);
      Gfx.textCentered(SculkFont.SEMIBOLD_9, "Friends", x + W * 0.5F, y + 7.0F, GuiPalette.TEXT);
      Gfx.roundedRectBorder(x + 8.0F, y + 24.0F, 68.0F, 16.0F, 3.0F, 0.5F, GuiPalette.fieldInactive, GuiPalette.outline);
      String shown = this.name.isEmpty() && !this.nameFocused ? "Name" : this.name + (this.nameFocused && System.currentTimeMillis() / 500L % 2L == 0L ? "_" : "");
      Gfx.text(SculkFont.REGULAR_6, shown, x + 11.0F, y + 29.0F, this.name.isEmpty() ? GuiPalette.INACTIVE_TEXT : GuiPalette.TEXT);
      Gfx.roundedRectBorder(x + 79.0F, y + 24.0F, 33.0F, 16.0F, 3.0F, 0.5F, GuiPalette.btnActive, GuiPalette.outline);
      Gfx.textCentered(SculkFont.REGULAR_6, "Add", x + 95.5F, y + 29.0F, GuiPalette.TEXT);
      float cy = y + 45.0F;
      if (this.friends.isEmpty()) {
         Gfx.textCentered(SculkFont.REGULAR_6, "No friends yet", x + W * 0.5F, cy + 6.0F, GuiPalette.INACTIVE_TEXT);
         cy += 18.5F;
      }

      for (int i = 0; i < this.friends.size() && i < MAX_ROWS; i++) {
         String f = this.friends.get(i);
         Gfx.roundedRectBorder(x + 8.0F, cy, W - 16.0F, 16.0F, 3.0F, 0.5F, GuiPalette.fieldInactive, GuiPalette.outline);
         Gfx.text(SculkFont.REGULAR_6, f, x + 12.0F, cy + 5.0F, GuiPalette.TEXT);
         Gfx.roundedRectBorder(x + W - 22.0F, cy + 2.5F, 11.0F, 11.0F, 2.0F, 0.5F, 0x88992222, GuiPalette.outline);
         Gfx.textCentered(SculkFont.REGULAR_6, "X", x + W - 16.5F, cy + 4.5F, GuiPalette.TEXT);
         cy += 18.5F;
      }

      if (!this.online.isEmpty()) {
         Gfx.text(SculkFont.REGULAR_6, "Online", x + 10.0F, cy + 3.0F, GuiPalette.INACTIVE_TEXT);
         cy += 14.0F;
         for (String f : this.online) {
            Gfx.roundedRectBorder(x + 8.0F, cy, W - 16.0F, 16.0F, 3.0F, 0.5F, GuiPalette.fieldInactive, GuiPalette.outline);
            Gfx.text(SculkFont.REGULAR_6, f, x + 12.0F, cy + 5.0F, GuiPalette.INACTIVE_TEXT);
            Gfx.roundedRectBorder(x + W - 33.0F, cy + 2.5F, 22.0F, 11.0F, 2.0F, 0.5F, GuiPalette.btnActive, GuiPalette.outline);
            Gfx.textCentered(SculkFont.REGULAR_6, "Add", x + W - 22.0F, cy + 4.5F, GuiPalette.TEXT);
            cy += 18.5F;
         }
      }
   }

   public boolean contains(double mx, double my, float x, float y) {
      return mx >= x && mx <= x + W && my >= y && my <= y + this.height();
   }

   /** @return true when the click was inside the panel body */
   public boolean click(double mx, double my, float x, float y) {
      this.nameFocused = false;
      if (mx >= x + 8.0F && mx <= x + 76.0F && my >= y + 24.0F && my <= y + 40.0F) {
         this.nameFocused = true;
         return true;
      }

      if (mx >= x + 79.0F && mx <= x + 112.0F && my >= y + 24.0F && my <= y + 40.0F) {
         this.submit();
         return true;
      }

      float cy = y + 45.0F;
      if (this.friends.isEmpty()) {
         cy += 18.5F;
      }

      for (int i = 0; i < this.friends.size() && i < MAX_ROWS; i++) {
         if (mx >= x + W - 22.0F && mx <= x + W - 11.0F && my >= cy + 2.5F && my <= cy + 13.5F) {
            Friends.remove(this.friends.get(i));
            this.refreshedAt = 0L;
            return true;
         }

         cy += 18.5F;
      }

      if (!this.online.isEmpty()) {
         cy += 14.0F;
         for (String f : this.online) {
            if (mx >= x + W - 33.0F && mx <= x + W - 11.0F && my >= cy + 2.5F && my <= cy + 13.5F) {
               Friends.add(f);
               this.refreshedAt = 0L;
               return true;
            }

            cy += 18.5F;
         }
      }

      return true;
   }

   private void submit() {
      if (!this.name.trim().isEmpty()) {
         Friends.add(this.name.trim());
         this.name = "";
         this.refreshedAt = 0L;
      }

      this.nameFocused = false;
   }

   public boolean key(int code) {
      if (!this.nameFocused) {
         return false;
      }

      if (code == 259 && !this.name.isEmpty()) {
         this.name = this.name.substring(0, this.name.length() - 1);
      } else if (code == 257 || code == 335) {
         this.submit();
      } else if (code == 256) {
         this.nameFocused = false;
      }

      return true;
   }

   public boolean chr(char c) {
      if (this.nameFocused && c >= ' ' && c != 127 && this.name.length() < 16) {
         this.name += c;
         return true;
      }

      return false;
   }
}
