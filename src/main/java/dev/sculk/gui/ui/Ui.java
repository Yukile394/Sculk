package dev.sculk.gui.ui;

import dev.sculk.render.Gfx;
import java.util.HashMap;
import net.minecraft.client.util.InputUtil;

/** Palette, per-frame timing, focus handling and small helpers shared by every part of the click GUI. */
public final class Ui {
   // ---- palette: near-black surfaces, cold white text, one muted violet accent --------------------------------
   public static final int WINDOW = 0xF50B0C11;
   public static final int SIDEBAR = 0xFA08090D;
   public static final int LINE = 0x14FFFFFF;
   public static final int LINE_STRONG = 0x28FFFFFF;
   public static final int CELL = 0x0FFFFFFF;
   public static final int CELL_HOVER = 0x1CFFFFFF;
   public static final int FIELD = 0x14FFFFFF;
   public static final int TEXT = 0xFFE6E8F0;
   public static final int MUTED = 0xFF9498AB;
   public static final int DIM = 0xFF5E6275;
   public static final int GOOD = 0xFF6FCF97;
   public static final int BAD = 0xFFE5707A;

   /** Accent colour, refreshed from the ClickGUI module every frame. */
   public static int accent = 0xFF8A7AE8;

   public static float dt = 0.016F;
   /** Description of whatever is hovered, shown in the footer. Reset every frame. */
   public static String hint = "";
   public static Focusable focus;

   private static long last = System.nanoTime();
   private static final HashMap<Integer, String> KEY_NAMES = new HashMap<>();

   private Ui() {
   }

   public interface Focusable {
      /** @return true when the key was consumed */
      boolean key(int code, int modifiers);

      void chr(char c);

      void blur();
   }

   public static void frame() {
      long now = System.nanoTime();
      dt = Math.min((float)(now - last) / 1.0E9F, 0.05F);
      last = now;
      hint = "";
   }

   /** Exponential approach, frame rate independent, snaps when close. */
   public static float approach(float current, float target, float speed) {
      float value = current + (target - current) * (1.0F - (float)Math.exp((double)(-speed * dt)));
      return Math.abs(target - value) < 0.004F ? target : value;
   }

   public static int accentA(float alpha) {
      return Gfx.alphaOf(accent, alpha);
   }

   public static boolean inside(double mx, double my, double x, double y, double w, double h) {
      return mx >= x && mx < x + w && my >= y && my < y + h;
   }

   public static float clamp(float v, float lo, float hi) {
      return v < lo ? lo : Math.min(v, hi);
   }

   public static void setFocus(Focusable next) {
      if (focus != null && focus != next) {
         focus.blur();
      }

      focus = next;
   }

   public static void clearFocus() {
      Focusable old = focus;
      focus = null;
      if (old != null) {
         old.blur();
      }
   }

   public static String keyName(int key) {
      if (key < 0) {
         return "None";
      }

      String cached = KEY_NAMES.get(key);
      if (cached == null) {
         try {
            String name = InputUtil.fromKeyCode(key, 0).getLocalizedText().getString();
            cached = name.replace("Left ", "L").replace("Right ", "R").replace("Control", "Ctrl");
         } catch (Throwable error) {
            cached = "Key " + key;
         }

         KEY_NAMES.put(key, cached);
      }

      return cached;
   }

   // ---- colour conversion for the colour picker ------------------------------------------------------------

   public static int hsv(float h, float s, float v) {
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

   /** @param out receives hue, saturation, value in 0..1 */
   public static void toHsv(int argb, float[] out) {
      float r = (float)(argb >> 16 & 0xFF) / 255.0F;
      float g = (float)(argb >> 8 & 0xFF) / 255.0F;
      float b = (float)(argb & 0xFF) / 255.0F;
      float max = Math.max(r, Math.max(g, b));
      float min = Math.min(r, Math.min(g, b));
      float d = max - min;
      float h;
      if (d <= 0.0F) {
         h = out[0];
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

   public static String hex(int argb) {
      return String.format("#%06X", argb & 0xFFFFFF);
   }
}
