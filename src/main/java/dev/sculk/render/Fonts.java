package dev.sculk.render;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Text helper for the whole client UI.
 *
 * <p>The UI font is Inter (Regular / Medium / SemiBold). The glyphs are pre-rendered into bitmap sheets
 * (assets/sculk/font/inter_*.png + json), so no FreeType / TrueType provider is involved and the font loads on
 * every launcher and GPU. A missing glyph falls back to the vanilla font ("reference" provider), a missing or broken
 * font resource falls back to the vanilla font through the runtime probe, and nothing here can throw into the game.
 *
 * <p>F9 in the click GUI cycles AUTO -> VANILLA -> CUSTOM; the choice is saved to config/sculk_font.txt.
 */
public final class Fonts {
   public static final int REGULAR = 0;
   public static final int MEDIUM = 1;
   public static final int SEMIBOLD = 2;

   private static final Identifier[] IDS = new Identifier[]{
      Identifier.of("sculk", "inter_regular"), Identifier.of("sculk", "inter_medium"), Identifier.of("sculk", "inter_semibold")
   };
   private static final String CONFIG_FILE = "sculk_font.txt";
   private static final int CACHE_LIMIT = 2500;

   public enum Mode {
      /** Inter when the probe says it works, vanilla otherwise. */
      AUTO,
      /** Always the vanilla Minecraft font. */
      VANILLA,
      /** Always Inter, no probe. */
      CUSTOM
   }

   @SuppressWarnings("unchecked")
   private static final HashMap<String, Text>[] TEXTS = new HashMap[]{new HashMap<String, Text>(), new HashMap<String, Text>(), new HashMap<String, Text>()};
   @SuppressWarnings("unchecked")
   private static final HashMap<String, Integer>[] WIDTHS = new HashMap[]{new HashMap<String, Integer>(), new HashMap<String, Integer>(), new HashMap<String, Integer>()};
   private static final HashMap<String, String> FIT = new HashMap<>();

   private static Mode mode = loadMode();
   private static Boolean probeResult;
   private static int revision;
   private static long lastProbe;

   private Fonts() {
   }

   // ---------------------------------------------------------------------------------------------------------
   // Mode handling
   // ---------------------------------------------------------------------------------------------------------

   private static Path configPath() {
      return FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FILE);
   }

   private static Mode loadMode() {
      try {
         Path path = configPath();
         if (Files.isRegularFile(path)) {
            String raw = Files.readString(path, StandardCharsets.UTF_8).trim().toUpperCase();
            if (raw.equals("SF")) {
               return Mode.AUTO; // old value of the previous SF font
            }

            return Mode.valueOf(raw);
         }
      } catch (Throwable ignored) {
         // unreadable or garbage config: use the default
      }

      return Mode.AUTO;
   }

   private static void saveMode() {
      try {
         Files.writeString(configPath(), mode.name(), StandardCharsets.UTF_8);
      } catch (Throwable ignored) {
         // the choice just will not survive a restart
      }
   }

   public static Mode mode() {
      return mode;
   }

   public static void setMode(Mode next) {
      mode = next;
      probeResult = null;
      clearCaches();
      saveMode();
   }

   public static void cycleMode() {
      Mode[] all = Mode.values();
      setMode(all[(mode.ordinal() + 1) % all.length]);
   }

   public static String modeLabel() {
      return mode.name() + (mode == Mode.AUTO ? (usesCustomFont() ? " (Inter)" : " (Vanilla)") : "");
   }

   /** Bumps whenever caches were dropped, so layouts that depend on text widths know to measure again. */
   public static int revision() {
      return revision;
   }

   public static boolean usesCustomFont() {
      switch (mode) {
         case CUSTOM:
            return true;
         case VANILLA:
            return false;
         default:
            return customFontWorks();
      }
   }

   private static boolean customFontWorks() {
      Boolean cached = probeResult;
      if (cached == null) {
         cached = probe();
         probeResult = cached;
         lastProbe = System.currentTimeMillis();
      }

      return cached;
   }

   /** A real proportional font gives different advances for narrow and wide glyphs; a missing font does not. */
   private static boolean probe() {
      try {
         TextRenderer renderer = renderer();
         if (renderer == null) {
            return false;
         }

         Style style = Style.EMPTY.withFont(IDS[MEDIUM]);
         int narrow = renderer.getWidth(Text.literal("i").setStyle(style));
         int wide = renderer.getWidth(Text.literal("W").setStyle(style));
         int mid = renderer.getWidth(Text.literal("m").setStyle(style));
         return narrow > 0 && wide > narrow + 3 && mid > narrow + 3;
      } catch (Throwable error) {
         return false;
      }
   }

   // ---------------------------------------------------------------------------------------------------------
   // Caches
   // ---------------------------------------------------------------------------------------------------------

   private static void clearCaches() {
      for (int i = 0; i < 3; i++) {
         TEXTS[i].clear();
         WIDTHS[i].clear();
      }

      FIT.clear();
      revision++;
   }

   /** Called by the GUI once per frame (cheap): re-probes now and then so a resource reload is noticed. */
   public static void housekeeping() {
      long now = System.currentTimeMillis();
      if (now - lastProbe > 20000L) {
         lastProbe = now;
         if (mode == Mode.AUTO) {
            Boolean before = probeResult;
            probeResult = null;
            if (before == null || before != customFontWorks()) {
               clearCaches();
            }
         }
      }

      if (TEXTS[0].size() > CACHE_LIMIT || TEXTS[1].size() > CACHE_LIMIT || TEXTS[2].size() > CACHE_LIMIT || FIT.size() > 600) {
         clearCaches();
      }
   }

   private static TextRenderer renderer() {
      MinecraftClient client = MinecraftClient.getInstance();
      return client == null ? null : client.textRenderer;
   }

   private static int clampWeight(int weight) {
      return weight < 0 ? 0 : Math.min(weight, 2);
   }

   // ---------------------------------------------------------------------------------------------------------
   // Drawing
   // ---------------------------------------------------------------------------------------------------------

   public static Text styled(String text, int weight) {
      int w = clampWeight(weight);
      HashMap<String, Text> cache = TEXTS[w];
      Text cached = cache.get(text);
      if (cached == null) {
         MutableText out = Text.literal(text);
         Style style = usesCustomFont() ? Style.EMPTY.withFont(IDS[w]) : Style.EMPTY.withBold(w == SEMIBOLD);
         out.setStyle(style);
         cache.put(text, out);
         cached = out;
      }

      return cached;
   }

   public static Text styled(String text, boolean bold) {
      return styled(text, bold ? SEMIBOLD : MEDIUM);
   }

   public static void draw(DrawContext context, String text, float x, float y, int color, int weight) {
      if (text == null || text.isEmpty() || (color >>> 24) < 4) {
         return;
      }

      TextRenderer renderer = renderer();
      if (renderer != null) {
         context.drawText(renderer, styled(text, weight), Math.round(x), Math.round(y), color, false);
      }
   }

   public static void draw(DrawContext context, String text, float x, float y, int color, boolean bold, boolean shadow) {
      if (text == null || text.isEmpty() || (color >>> 24) < 4) {
         return;
      }

      TextRenderer renderer = renderer();
      if (renderer != null) {
         context.drawText(renderer, styled(text, bold ? SEMIBOLD : MEDIUM), Math.round(x), Math.round(y), color, shadow);
      }
   }

   public static void draw(DrawContext context, String text, float x, float y, int color, boolean bold) {
      draw(context, text, x, y, color, bold, false);
   }

   public static void draw(DrawContext context, String text, float x, float y, int color) {
      draw(context, text, x, y, color, MEDIUM);
   }

   public static void drawShadow(DrawContext context, String text, float x, float y, int color) {
      draw(context, text, x, y, color, false, true);
   }

   public static void drawScaled(DrawContext context, String text, float x, float y, float scale, int color, boolean bold) {
      if (text == null || text.isEmpty() || (color >>> 24) < 4) {
         return;
      }

      TextRenderer renderer = renderer();
      if (renderer == null) {
         return;
      }

      context.getMatrices().push();
      context.getMatrices().translate(x, y, 0.0F);
      context.getMatrices().scale(scale, scale, 1.0F);
      context.drawText(renderer, styled(text, bold ? SEMIBOLD : MEDIUM), 0, 0, color, false);
      context.getMatrices().pop();
   }

   public static void drawCentered(DrawContext context, String text, float centerX, float y, int color, boolean bold) {
      draw(context, text, centerX - (float)width(text, bold ? SEMIBOLD : MEDIUM) / 2.0F, y, color, bold ? SEMIBOLD : MEDIUM);
   }

   public static int width(String text, int weight) {
      if (text == null || text.isEmpty()) {
         return 0;
      }

      int w = clampWeight(weight);
      Integer cached = WIDTHS[w].get(text);
      if (cached == null) {
         TextRenderer renderer = renderer();
         int measured = renderer == null ? text.length() * 5 : renderer.getWidth(styled(text, w));
         cached = measured;
         WIDTHS[w].put(text, cached);
      }

      return cached;
   }

   public static int width(String text, boolean bold) {
      return width(text, bold ? SEMIBOLD : MEDIUM);
   }

   public static int width(String text) {
      return width(text, MEDIUM);
   }

   /** Line box height used by the UI (the font is baked for a 9 unit line). */
   public static int lineHeight() {
      return 9;
   }

   /** Text cut to maxWidth with an ellipsis; the result is cached so it does not allocate every frame. */
   public static String fit(String text, int maxWidth, int weight) {
      if (text == null || text.isEmpty() || width(text, weight) <= maxWidth) {
         return text == null ? "" : text;
      }

      String key = weight + ":" + maxWidth + ":" + text;
      String cached = FIT.get(key);
      if (cached == null) {
         String ellipsis = "…";
         int budget = maxWidth - width(ellipsis, weight);
         StringBuilder out = new StringBuilder();
         for (int i = 0; i < text.length(); i++) {
            if (width(out.toString() + text.charAt(i), weight) > budget) {
               break;
            }

            out.append(text.charAt(i));
         }

         cached = out + ellipsis;
         FIT.put(key, cached);
      }

      return cached;
   }

   /** Word wrap; allocates, so callers cache the result. */
   public static List<String> wrap(String text, int maxWidth, int weight) {
      List<String> lines = new ArrayList<>();
      if (text == null || text.isEmpty()) {
         return lines;
      }

      StringBuilder line = new StringBuilder();
      for (String word : text.split(" ")) {
         String candidate = line.length() == 0 ? word : line + " " + word;
         if (line.length() > 0 && width(candidate, weight) > maxWidth) {
            lines.add(line.toString());
            line.setLength(0);
            line.append(word);
         } else {
            line.setLength(0);
            line.append(candidate);
         }
      }

      if (line.length() > 0) {
         lines.add(line.toString());
      }

      return lines;
   }
}
