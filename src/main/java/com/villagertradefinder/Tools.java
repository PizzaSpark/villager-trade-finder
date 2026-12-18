package com.villagertradefinder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Picks the best tool for a block from the whole inventory, skipping any that are about to
 * break, and brings it to the hand. When a tool runs low it simply moves on to the next one.
 */
public final class Tools {

    /** Tools with this much durability left or less are kept safe, never used. */
    public static final int KEEP_DURABILITY = 5;

    public enum Result { READY, SWAPPING, NONE_SAFE }

    private Tools() {}

    /**
     * Gets the best tool for the block into the hand. READY once it is held (or nothing is
     * better than a bare hand); SWAPPING while moving it; NONE_SAFE if every fitting tool is
     * about to break and {@code saveTools} is on.
     */
    public static Result holdBestFor(BlockState state, boolean saveTools) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Inventory inventory = player.getInventory();
        int best = -1;
        float bestSpeed = 1.0f;
        boolean sawLowTool = false;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty()) continue;
            float speed = stack.getDestroySpeed(state);
            if (speed <= 1.0f) continue;
            if (saveTools && nearlyBroken(stack)) {
                sawLowTool = true;
                continue;
            }
            if (speed > bestSpeed) {
                bestSpeed = speed;
                best = slot;
            }
        }
        if (best < 0) {
            // Nothing fitting left. Holding a nearly broken tool? Put it away by picking an empty or harmless slot.
            if (sawLowTool) return Result.NONE_SAFE;
            return Result.READY;
        }
        if (best < 9) {
            if (inventory.getSelectedSlot() != best) {
                inventory.setSelectedSlot(best);
                return Result.SWAPPING;
            }
            return Result.READY;
        }
        // In the main inventory: swap it into the selected hotbar slot.
        if (player.containerMenu != player.inventoryMenu) return Result.SWAPPING;
        mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, best, inventory.getSelectedSlot(), ContainerInput.SWAP, player);
        return Result.SWAPPING;
    }

    public static boolean nearlyBroken(ItemStack stack) {
        return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= KEEP_DURABILITY;
    }
}
