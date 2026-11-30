package dev.sculk.module;

import net.minecraft.client.util.math.MatrixStack;

/** A module that draws into the world every frame (called from WorldRenderEvents.LAST while it is enabled). */
public interface WorldRenderable {
   void renderWorld(MatrixStack stack, float delta);
}
