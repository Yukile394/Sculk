package dev.sculk.module.modules.combat;

import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.WorldRenderable;
import dev.sculk.module.setting.BooleanSetting;
import dev.sculk.module.setting.ColorSetting;
import dev.sculk.module.setting.ModeSetting;
import dev.sculk.module.setting.NumberSetting;
import dev.sculk.render.NsrEsp;
import dev.sculk.util.Friends;
import dev.sculk.util.MouseQuantizer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat.DrawMode;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;

/**
 * ElytraTarget, ported from ZeltrixWare. Picks a gliding player, predicts where it will be and (with Predict on)
 * blends the player's velocity towards that point while gliding. Draws the predicted point as a box.
 */
public final class ElytraTarget extends Module implements WorldRenderable {
   public enum Steer { Velocity, Look }
   public enum Sort { LowestDistance, HighestDistance, LowestHealth, HighestHealth, LowestDurability, HighestDurability, FOV }

   private final BooleanSetting drawBox = new BooleanSetting("Draw Box", true);
   private final ColorSetting boxColor = new ColorSetting("Box Color", 0x0000FF).visibleWhen(() -> this.drawBox.get());
   private final NumberSetting overshoot = new NumberSetting("Overshoot", 2.5, 0.0, 6.0, 0.1);
   private final NumberSetting distance = new NumberSetting("Distance", 100.0, 10.0, 400.0, 1.0);
   private final ModeSetting<Sort> sort = new ModeSetting<>("Sort", Sort.LowestDistance).describe("Which gliding player is picked");
   private final BooleanSetting predict = new BooleanSetting("Predict", true);
   private final NumberSetting predictTicks = new NumberSetting("Predict Ticks", 10.0, 1.0, 50.0, 1.0);
   private final NumberSetting predictLength = new NumberSetting("Predict Length", 2.0, 1.0, 20.0, 1.0);
   private final NumberSetting driveBoost = new NumberSetting("Drive Boost", 1.5, 0.1, 5.0, 0.1);
   private final ModeSetting<Steer> steer = new ModeSetting<>("Steering", Steer.Velocity)
      .describe("Velocity = rewrite the velocity vector (original). Look = turn the real camera toward the target and let elytra physics do the rest");
   private final NumberSetting maxTurn = new NumberSetting("Max Turn", 25.0, 2.0, 90.0, 1.0)
      .describe("Steering Look only: largest yaw/pitch change per tick in degrees. Uncalibrated");

   public static PlayerEntity target = null;
   public static Vec3d predictedPos = null;

   private World lastWorld;
   private int predictTimer = 0;
   private final MouseQuantizer quantizer = new MouseQuantizer();
   private double currentOverrun = 0.0;

   public ElytraTarget() {
      super("ElytraTarget", "Chases and predicts gliding players (ZeltrixWare port)", Category.COMBAT);
      this.addSettings(this.drawBox, this.boxColor, this.overshoot, this.distance, this.sort, this.predict, this.predictTicks,
         this.predictLength, this.driveBoost, this.steer, this.maxTurn);
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   private void reset() {
      target = null;
      predictedPos = null;
      this.predictTimer = 0;
      this.currentOverrun = 0.0;
      this.quantizer.reset();
   }

   /** Yaw and pitch (degrees, Minecraft convention) that point from one position to another. Pure, no game state. */
   public static float[] anglesTo(Vec3d from, Vec3d to) {
      Vec3d d = to.subtract(from);
      double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
      float yaw = (float)Math.toDegrees(Math.atan2(-d.x, d.z));
      float pitch = (float)-Math.toDegrees(Math.atan2(d.y, horizontal));
      return new float[]{yaw, pitch};
   }

   /** Moves a angle toward a wanted angle by at most maxStep degrees. Pure. */
   public static float stepToward(float current, float wanted, float maxStep) {
      float delta = MathHelper.wrapDegrees(wanted - current);
      return current + MathHelper.clamp(delta, -maxStep, maxStep);
   }

   private static Vec3d prevPos(Entity e) {
      return new Vec3d(e.prevX, e.prevY, e.prevZ);
   }

   private static Vec3d facing(Entity e) {
      double yaw = Math.toRadians((double)e.getYaw());
      return new Vec3d(-Math.sin(yaw), 0.0, Math.cos(yaw)).normalize();
   }

   private static boolean flying(PlayerEntity p) {
      return p.isFallFlying() || p.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA) && !p.isOnGround();
   }

   @Override
   public void onTick() {
      MinecraftClient mc = this.getMC();
      ClientPlayerEntity player = mc.player;
      if (player == null || mc.world == null) {
         target = null;
         predictedPos = null;
         return;
      }

      if (mc.world != this.lastWorld) {
         target = null;
         this.lastWorld = mc.world;
      }

      target = this.findTarget(mc, player);
      if (target == null) {
         predictedPos = null;
         this.predictTimer = 0;
         return;
      }

      if (!this.predict.get()) {
         predictedPos = this.getFrontPosition(target, this.overshoot.getValue());
         return;
      }

      this.predictTimer++;
      if (this.predictTimer >= this.predictLength.getInt() || predictedPos == null) {
         this.predictTimer = 0;
         this.currentOverrun = this.overshoot.getFloat() * this.driveBoost.getFloat();
         Vec3d targetPos = target.getPos();
         Vec3d velocity = targetPos.subtract(prevPos(target));
         double totalDist = (double)this.predictTicks.getInt() + this.currentOverrun;
         Vec3d movePred = targetPos.add(velocity.multiply(totalDist));
         predictedPos = movePred.subtract(facing(target).multiply(this.currentOverrun)).add(0.0, 0.2, 0.0);
      }

      if (flying(player)) {
         Vec3d dir = predictedPos.subtract(player.getPos());
         Vec3d currentVel = player.getVelocity();
         double speed = currentVel.length();
         if (speed < 0.1) {
            speed = 1.0;
         }

         if (this.steer.getValue() == Steer.Look) {
            // no velocity write: heading only changes through the look direction, which elytra physics and the server both see
            if (dir.lengthSquared() > 0.5) {
               float[] wanted = anglesTo(player.getEyePos(), predictedPos);
               float limit = this.maxTurn.getFloat();
               float yaw = this.quantizer.yaw(player.getYaw(), stepToward(player.getYaw(), wanted[0], limit));
               float pitch = this.quantizer.pitch(player.getPitch(), stepToward(player.getPitch(), wanted[1], limit));
               player.setYaw(yaw);
               player.setPitch(pitch);
            }
         } else if (dir.lengthSquared() > 0.5) {
            Vec3d dirNorm = dir.normalize();
            double blend = Math.min(1.0, dir.length() / 3.0);
            player.setVelocity(currentVel.multiply(1.0 - blend).add(dirNorm.multiply(speed * blend)));
         }
      }
   }

   private static float durability(PlayerEntity p) {
      ItemStack chest = p.getEquippedStack(EquipmentSlot.CHEST);
      return (float)(chest.getMaxDamage() - chest.getDamage());
   }

   private PlayerEntity findTarget(MinecraftClient mc, ClientPlayerEntity self) {
      PlayerEntity best = null;
      float bestVal = -1.0F;
      for (Entity e : mc.world.getEntities()) {
         if (!(e instanceof PlayerEntity p) || p == self || !p.isAlive() || p.isSpectator() || p.getHealth() <= 0.0F || Friends.isAlly(p) || !flying(p)) {
            continue;
         }

         float d = self.distanceTo(p);
         if (d > this.distance.getFloat()) {
            continue;
         }

         float val = switch (this.sort.getValue()) {
            case LowestDistance -> 1000.0F - d;
            case HighestDistance -> d;
            case LowestHealth -> 1000.0F - p.getHealth();
            case HighestHealth -> p.getHealth();
            case LowestDurability -> 1000.0F - durability(p);
            case HighestDurability -> durability(p);
            case FOV -> {
               double dx = p.getX() - self.getX();
               double dz = p.getZ() - self.getZ();
               yield 180.0F - Math.abs(MathHelper.wrapDegrees((float)Math.toDegrees(Math.atan2(dz, dx)) - 90.0F - self.getYaw()));
            }
         };
         if (best == null || val > bestVal) {
            best = p;
            bestVal = val;
         }
      }

      return best;
   }

   private Vec3d getFrontPosition(Entity e, double overshootVal) {
      Vec3d face = facing(e);
      Vec3d to = new Vec3d(e.getX(), e.getY(), e.getZ());
      Vec3d velocity = to.subtract(prevPos(e));
      if (velocity.lengthSquared() > 0.001) {
         Vec3d blended = velocity.normalize().add(face.negate()).normalize();
         return to.add(blended.multiply(overshootVal)).add(0.0, 0.2, 0.0);
      }

      return e.getPos().subtract(face.multiply(overshootVal)).add(0.0, 0.2, 0.0);
   }

   @Override
   public void renderWorld(MatrixStack stack, float delta) {
      if (target == null || !this.drawBox.get() || predictedPos == null) {
         return;
      }

      Vec3d p = predictedPos;
      int fillRgb;
      int lineRgb;
      if (this.predict.get()) {
         fillRgb = 0xFFFFFF;
         lineRgb = 0xFFFFFF;
      } else {
         fillRgb = this.boxColor.getColor();
         lineRgb = fillRgb;
      }

      Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
      double s = 0.3;
      float x0 = (float)(p.x - s - camera.getPos().x);
      float y0 = (float)(p.y - s - camera.getPos().y);
      float z0 = (float)(p.z - s - camera.getPos().z);
      float x1 = (float)(p.x + s - camera.getPos().x);
      float y1 = (float)(p.y + s - camera.getPos().y);
      float z1 = (float)(p.z + s - camera.getPos().z);
      Matrix4f m = stack.peek().getPositionMatrix();
      int fill = NsrEsp.withAlpha(fillRgb, 120.0F);
      int line = NsrEsp.withAlpha(lineRgb, 255.0F);

      BufferBuilder b = Tessellator.getInstance().begin(DrawMode.QUADS, VertexFormats.POSITION_COLOR);
      quad(b, m, fill, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
      quad(b, m, fill, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
      quad(b, m, fill, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
      quad(b, m, fill, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
      quad(b, m, fill, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
      quad(b, m, fill, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
      double w = 0.004;
      Vec3d[] c = {
         new Vec3d(x0, y0, z0), new Vec3d(x1, y0, z0), new Vec3d(x1, y0, z1), new Vec3d(x0, y0, z1),
         new Vec3d(x0, y1, z0), new Vec3d(x1, y1, z0), new Vec3d(x1, y1, z1), new Vec3d(x0, y1, z1)
      };
      int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
      for (int[] e : edges) {
         NsrEsp.lineQuad(b, m, c[e[0]], c[e[1]], line, line, w);
      }

      NsrEsp.begin(true);
      NsrEsp.drawColored(b);
      NsrEsp.end();
   }

   private static void quad(BufferBuilder b, Matrix4f m, int color, float ax, float ay, float az, float bx, float by, float bz,
                            float cx, float cy, float cz, float dx, float dy, float dz) {
      b.vertex(m, ax, ay, az).color(color);
      b.vertex(m, bx, by, bz).color(color);
      b.vertex(m, cx, cy, cz).color(color);
      b.vertex(m, dx, dy, dz).color(color);
   }
}
