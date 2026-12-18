package com.villagertradefinder.config;

import com.google.gson.Gson;
import com.google.gson.JsonElement;

import java.util.Locale;
import java.util.Objects;

/**
 * A server-plugin enchantment that exists only as text on the book, such as "Lifesteal III"
 * from EcoEnchants. Found by name in the book's title or lore. The mod learns one the first
 * time a librarian offers it, and you can also add one by name.
 * Gson reads and writes the fields directly.
 */
public final class CustomEnchant {

    private static final Gson GSON = new Gson();

    public String name;
    public boolean wanted;
    /** Lowest level that counts as a match. */
    public int minLevel;
    /** Highest level seen so far, the top of the level buttons. */
    public int topLevel;
    /** Most emeralds you'll pay. */
    public int priceCap;

    public CustomEnchant(String name, int topLevel) {
        this.name = name;
        this.topLevel = Math.max(1, topLevel);
        this.minLevel = this.topLevel;
        this.priceCap = 64;
    }

    /** The lookup key: names compare without case or outer spaces. */
    public static String keyOf(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    public String key() {
        return keyOf(name);
    }

    public CustomEnchant copy() {
        return GSON.fromJson(GSON.toJsonTree(this), CustomEnchant.class);
    }

    public boolean sameAs(CustomEnchant other) {
        return other != null && wanted == other.wanted && minLevel == other.minLevel
                && topLevel == other.topLevel && priceCap == other.priceCap && Objects.equals(name, other.name);
    }

    public JsonElement toJson() {
        return GSON.toJsonTree(this);
    }

    /** Reads one back, fixing values that are out of range. Null if there's no name. */
    public static CustomEnchant fromJson(JsonElement json) {
        CustomEnchant read = json == null || !json.isJsonObject() ? null : GSON.fromJson(json, CustomEnchant.class);
        if (read == null || read.name == null || read.name.isBlank()) return null;
        read.topLevel = Math.max(1, read.topLevel);
        read.minLevel = Math.clamp(read.minLevel, 1, read.topLevel);
        read.priceCap = read.priceCap <= 0 ? 64 : Math.clamp(read.priceCap, 1, 64);
        return read;
    }
}
