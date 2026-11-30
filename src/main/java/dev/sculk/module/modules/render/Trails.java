package dev.sculk.module.modules.render;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.WorldRenderable;
import dev.sculk.render.NsrEsp;
import dev.sculk.render.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Trails, ported from Nursultan: a translucent vertical ribbon with a glowing bottom edge behind you. */
public final class Trails extends Module implements WorldRenderable {
   private static final long LIFETIME_MS = 650L;

   private record TrailPoint(Vec3d pos, float height, long time) {
   }

   private final List<TrailPoint> points = new ArrayList<>();

   public Trails() {
      super("Trails", "A glowing ribbon behind you while you move (Nursultan port)", Category.RENDER);
   }

   @Override
   public void onDisable() {
      this.points.clear();
   }

   @Override
   public void onTick() {
      ClientPlayerEntity player = this.getMC().player;
      if (player == null) {
         this.points.clear();
         return;
      }

      Vec3d cur = player.getPos();
      if (this.points.isEmpty() || this.points.get(this.points.size() - 1).pos().squaredDistanceTo(cur) > 0.002) {
         this.points.add(new TrailPoint(cur, player.getHeight(), System.currentTimeMillis()));
      }

      long now = System.currentTimeMillis();
      this.points.removeIf(p -> now - p.time() > LIFETIME_MS);
   }

   @Override
   public void renderWorld(MatrixStack stack, float delta) {
      if (this.points.size() < 2) {
         return;
      }

      Vec3d cam = MinecraftClient.getInstance().gameRenderer.getCamera().getPos();
      long now = System.currentTimeMillis();
      Matrix4f m = stack.peek().getPositionMatrix();
      int top = Theme.accent(0.0F);
      int bottom = Theme.accent(0.5F);

      NsrEsp.begin(false);
      BufferBuilder ribbon = Tessellator.getInstance().begin(DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
      for (TrailPoint p : this.points) {
         float life = 1.0F - Math.min(1.0F, (float)(now - p.time()) / (float)LIFETIME_MS);
         float x = (float)(p.pos().x - cam.x);
         float y = (float)(p.pos().y - cam.y);
         float z = (float)(p.pos().z - cam.z);
         ribbon.vertex(m, x, y + p.height(), z).color(NsrEsp.withAlpha(top, life * 64.0F));
         ribbon.vertex(m, x, y + 0.02F, z).color(NsrEsp.withAlpha(bottom, life * 133.0F));
      }

      NsrEsp.drawColored(ribbon);

      BufferBuilder edge = Tessellator.getInstance().begin(DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
      for (TrailPoint p : this.points) {
         float life = 1.0F - Math.min(1.0F, (float)(now - p.time()) / (float)LIFETIME_MS);
         float x = (float)(p.pos().x - cam.x);
         float y = (float)(p.pos().y - cam.y);
         float z = (float)(p.pos().z - cam.z);
         int c = NsrEsp.withAlpha(bottom, life * 242.0F);
         edge.vertex(m, x, y + 0.01F, z).color(c);
         edge.vertex(m, x, y + 0.06F, z).color(c);
      }

      NsrEsp.drawColored(edge);
      NsrEsp.end();
   }
}
