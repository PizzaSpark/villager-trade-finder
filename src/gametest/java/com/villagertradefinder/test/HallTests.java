package com.villagertradefinder.test;

import com.villagertradefinder.hall.KnownVillager;
import com.villagertradefinder.hall.VillagerMemory;
import com.villagertradefinder.screens.TradeFinderScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;

/** The villager-hall features: memory, labels and the Villagers tab, with a real fletcher. */
final class HallTests {

    private HallTests() {}

    /** Builds a one-villager hall 12 blocks south of the player and checks the memory side. */
    static void memoryAndLabels(ClientGameTestContext ctx, TestServerContext server) {
        server.runCommand("tp @p ~ ~ ~12");
        ctx.waitTicks(10);
        // Floor, a fletching table, and a fletcher in a glass cell two blocks east.
        server.runCommand("execute at @p run fill ~-3 ~ ~-3 ~6 ~3 ~3 minecraft:air");
        server.runCommand("execute at @p run fill ~-3 ~-1 ~-3 ~6 ~-1 ~3 minecraft:stone");
        server.runCommand("execute at @p run setblock ~3 ~ ~1 minecraft:fletching_table");
        server.runCommand("execute at @p run fill ~4 ~ ~-1 ~4 ~2 ~1 minecraft:glass");
        server.runCommand("execute at @p run fill ~3 ~ ~-1 ~3 ~2 ~-1 minecraft:glass");
        server.runCommand("execute at @p run setblock ~3 ~2 ~ minecraft:glass");
        server.runCommand("execute at @p run summon minecraft:villager ~3 ~ ~ "
                + "{VillagerData:{profession:\"minecraft:fletcher\",level:1,type:\"minecraft:plains\"}}");
        server.runCommand("gamemode survival @a");

        // The memory notices it within a couple of seconds (it scans once a second).
        ctx.waitFor(mc -> fletcher() != null, 20 * 10);

        // Open its trades like a player would; the trade list is remembered.
        ctx.runOnClient(mc -> {
            Villager v = nearestFletcher(mc);
            mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, v.getEyePosition());
            VillagerMemory.talkTo(v);
        });
        ctx.waitFor(mc -> mc.gui.screen() instanceof MerchantScreen, 20 * 5);
        ctx.waitFor(mc -> fletcher() != null && fletcher().tradesKnown(), 20 * 5);
        TradeFinderGameTest.shot(ctx, "hall-1-fletcher-trades");
        ctx.runOnClient(mc -> mc.player.closeContainer());
        ctx.waitTicks(5);

        KnownVillager f = fletcher();
        if (f.trades.size() < 2 || f.level != 1) {
            throw new AssertionError("Fletcher's trades weren't remembered: level " + f.level + ", " + f.trades.size() + " trades");
        }

        // Label over its head while looking at it.
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, nearestFletcher(mc).getEyePosition().add(0, -0.5, 0)));
        ctx.waitTicks(25);
        TradeFinderGameTest.shot(ctx, "hall-2-label");

        // Search a trade on the Villagers tab, then see it highlighted in the world.
        ctx.setScreen(() -> new TradeFinderScreen(null));
        ctx.waitTicks(5);
        TradeFinderGameTest.clickWidget(ctx, "Villagers");
        ctx.waitTicks(3);
        ctx.getInput().typeChars("emerald");
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> VillagerMemory.picked = fletcher().id);
        ctx.setScreen(() -> new TradeFinderScreen(null));
        ctx.waitTicks(3);
        TradeFinderGameTest.clickWidget(ctx, "Villagers");
        ctx.waitTicks(5);
        TradeFinderGameTest.shot(ctx, "hall-3-villagers-tab");
        ctx.setScreen(() -> null);
        ctx.waitTicks(25);
        TradeFinderGameTest.shot(ctx, "hall-4-highlighted");
        if (!ctx.computeOnClient(mc -> VillagerMemory.matchesHighlight(fletcher()))) {
            throw new AssertionError("Searching 'emerald' didn't highlight the fletcher");
        }
        ctx.runOnClient(mc -> {
            VillagerMemory.highlight = "";
            VillagerMemory.picked = null;
        });
    }

    /** Rerolls the fletcher's fletching table until it sells flint, then locks the trade in. */
    static void rerollFletcher(ClientGameTestContext ctx, TestServerContext server) {
        server.runCommand("clear @a");
        server.runCommand("give @a minecraft:iron_axe");
        server.runCommand("give @a minecraft:fletching_table 8");
        server.runCommand("give @a minecraft:emerald 16");
        server.runCommand("give @a minecraft:gravel 64");
        server.runCommand("give @a minecraft:stick 64");
        ctx.waitTicks(5);
        // Look at the fletching table and choose it.
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(mc.player.blockPosition().offset(3, 0, 1))));
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf select"));
        ctx.waitTicks(5);
        if (!ctx.computeOnClient(mc -> com.villagertradefinder.TradeFinder.villager != null)) {
            throw new AssertionError("/tf select didn't choose the fletcher");
        }
        // Ask for the novice trade it doesn't have yet, so it must really reroll (it offers 2 of these 3).
        String want = ctx.computeOnClient(mc -> {
            for (String item : new String[] { "flint", "stick", "arrow" }) if (fletcher().tradeMentioning(item) == null) return item;
            return "flint";
        });
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf want " + want));
        ctx.waitTicks(30);
        TradeFinderGameTest.shot(ctx, "hall-5-reroll-fletcher");
        ctx.waitFor(mc -> com.villagertradefinder.TradeFinder.step == com.villagertradefinder.Step.OFF, 20 * 180);
        ctx.waitTicks(10);
        TradeFinderGameTest.shot(ctx, "hall-6-flint-found");
        String found = ctx.computeOnClient(mc -> com.villagertradefinder.TradeFinder.lastFound == null ? ""
                : com.villagertradefinder.TradeFinder.lastFound.getString());
        if (!found.toLowerCase().contains(want)) throw new AssertionError("Fletcher reroll didn't find " + want + ": '" + found + "'");
        int xp = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(Villager.class,
                        new AABB(s.getPlayerList().getPlayers().getFirst().blockPosition()).inflate(6),
                        v -> v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath().equals("fletcher")).orElse(false))
                .stream().mapToInt(Villager::getVillagerXp).max().orElse(-1));
        if (xp <= 0) throw new AssertionError("Flint trade wasn't locked in (fletcher xp " + xp + ")");
    }

    /** Then asks for tripwire hooks: a master fletcher offers 2 of 3 trades, so it either has them or is marked "No ...". */
    static void fletcherToMaster(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level clear"));
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level fletcher until tripwire hook"));
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level start"));
        ctx.waitTicks(20);
        ctx.waitFor(mc -> !com.villagertradefinder.hall.Leveler.isRunning(), 20 * 300);
        KnownVillager f = ctx.computeOnClient(mc -> fletcher());
        if (f.level != 5 || f.note == null || !f.note.toLowerCase().contains("tripwire")) {
            throw new AssertionError("Fletcher should be master with a tripwire note: level " + f.level + ", note " + f.note);
        }
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, nearestFletcher(mc).getEyePosition().add(0, -0.5, 0)));
        ctx.waitTicks(25);
        TradeFinderGameTest.shot(ctx, "hall-10b-master");
    }

    /** Levels the fletcher until it offers a crossbow, paying from two marked chests (one limited to sticks and flint). */
    static void levelFletcher(ClientGameTestContext ctx, TestServerContext server) {
        server.runCommand("clear @a");
        server.runCommand("execute at @p run fill ~-8 ~-1 ~-4 ~-3 ~-1 ~4 minecraft:stone");
        server.runCommand("execute at @p run fill ~-8 ~ ~-4 ~-3 ~3 ~4 minecraft:air");
        StringBuilder sticksAndFlint = new StringBuilder();
        for (int i = 0; i < 18; i++) sticksAndFlint.append(i == 0 ? "" : ",").append("{Slot:").append(i).append("b,id:\"minecraft:")
                .append(i < 12 ? "stick" : "flint").append("\",count:64}");
        server.runCommand("execute at @p run setblock ~-2 ~ ~-2 minecraft:chest{Items:[" + sticksAndFlint + "]}");
        server.runCommand("execute at @p run setblock ~-4 ~ ~ minecraft:chest{Items:["
                + "{Slot:0b,id:\"minecraft:emerald\",count:64},{Slot:1b,id:\"minecraft:gravel\",count:64},"
                + "{Slot:2b,id:\"minecraft:string\",count:64},{Slot:3b,id:\"minecraft:emerald\",count:64}]}");
        ctx.waitTicks(5);

        // Mark both chests the way a player would: look at each and press the key (here: the same call).
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(mc.player.blockPosition().offset(-2, 0, -2))));
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> {
            com.villagertradefinder.hall.Storage.toggleLookedAt();
            com.villagertradefinder.hall.Storage.setOnly("stick, flint");
        });
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(mc.player.blockPosition().offset(-4, 0, 0))));
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> com.villagertradefinder.hall.Storage.toggleLookedAt());
        int marked = ctx.computeOnClient(mc -> com.villagertradefinder.hall.Storage.all().size());
        if (marked != 2) throw new AssertionError("Expected 2 storage chests, got " + marked);
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(mc.player.blockPosition().offset(-2, 0, -2)).add(0, 0.2, 0)));
        ctx.waitTicks(25);
        TradeFinderGameTest.shot(ctx, "hall-7-storage-labels");

        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level fletcher until crossbow"));
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level start"));
        ctx.waitTicks(60);
        TradeFinderGameTest.shot(ctx, "hall-8-leveling");
        ctx.waitFor(mc -> com.villagertradefinder.hall.Leveler.state == com.villagertradefinder.hall.Leveler.State.TRADE, 20 * 60);
        ctx.waitTicks(10);
        TradeFinderGameTest.shot(ctx, "hall-9-trading");
        ctx.waitFor(mc -> !com.villagertradefinder.hall.Leveler.isRunning(), 20 * 300);
        ctx.waitTicks(20);
        TradeFinderGameTest.shot(ctx, "hall-10-leveled");

        KnownVillager f = ctx.computeOnClient(mc -> fletcher());
        if (f.note == null || !f.note.toLowerCase().contains("crossbow") || f.level < 3) {
            throw new AssertionError("Fletcher wasn't leveled to the crossbow: level " + f.level + ", note " + f.note);
        }
    }

    /** While leveling: eats when hungry, pauses for a hostile mob and carries on once it's gone. */
    static void upkeep(ClientGameTestContext ctx, TestServerContext server) {
        // A goal it can't pay for (no storage, no emeralds), so it keeps running and waiting.
        server.runCommand("clear @a");
        ctx.runOnClient(mc -> com.villagertradefinder.hall.Storage.clearAll());
        server.runCommand("difficulty easy");
        server.runCommand("give @a minecraft:cooked_beef 8");
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level clear"));
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level librarian until mending"));
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level start"));
        ctx.waitFor(mc -> com.villagertradefinder.hall.Leveler.state == com.villagertradefinder.hall.Leveler.State.WAIT, 20 * 60);
        server.runCommand("effect give @a minecraft:hunger 20 120 true");
        ctx.waitFor(mc -> mc.player.getFoodData().getFoodLevel() < 14, 20 * 20);
        server.runCommand("effect clear @a");
        ctx.waitFor(mc -> com.villagertradefinder.TradeFinder.countItem(mc.player, net.minecraft.world.item.Items.COOKED_BEEF) < 8
                && mc.player.getFoodData().getFoodLevel() >= 14, 20 * 40);
        TradeFinderGameTest.shot(ctx, "hall-11-ate");

        // A zombie that can't move, in sight two blocks away.
        ctx.waitFor(mc -> mc.player.containerMenu == mc.player.inventoryMenu, 20 * 30);
        server.runCommand("execute at @p run summon minecraft:zombie ~-2 ~ ~2 {NoAI:1b,PersistenceRequired:1b}");
        ctx.waitFor(mc -> com.villagertradefinder.hall.Leveler.state == com.villagertradefinder.hall.Leveler.State.UPKEEP
                && com.villagertradefinder.hall.Leveler.status.getString().contains("danger"), 20 * 30);
        TradeFinderGameTest.shot(ctx, "hall-12-danger");
        server.runCommand("kill @e[type=minecraft:zombie]");
        ctx.waitFor(mc -> com.villagertradefinder.hall.Leveler.state != com.villagertradefinder.hall.Leveler.State.UPKEEP
                || !com.villagertradefinder.hall.Leveler.isRunning(), 20 * 20);
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level stop"));
        server.runCommand("difficulty peaceful");
        ctx.waitTicks(10);
    }

    static KnownVillager fletcher() {
        for (KnownVillager v : VillagerMemory.all()) if (v.profession.equals("minecraft:fletcher")) return v;
        return null;
    }

    static Villager nearestFletcher(net.minecraft.client.Minecraft mc) {
        return mc.level.getEntitiesOfClass(Villager.class, new AABB(mc.player.blockPosition()).inflate(8),
                        v -> v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath().equals("fletcher")).orElse(false))
                .stream().findFirst().orElseThrow(() -> new AssertionError("No fletcher near the player"));
    }
}
