package com.villagertradefinder.compat;

import com.villagertradefinder.TradeFinderClient;
import net.minecraft.world.phys.Vec3;

/**
 * Optional Baritone support, called by reflection through Baritone's public interfaces so the mod works without Baritone.
 * Uses Baritone's API: BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().
 */
public final class BaritoneCompat {

    private static Boolean available = null;

    private BaritoneCompat() {}

    public static boolean isAvailable() {
        if (available == null) {
            try {
                Class.forName("baritone.api.BaritoneAPI");
                available = true;
            } catch (Throwable e) {
                available = false;
            }
        }
        return available;
    }

    /** Starts pathing to the block at {@code goal}. Returns false if Baritone couldn't be used. */
    public static boolean goTo(Vec3 goal) {
        try {
            Object baritone = primaryBaritone();
            Object process = Class.forName("baritone.api.IBaritone").getMethod("getCustomGoalProcess").invoke(baritone);
            Class<?> goalClass = Class.forName("baritone.api.pathing.goals.GoalBlock");
            Object goalBlock = goalClass.getConstructor(int.class, int.class, int.class)
                    .newInstance((int) Math.floor(goal.x), (int) Math.floor(goal.y), (int) Math.floor(goal.z));
            Class<?> goalInterface = Class.forName("baritone.api.pathing.goals.Goal");
            Class.forName("baritone.api.process.ICustomGoalProcess").getMethod("setGoalAndPath", goalInterface).invoke(process, goalBlock);
            return true;
        } catch (Throwable e) {
            TradeFinderClient.LOG.warn("Couldn't use Baritone, walking instead", e);
            return false;
        }
    }

    public static void cancel() {
        try {
            Object baritone = primaryBaritone();
            Object pathing = Class.forName("baritone.api.IBaritone").getMethod("getPathingBehavior").invoke(baritone);
            Class.forName("baritone.api.behavior.IPathingBehavior").getMethod("cancelEverything").invoke(pathing);
        } catch (Throwable e) {
            TradeFinderClient.LOG.debug("Couldn't cancel Baritone", e);
        }
    }

    private static Object primaryBaritone() throws ReflectiveOperationException {
        Class<?> api = Class.forName("baritone.api.BaritoneAPI");
        Object provider = api.getMethod("getProvider").invoke(null);
        return Class.forName("baritone.api.IBaritoneProvider").getMethod("getPrimaryBaritone").invoke(provider);
    }
}
