package com.villagertradefinder.trade;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.Locale;
import java.util.StringJoiner;

/** Trades as plain text ("8 Tripwire Hook → 1 Emerald"), and matching them against what you typed. */
public final class TradeText {

    private TradeText() {}

    public static String of(MerchantOffer offer) {
        return costs(offer) + " → " + stack(offer.getResult());
    }

    public static String costs(MerchantOffer offer) {
        return stack(offer.getCostA()) + (offer.getCostB().isEmpty() ? "" : " + " + stack(offer.getCostB()));
    }

    public static String stack(ItemStack stack) {
        return stack.getCount() + " " + name(stack);
    }

    /** The item's name, with its enchantments: "Enchanted Book (Mending)". */
    public static String name(ItemStack stack) {
        StringJoiner enchantments = new StringJoiner(", ");
        for (Object2IntMap.Entry<Holder<Enchantment>> e : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
            enchantments.add(Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
        }
        return stack.getHoverName().getString() + (enchantments.length() == 0 ? "" : " (" + enchantments + ")");
    }

    /** True if any item of the trade has the (lower-case) text in its name or id. */
    public static boolean mentions(MerchantOffer offer, String text) {
        return mentions(offer.getResult(), text) || mentions(offer.getCostA(), text)
                || (!offer.getCostB().isEmpty() && mentions(offer.getCostB(), text));
    }

    public static boolean mentions(ItemStack stack, String text) {
        return name(stack).toLowerCase(Locale.ROOT).contains(text)
                || BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().replace('_', ' ').contains(text);
    }
}
