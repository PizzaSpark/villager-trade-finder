package com.villagertradefinder;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.enchantment.Enchantment;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.villagertradefinder.hall.Leveler;
import com.villagertradefinder.hall.Storage;
import com.villagertradefinder.util.Chat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * /tradefinder (short: /tf) select [manual] | search [enchantment [level [price]]] | want <item> | want-under <price> <item>
 * | level <job> [until <item>] | level start|stop|list|clear | storage only <items>|any|list|clear | pause | stop | config
 */
final class TradeFinderCommands {

    private static final int MOST_EMERALDS = 64;

    private TradeFinderCommands() {}

    private static final SuggestionProvider<FabricClientCommandSource> JOBS = (c, builder) -> {
        String typed = builder.getRemainingLowerCase();
        for (var id : BuiltInRegistries.VILLAGER_PROFESSION.keySet()) {
            String path = id.getPath();
            if (!path.equals("none") && !path.equals("nitwit") && path.startsWith(typed)) builder.suggest(path);
        }
        return builder.buildFuture();
    };

    /** A job by id ("fletcher", "minecraft:fletcher") or by name ("Fletcher"). */
    static String jobId(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        for (var id : BuiltInRegistries.VILLAGER_PROFESSION.keySet()) {
            String name = BuiltInRegistries.VILLAGER_PROFESSION.getValue(id).name().getString().toLowerCase(Locale.ROOT);
            if (id.toString().equals(t) || id.getPath().equals(t) || name.equals(t)) return id.toString();
        }
        return null;
    }

    private static int addGoal(CommandContext<FabricClientCommandSource> c, String until) {
        String job = jobId(StringArgumentType.getString(c, "job"));
        if (job == null || job.endsWith(":none") || job.endsWith(":nitwit")) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.level.unknown-job", StringArgumentType.getString(c, "job"));
            return 0;
        }
        Leveler.addGoal(job, until);
        return 1;
    }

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
                .then(literal("want")
                        .then(argument("item", StringArgumentType.greedyString())
                                .executes(c -> TradeFinder.startForTrade(StringArgumentType.getString(c, "item"), MOST_EMERALDS))))
                .then(literal("want-under")
                        .then(argument("price", IntegerArgumentType.integer(1, MOST_EMERALDS))
                                .then(argument("item", StringArgumentType.greedyString())
                                        .executes(c -> TradeFinder.startForTrade(StringArgumentType.getString(c, "item"),
                                                IntegerArgumentType.getInteger(c, "price"))))))
                .then(literal("level")
                        .then(literal("start").executes(c -> Leveler.start()))
                        .then(literal("stop").executes(c -> done(() -> Leveler.stop("villager-trade-finder.level.stopped"))))
                        .then(literal("list").executes(c -> done(Leveler::listGoals)))
                        .then(literal("clear").executes(c -> done(Leveler::clearGoals)))
                        .then(argument("job", StringArgumentType.word()).suggests(JOBS)
                                .executes(c -> addGoal(c, null))
                                .then(literal("until")
                                        .then(argument("item", StringArgumentType.greedyString())
                                                .executes(c -> addGoal(c, StringArgumentType.getString(c, "item")))))))
                .then(literal("storage")
                        .then(literal("only").then(argument("items", StringArgumentType.greedyString())
                                .executes(c -> done(() -> Storage.setOnly(StringArgumentType.getString(c, "items"))))))
                        .then(literal("any").executes(c -> done(() -> Storage.setOnly(""))))
                        .then(literal("list").executes(c -> done(Storage::list)))
                        .then(literal("clear").executes(c -> done(Storage::clearAll))))
                .then(literal("pause").executes(c -> done(() -> {
                    if (Leveler.isRunning()) Leveler.togglePause();
                    else TradeFinder.togglePause();
                })))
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
