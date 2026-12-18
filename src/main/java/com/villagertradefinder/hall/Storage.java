package com.villagertradefinder.hall;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.villagertradefinder.TradeFinderClient;
import com.villagertradefinder.util.Chat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Chests (barrels, shulker boxes...) you mark as storage for the automation. A chest can be
 * limited to some items ("only sticks and string"): then the bot only looks there for those
 * items and only puts those items there. Chests with no list take anything. What each chest
 * held when the bot last opened it is remembered, so it knows where to look first.
 */
public final class Storage {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class Chest {
        public int x, y, z;
        /** Item ids this chest is for; empty means anything. */
        public List<String> only = new ArrayList<>();
        /** Item id → count, from the last time the bot looked inside (empty = never looked). */
        public Map<String, Integer> contents = new LinkedHashMap<>();
        public boolean looked;
        /** No empty slot the last time the bot looked inside: not used for storing until it's looked at again. */
        public boolean full;

        public BlockPos pos() {
            return new BlockPos(x, y, z);
        }

        public boolean accepts(Item item) {
            return only.isEmpty() || only.contains(id(item));
        }

        /** Worth opening to look for this item: it's for it, it had some, or we never looked. */
        public boolean mightHave(Item item) {
            if (!accepts(item)) return false;
            if (!looked) return true;
            return contents.getOrDefault(id(item), 0) > 0;
        }

        public String onlyText() {
            StringJoiner names = new StringJoiner(", ");
            for (String id : only) {
                Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
                names.add(item == Items.AIR ? id : new ItemStack(item).getHoverName().getString());
            }
            return names.toString();
        }
    }

    private static final List<Chest> chests = new ArrayList<>();
    private static String loadedFor;

    private Storage() {}

    public static List<Chest> all() {
        ensureLoaded();
        return chests;
    }

    public static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public static Chest at(BlockPos pos) {
        for (Chest c : all()) if (c.x == pos.getX() && c.y == pos.getY() && c.z == pos.getZ()) return c;
        return null;
    }

    /** Chests to try for an item, nearest first: chests for that item before general ones. */
    public static List<Chest> placesFor(Item item, net.minecraft.world.phys.Vec3 from) {
        List<Chest> found = new ArrayList<>();
        for (Chest c : all()) if (c.mightHave(item)) found.add(c);
        found.sort(Comparator.<Chest>comparingInt(c -> c.only.isEmpty() ? 1 : 0)
                .thenComparingDouble(c -> from.distanceToSqr(c.x + 0.5, c.y + 0.5, c.z + 0.5)));
        return found;
    }

    /** Where to put an item: a chest meant for it first, then any general chest; null if none. */
    public static Chest placeToStore(Item item, net.minecraft.world.phys.Vec3 from) {
        Chest best = null;
        for (Chest c : all()) {
            if (!c.accepts(item) || c.full) continue;
            if (best == null || (best.only.isEmpty() && !c.only.isEmpty())
                    || (best.only.isEmpty() == c.only.isEmpty() && from.distanceToSqr(c.x, c.y, c.z) < from.distanceToSqr(best.x, best.y, best.z))) {
                best = c;
            }
        }
        return best;
    }

    /** Remember what an open chest holds. */
    public static void noteContents(Chest chest, List<ItemStack> stacks) {
        chest.contents.clear();
        for (ItemStack s : stacks) if (!s.isEmpty()) chest.contents.merge(id(s.getItem()), s.getCount(), Integer::sum);
        chest.looked = true;
        chest.full = stacks.stream().noneMatch(ItemStack::isEmpty);
        save();
    }

    // ---------------------------------------------------------------- marking (key and commands)

    /** The mark key: marks or unmarks the container you're looking at. */
    public static void toggleLookedAt() {
        BlockPos pos = lookedAtContainer();
        if (pos == null) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.storage.look");
            return;
        }
        Chest existing = at(pos);
        if (existing != null) {
            chests.remove(existing);
            Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.chat.storage.removed", chests.size());
        } else {
            Chest c = new Chest();
            c.x = pos.getX();
            c.y = pos.getY();
            c.z = pos.getZ();
            chests.add(c);
            Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.storage.added", chests.size());
        }
        save();
    }

    /** "/tf storage only <items>": limit the looked-at chest to these items (comma separated); empty = anything. */
    public static void setOnly(String itemsText) {
        BlockPos pos = lookedAtContainer();
        Chest chest = pos == null ? null : at(pos);
        if (chest == null) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.storage.look-marked");
            return;
        }
        chest.only.clear();
        List<String> unknown = new ArrayList<>();
        for (String part : itemsText.split(",")) {
            String name = part.trim().toLowerCase(Locale.ROOT);
            if (name.isEmpty()) continue;
            Item item = findItem(name);
            if (item == null) unknown.add(part.trim());
            else if (!chest.only.contains(id(item))) chest.only.add(id(item));
        }
        save();
        if (!unknown.isEmpty()) Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.chat.storage.unknown", String.join(", ", unknown));
        if (chest.only.isEmpty()) Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.storage.any");
        else Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.storage.only", chest.onlyText());
    }

    public static void clearAll() {
        ensureLoaded();
        chests.clear();
        save();
        Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.chat.storage.cleared");
    }

    public static void list() {
        if (all().isEmpty()) {
            Chat.say(ChatFormatting.GRAY, "villager-trade-finder.chat.storage.none");
            return;
        }
        for (Chest c : all()) {
            Chat.say(Component.literal(c.x + " " + c.y + " " + c.z + "  ").withStyle(ChatFormatting.GRAY)
                    .append(c.only.isEmpty() ? Component.translatable("villager-trade-finder.label.storage-any")
                            : Component.literal(c.onlyText())));
        }
    }

    /** An item by id ("minecraft:string", "string") or by its name ("String", "tripwire hook"). */
    public static Item findItem(String name) {
        String asId = name.replace(' ', '_');
        Identifier id = Identifier.tryParse(asId.contains(":") ? asId : "minecraft:" + asId);
        if (id != null && BuiltInRegistries.ITEM.containsKey(id)) return BuiltInRegistries.ITEM.getValue(id);
        for (Item item : BuiltInRegistries.ITEM) {
            if (new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT).equals(name)) return item;
        }
        return null;
    }

    private static BlockPos lookedAtContainer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) return null;
        return mc.level.getBlockEntity(hit.getBlockPos()) instanceof Container ? hit.getBlockPos() : null;
    }

    // ---------------------------------------------------------------- saving, alongside the villagers

    private static void ensureLoaded() {
        String place = VillagerMemory.placeKey();
        if (place == null || place.equals(loadedFor)) return;
        loadedFor = place;
        chests.clear();
        Path file = VillagerMemory.placeFile("storage");
        if (!Files.exists(file)) return;
        try {
            List<Chest> read = GSON.fromJson(Files.readString(file), new TypeToken<List<Chest>>() {}.getType());
            if (read != null) chests.addAll(read);
        } catch (IOException | JsonParseException e) {
            TradeFinderClient.LOG.error("Couldn't read {}", file, e);
        }
    }

    public static void save() {
        if (loadedFor == null) return;
        Path file = VillagerMemory.placeFile("storage");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(chests));
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't write {}", file, e);
        }
    }

    /** Leaving the world. */
    public static void forget() {
        loadedFor = null;
        chests.clear();
    }
}
