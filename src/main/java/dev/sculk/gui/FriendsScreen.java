package dev.sculk.gui;

import dev.sculk.SculkClient;
import dev.sculk.gui.ui.ToolView;
import dev.sculk.gui.ui.Ui;
import dev.sculk.module.modules.client.Fps25;
import dev.sculk.render.Fonts;
import dev.sculk.render.Gfx;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Stand alone friends window, same look as the click GUI. */
public final class FriendsScreen extends Screen {
   private final ToolView.Friend view = new ToolView.Friend();
   private float x;
   private float y;
   private float w;
   private float h;

   public FriendsScreen() {
      super(Text.literal("Friends"));
   }

   @Override
   protected void init() {
      Ui.clearFocus();
   }

   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
   }

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      try {
         Ui.frame();
         Fonts.housekeeping();
         this.w = Math.min(260.0F, (float)this.width - 8.0F);
         this.h = Math.min(250.0F, (float)this.height - 8.0F);
         this.x = Math.round(((float)this.width - this.w) / 2.0F);
         this.y = Math.round(((float)this.height - this.h) / 2.0F);
         Gfx.begin(context);
         Gfx.rect(0.0F, 0.0F, (float)this.width, (float)this.height, 0x6B000000);
         Gfx.rrect(this.x, this.y, this.w, this.h, 4, Ui.WINDOW);
         Gfx.border(this.x, this.y, this.w, this.h, 4, Ui.LINE_STRONG);
         Gfx.rect(this.x + 12.0F, this.y + 15.0F, 4.0F, 4.0F, Ui.accent);
         Gfx.text("Friends", this.x + 22.0F, this.y + 12.0F, Ui.TEXT, Fonts.SEMIBOLD);
         Gfx.rect(this.x, this.y + 30.0F, this.w, 1.0F, Ui.LINE);
         this.view.render(this.x + 12.0F, this.y + 40.0F, this.w - 24.0F, this.h - 52.0F, mouseX, mouseY, true);
         Gfx.flush();
      } catch (Throwable error) {
         Gfx.reset();
      }
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      Ui.clearFocus();
      try {
         this.view.click((int)mouseX, (int)mouseY, button);
      } catch (Throwable ignored) {
         // ignore
      }

      return true;
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double amount) {
      this.view.wheel(amount);
      return true;
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (Ui.focus != null && Ui.focus.key(keyCode, modifiers)) {
         return true;
      }

      if (keyCode == 256) {
         this.close();
         return true;
      }

      return super.keyPressed(keyCode, scanCode, modifiers);
   }

   @Override
   public boolean charTyped(char chr, int modifiers) {
      if (Ui.focus != null) {
         Ui.focus.chr(chr);
         return true;
      }

      return super.charTyped(chr, modifiers);
   }

   @Override
   public void close() {
      Fps25 module = SculkClient.get(Fps25.class);
      if (module != null && module.isEnabled()) {
         module.setEnabled(false);
      } else {
         super.close();
      }
   }

   @Override
   public void removed() {
      Ui.clearFocus();
      Fps25 module = SculkClient.get(Fps25.class);
      if (module != null) {
         module.onScreenClosed();
      }
   }

   @Override
   public boolean shouldPause() {
      return false;
   }
}
