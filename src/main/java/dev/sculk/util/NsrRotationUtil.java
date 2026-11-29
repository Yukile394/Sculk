package dev.sculk.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Rotation helpers ported from Nursultan (nursultan.fabric.util.RotationUtil) to 1.21.1.
 * The only API change: the mouse sensitivity is an option object in 1.21.1 (getMouseSensitivity().getValue()).
 */
public final class NsrRotationUtil {
   private NsrRotationUtil() {
   }

   /** Yaw/pitch (degrees) from the player's eye position to the given point. */
   public static float[] getRotations(Vec3d target) {
      MinecraftClient mc = MinecraftClient.getInstance();
      if (mc.player == null) {
         return new float[]{0.0F, 0.0F};
      }

      Vec3d eyes = mc.player.getCameraPosVec(1.0F);
      double dx = target.x - eyes.x;
      double dy = target.y - eyes.y;
      double dz = target.z - eyes.z;
      double distXZ = Math.sqrt(dx * dx + dz * dz);
      float yaw = (float)Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
      float pitch = (float)-Math.toDegrees(Math.atan2(dy, distXZ));
      return new float[]{MathHelper.wrapDegrees(yaw), MathHelper.clamp(pitch, -90.0F, 90.0F)};
   }

   public static float getGCD() {
      MinecraftClient mc = MinecraftClient.getInstance();
      if (mc.options == null) {
         return 0.0F;
      }

      double sens = mc.options.getMouseSensitivity().getValue() * 0.6 + 0.2;
      return (float)(sens * sens * sens * 8.0 * 0.15);
   }

   public static float fixGCD(float current, float target) {
      float gcd = getGCD();
      if (!(gcd > 0.0F)) {
         return target;
      }

      float delta = MathHelper.wrapDegrees(target - current);
      return current + Math.round(delta / gcd) * gcd;
   }

   public static float[] applyGCD(float prevYaw, float prevPitch, float targetYaw, float targetPitch) {
      return new float[]{
         fixGCD(prevYaw, targetYaw),
         MathHelper.clamp(fixGCD(prevPitch, targetPitch), -90.0F, 90.0F)
      };
   }
}
