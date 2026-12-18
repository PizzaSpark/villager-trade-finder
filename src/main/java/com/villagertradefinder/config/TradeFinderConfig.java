package com.villagertradefinder.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.villagertradefinder.TradeFinderClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.enchantment.Enchantment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the mod remembers between games: the Settings tab, which enchantments you want, the
 * server enchantments it has learned, and which profile each server loads. One JSON file,
 * config/villager-trade-finder.json, mapped straight onto {@link Stored} by Gson.
 */
public final class TradeFinderConfig {

    private static final TradeFinderConfig SHARED = new TradeFinderConfig();
    private static final int FORMAT = 3;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("villager-trade-finder.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static TradeFinderConfig get() {
        return SHARED;
    }

    public Settings settings = new Settings();

    /** This world's enchantments, sorted by name. Empty until a world is loaded. */
    public Map<Enchantment, EnchantChoice> enchantments = new LinkedHashMap<>();

    /** Text-only server enchantments, by {@link CustomEnchant#keyOf lookup key}. */
    public final Map<String, CustomEnchant> customEnchants = new LinkedHashMap<>();

    /** Server address to the profile that loads when you join it. */
    public final Map<String, String> serverProfiles = new LinkedHashMap<>();

    /** Choices for enchantments this world doesn't have, written back unchanged so they survive. */
    private final Map<String, Wish> elsewhere = new TreeMap<>();

    private TradeFinderConfig() {}

    /** The file's layout. */
    private static final class Stored {
        int format = FORMAT;
        Settings settings;
        Map<String, Wish> enchantments;
        Map<String, JsonElement> serverEnchantments;
        Map<String, String> serverProfiles;
    }

    /** One enchantment's choice as written to the file. */
    private record Wish(boolean wanted, int minLevel, int priceCap) {}

    // ---------------------------------------------------------------- the world's enchantments

    public static Registry<Enchantment> registry() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    }

    public static String idOf(Enchantment enchantment) {
        Registry<Enchantment> all = registry();
        return all == null ? null : all.getResourceKey(enchantment).map(k -> k.identifier().toString()).orElse(null);
    }

    public static Enchantment byId(String id) {
        Registry<Enchantment> all = registry();
        Identifier parsed = Identifier.tryParse(id);
        return all == null || parsed == null ? null : all.getValue(ResourceKey.create(Registries.ENCHANTMENT, parsed));
    }

    // ---------------------------------------------------------------- writing

    public void save() {
        Stored out = new Stored();
        out.settings = settings;
        out.enchantments = new TreeMap<>(elsewhere);
        enchantments.forEach((enchantment, choice) -> {
            String id = idOf(enchantment);
            if (id != null) out.enchantments.put(id, new Wish(choice.wanted, choice.minLevel, choice.priceCap));
        });
        out.serverEnchantments = new TreeMap<>();
        customEnchants.forEach((key, custom) -> out.serverEnchantments.put(key, custom.toJson()));
        out.serverProfiles = new TreeMap<>(serverProfiles);
        try {
            Files.writeString(FILE, GSON.toJson(out));
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't write {}", FILE, e);
        }
    }

    // ---------------------------------------------------------------- reading

    /** Reads the file and, inside a world, lists that world's enchantments with your choices. */
    public void load() {
        Stored in = read();
        settings = in.settings == null ? new Settings() : Settings.fromJson(GSON.toJsonTree(in.settings));

        customEnchants.clear();
        if (in.serverEnchantments != null) {
            in.serverEnchantments.values().forEach(json -> {
                CustomEnchant custom = CustomEnchant.fromJson(json);
                if (custom != null) customEnchants.put(custom.key(), custom);
            });
        }
        serverProfiles.clear();
        if (in.serverProfiles != null) serverProfiles.putAll(in.serverProfiles);

        listWorldEnchantments(in.enchantments == null ? new TreeMap<>() : new TreeMap<>(in.enchantments));
        save();
    }

    /** Lists the enchantments again (after "Show non-tradeable enchantments" changes), keeping choices. */
    public void reloadEnchantmentList() {
        save();
        load();
    }

    private static Stored read() {
        if (!Files.exists(FILE)) return new Stored();
        try {
            Stored in = GSON.fromJson(Files.readString(FILE), Stored.class);
            return in == null || in.format != FORMAT ? new Stored() : in;
        } catch (IOException | JsonParseException e) {
            TradeFinderClient.LOG.error("Couldn't read {}, starting from defaults", FILE, e);
            return new Stored();
        }
    }

    private void listWorldEnchantments(Map<String, Wish> saved) {
        enchantments = new LinkedHashMap<>();
        elsewhere.clear();
        Registry<Enchantment> all = registry();
        if (all != null) {
            all.stream()
                    .filter(e -> settings.showAllEnchantments || all.wrapAsHolder(e).is(EnchantmentTags.TRADEABLE))
                    .sorted(Comparator.comparing(e -> e.description().getString()))
                    .forEach(e -> {
                        String id = idOf(e);
                        if (id != null) enchantments.put(e, EnchantChoice.from(e, saved.remove(id)));
                    });
        }
        elsewhere.putAll(saved);
    }

    /**
     * Remembers a server enchantment seen on a book. True when it's new, or was seen at a
     * higher level than before.
     */
    public boolean learnCustom(String name, int level) {
        CustomEnchant known = customEnchants.get(CustomEnchant.keyOf(name));
        if (known == null) {
            customEnchants.put(CustomEnchant.keyOf(name), new CustomEnchant(name, level));
            return true;
        }
        if (level <= known.topLevel) return false;
        known.topLevel = level;
        return true;
    }

    // ---------------------------------------------------------------- one enchantment

    /** Whether you want this enchantment, from which level and up to what price. */
    public static final class EnchantChoice {
        public final Enchantment enchantment;
        public boolean wanted;
        public int minLevel;
        public int priceCap = 64;

        public EnchantChoice(Enchantment enchantment) {
            this.enchantment = enchantment;
            this.minLevel = enchantment.getMaxLevel();
        }

        private static EnchantChoice from(Enchantment enchantment, Wish saved) {
            EnchantChoice choice = new EnchantChoice(enchantment);
            if (saved != null) {
                choice.wanted = saved.wanted();
                choice.minLevel = Math.clamp(saved.minLevel(), 1, enchantment.getMaxLevel());
                choice.priceCap = Math.clamp(saved.priceCap(), 1, 64);
            }
            return choice;
        }
    }
}
