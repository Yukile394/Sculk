package dev.sculk.gui.ui;

import dev.sculk.render.Fonts;
import dev.sculk.render.Gfx;
import net.minecraft.client.MinecraftClient;

/** Single line text input: flat field, 1px border, thin caret. */
public final class Field implements Ui.Focusable {
   public final StringBuilder text = new StringBuilder();
   public boolean focused;
   private final int max;
   private final Runnable onEnter;
   private String shown = "";
   private int shownVersion = -1;
   private int shownWidth = -1;
   private int version;

   public Field(int max, Runnable onEnter) {
      this.max = max;
      this.onEnter = onEnter;
   }

   public int version() {
      return this.version;
   }

   public String value() {
      return this.text.toString().trim();
   }

   public void clear() {
      this.text.setLength(0);
      this.version++;
   }

   public void set(String value) {
      this.text.setLength(0);
      this.text.append(value, 0, Math.min(value.length(), this.max));
      this.version++;
   }

   public void focus() {
      this.focused = true;
      Ui.setFocus(this);
   }

   public void render(float x, float y, float w, float h, String placeholder, boolean hovered) {
      int fill = hovered || this.focused ? Ui.CELL_HOVER : Ui.FIELD;
      Gfx.rrect(x, y, w, h, 2, fill);
      Gfx.border(x, y, w, h, 2, this.focused ? Ui.accentA(0.75F) : Ui.LINE);
      float textY = Gfx.textY(y, h);
      int inner = (int)w - 12;
      if (this.text.length() == 0) {
         if (!this.focused) {
            Gfx.text(placeholder, x + 6.0F, textY, Ui.DIM, Fonts.MEDIUM);
         } else if (blink()) {
            Gfx.rect(x + 6.0F, y + 3.0F, 1.0F, h - 6.0F, Ui.TEXT);
         }

         return;
      }

      if (this.shownVersion != this.version || this.shownWidth != inner) {
         this.shownVersion = this.version;
         this.shownWidth = inner;
         this.shown = tail(this.text.toString(), inner);
      }

      Gfx.text(this.shown, x + 6.0F, textY, Ui.TEXT, Fonts.MEDIUM);
      if (this.focused && blink()) {
         Gfx.rect(x + 6.0F + (float)Fonts.width(this.shown, Fonts.MEDIUM) + 1.0F, y + 3.0F, 1.0F, h - 6.0F, Ui.TEXT);
      }
   }

   private static boolean blink() {
      return System.currentTimeMillis() / 500L % 2L == 0L;
   }

   /** Keeps the end of the text so the caret stays visible. */
   public static String tail(String text, int maxWidth) {
      if (Fonts.width(text, Fonts.MEDIUM) <= maxWidth) {
         return text;
      }

      int start = 0;
      while (start < text.length() - 1 && Fonts.width(text.substring(start), Fonts.MEDIUM) > maxWidth) {
         start++;
      }

      return text.substring(start);
   }

   @Override
   public boolean key(int code, int modifiers) {
      if (code == 259) {
         if (this.text.length() > 0) {
            this.text.setLength(this.text.length() - 1);
            this.version++;
         }

         return true;
      } else if (code == 257 || code == 335) {
         this.onEnter.run();
         return true;
      } else if (code == 256) {
         this.blur();
         Ui.focus = null;
         return true;
      } else if (code == 86 && (modifiers & 10) != 0) {
         try {
            String clip = MinecraftClient.getInstance().keyboard.getClipboard();
            if (clip != null) {
               for (int i = 0; i < clip.length(); i++) {
                  this.chr(clip.charAt(i));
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
      if (this.text.length() < this.max && !Character.isISOControl(c)) {
         this.text.append(c);
         this.version++;
      }
   }

   @Override
   public void blur() {
      this.focused = false;
   }
}
