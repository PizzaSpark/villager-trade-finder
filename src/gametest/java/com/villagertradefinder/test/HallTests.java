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
    private static final net.minecraft.core.BlockPos FULL_CHEST = new net.minecraft.core.BlockPos(-3, -60, 20);
    private static final net.minecraft.core.BlockPos EMPTY_CHEST = new net.minecraft.core.BlockPos(6, -60, 22);

    /**
     * Storing bought items with Baritone walking: the nearest storage chest is full, so they go to the next one.
     * Then both are full: the items stay and the player is told. Uses {@link FakeBaritone} (same API calls as Baritone).
     */
    @SuppressWarnings("unchecked")
    static void storeWithBaritone(ClientGameTestContext ctx, TestServerContext server) {
        server.runCommand("clear @a");
        server.runCommand("fill -5 -60 17 8 -57 24 minecraft:air");
        StringBuilder cobble = new StringBuilder();
        for (int i = 0; i < 27; i++) cobble.append(i == 0 ? "" : ",").append("{Slot:").append(i).append("b,id:\"minecraft:cobblestone\",count:64}");
        server.runCommand("setblock -3 -60 20 minecraft:chest{Items:[" + cobble + "]}");
        server.runCommand("setblock 6 -60 22 minecraft:chest");
        server.runCommand("give @a minecraft:arrow 40");
        ctx.waitTicks(5);
        java.lang.reflect.Field boughtField;
        try {
            boughtField = com.villagertradefinder.hall.Leveler.class.getDeclaredField("bought");
        } catch (NoSuchFieldException e) {
            throw new AssertionError(e);
        }
        boughtField.setAccessible(true);
        ctx.runOnClient(mc -> {
            com.villagertradefinder.hall.Storage.clearAll();
            for (var at : new net.minecraft.core.BlockPos[] { FULL_CHEST, EMPTY_CHEST }) {
                var c = new com.villagertradefinder.hall.Storage.Chest();
                c.x = at.getX(); c.y = at.getY(); c.z = at.getZ();
                com.villagertradefinder.hall.Storage.all().add(c);
            }
            com.villagertradefinder.config.TradeFinderConfig.get().settings.useBaritone = true;
            FakeBaritone.goals.clear();
            // A job nobody here has, so the run goes straight to putting away what was "bought".
            com.villagertradefinder.hall.Leveler.clearGoals();
            com.villagertradefinder.hall.Leveler.addGoal("minecraft:armorer", null);
            com.villagertradefinder.hall.Leveler.start();
            try {
                ((java.util.Set<net.minecraft.world.item.Item>) boughtField.get(null)).add(net.minecraft.world.item.Items.ARROW);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        ctx.waitFor(mc -> com.villagertradefinder.hall.Leveler.state == com.villagertradefinder.hall.Leveler.State.FETCH, 20 * 10);
        ctx.waitFor(mc -> !com.villagertradefinder.hall.Leveler.isRunning(), 20 * 90);
        ctx.waitTicks(10);
        TradeFinderGameTest.shot(ctx, "hall-16-stored-baritone");
        int arrowsLeft = ctx.computeOnClient(mc -> com.villagertradefinder.TradeFinder.countItem(mc.player, net.minecraft.world.item.Items.ARROW));
        int arrowsStored = server.computeOnServer(sv -> {
            var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) sv.overworld().getBlockEntity(EMPTY_CHEST);
            int n = 0;
            for (int i = 0; i < be.getContainerSize(); i++) if (be.getItem(i).is(net.minecraft.world.item.Items.ARROW)) n += be.getItem(i).getCount();
            return n;
        });
        String goals = ctx.computeOnClient(mc -> FakeBaritone.goals.stream().map(g -> g.pos.toShortString()).toList().toString());
        boolean fullMarked = ctx.computeOnClient(mc -> com.villagertradefinder.hall.Storage.at(FULL_CHEST).full);
        System.out.println("BARITONE goals " + goals + " arrowsLeft " + arrowsLeft + " stored " + arrowsStored + " fullMarked " + fullMarked);
        if (arrowsLeft != 0 || arrowsStored != 40) throw new AssertionError("Arrows not moved to the chest with room: left " + arrowsLeft + ", stored " + arrowsStored);
        if (!fullMarked) throw new AssertionError("Full chest not noted as full");
        if (!goals.contains(FULL_CHEST.toShortString()) || !goals.contains(EMPTY_CHEST.toShortString())) {
            throw new AssertionError("Baritone wasn't sent to both chests: " + goals);
        }

        // Both full now: the arrows stay in the inventory, and the player hears why.
        StringBuilder sticks = new StringBuilder();
        for (int i = 0; i < 27; i++) sticks.append(i == 0 ? "" : ",").append("{Slot:").append(i).append("b,id:\"minecraft:stick\",count:64}");
        server.runCommand("setblock 6 -60 22 minecraft:air");
        server.runCommand("setblock 6 -60 22 minecraft:chest{Items:[" + sticks + "]}");
        server.runCommand("give @a minecraft:arrow 40");
        ctx.waitTicks(5);
        ctx.runOnClient(mc -> {
            com.villagertradefinder.hall.Leveler.start();
            try {
                ((java.util.Set<net.minecraft.world.item.Item>) boughtField.get(null)).add(net.minecraft.world.item.Items.ARROW);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        ctx.waitFor(mc -> !com.villagertradefinder.hall.Leveler.isRunning(), 20 * 90);
        ctx.waitTicks(10);
        TradeFinderGameTest.shot(ctx, "hall-17-storage-full");
        int kept = ctx.computeOnClient(mc -> com.villagertradefinder.TradeFinder.countItem(mc.player, net.minecraft.world.item.Items.ARROW));
        if (kept != 40) throw new AssertionError("With every chest full, the arrows should stay: " + kept);

        ctx.runOnClient(mc -> {
            com.villagertradefinder.config.TradeFinderConfig.get().settings.useBaritone = false;
            com.villagertradefinder.hall.Leveler.clearGoals();
        });
    }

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
        if (!ctx.computeOnClient(mc -> "villager-trade-finder".equals(
                net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("pizzaspark:automation")))) {
            throw new AssertionError("Leveling runs without holding the shared automation lock");
        }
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
        // Keep it running for the next checks.
    }

    private static boolean levelerIn(net.minecraft.client.Minecraft mc, com.villagertradefinder.hall.Leveler.State state) {
        return com.villagertradefinder.hall.Leveler.state == state;
    }

    private static void setDanger(ClientGameTestContext ctx, String mode) {
        ctx.runOnClient(mc -> com.villagertradefinder.config.TradeFinderConfig.get().settings.dangerResponse = mode);
    }

    /** Sleeping at night, then the other danger modes: walk away, warn only, stop. Runs after {@link #upkeep}. */
    static void sleepAndDangerModes(ClientGameTestContext ctx, TestServerContext server) {
        // ---- sleep: a bed nearby, midnight, time allowed to pass so sleeping skips the night
        server.runCommand("difficulty peaceful");
        // In the open part of the hall area (the player may be anywhere after leveling), away from the villagers' cells.
        // Three beds: the two villagers may walk over and take some at night (their cells are open on one side).
        for (int[] at : new int[][] { { -1, 15 }, { 5, 15 }, { -1, 9 } }) {
            server.runCommand("setblock " + at[0] + " -60 " + at[1] + " minecraft:red_bed[facing=east,part=foot]");
            server.runCommand("setblock " + (at[0] + 1) + " -60 " + at[1] + " minecraft:red_bed[facing=east,part=head]");
        }
        server.runCommand("gamerule advance_time true");
        server.runCommand("time set midnight");
        ctx.waitFor(mc -> mc.player.isSleeping(), 20 * 40);
        ctx.waitTicks(20);
        TradeFinderGameTest.shot(ctx, "hall-13-sleeping");
        ctx.waitFor(mc -> !mc.player.isSleeping() && !mc.level.isDarkOutside(), 20 * 40);
        ctx.waitFor(mc -> !levelerIn(mc, com.villagertradefinder.hall.Leveler.State.UPKEEP), 20 * 10);
        server.runCommand("gamerule advance_time false");
        server.runCommand("time set noon");
        if (!ctx.computeOnClient(mc -> com.villagertradefinder.hall.Leveler.isRunning())) {
            throw new AssertionError("Leveling stopped after sleeping");
        }
        ctx.waitTicks(20);

        server.runCommand("difficulty easy");
        // ---- warn only: carries on with the zombie there
        setDanger(ctx, "WARN");
        server.runCommand("execute at @p run summon minecraft:zombie ~-2 ~ ~2 {NoAI:1b,PersistenceRequired:1b}");
        ctx.waitTicks(60);
        boolean warnedOnly = ctx.computeOnClient(mc -> com.villagertradefinder.hall.Leveler.isRunning()
                && !levelerIn(mc, com.villagertradefinder.hall.Leveler.State.UPKEEP));
        if (!warnedOnly) throw new AssertionError("WARN mode paused or stopped: " + ctx.computeOnClient(mc -> com.villagertradefinder.hall.Leveler.state));
        server.runCommand("kill @e[type=minecraft:zombie]");
        ctx.waitTicks(10);

        // ---- walk away: the player moves away from the zombie, then carries on when it's gone
        setDanger(ctx, "RETREAT");
        double[] before = ctx.computeOnClient(mc -> new double[] { mc.player.getX(), mc.player.getZ() });
        server.runCommand("execute at @p run summon minecraft:zombie ~-2 ~ ~2 {NoAI:1b,PersistenceRequired:1b}");
        ctx.waitFor(mc -> Math.hypot(mc.player.getX() - before[0], mc.player.getZ() - before[1]) > 2.0, 20 * 15);
        TradeFinderGameTest.shot(ctx, "hall-14-retreat");
        server.runCommand("kill @e[type=minecraft:zombie]");
        ctx.waitFor(mc -> !levelerIn(mc, com.villagertradefinder.hall.Leveler.State.UPKEEP), 20 * 30);

        // ---- stop: leveling ends
        setDanger(ctx, "STOP");
        server.runCommand("execute at @p run summon minecraft:zombie ~-2 ~ ~2 {NoAI:1b,PersistenceRequired:1b}");
        ctx.waitFor(mc -> !com.villagertradefinder.hall.Leveler.isRunning(), 20 * 10);
        server.runCommand("kill @e[type=minecraft:zombie]");

        setDanger(ctx, "PAUSE");
        server.runCommand("difficulty peaceful");
        ctx.waitTicks(10);

        // The shared lock: released after stopping, and while another of our mods holds it, nothing starts.
        var share = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare();
        if (ctx.computeOnClient(mc -> share.get("pizzaspark:automation")) != null) {
            throw new AssertionError("Automation lock not released after stopping");
        }
        ctx.runOnClient(mc -> share.put("pizzaspark:automation", "some-other-mod"));
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf level start"));
        ctx.waitTicks(10);
        TradeFinderGameTest.shot(ctx, "hall-15-lock-refused");
        boolean started = ctx.computeOnClient(mc -> com.villagertradefinder.hall.Leveler.isRunning());
        ctx.runOnClient(mc -> share.remove("pizzaspark:automation"));
        if (started) throw new AssertionError("Leveling started while another mod held the automation lock");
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
