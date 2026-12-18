package com.villagertradefinder;

import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.compat.BaritoneCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Short walks, used to fetch a dropped lectern and come back. Walks by holding the movement
 * keys (sneaking, so it can't walk off an edge), or hands the job to Baritone when that's
 * installed and turned on.
 */
public final class Movement {

    private static boolean walking = false;
    private static boolean usingBaritone = false;
    /** Where Baritone was sent, and for how many ticks it has been idle without getting there. */
    private static Vec3 baritoneGoal = null;
    private static int baritoneIdle = 0;
    /** Baritone gave up on this goal: walk to it ourselves instead. */
    private static Vec3 baritoneFailed = null;
    /** Most the head turns per tick while walking, in degrees. */
    private static final float MAX_TURN = 15f;

    private Movement() {}

    /** Walks toward {@code goal}. Returns true once within {@code reach} blocks (horizontally). */
    public static boolean walkTo(Vec3 goal, double reach) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return false;

        double dx = goal.x - player.getX();
        double dz = goal.z - player.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance <= reach && Math.abs(goal.y - player.getY()) < 1.5) {
            stop();
            return true;
        }

        if (TradeFinderConfig.get().settings.useBaritone && BaritoneCompat.isAvailable() && !goal.equals(baritoneFailed)) {
            if (!usingBaritone || !goal.equals(baritoneGoal)) {
                usingBaritone = BaritoneCompat.goTo(goal, Math.max(1, (int) Math.floor(reach)));
                baritoneGoal = goal;
                baritoneIdle = 0;
            } else if (!BaritoneCompat.isBusy() && ++baritoneIdle > 40) {
                // Baritone stopped short (no path): walk the rest ourselves.
                TradeFinderClient.LOG.info("Baritone stopped before reaching {}, walking instead", goal);
                BaritoneCompat.cancel();
                usingBaritone = false;
                baritoneFailed = goal;
            }
            if (usingBaritone) return false;
        }

        walking = true;
        // Turn toward the goal a little each tick, so walking looks smooth.
        float wanted = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0f;
        float turn = Math.clamp(Mth.wrapDegrees(wanted - player.getYRot()), -MAX_TURN, MAX_TURN);
        player.setYRot(player.getYRot() + turn);
        player.setXRot(player.getXRot() + Math.clamp(15 - player.getXRot(), -6f, 6f));
        boolean facing = Math.abs(turn) < 45;
        mc.options.keyUp.setDown(facing);
        mc.options.keyShift.setDown(true);
        mc.options.keyJump.setDown(player.horizontalCollision && player.onGround());
        return false;
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (walking) {
            mc.options.keyUp.setDown(false);
            mc.options.keyShift.setDown(false);
            mc.options.keyJump.setDown(false);
            walking = false;
        }
        if (usingBaritone) {
            BaritoneCompat.cancel();
            usingBaritone = false;
        }
        baritoneGoal = null;
        baritoneFailed = null;
    }
}
