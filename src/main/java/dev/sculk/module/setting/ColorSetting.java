package dev.sculk.module.setting;

import java.util.function.Supplier;

/** Opaque RGB colour setting. Stored as 0xAARRGGBB (alpha is always forced to 0xFF), saved as an 8 digit hex string. */
public final class ColorSetting extends Setting<Integer> {
   public ColorSetting(String name, int defaultColor) {
      super(name, defaultColor | 0xFF000000);
   }

   public int getColor() {
      return this.value;
   }

   public void setColor(int color) {
      this.value = color | 0xFF000000;
   }

   public ColorSetting describe(String description) {
      super.describe(description);
      return this;
   }

   public ColorSetting visibleWhen(Supplier<Boolean> visible) {
      super.visibleWhen(visible);
      return this;
   }

   @Override
   public String serialize() {
      return String.format("%08X", this.value);
   }

   @Override
   public void deserialize(String raw) {
      try {
         this.value = (int)Long.parseLong(raw.trim().replace("#", ""), 16) | 0xFF000000;
      } catch (RuntimeException ignored) {
         // keep the current value when the saved text is garbage
      }
   }
}
