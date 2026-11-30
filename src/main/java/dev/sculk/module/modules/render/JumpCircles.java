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
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** JumpCircles, ported from Nursultan: an expanding, rotating ring texture under the feet each time you jump. */
public final class JumpCircles extends Module implements WorldRenderable {
   private static final long LIFETIME_MS = 1400L;

   private record Circle(Vec3d pos, long start) {
   }

   private final List<Circle> circles = new ArrayList<>();
   private boolean wasOnGround = true;

   public JumpCircles() {
      super("JumpCircles", "Draws a ring on the ground every time you jump (Nursultan port)", Category.RENDER);
   }

   @Override
   public void onDisable() {
      this.circles.clear();
      this.wasOnGround = true;
   }

   @Override
   public void onTick() {
      ClientPlayerEntity player = this.getMC().player;
      if (player == null) {
         this.circles.clear();
         return;
      }

      boolean onGround = player.isOnGround();
      if (this.wasOnGround && !onGround && player.getVelocity().y > 0.05) {
         this.circles.add(new Circle(player.getPos(), System.currentTimeMillis()));
      }

      this.wasOnGround = onGround;
      long now = System.currentTimeMillis();
      this.circles.removeIf(c -> now - c.start() > LIFETIME_MS);
   }

   @Override
   public void renderWorld(MatrixStack stack, float delta) {
      if (this.circles.isEmpty()) {
         return;
      }

      Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
      Vec3d cam = camera.getPos();
      long now = System.currentTimeMillis();

      NsrEsp.begin(false);
      for (Circle c : this.circles) {
         float prog = (float)(now - c.start()) / (float)LIFETIME_MS;
         if (prog < 0.0F || prog > 1.0F) {
            continue;
         }

         float alpha = (float)Math.sin((1.0F - prog) * Math.PI * 0.5) * 255.0F;
         float rad = 0.25F + prog * 1.45F;
         int color = NsrEsp.withAlpha(Theme.accent(prog), alpha);

         stack.push();
         stack.translate(c.pos().x - cam.x, c.pos().y - cam.y + 0.03, c.pos().z - cam.z);
         stack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(prog * 180.0F));
         Matrix4f m = stack.peek().getPositionMatrix();
         BufferBuilder b = Tessellator.getInstance().begin(DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
         b.vertex(m, -rad, 0.0F, rad).texture(0.0F, 1.0F).color(color);
         b.vertex(m, rad, 0.0F, rad).texture(1.0F, 1.0F).color(color);
         b.vertex(m, rad, 0.0F, -rad).texture(1.0F, 0.0F).color(color);
         b.vertex(m, -rad, 0.0F, -rad).texture(0.0F, 0.0F).color(color);
         NsrEsp.drawTextured(b, NsrEsp.CIRCLE_TEX);
         stack.pop();
      }

      NsrEsp.end();
   }
}
