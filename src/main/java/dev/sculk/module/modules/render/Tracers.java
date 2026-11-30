package dev.sculk.module.modules.render;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.WorldRenderable;
import dev.sculk.render.NsrEsp;
import dev.sculk.render.Theme;
import dev.sculk.util.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Tracers, ported from Nursultan: a line from the crosshair to every other player (friends are green). */
public final class Tracers extends Module implements WorldRenderable {
   public Tracers() {
      super("Tracers", "Draws a line from your crosshair to every other player (Nursultan port)", Category.RENDER);
   }

   @Override
   public void renderWorld(MatrixStack stack, float delta) {
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null || client.player == null) {
         return;
      }

      Camera camera = client.gameRenderer.getCamera();
      Vec3d start = Vec3d.fromPolar(camera.getPitch(), camera.getYaw()).multiply(0.5);
      Matrix4f m = stack.peek().getPositionMatrix();
      BufferBuilder b = Tessellator.getInstance().begin(DrawMode.QUADS, VertexFormats.POSITION_COLOR);
      boolean any = false;
      for (Entity e : client.world.getEntities()) {
         if (!(e instanceof PlayerEntity) || e == client.player || !e.isAlive()) {
            continue;
         }

         int rgb = Friends.isAlly(e) ? 0x34D399 : Theme.accent(0.0F);
         int color = NsrEsp.withAlpha(rgb, 230.0F);
         Vec3d end = NsrEsp.relativePos(e, delta).add(0.0, e.getHeight() * 0.5, 0.0);
         NsrEsp.lineQuad(b, m, start, end, color, color, 0.0016);
         any = true;
      }

      if (!any) {
         return;
      }

      NsrEsp.begin(true);
      NsrEsp.drawColored(b);
      NsrEsp.end();
   }
}
