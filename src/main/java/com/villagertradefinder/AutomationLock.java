package com.villagertradefinder;

import com.villagertradefinder.util.Chat;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ObjectShare;
import net.minecraft.ChatFormatting;

/**
 * One automation at a time across PizzaSpark's mods: whichever mod acts on its own (clicks,
 * walking, Baritone, eating, sleeping) holds "pizzaspark:automation" in Fabric Loader's
 * ObjectShare, set to its mod id. Needs no dependency between the mods.
 */
public final class AutomationLock {

    public static final String KEY = "pizzaspark:automation";

    private AutomationLock() {}

    private static ObjectShare share() {
        return FabricLoader.getInstance().getObjectShare();
    }

    /** Takes the lock. If another mod holds it, says so in chat and returns false. */
    public static boolean claim() {
        Object before = share().putIfAbsent(KEY, TradeFinderClient.MOD_ID);
        if (before == null || TradeFinderClient.MOD_ID.equals(before)) return true;
        Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.other-automation", nameOf(String.valueOf(before)));
        return false;
    }

    /** True while we hold it. */
    public static boolean held() {
        return TradeFinderClient.MOD_ID.equals(share().get(KEY));
    }

    /** Lets go of the lock, only if it's ours. */
    public static void release() {
        if (held()) share().remove(KEY);
    }

    private static String nameOf(String id) {
        return FabricLoader.getInstance().getModContainer(id).map(m -> m.getMetadata().getName()).orElse(id);
    }
}
