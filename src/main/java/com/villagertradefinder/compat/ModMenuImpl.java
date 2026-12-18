package com.villagertradefinder.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.villagertradefinder.screens.TradeFinderScreen;

/** Mod Menu's "Configure" button opens our own screen. */
public final class ModMenuImpl implements ModMenuApi {
    @Override
    public ConfigScreenFactory<TradeFinderScreen> getModConfigScreenFactory() {
        return TradeFinderScreen::new;
    }
}
