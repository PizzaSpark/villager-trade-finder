package com.villagertradefinder.hall;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * Which blocks are job sites, and whose. Asks the game itself (the same table villagers use
 * to find work), so modded jobs and workstations work too.
 */
public final class Workstations {

    private Workstations() {}

    /** True for any block some villager can take as its job (lectern, composter, fletching table...). */
    public static boolean isWorkstation(BlockState state) {
        Optional<Holder<PoiType>> poi = PoiTypes.forState(state);
        return poi.isPresent() && VillagerProfession.ALL_ACQUIRABLE_JOBS.test(poi.get());
    }

    /** True if this block is the job site for the villager's job. */
    public static boolean isJobSiteOf(Villager villager, BlockState state) {
        Optional<Holder<PoiType>> poi = PoiTypes.forState(state);
        return poi.isPresent() && villager.getVillagerData().profession().value().heldJobSite().test(poi.get());
    }

    /** True if the villager has a real job (not jobless, not a nitwit). */
    public static boolean hasJob(Villager villager) {
        Holder<VillagerProfession> job = villager.getVillagerData().profession();
        return !job.is(VillagerProfession.NONE) && !job.is(VillagerProfession.NITWIT);
    }
}
