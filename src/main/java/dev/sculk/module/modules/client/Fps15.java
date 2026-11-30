package dev.sculk.module.modules.client;

import dev.sculk.gui.HudEditorScreen;
import dev.sculk.gui.SculkGui;
import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ColorSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.module.setting.Setting;

public final class Fps15 extends Module {
   private final ColorSetting accent = new ColorSetting("Accent", 0x8A7AE8).describe("Highlight colour of the interface");
   private final NumberSetting dim = new NumberSetting("Dim", 42.0, 0.0, 80.0, 1.0).describe("How much the game behind the GUI is darkened");
   private final BooleanSetting background = new BooleanSetting("Background Art", true).describe("Character illustration inside the window");
   private final NumberSetting imageOpacity = new NumberSetting("Art Opacity", 55.0, 10.0, 100.0, 1.0).describe("Strength of the illustration");
   private final BooleanSetting animations = new BooleanSetting("Animations", true).describe("Short open and close fade");
   private final BooleanSetting descriptions = new BooleanSetting("Descriptions", true).describe("Show module and setting descriptions in the footer");
   private boolean closing;

   public Fps15() {
      super("ClickGUI", "Opens the sculk interface", Category.CLIENT);
      this.addSettings(new Setting[]{this.accent, this.dim, this.background, this.imageOpacity, this.animations, this.descriptions});
      this.key(-1);
   }

   public int accent() {
      return this.accent.getColor();
   }

   public float dim() {
      return this.dim.getFloat() / 100.0F;
   }

   public boolean background() {
      return this.background.get();
   }

   public float imageOpacity() {
      return this.imageOpacity.getFloat() / 100.0F;
   }

   public boolean animations() {
      return this.animations.get();
   }

   public boolean descriptions() {
      return this.descriptions.get();
   }

   @Override
   protected boolean playsToggleSound() {
      return false;
   }

   @Override
   protected boolean persistsEnabled() {
      return false;
   }

   @Override
   public void onEnable() {
      if (!(this.mc.currentScreen instanceof SculkGui) && !(this.mc.currentScreen instanceof HudEditorScreen)) {
         this.mc.setScreen(new SculkGui());
      }
   }

   @Override
   public void onDisable() {
      if (this.mc.currentScreen instanceof SculkGui) {
         this.closing = true;
         this.mc.setScreen(null);
         this.closing = false;
      }
   }

   public void onScreenClosed() {
      if (!this.closing && this.isEnabled()) {
         this.setEnabled(false);
      }
   }

   // Eski ZeltrixGui uyumlulugu (yeni GUI bunlari kullanmaz)
   public boolean blur() {
      return false;
   }

   public boolean fpsBoost() {
      return true;
   }

   public boolean snow() {
      return true;
   }
}
