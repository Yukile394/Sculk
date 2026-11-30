package dev.sculk.module.modules.render;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.WorldRenderable;
import dev.sculk.render.NsrEsp;
import dev.sculk.render.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** ChinaHat, ported from Nursultan: a translucent cone with a glowing rim on your head, third person only. */
public final class ChinaHat extends Module implements WorldRenderable {
   public ChinaHat() {
      super("ChinaHat", "A glowing cone hat on your head in third person (Nursultan port)", Category.RENDER);
   }

   @Override
   public void renderWorld(MatrixStack stack, float delta) {
      MinecraftClient client = MinecraftClient.getInstance();
      ClientPlayerEntity player = client.player;
      if (player == null || client.options.getPerspective().isFirstPerson()) {
         return;
      }

      Vec3d rel = NsrEsp.relativePos(player, delta);
      double y = rel.y + player.getHeight() + (player.isSneaking() ? -0.12 : 0.04);
      float radius = 0.62F;
      float height = 0.30F;
      int segments = 64;
      double time = System.currentTimeMillis() * 0.004;

      stack.push();
      stack.translate(rel.x, y, rel.z);
      Matrix4f m = stack.peek().getPositionMatrix();
      NsrEsp.begin(false);

      BufferBuilder cone = Tessellator.getInstance().begin(DrawMode.TRIANGLE_FAN, VertexFormats.POSITION_COLOR);
      cone.vertex(m, 0.0F, height, 0.0F).color(NsrEsp.withAlpha(Theme.accent(0.0F), 199.0F));
      for (int i = 0; i <= segments; i++) {
         double ang = Math.PI * 2.0 * i / segments;
         float wave = (float)(Math.sin(time + ang * 2.0) * 0.5 + 0.5);
         int rgb = Theme.accent((float)((i / (float)segments * 0.5F + wave * 0.5F) % 1.0F));
         cone.vertex(m, (float)Math.cos(ang) * radius, 0.0F, (float)Math.sin(ang) * radius).color(NsrEsp.withAlpha(rgb, 122.0F));
      }

      NsrEsp.drawColored(cone);

      BufferBuilder rim = Tessellator.getInstance().begin(DrawMode.TRIANGLE_STRIP, VertexFormats.POSITION_COLOR);
      float inner = radius - 0.035F;
      for (int i = 0; i <= segments; i++) {
         double ang = Math.PI * 2.0 * i / segments;
         float cos = (float)Math.cos(ang);
         float sin = (float)Math.sin(ang);
         int c = NsrEsp.withAlpha(Theme.accent(i / (float)segments), 242.0F);
         rim.vertex(m, cos * radius, 0.0F, sin * radius).color(c);
         rim.vertex(m, cos * inner, 0.0F, sin * inner).color(c);
      }

      NsrEsp.drawColored(rim);
      NsrEsp.end();
      stack.pop();
   }
}
