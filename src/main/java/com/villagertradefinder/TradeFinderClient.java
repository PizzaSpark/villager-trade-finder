package com.villagertradefinder;

import com.mojang.blaze3d.platform.InputConstants;
import com.villagertradefinder.config.Profiles;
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

    /** Set by "/tf config": a command can't open a screen while chat is still closing. */
    private static boolean screenRequested;

    @Override
    public void onInitializeClient() {
        pickKey = bind("pick", InputConstants.KEY_I);
        startStopKey = bind("start-stop", InputConstants.KEY_O);
        screenKey = bind("open", InputConstants.KEY_C);
        pauseKey = bind("pause", InputConstants.KEY_J);

        TradeFinderCommands.register();
        ClientTickEvents.END_CLIENT_TICK.register(TradeFinderClient::afterTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "status"), StatusHud::render);

        ClientPlayConnectionEvents.JOIN.register((listener, sender, mc) -> {
            TradeFinderConfig.get().load();
            Profiles.applyServerProfile();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> TradeFinder.forget());

        // Clicks while picking by hand ("/tf select manual") choose instead of using.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> TradeFinder.clickedEntity(level, hand, entity));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> TradeFinder.clickedBlock(level, hand, hit));
    }

    private static KeyMapping bind(String name, int defaultKey) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key." + MOD_ID + "." + name, defaultKey, CONTROLS));
    }

    private static void afterTick(Minecraft mc) {
        TradeFinder.onTick();
        if (screenRequested) {
            screenRequested = false;
            mc.gui.setScreen(new TradeFinderScreen(mc.gui.screen()));
        }
        if (mc.player == null) return;

        while (pickKey.consumeClick()) TradeFinder.pickNearest();
        while (startStopKey.consumeClick()) TradeFinder.startOrStop();
        while (pauseKey.consumeClick()) TradeFinder.togglePause();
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
