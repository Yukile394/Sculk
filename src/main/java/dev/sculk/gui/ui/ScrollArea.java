package dev.sculk.gui.ui;

import dev.sculk.render.Gfx;

/** Smooth vertical scroll state with a thin scrollbar. */
public final class ScrollArea {
   private float target;
   private float current;
   private float max;

   /** Call once per frame before reading {@link #offset()}. */
   public void update(float contentHeight, float viewHeight) {
      this.max = Math.max(0.0F, contentHeight - viewHeight);
      this.target = Ui.clamp(this.target, 0.0F, this.max);
      this.current = Ui.approach(this.current, this.target, 20.0F);
      this.current = Ui.clamp(this.current, 0.0F, this.max);
   }

   /** @param notches wheel amount, positive = up */
   public void wheel(double notches) {
      this.target = Ui.clamp(this.target - (float)notches * 22.0F, 0.0F, this.max);
   }

   public void reset() {
      this.target = 0.0F;
      this.current = 0.0F;
   }

   public float offset() {
      return (float)Math.round(this.current);
   }

   public boolean overflows() {
      return this.max > 0.5F;
   }

   public void drawBar(float x, float y, float height, float viewHeight, float contentHeight) {
      if (this.max <= 0.5F || contentHeight <= 0.0F) {
         return;
      }

      float thumb = Math.max(12.0F, height * viewHeight / contentHeight);
      float progress = this.max <= 0.0F ? 0.0F : this.current / this.max;
      Gfx.rect(x, y + (height - thumb) * progress, 2.0F, thumb, 0x40FFFFFF);
   }
}
