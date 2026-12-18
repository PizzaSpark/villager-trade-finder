package com.villagertradefinder;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.enchantment.Enchantment;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * /tradefinder (short: /tf) select [manual] | search [enchantment [level [price]]] | pause | stop | config
 */
final class TradeFinderCommands {

    private static final int MOST_EMERALDS = 64;

    private TradeFinderCommands() {}

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> {
            dispatcher.register(tree("tradefinder"));
            dispatcher.register(tree("tf"));
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> tree(String name) {
        var price = argument("price", IntegerArgumentType.integer(1, MOST_EMERALDS))
                .executes(c -> searchFor(c, true, true));
        var level = argument("level", IntegerArgumentType.integer(1, 255))
                .executes(c -> searchFor(c, true, false))
                .then(price);
        var enchantment = argument("enchantment", ResourceArgument.resource(Registries.ENCHANTMENT))
                .executes(c -> searchFor(c, false, false))
                .then(level);

        return literal(name)
                .then(literal("select")
                        .executes(c -> TradeFinder.pickNearest() ? 1 : 0)
                        .then(literal("manual").executes(c -> done(TradeFinder::pickByHand))))
                .then(literal("search")
                        .executes(c -> TradeFinder.startWithList())
                        .then(enchantment))
                .then(literal("pause").executes(c -> done(TradeFinder::togglePause)))
                .then(literal("stop").executes(c -> done(TradeFinder::stopByPlayer)))
                .then(literal("config").executes(c -> done(TradeFinderClient::requestScreen)));
    }

    @SuppressWarnings("unchecked")
    private static int searchFor(CommandContext<FabricClientCommandSource> c, boolean hasLevel, boolean hasPrice) {
        Enchantment wanted = ((Holder<Enchantment>) c.getArgument("enchantment", Holder.class)).value();
        int minLevel = hasLevel ? IntegerArgumentType.getInteger(c, "level") : 1;
        int priceCap = hasPrice ? IntegerArgumentType.getInteger(c, "price") : MOST_EMERALDS;
        return TradeFinder.startFor(wanted, minLevel, priceCap);
    }

    private static int done(Runnable action) {
        action.run();
        return 1;
    }
}
