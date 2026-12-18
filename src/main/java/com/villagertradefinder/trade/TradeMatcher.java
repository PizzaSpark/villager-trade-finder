package com.villagertradefinder.trade;

import com.villagertradefinder.config.CustomEnchant;
import com.villagertradefinder.config.TradeFinderConfig;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Looks at a villager's offers: which enchanted books it sells (real enchantments and
 * plugin enchantments written in the lore), and whether one is what we want.
 */
public final class TradeMatcher {

    /** One enchantment on one book offer. {@code enchantment} is null for a plugin (text-only) one. */
    public record Seen(int offerIndex, Enchantment enchantment, String name, int level, int price) {

        public boolean custom() {
            return enchantment == null;
        }

        public Component label() {
            if (enchantment != null) return Enchantment.getFullname(Holder.direct(enchantment), level);
            return Component.literal(name + " " + LoreParser.toRoman(level));
        }

        public String text() {
            return label().getString();
        }
    }

    /** What to look for: everything ticked in the config, or one enchantment from a command. */
    public record Criteria(Enchantment single, int singleLevel, int singlePrice, String wantText, int wantPrice) {
        public static Criteria list() {
            return new Criteria(null, 0, 0, null, 0);
        }

        public static Criteria book(Enchantment enchantment, int level, int price) {
            return new Criteria(enchantment, level, price, null, 0);
        }

        /** Any trade whose items' names contain the text, costing at most {@code price} emeralds. */
        public static Criteria trade(String text, int price) {
            return new Criteria(null, 0, 0, text, price);
        }
    }

    private TradeMatcher() {}

    public static List<Seen> books(List<MerchantOffer> offers) {
        List<Seen> seen = new ArrayList<>();
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            ItemStack result = offer.getResult();
            if (!result.is(Items.ENCHANTED_BOOK)) continue;
            int price = offer.getBaseCostA().getCount();

            Set<String> realNames = new HashSet<>();
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : EnchantmentHelper.getEnchantmentsForCrafting(result).entrySet()) {
                Enchantment enchantment = entry.getKey().value();
                realNames.add(enchantment.description().getString().toLowerCase(Locale.ROOT));
                seen.add(new Seen(i, enchantment, enchantment.description().getString(), entry.getIntValue(), price));
            }

            // Plugin enchantments: text lines in the lore (and sometimes the book's own name).
            List<String> lines = new ArrayList<>();
            ItemLore lore = result.get(DataComponents.LORE);
            if (lore != null) lore.lines().forEach(line -> lines.add(line.getString()));
            Component customName = result.get(DataComponents.CUSTOM_NAME);
            if (customName != null) lines.add(customName.getString());
            for (String line : lines) {
                LoreParser.Parsed parsed = LoreParser.parse(line);
                if (parsed == null) continue;
                String key = CustomEnchant.keyOf(parsed.name());
                if (realNames.contains(key) || key.equals("enchanted book")) continue;
                seen.add(new Seen(i, null, parsed.name(), parsed.level(), price));
            }
        }
        return seen;
    }

    /** The first book that is wanted, or null. */
    public static Seen match(List<Seen> books, Criteria criteria, TradeFinderConfig config) {
        for (Seen book : books) {
            if (wanted(book, criteria, config)) return book;
        }
        return null;
    }

    private static boolean wanted(Seen book, Criteria criteria, TradeFinderConfig config) {
        if (criteria.single() != null) {
            if (book.custom()) return false;
            boolean same = book.enchantment() == criteria.single()
                    || book.enchantment().description().getString().equals(criteria.single().description().getString());
            return same && book.level() >= criteria.singleLevel() && book.price() <= criteria.singlePrice();
        }
        if (book.custom()) {
            CustomEnchant custom = config.customEnchants.get(CustomEnchant.keyOf(book.name()));
            return custom != null && custom.wanted && book.level() >= custom.minLevel && book.price() <= custom.priceCap;
        }
        TradeFinderConfig.EnchantChoice option = config.enchantments.get(book.enchantment());
        return option != null && option.wanted && book.level() >= option.minLevel && book.price() <= option.priceCap;
    }
}
