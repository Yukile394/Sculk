package dev.sculk.gui.ui;

import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ButtonSetting;
import dev.sculk.module.setting.ColorSetting;
import dev.sculk.module.setting.KeySetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.module.setting.Setting;
import dev.sculk.module.setting.StringSetting;
import dev.sculk.render.Fonts;
import dev.sculk.render.Gfx;
import dev.sculk.sound.Sounds;
import net.minecraft.client.MinecraftClient;

/**
 * One setting inside the settings pane. Every kind of setting has its own control; rows only ever grow downwards
 * (dropdowns and the colour picker expand inline and push the rows below them), so nothing can overlap.
 */
public abstract class Row {
   public final Setting<?> setting;
   protected float x;
   protected float y;
   protected float w;
   /** True when the row was laid out this frame (used by hit testing). */
   public boolean placed;

   protected Row(Setting<?> setting) {
      this.setting = setting;
   }

   /** @return null for setting types without a control */
   public static Row create(Setting<?> setting) {
      if (setting instanceof BooleanSetting b) {
         return new Bool(b);
      } else if (setting instanceof NumberSetting n) {
         return new Num(n);
      } else if (setting instanceof ModeSetting<?> m) {
         return m.values().length <= 3 ? new Segmented(m) : new Dropdown(m);
      } else if (setting instanceof ColorSetting c) {
         return new Color(c);
      } else if (setting instanceof KeySetting k) {
         return new Key(k);
      } else if (setting instanceof StringSetting s) {
         return new Str(s);
      } else if (setting instanceof ButtonSetting btn) {
         return new Btn(btn);
      }

      return null;
   }

   public boolean visible() {
      try {
         return this.setting.isVisible();
      } catch (Throwable error) {
         return true; // a broken visibility supplier must not take the GUI down
      }
   }

   public abstract float height();

   public void place(float x, float y, float w) {
      this.x = x;
      this.y = y;
      this.w = w;
      this.placed = true;
   }

   public abstract void render(int mx, int my, boolean mouseOk);

   public boolean click(int mx, int my, int button) {
      return false;
   }

   public void release() {
   }

   protected boolean hover(int mx, int my, boolean mouseOk) {
      boolean hovered = mouseOk && Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, this.height());
      if (hovered) {
         String description = this.setting.getDescription();
         if (description != null && !description.isEmpty()) {
            Ui.hint = description;
         }
      }

      return hovered;
   }

   protected void label(String text, float dy, boolean hovered, float active) {
      int base = Gfx.mix(Ui.MUTED, Ui.TEXT, Math.max(active, hovered ? 0.6F : 0.0F));
      Gfx.text(text, this.x, this.y + dy, base, Fonts.MEDIUM);
   }

   // ------------------------------------------------------------------------------------------------------
   // Boolean: flat track with a square knob
   // ------------------------------------------------------------------------------------------------------

   public static final class Bool extends Row {
      private final BooleanSetting s;
      private float anim;

      Bool(BooleanSetting s) {
         super(s);
         this.s = s;
         this.anim = s.get() ? 1.0F : 0.0F;
      }

      @Override
      public float height() {
         return 20.0F;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok);
         this.anim = Ui.approach(this.anim, this.s.get() ? 1.0F : 0.0F, 18.0F);
         if (hovered) {
            Gfx.rrect(this.x - 4.0F, this.y, this.w + 8.0F, 20.0F, 2, 0x0AFFFFFF);
         }

         this.label(this.s.getName(), 6.0F, hovered, this.anim);
         drawSwitch(this.x + this.w - 22.0F, this.y + 5.0F, 22.0F, 10.0F, this.anim);
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (button == 0 && Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, 20.0)) {
            this.s.toggle();
            Sounds.bool();
            return true;
         }

         return false;
      }
   }

   /** Shared by the boolean row and the module switch in the pane header. */
   public static void drawSwitch(float x, float y, float w, float h, float on) {
      Gfx.rrect(x, y, w, h, 2, Gfx.mix(0x26FFFFFF, Ui.accentA(0.90F), on));
      float knob = h - 4.0F;
      float kx = x + 2.0F + (w - 4.0F - knob) * on;
      Gfx.rrect(kx, y + 2.0F, knob, knob, 1, Gfx.mix(0xFF9A9EB0, 0xFFFFFFFF, on));
   }

   // ------------------------------------------------------------------------------------------------------
   // Number: thin fader with a vertical handle; right click types a value
   // ------------------------------------------------------------------------------------------------------

   public static final class Num extends Row implements Ui.Focusable {
      private final NumberSetting s;
      private float anim;
      private boolean dragging;
      private boolean typing;
      private final StringBuilder typed = new StringBuilder();
      private String lastShown = "";

      Num(NumberSetting s) {
         super(s);
         this.s = s;
         this.anim = (float)s.fraction();
      }

      @Override
      public float height() {
         return 28.0F;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok) || this.dragging;
         if (this.dragging) {
            double fraction = ((double)mx - (double)this.x) / (double)Math.max(1.0F, this.w);
            this.s.setFromFraction(fraction);
            String now = this.s.display();
            if (!now.equals(this.lastShown)) {
               this.lastShown = now;
               Sounds.slider();
            }
         }

         this.anim = Ui.approach(this.anim, (float)this.s.fraction(), 24.0F);
         this.label(this.s.getName(), 2.0F, hovered, 0.0F);
         String value = this.typing ? (this.typed.length() == 0 ? "_" : this.typed.toString() + "_") : this.s.display();
         Gfx.textRight(value, this.x + this.w, this.y + 2.0F, this.typing ? Ui.accent : Ui.TEXT, Fonts.MEDIUM);
         float trackY = this.y + 18.0F;
         Gfx.rrect(this.x, trackY, this.w, 3.0F, 1, 0x28FFFFFF);
         float filled = Math.max(2.0F, this.w * this.anim);
         Gfx.rrect(this.x, trackY, filled, 3.0F, 1, Ui.accentA(0.95F));
         float hx = this.x + (this.w - 2.0F) * this.anim;
         Gfx.rrect(hx, trackY - 3.0F, 2.0F, 9.0F, 1, hovered ? 0xFFFFFFFF : 0xFFD6D9E6);
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, 28.0)) {
            if (button == 0) {
               this.dragging = true;
            } else if (button == 1) {
               this.typed.setLength(0);
               this.typing = true;
               Ui.setFocus(this);
            }

            return true;
         }

         return false;
      }

      @Override
      public void release() {
         this.dragging = false;
      }

      @Override
      public boolean key(int code, int modifiers) {
         if (code == 257 || code == 335) {
            try {
               this.s.setValue(Double.parseDouble(this.typed.toString()));
            } catch (NumberFormatException ignored) {
               // keep the old value
            }

            this.blur();
            Ui.focus = null;
            return true;
         } else if (code == 256) {
            this.blur();
            Ui.focus = null;
            return true;
         } else if (code == 259) {
            if (this.typed.length() > 0) {
               this.typed.setLength(this.typed.length() - 1);
            }

            return true;
         }

         return false;
      }

      @Override
      public void chr(char c) {
         if ((Character.isDigit(c) || c == '.' || c == '-') && this.typed.length() < 10) {
            this.typed.append(c);
         }
      }

      @Override
      public void blur() {
         this.typing = false;
      }
   }

   // ------------------------------------------------------------------------------------------------------
   // Mode with up to three values: segmented control
   // ------------------------------------------------------------------------------------------------------

   public static final class Segmented extends Row {
      private final ModeSetting<?> s;
      private final float[] anim;

      Segmented(ModeSetting<?> s) {
         super(s);
         this.s = s;
         this.anim = new float[s.values().length];
         this.anim[s.index()] = 1.0F;
      }

      @Override
      public float height() {
         return 34.0F;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok);
         this.label(this.s.getName(), 2.0F, hovered, 0.0F);
         int n = this.anim.length;
         float gap = 2.0F;
         float segW = (this.w - gap * (float)(n - 1)) / (float)n;
         float by = this.y + 15.0F;
         for (int i = 0; i < n; i++) {
            boolean selected = i == this.s.index();
            this.anim[i] = Ui.approach(this.anim[i], selected ? 1.0F : 0.0F, 18.0F);
            float bx = this.x + (segW + gap) * (float)i;
            boolean over = ok && Ui.inside(mx, my, bx, by, segW, 16.0);
            Gfx.rrect(bx, by, segW, 16.0F, 2, Gfx.mix(over ? Ui.CELL_HOVER : Ui.CELL, Ui.accentA(0.22F), this.anim[i]));
            if (this.anim[i] > 0.05F) {
               Gfx.border(bx, by, segW, 16.0F, 2, Ui.accentA(0.65F * this.anim[i]));
            }

            String name = Fonts.fit(this.s.display(i), (int)segW - 8, Fonts.MEDIUM);
            Gfx.textCentered(name, bx + segW / 2.0F, Gfx.textY(by, 16.0F), Gfx.mix(Ui.MUTED, Ui.TEXT, Math.max(this.anim[i], over ? 0.6F : 0.0F)), Fonts.MEDIUM);
         }
      }

      @Override
      public boolean click(int mx, int my, int button) {
         int n = this.anim.length;
         float gap = 2.0F;
         float segW = (this.w - gap * (float)(n - 1)) / (float)n;
         float by = this.y + 15.0F;
         if (button == 0) {
            for (int i = 0; i < n; i++) {
               if (Ui.inside(mx, my, this.x + (segW + gap) * (float)i, by, segW, 16.0)) {
                  this.s.select(i);
                  Sounds.bool();
                  return true;
               }
            }
         }

         return Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, 34.0);
      }
   }

   // ------------------------------------------------------------------------------------------------------
   // Mode with many values: inline dropdown (pushes the rows below it down)
   // ------------------------------------------------------------------------------------------------------

   public static final class Dropdown extends Row {
      private static final float HEAD = 20.0F;
      private static final float ITEM = 16.0F;
      private final ModeSetting<?> s;
      private boolean open;
      private float anim;

      Dropdown(ModeSetting<?> s) {
         super(s);
         this.s = s;
      }

      private float listHeight() {
         return (float)this.s.values().length * ITEM + 4.0F;
      }

      @Override
      public float height() {
         return HEAD + this.listHeight() * this.anim;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok);
         this.anim = Ui.approach(this.anim, this.open ? 1.0F : 0.0F, 22.0F);
         boolean overHead = ok && Ui.inside(mx, my, this.x, this.y, this.w, HEAD - 2.0F);
         Gfx.rrect(this.x, this.y, this.w, HEAD - 2.0F, 2, overHead || this.open ? Ui.CELL_HOVER : Ui.FIELD);
         Gfx.border(this.x, this.y, this.w, HEAD - 2.0F, 2, this.open ? Ui.accentA(0.65F) : Ui.LINE);
         float ty = Gfx.textY(this.y, HEAD - 2.0F);
         String name = this.s.getName();
         Gfx.text(name, this.x + 6.0F, ty, hovered ? Ui.TEXT : Ui.MUTED, Fonts.MEDIUM);
         int room = (int)this.w - Fonts.width(name, Fonts.MEDIUM) - 34;
         String value = Fonts.fit(this.s.display(), Math.max(20, room), Fonts.MEDIUM);
         Gfx.textRight(value, this.x + this.w - 16.0F, ty, Ui.TEXT, Fonts.MEDIUM);
         // chevron
         float cx = this.x + this.w - 9.0F;
         float cy = this.y + (HEAD - 2.0F) / 2.0F;
         int chevron = this.open ? Ui.accent : Ui.MUTED;
         if (this.open) {
            Gfx.rect(cx - 2.0F, cy + 1.0F, 5.0F, 1.0F, chevron);
            Gfx.rect(cx - 1.0F, cy, 3.0F, 1.0F, chevron);
            Gfx.rect(cx, cy - 1.0F, 1.0F, 1.0F, chevron);
         } else {
            Gfx.rect(cx - 2.0F, cy - 1.0F, 5.0F, 1.0F, chevron);
            Gfx.rect(cx - 1.0F, cy, 3.0F, 1.0F, chevron);
            Gfx.rect(cx, cy + 1.0F, 1.0F, 1.0F, chevron);
         }

         if (this.anim > 0.02F) {
            float visible = this.listHeight() * this.anim;
            float top = this.y + HEAD;
            Gfx.rrect(this.x, top, this.w, visible - 2.0F, 2, 0x0DFFFFFF);
            for (int i = 0; i < this.s.values().length; i++) {
               float iy = top + 2.0F + (float)i * ITEM;
               if (iy + ITEM > top + visible - 1.0F) {
                  break;
               }

               boolean selected = i == this.s.index();
               boolean over = ok && Ui.inside(mx, my, this.x, iy, this.w, ITEM);
               if (selected) {
                  Gfx.rrect(this.x + 2.0F, iy, this.w - 4.0F, ITEM - 1.0F, 2, Ui.accentA(0.20F));
                  Gfx.rect(this.x + 2.0F, iy + 3.0F, 2.0F, ITEM - 7.0F, Ui.accent);
               } else if (over) {
                  Gfx.rrect(this.x + 2.0F, iy, this.w - 4.0F, ITEM - 1.0F, 2, Ui.CELL_HOVER);
               }

               String item = Fonts.fit(this.s.display(i), (int)this.w - 20, Fonts.MEDIUM);
               Gfx.text(item, this.x + 9.0F, Gfx.textY(iy, ITEM - 1.0F), selected ? Ui.TEXT : (over ? Ui.TEXT : Ui.MUTED), Fonts.MEDIUM);
            }
         }
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (Ui.inside(mx, my, this.x, this.y, this.w, HEAD - 2.0F)) {
            if (button == 0 || button == 1) {
               this.open = !this.open;
               if (this.open) {
                  Sounds.swipeIn();
               } else {
                  Sounds.swipeOut();
               }
            }

            return true;
         }

         if (this.open && this.anim > 0.5F && button == 0) {
            float top = this.y + HEAD + 2.0F;
            for (int i = 0; i < this.s.values().length; i++) {
               if (Ui.inside(mx, my, this.x, top + (float)i * ITEM, this.w, ITEM)) {
                  this.s.select(i);
                  this.open = false;
                  Sounds.bool();
                  return true;
               }
            }
         }

         return false;
      }
   }

   // ------------------------------------------------------------------------------------------------------
   // Colour: swatch + inline picker (saturation / value square and hue strip)
   // ------------------------------------------------------------------------------------------------------

   public static final class Color extends Row {
      private static final float HEAD = 20.0F;
      private static final float SV_H = 48.0F;
      private static final float HUE_H = 8.0F;
      private static final float EXPAND = 2.0F + SV_H + 5.0F + HUE_H + 3.0F;
      private static final int[] HUES = new int[7];

      static {
         for (int i = 0; i < 7; i++) {
            HUES[i] = Ui.hsv((float)i / 6.0F, 1.0F, 1.0F);
         }
      }

      private final ColorSetting s;
      private final float[] hsv = new float[3];
      private int lastColor;
      private int dragMode;
      private boolean open;
      private float anim;
      private String hexCache = "";

      Color(ColorSetting s) {
         super(s);
         this.s = s;
         this.lastColor = s.getColor();
         Ui.toHsv(this.lastColor, this.hsv);
         this.hexCache = Ui.hex(this.lastColor);
      }

      @Override
      public float height() {
         return HEAD + EXPAND * this.anim;
      }

      private void sync() {
         int now = this.s.getColor();
         if (now != this.lastColor) {
            this.lastColor = now;
            Ui.toHsv(now, this.hsv);
            this.hexCache = Ui.hex(now);
         }
      }

      private void apply() {
         int rgb = Ui.hsv(this.hsv[0], this.hsv[1], this.hsv[2]);
         this.s.setColor(rgb);
         this.lastColor = this.s.getColor();
         this.hexCache = Ui.hex(this.lastColor);
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         this.sync();
         boolean hovered = this.hover(mx, my, ok);
         this.anim = Ui.approach(this.anim, this.open ? 1.0F : 0.0F, 22.0F);
         if (hovered && this.dragMode == 0) {
            Gfx.rrect(this.x - 4.0F, this.y, this.w + 8.0F, HEAD, 2, 0x0AFFFFFF);
         }

         this.label(this.s.getName(), 6.0F, hovered, 0.0F);
         float sx = this.x + this.w - 22.0F;
         Gfx.rrect(sx - 1.0F, this.y + 4.0F, 24.0F, 12.0F, 2, 0x40FFFFFF);
         Gfx.rrect(sx, this.y + 5.0F, 22.0F, 10.0F, 1, this.s.getColor());
         Gfx.textRight(this.hexCache, sx - 6.0F, this.y + 6.0F, Ui.DIM, Fonts.MEDIUM);

         if (this.anim < 0.99F) {
            return;
         }

         float px = this.x;
         float svY = this.y + HEAD + 2.0F;
         if (this.dragMode == 1) {
            this.hsv[1] = Ui.clamp(((float)mx - px) / this.w, 0.0F, 1.0F);
            this.hsv[2] = 1.0F - Ui.clamp(((float)my - svY) / SV_H, 0.0F, 1.0F);
            this.apply();
         } else if (this.dragMode == 2) {
            this.hsv[0] = Ui.clamp(((float)mx - px) / this.w, 0.0F, 0.999F);
            this.apply();
         }

         int pure = Ui.hsv(this.hsv[0], 1.0F, 1.0F);
         Gfx.gradH(px, svY, this.w, SV_H, 0xFFFFFFFF, pure);
         Gfx.gradV(px, svY, this.w, SV_H, 0x00000000, 0xFF000000);
         Gfx.border(px - 1.0F, svY - 1.0F, this.w + 2.0F, SV_H + 2.0F, 0, Ui.LINE_STRONG);
         float mxk = px + this.hsv[1] * (this.w - 1.0F);
         float myk = svY + (1.0F - this.hsv[2]) * (SV_H - 1.0F);
         Gfx.border(mxk - 3.0F, myk - 3.0F, 7.0F, 7.0F, 0, 0xFF000000);
         Gfx.border(mxk - 2.0F, myk - 2.0F, 5.0F, 5.0F, 0, 0xFFFFFFFF);

         float hueY = svY + SV_H + 5.0F;
         float seg = this.w / 6.0F;
         for (int i = 0; i < 6; i++) {
            Gfx.gradH(px + seg * (float)i, hueY, seg + (i == 5 ? 0.0F : 1.0F), HUE_H, HUES[i], HUES[i + 1]);
         }

         Gfx.border(px - 1.0F, hueY - 1.0F, this.w + 2.0F, HUE_H + 2.0F, 0, Ui.LINE_STRONG);
         float hx = px + this.hsv[0] * (this.w - 2.0F);
         Gfx.rect(hx - 1.0F, hueY - 2.0F, 4.0F, HUE_H + 4.0F, 0xFF000000);
         Gfx.rect(hx, hueY - 1.0F, 2.0F, HUE_H + 2.0F, 0xFFFFFFFF);
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, HEAD)) {
            if (button == 0 || button == 1) {
               this.open = !this.open;
               if (this.open) {
                  Sounds.swipeIn();
               } else {
                  Sounds.swipeOut();
               }
            }

            return true;
         }

         if (this.open && this.anim > 0.95F && button == 0) {
            float svY = this.y + HEAD + 2.0F;
            float hueY = svY + SV_H + 5.0F;
            if (Ui.inside(mx, my, this.x, svY, this.w, SV_H)) {
               this.dragMode = 1;
               return true;
            } else if (Ui.inside(mx, my, this.x, hueY - 2.0F, this.w, HUE_H + 4.0F)) {
               this.dragMode = 2;
               return true;
            }
         }

         return false;
      }

      @Override
      public void release() {
         this.dragMode = 0;
      }
   }

   // ------------------------------------------------------------------------------------------------------
   // Keybind
   // ------------------------------------------------------------------------------------------------------

   public static final class Key extends Row implements Ui.Focusable {
      private final KeySetting s;

      Key(KeySetting s) {
         super(s);
         this.s = s;
      }

      @Override
      public float height() {
         return 20.0F;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok);
         if (hovered) {
            Gfx.rrect(this.x - 4.0F, this.y, this.w + 8.0F, 20.0F, 2, 0x0AFFFFFF);
         }

         this.label(this.s.getName(), 6.0F, hovered, 0.0F);
         boolean listening = this.s.isListening();
         String text = listening ? "Press a key" : Ui.keyName(this.s.getKey());
         float tw = (float)Fonts.width(text, Fonts.MEDIUM) + 12.0F;
         float bx = this.x + this.w - tw;
         Gfx.rrect(bx, this.y + 3.0F, tw, 14.0F, 2, listening ? Ui.accentA(0.16F) : Ui.FIELD);
         Gfx.border(bx, this.y + 3.0F, tw, 14.0F, 2, listening ? Ui.accentA(0.8F) : Ui.LINE);
         Gfx.textCentered(text, bx + tw / 2.0F, this.y + 6.0F, listening ? Ui.accent : Ui.TEXT, Fonts.MEDIUM);
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (button == 0 && Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, 20.0)) {
            this.s.setListening(true);
            Ui.setFocus(this);
            return true;
         }

         return false;
      }

      @Override
      public boolean key(int code, int modifiers) {
         this.s.setKey(code == 256 || code == 261 || code == 259 ? -1 : code);
         Ui.focus = null;
         return true;
      }

      @Override
      public void chr(char c) {
      }

      @Override
      public void blur() {
         this.s.setListening(false);
      }
   }

   // ------------------------------------------------------------------------------------------------------
   // Text
   // ------------------------------------------------------------------------------------------------------

   public static final class Str extends Row implements Ui.Focusable {
      private final StringSetting s;
      private boolean focused;
      private String shown = "";
      private String shownFrom;
      private int shownWidth = -1;

      Str(StringSetting s) {
         super(s);
         this.s = s;
      }

      @Override
      public float height() {
         return 36.0F;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok);
         this.label(this.s.getName(), 2.0F, hovered, 0.0F);
         float fy = this.y + 15.0F;
         Gfx.rrect(this.x, fy, this.w, 17.0F, 2, hovered || this.focused ? Ui.CELL_HOVER : Ui.FIELD);
         Gfx.border(this.x, fy, this.w, 17.0F, 2, this.focused ? Ui.accentA(0.75F) : Ui.LINE);
         String value = this.s.getValue();
         int inner = (int)this.w - 12;
         if (this.shownFrom == null || !this.shownFrom.equals(value) || this.shownWidth != inner) {
            this.shownFrom = value;
            this.shownWidth = inner;
            this.shown = Field.tail(value, inner);
         }

         Gfx.text(this.shown, this.x + 6.0F, Gfx.textY(fy, 17.0F), Ui.TEXT, Fonts.MEDIUM);
         if (this.focused && System.currentTimeMillis() / 500L % 2L == 0L) {
            Gfx.rect(this.x + 7.0F + (float)Fonts.width(this.shown, Fonts.MEDIUM), fy + 3.0F, 1.0F, 11.0F, Ui.TEXT);
         }
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (button == 0 && Ui.inside(mx, my, this.x - 4.0F, this.y, this.w + 8.0F, 36.0)) {
            this.focused = true;
            Ui.setFocus(this);
            return true;
         }

         return false;
      }

      @Override
      public boolean key(int code, int modifiers) {
         if (code == 259) {
            this.s.backspace();
            return true;
         } else if (code == 257 || code == 335 || code == 256) {
            this.blur();
            Ui.focus = null;
            return true;
         } else if (code == 86 && (modifiers & 10) != 0) {
            try {
               String clip = MinecraftClient.getInstance().keyboard.getClipboard();
               if (clip != null) {
                  for (int i = 0; i < clip.length(); i++) {
                     this.s.append(clip.charAt(i));
                  }
               }
            } catch (Throwable ignored) {
               // clipboard unavailable
            }

            return true;
         }

         return false;
      }

      @Override
      public void chr(char c) {
         this.s.append(c);
      }

      @Override
      public void blur() {
         this.focused = false;
      }
   }

   // ------------------------------------------------------------------------------------------------------
   // Button (asks twice when the action is destructive)
   // ------------------------------------------------------------------------------------------------------

   public static final class Btn extends Row {
      private final ButtonSetting s;
      private long armedAt;

      Btn(ButtonSetting s) {
         super(s);
         this.s = s;
      }

      @Override
      public float height() {
         return 24.0F;
      }

      @Override
      public void render(int mx, int my, boolean ok) {
         boolean hovered = this.hover(mx, my, ok);
         boolean armed = System.currentTimeMillis() - this.armedAt < 3000L;
         Gfx.rrect(this.x, this.y + 2.0F, this.w, 18.0F, 2, armed ? Ui.accentA(0.16F) : (hovered ? Ui.CELL_HOVER : Ui.FIELD));
         Gfx.border(this.x, this.y + 2.0F, this.w, 18.0F, 2, armed ? Ui.accentA(0.8F) : Ui.LINE);
         String text = armed ? "Click again to confirm" : this.s.getName();
         Gfx.textCentered(Fonts.fit(text, (int)this.w - 10, Fonts.MEDIUM), this.x + this.w / 2.0F, Gfx.textY(this.y + 2.0F, 18.0F), armed ? Ui.accent : Ui.TEXT, Fonts.MEDIUM);
      }

      @Override
      public boolean click(int mx, int my, int button) {
         if (button == 0 && Ui.inside(mx, my, this.x, this.y + 2.0F, this.w, 18.0)) {
            boolean armed = System.currentTimeMillis() - this.armedAt < 3000L;
            if (!this.s.needsConfirm() || armed) {
               try {
                  this.s.run();
               } catch (Throwable ignored) {
                  // a failing action must not close the game
               }

               this.armedAt = 0L;
            } else {
               this.armedAt = System.currentTimeMillis();
            }

            Sounds.bool();
            return true;
         }

         return false;
      }
   }
}
