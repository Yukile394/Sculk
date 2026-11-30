package dev.sculk.gui;

import dev.sculk.SculkClient;
import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.modules.client.Fps15;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ButtonSetting;
import dev.sculk.module.setting.ColorSetting;
import dev.sculk.module.setting.KeySetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.module.setting.Setting;
import dev.sculk.module.setting.StringSetting;
import dev.sculk.render.Backdrop;
import dev.sculk.render.Fonts;
import dev.sculk.render.Gfx;
import dev.sculk.render.SculkFont;
import dev.sculk.render.Toasts;
import dev.sculk.util.ConfigManager;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Sculk click GUI. Layout, sizes and colours follow the Nursultan ClickGUI: one 120x275 panel per category, 102x17
 * module cards that grow with their settings, a pill with the hovered module's description at the top, a search bar
 * at the bottom, plus floating colour / config / friends panels. The background is the character illustration.
 */
public final class SculkGui extends Screen {
   private static final float PANEL_W = 120.0F;
   private static final float PANEL_H = 275.0F;
   private static final float HEADER_H = 24.0F;
   private static final float MOD_X_OFF = 9.0F;
   private static final float MOD_W = 102.0F;
   private static final float MOD_H = 17.0F;
   private static final float MOD_GAP = 3.0F;

   private static final Map<Category, float[]> POS = new EnumMap<>(Category.class);
   private static int lastInitW = -1;
   private static int lastInitH = -1;
   private static float colorEdX = 10.0F;
   private static float colorEdY = 50.0F;
   private static float configEdX = 140.0F;
   private static float configEdY = 50.0F;
   private static float friendsEdX = 280.0F;
   private static float friendsEdY = 50.0F;

   private final List<Category> cats = new ArrayList<>();
   private final Map<Category, List<Module>> modules = new EnumMap<>(Category.class);
   private final Map<Category, Float> scroll = new EnumMap<>(Category.class);
   private final Set<Module> expanded = new HashSet<>();
   private final List<Module> filtered = new ArrayList<>();
   private final FriendsPanel friendsPanel = new FriendsPanel();
   private Fps15 cfg;
   private float uiScale = 1.0F;
   private float fade;
   private boolean closing;
   private int failures;
   private long openedAt;
   private long lastFrame = System.nanoTime();

   private NumberSetting draggingSlider;
   private float sliderX;
   private float sliderW;
   private ColorSetting draggingColor;
   private int colorDragMode;
   private float colorBoxX;
   private float colorBoxY;
   private float colorBoxW;
   private final float[] hsv = new float[3];
   private Category draggingPanel;
   private float dragOffsetX;
   private float dragOffsetY;
   private int draggingEditor; // 1 color, 2 config, 3 friends
   private KeySetting listeningKey;
   private Module listeningModule;
   private String searchQuery = "";
   private boolean searchFocused;
   private String newConfigName = "";
   private boolean configNameFocused;
   private List<String> configCache = new ArrayList<>();
   private long configCacheAt;

   public SculkGui() {
      super(Text.literal("sculk"));
      this.openedAt = System.currentTimeMillis();
      try {
         this.cfg = SculkClient.get(Fps15.class);
      } catch (Throwable ignored) {
         this.cfg = null;
      }

      for (Category category : Category.values()) {
         List<Module> list = new ArrayList<>(SculkClient.byCategory(category));
         if (!list.isEmpty()) {
            this.cats.add(category);
            this.modules.put(category, list);
            this.scroll.put(category, 0.0F);
         }
      }

      if (this.cfg != null) {
         GuiPalette.apply(this.cfg.theme());
      }
   }

   // ==========================================================================================================
   // Layout
   // ==========================================================================================================

   private float computeUiScale() {
      int n = Math.max(1, this.cats.size());
      float neededW = (float)n * PANEL_W + (float)(n - 1) * 6.0F + 20.0F;
      float neededH = PANEL_H + 68.0F;
      float sx = (float)this.width / neededW;
      float sy = (float)this.height / neededH;
      return Math.max(0.45F, Math.min(1.0F, Math.min(1.0F, Math.min(sx, sy))));
   }

   private float virtW() {
      return (float)this.width / this.uiScale;
   }

   private float virtH() {
      return (float)this.height / this.uiScale;
   }

   @Override
   protected void init() {
      this.uiScale = this.computeUiScale();
      if (lastInitW != this.width || lastInitH != this.height || POS.isEmpty()) {
         float vw = this.virtW();
         float vh = this.virtH();
         float gap = 6.0F;
         int n = Math.max(1, this.cats.size());
         float totalW = (float)n * PANEL_W + (float)(n - 1) * gap;
         float startX = Math.max(8.0F, (vw - totalW) * 0.5F);
         float startY = Math.max(24.0F, (vh - PANEL_H) * 0.5F - 8.0F);
         POS.clear();
         for (int i = 0; i < this.cats.size(); i++) {
            POS.put(this.cats.get(i), new float[]{startX + (float)i * (PANEL_W + gap), startY});
         }

         colorEdX = 10.0F;
         colorEdY = Math.max(24.0F, startY);
         configEdX = Math.max(140.0F, vw - 130.0F);
         configEdY = Math.max(24.0F, startY);
         friendsEdX = Math.max(10.0F, vw - 260.0F);
         friendsEdY = Math.max(24.0F, startY + 150.0F);
         lastInitW = this.width;
         lastInitH = this.height;
      }

      // a category that was not laid out yet (module list changed): give it a default slot
      for (Category category : this.cats) {
         if (!POS.containsKey(category)) {
            POS.put(category, new float[]{8.0F, 24.0F});
         }
      }
   }

   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
   }

   @Override
   public boolean shouldPause() {
      return false;
   }

   @Override
   public void close() {
      this.requestClose();
   }

   private void requestClose() {
      if (this.closing) {
         return;
      }

      this.closing = true;
      this.searchFocused = false;
      this.configNameFocused = false;
      this.listeningKey = null;
      this.listeningModule = null;
   }

   private void finishClose() {
      MinecraftClient mc = MinecraftClient.getInstance();
      try {
         if (this.cfg != null && this.cfg.isEnabled()) {
            this.cfg.setEnabled(false);
            if (mc.currentScreen == this) {
               mc.setScreen(null);
            }
         } else {
            mc.setScreen(null);
         }
      } catch (Throwable error) {
         mc.setScreen(null);
      }
   }

   @Override
   public void removed() {
      try {
         ConfigManager.save(SculkClient.modules());
      } catch (Throwable ignored) {
         // saving is best effort
      }

      if (this.cfg != null) {
         this.cfg.onScreenClosed();
      }
   }

   // ==========================================================================================================
   // Heights
   // ==========================================================================================================

   private float getSettingHeight(Setting<?> s) {
      if (s instanceof NumberSetting) {
         return 24.0F;
      } else if (s instanceof ModeSetting<?> ms) {
         float rowX = 4.0F;
         int rows = 1;
         for (int i = 0; i < ms.values().length; i++) {
            float chipW = (float)SculkFont.REGULAR_6.width(ms.display(i)) + 8.0F;
            if (rowX + chipW > MOD_W - 4.0F && rowX > 4.0F) {
               rows++;
               rowX = 4.0F;
            }

            rowX += chipW + 2.5F;
         }

         return 14.0F + (float)rows * 12.5F + 2.0F;
      } else if (s instanceof StringSetting) {
         return 26.0F;
      } else if (s instanceof ColorSetting) {
         return s == this.draggingColor || this.openColors.contains(s) ? 15.0F + 54.0F : 15.0F;
      }

      return 15.0F;
   }

   private final Set<ColorSetting> openColors = new HashSet<>();

   private static boolean visible(Setting<?> s) {
      try {
         return s.isVisible();
      } catch (Throwable error) {
         return true;
      }
   }

   private float getModuleCardHeight(Module m) {
      if (!this.expanded.contains(m)) {
         return MOD_H;
      }

      float h = MOD_H;
      for (Setting<?> s : m.settings()) {
         if (visible(s)) {
            h += this.getSettingHeight(s);
         }
      }

      return h + 2.0F;
   }

   private List<Module> filteredFor(Category cat) {
      this.filtered.clear();
      String q = this.searchQuery.toLowerCase(Locale.ROOT).trim();
      List<Module> all = this.modules.get(cat);
      if (all == null) {
         return this.filtered;
      }

      for (Module m : all) {
         if (q.isEmpty() || m.getName().toLowerCase(Locale.ROOT).contains(q)) {
            this.filtered.add(m);
         }
      }

      return this.filtered;
   }

   private List<String> configs() {
      long now = System.currentTimeMillis();
      if (now - this.configCacheAt > 500L) {
         this.configCacheAt = now;
         try {
            this.configCache = ConfigManager.list();
         } catch (Throwable ignored) {
            this.configCache = new ArrayList<>();
         }
      }

      return this.configCache;
   }

   // ==========================================================================================================
   // Rendering
   // ==========================================================================================================

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      long now = System.nanoTime();
      float dt = Math.min((float)(now - this.lastFrame) / 1.0E9F, 0.05F);
      this.lastFrame = now;
      float target = this.closing ? 0.0F : 1.0F;
      this.fade = this.fade + (target - this.fade) * (1.0F - (float)Math.exp((double)(-18.0F * dt)));
      if (Math.abs(target - this.fade) < 0.01F) {
         this.fade = target;
      }

      if (this.closing && this.fade <= 0.02F) {
         this.finishClose();
         return;
      }

      boolean pushed = false;
      try {
         this.uiScale = this.computeUiScale();
         MinecraftClient mc = MinecraftClient.getInstance();
         double scaleFactor = mc.getWindow().getScaleFactor();
         Gfx.alpha = this.fade;
         Gfx.pixel = (float)(1.0 / (scaleFactor * (double)this.uiScale));
         Gfx.scissorScale = this.uiScale;

         // background: darkening + character illustration, drawn at full screen size
         Gfx.begin(context);
         if (this.cfg == null || this.cfg.dim()) {
            Gfx.rect(0.0F, 0.0F, (float)this.width, (float)this.height, 0x6606050A);
         }

         Gfx.flush();
         if (this.cfg == null || this.cfg.background()) {
            Backdrop.draw(context, 0.0F, 0.0F, (float)this.width, (float)this.height, this.cfg == null ? 0.6F : this.cfg.imageOpacity());
         }

         context.getMatrices().push();
         pushed = true;
         context.getMatrices().scale(this.uiScale, this.uiScale, 1.0F);
         Gfx.begin(context);
         this.draw(context, (float)mouseX / this.uiScale, (float)mouseY / this.uiScale);
         this.failures = 0;
      } catch (Throwable error) {
         Gfx.reset();
         this.failures++;
         if (this.failures == 1) {
            org.slf4j.LoggerFactory.getLogger("sculk").error("ClickGUI render error", error);
         }

         if (this.failures >= 4) {
            Toasts.show("GUI error, closed");
            this.finishClose();
         }
      } finally {
         if (pushed) {
            try {
               context.getMatrices().pop();
            } catch (Throwable ignored) {
               // matrix stack already unwound
            }
         }

         Gfx.alpha = 1.0F;
      }

      try {
         Toasts.render(context);
      } catch (Throwable ignored) {
         // toast problems are cosmetic
      }
   }

   private void draw(DrawContext context, float mX, float mY) {
      float vw = this.virtW();
      float vh = this.virtH();
      if (this.draggingSlider != null) {
         this.updateSlider(mX);
      }

      if (this.draggingColor != null) {
         this.updateColor(mX, mY);
      }

      if (this.draggingPanel != null) {
         float[] pos = POS.get(this.draggingPanel);
         if (pos != null) {
            pos[0] = mX - this.dragOffsetX;
            pos[1] = mY - this.dragOffsetY;
         }
      }

      if (this.draggingEditor == 1) {
         colorEdX = mX - this.dragOffsetX;
         colorEdY = mY - this.dragOffsetY;
      } else if (this.draggingEditor == 2) {
         configEdX = mX - this.dragOffsetX;
         configEdY = mY - this.dragOffsetY;
      } else if (this.draggingEditor == 3) {
         friendsEdX = mX - this.dragOffsetX;
         friendsEdY = mY - this.dragOffsetY;
      }

      SculkFont titleFont = SculkFont.MEDIUM_12;
      SculkFont modFont = SculkFont.REGULAR_85;
      SculkFont dotsFont = SculkFont.SEMIBOLD_9;
      SculkFont setFont = SculkFont.REGULAR_7;
      SculkFont smallFont = SculkFont.REGULAR_6;
      Module hoveredModule = null;

      for (Category cat : this.cats) {
         float[] pos = POS.get(cat);
         if (pos == null) {
            continue;
         }

         float px = pos[0];
         float py = pos[1];
         float sc = this.scroll.getOrDefault(cat, 0.0F);
         List<Module> mods = this.filteredFor(cat);
         float totalContentH = 0.0F;
         for (Module m : mods) {
            totalContentH += this.getModuleCardHeight(m) + MOD_GAP;
         }

         float viewH = PANEL_H - HEADER_H - 5.0F;
         float maxScroll = Math.max(0.0F, totalContentH - viewH + 5.0F);
         if (sc > maxScroll) {
            sc = maxScroll;
            this.scroll.put(cat, sc);
         }

         Gfx.roundedRectBorder(px, py, PANEL_W, PANEL_H, 8.5F, 0.5F, GuiPalette.basic, GuiPalette.outline);
         Gfx.textCentered(titleFont, cat.label, px + PANEL_W * 0.5F, py + 6.5F, GuiPalette.TEXT);
         if (maxScroll > 0.0F) {
            float trackH = 239.0F;
            float thumbH = Math.max(18.0F, trackH * (viewH / Math.max(1.0F, totalContentH)));
            float thumbY = py + 28.0F + (trackH - thumbH) * (sc / maxScroll);
            Gfx.roundedRect(px + PANEL_W - 5.5F, thumbY, 2.0F, thumbH, 1.0F, GuiPalette.scrollbar);
         }

         Gfx.flush();
         Gfx.scissor(px + 5.0F, py + HEADER_H, px + PANEL_W - 5.0F, py + HEADER_H + viewH);
         try {
            float curY = py + 28.0F - sc;
            float mx = px + MOD_X_OFF;
            for (Module m : mods) {
               float cardH = this.getModuleCardHeight(m);
               if (curY + cardH >= py + HEADER_H && curY <= py + PANEL_H) {
                  if (mX >= mx && mX <= mx + MOD_W && mY >= Math.max(py + HEADER_H, curY) && mY <= Math.min(py + PANEL_H, curY + MOD_H)) {
                     hoveredModule = m;
                  }

                  this.drawModule(m, mx, curY, cardH, mX, mY, modFont, dotsFont, setFont, smallFont);
               }

               curY += cardH + MOD_GAP;
            }

            Gfx.flush();
         } finally {
            Gfx.endScissor();
         }
      }

      if (this.cfg != null && this.cfg.colorEditor()) {
         this.drawColorEditor(dotsFont, setFont);
      }

      if (this.cfg != null && this.cfg.configEditor()) {
         this.drawConfigEditor(dotsFont, smallFont);
      }

      if (this.cfg != null && this.cfg.friendsPanel()) {
         this.friendsPanel.render(friendsEdX, friendsEdY);
      }

      // description pill at the top
      if (hoveredModule != null) {
         String desc = hoveredModule.getDescription();
         if (desc != null && !desc.isEmpty()) {
            float dw = (float)SculkFont.MEDIUM_75.width(desc);
            float pillW = dw + 14.0F;
            float pillX = (vw - pillW) * 0.5F;
            Gfx.roundedRectBorder(pillX, 6.0F, pillW, 17.0F, 8.0F, 0.5F, GuiPalette.basic, GuiPalette.outline);
            Gfx.textCentered(SculkFont.MEDIUM_75, desc, vw * 0.5F, 11.0F, GuiPalette.TEXT);
         }
      }

      // bottom search bar
      float searchW = 136.0F;
      float searchH = 18.0F;
      float searchX = (vw - searchW) * 0.5F;
      float searchY = vh - 34.0F;
      Gfx.roundedRectBorder(searchX, searchY, searchW, searchH, 4.5F, 0.5F, GuiPalette.basic, GuiPalette.outline);
      String searchTxt = this.searchQuery.isEmpty() && !this.searchFocused
         ? "Search"
         : this.searchQuery + (this.searchFocused && System.currentTimeMillis() / 500L % 2L == 0L ? "_" : "");
      Gfx.text(setFont, searchTxt, searchX + 7.0F, searchY + 5.5F, this.searchQuery.isEmpty() && !this.searchFocused ? GuiPalette.INACTIVE_TEXT : GuiPalette.TEXT);

      if (this.ctrlG()) {
         String[] tips = new String[]{
            "Bind module key - Middle click / Shift + Left click on module",
            "Hold or toggle bind - Alt + Middle click on module",
            "Search modules - CTRL + F",
            "Move panels - drag the panel title"
         };
         float ty = searchY - (float)tips.length * 11.0F - 4.0F;
         for (String tip : tips) {
            Gfx.textCentered(smallFont, tip, vw * 0.5F, ty, GuiPalette.TEXT);
            ty += 11.0F;
         }
      } else {
         Gfx.textCentered(smallFont, "Additional options - CTRL + G (Hold)", vw * 0.5F, searchY + 21.0F, GuiPalette.INACTIVE_TEXT);
      }

      this.drawProfile(context, vh, dotsFont, setFont);
      Gfx.flush();
   }

   private boolean down(int key) {
      try {
         return GLFW.glfwGetKey(MinecraftClient.getInstance().getWindow().getHandle(), key) == GLFW.GLFW_PRESS;
      } catch (Throwable error) {
         return false;
      }
   }

   private boolean ctrlG() {
      return (this.down(GLFW.GLFW_KEY_LEFT_CONTROL) || this.down(GLFW.GLFW_KEY_RIGHT_CONTROL)) && this.down(GLFW.GLFW_KEY_G);
   }

   private void drawModule(Module m, float mx, float curY, float cardH, float mX, float mY, SculkFont modFont, SculkFont dotsFont, SculkFont setFont, SculkFont smallFont) {
      int cardFill = m.isEnabled() ? GuiPalette.fieldActive : GuiPalette.fieldInactive;
      Gfx.roundedRectBorder(mx, curY, MOD_W, cardH, 3.5F, 0.5F, cardFill, GuiPalette.outline);
      int nameCol = m.isEnabled() ? GuiPalette.TEXT : GuiPalette.INACTIVE_TEXT;
      String label = this.listeningModule == m ? "Press any button..." : m.getName();
      Gfx.text(modFont, label, mx + 4.0F, curY + 4.5F, nameCol);
      boolean hasSettings = !m.settings().isEmpty();
      if (m.getKey() > 0 && this.listeningModule != m) {
         String kStr = "[" + formatKey(m.getKey()) + (m.isHoldBind() ? "*" : "") + "]";
         int kw = smallFont.width(kStr);
         float kx = mx + MOD_W - (float)kw - 4.0F - (hasSettings ? 9.5F : 0.0F);
         if (kx > mx + 6.0F + (float)modFont.width(label)) {
            Gfx.text(smallFont, kStr, kx, curY + 5.5F, GuiPalette.INACTIVE_TEXT);
         }
      }

      if (hasSettings) {
         int dotsW = dotsFont.width("...");
         Gfx.text(dotsFont, "...", mx + MOD_W - (float)dotsW - 6.0F, curY + 2.5F, GuiPalette.TEXT);
      }

      if (!this.expanded.contains(m)) {
         return;
      }

      float sy = curY + MOD_H;
      for (Setting<?> s : m.settings()) {
         if (!visible(s)) {
            continue;
         }

         float sh = this.getSettingHeight(s);
         if (s instanceof BooleanSetting bs) {
            Gfx.text(setFont, s.getName(), mx + 4.0F, sy + 4.0F, GuiPalette.TEXT);
            float cbX = mx + MOD_W - 14.0F;
            float cbY = sy + sh * 0.5F - 5.0F;
            Gfx.roundedRectBorder(cbX, cbY, 10.0F, 10.0F, 2.5F, 0.5F, 0x00000000, GuiPalette.outline);
            if (bs.get()) {
               Gfx.line(cbX + 2.3F, cbY + 5.3F, cbX + 4.2F, cbY + 7.2F, 1.2F, GuiPalette.SWITCH_ON);
               Gfx.line(cbX + 4.2F, cbY + 7.2F, cbX + 7.8F, cbY + 2.8F, 1.2F, GuiPalette.SWITCH_ON);
            } else {
               Gfx.line(cbX + 3.2F, cbY + 3.2F, cbX + 6.8F, cbY + 6.8F, 1.0F, GuiPalette.SWITCH_OFF);
               Gfx.line(cbX + 6.8F, cbY + 3.2F, cbX + 3.2F, cbY + 6.8F, 1.0F, GuiPalette.SWITCH_OFF);
            }
         } else if (s instanceof NumberSetting ns) {
            String valStr = ns.display();
            Gfx.text(setFont, s.getName(), mx + 4.0F, sy + 4.0F, GuiPalette.TEXT);
            int valW = smallFont.width(valStr);
            Gfx.roundedRectBorder(mx + MOD_W - 8.0F - (float)valW, sy + 3.0F, (float)valW + 4.0F, 10.0F, 2.0F, 0.5F, GuiPalette.slider, GuiPalette.outline);
            Gfx.text(smallFont, valStr, mx + MOD_W - 6.0F - (float)valW, sy + 4.5F, GuiPalette.TEXT);
            float pct = Math.max(0.0F, Math.min(1.0F, (float)ns.fraction()));
            float trackW = MOD_W - 10.0F;
            float fillW = pct * trackW;
            Gfx.roundedRectBorder(mx + 5.0F, sy + sh - 8.0F, trackW, 4.0F, 2.0F, 0.5F, 0x00000000, GuiPalette.outline);
            if (fillW > 1.0F) {
               Gfx.roundedRect(mx + 5.5F, sy + sh - 7.5F, Math.max(1.5F, fillW - 1.0F), 3.0F, 1.5F, GuiPalette.slider);
            }

            float thumbX = Math.max(mx + 4.0F, Math.min(mx + MOD_W - 12.0F, mx + fillW));
            Gfx.roundedRect(thumbX + 0.5F, sy + sh - 9.5F, 7.0F, 7.0F, 3.5F, 0xFFFFFFFF);
         } else if (s instanceof ModeSetting<?> ms) {
            Gfx.text(setFont, s.getName(), mx + 4.0F, sy + 3.0F, GuiPalette.TEXT);
            float chipX = mx + 4.0F;
            float chipY = sy + 13.0F;
            for (int i = 0; i < ms.values().length; i++) {
               String mode = ms.display(i);
               float chipW = (float)smallFont.width(mode) + 8.0F;
               if (chipX + chipW > mx + MOD_W - 4.0F && chipX > mx + 4.0F) {
                  chipX = mx + 4.0F;
                  chipY += 12.5F;
               }

               boolean active = i == ms.index();
               Gfx.roundedRectBorder(chipX, chipY, chipW, 10.5F, 2.5F, 0.5F, active ? GuiPalette.btnActive : GuiPalette.btnInactive, GuiPalette.outline);
               Gfx.textCentered(smallFont, mode, chipX + chipW * 0.5F, chipY + 2.0F, active ? GuiPalette.TEXT : GuiPalette.INACTIVE_TEXT);
               chipX += chipW + 2.5F;
            }
         } else if (s instanceof KeySetting ks) {
            String kName = this.listeningKey == ks ? "..." : formatKey(ks.getKey());
            Gfx.text(setFont, s.getName(), mx + 4.0F, sy + 4.0F, GuiPalette.TEXT);
            int kw = smallFont.width(kName);
            Gfx.roundedRectBorder(mx + MOD_W - 8.0F - (float)kw, sy + 2.5F, (float)kw + 4.0F, 10.0F, 2.0F, 0.5F, GuiPalette.btnInactive, GuiPalette.outline);
            Gfx.text(smallFont, kName, mx + MOD_W - 6.0F - (float)kw, sy + 4.0F, GuiPalette.TEXT);
         } else if (s instanceof StringSetting ss) {
            Gfx.text(setFont, s.getName(), mx + 4.0F, sy + 3.0F, GuiPalette.TEXT);
            boolean focused = this.stringFocus == ss;
            Gfx.roundedRectBorder(mx + 4.0F, sy + 13.0F, MOD_W - 8.0F, 10.5F, 2.5F, 0.5F, focused ? GuiPalette.btnActive : GuiPalette.btnInactive, GuiPalette.outline);
            String v = ss.getValue();
            String shown = focused && System.currentTimeMillis() / 500L % 2L == 0L ? v + "_" : v;
            while (shown.length() > 1 && smallFont.width(shown) > (int)MOD_W - 16) {
               shown = shown.substring(1);
            }

            Gfx.text(smallFont, shown, mx + 8.0F, sy + 15.0F, GuiPalette.TEXT);
         } else if (s instanceof ButtonSetting) {
            Gfx.roundedRectBorder(mx + 4.0F, sy + 1.5F, MOD_W - 8.0F, 12.0F, 2.5F, 0.5F, GuiPalette.btnActive, GuiPalette.outline);
            Gfx.textCentered(smallFont, s.getName(), mx + MOD_W * 0.5F, sy + 4.0F, GuiPalette.TEXT);
         } else if (s instanceof ColorSetting cs) {
            Gfx.text(setFont, s.getName(), mx + 4.0F, sy + 4.0F, GuiPalette.TEXT);
            Gfx.roundedRectBorder(mx + MOD_W - 22.0F, sy + 2.5F, 16.0F, 10.0F, 2.0F, 0.5F, cs.getColor(), GuiPalette.outline);
            if (this.openColors.contains(cs)) {
               float[] h = new float[3];
               Ui_toHsv(cs.getColor(), h, this.draggingColor == cs ? this.hsv : null);
               float bx = mx + 5.0F;
               float bw = MOD_W - 10.0F;
               float by = sy + 17.0F;
               int pure = hsvToRgb(h[0], 1.0F, 1.0F);
               Gfx.gradH(bx, by, bw, 32.0F, 0xFFFFFFFF, pure);
               Gfx.gradV(bx, by, bw, 32.0F, 0x00000000, 0xFF000000);
               Gfx.roundedRectBorder(bx, by, bw, 32.0F, 1.0F, 0.5F, 0x00000000, GuiPalette.outline);
               float kx = bx + h[1] * bw;
               float ky = by + (1.0F - h[2]) * 32.0F;
               Gfx.roundedRectBorder(kx - 2.5F, ky - 2.5F, 5.0F, 5.0F, 2.5F, 0.8F, 0x00000000, 0xFFFFFFFF);
               float hy = by + 36.0F;
               float seg = bw / 6.0F;
               for (int i = 0; i < 6; i++) {
                  Gfx.gradH(bx + seg * (float)i, hy, seg + 0.5F, 7.0F, hsvToRgb((float)i / 6.0F, 1.0F, 1.0F), hsvToRgb((float)(i + 1) / 6.0F, 1.0F, 1.0F));
               }

               Gfx.roundedRectBorder(bx, hy, bw, 7.0F, 1.0F, 0.5F, 0x00000000, GuiPalette.outline);
               Gfx.roundedRect(bx + h[0] * (bw - 2.0F), hy - 1.0F, 2.0F, 9.0F, 1.0F, 0xFFFFFFFF);
            }
         }

         sy += sh;
      }
   }

   private StringSetting stringFocus;

   // ---- floating panels --------------------------------------------------------------------------------------

   private void drawColorEditor(SculkFont dotsFont, SculkFont setFont) {
      float ew = 120.0F;
      float eh = 138.0F;
      Gfx.roundedRectBorder(colorEdX, colorEdY, ew, eh, 8.5F, 0.5F, GuiPalette.basic, GuiPalette.outline);
      Gfx.textCentered(dotsFont, "Color Editor", colorEdX + ew * 0.5F, colorEdY + 7.0F, GuiPalette.TEXT);
      for (int i = 0; i < GuiPalette.NAMES.length; i++) {
         float ty = colorEdY + 24.0F + (float)i * 21.0F;
         boolean act = GuiPalette.index == i;
         Gfx.roundedRectBorder(colorEdX + 8.0F, ty, ew - 16.0F, 18.0F, 3.5F, 0.5F, act ? GuiPalette.fieldActive : GuiPalette.fieldInactive, GuiPalette.outline);
         Gfx.textCentered(setFont, GuiPalette.NAMES[i], colorEdX + ew * 0.5F, ty + 5.5F, act ? GuiPalette.TEXT : GuiPalette.INACTIVE_TEXT);
      }
   }

   private float configEditorHeight() {
      return Math.max(115.0F, 68.0F + (float)this.configs().size() * 19.0F);
   }

   private void drawConfigEditor(SculkFont dotsFont, SculkFont smallFont) {
      List<String> cfgs = this.configs();
      float ew = 120.0F;
      float eh = this.configEditorHeight();
      Gfx.roundedRectBorder(configEdX, configEdY, ew, eh, 8.5F, 0.5F, GuiPalette.basic, GuiPalette.outline);
      Gfx.textCentered(dotsFont, "Config Manager", configEdX + ew * 0.5F, configEdY + 7.0F, GuiPalette.TEXT);
      Gfx.roundedRectBorder(configEdX + 8.0F, configEdY + 24.0F, 68.0F, 16.0F, 3.0F, 0.5F, GuiPalette.fieldInactive, GuiPalette.outline);
      String cname = this.newConfigName.isEmpty() && !this.configNameFocused
         ? "Name"
         : this.newConfigName + (this.configNameFocused && System.currentTimeMillis() / 500L % 2L == 0L ? "_" : "");
      Gfx.text(smallFont, cname, configEdX + 11.0F, configEdY + 29.0F, this.newConfigName.isEmpty() ? GuiPalette.INACTIVE_TEXT : GuiPalette.TEXT);
      Gfx.roundedRectBorder(configEdX + 79.0F, configEdY + 24.0F, 33.0F, 16.0F, 3.0F, 0.5F, GuiPalette.btnActive, GuiPalette.outline);
      Gfx.textCentered(smallFont, "Create", configEdX + 95.5F, configEdY + 29.0F, GuiPalette.TEXT);
      float cy = configEdY + 45.0F;
      if (cfgs.isEmpty()) {
         Gfx.textCentered(smallFont, "No saved configs", configEdX + ew * 0.5F, cy + 12.0F, GuiPalette.INACTIVE_TEXT);
      } else {
         for (String c : cfgs) {
            Gfx.roundedRectBorder(configEdX + 8.0F, cy, ew - 16.0F, 16.0F, 3.0F, 0.5F, GuiPalette.fieldInactive, GuiPalette.outline);
            Gfx.text(smallFont, c, configEdX + 12.0F, cy + 5.0F, GuiPalette.TEXT);
            Gfx.roundedRectBorder(configEdX + ew - 46.0F, cy + 2.5F, 22.0F, 11.0F, 2.0F, 0.5F, GuiPalette.btnActive, GuiPalette.outline);
            Gfx.textCentered(smallFont, "Load", configEdX + ew - 35.0F, cy + 4.5F, GuiPalette.TEXT);
            Gfx.roundedRectBorder(configEdX + ew - 22.0F, cy + 2.5F, 11.0F, 11.0F, 2.0F, 0.5F, 0x88992222, GuiPalette.outline);
            Gfx.textCentered(smallFont, "X", configEdX + ew - 16.5F, cy + 4.5F, GuiPalette.TEXT);
            cy += 18.5F;
         }
      }
   }

   private void drawProfile(DrawContext context, float vh, SculkFont dotsFont, SculkFont setFont) {
      MinecraftClient mc = MinecraftClient.getInstance();
      float profY = vh - 36.0F;
      Gfx.roundedRect(4.0F, profY - 0.5F, 33.0F, 33.0F, 5.0F, 0xFF000000);
      Gfx.flush();
      String user = "sculk";
      try {
         if (mc.getSession() != null) {
            user = mc.getSession().getUsername();
         }

         if (mc.player != null) {
            Identifier skin = mc.player.getSkinTextures().texture();
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, this.fade);
            context.drawTexture(skin, 5, (int)profY, 32, 32, 8.0F, 8.0F, 8, 8, 64, 64);
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
         }
      } catch (Throwable ignored) {
         com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      }

      Gfx.text(dotsFont, user, 42.0F, profY + 5.0F, GuiPalette.TEXT);
      Gfx.text(setFont, "sculk " + SculkClient.VERSION, 42.0F, profY + 18.0F, GuiPalette.INACTIVE_TEXT);
   }

   // ==========================================================================================================
   // Colour helpers
   // ==========================================================================================================

   private static int hsvToRgb(float h, float s, float v) {
      float hh = (h - (float)Math.floor(h)) * 6.0F;
      int sector = (int)hh % 6;
      float f = hh - (float)Math.floor(hh);
      int p = Math.round(v * (1.0F - s) * 255.0F);
      int q = Math.round(v * (1.0F - f * s) * 255.0F);
      int t = Math.round(v * (1.0F - (1.0F - f) * s) * 255.0F);
      int vv = Math.round(v * 255.0F);
      int rgb;
      switch (sector) {
         case 0:
            rgb = vv << 16 | t << 8 | p;
            break;
         case 1:
            rgb = q << 16 | vv << 8 | p;
            break;
         case 2:
            rgb = p << 16 | vv << 8 | t;
            break;
         case 3:
            rgb = p << 16 | q << 8 | vv;
            break;
         case 4:
            rgb = t << 16 | p << 8 | vv;
            break;
         default:
            rgb = vv << 16 | p << 8 | q;
            break;
      }

      return 0xFF000000 | rgb;
   }

   /** Fills out with hue/sat/value; while dragging the drag state is used so hue survives grey colours. */
   private static void Ui_toHsv(int argb, float[] out, float[] drag) {
      if (drag != null) {
         out[0] = drag[0];
         out[1] = drag[1];
         out[2] = drag[2];
         return;
      }

      float r = (float)(argb >> 16 & 0xFF) / 255.0F;
      float g = (float)(argb >> 8 & 0xFF) / 255.0F;
      float b = (float)(argb & 0xFF) / 255.0F;
      float max = Math.max(r, Math.max(g, b));
      float min = Math.min(r, Math.min(g, b));
      float d = max - min;
      float h;
      if (d <= 0.0F) {
         h = 0.0F;
      } else if (max == r) {
         h = ((g - b) / d % 6.0F) / 6.0F;
      } else if (max == g) {
         h = ((b - r) / d + 2.0F) / 6.0F;
      } else {
         h = ((r - g) / d + 4.0F) / 6.0F;
      }

      if (h < 0.0F) {
         h += 1.0F;
      }

      out[0] = h;
      out[1] = max <= 0.0F ? 0.0F : d / max;
      out[2] = max;
   }

   private void updateColor(float mX, float mY) {
      if (this.draggingColor == null) {
         return;
      }

      if (this.colorDragMode == 1) {
         this.hsv[1] = Math.max(0.0F, Math.min(1.0F, (mX - this.colorBoxX) / this.colorBoxW));
         this.hsv[2] = 1.0F - Math.max(0.0F, Math.min(1.0F, (mY - this.colorBoxY) / 32.0F));
      } else {
         this.hsv[0] = Math.max(0.0F, Math.min(0.999F, (mX - this.colorBoxX) / this.colorBoxW));
      }

      this.draggingColor.setColor(hsvToRgb(this.hsv[0], this.hsv[1], this.hsv[2]));
   }

   private void updateSlider(float mouseX) {
      double pct = Math.max(0.0, Math.min(1.0, ((double)mouseX - (double)this.sliderX) / (double)this.sliderW));
      this.draggingSlider.setFromFraction(pct);
   }

   // ==========================================================================================================
   // Input
   // ==========================================================================================================

   @Override
   public boolean mouseClicked(double rawMouseX, double rawMouseY, int button) {
      if (this.closing) {
         return true;
      }

      try {
         this.uiScale = this.computeUiScale();
         double mouseX = rawMouseX / (double)this.uiScale;
         double mouseY = rawMouseY / (double)this.uiScale;
         return this.click(mouseX, mouseY, button);
      } catch (Throwable error) {
         org.slf4j.LoggerFactory.getLogger("sculk").error("ClickGUI click error", error);
         return true;
      }
   }

   private boolean click(double mouseX, double mouseY, int button) {
      float vw = this.virtW();
      float vh = this.virtH();
      this.stringFocus = null;
      boolean friendsOn = this.cfg != null && this.cfg.friendsPanel();
      if (this.cfg != null && this.cfg.colorEditor()) {
         float ew = 120.0F;
         float eh = 138.0F;
         if (mouseX >= (double)colorEdX && mouseX <= (double)(colorEdX + ew) && mouseY >= (double)colorEdY && mouseY <= (double)(colorEdY + eh)) {
            if (mouseY < (double)(colorEdY + 22.0F) && button == 0) {
               this.draggingEditor = 1;
               this.dragOffsetX = (float)mouseX - colorEdX;
               this.dragOffsetY = (float)mouseY - colorEdY;
               return true;
            }

            for (int i = 0; i < GuiPalette.NAMES.length; i++) {
               float ty = colorEdY + 24.0F + (float)i * 21.0F;
               if (mouseX >= (double)(colorEdX + 8.0F) && mouseX <= (double)(colorEdX + ew - 8.0F) && mouseY >= (double)ty && mouseY <= (double)(ty + 18.0F)) {
                  GuiPalette.apply(i);
                  if (this.cfg != null) {
                     this.cfg.setTheme(i);
                  }

                  return true;
               }
            }

            return true;
         }
      }

      if (this.cfg != null && this.cfg.configEditor()) {
         List<String> cfgs = this.configs();
         float ew = 120.0F;
         float eh = this.configEditorHeight();
         if (mouseX >= (double)configEdX && mouseX <= (double)(configEdX + ew) && mouseY >= (double)configEdY && mouseY <= (double)(configEdY + eh)) {
            if (mouseY < (double)(configEdY + 22.0F) && button == 0) {
               this.draggingEditor = 2;
               this.dragOffsetX = (float)mouseX - configEdX;
               this.dragOffsetY = (float)mouseY - configEdY;
               return true;
            }

            if (mouseX >= (double)(configEdX + 8.0F) && mouseX <= (double)(configEdX + 76.0F) && mouseY >= (double)(configEdY + 24.0F) && mouseY <= (double)(configEdY + 40.0F)) {
               this.configNameFocused = true;
               this.searchFocused = false;
               this.friendsPanel.nameFocused = false;
               return true;
            }

            if (mouseX >= (double)(configEdX + 79.0F) && mouseX <= (double)(configEdX + 112.0F) && mouseY >= (double)(configEdY + 24.0F) && mouseY <= (double)(configEdY + 40.0F)) {
               this.saveNewConfig();
               return true;
            }

            float cy = configEdY + 45.0F;
            for (String c : cfgs) {
               if (mouseX >= (double)(configEdX + ew - 46.0F) && mouseX <= (double)(configEdX + ew - 24.0F) && mouseY >= (double)(cy + 2.5F) && mouseY <= (double)(cy + 13.5F)) {
                  ConfigManager.loadNamed(c, SculkClient.modules());
                  Toasts.show("Loaded " + c);
                  return true;
               }

               if (mouseX >= (double)(configEdX + ew - 22.0F) && mouseX <= (double)(configEdX + ew - 11.0F) && mouseY >= (double)(cy + 2.5F) && mouseY <= (double)(cy + 13.5F)) {
                  ConfigManager.deleteNamed(c);
                  this.configCacheAt = 0L;
                  return true;
               }

               cy += 18.5F;
            }

            return true;
         }
      }

      this.configNameFocused = false;

      if (friendsOn && this.friendsPanel.contains(mouseX, mouseY, friendsEdX, friendsEdY)) {
         if (mouseY < (double)(friendsEdY + 22.0F) && button == 0) {
            this.draggingEditor = 3;
            this.dragOffsetX = (float)mouseX - friendsEdX;
            this.dragOffsetY = (float)mouseY - friendsEdY;
            return true;
         }

         this.searchFocused = false;
         return this.friendsPanel.click(mouseX, mouseY, friendsEdX, friendsEdY);
      }

      this.friendsPanel.nameFocused = false;
      this.listeningKey = null;
      this.listeningModule = this.listeningModule;

      float searchW = 136.0F;
      float searchH = 18.0F;
      float searchX = (vw - searchW) * 0.5F;
      float searchY = vh - 34.0F;
      if (mouseX >= (double)searchX && mouseX <= (double)(searchX + searchW) && mouseY >= (double)searchY && mouseY <= (double)(searchY + searchH)) {
         this.searchFocused = true;
         return true;
      }

      this.searchFocused = false;

      for (Category cat : this.cats) {
         float[] pos = POS.get(cat);
         if (pos == null) {
            continue;
         }

         float px = pos[0];
         float py = pos[1];
         if (mouseX >= (double)px && mouseX <= (double)(px + PANEL_W) && mouseY >= (double)py && mouseY < (double)(py + HEADER_H) && button == 0) {
            this.draggingPanel = cat;
            this.dragOffsetX = (float)mouseX - px;
            this.dragOffsetY = (float)mouseY - py;
            return true;
         }

         if (mouseX < (double)px || mouseX > (double)(px + PANEL_W) || mouseY < (double)(py + HEADER_H) || mouseY > (double)(py + PANEL_H)) {
            continue;
         }

         float sc = this.scroll.getOrDefault(cat, 0.0F);
         float curY = py + 28.0F - sc;
         float mx = px + MOD_X_OFF;
         for (Module m : new ArrayList<>(this.filteredFor(cat))) {
            float cardH = this.getModuleCardHeight(m);
            if (mouseX >= (double)mx && mouseX <= (double)(mx + MOD_W) && mouseY >= (double)curY && mouseY < (double)(curY + MOD_H)) {
               if (button == 2 && this.down(GLFW.GLFW_KEY_LEFT_ALT)) {
                  m.setHoldBind(!m.isHoldBind());
                  return true;
               }

               if (button == 2 || button == 0 && this.down(GLFW.GLFW_KEY_LEFT_SHIFT)) {
                  this.listeningModule = this.listeningModule == m ? null : m;
                  return true;
               }

               if (button == 0) {
                  m.toggle();
               } else if (button == 1 && !m.settings().isEmpty()) {
                  if (!this.expanded.remove(m)) {
                     this.expanded.add(m);
                  }
               }

               return true;
            }

            if (this.expanded.contains(m)) {
               float sy = curY + MOD_H;
               for (Setting<?> s : m.settings()) {
                  if (!visible(s)) {
                     continue;
                  }

                  float sh = this.getSettingHeight(s);
                  if (mouseX >= (double)mx && mouseX <= (double)(mx + MOD_W) && mouseY >= (double)sy && mouseY < (double)(sy + sh)) {
                     if (this.clickSetting(s, mx, sy, sh, mouseX, mouseY, button)) {
                        return true;
                     }
                  }

                  sy += sh;
               }
            }

            curY += cardH + MOD_GAP;
         }
      }

      return true;
   }

   private boolean clickSetting(Setting<?> s, float mx, float sy, float sh, double mouseX, double mouseY, int button) {
      if (button != 0) {
         return false;
      }

      if (s instanceof BooleanSetting bs) {
         bs.toggle();
         return true;
      } else if (s instanceof NumberSetting ns) {
         this.draggingSlider = ns;
         this.sliderX = mx + 5.0F;
         this.sliderW = MOD_W - 10.0F;
         this.updateSlider((float)mouseX);
         return true;
      } else if (s instanceof ModeSetting<?> ms) {
         float chipX = mx + 4.0F;
         float chipY = sy + 13.0F;
         for (int i = 0; i < ms.values().length; i++) {
            float chipW = (float)SculkFont.REGULAR_6.width(ms.display(i)) + 8.0F;
            if (chipX + chipW > mx + MOD_W - 4.0F && chipX > mx + 4.0F) {
               chipX = mx + 4.0F;
               chipY += 12.5F;
            }

            if (mouseX >= (double)chipX && mouseX <= (double)(chipX + chipW) && mouseY >= (double)chipY && mouseY <= (double)(chipY + 10.5F)) {
               ms.select(i);
               return true;
            }

            chipX += chipW + 2.5F;
         }

         ms.cycle(1);
         return true;
      } else if (s instanceof KeySetting ks) {
         ks.setListening(true);
         this.listeningKey = ks;
         return true;
      } else if (s instanceof StringSetting ss) {
         this.stringFocus = ss;
         this.searchFocused = false;
         return true;
      } else if (s instanceof ButtonSetting bt) {
         try {
            bt.run();
         } catch (Throwable ignored) {
            // an action must not crash the GUI
         }

         return true;
      } else if (s instanceof ColorSetting cs) {
         if (mouseY < (double)(sy + 15.0F)) {
            if (!this.openColors.remove(cs)) {
               this.openColors.add(cs);
            }

            return true;
         }

         if (this.openColors.contains(cs)) {
            float bx = mx + 5.0F;
            float bw = MOD_W - 10.0F;
            float by = sy + 17.0F;
            this.colorBoxX = bx;
            this.colorBoxW = bw;
            this.colorBoxY = by;
            Ui_toHsv(cs.getColor(), this.hsv, null);
            if (mouseY >= (double)by && mouseY <= (double)(by + 32.0F)) {
               this.draggingColor = cs;
               this.colorDragMode = 1;
               this.updateColor((float)mouseX, (float)mouseY);
               return true;
            } else if (mouseY >= (double)(by + 34.0F) && mouseY <= (double)(by + 45.0F)) {
               this.draggingColor = cs;
               this.colorDragMode = 2;
               this.updateColor((float)mouseX, (float)mouseY);
               return true;
            }
         }

         return true;
      }

      return false;
   }

   private void saveNewConfig() {
      String n = this.newConfigName.trim();
      if (!n.isEmpty()) {
         ConfigManager.saveNamed(n, SculkClient.modules());
         Toasts.show("Saved " + ConfigManager.clean(n));
         this.newConfigName = "";
         this.configCacheAt = 0L;
      }

      this.configNameFocused = false;
   }

   @Override
   public boolean mouseReleased(double mouseX, double mouseY, int button) {
      if (this.draggingSlider != null || this.draggingColor != null) {
         try {
            ConfigManager.save(SculkClient.modules());
         } catch (Throwable ignored) {
            // best effort
         }
      }

      this.draggingSlider = null;
      this.draggingColor = null;
      this.draggingPanel = null;
      this.draggingEditor = 0;
      return true;
   }

   @Override
   public boolean mouseScrolled(double rawMouseX, double rawMouseY, double horizontalAmount, double amount) {
      if (this.closing) {
         return true;
      }

      this.uiScale = this.computeUiScale();
      double mouseX = rawMouseX / (double)this.uiScale;
      double mouseY = rawMouseY / (double)this.uiScale;
      for (Category cat : this.cats) {
         float[] pos = POS.get(cat);
         if (pos == null) {
            continue;
         }

         if (mouseX >= (double)pos[0] && mouseX <= (double)(pos[0] + PANEL_W) && mouseY >= (double)pos[1] && mouseY <= (double)(pos[1] + PANEL_H)) {
            float cur = this.scroll.getOrDefault(cat, 0.0F);
            this.scroll.put(cat, Math.max(0.0F, cur - (float)amount * 24.0F));
            return true;
         }
      }

      return true;
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (this.closing) {
         return true;
      }

      try {
         if (this.listeningModule != null) {
            this.listeningModule.key(keyCode == 256 || keyCode == 261 || keyCode == 259 ? -1 : keyCode);
            this.listeningModule = null;
            return true;
         }

         if (this.listeningKey != null) {
            this.listeningKey.setKey(keyCode == 256 || keyCode == 261 || keyCode == 259 ? -1 : keyCode);
            this.listeningKey.setListening(false);
            this.listeningKey = null;
            return true;
         }

         if (this.stringFocus != null) {
            if (keyCode == 259) {
               this.stringFocus.backspace();
               return true;
            } else if (keyCode == 257 || keyCode == 335 || keyCode == 256) {
               this.stringFocus = null;
               return true;
            }
         }

         if (this.friendsPanel.key(keyCode)) {
            return true;
         }

         if (this.configNameFocused) {
            if (keyCode == 259 && !this.newConfigName.isEmpty()) {
               this.newConfigName = this.newConfigName.substring(0, this.newConfigName.length() - 1);
               return true;
            }

            if (keyCode == 257 || keyCode == 335) {
               this.saveNewConfig();
               return true;
            }

            if (keyCode == 256) {
               this.configNameFocused = false;
               return true;
            }
         }

         if (keyCode == 70 && (modifiers & 2) != 0) {
            this.searchFocused = true;
            return true;
         }

         if (keyCode == 298) {
            Fonts.cycleMode();
            return true;
         }

         if (this.searchFocused) {
            if (keyCode == 259 && !this.searchQuery.isEmpty()) {
               this.searchQuery = this.searchQuery.substring(0, this.searchQuery.length() - 1);
               return true;
            }

            if (keyCode == 257 || keyCode == 256) {
               this.searchFocused = false;
               if (keyCode == 256 && !this.searchQuery.isEmpty()) {
                  this.searchQuery = "";
               }

               return true;
            }
         }

         if (keyCode == 256) {
            this.requestClose();
            return true;
         }
      } catch (Throwable error) {
         org.slf4j.LoggerFactory.getLogger("sculk").error("ClickGUI key error", error);
         return true;
      }

      return true;
   }

   @Override
   public boolean charTyped(char chr, int modifiers) {
      if (this.closing || System.currentTimeMillis() - this.openedAt < 200L) {
         return true;
      }

      try {
         if (this.stringFocus != null && chr >= ' ' && chr != 127) {
            this.stringFocus.append(chr);
            return true;
         }

         if (this.friendsPanel.chr(chr)) {
            return true;
         }

         if (this.configNameFocused && chr >= ' ' && chr != 127 && this.newConfigName.length() < 18) {
            this.newConfigName += chr;
            return true;
         }

         if (this.searchFocused && chr >= ' ' && chr != 127 && this.searchQuery.length() < 24) {
            this.searchQuery += chr;
            return true;
         }
      } catch (Throwable ignored) {
         // ignore broken input
      }

      return true;
   }

   private static String formatKey(int code) {
      if (code <= 0) {
         return "NONE";
      }

      if (code == GLFW.GLFW_KEY_RIGHT_SHIFT) {
         return "RSHIFT";
      } else if (code == GLFW.GLFW_KEY_LEFT_SHIFT) {
         return "LSHIFT";
      } else if (code == GLFW.GLFW_KEY_RIGHT_CONTROL) {
         return "RCTRL";
      } else if (code == GLFW.GLFW_KEY_LEFT_CONTROL) {
         return "LCTRL";
      } else if (code == GLFW.GLFW_KEY_INSERT) {
         return "INS";
      }

      try {
         String name = GLFW.glfwGetKeyName(code, 0);
         if (name != null) {
            return name.toUpperCase(Locale.ROOT);
         }
      } catch (Throwable ignored) {
         // fall through
      }

      return "K" + code;
   }
}
