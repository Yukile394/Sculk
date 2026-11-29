package dev.sculk.render;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * <p>The UI prefers the bundled SF Medium TrueType font (assets/sculk/font/*.json). That font is loaded through
 * FreeType, and on some machines (other mods bundling their own LWJGL FreeType, resource packs overriding fonts,
 * old/odd GPU drivers, Iris/Sodium font hooks...) the provider fails or produces empty glyphs. Everything else in the
 * GUI is plain geometry, so the result was a GUI with all panels visible but <b>no text at all</b>.
 *
 * <p>This class now:
 * <ul>
 *   <li>probes the custom font at runtime (a working proportional font has {@code i < W} and {@code i < m}; a failed
 *       font collapses to the fixed-width missing glyph) and silently falls back to the vanilla font when it fails,</li>
 *   <li>offers a manual override that works even when no text is visible: press <b>F9</b> in the ClickGUI to cycle
 *       AUTO -> VANILLA -> SF. The choice is saved to {@code config/sculk_font.txt}.</li>
 * </ul>
 */
public final class Fonts {
   public static final Identifier MEDIUM = Identifier.of("sculk", "sf_medium");
   public static final Identifier BOLD = Identifier.of("sculk", "sf_bold");

   public enum Mode {
      /** Use SF when the probe says it works, vanilla otherwise. */
      AUTO,
      /** Always vanilla Minecraft font. */
      VANILLA,
      /** Always the bundled SF font (no probe). */
      SF
   }

   private static final String CONFIG_FILE = "sculk_font.txt";

   // The same few hundred strings are measured and drawn every frame; building a Text and measuring it each time
   // was a large part of the GUI cost, so both are cached (cleared every 30 s and whenever they grow too large,
   // which also picks up a font reload and re-runs the probe).
   private static final java.util.HashMap<String, Text> STYLED_CACHE = new java.util.HashMap<>();
   private static final java.util.HashMap<String, Text> STYLED_BOLD_CACHE = new java.util.HashMap<>();
   private static final java.util.HashMap<String, Integer> WIDTH_CACHE = new java.util.HashMap<>();
   private static final java.util.HashMap<String, Integer> WIDTH_BOLD_CACHE = new java.util.HashMap<>();
   private static long lastClear = System.currentTimeMillis();

   private static Mode mode = loadMode();
   /** null = not probed yet (or invalidated by a reload). */
   private static Boolean probeResult;

   private Fonts() {
   }

   // ------------------------------------------------------------------------------------------------
   // Mode handling / persistence
   // ------------------------------------------------------------------------------------------------

   private static Path configPath() {
      return FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FILE);
   }

   private static Mode loadMode() {
      try {
         Path path = configPath();
         if (Files.isRegularFile(path)) {
            return Mode.valueOf(Files.readString(path, StandardCharsets.UTF_8).trim().toUpperCase());
         }
      } catch (Throwable ignored) {
         // unreadable or garbage config: fall through to the default
      }

      // No saved choice: vanilla is the safe default. The SF font draws invisible text on some devices (mobile
      // launchers such as Moho/Pojav) and the probe cannot always tell, so SF is opt-in (F9 or sculk_font.txt = SF).
      return Mode.VANILLA;
   }

   private static void saveMode() {
      try {
         Files.writeString(configPath(), mode.name(), StandardCharsets.UTF_8);
      } catch (Throwable ignored) {
         // the override just will not survive a restart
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

   /** AUTO -> VANILLA -> SF -> AUTO. Bound to F9 in the ClickGUI so it works even when no text is visible. */
   public static void cycleMode() {
      Mode[] all = Mode.values();
      setMode(all[(mode.ordinal() + 1) % all.length]);
   }

   /** Short label for the ClickGUI footer: what is being asked for and what is really in use. */
   public static String modeLabel() {
      return mode.name() + (mode == Mode.AUTO ? (usesCustomFont() ? " (SF)" : " (Vanilla)") : "");
   }

   /** True when text is currently drawn with the bundled SF font, false when the vanilla font is used. */
   public static boolean usesCustomFont() {
      return switch (mode) {
         case SF -> true;
         case VANILLA -> false;
         case AUTO -> customFontWorks();
      };
   }

   private static boolean customFontWorks() {
      Boolean cached = probeResult;
      if (cached == null) {
         cached = probe();
         probeResult = cached;
      }

      return cached;
   }

   /**
    * A real proportional font gives different advances for narrow and wide glyphs. A font whose provider failed to
    * load falls back to the missing / blank glyph, which has one fixed advance for every character.
    */
   private static boolean probe() {
      try {
         TextRenderer renderer = renderer();
         if (renderer == null) {
            return false;
         }

         Style style = Style.EMPTY.withFont(MEDIUM);
         int narrow = renderer.getWidth(Text.literal("i").setStyle(style));
         int wide = renderer.getWidth(Text.literal("W").setStyle(style));
         int mid = renderer.getWidth(Text.literal("m").setStyle(style));
         int sentence = renderer.getWidth(Text.literal("Search modules...").setStyle(style));
         return narrow > 0 && wide > narrow && mid > narrow && sentence > 0;
      } catch (Throwable error) {
         return false;
      }
   }

   // ------------------------------------------------------------------------------------------------
   // Caches
   // ------------------------------------------------------------------------------------------------

   private static void clearCaches() {
      STYLED_CACHE.clear();
      STYLED_BOLD_CACHE.clear();
      WIDTH_CACHE.clear();
      WIDTH_BOLD_CACHE.clear();
      lastClear = System.currentTimeMillis();
   }

   private static void housekeeping() {
      long now = System.currentTimeMillis();
      if (now - lastClear > 30000L || STYLED_CACHE.size() > 1500 || STYLED_BOLD_CACHE.size() > 1500 || WIDTH_CACHE.size() > 1500 || WIDTH_BOLD_CACHE.size() > 1500) {
         clearCaches();
         // fonts may have been reloaded (resource pack change, F3+T): look again
         probeResult = null;
      }
   }

   private static TextRenderer renderer() {
      return MinecraftClient.getInstance().textRenderer;
   }

   // ------------------------------------------------------------------------------------------------
   // Drawing
   // ------------------------------------------------------------------------------------------------

   public static Text styled(String text, boolean bold) {
      housekeeping();
      java.util.HashMap<String, Text> cache = bold ? STYLED_BOLD_CACHE : STYLED_CACHE;
      Text cached = cache.get(text);
      if (cached == null) {
         MutableText out = Text.literal(text);
         // sf_bold.ttf draws missing-glyph boxes in game, so bold is Medium with the vanilla bold style instead
         Style style = usesCustomFont() ? Style.EMPTY.withFont(MEDIUM).withBold(bold) : Style.EMPTY.withBold(bold);
         out.setStyle(style);
         cache.put(text, out);
         cached = out;
      }

      return cached;
   }

   public static void draw(DrawContext context, String text, float x, float y, int color, boolean bold, boolean shadow) {
      if ((color >>> 24) < 4) {
         return;
      }

      context.drawText(renderer(), styled(text, bold), Math.round(x), Math.round(y), color, shadow);
   }

   public static void draw(DrawContext context, String text, float x, float y, int color, boolean bold) {
      draw(context, text, x, y, color, bold, false);
   }

   public static void draw(DrawContext context, String text, float x, float y, int color) {
      draw(context, text, x, y, color, false, false);
   }

   public static void drawShadow(DrawContext context, String text, float x, float y, int color) {
      draw(context, text, x, y, color, false, true);
   }

   /** Text drawn at a scale (1.0 = normal size); the position is the top-left corner of the scaled text. */
   public static void drawScaled(DrawContext context, String text, float x, float y, float scale, int color, boolean bold) {
      if ((color >>> 24) < 4) {
         return;
      }

      context.getMatrices().push();
      context.getMatrices().translate(x, y, 0.0F);
      context.getMatrices().scale(scale, scale, 1.0F);
      context.drawText(renderer(), styled(text, bold), 0, 0, color, false);
      context.getMatrices().pop();
   }

   public static void drawCentered(DrawContext context, String text, float centerX, float y, int color, boolean bold) {
      draw(context, text, centerX - (float)width(text, bold) / 2.0F, y, color, bold);
   }

   public static int width(String text, boolean bold) {
      // styled() runs housekeeping and decides the font, so go through it before touching the width cache
      Text styled = styled(text, bold);
      java.util.HashMap<String, Integer> cache = bold ? WIDTH_BOLD_CACHE : WIDTH_CACHE;
      Integer cached = cache.get(text);
      if (cached == null) {
         cached = renderer().getWidth(styled);
         cache.put(text, cached);
      }

      return cached;
   }

   public static int width(String text) {
      return width(text, false);
   }
}
