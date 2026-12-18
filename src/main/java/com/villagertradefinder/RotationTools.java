package com.villagertradefinder;

import com.villagertradefinder.config.TradeFinderConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * Turns the player's head toward a point. Smooth mode turns a little every frame, fast at
 * first and slowing down near the target, with a tiny random offset so it doesn't look robotic.
 * Always takes the short way round (the old version could spin the long way past 180 degrees).
 */
public final class RotationTools {

    private static final Random RANDOM = new Random();
    private static final float ON_TARGET = 1.5f;

    private static Vec3 target = null;
    private static float jitterYaw = 0;
    private static float jitterPitch = 0;
    private static long lastStepNanos = 0;

    private RotationTools() {}

    /**
     * Aims at {@code point}. Returns true once the player is looking at it.
     * With legit mode off this doesn't move the head at all (the server doesn't need it).
     */
    public static boolean aim(Vec3 point) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        var settings = TradeFinderConfig.get().settings;
        if (!settings.faceWhatYouClick) return true;
        if (!settings.smoothRotation) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, point);
            target = null;
            return true;
        }
        if (target == null || target.distanceToSqr(point) > 0.01) {
            target = point;
            jitterYaw = (RANDOM.nextFloat() - 0.5f) * 1.2f;
            jitterPitch = (RANDOM.nextFloat() - 0.5f) * 1.2f;
        }
        // If frames aren't arriving (e.g. the HUD is hidden), turn from the tick instead.
        if (System.nanoTime() - lastStepNanos > 100_000_000L) step(0.05f);
        float[] wanted = anglesTo(player, point);
        return Math.abs(Mth.wrapDegrees(wanted[0] + jitterYaw - player.getYRot())) < ON_TARGET
                && Math.abs(wanted[1] + jitterPitch - player.getXRot()) < ON_TARGET;
    }

    public static void clear() {
        target = null;
    }

    /** Called every frame. */
    public static void render() {
        long now = System.nanoTime();
        float seconds = lastStepNanos == 0 ? 0 : (now - lastStepNanos) / 1_000_000_000f;
        step(Math.min(seconds, 0.1f));
    }

    private static void step(float seconds) {
        lastStepNanos = System.nanoTime();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || target == null || seconds <= 0) return;

        float[] wanted = anglesTo(player, target);
        float dYaw = Mth.wrapDegrees(wanted[0] + jitterYaw - player.getYRot());
        float dPitch = (wanted[1] + jitterPitch) - player.getXRot();
        float distance = (float) Math.sqrt(dYaw * dYaw + dPitch * dPitch);
        if (distance < 0.05f) return;

        float maxSpeed = Math.max(30, TradeFinderConfig.get().settings.rotationSpeed);
        // Ease out: speed drops as we get close, but never below a small minimum.
        float speed = Math.min(maxSpeed, Math.max(20, distance * 8));
        float stepSize = Math.min(distance, speed * seconds);
        float scale = stepSize / distance;

        player.setYRot(player.getYRot() + dYaw * scale);
        player.setXRot(Math.clamp(player.getXRot() + dPitch * scale, -90f, 90f));
    }

    private static float[] anglesTo(LocalPlayer player, Vec3 point) {
        Vec3 eyes = EntityAnchorArgument.Anchor.EYES.apply(player);
        double dx = point.x - eyes.x;
        double dy = point.y - eyes.y;
        double dz = point.z - eyes.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0f;
        float pitch = (float) -(Mth.atan2(dy, horizontal) * Mth.RAD_TO_DEG);
        return new float[] { yaw, pitch };
    }
}
