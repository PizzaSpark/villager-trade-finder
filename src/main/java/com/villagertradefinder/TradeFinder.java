package com.villagertradefinder;

import com.villagertradefinder.config.Settings;
import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.trade.TradeMatcher;
import com.villagertradefinder.util.Chat;
import com.villagertradefinder.hall.VillagerMemory;
import com.villagertradefinder.hall.Workstations;
import com.villagertradefinder.trade.TradeText;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * The reroll loop: talk to the villager, read its trades, and if nothing matches, break its
 * workstation, pick it back up (walking to it if it rolled away), place it again and repeat.
 * Works for any job: a librarian's lectern, a fletcher's fletching table, and so on.
 * Runs one step per tick from {@link #onTick()}.
 */
public final class TradeFinder {

    public static Step step = Step.OFF;
    public static Villager villager = null;
    public static BlockPos workstation = null;
    /** The workstation block and the item it drops, from when it was chosen. */
    private static Block stationBlock = Blocks.LECTERN;
    private static net.minecraft.world.item.Item stationItem = Items.LECTERN;

    /** One reroll: what the villager offered. */
    public record Roll(int number, List<Component> books, boolean matched) {}

    public static final Deque<Roll> history = new ArrayDeque<>();
    private static final int HISTORY_SIZE = 200;

    // Current search
    private static TradeMatcher.Criteria criteria = TradeMatcher.Criteria.list();
    public static int rerolls = 0;
    public static long startedAtMillis = 0;
    public static long pausedMillis = 0;
    private static long pauseStartedMillis = 0;
    private static Vec3 standPos = null;

    // The step in progress
    private static int delay = 0;
    private static int stateTicks = 0;
    private static int checkRetries = 0;
    private static int stationsBefore = 0;
    private static int placeAttempts = 0;
    private static int blockedTicks = 0;
    private static boolean placeSent = false;
    private static float lastHealth = -1;
    private static boolean warnedFarDrop = false;
    private static double bestDropDistance = Double.MAX_VALUE;
    private static int ticksSinceCloser = 0;

    // Pause
    private static Step pausedFrom = null;
    private static boolean pausedByPlayer = false;
    public static Component pauseReason = null;

    // Found trade, kept for the HUD and for locking it in
    public static Component lastFound = null;
    public static long lastFoundMillis = 0;
    private static Hit toLock = null;
    private static int lockStage = 0;
    private static net.minecraft.world.item.Item paidItem = Items.EMERALD;
    private static int paidBefore = 0;

    private TradeFinder() {}

    private static Settings settings() {
        return TradeFinderConfig.get().settings;
    }

    // ---------------------------------------------------------------- starting and stopping

    /** Searches for every enchantment ticked on the screen. */
    public static int startWithList() {
        TradeFinderConfig config = TradeFinderConfig.get();
        boolean somethingTicked = config.enchantments.values().stream().anyMatch(c -> c.wanted)
                || config.customEnchants.values().stream().anyMatch(c -> c.wanted);
        if (!somethingTicked) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.search.no-enchantments");
            return 0;
        }
        return start(TradeMatcher.Criteria.list(),
                Component.translatable("villager-trade-finder.chat.start.success-list"));
    }

    /** "/tf search <enchantment> [level] [price]": one enchantment, ignoring the ticked list. */
    public static int startFor(Enchantment enchantment, int minLevel, int priceCap) {
        int level = Math.min(minLevel, enchantment.getMaxLevel());
        Component what = Enchantment.getFullname(net.minecraft.core.Holder.direct(enchantment), level);
        return start(TradeMatcher.Criteria.book(enchantment, level, priceCap),
                Component.translatable("villager-trade-finder.chat.start.success-single", what, priceCap));
    }

    /** "/tf want <item> [price]" and the Villagers tab: reroll until any trade mentions the text. */
    public static int startForTrade(String text, int priceCap) {
        String want = text.trim().toLowerCase(java.util.Locale.ROOT);
        if (want.isEmpty()) return 0;
        return start(TradeMatcher.Criteria.trade(want, priceCap),
                Component.translatable("villager-trade-finder.chat.start.success-trade", text.trim()));
    }

    private static int start(TradeMatcher.Criteria newCriteria, Component startedMessage) {
        Minecraft mc = Minecraft.getInstance();
        if (villager == null || workstation == null || mc.player == null) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.start.not-selected");
            halt();
            return 0;
        }
        if (newCriteria.wantText() == null && !isLibrarian()) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.start.books-need-librarian", jobName(villager));
            return 0;
        }
        if (com.villagertradefinder.hall.Leveler.isRunning()) com.villagertradefinder.hall.Leveler.stop(null);
        if (!AutomationLock.claim()) return 0;
        criteria = newCriteria;
        rerolls = 0;
        history.clear();
        startedAtMillis = System.currentTimeMillis();
        pausedMillis = 0;
        standPos = mc.player.position();
        lastHealth = mc.player.getHealth();
        checkRetries = 0;
        warnedFarDrop = false;
        lastFound = null;
        enter(Step.TALK);
        Chat.say(startedMessage.copy().withStyle(ChatFormatting.GREEN));
        return 1;
    }

    /** Stops quietly. */
    public static void halt() {
        step = Step.OFF;
        if (!com.villagertradefinder.hall.Leveler.isRunning()) AutomationLock.release();
        pausedFrom = null;
        pausedByPlayer = false;
        pauseReason = null;
        toLock = null;
        Movement.stop();
        RotationTools.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) mc.gui.hud.setOverlayMessage(Component.literal(""), false);
    }

    /** Stops and says why in chat. */
    public static void halt(String reasonKey, Object... args) {
        halt();
        Chat.say(ChatFormatting.RED, reasonKey, args);
    }

    public static boolean isRunning() {
        return step != Step.OFF && step != Step.PICKING;
    }

    /** Pauses or resumes (the pause key and /tf pause). */
    public static void togglePause() {
        if (step == Step.PAUSED) {
            resume();
            Chat.say(ChatFormatting.GREEN, "villager-trade-finder.resumed");
        } else if (isRunning()) {
            pause(Component.translatable("villager-trade-finder.pause.manual"), false);
            Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.paused");
        }
    }

    private static void pause(Component reason, boolean byPlayerNearby) {
        if (step == Step.PAUSED) return;
        pausedFrom = step == Step.LISTEN ? Step.TALK : step;
        pausedByPlayer = byPlayerNearby;
        pauseReason = reason;
        pauseStartedMillis = System.currentTimeMillis();
        step = Step.PAUSED;
        Movement.stop();
    }

    private static void resume() {
        if (step != Step.PAUSED) return;
        pausedMillis += System.currentTimeMillis() - pauseStartedMillis;
        Step back = pausedFrom == null ? Step.TALK : pausedFrom;
        pausedFrom = null;
        pauseReason = null;
        pausedByPlayer = false;
        enter(back);
    }

    private static void enter(Step next) {
        if (next == Step.FETCH) {
            bestDropDistance = Double.MAX_VALUE;
            ticksSinceCloser = 0;
        }
        step = next;
        stateTicks = 0;
        placeSent = false;
    }

    // ---------------------------------------------------------------- choosing the villager

    private static final double LIBRARIAN_SEARCH_RADIUS = 16;

    /** Uses the workstation under the crosshair and whichever villager stands closest to it. */
    public static boolean pickNearest() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        if (!(mc.hitResult instanceof BlockHitResult aimed) || aimed.getType() == HitResult.Type.MISS
                || !Workstations.isWorkstation(mc.level.getBlockState(aimed.getBlockPos()))) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.pick.no-lectern");
            return false;
        }
        BlockPos at = aimed.getBlockPos();
        Vec3 middle = Vec3.atCenterOf(at);
        var state = mc.level.getBlockState(at);
        Optional<Villager> nearest = mc.level
                .getEntitiesOfClass(Villager.class, new AABB(at).inflate(LIBRARIAN_SEARCH_RADIUS), v -> Workstations.isJobSiteOf(v, state))
                .stream()
                .min(Comparator.comparingDouble(v -> v.distanceToSqr(middle)));
        if (nearest.isEmpty()) {
            Chat.say(ChatFormatting.RED, "villager-trade-finder.chat.pick.no-librarian");
            return false;
        }
        villager = nearest.get();
        useStation(at, state);
        Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.pick.done", jobName(villager), state.getBlock().getName());
        return true;
    }

    /** Starts picking by hand: the next villager and workstation you right-click are the ones used. */
    public static void pickByHand() {
        forget();
        step = Step.PICKING;
        Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.chat.pick.by-hand");
    }

    public static InteractionResult clickedEntity(Level level, InteractionHand hand, Entity clicked) {
        if (!pickingWith(level, hand) || !(clicked instanceof Villager v) || !Workstations.hasJob(v)) return InteractionResult.PASS;
        villager = v;
        Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.pick.got-villager", jobName(v));
        finishPickingIfReady();
        return InteractionResult.FAIL;
    }

    public static InteractionResult clickedBlock(Level level, InteractionHand hand, BlockHitResult hit) {
        var state = level.getBlockState(hit.getBlockPos());
        if (!pickingWith(level, hand) || !Workstations.isWorkstation(state)) return InteractionResult.PASS;
        useStation(hit.getBlockPos(), state);
        Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.pick.got-station", state.getBlock().getName());
        finishPickingIfReady();
        return InteractionResult.FAIL;
    }

    private static boolean pickingWith(Level level, InteractionHand hand) {
        return step == Step.PICKING && level.isClientSide() && hand == InteractionHand.MAIN_HAND;
    }

    private static void finishPickingIfReady() {
        if (villager != null && workstation != null) {
            step = Step.OFF;
            Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.pick.done", jobName(villager), stationBlock.getName());
        }
    }

    private static void useStation(BlockPos at, net.minecraft.world.level.block.state.BlockState state) {
        workstation = at;
        stationBlock = state.getBlock();
        stationItem = stationBlock.asItem();
    }

    public static Component jobName(Villager v) {
        return v.getVillagerData().profession().value().name();
    }

    /** True if the chosen villager is a librarian (the only job that sells enchanted books). */
    public static boolean isLibrarian() {
        return villager != null && villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN);
    }

    /** True while the chosen villager has the chosen workstation as its job. */
    private static boolean worksThere(Minecraft mc) {
        return Workstations.isJobSiteOf(villager, mc.level.getBlockState(workstation));
    }

    /** Leaving a world: stop, and drop the chosen villager and workstation. */
    public static void forget() {
        halt();
        villager = null;
        workstation = null;
    }

    /** The start/stop key. */
    public static void startOrStop() {
        if (isRunning()) stopByPlayer();
        else startWithList();
    }

    /** "/tf stop" and the start/stop key: stop, and say so. */
    public static void stopByPlayer() {
        if (com.villagertradefinder.hall.Leveler.isRunning()) com.villagertradefinder.hall.Leveler.stop(null);
        halt();
        Chat.say(ChatFormatting.GREEN, "villager-trade-finder.chat.stopped");
    }

    // ---------------------------------------------------------------- the loop

    public static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (step == Step.OFF) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) {
            halt();
            return;
        }
        if (step == Step.PICKING) {
            if (villager != null && workstation != null) step = Step.OFF;
            return;
        }
        if (villager == null || workstation == null) {
            halt("villager-trade-finder.chat.start.not-selected");
            return;
        }
        if (villager.isRemoved()) {
            halt("villager-trade-finder.stop.villager-gone");
            return;
        }
        if (!AutomationLock.held()) {
            halt("villager-trade-finder.chat.stopped");
            return;
        }
        if (!safetyChecks(mc, player)) return;
        if (step == Step.PAUSED) return;

        if (!settings().showHud) showActionBar();

        if (delay > 0) {
            delay--;
            return;
        }
        stateTicks++;

        switch (step) {
            case TALK -> tickCheck(mc, player);
            case LISTEN -> {
                if (stateTicks > 60) {
                    if (++checkRetries > 3) halt("villager-trade-finder.check.interact.failed");
                    else enter(Step.TALK);
                }
            }
            case BREAK_STATION -> tickBreak(mc, player);
            case FETCH -> tickCollect(mc, player);
            case WALK_BACK -> tickReturn(player);
            case PLACE_STATION -> tickPlace(mc, player);
            case BUY -> tickLock(mc, player);
            default -> { }
        }
    }

    /** Returns false if the search stopped. Also pauses/resumes for nearby players. */
    private static boolean safetyChecks(Minecraft mc, LocalPlayer player) {
        Settings s = settings();
        float health = player.getHealth();
        if (s.stopOnDamage && lastHealth >= 0 && health < lastHealth - 0.01f) {
            lastHealth = health;
            halt("villager-trade-finder.stop.damage");
            return false;
        }
        lastHealth = health;

        if (s.stopWhenHungry && player.getFoodData().getFoodLevel() <= 6 && !player.getAbilities().instabuild) {
            halt("villager-trade-finder.stop.hungry");
            return false;
        }

        if (s.pauseWhenPlayerNearby) {
            Player nearby = null;
            for (Player other : mc.level.players()) {
                if (other != player && !other.isSpectator() && other.distanceTo(player) <= s.playerNearbyRadius) {
                    nearby = other;
                    break;
                }
            }
            if (nearby != null && step != Step.PAUSED) {
                pause(Component.translatable("villager-trade-finder.pause.player", nearby.getName()), true);
            } else if (nearby == null && step == Step.PAUSED && pausedByPlayer) {
                resume();
            }
        } else if (step == Step.PAUSED && pausedByPlayer) {
            resume();
        }
        return true;
    }

    private static void tickCheck(Minecraft mc, LocalPlayer player) {
        if (!mc.level.getBlockState(workstation).is(stationBlock)) {
            // The workstation isn't there (someone broke it, or placing failed): place it again.
            stationsBefore = countWorkstations(player);
            enter(Step.PLACE_STATION);
            return;
        }
        if (!Workstations.hasJob(villager) || !worksThere(mc)) {
            // Waiting for the villager to take the workstation as its job again.
            if (stateTicks > 20 * 20) halt("villager-trade-finder.stop.no-profession");
            return;
        }
        Vec3 eyes = new Vec3(villager.getX(), villager.getY() + villager.getEyeHeight(Pose.STANDING), villager.getZ());
        if (!RotationTools.aim(eyes)) return;

        InteractionResult result = VillagerMemory.talkTo(villager);
        if (result.consumesAction()) {
            enter(Step.LISTEN);
        } else {
            halt("villager-trade-finder.check.interact.failed");
        }
    }

    /** Called (on the game thread) when the villager's trade list arrives. */
    public static void onOffers(List<MerchantOffer> offers, int villagerXp) {
        if (step != Step.LISTEN) return;
        checkRetries = 0;
        lastOffers = offers;
        if (criteria.wantText() != null) {
            onTradeOffers(offers, villagerXp);
            return;
        }
        TradeFinderConfig config = TradeFinderConfig.get();
        List<TradeMatcher.Seen> books = TradeMatcher.books(offers);

        // Remember plugin enchantments we haven't seen before.
        boolean learned = false;
        for (TradeMatcher.Seen book : books) {
            if (book.custom() && config.learnCustom(book.name(), book.level())) {
                learned = true;
                Chat.say(ChatFormatting.LIGHT_PURPLE,
                        "villager-trade-finder.learned-custom", book.name());
            }
        }
        if (learned) config.save();

        TradeMatcher.Seen match = TradeMatcher.match(books, criteria, config);
        List<Component> labels = new ArrayList<>();
        for (TradeMatcher.Seen book : books) labels.add(book.label());
        history.addFirst(new Roll(rerolls + 1, labels, match != null));
        while (history.size() > HISTORY_SIZE) history.removeLast();

        if (match != null) {
            found(new Hit(match.offerIndex(), match.label(), match.price()));
            return;
        }
        afterMiss(villagerXp);
    }

    private static List<MerchantOffer> lastOffers = List.of();

    /** Rerolling for any trade by item name ("/tf want", the Villagers tab). */
    private static void onTradeOffers(List<MerchantOffer> offers, int villagerXp) {
        String want = criteria.wantText();
        List<Component> labels = new ArrayList<>();
        Hit match = null;
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            String text = TradeText.of(offer);
            boolean hit = TradeText.mentions(offer, want) && emeraldPrice(offer) <= criteria.wantPrice();
            labels.add(Component.literal(text).withStyle(hit ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            if (hit && match == null) match = new Hit(i, Component.literal(text), emeraldPrice(offer));
        }
        history.addFirst(new Roll(rerolls + 1, labels, match != null));
        while (history.size() > HISTORY_SIZE) history.removeLast();
        if (match != null) {
            found(match);
            return;
        }
        afterMiss(villagerXp);
    }

    /** Emeralds the villager asks for (0 when it asks for items instead). */
    private static int emeraldPrice(MerchantOffer offer) {
        int price = 0;
        if (offer.getCostA().is(Items.EMERALD)) price += offer.getCostA().getCount();
        if (offer.getCostB().is(Items.EMERALD)) price += offer.getCostB().getCount();
        return price;
    }

    /** No match this time: break and place the workstation again, unless that can't help. */
    private static void afterMiss(int villagerXp) {
        if (villagerXp > 0) {
            halt("villager-trade-finder.stop.traded-with");
            return;
        }
        rerolls++;
        if (settings().maxAttempts > 0 && rerolls >= settings().maxAttempts) {
            halt("villager-trade-finder.stop.max-attempts", rerolls);
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        stationsBefore = player == null ? 0 : countWorkstations(player);
        enter(Step.BREAK_STATION);
        delay = settings().actionDelayTicks;
    }

    private static void tickBreak(Minecraft mc, LocalPlayer player) {
        Vec3 top = new Vec3(workstation.getX() + 0.5, workstation.getY() + 0.9, workstation.getZ() + 0.5);
        if (!mc.level.getBlockState(workstation).is(stationBlock)) {
            mc.gameMode.stopDestroyBlock();
            enter(Step.FETCH);
            return;
        }
        if (!RotationTools.aim(top)) return;

        Tools.Result tool = Tools.holdBestFor(mc.level.getBlockState(workstation), settings().saveTheAxe);
        if (tool == Tools.Result.NONE_SAFE) {
            halt("villager-trade-finder.break.axe.breaking");
            return;
        }
        if (tool == Tools.Result.SWAPPING) {
            delay = 2;
            return;
        }
        if (stateTicks > 20 * 15) {
            halt("villager-trade-finder.stop.cant-break");
            return;
        }
        player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        mc.gameMode.continueDestroyBlock(workstation, Direction.UP);
    }

    private static void tickCollect(Minecraft mc, LocalPlayer player) {
        if (countWorkstations(player) > stationsBefore) {
            Movement.stop();
            enter(movedAway(player) ? Step.WALK_BACK : Step.PLACE_STATION);
            return;
        }
        if (stateTicks < 8) return; // usually it flies into the inventory by itself

        ItemEntity drop = findDroppedStation(mc);
        Settings s = settings();
        if (drop == null || !s.collectLecterns) {
            if (stateTicks > 30) {
                Movement.stop();
                enter(movedAway(player) ? Step.WALK_BACK : Step.PLACE_STATION);
            }
            return;
        }
        if (drop.position().distanceTo(standPos) > s.maxCollectDistance) {
            if (!warnedFarDrop) {
                Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.collect.too-far");
                warnedFarDrop = true;
            }
            Movement.stop();
            enter(movedAway(player) ? Step.WALK_BACK : Step.PLACE_STATION);
            return;
        }
        // Give up if we stop getting closer (it landed behind a wall, e.g. in the villager's cell).
        double distance = player.position().distanceTo(drop.position());
        if (distance < bestDropDistance - 0.05) {
            bestDropDistance = distance;
            ticksSinceCloser = 0;
        } else if (++ticksSinceCloser > 30 || stateTicks > 20 * 10) {
            BlockPos at = drop.blockPosition();
            Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.collect.unreachable",
                    at.getX(), at.getY(), at.getZ());
            Movement.stop();
            enter(movedAway(player) ? Step.WALK_BACK : Step.PLACE_STATION);
            return;
        }
        Movement.walkTo(drop.position(), 0.4);
    }

    private static void tickReturn(LocalPlayer player) {
        if (Movement.walkTo(standPos, 0.35)) {
            enter(Step.PLACE_STATION);
            delay = settings().actionDelayTicks;
        } else if (stateTicks > 20 * 10) {
            halt("villager-trade-finder.stop.cant-return");
        }
    }

    private static boolean movedAway(LocalPlayer player) {
        return standPos != null && player.position().distanceTo(standPos) > 0.6;
    }

    private static ItemEntity findDroppedStation(Minecraft mc) {
        AABB area = new AABB(workstation).inflate(settings().maxCollectDistance + 2);
        return mc.level.getEntitiesOfClass(ItemEntity.class, area, e -> e.getItem().is(stationItem)).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(Vec3.atCenterOf(workstation))))
                .orElse(null);
    }

    private static void tickPlace(Minecraft mc, LocalPlayer player) {
        if (mc.level.getBlockState(workstation).is(stationBlock)) {
            placeAttempts = 0;
            enter(Step.TALK);
            delay = settings().actionDelayTicks;
            return;
        }
        // Something standing on the spot (often the villager itself): wait for it to step off.
        if (!mc.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(workstation), e -> e != player).isEmpty()) {
            placeSent = false;
            stateTicks = 0;
            if (++blockedTicks > 20 * 20) {
                blockedTicks = 0;
                halt("villager-trade-finder.stop.spot-blocked");
            }
            return;
        }
        blockedTicks = 0;
        if (placeSent) {
            // Give the server a moment to confirm, then try again.
            if (stateTicks > 10) {
                if (++placeAttempts >= 4) {
                    placeAttempts = 0;
                    halt("villager-trade-finder.stop.cant-place");
                    return;
                }
                placeSent = false;
                stateTicks = 0;
            }
            return;
        }
        if (countWorkstations(player) == 0) {
            halt("villager-trade-finder.stop.no-lecterns");
            return;
        }
        BlockPos below = workstation.below();
        Vec3 aimAt = new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5);
        if (!RotationTools.aim(aimAt)) return;

        if (!player.getOffhandItem().is(stationItem)) {
            moveStationToOffhand(player);
            delay = 2;
            return;
        }
        BlockHitResult hit = new BlockHitResult(aimAt, Direction.UP, below, false);
        mc.gameMode.useItemOn(player, InteractionHand.OFF_HAND, hit);
        player.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
        placeSent = true;
        stateTicks = 0;
    }

    /** Puts a workstation in the off hand, keeping the axe in the main hand. */
    private static void moveStationToOffhand(LocalPlayer player) {
        var inventory = player.getInventory();
        // In the hotbar: select it and swap hands, then switch back.
        int selected = inventory.getSelectedSlot();
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).is(stationItem)) {
                player.connection.send(new ServerboundSetCarriedItemPacket(i));
                player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
                player.connection.send(new ServerboundSetCarriedItemPacket(selected));
                return;
            }
        }
        // Elsewhere in the inventory: click it onto the off hand slot (45) in the inventory menu.
        if (player.containerMenu != player.inventoryMenu) return;
        var menu = player.inventoryMenu;
        for (int slot = 9; slot < 36; slot++) {
            if (inventory.getItem(slot).is(stationItem)) {
                Int2ObjectMap<HashedStack> none = new Int2ObjectOpenHashMap<>();
                boolean offhandFull = !player.getOffhandItem().isEmpty();
                send(player, menu.containerId, menu.getStateId(), slot, none);
                send(player, menu.containerId, menu.getStateId(), 45, none);
                if (offhandFull) send(player, menu.containerId, menu.getStateId(), slot, none);
                return;
            }
        }
    }

    private static void send(LocalPlayer player, int containerId, int stateId, int slot, Int2ObjectMap<HashedStack> changed) {
        player.connection.send(new ServerboundContainerClickPacket(containerId, stateId, (short) slot, (byte) 0,
                ContainerInput.PICKUP, changed, HashedStack.EMPTY));
    }

    public static int countWorkstations(Player player) {
        int count = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(stationItem)) count += stack.getCount();
        }
        return count;
    }

    /** True if the inventory holds both costs of the trade. */
    public static boolean canPay(Player player, MerchantOffer offer) {
        ItemStack a = offer.getCostA(), b = offer.getCostB();
        if (!b.isEmpty() && a.is(b.getItem())) return countItem(player, a.getItem()) >= a.getCount() + b.getCount();
        return countItem(player, a.getItem()) >= a.getCount() && (b.isEmpty() || countItem(player, b.getItem()) >= b.getCount());
    }

    public static int countItem(Player player, net.minecraft.world.item.Item item) {
        int count = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    // ---------------------------------------------------------------- found it

    /** The matching trade: where it is in the list, how to show it, and its emerald price. */
    public record Hit(int offerIndex, Component label, int price) {}

    private static void found(Hit match) {
        Minecraft mc = Minecraft.getInstance();
        int attempts = rerolls;
        Component rolls = Component.literal(String.valueOf(attempts)).withStyle(style -> style.withColor(0xcc1141));
        lastFound = (criteria.wantText() != null
                ? Component.translatable("villager-trade-finder.found-trade", match.label(), rolls)
                : Component.translatable("villager-trade-finder.found", match.label(), match.price(), rolls))
                .withStyle(ChatFormatting.GREEN);
        lastFoundMillis = System.currentTimeMillis();
        Chat.say(lastFound);

        if (settings().soundOnFound) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(SoundEvents.PLAYER_LEVELUP), 1.0f, 1.0f));
        }
        if (settings().toastOnFound) {
            Component body = criteria.wantText() != null ? match.label()
                    : match.label().copy().append(Component.translatable("villager-trade-finder.toast.price", match.price()));
            SystemToast.add(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                    Component.translatable("villager-trade-finder.toast.title"), body);
        }

        if (!settings().autoLockTrade) {
            halt();
            return;
        }
        LocalPlayer player = mc.player;
        MerchantOffer offer = match.offerIndex() < lastOffers.size() ? lastOffers.get(match.offerIndex()) : null;
        if (player == null || offer == null || !canPay(player, offer)) {
            halt();
            Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.lock.missing", offer == null ? "" : TradeText.costs(offer));
            return;
        }
        toLock = match;
        lockStage = 0;
        paidItem = offer.getCostA().getItem();
        paidBefore = countItem(player, paidItem);
        enter(Step.BUY);
        delay = 4;
    }

    private static void tickLock(Minecraft mc, LocalPlayer player) {
        switch (lockStage) {
            case 0 -> {
                // Open the trade screen for real this time (the packet hook lets it through while locking).
                Vec3 eyes = new Vec3(villager.getX(), villager.getY() + villager.getEyeHeight(Pose.STANDING), villager.getZ());
                if (!RotationTools.aim(eyes)) return;
                VillagerMemory.talkTo(villager);
                lockStage = 1;
                stateTicks = 0;
            }
            case 1 -> {
                if (mc.gui.screen() instanceof MerchantScreen && player.containerMenu instanceof MerchantMenu menu
                        && !menu.getOffers().isEmpty()) {
                    int index = toLock.offerIndex();
                    if (index >= menu.getOffers().size()) {
                        lockFailed(mc, player);
                        return;
                    }
                    menu.setSelectionHint(index);
                    menu.tryMoveItems(index);
                    player.connection.send(new ServerboundSelectTradePacket(index));
                    lockStage = 2;
                    stateTicks = 0;
                    delay = 3;
                } else if (stateTicks > 60) {
                    lockFailed(mc, player);
                }
            }
            case 2 -> {
                if (player.containerMenu instanceof MerchantMenu menu) {
                    mc.gameMode.handleContainerInput(menu.containerId, 2, 0, ContainerInput.QUICK_MOVE, player);
                }
                lockStage = 3;
                stateTicks = 0;
                delay = 5;
            }
            default -> {
                boolean bought = countItem(player, paidItem) < paidBefore;
                player.closeContainer();
                if (bought) {
                    Hit locked = toLock;
                    halt();
                    Chat.say(ChatFormatting.GREEN, "villager-trade-finder.lock.done", locked.label());
                } else if (stateTicks > 20) {
                    lockFailed(mc, player);
                }
            }
        }
    }

    private static void lockFailed(Minecraft mc, LocalPlayer player) {
        if (mc.gui.screen() instanceof MerchantScreen) player.closeContainer();
        halt();
        Chat.say(ChatFormatting.YELLOW, "villager-trade-finder.lock.failed");
    }

    // ---------------------------------------------------------------- status

    /** Short description of what the loop is doing right now. */
    public static Component statusText() {
        return switch (step) {
            case TALK, LISTEN -> Component.translatable("villager-trade-finder.status.check");
            case BREAK_STATION -> Component.translatable("villager-trade-finder.status.break", stationBlock.getName());
            case FETCH -> Component.translatable("villager-trade-finder.status.collect", stationBlock.getName());
            case WALK_BACK -> Component.translatable("villager-trade-finder.status.return");
            case PLACE_STATION -> Component.translatable("villager-trade-finder.status.place", stationBlock.getName());
            case BUY -> Component.translatable("villager-trade-finder.status.lock");
            case PAUSED -> pauseReason == null ? Component.translatable("villager-trade-finder.paused") : pauseReason;
            case PICKING -> Component.translatable("villager-trade-finder.actionbar.status.select-manual");
            case OFF -> Component.empty();
        };
    }

    public static long elapsedMillis() {
        if (startedAtMillis == 0) return 0;
        long paused = pausedMillis + (step == Step.PAUSED ? System.currentTimeMillis() - pauseStartedMillis : 0);
        return Math.max(0, System.currentTimeMillis() - startedAtMillis - paused);
    }

    private static void showActionBar() {
        Chat.actionBar(Component.empty().append(statusText()).append(" · ")
                .append(Component.translatable("villager-trade-finder.hud.rolls", rerolls))
                .withStyle(ChatFormatting.GRAY), false);
    }
}
