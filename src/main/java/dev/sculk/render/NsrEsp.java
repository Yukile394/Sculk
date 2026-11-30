package dev.sculk.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/**
 * Nursultan world visuals ported to 1.21.1: the three target styles (Spirits, Target, Jello) plus the shared drawing helpers
 * used by JumpCircles, Trails, ChinaHat, Tracers and EntityESP. All positions are camera-relative, like YukileEsp.
 * Textures: assets/sculk/textures/esp/{glow,target,circle}.png (copied from nsrcyeni).
 */
public final class NsrEsp {
   public static final Identifier GLOW_TEX = Identifier.of("sculk", "textures/esp/glow.png");
   public static final Identifier TARGET_TEX = Identifier.of("sculk", "textures/esp/target.png");
   public static final Identifier CIRCLE_TEX = Identifier.of("sculk", "textures/esp/circle.png");

   private NsrEsp() {
   }

   // ───────────────────────────── target styles ─────────────────────────────

   /** nsr "Ghosts": three arms of fading glow sprites spiralling around the target. */
   public static void renderSpirits(MatrixStack stack, Entity target, float delta, YukileEsp.Params p) {
      Vec3d pos = relativePos(target, delta);
      float height = target.getHeight();
      double time = System.currentTimeMillis() * 0.0045 * (double)p.speed();
      float radius = 0.65F * p.scale();

      begin(p.walls());
      Matrix4f m = stack.peek().getPositionMatrix();
      BufferBuilder b = Tessellator.getInstance().begin(DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
      float[] basis = billboardBasis();
      for (int arm = 0; arm < 3; arm++) {
         double armOffset = arm * (Math.PI * 2.0 / 3.0);
         for (int step = 0; step < 14; step++) {
            double back = step * 0.08;
            double a = time - back + armOffset;
            double yOff = (Math.sin((time - back) * 1.4 + arm) * 0.45 + 0.5) * height;
            float alpha = Math.max(15.0F, 240.0F * (1.0F - step / 14.0F)) * p.alpha();
            float size = 0.34F * (1.0F - step / 18.0F) * p.scale();
            int color = withAlpha(p.palette().color(arm * 120 + step * 9), alpha);
            sprite(b, m, basis, (float)(pos.x + Math.cos(a) * radius), (float)(pos.y + yOff), (float)(pos.z + Math.sin(a) * radius), size * 0.5F, 0.0F, color);
         }
      }

      drawTextured(b, GLOW_TEX);
      end();
   }

   /** nsr "Rhombus": one spinning diamond sprite at the target's chest. */
   public static void renderTarget(MatrixStack stack, Entity target, float delta, YukileEsp.Params p) {
      Vec3d pos = relativePos(target, delta);
      double now = System.currentTimeMillis() * (double)p.speed();
      float angle = (float)Math.toRadians((now % 3600.0) / 10.0);
      int color = withAlpha(p.palette().color(0), 255.0F * p.alpha());

      begin(p.walls());
      Matrix4f m = stack.peek().getPositionMatrix();
      BufferBuilder b = Tessellator.getInstance().begin(DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
      sprite(b, m, billboardBasis(), (float)pos.x, (float)(pos.y + target.getHeight() * 0.55), (float)pos.z, 1.35F * p.scale() * 0.5F, angle, color);
      drawTextured(b, TARGET_TEX);
      end();
   }

   /** nsr "Jello": a translucent cylinder band that slides up and down the target and fades out at its tail. */
   public static void renderJello(MatrixStack stack, Entity target, float delta, YukileEsp.Params p) {
      Vec3d pos = relativePos(target, delta);
      double t = System.currentTimeMillis() * 0.004 * (double)p.speed();
      float height = target.getHeight();
      float y1 = (float)(pos.y + (Math.sin(t) * 0.5 + 0.5) * height);
      float y2 = (float)(pos.y + (Math.sin(t) * 0.5 + 0.5) * height + Math.cos(t) * 0.38);
      float radius = 0.65F * p.scale();
      int segments = 48;

      begin(p.walls());
      Matrix4f m = stack.peek().getPositionMatrix();
      BufferBuilder b = Tessellator.getInstance().begin(DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
      for (int i = 0; i <= segments; i++) {
         double ang = Math.PI * 2.0 * i / segments;
         float ox = (float)(pos.x + Math.cos(ang) * radius);
         float oz = (float)(pos.z + Math.sin(ang) * radius);
         int rgb = p.palette().color(i * 7);
         b.vertex(m, ox, y1, oz).color(withAlpha(rgb, 166.0F * p.alpha()));
         b.vertex(m, ox, y2, oz).color(withAlpha(rgb, 0.0F));
      }

      drawColored(b);
      end();
   }

   // ───────────────────────────── shared helpers ─────────────────────────────

   public static void begin(boolean throughWalls) {
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.disableCull();
      if (throughWalls) {
         RenderSystem.disableDepthTest();
      } else {
         RenderSystem.enableDepthTest();
      }
   }

   public static void end() {
      RenderSystem.enableCull();
      RenderSystem.enableDepthTest();
      RenderSystem.disableBlend();
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
   }

   public static void drawColored(BufferBuilder builder) {
      RenderSystem.setShader(GameRenderer::getPositionColorProgram);
      BufferRenderer.drawWithGlobalProgram(builder.end());
   }

   public static void drawTextured(BufferBuilder builder, Identifier texture) {
      RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
      RenderSystem.setShaderTexture(0, texture);
      BufferRenderer.drawWithGlobalProgram(builder.end());
   }

   /** ARGB from an RGB colour and an alpha in 0..255. */
   public static int withAlpha(int rgb, float alpha) {
      return MathHelper.clamp((int)alpha, 0, 255) << 24 | rgb & 0xFFFFFF;
   }

   /** Entity position (interpolated with the frame delta) relative to the camera. */
   public static Vec3d relativePos(Entity e, float delta) {
      Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
      return new Vec3d(
         MathHelper.lerp((double)delta, e.prevX, e.getX()) - camera.getPos().x,
         MathHelper.lerp((double)delta, e.prevY, e.getY()) - camera.getPos().y,
         MathHelper.lerp((double)delta, e.prevZ, e.getZ()) - camera.getPos().z
      );
   }

   /** {rightX, rightY, rightZ, upX, upY, upZ} of the camera plane, same basis YukileEsp uses for its glow nodes. */
   public static float[] billboardBasis() {
      Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
      float yaw = (float)Math.toRadians(-camera.getYaw());
      float pitch = (float)Math.toRadians(camera.getPitch());
      return new float[]{
         (float)Math.cos(yaw), 0.0F, (float)Math.sin(yaw),
         (float)(Math.sin(pitch) * -Math.sin(yaw)), (float)Math.cos(pitch), (float)(Math.sin(pitch) * Math.cos(yaw))
      };
   }

   /** One camera-facing textured quad (QUADS, POSITION_TEXTURE_COLOR), rotated by {@code angle} radians inside the camera plane. */
   public static void sprite(BufferBuilder b, Matrix4f m, float[] basis, float cx, float cy, float cz, float half, float angle, int argb) {
      float ca = (float)Math.cos(angle);
      float sa = (float)Math.sin(angle);
      float rx = (basis[0] * ca + basis[3] * sa) * half;
      float ry = (basis[1] * ca + basis[4] * sa) * half;
      float rz = (basis[2] * ca + basis[5] * sa) * half;
      float ux = (basis[3] * ca - basis[0] * sa) * half;
      float uy = (basis[4] * ca - basis[1] * sa) * half;
      float uz = (basis[5] * ca - basis[2] * sa) * half;
      b.vertex(m, cx - rx + ux, cy - ry + uy, cz - rz + uz).texture(0.0F, 0.0F).color(argb);
      b.vertex(m, cx + rx + ux, cy + ry + uy, cz + rz + uz).texture(1.0F, 0.0F).color(argb);
      b.vertex(m, cx + rx - ux, cy + ry - uy, cz + rz - uz).texture(1.0F, 1.0F).color(argb);
      b.vertex(m, cx - rx - ux, cy - ry - uy, cz - rz - uz).texture(0.0F, 1.0F).color(argb);
   }

   /**
    * A line drawn as a thin camera-facing quad (QUADS, POSITION_COLOR). GL line widths are not reliable on every driver, so
    * this keeps the width constant on screen: the half width grows with the distance of each end from the camera.
    * Both points are camera-relative.
    */
   public static void lineQuad(BufferBuilder b, Matrix4f m, Vec3d from, Vec3d to, int colorFrom, int colorTo, double widthPerBlock) {
      Vec3d dir = to.subtract(from);
      Vec3d offFrom = lineOffset(dir, from, widthPerBlock);
      Vec3d offTo = lineOffset(dir, to, widthPerBlock);
      b.vertex(m, (float)(from.x + offFrom.x), (float)(from.y + offFrom.y), (float)(from.z + offFrom.z)).color(colorFrom);
      b.vertex(m, (float)(from.x - offFrom.x), (float)(from.y - offFrom.y), (float)(from.z - offFrom.z)).color(colorFrom);
      b.vertex(m, (float)(to.x - offTo.x), (float)(to.y - offTo.y), (float)(to.z - offTo.z)).color(colorTo);
      b.vertex(m, (float)(to.x + offTo.x), (float)(to.y + offTo.y), (float)(to.z + offTo.z)).color(colorTo);
   }

   private static Vec3d lineOffset(Vec3d dir, Vec3d point, double widthPerBlock) {
      Vec3d n = dir.crossProduct(point);
      double len = n.length();
      if (len < 1.0E-6) {
         n = new Vec3d(0.0, 1.0, 0.0);
         len = 1.0;
      }

      double scale = widthPerBlock * Math.max(point.length(), 0.5) / len;
      return n.multiply(scale);
   }
}
