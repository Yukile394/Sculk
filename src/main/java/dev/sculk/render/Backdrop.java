package dev.sculk.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.sculk.util.ConfigManager;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/**
 * Character illustration drawn inside the click GUI window.
 *
 * <p>Source, first hit wins: {@code config/sculk/background.png|jpg|jpeg} (drop-in override) or the bundled asset
 * {@code assets/sculk/textures/gui/alya.png}. The file is decoded exactly once, on the first frame the GUI needs it,
 * and kept as a single GPU texture for the rest of the session. Any failure (missing file, unsupported format, decoder
 * missing on the platform, out of memory) is swallowed and simply means "no illustration"; it is never retried per
 * frame and can never crash the GUI.
 */
public final class Backdrop {
   private static final Identifier TEXTURE_ID = Identifier.of("sculk", "dynamic/backdrop");
   private static final String BUNDLED = "/assets/sculk/textures/gui/alya.png";
   private static final String[] OVERRIDES = new String[]{"background.png", "background.jpg", "background.jpeg"};
   private static final int MAX_SIDE = 1400;

   private static boolean attempted;
   private static boolean ready;
   private static int imageWidth;
   private static int imageHeight;

   private Backdrop() {
   }

   public static boolean ready() {
      return ready;
   }

   private static byte[] readSource() {
      try {
         Path dir = ConfigManager.directory();
         for (String name : OVERRIDES) {
            Path file = dir.resolve(name);
            if (Files.isRegularFile(file) && Files.size(file) < 40L * 1024L * 1024L) {
               return Files.readAllBytes(file);
            }
         }
      } catch (Throwable ignored) {
         // fall through to the bundled asset
      }

      try (InputStream in = Backdrop.class.getResourceAsStream(BUNDLED)) {
         if (in != null) {
            return in.readAllBytes();
         }
      } catch (Throwable ignored) {
         // no bundled asset
      }

      return null;
   }

   private static boolean isPng(byte[] data) {
      return data.length > 8 && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
   }

   /** Re-encodes through Java2D (handles JPG, downsizes huge images). Returns null when AWT is not available. */
   private static byte[] normalise(byte[] data) {
      try {
         java.awt.image.BufferedImage source = javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
         if (source == null) {
            return null;
         }

         int w = source.getWidth();
         int h = source.getHeight();
         double scale = Math.min(1.0, (double)MAX_SIDE / (double)Math.max(w, h));
         int tw = Math.max(1, (int)Math.round(w * scale));
         int th = Math.max(1, (int)Math.round(h * scale));
         java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(tw, th, java.awt.image.BufferedImage.TYPE_INT_ARGB);
         java.awt.Graphics2D g = out.createGraphics();
         try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, tw, th, null);
         } finally {
            g.dispose();
         }

         ByteArrayOutputStream bytes = new ByteArrayOutputStream();
         javax.imageio.ImageIO.write(out, "png", bytes);
         return bytes.toByteArray();
      } catch (Throwable error) {
         return null;
      }
   }

   private static void load() {
      attempted = true;
      try {
         byte[] data = readSource();
         if (data == null || data.length < 16) {
            return;
         }

         byte[] png = normalise(data);
         if (png == null) {
            if (!isPng(data)) {
               return; // JPG without a decoder: skip quietly
            }

            png = data;
         }

         NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
         NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
         MinecraftClient client = MinecraftClient.getInstance();
         client.getTextureManager().registerTexture(TEXTURE_ID, texture);
         try {
            texture.setFilter(true, false);
         } catch (Throwable ignored) {
            // default filtering is fine
         }

         imageWidth = image.getWidth();
         imageHeight = image.getHeight();
         ready = imageWidth > 0 && imageHeight > 0;
      } catch (Throwable error) {
         ready = false;
      }
   }

   private static float smooth(float t) {
      float k = t < 0.0F ? 0.0F : Math.min(1.0F, t);
      return k * k * (3.0F - 2.0F * k);
   }

   /**
    * Draws the illustration anchored to the bottom right of the given area, clipped to it. The left and top edges
    * fade out so the picture melts into the dark surface instead of ending in a hard edge.
    *
    * @param opacity 0..1 strength of the picture
    */
   public static void draw(DrawContext context, float x, float y, float w, float h, float opacity) {
      if (opacity <= 0.01F) {
         return;
      }

      if (!attempted) {
         load();
      }

      if (!ready) {
         return;
      }

      try {
         float dh = h * 1.04F;
         float dw = dh * (float)imageWidth / (float)imageHeight;
         float maxW = w * 0.82F;
         if (dw > maxW) {
            // very wide picture: crop from the left, keep the right part
            dw = maxW;
         }

         float cropU = dw >= dh * (float)imageWidth / (float)imageHeight ? 0.0F : 1.0F - dw / (dh * (float)imageWidth / (float)imageHeight);
         float dx = x + w - dw - 6.0F;
         float dy = y + h - dh + 2.0F;

         Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();
         RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
         RenderSystem.setShaderTexture(0, TEXTURE_ID);
         context.enableScissor(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h));
         try {
            final int cols = 6;
            final int rows = 4;
            BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            for (int r = 0; r < rows; r++) {
               for (int c = 0; c < cols; c++) {
                  float u0 = (float)c / cols;
                  float u1 = (float)(c + 1) / cols;
                  float v0 = (float)r / rows;
                  float v1 = (float)(r + 1) / rows;
                  float x0 = dx + dw * u0;
                  float x1 = dx + dw * u1;
                  float y0 = dy + dh * v0;
                  float y1 = dy + dh * v1;
                  float tu0 = cropU + (1.0F - cropU) * u0;
                  float tu1 = cropU + (1.0F - cropU) * u1;
                  int c00 = tint(u0, v0, opacity);
                  int c10 = tint(u1, v0, opacity);
                  int c11 = tint(u1, v1, opacity);
                  int c01 = tint(u0, v1, opacity);
                  buffer.vertex(matrix, x0, y0, 0.0F).texture(tu0, v0).color(c00);
                  buffer.vertex(matrix, x0, y1, 0.0F).texture(tu0, v1).color(c01);
                  buffer.vertex(matrix, x1, y1, 0.0F).texture(tu1, v1).color(c11);
                  buffer.vertex(matrix, x1, y0, 0.0F).texture(tu1, v0).color(c10);
               }
            }

            BufferRenderer.drawWithGlobalProgram(buffer.end());
         } finally {
            context.disableScissor();
            RenderSystem.disableBlend();
         }
      } catch (Throwable error) {
         ready = false; // stop drawing it rather than risk the GUI
      }
   }

   /** Per-vertex colour: slightly cool and darkened, alpha masked at the left and top edge. */
   private static int tint(float u, float v, float opacity) {
      float mask = smooth(u / 0.55F) * smooth(v / 0.18F);
      int a = Math.round(255.0F * opacity * mask * Gfx.alpha);
      return (a << 24) | 0xC4C8DA;
   }
}
