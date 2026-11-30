package dev.sculk.module.modules.render;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.WorldRenderable;
import dev.sculk.module.setting.BooleanSetting;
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
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** EntityESP, ported from Nursultan: a bounding box around entities (friends are green), visible through walls. */
public final class EntityEsp extends Module implements WorldRenderable {
   private final BooleanSetting playersOnly = new BooleanSetting("PlayersOnly", true).describe("Only draw boxes around players");

   public EntityEsp() {
      super("EntityESP", "Draws a box around entities through walls (Nursultan port)", Category.RENDER);
      this.addSettings(this.playersOnly);
   }

   @Override
   public void renderWorld(MatrixStack stack, float delta) {
      MinecraftClient client = MinecraftClient.getInstance();
      if (client.world == null || client.player == null) {
         return;
      }

      Camera camera = client.gameRenderer.getCamera();
      Vec3d cam = camera.getPos();
      Matrix4f m = stack.peek().getPositionMatrix();
      BufferBuilder b = Tessellator.getInstance().begin(DrawMode.QUADS, VertexFormats.POSITION_COLOR);
      boolean any = false;
      for (Entity e : client.world.getEntities()) {
         if (e == client.player || !e.isAlive()) {
            continue;
         }

         if (this.playersOnly.get() && !(e instanceof PlayerEntity)) {
            continue;
         }

         int rgb = e instanceof PlayerEntity && Friends.isAlly(e) ? 0x34D399 : Theme.accent(0.0F);
         int color = NsrEsp.withAlpha(rgb, 230.0F);
         double dx = MathHelper.lerp((double)delta, e.prevX, e.getX()) - e.getX();
         double dy = MathHelper.lerp((double)delta, e.prevY, e.getY()) - e.getY();
         double dz = MathHelper.lerp((double)delta, e.prevZ, e.getZ()) - e.getZ();
         Box box = e.getBoundingBox().offset(dx - cam.x, dy - cam.y, dz - cam.z);
         this.edges(b, m, box, color);
         any = true;
      }

      if (!any) {
         return;
      }

      NsrEsp.begin(true);
      NsrEsp.drawColored(b);
      NsrEsp.end();
   }

   private void edges(BufferBuilder b, Matrix4f m, Box box, int color) {
      Vec3d[] c = new Vec3d[]{
         new Vec3d(box.minX, box.minY, box.minZ), new Vec3d(box.maxX, box.minY, box.minZ),
         new Vec3d(box.maxX, box.minY, box.maxZ), new Vec3d(box.minX, box.minY, box.maxZ),
         new Vec3d(box.minX, box.maxY, box.minZ), new Vec3d(box.maxX, box.maxY, box.minZ),
         new Vec3d(box.maxX, box.maxY, box.maxZ), new Vec3d(box.minX, box.maxY, box.maxZ)
      };
      int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
      for (int[] edge : edges) {
         NsrEsp.lineQuad(b, m, c[edge[0]], c[edge[1]], color, color, 0.0012);
      }
   }
}
