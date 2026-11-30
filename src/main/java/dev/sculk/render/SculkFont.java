package dev.sculk.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * Pre-rendered SF glyph atlases (assets/sculk/ui/sf_*.png + json) used by the click GUI. Each font is a PNG with
 * every glyph baked at 4x plus a metrics file, drawn as textured quads with float advances. No AWT / FreeType at
 * runtime, so it works on every launcher. If an atlas can not be loaded the font reports {@link #ready()} false and
 * the GUI falls back to the vanilla-safe Inter font.
 */
public final class SculkFont {
   public static final SculkFont REGULAR_6 = new SculkFont("regular6", 6.0F);
   public static final SculkFont REGULAR_7 = new SculkFont("regular7", 7.0F);
   public static final SculkFont REGULAR_85 = new SculkFont("regular85", 8.5F);
   public static final SculkFont MEDIUM_75 = new SculkFont("medium75", 7.5F);
   public static final SculkFont MEDIUM_12 = new SculkFont("medium12", 12.0F);
   public static final SculkFont SEMIBOLD_9 = new SculkFont("semibold9", 9.0F);
   public static final SculkFont[] ALL = new SculkFont[]{REGULAR_6, REGULAR_7, REGULAR_85, MEDIUM_75, MEDIUM_12, SEMIBOLD_9};

   private static final int LAST = 0x2100;

   public final String name;
   public final float size;
   private boolean attempted;
   private boolean ready;
   private Identifier texture;
   private float k = 4.0F;
   private float atlas = 512.0F;
   // per glyph: x, y, w, h, bx, by, advance  (flat array, 7 floats each)
   private float[] glyphs;
   private boolean[] present;

   private SculkFont(String name, float size) {
      this.name = name;
      this.size = size;
   }

   public boolean ready() {
      if (!this.attempted) {
         this.load();
      }

      return this.ready;
   }

   private void load() {
      this.attempted = true;
      try {
         String base = "/assets/sculk/ui/sf_" + this.name;
         JsonObject meta;
         try (InputStream in = SculkFont.class.getResourceAsStream(base + ".json")) {
            if (in == null) {
               return;
            }

            meta = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         }

         this.k = meta.get("k").getAsFloat();
         this.atlas = meta.get("atlas").getAsFloat();
         this.glyphs = new float[LAST * 7];
         this.present = new boolean[LAST];
         for (Map.Entry<String, com.google.gson.JsonElement> entry : meta.getAsJsonObject("glyphs").entrySet()) {
            int cp = Integer.parseInt(entry.getKey());
            if (cp < 0 || cp >= LAST) {
               continue;
            }

            JsonArray a = entry.getValue().getAsJsonArray();
            for (int i = 0; i < 7; i++) {
               this.glyphs[cp * 7 + i] = a.get(i).getAsFloat();
            }

            this.present[cp] = true;
         }

         NativeImage image;
         try (InputStream in = SculkFont.class.getResourceAsStream(base + ".png")) {
            if (in == null) {
               return;
            }

            image = NativeImage.read(in);
         }

         NativeImageBackedTexture tex = new NativeImageBackedTexture(image);
         this.texture = Identifier.of("sculk", "dynamic/font_" + this.name);
         MinecraftClient.getInstance().getTextureManager().registerTexture(this.texture, tex);
         try {
            tex.setFilter(true, false);
         } catch (Throwable ignored) {
            // default filtering
         }

         this.ready = true;
      } catch (Throwable error) {
         this.ready = false;
      }
   }

   public Identifier texture() {
      return this.texture;
   }

   /** Advance width in GUI units, rounded like the original client did. */
   public int width(String text) {
      if (text == null || text.isEmpty()) {
         return 0;
      }

      if (!this.ready()) {
         return Math.round((float)Fonts.width(text, Fonts.MEDIUM) * this.size / 9.0F);
      }

      return Math.round(this.rawWidth(text));
   }

   private float rawWidth(String text) {
      float w = 0.0F;
      for (int i = 0; i < text.length(); i++) {
         int c = text.charAt(i);
         if (c >= 0 && c < LAST && this.present[c]) {
            w += this.glyphs[c * 7 + 6];
         }
      }

      return w;
   }

   /**
    * Appends the quads of one string to the buffer in the shape of 2 triangles per glyph.
    *
    * @return number of vertices written
    */
   public void emit(GlyphSink sink, String text, float x, float y, int color) {
      float cx = x;
      float top = y - 1.0F;
      for (int i = 0; i < text.length(); i++) {
         int c = text.charAt(i);
         if (c < 0 || c >= LAST || !this.present[c]) {
            continue;
         }

         int o = c * 7;
         float gw = this.glyphs[o + 2];
         float gh = this.glyphs[o + 3];
         if (gw > 0.0F) {
            float x0 = cx + this.glyphs[o + 4] / this.k;
            float y0 = top + this.glyphs[o + 5] / this.k;
            float u0 = this.glyphs[o] / this.atlas;
            float v0 = this.glyphs[o + 1] / this.atlas;
            float u1 = (this.glyphs[o] + gw) / this.atlas;
            float v1 = (this.glyphs[o + 1] + gh) / this.atlas;
            sink.quad(x0, y0, x0 + gw / this.k, y0 + gh / this.k, u0, v0, u1, v1, color);
         }

         cx += this.glyphs[o + 6];
      }
   }

   public interface GlyphSink {
      void quad(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int color);
   }
}
