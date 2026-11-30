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
   private final BooleanSetting dim = new BooleanSetting("Background Dim", true).describe("Darken the game behind the GUI");
   private final BooleanSetting background = new BooleanSetting("Background Art", true).describe("Character illustration behind the panels");
   private final NumberSetting imageOpacity = new NumberSetting("Art Opacity", 70.0, 10.0, 100.0, 1.0).describe("Strength of the illustration");
   private final BooleanSetting colorEditor = new BooleanSetting("Color Editor", false).describe("Theme picker panel");
   private final BooleanSetting configEditor = new BooleanSetting("Config Manager", false).describe("Save and load configs");
   private final BooleanSetting friendsPanel = new BooleanSetting("Friends Panel", false).describe("Friends list panel");
   private final NumberSetting theme = new NumberSetting("Theme", 0.0, 0.0, 4.0, 1.0).visibleWhen(() -> false);
   private boolean closing;

   public Fps15() {
      super("ClickGUI", "Opens the sculk interface", Category.CLIENT);
      this.addSettings(new Setting[]{this.dim, this.background, this.imageOpacity, this.colorEditor, this.configEditor, this.friendsPanel, this.theme});
      this.key(-1);
   }

   public int theme() {
      return this.theme.getInt();
   }

   public void setTheme(int index) {
      this.theme.setValue((double)index);
   }

   public boolean dim() {
      return this.dim.get();
   }

   public boolean background() {
      return this.background.get();
   }

   public float imageOpacity() {
      return this.imageOpacity.getFloat() / 100.0F;
   }

   public boolean colorEditor() {
      return this.colorEditor.get();
   }

   public boolean configEditor() {
      return this.configEditor.get();
   }

   public boolean friendsPanel() {
      return this.friendsPanel.get();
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

   // Eski ZeltrixGui/ClickGuiScreen/PanelScreen uyumlulugu (yeni GUI kullanmaz)
   public boolean blur() {
      return false;
   }

   public boolean fpsBoost() {
      return true;
   }

   public boolean snow() {
      return true;
   }

   public boolean descriptions() {
      return true;
   }
}
