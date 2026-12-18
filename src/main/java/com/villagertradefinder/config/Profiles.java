package com.villagertradefinder.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.villagertradefinder.TradeFinderClient;
import com.villagertradefinder.util.Chat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Saved sets of wanted enchantments ("profiles"), one JSON file each in
 * config/villager-trade-finder/profiles/. The same JSON is what Copy / Paste puts on the
 * clipboard, so profiles can be shared as text.
 */
public final class Profiles {

    public record Choice(boolean wanted, int minLevel, int priceCap) {}

    /** Enchantment id -> choice, and plugin enchantments by lowercase name. */
    public record Profile(Map<String, Choice> enchantments, Map<String, CustomEnchant> custom) {
        public int enabledCount() {
            int count = 0;
            for (Choice c : enchantments.values()) if (c.wanted()) count++;
            for (CustomEnchant c : custom.values()) if (c.wanted) count++;
            return count;
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FORMAT = "villager-trade-finder-profile";

    private Profiles() {}

    public static Path folder() {
        return FabricLoader.getInstance().getConfigDir().resolve("villager-trade-finder").resolve("profiles");
    }

    // ---------------------------------------------------------------- JSON

    public static String toJson(Profile profile) {
        JsonObject json = new JsonObject();
        json.addProperty("format", FORMAT);
        json.addProperty("version", 1);
        JsonObject enchantments = new JsonObject();
        profile.enchantments().forEach((id, choice) -> {
            if (!choice.wanted()) return; // only what's wanted, keeps shared text short
            JsonObject entry = new JsonObject();
            entry.addProperty("level", choice.minLevel());
            entry.addProperty("maxPrice", choice.priceCap());
            enchantments.add(id, entry);
        });
        json.add("enchantments", enchantments);
        JsonObject custom = new JsonObject();
        profile.custom().forEach((key, c) -> custom.add(key, c.toJson()));
        json.add("customEnchantments", custom);
        return GSON.toJson(json);
    }

    /** Reads profile JSON (from a file or the clipboard). Returns null if it isn't one. */
    public static Profile fromJson(String text) {
        try {
            JsonElement parsed = JsonParser.parseString(text.trim());
            if (!parsed.isJsonObject()) return null;
            JsonObject json = parsed.getAsJsonObject();
            if (!json.has("enchantments") || !json.get("enchantments").isJsonObject()) return null;
            Map<String, Choice> enchantments = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("enchantments").entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject entry = e.getValue().getAsJsonObject();
                boolean wanted = !entry.has("enabled") || entry.get("enabled").getAsBoolean();
                int minLevel = entry.has("level") ? entry.get("level").getAsInt() : 1;
                int price = entry.has("maxPrice") ? entry.get("maxPrice").getAsInt() : 64;
                enchantments.put(e.getKey(), new Choice(wanted, Math.max(1, minLevel), Math.clamp(price, 1, 64)));
            }
            Map<String, CustomEnchant> custom = new LinkedHashMap<>();
            if (json.has("customEnchantments") && json.get("customEnchantments").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("customEnchantments").entrySet()) {
                    if (!e.getValue().isJsonObject()) continue;
                    CustomEnchant c = CustomEnchant.fromJson(e.getValue().getAsJsonObject());
                    if (c != null) custom.put(c.key(), c);
                }
            }
            return new Profile(enchantments, custom);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- files

    public static List<String> list() {
        List<String> names = new ArrayList<>();
        if (!Files.isDirectory(folder())) return names;
        try (Stream<Path> files = Files.list(folder())) {
            files.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .map(p -> p.getFileName().toString().replaceFirst("\\.json$", ""))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(names::add);
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't list profiles", e);
        }
        return names;
    }

    /** Turns any text into a safe file name. Empty if nothing usable is left. */
    public static String cleanName(String name) {
        String clean = name.trim().replaceAll("[^\\p{L}\\p{N} _.-]", "_").replaceAll("^\\.+", "");
        return clean.length() > 40 ? clean.substring(0, 40).trim() : clean;
    }

    public static boolean save(String name, Profile profile) {
        String clean = cleanName(name);
        if (clean.isEmpty()) return false;
        try {
            Files.createDirectories(folder());
            Files.writeString(folder().resolve(clean + ".json"), toJson(profile));
            return true;
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't save profile {}", clean, e);
            return false;
        }
    }

    public static Profile load(String name) {
        try {
            Path file = folder().resolve(cleanName(name) + ".json");
            if (!Files.exists(file)) return null;
            return fromJson(Files.readString(file));
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't read profile {}", name, e);
            return null;
        }
    }

    public static boolean delete(String name) {
        try {
            return Files.deleteIfExists(folder().resolve(cleanName(name) + ".json"));
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't delete profile {}", name, e);
            return false;
        }
    }

    // ---------------------------------------------------------------- the config

    public static Profile fromConfig(TradeFinderConfig config) {
        Map<String, Choice> enchantments = new LinkedHashMap<>();
        config.enchantments.forEach((enchantment, option) -> {
            String id = TradeFinderConfig.idOf(enchantment);
            if (id != null) enchantments.put(id, new Choice(option.wanted, option.minLevel, option.priceCap));
        });
        Map<String, CustomEnchant> custom = new LinkedHashMap<>();
        config.customEnchants.forEach((key, c) -> custom.put(key, c.copy()));
        return new Profile(enchantments, custom);
    }

    /** Replaces what the config is searching for with the profile. */
    public static void applyToConfig(Profile profile, TradeFinderConfig config) {
        config.enchantments.forEach((enchantment, option) -> {
            Choice choice = profile.enchantments().get(TradeFinderConfig.idOf(enchantment));
            option.wanted = choice != null && choice.wanted();
            option.minLevel = choice == null ? enchantment.getMaxLevel() : Math.clamp(choice.minLevel(), 1, enchantment.getMaxLevel());
            option.priceCap = choice == null ? 64 : choice.priceCap();
        });
        config.customEnchants.values().forEach(c -> c.wanted = false);
        profile.custom().forEach((key, c) -> config.customEnchants.put(key, c.copy()));
    }

    // ---------------------------------------------------------------- per server

    /** The current server's address, or null in singleplayer. */
    public static String serverKey() {
        Minecraft mc = Minecraft.getInstance();
        ServerData server = mc.getCurrentServer();
        if (server == null || mc.hasSingleplayerServer()) return null;
        return server.ip.trim().toLowerCase(Locale.ROOT);
    }

    /** On joining a server that has a profile set, load it. */
    public static void applyServerProfile() {
        String server = serverKey();
        TradeFinderConfig config = TradeFinderConfig.get();
        if (server == null || !config.serverProfiles.containsKey(server)) return;
        String name = config.serverProfiles.get(server);
        Profile profile = load(name);
        if (profile == null) return;
        applyToConfig(profile, config);
        config.save();
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().player != null) {
                Chat.say(ChatFormatting.GRAY, "villager-trade-finder.profile.auto-loaded", name);
            }
        });
    }
}
