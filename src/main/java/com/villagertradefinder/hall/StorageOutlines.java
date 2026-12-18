package com.villagertradefinder.hall;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;

/** Emerald outline and a "Storage" tag (with its item list, if any) around marked chests within 24 blocks. */
public final class StorageOutlines {

    /** Villager Trade Finder's color; each of our mods has its own. */
    public static final int EMERALD = 0xFF3DD68C;
    private static final int RANGE = 24;

    private StorageOutlines() {}

    /** Every client tick. */
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || VillagerMemory.placeKey() == null || Storage.all().isEmpty()) return;
        try (var ignored = mc.collectPerTickGizmos()) {
            for (Storage.Chest chest : Storage.all()) {
                BlockPos pos = chest.pos();
                if (pos.distToCenterSqr(mc.player.position()) > (double) RANGE * RANGE) continue;
                BlockState state = mc.level.getBlockState(pos);
                AABB box = new AABB(pos);
                if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                    box = box.minmax(new AABB(ChestBlock.getConnectedBlockPos(pos, state)));
                }
                Gizmos.cuboid(box.inflate(0.002), GizmoStyle.stroke(EMERALD, 2.5f));
                String tag = Component.translatable("villager-trade-finder.label.storage").getString()
                        + (chest.only.isEmpty() ? "" : ": " + chest.onlyText())
                        + (chest.full ? " " + Component.translatable("villager-trade-finder.label.storage-full").getString() : "");
                Gizmos.billboardText(tag, new net.minecraft.world.phys.Vec3((box.minX + box.maxX) / 2, box.maxY + 0.3, (box.minZ + box.maxZ) / 2),
                        TextGizmo.Style.forColorAndCentered(EMERALD));
            }
        }
    }
}
