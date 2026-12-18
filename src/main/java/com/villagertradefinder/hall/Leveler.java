package com.villagertradefinder.hall;

import com.villagertradefinder.Movement;
import com.villagertradefinder.RotationTools;
import com.villagertradefinder.TradeFinder;
import com.villagertradefinder.config.Settings;
import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.trade.TradeText;
import com.villagertradefinder.util.Chat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Levels villagers up by trading with them, one after another, until each offers the trade
 * you want (e.g. fletchers until one sells... buys tripwire hooks) or can't any more. Pays
 * with what's in your inventory and fetches the rest from the chests you marked as storage,
 * putting what it buys back there. Walks normally (or with Baritone), turns smoothly, one
 * action every few ticks. Between villagers it eats, sleeps at night and watches for mobs
 * (see {@link Upkeep}).
 */
public final class Leveler {

    /** One job to do: level every villager with this job until a trade mentions {@code until} (null: to master). */
    public record Goal(String profession, String until) {
        public String key() {
            return profession + "|" + (until == null ? "" : until);
        }

        public Component describe() {
            String job = profession.substring(profession.indexOf(':') + 1);
            Component name = Component.translatable("entity.minecraft.villager." + job);
            return until == null ? Component.translatable("villager-trade-finder.level.goal-master", name)
                    : Component.translatable("villager-trade-finder.level.goal-until", name, until);
        }
    }

    public enum State { OFF, CHOOSE, GO_TO, OPEN, TRADE, LEVEL_WAIT, FETCH, WAIT, UPKEEP }

    public static final List<Goal> goals = new ArrayList<>();
    public static State state = State.OFF;
    public static Component status = Component.empty();
    public static int tradesDone, villagersDone;

    private static final double TALK_REACH = 3.0;
    private static final long RESTOCK_WAIT_MILLIS = 5 * 60 * 1000;
    private static final long MISSING_WAIT_MILLIS = 3 * 60 * 1000;

    private static Goal goal;
    private static String current;
    private static int ticks, delay, tries, tradeStage, chosenOffer;
    private static boolean fetchedForThis, countPending, storedAtEnd;
    private static int usesBefore;
    private static ItemStack countedResult;
    /** Items we bought from villagers (results), to put away in storage. */
    private static final Set<Item> bought = new HashSet<>();
    /** Bought items we already said have no room in storage (said once per run). */
    private static final Set<Item> toldFull = new HashSet<>();

    // Fetching
    private static final Map<Item, Integer> shopping = new LinkedHashMap<>();
    private static final List<Storage.Chest> route = new ArrayList<>();
    private static int fetchStage;

    private Leveler() {}

    private static Settings settings() {
        return TradeFinderConfig.get().settings;
    }

    public static boolean paused;

    public static boolean isRunning() {
        return state != State.OFF;
    }

    public static void togglePause() {
        paused = !paused;
        Movement.stop();
        Upkeep.release();
        Chat.say(paused ? ChatFormatting.YELLOW : ChatFormatting.GREEN, paused ? "villager-trade-finder.paused" : "villager-trade-finder.resumed");
    }

    // ---------------------------------------------------------------- goals and starting

    /** Adds a goal (keeps order: earlier goals first, so "saddle last" means add it last). */
    public static void addGoal(String profession, String until) {
        String text = until == null || until.isBlank() ? null : until.trim().toLowerCase(Locale.ROOT);
        Goal g = new Goal(profession, text);
        goals.removeIf(existing -> existing.key().equals(g.key()));
        goals.add(g);
        Chat.say(Component.translatable("villager-trade-finder.level.goal-added", goals.size(), g.describe()).withStyle(ChatFormatting.GREEN));
    }

    public static void clearGoals() {
        goals.clear();
        Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.goals-cleared");
    }

    public static void listGoals() {
        if (goals.isEmpty()) {
            Chat.say(ChatFormatting.GRAY, "villager-trade-finder.level.no-goals");
            return;
        }
        for (int i = 0; i < goals.size(); i++) {
            Chat.say(Component.literal((i + 1) + ". ").withStyle(ChatFormatting.GRAY).append(goals.get(i).describe()));
        }
    }

    public static int start() {
        if (goals.isEmpty()) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.level.no-goals");
            return 0;
        }
        if (TradeFinder.isRunning()) TradeFinder.halt();
        if (!com.villagertradefinder.AutomationLock.claim()) return 0;
        tradesDone = 0;
        villagersDone = 0;
        paused = false;
        storedAtEnd = false;
        bought.clear();
        toldFull.clear();
        // Chests may have been emptied since: look again.
        for (Storage.Chest c : Storage.all()) c.full = false;
        Upkeep.reset();
        enter(State.CHOOSE);
        Chat.say(ChatFormatting.GREEN, "villager-trade-finder.level.started", goals.size());
        return 1;
    }

    public static void stop(String key, Object... args) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.gui.screen() != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        state = State.OFF;
        current = null;
        if (!TradeFinder.isRunning()) com.villagertradefinder.AutomationLock.release();
        Movement.stop();
        RotationTools.clear();
        Upkeep.release();
        if (key != null) Chat.say(ChatFormatting.YELLOW, key, args);
    }

    private static void enter(State next) {
        state = next;
        ticks = 0;
        tries = 0;
        tradeStage = 0;
        fetchStage = 0;
    }

    // ---------------------------------------------------------------- the loop

    public static void tick() {
        if (state == State.OFF) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null || mc.gameMode == null) {
            stop(null);
            return;
        }
        if (TradeFinder.isRunning()) {
            stop("villager-trade-finder.level.stopped-for-finder");
            return;
        }
        if (!com.villagertradefinder.AutomationLock.held()) {
            stop("villager-trade-finder.level.stopped");
            return;
        }
        if (paused) {
            status = Component.translatable("villager-trade-finder.paused");
            return;
        }
        // Eating, sleeping and danger come first, but never in the middle of a trade screen.
        boolean screenOpen = me.containerMenu != me.inventoryMenu;
        if (!screenOpen || state == State.UPKEEP) {
            Upkeep.Need need = Upkeep.check(me);
            if (need == Upkeep.Need.STOP) {
                stop(null);
                return;
            }
            if (need != Upkeep.Need.NONE) {
                if (state != State.UPKEEP) {
                    resumeState = state;
                    Movement.stop();
                    enter(State.UPKEEP);
                }
                status = Upkeep.status();
                Upkeep.tick(me);
                return;
            }
            if (state == State.UPKEEP) enter(resumeState == null || resumeState == State.OPEN || resumeState == State.TRADE ? State.GO_TO : resumeState);
        }
        if (delay > 0) {
            delay--;
            return;
        }
        ticks++;
        switch (state) {
            case CHOOSE -> choose(mc);
            case GO_TO -> goTo(mc, me);
            case OPEN -> open(mc, me);
            case TRADE -> trade(mc, me);
            case LEVEL_WAIT -> {
                if (ticks == 1) me.closeContainer();
                status = Component.translatable("villager-trade-finder.level.status.leveling");
                if (ticks > 70) enter(State.OPEN);
            }
            case FETCH -> fetch(mc, me);
            case WAIT -> {
                status = Component.translatable("villager-trade-finder.level.status.waiting");
                if (ticks % 100 == 0) enter(State.CHOOSE);
            }
            default -> { }
        }
    }

    private static State resumeState;

    // ---------------------------------------------------------------- choosing who's next

    private static void choose(Minecraft mc) {
        LocalPlayer me = mc.player;
        long now = System.currentTimeMillis();
        boolean someoneWaiting = false;
        for (Goal g : goals) {
            KnownVillager best = null;
            double bestDistance = Double.MAX_VALUE;
            for (KnownVillager v : VillagerMemory.all()) {
                if (!v.profession.equals(g.profession()) || g.key().equals(v.finishedFor)) continue;
                if (VillagerMemory.loaded(v.id) == null) continue;
                if (v.waitUntil > now) {
                    someoneWaiting = true;
                    continue;
                }
                double d = me.distanceToSqr(v.x + 0.5, v.y, v.z + 0.5);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = v;
                }
            }
            if (best != null) {
                goal = g;
                current = best.id;
                fetchedForThis = false;
                enter(State.GO_TO);
                return;
            }
        }
        if (someoneWaiting) {
            enter(State.WAIT);
            return;
        }
        // Before finishing, put away what was bought.
        if (!storedAtEnd && settings().storeBought && planFetch(me, Map.of())) {
            storedAtEnd = true;
            current = null;
            return;
        }
        stop("villager-trade-finder.level.all-done", villagersDone, tradesDone);
    }

    private static KnownVillager known() {
        return current == null ? null : VillagerMemory.get(current);
    }

    private static void skip(String noteKey, long waitMillis, boolean finished, Object... args) {
        KnownVillager v = known();
        if (v != null) {
            v.note = Component.translatable(noteKey, args).getString();
            if (finished) v.finishedFor = goal.key();
            v.waitUntil = waitMillis > 0 ? System.currentTimeMillis() + waitMillis : 0;
            VillagerMemory.save();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        Movement.stop();
        current = null;
        enter(State.CHOOSE);
        delay = 10;
    }

    // ---------------------------------------------------------------- walking over and opening

    private static void goTo(Minecraft mc, LocalPlayer me) {
        Villager villager = VillagerMemory.loaded(current);
        if (villager == null) {
            skip("villager-trade-finder.level.note.gone", MISSING_WAIT_MILLIS, false);
            return;
        }
        status = Component.translatable("villager-trade-finder.level.status.walking", villager.getVillagerData().profession().value().name());
        boolean close = me.getEyePosition().distanceTo(villager.getEyePosition()) <= TALK_REACH && me.hasLineOfSight(villager);
        if (close || Movement.walkTo(villager.position(), 2.0)) {
            Movement.stop();
            if (me.getEyePosition().distanceTo(villager.getEyePosition()) <= TALK_REACH + 0.5) {
                enter(State.OPEN);
                return;
            }
        }
        if (ticks > 20 * 25) skip("villager-trade-finder.level.note.unreachable", MISSING_WAIT_MILLIS, false);
    }

    private static void open(Minecraft mc, LocalPlayer me) {
        Villager villager = VillagerMemory.loaded(current);
        if (villager == null) {
            skip("villager-trade-finder.level.note.gone", MISSING_WAIT_MILLIS, false);
            return;
        }
        status = Component.translatable("villager-trade-finder.level.status.talking", villager.getVillagerData().profession().value().name());
        if (me.containerMenu instanceof MerchantMenu menu && !menu.getOffers().isEmpty()) {
            enter(State.TRADE);
            delay = 4;
            return;
        }
        if (tries == 0 || ticks > 60) {
            if (!RotationTools.aim(villager.getEyePosition())) return;
            if (++tries > 3) {
                skip("villager-trade-finder.level.note.wont-trade", MISSING_WAIT_MILLIS, false);
                return;
            }
            VillagerMemory.talkTo(villager);
            ticks = 1;
        }
    }

    // ---------------------------------------------------------------- trading

    private static void trade(Minecraft mc, LocalPlayer me) {
        if (!(me.containerMenu instanceof MerchantMenu menu) || !(mc.gui.screen() instanceof MerchantScreen)) {
            enter(State.OPEN);
            return;
        }
        KnownVillager v = known();
        MerchantOffers offers = menu.getOffers();
        int level = Math.max(1, menu.getTraderLevel());
        Component job = Component.translatable("entity.minecraft.villager." + goal.profession().substring(goal.profession().indexOf(':') + 1));
        status = Component.translatable("villager-trade-finder.level.status.trading", job, Component.translatable("merchant.level." + Math.min(level, 5)));

        if (tradeStage == 1) {
            // Selected a trade a moment ago: take the result (shift-click trades as many times as it can).
            if (chosenOffer < menu.getOffers().size()) {
                countedResult = menu.getOffers().get(chosenOffer).getResult().copy();
                usesBefore = TradeFinder.countItem(me, countedResult.getItem());
            }
            mc.gameMode.handleContainerInput(menu.containerId, 2, 0, ContainerInput.QUICK_MOVE, me);
            countPending = true;
            fetchedForThis = false;
            tradeStage = 0;
            delay = tradeDelay();
            return;
        }

        // Count how many trades the last shift-click made (it trades as often as it can).
        if (countPending) {
            countPending = false;
            if (countedResult != null && !countedResult.isEmpty()) {
                int gained = TradeFinder.countItem(me, countedResult.getItem()) - usesBefore;
                tradesDone += Math.max(1, gained / Math.max(1, countedResult.getCount()));
            }
        }

        // Reached the goal?
        if (goal.until() != null) {
            for (MerchantOffer offer : offers) {
                if (TradeText.mentions(offer, goal.until())) {
                    villagersDone++;
                    Chat.say(Component.translatable("villager-trade-finder.level.found", job, TradeText.of(offer)).withStyle(ChatFormatting.GREEN));
                    skip("villager-trade-finder.level.note.has", 0, true, TradeText.of(offer));
                    return;
                }
            }
            int lastLevel = lastLevelFor(goal);
            if (level >= lastLevel) {
                Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.missed", job, goal.until());
                skip("villager-trade-finder.level.note.no", 0, true, goal.until());
                return;
            }
        } else if (level >= 5) {
            villagersDone++;
            skip("villager-trade-finder.level.note.master", 0, true);
            return;
        }

        // Ready to level up: close the screen and let it (villagers level up shortly after you stop trading).
        if (level < 5 && menu.getTraderXp() >= VillagerData.getMaxXpPerLevel(level)) {
            enter(State.LEVEL_WAIT);
            return;
        }

        // The best trade we can pay for now.
        int best = -1;
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            if (offer.isOutOfStock() || offer.getXp() <= 0 || !TradeFinder.canPay(me, offer)) continue;
            if (best < 0 || score(offer) > score(offers.get(best))) best = i;
        }
        if (best >= 0) {
            if (inventoryAlmostFull(me) && !Storage.all().isEmpty() && !bought.isEmpty()) {
                // Put things away first.
                planFetch(me, Map.of());
                return;
            }
            MerchantOffer offer = offers.get(best);
            if (!offer.getResult().is(Items.EMERALD)) bought.add(offer.getResult().getItem());
            chosenOffer = best;
            menu.setSelectionHint(best);
            menu.tryMoveItems(best);
            me.connection.send(new ServerboundSelectTradePacket(best));
            tradeStage = 1;
            delay = tradeDelay();
            return;
        }

        // Nothing payable. Out of stock everywhere: come back after a restock.
        boolean anyInStock = false;
        for (MerchantOffer offer : offers) if (!offer.isOutOfStock() && offer.getXp() > 0) anyInStock = true;
        if (!anyInStock) {
            if (menu.getTraderXp() > 0 && level < 5 && menu.getTraderXp() >= VillagerData.getMaxXpPerLevel(level)) {
                enter(State.LEVEL_WAIT);
                return;
            }
            skip("villager-trade-finder.level.note.restock", RESTOCK_WAIT_MILLIS, false);
            return;
        }

        // Fetch what the trades need from storage (once per visit).
        Map<Item, Integer> need = shoppingList(me, offers);
        if (!fetchedForThis && !need.isEmpty() && planFetch(me, need)) {
            fetchedForThis = true;
            return;
        }
        String missing = describeMissing(me, offers);
        Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.needs", job, missing);
        skip("villager-trade-finder.level.note.needs", MISSING_WAIT_MILLIS, false, missing);
    }

    private static int lastLevelFor(Goal g) {
        Item item = Storage.findItem(g.until());
        return item == null ? 5 : TradeLevels.lastLevelFor(g.profession(), Storage.id(item));
    }

    /** Prefer trades that give more villager XP; among equals, selling to the villager (it pays us emeralds). */
    private static double score(MerchantOffer offer) {
        return offer.getXp() + (offer.getResult().is(Items.EMERALD) ? 0.5 : 0);
    }

    private static int tradeDelay() {
        return Math.max(3, settings().actionDelayTicks);
    }

    // ---------------------------------------------------------------- what to fetch

    /** Items (and how many) we'd need to use up the villager's remaining trades. */
    private static Map<Item, Integer> shoppingList(LocalPlayer me, List<MerchantOffer> offers) {
        Map<Item, Integer> need = new LinkedHashMap<>();
        for (MerchantOffer offer : offers) {
            if (offer.isOutOfStock() || offer.getXp() <= 0) continue;
            int uses = offer.getMaxUses() - offer.getUses();
            addNeed(need, offer.getCostA(), uses);
            if (!offer.getCostB().isEmpty()) addNeed(need, offer.getCostB(), uses);
        }
        need.replaceAll((item, count) -> Math.max(0, Math.min(count, 64 * 4) - TradeFinder.countItem(me, item)));
        need.values().removeIf(count -> count <= 0);
        return need;
    }

    private static void addNeed(Map<Item, Integer> need, ItemStack cost, int uses) {
        if (cost.isEmpty() || !cost.getComponentsPatch().isEmpty()) return;
        need.merge(cost.getItem(), cost.getCount() * uses, Integer::sum);
    }

    private static String describeMissing(LocalPlayer me, List<MerchantOffer> offers) {
        Set<String> names = new java.util.LinkedHashSet<>();
        for (MerchantOffer offer : offers) {
            if (offer.isOutOfStock() || offer.getXp() <= 0) continue;
            for (ItemStack cost : new ItemStack[] { offer.getCostA(), offer.getCostB() }) {
                if (!cost.isEmpty() && TradeFinder.countItem(me, cost.getItem()) < cost.getCount()) names.add(cost.getHoverName().getString());
            }
        }
        return String.join(", ", names);
    }

    private static boolean inventoryAlmostFull(LocalPlayer me) {
        int free = 0;
        for (int i = 0; i < 36; i++) if (me.getInventory().getItem(i).isEmpty()) free++;
        return free < 3;
    }

    /** Plans a trip to storage: chests that may hold what's needed, plus chests to put bought things in. */
    private static boolean planFetch(LocalPlayer me, Map<Item, Integer> need) {
        shopping.clear();
        shopping.putAll(need);
        route.clear();
        Vec3 from = me.position();
        for (Item item : need.keySet()) {
            for (Storage.Chest c : Storage.placesFor(item, from)) if (!route.contains(c)) route.add(c);
        }
        if (settings().storeBought) {
            for (Item item : bought) {
                if (TradeFinder.countItem(me, item) == 0) continue;
                Storage.Chest c = Storage.placeToStore(item, from);
                if (c != null && !route.contains(c)) route.add(c);
            }
        }
        if (route.isEmpty()) return false;
        // Visit them in a sensible order: nearest first, then the nearest to that, and so on.
        List<Storage.Chest> ordered = new ArrayList<>();
        Vec3 at = from;
        while (!route.isEmpty()) {
            Vec3 here = at;
            Storage.Chest next = route.stream().min(Comparator.comparingDouble(c -> here.distanceToSqr(c.x + 0.5, c.y, c.z + 0.5))).get();
            route.remove(next);
            ordered.add(next);
            at = new Vec3(next.x + 0.5, next.y, next.z + 0.5);
        }
        route.addAll(ordered);
        if (me.containerMenu != me.inventoryMenu) me.closeContainer();
        enter(State.FETCH);
        return true;
    }

    // ---------------------------------------------------------------- at the chests

    private static void fetch(Minecraft mc, LocalPlayer me) {
        if (route.isEmpty()) {
            if (me.containerMenu != me.inventoryMenu) me.closeContainer();
            enter(current == null ? State.CHOOSE : State.GO_TO);
            return;
        }
        Storage.Chest chest = route.getFirst();
        BlockPos pos = chest.pos();
        Vec3 middle = Vec3.atCenterOf(pos);
        status = Component.translatable("villager-trade-finder.level.status.storage", pos.getX(), pos.getY(), pos.getZ());
        switch (fetchStage) {
            case 0 -> {
                // Walk within reach.
                if (me.getEyePosition().distanceTo(middle) <= 4.0 || Movement.walkTo(middle, 2.5)) {
                    Movement.stop();
                    fetchStage = 1;
                    ticks = 0;
                } else if (ticks > 20 * 30) {
                    Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.chest-unreachable", pos.getX(), pos.getY(), pos.getZ());
                    route.removeFirst();
                    ticks = 0;
                }
            }
            case 1 -> {
                if (!(mc.level.getBlockEntity(pos) instanceof net.minecraft.world.Container)) {
                    Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.chest-gone", pos.getX(), pos.getY(), pos.getZ());
                    Storage.all().remove(chest);
                    Storage.save();
                    route.removeFirst();
                    fetchStage = 0;
                    return;
                }
                if (!RotationTools.aim(middle)) return;
                mc.gameMode.useItemOn(me, InteractionHand.MAIN_HAND, new BlockHitResult(middle, Direction.UP, pos, false));
                me.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
                fetchStage = 2;
                ticks = 0;
            }
            case 2 -> {
                if (me.containerMenu != me.inventoryMenu && !(me.containerMenu instanceof MerchantMenu)) {
                    if (ticks < 4) return; // let the contents arrive
                    Storage.noteContents(chest, chestStacks(me.containerMenu, me));
                    fetchStage = 3;
                    ticks = 0;
                } else if (ticks > 40) {
                    Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.chest-wont-open", pos.getX(), pos.getY(), pos.getZ());
                    route.removeFirst();
                    fetchStage = 0;
                }
            }
            case 3 -> {
                // One click every few ticks: first put bought things away, then take what's needed.
                AbstractContainerMenu menu = me.containerMenu;
                if (menu == me.inventoryMenu) {
                    fetchStage = 1;
                    return;
                }
                if (ticks % tradeDelay() != 0) return;
                Slot slot = nextSlotToMove(menu, me, chest);
                if (slot != null) {
                    if (!(slot.container instanceof Inventory)) {
                        Item item = slot.getItem().getItem();
                        shopping.computeIfPresent(item, (k, n) -> n - slot.getItem().getCount() <= 0 ? null : n - slot.getItem().getCount());
                    }
                    mc.gameMode.handleContainerInput(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE, me);
                    return;
                }
                Storage.noteContents(chest, chestStacks(menu, me));
                me.closeContainer();
                route.removeFirst();
                if (chest.full) rerouteStoring(me);
                // Skip chests that can't help any more.
                route.removeIf(c -> !worthVisiting(c, me));
                fetchStage = 0;
                ticks = 0;
                delay = 5;
            }
            default -> { }
        }
    }

    /** The chest we were storing in is full: send what's left to the next chest that takes it, or say there's no room. */
    private static void rerouteStoring(LocalPlayer me) {
        if (!settings().storeBought) return;
        for (Item item : bought) {
            if (TradeFinder.countItem(me, item) == 0) continue;
            Storage.Chest next = Storage.placeToStore(item, me.position());
            if (next != null) {
                if (!route.contains(next)) route.add(next);
            } else if (toldFull.add(item)) {
                Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.level.storage-full", new ItemStack(item).getHoverName());
            }
        }
    }

    private static boolean worthVisiting(Storage.Chest c, LocalPlayer me) {
        for (Item item : shopping.keySet()) if (c.mightHave(item)) return true;
        if (settings().storeBought) for (Item item : bought) if (TradeFinder.countItem(me, item) > 0 && Storage.placeToStore(item, me.position()) == c) return true;
        return false;
    }

    private static Slot nextSlotToMove(AbstractContainerMenu menu, LocalPlayer me, Storage.Chest chest) {
        boolean chestHasRoom = false;
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory) && !s.hasItem()) chestHasRoom = true;
        if (settings().storeBought && chestHasRoom) {
            for (Slot s : menu.slots) {
                if (!(s.container instanceof Inventory) || !s.hasItem()) continue;
                Item item = s.getItem().getItem();
                if (bought.contains(item) && !shopping.containsKey(item) && Storage.placeToStore(item, me.position()) == chest) return s;
            }
        }
        if (inventoryAlmostFull(me)) return null;
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory || !s.hasItem()) continue;
            if (shopping.containsKey(s.getItem().getItem())) return s;
        }
        return null;
    }

    private static List<ItemStack> chestStacks(AbstractContainerMenu menu, LocalPlayer me) {
        List<ItemStack> stacks = new ArrayList<>();
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) stacks.add(s.getItem());
        return stacks;
    }
}
