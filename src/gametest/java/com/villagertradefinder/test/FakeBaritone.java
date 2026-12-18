package com.villagertradefinder.test;

import baritone.api.IBaritone;
import baritone.api.behavior.IPathingBehavior;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.process.ICustomGoalProcess;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Stand-in Baritone: records each goal and "paths" there by moving the player next to it. */
public final class FakeBaritone implements IBaritone, ICustomGoalProcess, IPathingBehavior {
    public static final FakeBaritone INSTANCE = new FakeBaritone();
    public static final List<GoalNear> goals = new ArrayList<>();
    public static int cancels = 0;
    private boolean active;

    @Override public ICustomGoalProcess getCustomGoalProcess() { return this; }
    @Override public IPathingBehavior getPathingBehavior() { return this; }
    @Override public boolean isActive() { return active; }

    @Override
    public boolean cancelEverything() {
        cancels++;
        active = false;
        return true;
    }

    @Override
    public void setGoalAndPath(Goal goal) {
        GoalNear near = (GoalNear) goal;
        goals.add(near);
        active = true;
        Minecraft mc = Minecraft.getInstance();
        // Arrive on the side facing the player, one block from the goal, at the player's height.
        double gx = near.pos.getX() + 0.5, gz = near.pos.getZ() + 0.5;
        double dx = mc.player.getX() - gx, dz = mc.player.getZ() - gz;
        double len = Math.max(0.001, Math.hypot(dx, dz));
        double x = gx + dx / len * 1.2, z = gz + dz / len * 1.2, y = mc.player.getY();
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f", x, y, z));
            mc.execute(() -> active = false);
        });
    }
}
