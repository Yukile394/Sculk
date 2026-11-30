package dev.sculk.gui;

import dev.sculk.SculkClient;
import dev.sculk.module.modules.client.Fps25;
import dev.sculk.render.Gfx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Stand alone friends window, same look as the click GUI. */
public final class FriendsScreen extends Screen {
   private final FriendsPanel panel = new FriendsPanel();

   public FriendsScreen() {
      super(Text.literal("Friends"));
   }

   private float px() {
      return Math.round(((float)this.width - FriendsPanel.W) / 2.0F);
   }

   private float py() {
      return Math.max(8.0F, Math.round(((float)this.height - this.panel.height()) / 2.0F));
   }

   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
   }

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      try {
         Gfx.alpha = 1.0F;
         Gfx.pixel = (float)(1.0 / MinecraftClient.getInstance().getWindow().getScaleFactor());
         Gfx.scissorScale = 1.0F;
         Gfx.begin(context);
         Gfx.rect(0.0F, 0.0F, (float)this.width, (float)this.height, 0x6606050A);
         this.panel.render(this.px(), this.py());
         Gfx.flush();
      } catch (Throwable error) {
         Gfx.reset();
      }
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      try {
         if (!this.panel.contains(mouseX, mouseY, this.px(), this.py())) {
            this.panel.nameFocused = false;
            return true;
         }

         this.panel.click(mouseX, mouseY, this.px(), this.py());
      } catch (Throwable ignored) {
         // ignore
      }

      return true;
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (this.panel.key(keyCode)) {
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
      this.panel.chr(chr);
      return true;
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
