package com.villagertradefinder.config;

import com.google.gson.Gson;
import com.google.gson.JsonElement;

/**
 * Every option on the Settings tab. Plain fields with defaults, saved to JSON by Gson,
 * so adding an option is just adding a field (old config files keep working).
 */
public class Settings {

    private static final Gson GSON = new Gson();

    // Searching
    /** Ticks to wait between actions (break, place, talk). Higher is slower but looks more human. */
    public int actionDelayTicks = 2;
    /** Stop after this many rerolls. 0 means no limit. */
    public int maxAttempts = 0;
    /** When a match is found, buy it once so the villager keeps that trade. */
    public boolean autoLockTrade = false;
    /** Also list enchantments the server doesn't mark as tradeable (some servers sell them anyway). */
    public boolean showAllEnchantments = false;

    // Lectern pickup
    /** Walk to dropped lecterns that land out of reach, then walk back. */
    public boolean collectLecterns = true;
    /** Use Baritone to reach dropped lecterns (only when Baritone is installed). */
    public boolean useBaritone = false;
    /** Don't walk further than this many blocks for a dropped lectern. */
    public int maxCollectDistance = 6;

    // Head rotation
    /** Look at the lectern or villager before using it. */
    public boolean faceWhatYouClick = true;
    /** Turn the head smoothly instead of snapping. */
    public boolean smoothRotation = false;
    /** Smooth turning speed in degrees per second. */
    public int rotationSpeed = 360;

    // Safety
    /** Stop before the axe in your hand breaks. */
    public boolean saveTheAxe = true;
    /** Stop if you take damage. */
    public boolean stopOnDamage = true;
    /** Stop when your hunger bar drops to 3 drumsticks. */
    public boolean stopWhenHungry = true;
    /** Pause while another player is nearby. */
    public boolean pauseWhenPlayerNearby = false;
    /** How close (blocks) another player has to be to pause. */
    public int playerNearbyRadius = 16;

    // Notifications
    /** Play a sound when the trade is found. */
    public boolean soundOnFound = true;
    /** Show a pop-up when the trade is found. */
    public boolean toastOnFound = true;
    /** Show the status panel while searching. */
    public boolean showHud = true;

    // Villagers
    /** Labels over villagers you can see: job, level and the trade you searched for. */
    public boolean showVillagerLabels = true;
    /** How far away labels show, in blocks. */
    public int labelRange = 24;

    // Leveling up (automation)
    /** Put what you buy from villagers into the storage chests. */
    public boolean storeBought = true;
    /** Eat from your inventory when hungry, instead of stopping. */
    public boolean eatWhenHungry = true;
    /** Sleep in a bed nearby at night so the night passes. */
    public boolean sleepAtNight = true;
    /** What to do about hostile mobs or damage: PAUSE, RETREAT, WARN or STOP. */
    public String dangerResponse = "PAUSE";
    /** How close a hostile mob counts as danger, in blocks. */
    public int dangerRadius = 10;

    // General
    /** Save changes without asking when you close the screen. */
    public boolean autoSaveOnClose = false;

    public Settings copy() {
        return GSON.fromJson(GSON.toJsonTree(this), Settings.class);
    }

    public JsonElement toJson() {
        return GSON.toJsonTree(this);
    }

    public static Settings fromJson(JsonElement json) {
        Settings settings = json == null || !json.isJsonObject() ? new Settings() : GSON.fromJson(json, Settings.class);
        return settings == null ? new Settings() : settings;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Settings s && GSON.toJsonTree(this).equals(GSON.toJsonTree(s));
    }

    @Override
    public int hashCode() {
        return GSON.toJsonTree(this).hashCode();
    }
}
