package com.villagertradefinder;

import com.mojang.blaze3d.platform.InputConstants;
import com.villagertradefinder.config.Profiles;
import com.villagertradefinder.hall.Leveler;
import com.villagertradefinder.hall.Storage;
import com.villagertradefinder.hall.VillagerLabels;
import com.villagertradefinder.hall.VillagerMemory;
import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.screens.TradeFinderScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entry point: key bindings, commands, world events and the status panel. */
public final class TradeFinderClient implements ClientModInitializer {

    public static final String MOD_ID = "villager-trade-finder";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static final KeyMapping.Category CONTROLS =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(MOD_ID, "controls"));

    private static KeyMapping pickKey;
    private static KeyMapping startStopKey;
    private static KeyMapping screenKey;
    private static KeyMapping pauseKey;
    private static KeyMapping storageKey;

    /** Set by "/tf config": a command can't open a screen while chat is still closing. */
    private static boolean screenRequested;

    @Override
    public void onInitializeClient() {
        pickKey = bind("pick", InputConstants.KEY_I);
        startStopKey = bind("start-stop", InputConstants.KEY_U);
        screenKey = bind("open", InputConstants.KEY_C);
        pauseKey = bind("pause", InputConstants.KEY_J);
        storageKey = bind("storage", InputConstants.KEY_K);

        TradeFinderCommands.register();
        ClientTickEvents.END_CLIENT_TICK.register(TradeFinderClient::afterTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "villager_labels"), VillagerLabels::render);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "status"), StatusHud::render);

        ClientPlayConnectionEvents.JOIN.register((listener, sender, mc) -> {
            TradeFinderConfig.get().load();
            Profiles.applyServerProfile();
            VillagerMemory.load();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> {
            TradeFinder.forget();
            Leveler.stop(null);
            AutomationLock.release();
            VillagerMemory.leave();
        });

        // Clicks while picking by hand ("/tf select manual") choose instead of using.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && entity instanceof Villager villager) VillagerMemory.talkingTo(villager);
            return TradeFinder.clickedEntity(level, hand, entity);
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> TradeFinder.clickedBlock(level, hand, hit));
    }

    private static KeyMapping bind(String name, int defaultKey) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key." + MOD_ID + "." + name, defaultKey, CONTROLS));
    }

    private static void afterTick(Minecraft mc) {
        TradeFinder.onTick();
        Leveler.tick();
        VillagerMemory.tick();
        com.villagertradefinder.hall.StorageOutlines.tick(mc);
        if (screenRequested) {
            screenRequested = false;
            mc.gui.setScreen(new TradeFinderScreen(mc.gui.screen()));
        }
        if (mc.player == null) return;

        while (pickKey.consumeClick()) TradeFinder.pickNearest();
        while (startStopKey.consumeClick()) {
            if (Leveler.isRunning()) Leveler.stop("villager-trade-finder.level.stopped");
            else TradeFinder.startOrStop();
        }
        while (pauseKey.consumeClick()) {
            if (Leveler.isRunning()) Leveler.togglePause();
            else TradeFinder.togglePause();
        }
        while (storageKey.consumeClick()) Storage.toggleLookedAt();
        while (screenKey.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new TradeFinderScreen(null));
        }
    }

    /** Opens the screen on the next tick. */
    public static void requestScreen() {
        screenRequested = true;
    }

    public static Component startStopKeyName() {
        return startStopKey.getTranslatedKeyMessage();
    }

    public static Component pauseKeyName() {
        return pauseKey.getTranslatedKeyMessage();
    }
}
