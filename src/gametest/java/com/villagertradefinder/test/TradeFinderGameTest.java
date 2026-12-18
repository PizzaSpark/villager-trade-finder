package com.villagertradefinder.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.terraformersmc.modmenu.ModMenu;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.villagertradefinder.TradeFinder;
import com.villagertradefinder.Step;
import com.villagertradefinder.TradeFinderClient;
import com.villagertradefinder.config.CustomEnchant;
import com.villagertradefinder.config.Profiles;
import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.screens.EnchantmentList;
import com.villagertradefinder.screens.TradeFinderScreen;
import com.villagertradefinder.screens.UnsavedChangesScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;

/**
 * Works the mod like a player in a real game: Mod Menu, every tab of the screen, the
 * unsaved-changes prompt, and a real reroll search against a librarian that ends by locking
 * in the trade. Screenshots end up in build/run/clientGameTest/screenshots.
 */
public class TradeFinderGameTest implements FabricClientGameTest {

    private static final int LECTERNS_GIVEN = 8;

    /**
     * Set TRADEFINDER_GALLERY=1 to shoot Modrinth gallery images: build.gradle starts the game at
     * 1280x720, GUI scale goes to 2, and shots get "gallery-" names.
     */
    private static final boolean GALLERY = System.getenv("TRADEFINDER_GALLERY") != null;

    static void shot(ClientGameTestContext ctx, String name) {
        ctx.takeScreenshot((GALLERY ? "gallery-" : "") + name);
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        if (GALLERY) {
            ctx.runOnClient(mc -> mc.options.guiScale().set(2));
            ctx.waitTicks(5);
        }
        // 0. Mod Menu lists the mod and "Configure" opens our screen (on the title screen, no world).
        ctx.setScreen(() -> ModMenuApi.createModsScreen(null));
        ctx.waitTicks(10);
        ctx.getInput().typeChars("villager");
        ctx.waitTicks(10);
        shot(ctx, "trade-finder-0a-modmenu");
        if (!ctx.computeOnClient(mc -> ModMenu.hasConfigScreen("villager-trade-finder"))) {
            throw new AssertionError("Mod Menu does not see our screen");
        }
        ctx.setScreen(() -> ModMenu.getConfigScreen("villager-trade-finder", ModMenuApi.createModsScreen(null)));
        ctx.waitTicks(5);
        if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof TradeFinderScreen)) {
            throw new AssertionError("Configure did not open the trade finder screen");
        }
        shot(ctx, "trade-finder-0b-no-world");
        ctx.setScreen(() -> null);

        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            TestServerContext server = sp.getServer();
            ctx.waitTicks(40);
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("gamerule advance_time false");
            server.runCommand("difficulty peaceful");

            screens(ctx);
            search(ctx, server);
            HallTests.memoryAndLabels(ctx, server);
            HallTests.rerollFletcher(ctx, server);
            HallTests.levelFletcher(ctx, server);
            HallTests.fletcherToMaster(ctx);
            HallTests.storeWithBaritone(ctx, server);
            HallTests.upkeep(ctx, server);
            HallTests.sleepAndDangerModes(ctx, server);
        }
    }

    // ------------------------------------------------------------------ the screens

    private static void screens(ClientGameTestContext ctx) {
        // Start from a known state: Mending and Efficiency ticked, a plugin enchant learned, everything saved.
        ctx.runOnClient(mc -> {
            TradeFinderConfig config = TradeFinderConfig.get();
            if (config.enchantments.isEmpty()) throw new AssertionError("Config has no enchantments after joining");
            config.settings.autoSaveOnClose = false;
            config.enchantments.forEach((enchantment, option) -> {
                String name = enchantment.description().getString();
                option.wanted = name.equals("Mending") || name.equals("Efficiency");
                option.minLevel = enchantment.getMaxLevel();
                option.priceCap = name.equals("Mending") ? 20 : 64;
            });
            config.customEnchants.clear();
            config.learnCustom("Lifesteal", 3);
            config.save();
            Profiles.delete("Tools");
        });

        ctx.setScreen(() -> new TradeFinderScreen(null));
        ctx.waitTicks(10);
        shot(ctx, "trade-finder-1-enchantments");

        // Search for "pick": everything that goes on a pickaxe.
        click(ctx, 20, 38);
        ctx.getInput().typeChars("pick");
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-2-search-pick");
        clearSearch(ctx);

        // A name that isn't in the list offers to search for it as a server enchantment.
        ctx.getInput().typeChars("Telepathy");
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-3-add-custom");
        clickWidget(ctx, "Add \"Telepathy\" as a server enchantment");
        ctx.waitTicks(3);
        shot(ctx, "trade-finder-3b-custom-added");
        clearSearch(ctx);

        // Server filter: datapack and plugin enchantments.
        clickWidget(ctx, "Server");
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-4-server-filter");

        // Recommended filter, then hover the first row for the tooltip, and tick it.
        clickWidget(ctx, "★ Recommended");
        ctx.waitTicks(5);
        int[] firstRow = ctx.computeOnClient(mc -> {
            EnchantmentList list = findList(mc.gui.screen());
            return new int[] { list.nameColumnX() + 10, list.getRowTop(0) + EnchantmentList.ROW_HEIGHT / 2 };
        });
        moveTo(ctx, firstRow[0], firstRow[1]);
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-5-tooltip");
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(3);

        // Settings tab, top and scrolled to the bottom.
        clickWidget(ctx, "Settings");
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-6-settings");
        moveTo(ctx, 200, 120);
        ctx.getInput().scroll(-30);
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-7-settings-bottom");

        // Profiles: save the current picks as "Tools", copy, then paste back.
        clickWidget(ctx, "Profiles");
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-8-profiles-empty");
        int[] nameBox = ctx.computeOnClient(mc -> {
            for (GuiEventListener child : mc.gui.screen().children()) {
                if (child instanceof EditBox box) return new int[] { box.getX() + 5, box.getY() + 5 };
            }
            throw new AssertionError("No name box on the Profiles tab");
        });
        click(ctx, nameBox[0], nameBox[1]);
        ctx.getInput().typeChars("Tools");
        clickWidget(ctx, "Save");
        ctx.waitTicks(3);
        clickWidget(ctx, "Copy");
        ctx.waitTicks(3);
        String clipboard = ctx.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
        Profiles.Profile copied = Profiles.fromJson(clipboard);
        if (copied == null || copied.enabledCount() < 3) {
            throw new AssertionError("Copy didn't put a profile with the picked enchantments on the clipboard: " + clipboard);
        }
        if (!Profiles.list().contains("Tools")) throw new AssertionError("Profile Tools wasn't saved");
        clickWidget(ctx, "Paste");
        ctx.waitTicks(3);
        shot(ctx, "trade-finder-9-profiles");

        // History tab (empty until a search runs).
        clickWidget(ctx, "History");
        ctx.waitTicks(3);
        shot(ctx, "trade-finder-10-history-empty");

        // Esc with unsaved changes asks first; Keep editing goes back, Save keeps it open, X closes.
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.waitForScreen(UnsavedChangesScreen.class);
        shot(ctx, "trade-finder-11-unsaved-prompt");
        clickWidget(ctx, "Keep editing");
        ctx.waitForScreen(TradeFinderScreen.class);
        clickWidget(ctx, "Save");
        ctx.waitTicks(2);
        if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof TradeFinderScreen)) {
            throw new AssertionError("Save should keep the screen open");
        }
        clickWidget(ctx, "×");
        ctx.waitTicks(5);
        if (!ctx.computeOnClient(mc -> mc.gui.screen() == null)) {
            throw new AssertionError("X should close the screen after saving, without asking");
        }
        boolean telepathySaved = ctx.computeOnClient(mc ->
                TradeFinderConfig.get().customEnchants.containsKey(CustomEnchant.keyOf("Telepathy")));
        if (!telepathySaved) throw new AssertionError("The added server enchantment wasn't saved");
    }

    // ------------------------------------------------------------------ a real search

    private static void search(ClientGameTestContext ctx, TestServerContext server) {
        // A lectern two blocks east, a villager boxed in next to it, and an axe, lecterns, emeralds and books.
        server.runCommand("gamemode survival @a");
        server.runCommand("execute at @p run fill ~-3 ~ ~-3 ~6 ~3 ~3 minecraft:air");
        server.runCommand("execute at @p run fill ~-3 ~-1 ~-3 ~6 ~-1 ~3 minecraft:stone");
        server.runCommand("execute at @p run setblock ~2 ~ ~ minecraft:lectern");
        server.runCommand("execute at @p run setblock ~2 ~1 ~ minecraft:glass");
        server.runCommand("execute at @p run fill ~4 ~ ~-1 ~4 ~2 ~1 minecraft:glass");
        server.runCommand("execute at @p run fill ~3 ~ ~-1 ~3 ~2 ~-1 minecraft:glass");
        server.runCommand("execute at @p run fill ~3 ~ ~1 ~3 ~2 ~1 minecraft:glass");
        server.runCommand("execute at @p run setblock ~3 ~2 ~ minecraft:glass");
        server.runCommand("execute at @p run summon minecraft:villager ~3 ~ ~");
        server.runCommand("clear @a");
        server.runCommand("give @a minecraft:diamond_axe");
        server.runCommand("give @a minecraft:lectern " + LECTERNS_GIVEN);
        server.runCommand("give @a minecraft:emerald 64");
        server.runCommand("give @a minecraft:book 4");

        // Wait for the villager to take the lectern as its job.
        ctx.waitFor(mc -> nearbyLibrarian(mc.level, mc.player) != null, 20 * 90);
        shot(ctx, "trade-finder-12-librarian-ready");

        // Want any enchantment at all, and lock it in when found: the first book matches.
        ctx.runOnClient(mc -> {
            TradeFinderConfig config = TradeFinderConfig.get();
            config.enchantments.values().forEach(option -> {
                option.wanted = true;
                option.minLevel = 1;
                option.priceCap = 64;
            });
            config.settings.autoLockTrade = true;
            config.settings.actionDelayTicks = 2;
            config.save();
            // Choose like a player would: look at the lectern and run /tf select.
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                    net.minecraft.world.phys.Vec3.atCenterOf(mc.player.blockPosition().east(2)));
        });
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf select"));
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> {
            if (TradeFinder.villager == null || !mc.player.blockPosition().east(2).equals(TradeFinder.workstation)) {
                throw new AssertionError("/tf select didn't choose the librarian and lectern: "
                        + TradeFinder.villager + " " + TradeFinder.workstation);
            }
        });
        ctx.runOnClient(mc -> mc.player.connection.sendCommand("tf search"));
        ctx.waitTicks(2);
        if (ctx.computeOnClient(mc -> !TradeFinder.isRunning())) throw new AssertionError("/tf search didn't start");

        // Watch it run.
        ctx.waitTicks(30);
        shot(ctx, "trade-finder-13-searching");
        ctx.waitFor(mc -> TradeFinder.step == Step.OFF, 20 * 240);
        ctx.waitTicks(10);
        shot(ctx, "trade-finder-14-found");

        Map<String, Object> result = ctx.computeOnClient(mc -> Map.of(
                "found", TradeFinder.lastFound == null ? "" : TradeFinder.lastFound.getString(),
                "rolls", TradeFinder.history.size(),
                "lecterns", TradeFinder.countWorkstations(mc.player)));
        if (((String) result.get("found")).isEmpty()) throw new AssertionError("Search stopped without finding a trade: " + result);

        int villagerXp = server.computeOnServer(s -> {
            var player = s.getPlayerList().getPlayers().getFirst();
            List<Villager> villagers = s.overworld().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(8));
            return villagers.isEmpty() ? -1 : villagers.getFirst().getVillagerXp();
        });
        if (villagerXp <= 0) throw new AssertionError("Trade wasn't locked in (villager xp " + villagerXp + "), " + result);
        // Every broken lectern must be back in the inventory, unless it landed in the villager's
        // glass cell, where no player could reach it.
        int[] onGround = server.computeOnServer(s -> {
            var player = s.getPlayerList().getPlayers().getFirst();
            var drops = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(player.blockPosition()).inflate(10), e -> e.getItem().is(net.minecraft.world.item.Items.LECTERN));
            int total = 0;
            int reachable = 0;
            int cellStartX = player.blockPosition().getX() + 3;
            for (var drop : drops) {
                total += drop.getItem().getCount();
                if (drop.getBlockX() < cellStartX) reachable += drop.getItem().getCount();
            }
            return new int[] { total, reachable };
        });
        int lecterns = (int) result.get("lecterns");
        if (onGround[1] > 0) throw new AssertionError(onGround[1] + " reachable lecterns were left on the ground: " + result);
        if (lecterns + onGround[0] != LECTERNS_GIVEN) {
            throw new AssertionError("Lecterns went missing: " + lecterns + " held, " + onGround[0] + " on the ground, " + result);
        }

        ctx.setScreen(() -> new TradeFinderScreen(null));
        ctx.waitTicks(5);
        clickWidget(ctx, "History");
        ctx.waitTicks(5);
        shot(ctx, "trade-finder-15-history");
        ctx.setScreen(() -> null);
    }

    private static Villager nearbyLibrarian(ClientLevel level, Entity player) {
        if (level == null || player == null) return null;
        for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(BlockPos.containing(player.position())).inflate(8))) {
            if (v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)) return v;
        }
        return null;
    }

    // ------------------------------------------------------------------ helpers

    private static EnchantmentList findList(Screen screen) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof EnchantmentList list) return list;
        }
        throw new AssertionError("No enchantment list on " + screen);
    }

    private static void clearSearch(ClientGameTestContext ctx) {
        click(ctx, 20, 38);
        ctx.getInput().pressKey(InputConstants.KEY_END);
        for (int i = 0; i < 20; i++) ctx.getInput().pressKey(InputConstants.KEY_BACKSPACE);
    }

    /** Clicks the visible widget whose text is exactly {@code text}. */
    static void clickWidget(ClientGameTestContext ctx, String text) {
        int[] pos = ctx.computeOnClient(mc -> {
            for (GuiEventListener child : mc.gui.screen().children()) {
                if (child instanceof AbstractWidget widget && widget.isVisible() && widget.getMessage().getString().equals(text)) {
                    return new int[] { widget.getX() + widget.getWidth() / 2, widget.getY() + widget.getHeight() / 2 };
                }
            }
            throw new AssertionError("No widget with text '" + text + "' on " + mc.gui.screen());
        });
        click(ctx, pos[0], pos[1]);
    }

    /** Moves the mouse to GUI coordinates (x, y) and left-clicks. */
    private static void click(ClientGameTestContext ctx, int x, int y) {
        moveTo(ctx, x, y);
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(2);
    }

    private static void moveTo(ClientGameTestContext ctx, int x, int y) {
        int scale = ctx.computeOnClient(mc -> mc.getWindow().getGuiScale());
        ctx.getInput().setCursorPos(x * scale + scale / 2.0, y * scale + scale / 2.0);
        ctx.waitTick();
    }
}
