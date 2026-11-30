package dev.sculk.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.joml.Matrix4f;

/**
 * Immediate-mode 2D drawing for the click GUI.
 *
 * <p>Shapes are collected into a single quad buffer and text is queued; {@link #flush()} then issues one draw call for
 * all shapes followed by the queued strings. Inside one group every string is therefore drawn above every shape, which
 * is exactly what a flat UI wants, and a whole panel costs one shape draw call instead of one per rectangle.
 * Coordinates are snapped to whole GUI units so edges stay crisp.
 */
public final class Gfx {
   /** Global opacity multiplier (used for the open / close fade). */
   public static float alpha = 1.0F;

   private static final int TEXT_CAP = 640;
   private static final String[] T_TEXT = new String[TEXT_CAP];
   private static final float[] T_X = new float[TEXT_CAP];
   private static final float[] T_Y = new float[TEXT_CAP];
   private static final int[] T_COLOR = new int[TEXT_CAP];
   private static final int[] T_WEIGHT = new int[TEXT_CAP];
   private static int textCount;

   /** Corner pixel insets per radius, row 0 is the outermost row. */
   private static final int[][] INSETS = buildInsets();

   private static DrawContext ctx;
   private static BufferBuilder buf;
   private static Matrix4f matrix;
   private static int scissorDepth;

   private Gfx() {
   }

   private static int[][] buildInsets() {
      int[][] table = new int[8][];
      for (int r = 0; r < table.length; r++) {
         table[r] = new int[r];
         for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            table[r][i] = (int)Math.round(r - Math.sqrt(r * r - dy * dy));
         }
      }

      return table;
   }

   // ---------------------------------------------------------------------------------------------------------
   // Frame / group control
   // ---------------------------------------------------------------------------------------------------------

   public static void begin(DrawContext context) {
      ctx = context;
      matrix = context.getMatrices().peek().getPositionMatrix();
      buf = null;
      textCount = 0;
   }

   /** Drops everything queued and unwinds scissors; used after an exception so the next frame starts clean. */
   public static void reset() {
      buf = null;
      textCount = 0;
      alpha = 1.0F;
      DrawContext context = ctx;
      while (scissorDepth > 0) {
         scissorDepth--;
         try {
            if (context != null) {
               context.disableScissor();
            }
         } catch (Throwable ignored) {
            // stack already empty
         }
      }
   }

   public static DrawContext context() {
      return ctx;
   }

   /** Draws the queued shapes, then the queued text. */
   public static void flush() {
      if (ctx == null) {
         return;
      }

      if (buf != null) {
         try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            BufferRenderer.drawWithGlobalProgram(buf.end());
         } finally {
            RenderSystem.disableBlend();
            buf = null;
         }
      }

      for (int i = 0; i < textCount; i++) {
         Fonts.draw(ctx, T_TEXT[i], T_X[i], T_Y[i], T_COLOR[i], T_WEIGHT[i]);
         T_TEXT[i] = null;
      }

      textCount = 0;
   }

   /** Flush clipped to a rectangle. */
   public static void flush(float x1, float y1, float x2, float y2) {
      if (ctx == null) {
         return;
      }

      scissor(x1, y1, x2, y2);
      try {
         flush();
      } finally {
         endScissor();
      }
   }

   public static void scissor(float x1, float y1, float x2, float y2) {
      ctx.enableScissor(Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2));
      scissorDepth++;
   }

   public static void endScissor() {
      if (scissorDepth > 0) {
         scissorDepth--;
         ctx.disableScissor();
      }
   }

   // ---------------------------------------------------------------------------------------------------------
   // Colour helpers
   // ---------------------------------------------------------------------------------------------------------

   private static int mul(int color) {
      if (alpha >= 0.999F) {
         return color;
      }

      int a = Math.round((float)(color >>> 24) * alpha);
      return (a << 24) | (color & 0xFFFFFF);
   }

   public static int alphaOf(int color, float factor) {
      float f = factor < 0.0F ? 0.0F : Math.min(1.0F, factor);
      return ((int)((float)(color >>> 24) * f) << 24) | (color & 0xFFFFFF);
   }

   public static int mix(int a, int b, float t) {
      float k = t < 0.0F ? 0.0F : Math.min(1.0F, t);
      int aa = (int)((float)(a >>> 24) * (1.0F - k) + (float)(b >>> 24) * k);
      int ar = (int)((float)(a >> 16 & 0xFF) * (1.0F - k) + (float)(b >> 16 & 0xFF) * k);
      int ag = (int)((float)(a >> 8 & 0xFF) * (1.0F - k) + (float)(b >> 8 & 0xFF) * k);
      int ab = (int)((float)(a & 0xFF) * (1.0F - k) + (float)(b & 0xFF) * k);
      return aa << 24 | ar << 16 | ag << 8 | ab;
   }

   // ---------------------------------------------------------------------------------------------------------
   // Shapes
   // ---------------------------------------------------------------------------------------------------------

   private static void quad(float x1, float y1, float x2, float y2, int tl, int tr, int br, int bl) {
      if (x2 <= x1 || y2 <= y1 || matrix == null) {
         return;
      }

      if ((tl >>> 24) < 3 && (tr >>> 24) < 3 && (br >>> 24) < 3 && (bl >>> 24) < 3) {
         return;
      }

      if (buf == null) {
         buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
      }

      buf.vertex(matrix, x1, y1, 0.0F).color(tl);
      buf.vertex(matrix, x1, y2, 0.0F).color(bl);
      buf.vertex(matrix, x2, y2, 0.0F).color(br);
      buf.vertex(matrix, x2, y1, 0.0F).color(tr);
   }

   /** Solid rectangle. */
   public static void rect(float x, float y, float w, float h, int color) {
      int c = mul(color);
      float x1 = (float)Math.round(x);
      float y1 = (float)Math.round(y);
      quad(x1, y1, (float)Math.round(x + w), (float)Math.round(y + h), c, c, c, c);
   }

   /** Rectangle with small pixel-stepped corners (radius 0..7). */
   public static void rrect(float x, float y, float w, float h, int radius, int color) {
      int x1 = Math.round(x);
      int y1 = Math.round(y);
      int x2 = Math.round(x + w);
      int y2 = Math.round(y + h);
      int width = x2 - x1;
      int height = y2 - y1;
      if (width <= 0 || height <= 0) {
         return;
      }

      int c = mul(color);
      int r = Math.max(0, Math.min(Math.min(radius, 7), Math.min(width, height) / 2));
      if (r == 0) {
         quad((float)x1, (float)y1, (float)x2, (float)y2, c, c, c, c);
         return;
      }

      quad((float)x1, (float)(y1 + r), (float)x2, (float)(y2 - r), c, c, c, c);
      int[] insets = INSETS[r];
      for (int i = 0; i < r; i++) {
         int inset = insets[i];
         quad((float)(x1 + inset), (float)(y1 + i), (float)(x2 - inset), (float)(y1 + i + 1), c, c, c, c);
         quad((float)(x1 + inset), (float)(y2 - i - 1), (float)(x2 - inset), (float)(y2 - i), c, c, c, c);
      }
   }

   /** One pixel outline that follows the same corner shape as {@link #rrect}. */
   public static void border(float x, float y, float w, float h, int radius, int color) {
      int x1 = Math.round(x);
      int y1 = Math.round(y);
      int x2 = Math.round(x + w);
      int y2 = Math.round(y + h);
      int width = x2 - x1;
      int height = y2 - y1;
      if (width < 2 || height < 2) {
         return;
      }

      int c = mul(color);
      int r = Math.max(0, Math.min(Math.min(radius, 7), Math.min(width, height) / 2));
      int[] insets = r == 0 ? new int[0] : INSETS[r];
      int top = r == 0 ? 0 : insets[0];
      // top and bottom edges
      quad((float)(x1 + top), (float)y1, (float)(x2 - top), (float)(y1 + 1), c, c, c, c);
      quad((float)(x1 + top), (float)(y2 - 1), (float)(x2 - top), (float)(y2), c, c, c, c);
      // straight side edges
      quad((float)x1, (float)(y1 + r), (float)(x1 + 1), (float)(y2 - r), c, c, c, c);
      quad((float)(x2 - 1), (float)(y1 + r), (float)x2, (float)(y2 - r), c, c, c, c);
      // corner pixels
      for (int i = 1; i < r; i++) {
         int inset = insets[i];
         int span = Math.max(1, insets[i - 1] - inset);
         quad((float)(x1 + inset), (float)(y1 + i), (float)(x1 + inset + span), (float)(y1 + i + 1), c, c, c, c);
         quad((float)(x2 - inset - span), (float)(y1 + i), (float)(x2 - inset), (float)(y1 + i + 1), c, c, c, c);
         quad((float)(x1 + inset), (float)(y2 - i - 1), (float)(x1 + inset + span), (float)(y2 - i), c, c, c, c);
         quad((float)(x2 - inset - span), (float)(y2 - i - 1), (float)(x2 - inset), (float)(y2 - i), c, c, c, c);
      }
   }

   public static void gradV(float x, float y, float w, float h, int top, int bottom) {
      int t = mul(top);
      int b = mul(bottom);
      quad((float)Math.round(x), (float)Math.round(y), (float)Math.round(x + w), (float)Math.round(y + h), t, t, b, b);
   }

   public static void gradH(float x, float y, float w, float h, int left, int right) {
      int l = mul(left);
      int r = mul(right);
      quad((float)Math.round(x), (float)Math.round(y), (float)Math.round(x + w), (float)Math.round(y + h), l, r, r, l);
   }

   /** Four corner colours, clockwise from the top left. */
   public static void grad4(float x, float y, float w, float h, int tl, int tr, int br, int bl) {
      quad((float)Math.round(x), (float)Math.round(y), (float)Math.round(x + w), (float)Math.round(y + h), mul(tl), mul(tr), mul(br), mul(bl));
   }

   // ---------------------------------------------------------------------------------------------------------
   // Text
   // ---------------------------------------------------------------------------------------------------------

   public static void text(String text, float x, float y, int color, int weight) {
      if (text == null || text.isEmpty()) {
         return;
      }

      int c = mul(color);
      if ((c >>> 24) < 4) {
         return;
      }

      if (textCount >= TEXT_CAP) {
         flush();
      }

      T_TEXT[textCount] = text;
      T_X[textCount] = x;
      T_Y[textCount] = y;
      T_COLOR[textCount] = c;
      T_WEIGHT[textCount] = weight;
      textCount++;
   }

   public static void text(String text, float x, float y, int color) {
      text(text, x, y, color, Fonts.MEDIUM);
   }

   public static void textRight(String text, float right, float y, int color, int weight) {
      text(text, right - (float)Fonts.width(text, weight), y, color, weight);
   }

   public static void textCentered(String text, float centerX, float y, int color, int weight) {
      text(text, centerX - (float)Fonts.width(text, weight) / 2.0F, y, color, weight);
   }

   /** Y that vertically centres a line of text inside a box. */
   public static float textY(float y, float height) {
      return y + (height - 8.0F) / 2.0F;
   }
}
