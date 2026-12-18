package com.villagertradefinder.screens;

import com.villagertradefinder.config.CustomEnchant;
import com.villagertradefinder.config.Profiles;
import com.villagertradefinder.config.TradeFinderConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * An unsaved copy of one enchantment's choice. The screen edits these and only writes them
 * back to the config on Save (or Start search). Either a real enchantment from the game's
 * registry, or a plugin enchantment that only exists as text on the book.
 */
public class EnchantDraft {

    /** Null for a plugin enchantment. */
    public final Enchantment enchantment;
    /** Lowercase name of a plugin enchantment; null for a real one. */
    public final String customKey;
    private final String name;
    private final int maxLevel;

    public boolean wanted;
    public int minLevel;
    public int priceCap;

    public EnchantDraft(TradeFinderConfig.EnchantChoice option) {
        this.enchantment = option.enchantment;
        this.customKey = null;
        this.name = option.enchantment.description().getString();
        this.maxLevel = option.enchantment.getMaxLevel();
        this.wanted = option.wanted;
        this.minLevel = option.minLevel;
        this.priceCap = option.priceCap;
    }

    public EnchantDraft(CustomEnchant custom) {
        this.enchantment = null;
        this.customKey = custom.key();
        this.name = custom.name;
        this.maxLevel = Math.max(1, custom.topLevel);
        this.wanted = custom.wanted;
        this.minLevel = custom.minLevel;
        this.priceCap = custom.priceCap;
    }

    public boolean isCustom() {
        return enchantment == null;
    }

    public String name() {
        return name;
    }

    public Component displayName() {
        return enchantment != null ? enchantment.description() : Component.literal(name);
    }

    public int maxLevel() {
        return maxLevel;
    }

    /** Does this differ from what's saved in the config? */
    public boolean differsFromConfig(TradeFinderConfig config) {
        if (isCustom()) {
            CustomEnchant saved = config.customEnchants.get(customKey);
            return saved == null || wanted != saved.wanted || minLevel != saved.minLevel || priceCap != saved.priceCap;
        }
        TradeFinderConfig.EnchantChoice option = config.enchantments.get(enchantment);
        return option != null && (wanted != option.wanted || minLevel != option.minLevel || priceCap != option.priceCap);
    }

    public void applyToConfig(TradeFinderConfig config) {
        if (isCustom()) {
            CustomEnchant saved = config.customEnchants.computeIfAbsent(customKey, k -> new CustomEnchant(name, maxLevel));
            saved.wanted = wanted;
            saved.minLevel = minLevel;
            saved.priceCap = priceCap;
            saved.topLevel = Math.max(saved.topLevel, maxLevel);
            return;
        }
        TradeFinderConfig.EnchantChoice option = config.enchantments.get(enchantment);
        if (option == null) return;
        option.wanted = wanted;
        option.minLevel = minLevel;
        option.priceCap = priceCap;
    }

    /** Sets this from a profile's choice (or clears it when the profile doesn't have it). */
    public void applyChoice(Profiles.Choice choice) {
        wanted = choice != null && choice.wanted();
        minLevel = choice == null ? maxLevel : Math.clamp(choice.minLevel(), 1, maxLevel);
        priceCap = choice == null ? 64 : choice.priceCap();
    }

    public void reset() {
        wanted = false;
        minLevel = maxLevel;
        priceCap = 64;
    }

    public void setLevel(int newLevel) {
        minLevel = Math.clamp(newLevel, 1, maxLevel);
    }

    public void setMaxPrice(int newPrice) {
        priceCap = Math.clamp(newPrice, 5, 64);
    }
}
