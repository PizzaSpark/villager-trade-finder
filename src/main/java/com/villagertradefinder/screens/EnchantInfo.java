package com.villagertradefinder.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Facts about an enchantment that the GUI shows: which items it goes on, which filter
 * categories it belongs to, whether it's recommended or server-added, and its trade price.
 * Everything comes from the enchantment's own game data, so datapack enchants work too.
 */
public final class EnchantInfo {

    public enum Category { WEAPONS, TOOLS, ARMOR, BOWS }

    /** A representative item for each kind of gear, in the order they're shown. */
    private record Gear(Item item, String nameKey, Category... categories) {}

    private static final List<Gear> GEAR = List.of(
            new Gear(Items.DIAMOND_SWORD, "gear.sword", Category.WEAPONS),
            new Gear(Items.DIAMOND_AXE, "gear.axe", Category.WEAPONS, Category.TOOLS),
            new Gear(Items.DIAMOND_SPEAR, "gear.spear", Category.WEAPONS),
            new Gear(Items.MACE, "gear.mace", Category.WEAPONS),
            new Gear(Items.TRIDENT, "gear.trident", Category.WEAPONS),
            new Gear(Items.DIAMOND_PICKAXE, "gear.pickaxe", Category.TOOLS),
            new Gear(Items.DIAMOND_SHOVEL, "gear.shovel", Category.TOOLS),
            new Gear(Items.DIAMOND_HOE, "gear.hoe", Category.TOOLS),
            new Gear(Items.SHEARS, "gear.shears", Category.TOOLS),
            new Gear(Items.FISHING_ROD, "gear.fishing_rod", Category.TOOLS),
            new Gear(Items.BRUSH, "gear.brush", Category.TOOLS),
            new Gear(Items.FLINT_AND_STEEL, "gear.flint_and_steel", Category.TOOLS),
            new Gear(Items.BOW, "gear.bow", Category.BOWS),
            new Gear(Items.CROSSBOW, "gear.crossbow", Category.BOWS),
            new Gear(Items.DIAMOND_HELMET, "gear.helmet", Category.ARMOR),
            new Gear(Items.DIAMOND_CHESTPLATE, "gear.chestplate", Category.ARMOR),
            new Gear(Items.DIAMOND_LEGGINGS, "gear.leggings", Category.ARMOR),
            new Gear(Items.DIAMOND_BOOTS, "gear.boots", Category.ARMOR),
            new Gear(Items.ELYTRA, "gear.elytra", Category.ARMOR),
            new Gear(Items.SHIELD, "gear.shield", Category.ARMOR)
    );

    /** Vanilla enchantments most players go for. */
    private static final Set<String> RECOMMENDED = Set.of(
            "minecraft:mending", "minecraft:unbreaking", "minecraft:efficiency", "minecraft:fortune",
            "minecraft:silk_touch", "minecraft:sharpness", "minecraft:looting", "minecraft:sweeping_edge",
            "minecraft:protection", "minecraft:feather_falling", "minecraft:power", "minecraft:depth_strider",
            "minecraft:respiration", "minecraft:aqua_affinity"
    );

    /**
     * {@code serverCustom}: added by the server (a datapack enchantment, or a plugin one).
     * {@code plugin}: a plugin enchantment that only exists as text on the book.
     */
    public record Info(Identifier id, List<ItemStack> worksOn, List<Component> worksOnNames,
                       Set<Category> categories, boolean recommended, boolean serverCustom,
                       boolean doublePrice, boolean plugin) {}

    private static final Info PLUGIN = new Info(null, List.of(), List.of(), Set.of(), false, true, false, true);

    private static final Map<Enchantment, Info> CACHE = new IdentityHashMap<>();

    private EnchantInfo() {}

    /** Call when the world (and with it the enchantment list) changes. */
    public static void clearCache() {
        CACHE.clear();
    }

    public static Info of(EnchantDraft draft) {
        return draft.isCustom() ? PLUGIN : of(draft.enchantment);
    }

    public static Info of(Enchantment enchantment) {
        return CACHE.computeIfAbsent(enchantment, EnchantInfo::compute);
    }

    private static Info compute(Enchantment enchantment) {
        Holder<Enchantment> holder = holderOf(enchantment);
        Identifier id = holder.unwrapKey().map(key -> key.identifier()).orElse(null);

        List<ItemStack> stacks = new ArrayList<>();
        // Item stacks can't be made before a world is loaded (e.g. opened from Mod Menu on the title screen).
        boolean canMakeStacks = Minecraft.getInstance().level != null;
        List<Component> names = new ArrayList<>();
        Set<Category> categories = EnumSet.noneOf(Category.class);
        for (Gear gear : GEAR) {
            if (!canMakeStacks) break;
            ItemStack stack = new ItemStack(gear.item());
            if (enchantment.isSupportedItem(stack)) {
                stacks.add(stack);
                names.add(Component.translatable("villager-trade-finder.ui." + gear.nameKey()));
                categories.addAll(List.of(gear.categories()));
            }
        }

        String idString = id == null ? "" : id.toString();
        return new Info(
                id,
                List.copyOf(stacks),
                List.copyOf(names),
                categories,
                RECOMMENDED.contains(idString),
                id != null && !id.getNamespace().equals("minecraft"),
                holder.is(EnchantmentTags.DOUBLE_TRADE_PRICE),
                false
        );
    }

    private static Holder<Enchantment> holderOf(Enchantment enchantment) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return Holder.direct(enchantment);
        Registry<Enchantment> registry = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        return registry.wrapAsHolder(enchantment);
    }

    /**
     * Emerald price range a librarian can ask for this enchantment at this level.
     * Vanilla: 2 + random(5 + level * 10) + 3 * level, doubled for some enchants (like Mending), capped at 64.
     */
    public static int[] priceRange(Enchantment enchantment, int level) {
        int min = 2 + 3 * level;
        int max = 2 + (4 + 10 * level) + 3 * level;
        if (of(enchantment).doublePrice()) {
            min *= 2;
            max *= 2;
        }
        return new int[] { Math.min(min, 64), Math.min(max, 64) };
    }
}
