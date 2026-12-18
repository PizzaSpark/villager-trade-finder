package com.villagertradefinder.hall;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.villagertradefinder.TradeFinderClient;
import com.villagertradefinder.config.Profiles;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Remembers every villager with a job in each world or server you play on: where it stands,
 * its level, and the trades it offered last time its trade screen was open (yours or the
 * finder's). Villager trade tables aren't sent to players, so this is how the mod knows who
 * sells what. Saved per world in config/villager-trade-finder/villagers/.
 */
public final class VillagerMemory {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final double SCAN_RADIUS = 48;
    /** Offers belong to the villager you clicked if they arrive within this long. */
    private static final long TALK_WINDOW_MILLIS = 5000;

    private static final Map<String, KnownVillager> known = new LinkedHashMap<>();
    /** Villagers loaded near you right now, by UUID text, refreshed every second. */
    private static final Map<String, Villager> nearby = new LinkedHashMap<>();
    /** Of those, the ones you can see (labels only show for these). */
    private static final Map<String, Boolean> inSight = new LinkedHashMap<>();

    private static String placeKey;
    private static boolean dirty;
    private static int ticks;
    private static Villager talkingTo;
    private static long talkedAt;

    /** Text typed on the Villagers tab: matching villagers light up in the world. */
    public static String highlight = "";
    /** One villager picked on the Villagers tab, shown with a marker. */
    public static String picked;

    private VillagerMemory() {}

    // ---------------------------------------------------------------- reading what's remembered

    public static Collection<KnownVillager> all() {
        return known.values();
    }

    public static KnownVillager get(String id) {
        return known.get(id);
    }

    public static Villager loaded(String id) {
        return nearby.get(id);
    }

    public static boolean visible(String id) {
        return inSight.getOrDefault(id, false);
    }

    public static boolean matchesHighlight(KnownVillager v) {
        if (v.id.equals(picked)) return true;
        String text = highlight.trim().toLowerCase(Locale.ROOT);
        return !text.isEmpty() && (v.tradeMentioning(text) != null || professionName(v).toLowerCase(Locale.ROOT).contains(text));
    }

    public static String professionName(KnownVillager v) {
        String path = v.profession.substring(v.profession.indexOf(':') + 1);
        return net.minecraft.network.chat.Component.translatable("entity.minecraft.villager." + path).getString();
    }

    public static void forget(String id) {
        if (known.remove(id) != null) dirty = true;
        if (id.equals(picked)) picked = null;
    }

    // ---------------------------------------------------------------- learning

    /** Each client tick: once a second, note every villager with a job nearby. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null) return;
        if (placeKey == null) load();
        if (++ticks % 20 != 0) return;

        nearby.clear();
        inSight.clear();
        long now = System.currentTimeMillis();
        for (Villager villager : mc.level.getEntitiesOfClass(Villager.class, new AABB(me.blockPosition()).inflate(SCAN_RADIUS), VillagerMemory::hasJob)) {
            String id = villager.getUUID().toString();
            nearby.put(id, villager);
            inSight.put(id, me.hasLineOfSight(villager));
            KnownVillager v = known.computeIfAbsent(id, key -> {
                KnownVillager fresh = new KnownVillager();
                fresh.id = key;
                return fresh;
            });
            String profession = professionId(villager);
            if (!profession.equals(v.profession)) {
                // A new job means its old trades are gone (it lost the workstation before trading).
                v.profession = profession;
                v.trades = new ArrayList<>();
                v.tradesReadAt = 0;
            }
            v.level = villager.getVillagerData().level();
            v.x = villager.getBlockX();
            v.y = villager.getBlockY();
            v.z = villager.getBlockZ();
            v.seenAt = now;
            dirty = true;
        }
        if (dirty && ticks % 200 == 0) save();
    }

    /** Right-clicks a villager the way a player does (client hand swing plus the server packet). */
    public static net.minecraft.world.InteractionResult talkTo(Villager villager) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        talkingTo(villager);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var result = mc.gameMode.interact(me, villager, new net.minecraft.world.phys.EntityHitResult(villager), hand);
        me.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        me.connection.send(new net.minecraft.network.protocol.game.ServerboundInteractPacket(villager.getId(), hand, villager.getEyePosition(), false));
        return result;
    }

    /** You (or the finder) right-clicked this villager: the next trade list is its. */
    public static void talkingTo(Villager villager) {
        talkingTo = villager;
        talkedAt = System.currentTimeMillis();
    }

    /** A trade list arrived from the server. */
    public static void onOffers(List<MerchantOffer> offers, int level) {
        if (talkingTo == null || System.currentTimeMillis() - talkedAt > TALK_WINDOW_MILLIS || !hasJob(talkingTo)) return;
        String id = talkingTo.getUUID().toString();
        KnownVillager v = known.computeIfAbsent(id, key -> {
            KnownVillager fresh = new KnownVillager();
            fresh.id = key;
            return fresh;
        });
        v.profession = professionId(talkingTo);
        v.level = level > 0 ? level : talkingTo.getVillagerData().level();
        v.x = talkingTo.getBlockX();
        v.y = talkingTo.getBlockY();
        v.z = talkingTo.getBlockZ();
        v.seenAt = v.tradesReadAt = System.currentTimeMillis();
        v.trades = new ArrayList<>();
        for (MerchantOffer offer : offers) {
            v.trades.add(new KnownVillager.Trade(stack(offer.getCostA()),
                    offer.getCostB().isEmpty() ? null : stack(offer.getCostB()),
                    stack(offer.getResult()), offer.getUses(), offer.getMaxUses(), offer.getXp()));
        }
        save();
    }

    private static KnownVillager.Stack stack(ItemStack stack) {
        String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        StringJoiner enchantments = new StringJoiner(", ");
        for (Object2IntMap.Entry<Holder<Enchantment>> e : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
            enchantments.add(Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
        }
        String name = stack.getHoverName().getString() + (enchantments.length() == 0 ? "" : " (" + enchantments + ")");
        return new KnownVillager.Stack(item, stack.getCount(), name);
    }

    static boolean hasJob(Villager villager) {
        Holder<VillagerProfession> job = villager.getVillagerData().profession();
        return !job.is(VillagerProfession.NONE) && !job.is(VillagerProfession.NITWIT);
    }

    private static String professionId(Villager villager) {
        return villager.getVillagerData().profession().unwrapKey().map(k -> k.identifier().toString()).orElse("minecraft:none");
    }

    // ---------------------------------------------------------------- saving, one file per world

    private static Path file() {
        return placeFile("villagers");
    }

    /** This world's file for one kind of data, e.g. "villagers" or "storage". */
    public static Path placeFile(String kind) {
        String clean = placeKey.replaceAll("[^a-zA-Z0-9._-]", "_");
        return FabricLoader.getInstance().getConfigDir().resolve("villager-trade-finder/" + kind + "/" + clean + ".json");
    }

    /** Which world or server this is (null outside a world). */
    public static String placeKey() {
        return placeKey;
    }

    private static String currentPlace() {
        Minecraft mc = Minecraft.getInstance();
        String server = Profiles.serverKey();
        if (server != null) return "server-" + server;
        if (mc.getSingleplayerServer() != null) return "world-" + mc.getSingleplayerServer().getWorldData().getLevelName();
        return "unknown";
    }

    /** Joining a world: switch to its list. */
    public static void load() {
        known.clear();
        nearby.clear();
        inSight.clear();
        picked = null;
        placeKey = currentPlace();
        Path file = file();
        if (!Files.exists(file)) return;
        try {
            List<KnownVillager> list = GSON.fromJson(Files.readString(file), new TypeToken<List<KnownVillager>>() {}.getType());
            if (list != null) for (KnownVillager v : list) if (v.id != null && v.profession != null) known.put(v.id, v);
        } catch (IOException | JsonParseException e) {
            TradeFinderClient.LOG.error("Couldn't read {}", file, e);
        }
    }

    public static void save() {
        if (placeKey == null) return;
        dirty = false;
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(new ArrayList<>(known.values())));
        } catch (IOException e) {
            TradeFinderClient.LOG.error("Couldn't write {}", file, e);
        }
    }

    /** Leaving a world: save, and forget which world this was. */
    public static void leave() {
        save();
        Storage.forget();
        placeKey = null;
        known.clear();
        nearby.clear();
        inSight.clear();
        talkingTo = null;
    }

    /** For the game test: the remembered villager standing nearest the player, if any. */
    public static KnownVillager nearestToPlayer() {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return null;
        KnownVillager best = null;
        double bestDistance = Double.MAX_VALUE;
        for (KnownVillager v : known.values()) {
            double d = me.distanceToSqr(v.x + 0.5, v.y, v.z + 0.5);
            if (d < bestDistance) {
                bestDistance = d;
                best = v;
            }
        }
        return best;
    }
}
