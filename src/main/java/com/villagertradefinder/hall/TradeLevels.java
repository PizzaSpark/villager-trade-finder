package com.villagertradefinder.hall;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.villagertradefinder.TradeFinderClient;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * For each job, the last villager level at which an item can appear in its trades (vanilla
 * data). Lets the leveler tell that a wanted trade can no longer show up, e.g. a master
 * fletcher without tripwire hooks. Unknown jobs or items return 5 (keep going to master).
 */
public final class TradeLevels {

    private static JsonObject levels;

    private TradeLevels() {}

    public static int lastLevelFor(String profession, String itemId) {
        load();
        for (String job : new String[] { profession, smithFor(profession) }) {
            if (job == null || !levels.has(job)) continue;
            JsonObject items = levels.getAsJsonObject(job);
            if (items.has(itemId)) return items.get(itemId).getAsInt();
        }
        return 5;
    }

    /** Armorers, toolsmiths and weaponsmiths share some trades, stored under "smith". */
    private static String smithFor(String profession) {
        return profession.endsWith("armorer") || profession.endsWith("toolsmith") || profession.endsWith("weaponsmith")
                ? "minecraft:smith" : null;
    }

    private static void load() {
        if (levels != null) return;
        levels = new JsonObject();
        try (InputStream in = TradeLevels.class.getResourceAsStream("/assets/villager-trade-finder/trade_levels.json")) {
            if (in != null) levels = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("levels");
        } catch (Exception e) {
            TradeFinderClient.LOG.error("Couldn't read trade_levels.json", e);
        }
    }
}
