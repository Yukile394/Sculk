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
 * 2D drawing for the click GUI: anti-aliased rounded rectangles, gradients, lines and atlas text.
 *
 * <p>Shapes are collected into one triangle buffer and text is queued; {@link #flush()} issues one draw call for all
 * shapes and then one per font for the text. Inside a group text is always above shapes.
 */
public final class Gfx {
   /** Global opacity multiplier (open / close fade). */
   public static float alpha = 1.0F;
   /** Size of one physical pixel in the current (scaled) coordinate space; used for the edge feather. */
   public static float pixel = 0.5F;
   /** Scale applied to scissor rectangles (the GUI is drawn through a scaling matrix). */
   public static float scissorScale = 1.0F;

   private static final int TEXT_CAP = 700;
   private static final SculkFont[] T_FONT = new SculkFont[TEXT_CAP];
   private static final String[] T_TEXT = new String[TEXT_CAP];
   private static final float[] T_X = new float[TEXT_CAP];
   private static final float[] T_Y = new float[TEXT_CAP];
   private static final int[] T_COLOR = new int[TEXT_CAP];
   private static int textCount;

   // scratch path buffers for rounded rectangles (4 corners * up to 13 points)
   private static final float[] PX = new float[56];
   private static final float[] PY = new float[56];
   private static final float[] NX = new float[56];
   private static final float[] NY = new float[56];
   private static final float[] QX = new float[56];
   private static final float[] QY = new float[56];
   private static final float[] QNX = new float[56];
   private static final float[] QNY = new float[56];

   private static DrawContext ctx;
   private static BufferBuilder buf;
   private static BufferBuilder textBuf;
   private static Matrix4f matrix;
   private static int scissorDepth;

   private Gfx() {
   }

   // ---------------------------------------------------------------------------------------------------------
   // Frame control
   // ---------------------------------------------------------------------------------------------------------

   public static void begin(DrawContext context) {
      ctx = context;
      matrix = context.getMatrices().peek().getPositionMatrix();
      buf = null;
      textCount = 0;
   }

   public static void reset() {
      buf = null;
      textBuf = null;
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

   public static void flush() {
      if (ctx == null) {
         return;
      }

      if (buf != null) {
         try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            BufferRenderer.drawWithGlobalProgram(buf.end());
         } finally {
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            buf = null;
         }
      }

      flushText();
   }

   private static void flushText() {
      if (textCount == 0) {
         return;
      }

      try {
         for (SculkFont font : SculkFont.ALL) {
            if (!font.ready()) {
               continue;
            }

            boolean any = false;
            for (int i = 0; i < textCount; i++) {
               if (T_FONT[i] != font) {
                  continue;
               }

               if (!any) {
                  any = true;
                  textBuf = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
               }

               font.emit(SINK, T_TEXT[i], T_X[i], T_Y[i], T_COLOR[i]);
            }

            if (any) {
               RenderSystem.enableBlend();
               RenderSystem.defaultBlendFunc();
               RenderSystem.disableCull();
               RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
               RenderSystem.setShaderTexture(0, font.texture());
               try {
                  BufferRenderer.drawWithGlobalProgram(textBuf.end());
               } finally {
                  RenderSystem.enableCull();
                  RenderSystem.disableBlend();
                  textBuf = null;
               }
            }
         }

         // fonts whose atlas is missing: scaled Inter fallback so the GUI stays readable
         for (int i = 0; i < textCount; i++) {
            if (!T_FONT[i].ready()) {
               float s = T_FONT[i].size / 9.0F;
               ctx.getMatrices().push();
               ctx.getMatrices().translate(T_X[i], T_Y[i], 0.0F);
               ctx.getMatrices().scale(s, s, 1.0F);
               Fonts.draw(ctx, T_TEXT[i], 0.0F, 0.0F, T_COLOR[i], Fonts.MEDIUM);
               ctx.getMatrices().pop();
            }
         }
      } finally {
         for (int i = 0; i < textCount; i++) {
            T_TEXT[i] = null;
            T_FONT[i] = null;
         }

         textCount = 0;
      }
   }

   private static final SculkFont.GlyphSink SINK = (x0, y0, x1, y1, u0, v0, u1, v1, color) -> {
      BufferBuilder b = textBuf;
      Matrix4f m = matrix;
      b.vertex(m, x0, y0, 0.0F).texture(u0, v0).color(color);
      b.vertex(m, x0, y1, 0.0F).texture(u0, v1).color(color);
      b.vertex(m, x1, y1, 0.0F).texture(u1, v1).color(color);
      b.vertex(m, x0, y0, 0.0F).texture(u0, v0).color(color);
      b.vertex(m, x1, y1, 0.0F).texture(u1, v1).color(color);
      b.vertex(m, x1, y0, 0.0F).texture(u1, v0).color(color);
   };

   /** Flush clipped to a rectangle given in the scaled coordinate space. */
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
      float s = scissorScale;
      ctx.enableScissor((int)Math.floor(x1 * s), (int)Math.floor(y1 * s), (int)Math.ceil(x2 * s), (int)Math.ceil(y2 * s));
      scissorDepth++;
   }

   public static void endScissor() {
      if (scissorDepth > 0) {
         scissorDepth--;
         ctx.disableScissor();
      }
   }

   // ---------------------------------------------------------------------------------------------------------
   // Colours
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
   // Triangles
   // ---------------------------------------------------------------------------------------------------------

   private static void vert(float x, float y, int c) {
      if (buf == null) {
         buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
      }

      buf.vertex(matrix, x, y, 0.0F).color(c);
   }

   private static void tri(float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3) {
      if ((c1 >>> 24) < 2 && (c2 >>> 24) < 2 && (c3 >>> 24) < 2) {
         return;
      }

      vert(x1, y1, c1);
      vert(x2, y2, c2);
      vert(x3, y3, c3);
   }

   /** Plain rectangle with per-corner colours (top left, top right, bottom right, bottom left). */
   public static void grad4(float x, float y, float w, float h, int tl, int tr, int br, int bl) {
      if (w <= 0.0F || h <= 0.0F) {
         return;
      }

      int a = mul(tl);
      int b = mul(tr);
      int c = mul(br);
      int d = mul(bl);
      tri(x, y, a, x + w, y, b, x + w, y + h, c);
      tri(x, y, a, x + w, y + h, c, x, y + h, d);
   }

   public static void rect(float x, float y, float w, float h, int color) {
      grad4(x, y, w, h, color, color, color, color);
   }

   public static void gradH(float x, float y, float w, float h, int left, int right) {
      grad4(x, y, w, h, left, right, right, left);
   }

   public static void gradV(float x, float y, float w, float h, int top, int bottom) {
      grad4(x, y, w, h, top, top, bottom, bottom);
   }

   /** Thick line as a quad. */
   public static void line(float x1, float y1, float x2, float y2, float thickness, int color) {
      float dx = x2 - x1;
      float dy = y2 - y1;
      float len = (float)Math.sqrt(dx * dx + dy * dy);
      if (len < 0.0001F) {
         return;
      }

      float nx = -dy / len * thickness * 0.5F;
      float ny = dx / len * thickness * 0.5F;
      int c = mul(color);
      tri(x1 + nx, y1 + ny, c, x2 + nx, y2 + ny, c, x2 - nx, y2 - ny, c);
      tri(x1 + nx, y1 + ny, c, x2 - nx, y2 - ny, c, x1 - nx, y1 - ny, c);
   }

   // ---------------------------------------------------------------------------------------------------------
   // Rounded rectangles
   // ---------------------------------------------------------------------------------------------------------

   private static int segments(float r) {
      return Math.max(2, Math.min(12, (int)Math.ceil(r * 1.2F)));
   }

   /** Builds the outline of a rounded rectangle; returns the point count. Normals point outwards. */
   private static int path(float[] px, float[] py, float[] nx, float[] ny, float x, float y, float w, float h, float radius) {
      float r = Math.max(0.0F, Math.min(radius, Math.min(w, h) * 0.5F));
      int segs = r < 0.05F ? 1 : segments(r);
      int n = 0;
      float[][] centers = new float[][]{{x + w - r, y + r, -90.0F}, {x + w - r, y + h - r, 0.0F}, {x + r, y + h - r, 90.0F}, {x + r, y + r, 180.0F}};
      for (float[] c : centers) {
         for (int i = 0; i <= segs; i++) {
            double rad = Math.toRadians(c[2] + 90.0 * ((double)i / (double)segs));
            float cs = (float)Math.cos(rad);
            float sn = (float)Math.sin(rad);
            px[n] = c[0] + cs * r;
            py[n] = c[1] + sn * r;
            nx[n] = cs;
            ny[n] = sn;
            n++;
         }
      }

      return n;
   }

   private static void fillPath(float[] px, float[] py, float[] nx, float[] ny, int n, float cx, float cy, int color, boolean feather) {
      int c = mul(color);
      if ((c >>> 24) < 2) {
         return;
      }

      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         tri(cx, cy, c, px[i], py[i], c, px[j], py[j], c);
      }

      if (feather) {
         int c0 = c & 0xFFFFFF;
         float f = pixel * 0.75F;
         for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = px[i] + nx[i] * f;
            float ay = py[i] + ny[i] * f;
            float bx = px[j] + nx[j] * f;
            float by = py[j] + ny[j] * f;
            tri(px[i], py[i], c, px[j], py[j], c, bx, by, c0);
            tri(px[i], py[i], c, bx, by, c0, ax, ay, c0);
         }
      }
   }

   /** Anti-aliased filled rounded rectangle. */
   public static void roundedRect(float x, float y, float w, float h, float r, int color) {
      if (w <= 0.0F || h <= 0.0F || (mul(color) >>> 24) < 2) {
         return;
      }

      int n = path(PX, PY, NX, NY, x, y, w, h, r);
      fillPath(PX, PY, NX, NY, n, x + w * 0.5F, y + h * 0.5F, color, true);
   }

   /** Rounded rectangle with a thin border ring and a separate fill (no overlap, so translucent colours stay clean). */
   public static void roundedRectBorder(float x, float y, float w, float h, float r, float border, int fill, int borderColor) {
      if (w <= 0.0F || h <= 0.0F) {
         return;
      }

      int n = path(PX, PY, NX, NY, x, y, w, h, r);
      float bw = Math.min(border, Math.min(w, h) * 0.5F);
      int m = path(QX, QY, QNX, QNY, x + bw, y + bw, w - bw * 2.0F, h - bw * 2.0F, Math.max(0.0F, r - bw));
      if (m != n) {
         // degenerate sizes: plain fill
         fillPath(PX, PY, NX, NY, n, x + w * 0.5F, y + h * 0.5F, fill, true);
         return;
      }

      int bc = mul(borderColor);
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         tri(PX[i], PY[i], bc, PX[j], PY[j], bc, QX[j], QY[j], bc);
         tri(PX[i], PY[i], bc, QX[j], QY[j], bc, QX[i], QY[i], bc);
      }

      // soft outer edge of the ring
      int c0 = bc & 0xFFFFFF;
      float f = pixel * 0.75F;
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float ax = PX[i] + NX[i] * f;
         float ay = PY[i] + NY[i] * f;
         float bx = PX[j] + NX[j] * f;
         float by = PY[j] + NY[j] * f;
         tri(PX[i], PY[i], bc, PX[j], PY[j], bc, bx, by, c0);
         tri(PX[i], PY[i], bc, bx, by, c0, ax, ay, c0);
      }

      fillPath(QX, QY, QNX, QNY, m, x + w * 0.5F, y + h * 0.5F, fill, false);
   }

   // ---------------------------------------------------------------------------------------------------------
   // Text
   // ---------------------------------------------------------------------------------------------------------

   public static void text(SculkFont font, String text, float x, float y, int color) {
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

      T_FONT[textCount] = font;
      T_TEXT[textCount] = text;
      T_X[textCount] = x;
      T_Y[textCount] = y;
      T_COLOR[textCount] = c;
      textCount++;
   }

   public static void textCentered(SculkFont font, String text, float centerX, float y, int color) {
      text(font, text, centerX - (float)font.width(text) * 0.5F, y, color);
   }
}
