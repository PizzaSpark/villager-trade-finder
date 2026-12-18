package com.villagertradefinder.hall;

import com.villagertradefinder.Movement;
import com.villagertradefinder.RotationTools;
import com.villagertradefinder.config.Settings;
import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.util.Chat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Looking after the player during long automation: eat when hungry, sleep through the night
 * in a nearby bed, and react to hostile mobs or damage (pause, walk away, just warn, or stop).
 */
public final class Upkeep {

    public enum Need { NONE, EAT, SLEEP, DANGER, STOP }

    /** What to do about danger. Stored by name in the settings. */
    public enum Danger { PAUSE, RETREAT, WARN, STOP }

    private static final int EAT_BELOW = 14;
    private static final int BED_SEARCH = 24;
    private static final long WARN_EVERY_MILLIS = 30_000;

    private static Need doing = Need.NONE;
    private static float lastHealth = -1;
    private static long hurtUntil, lastWarned, noBedUntil, noFoodWarned;
    private static int ticks, eatTicks;
    private static BlockPos bed;
    private static Vec3 safeSpot;
    private static Component status = Component.empty();

    private Upkeep() {}

    private static Settings settings() {
        return TradeFinderConfig.get().settings;
    }

    public static void reset() {
        doing = Need.NONE;
        lastHealth = -1;
        hurtUntil = 0;
        bed = null;
        Minecraft mc = Minecraft.getInstance();
        safeSpot = mc.player == null ? null : mc.player.position();
    }

    /** Lets go of any keys held for eating. */
    public static void release() {
        Minecraft.getInstance().options.keyUse.setDown(false);
        doing = Need.NONE;
    }

    public static Component status() {
        return status;
    }

    /** What needs doing right now (NONE: carry on with the job). */
    public static Need check(LocalPlayer me) {
        Settings s = settings();
        long now = System.currentTimeMillis();

        // Danger: a hostile mob in sight nearby, or just got hurt.
        float health = me.getHealth();
        if (lastHealth >= 0 && health < lastHealth - 0.01f) hurtUntil = now + 5000;
        lastHealth = health;
        LivingEntity mob = nearestThreat(me, s.dangerRadius);
        boolean danger = mob != null || hurtUntil > now;
        if (danger) {
            Danger response = danger();
            if (response == Danger.STOP) {
                Chat.say(ChatFormatting.RED, "villager-trade-finder.upkeep.stopped-danger",
                        mob == null ? Component.translatable("villager-trade-finder.upkeep.damage") : mob.getName());
                return Need.STOP;
            }
            if (response == Danger.WARN) {
                if (now - lastWarned > WARN_EVERY_MILLIS) {
                    lastWarned = now;
                    Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.upkeep.warn",
                            mob == null ? Component.translatable("villager-trade-finder.upkeep.damage") : mob.getName());
                }
            } else {
                if (doing != Need.DANGER) {
                    Chat.say(ChatFormatting.YELLOW, response == Danger.RETREAT ? "villager-trade-finder.upkeep.retreat" : "villager-trade-finder.upkeep.pause",
                            mob == null ? Component.translatable("villager-trade-finder.upkeep.damage") : mob.getName());
                }
                begin(Need.DANGER);
                return Need.DANGER;
            }
        } else if (doing == Need.DANGER) {
            if (ticks < 100) return Need.DANGER; // stay put a few seconds after it's gone
            Chat.say(ChatFormatting.GREEN, "villager-trade-finder.upkeep.safe");
            doing = Need.NONE;
        }

        // Keep eating once started, until full enough.
        if (doing == Need.EAT) return Need.EAT;
        if (s.eatWhenHungry && !me.getAbilities().instabuild && me.getFoodData().getFoodLevel() < EAT_BELOW) {
            if (foodSlot(me) >= 0) {
                begin(Need.EAT);
                return Need.EAT;
            }
            if (me.getFoodData().getFoodLevel() <= 6 && now - noFoodWarned > 60_000) {
                noFoodWarned = now;
                Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.upkeep.no-food");
            }
        }

        // Night: sleep in a nearby bed, so the night passes.
        if (doing == Need.SLEEP) return Need.SLEEP;
        if (s.sleepAtNight && me.level().isDarkOutside() && now > noBedUntil && me.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            BlockPos found = findBed(me);
            if (found != null) {
                bed = found;
                begin(Need.SLEEP);
                return Need.SLEEP;
            }
            noBedUntil = now + 60_000;
        }
        return Need.NONE;
    }

    private static void begin(Need need) {
        if (doing != need) ticks = 0;
        doing = need;
    }

    private static Danger danger() {
        try {
            return Danger.valueOf(settings().dangerResponse);
        } catch (IllegalArgumentException e) {
            return Danger.PAUSE;
        }
    }

    /** Runs the current need for one tick. */
    public static void tick(LocalPlayer me) {
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        switch (doing) {
            case DANGER -> {
                status = Component.translatable("villager-trade-finder.upkeep.status.danger");
                if (danger() == Danger.RETREAT && safeSpot != null) {
                    LivingEntity mob = nearestThreat(me, settings().dangerRadius + 4);
                    Vec3 away = mob == null ? safeSpot : me.position().add(me.position().subtract(mob.position()).normalize().scale(6));
                    if (mob == null ? Movement.walkTo(safeSpot, 1.0) : Movement.walkTo(away, 1.0)) Movement.stop();
                } else {
                    Movement.stop();
                }
            }
            case EAT -> {
                status = Component.translatable("villager-trade-finder.upkeep.status.eating");
                Movement.stop();
                int slot = foodSlot(me);
                boolean full = me.getFoodData().getFoodLevel() >= 20 || (me.getFoodData().getFoodLevel() >= EAT_BELOW && eatTicks == 0 && !me.isUsingItem());
                if (slot < 0 || full || ticks > 20 * 30) {
                    mc.options.keyUse.setDown(false);
                    eatTicks = 0;
                    doing = Need.NONE;
                    return;
                }
                Inventory inv = me.getInventory();
                if (slot >= 9) {
                    mc.gameMode.handleContainerInput(me.inventoryMenu.containerId, slot, inv.getSelectedSlot(), ContainerInput.SWAP, me);
                    return;
                }
                if (inv.getSelectedSlot() != slot) {
                    inv.setSelectedSlot(slot);
                    return;
                }
                // Hold "use" until one bite finishes, then check again.
                mc.options.keyUse.setDown(true);
                if (++eatTicks > 40) {
                    mc.options.keyUse.setDown(false);
                    eatTicks = 0;
                }
            }
            case SLEEP -> {
                status = Component.translatable("villager-trade-finder.upkeep.status.sleeping");
                if (me.isSleeping()) {
                    if (!me.level().isDarkOutside()) doing = Need.NONE;
                    return;
                }
                var bedState = bed == null ? null : me.level().getBlockState(bed);
                boolean usable = bedState != null && bedState.getBlock() instanceof BedBlock && !bedState.getValue(BedBlock.OCCUPIED);
                if (!usable && bedState != null && bedState.getBlock() instanceof BedBlock) {
                    // Someone (often a villager) took it: try another bed.
                    BlockPos other = findBed(me);
                    if (other != null) {
                        bed = other;
                        return;
                    }
                }
                if (!me.level().isDarkOutside() || !usable || ticks > 20 * 40) {
                    if (ticks > 20 * 40) {
                        Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.upkeep.cant-sleep");
                        noBedUntil = System.currentTimeMillis() + 120_000;
                    }
                    doing = Need.NONE;
                    return;
                }
                Vec3 middle = Vec3.atCenterOf(bed);
                if (me.position().distanceTo(middle) > 2.5 && !Movement.walkTo(middle, 1.2)) return;
                Movement.stop();
                if (!RotationTools.aim(middle)) return;
                if (ticks % 30 == 0) {
                    mc.gameMode.useItemOn(me, InteractionHand.MAIN_HAND, new BlockHitResult(middle, Direction.UP, bed, false));
                    me.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
                }
            }
            default -> { }
        }
    }

    private static LivingEntity nearestThreat(LocalPlayer me, int radius) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity e : me.level().getEntitiesOfClass(LivingEntity.class, new AABB(me.blockPosition()).inflate(radius),
                e -> e instanceof Enemy && e.isAlive() && me.hasLineOfSight(e))) {
            double d = e.distanceToSqr(me);
            if (d < bestDistance) {
                bestDistance = d;
                best = e;
            }
        }
        return best;
    }

    /** A food item's inventory slot (hotbar first), or -1. Skips food with side effects. */
    private static int foodSlot(LocalPlayer me) {
        Inventory inv = me.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            var food = stack.get(DataComponents.FOOD);
            if (food == null || food.nutrition() <= 0) continue;
            String id = stack.getItem().toString();
            if (id.contains("rotten_flesh") || id.contains("spider_eye") || id.contains("pufferfish") || id.contains("chorus")) continue;
            return i;
        }
        return -1;
    }

    private static BlockPos findBed(LocalPlayer me) {
        BlockPos at = me.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-BED_SEARCH, -4, -BED_SEARCH), at.offset(BED_SEARCH, 4, BED_SEARCH))) {
            var state = me.level().getBlockState(p);
            if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.OCCUPIED)) continue;
            double d = p.distSqr(at);
            if (d < bestDistance) {
                bestDistance = d;
                best = p.immutable();
            }
        }
        return best;
    }
}
