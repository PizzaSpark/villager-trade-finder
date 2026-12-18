package com.villagertradefinder.screens;

import com.villagertradefinder.TradeFinder;
import com.villagertradefinder.TradeFinderClient;
import com.villagertradefinder.compat.BaritoneCompat;
import com.villagertradefinder.hall.KnownVillager;
import com.villagertradefinder.hall.VillagerMemory;
import com.villagertradefinder.config.CustomEnchant;
import com.villagertradefinder.config.Profiles;
import com.villagertradefinder.config.Settings;
import com.villagertradefinder.config.TradeFinderConfig;
import com.villagertradefinder.trade.LoreParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The main Villager Trade Finder screen. Tabs along the top (Enchantments, Settings, Profiles,
 * History), an X to close, and Save / Start search at the bottom.
 *
 * Everything is edited on a draft copy: nothing reaches the config until you press Save or Start
 * search. Closing with unsaved changes asks whether to save them, unless "Save automatically
 * when closing" is on.
 */
public class TradeFinderScreen extends Screen {

    private enum Tab { ENCHANTMENTS, VILLAGERS, SETTINGS, PROFILES, HISTORY }

    private enum Filter {
        ALL, SELECTED, RECOMMENDED, WEAPONS, TOOLS, ARMOR, BOWS, SERVER;

        boolean matches(EnchantDraft draft, EnchantInfo.Info info) {
            return switch (this) {
                case ALL -> true;
                case SELECTED -> draft.wanted;
                case RECOMMENDED -> info.recommended();
                case WEAPONS -> info.categories().contains(EnchantInfo.Category.WEAPONS);
                case TOOLS -> info.categories().contains(EnchantInfo.Category.TOOLS);
                case ARMOR -> info.categories().contains(EnchantInfo.Category.ARMOR);
                case BOWS -> info.categories().contains(EnchantInfo.Category.BOWS);
                case SERVER -> info.serverCustom();
            };
        }
    }

    private enum Sort { NAME, SELECTED_FIRST }

    private static final int TOP_BAR = 24;
    private static final int FOOTER = 28;
    private static final int MARGIN = 8;

    private final Screen parent;
    private final TradeFinderConfig config = TradeFinderConfig.get();

    // Draft state. Kept in fields so it survives the screen being rebuilt (resizing, returning from the prompt).
    private final List<EnchantDraft> drafts = new ArrayList<>();
    private final Set<String> forgottenCustom = new HashSet<>();
    private Settings settings;

    private Tab tab = Tab.ENCHANTMENTS;
    private Filter filter = Filter.ALL;
    private Sort sort = Sort.NAME;
    private String search = "";

    // Enchantments tab
    private EnchantmentList list;
    private ChipButton selectedChip;
    private Button addCustomButton;
    private int headerY;

    // Settings tab
    private SettingsList settingsList;
    private double settingsScroll = 0;

    // Profiles tab
    private TextList profileList;
    private String selectedProfile = null;
    private String profileName = "";
    private String deleteArmed = null;
    private Component profileMessage = null;
    private int profilePanelX;
    private int profileInfoY;
    private int profileMessageY;

    // History tab
    private TextList historyList;

    // Villagers tab
    private TextList villagerList;
    private TextList tradeList;

    public TradeFinderScreen(Screen parent) {
        super(Component.translatable("villager-trade-finder.ui.screen.title"));
        this.parent = parent;
        EnchantInfo.clearCache();
        loadDraftFromConfig();
    }

    // ---------------------------------------------------------------- draft

    private void loadDraftFromConfig() {
        drafts.clear();
        forgottenCustom.clear();
        for (TradeFinderConfig.EnchantChoice option : config.enchantments.values()) {
            drafts.add(new EnchantDraft(option));
        }
        // Plugin enchantments only make sense in a world (they're per server).
        if (!config.enchantments.isEmpty()) {
            for (CustomEnchant custom : config.customEnchants.values()) drafts.add(new EnchantDraft(custom));
        }
        settings = config.settings.copy();
    }

    private boolean hasUnsavedChanges() {
        for (EnchantDraft draft : drafts) {
            if (draft.differsFromConfig(config)) return true;
        }
        return !forgottenCustom.isEmpty() || !settings.equals(config.settings);
    }

    private void save() {
        boolean listChanged = settings.showAllEnchantments != config.settings.showAllEnchantments;
        for (EnchantDraft draft : drafts) draft.applyToConfig(config);
        forgottenCustom.forEach(config.customEnchants::remove);
        forgottenCustom.clear();
        config.settings = settings.copy();
        config.save();
        if (listChanged && this.minecraft != null && this.minecraft.level != null) {
            config.reloadEnchantmentList();
            EnchantInfo.clearCache();
            loadDraftFromConfig();
            rebuildWidgets();
        }
    }

    private int selectedCount() {
        int count = 0;
        for (EnchantDraft draft : drafts) if (draft.wanted) count++;
        return count;
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void init() {
        addTopBar();
        list = null;
        settingsList = null;
        profileList = null;
        historyList = null;
        villagerList = null;
        tradeList = null;
        addCustomButton = null;
        switch (tab) {
            case ENCHANTMENTS -> addEnchantmentsTab();
            case SETTINGS -> addSettingsTab();
            case PROFILES -> addProfilesTab();
            case HISTORY -> addHistoryTab();
            case VILLAGERS -> addVillagersTab();
        }
        addFooter();
    }

    private boolean showTitle() {
        int tabsWidth = 0;
        for (Tab t : Tab.values()) tabsWidth += ChipButton.widthFor(tabLabel(t), ChipButton.Style.TAB) + 2;
        return MARGIN + this.font.width(this.title) + 16 + tabsWidth < this.width - MARGIN - 22;
    }

    private Component tabLabel(Tab t) {
        return Component.translatable("villager-trade-finder.ui.tab." + t.name().toLowerCase(Locale.ROOT));
    }

    private void addTopBar() {
        int x = showTitle() ? MARGIN + this.font.width(this.title) + 16 : MARGIN;
        for (Tab t : Tab.values()) {
            ChipButton button = new ChipButton(x, 2, tabLabel(t), ChipButton.Style.TAB, () -> tab == t, () -> switchTab(t));
            addRenderableWidget(button);
            x += button.getWidth() + 2;
        }
        addRenderableWidget(Button.builder(Component.literal("×"), b -> onClose())
                .bounds(this.width - MARGIN - 18, 3, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.close")))
                .build());
    }

    private void switchTab(Tab newTab) {
        if (tab == newTab) return;
        tab = newTab;
        deleteArmed = null;
        rebuildWidgets();
    }

    // ---------------------------------------------------------------- enchantments tab

    private void addEnchantmentsTab() {
        int y = TOP_BAR + 6;

        Component sortLabel = sortLabel();
        int sortWidth = Math.max(90, this.font.width(sortLabel) + 16);
        EditBox searchBox = new EditBox(this.font, MARGIN, y, this.width - MARGIN * 2 - sortWidth - 4, 18,
                Component.translatable("villager-trade-finder.ui.search"));
        searchBox.setHint(Component.translatable("villager-trade-finder.ui.search.hint").withStyle(EditBox.SEARCH_HINT_STYLE));
        searchBox.setMaxLength(60);
        searchBox.setValue(search);
        searchBox.setResponder(value -> {
            search = value;
            refreshList();
        });
        addRenderableWidget(searchBox);
        addRenderableWidget(Button.builder(sortLabel, b -> {
                    sort = sort == Sort.NAME ? Sort.SELECTED_FIRST : Sort.NAME;
                    b.setMessage(sortLabel());
                    refreshList();
                })
                .bounds(this.width - MARGIN - sortWidth, y - 1, sortWidth, 20)
                .build());

        // Filter chips, wrapping onto a second row on narrow screens.
        int chipX = MARGIN;
        int chipY = y + 24;
        for (Filter f : Filter.values()) {
            Component label = filterLabel(f);
            // The Selected chip's count changes, so leave room for two digits.
            Component sizing = f == Filter.SELECTED
                    ? Component.empty().append(Component.translatable("villager-trade-finder.ui.filter.selected")).append(" (99)")
                    : label;
            int w = ChipButton.widthFor(sizing, ChipButton.Style.CHIP);
            if (chipX + w > this.width - MARGIN) {
                chipX = MARGIN;
                chipY += 17;
            }
            ChipButton chip = new ChipButton(chipX, chipY, w, label, ChipButton.Style.CHIP, () -> filter == f, () -> {
                filter = f;
                refreshList();
            });
            if (f == Filter.SELECTED) selectedChip = chip;
            addRenderableWidget(chip);
            chipX += w + 3;
        }

        headerY = chipY + 20;
        int listY = headerY + 11;
        int listHeight = this.height - FOOTER - listY - 2;
        // Added before the list so it gets clicks first (the list takes every click inside it).
        addCustomButton = Button.builder(Component.empty(), b -> addCustomFromSearch())
                .bounds(this.width / 2 - 120, listY + 34, 240, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.add-custom.tooltip")))
                .build();
        addRenderableWidget(addCustomButton);

        list = new EnchantmentList(this.minecraft, this.width - MARGIN * 2, listHeight, listY, this::forgetCustom);
        list.setX(MARGIN);
        addRenderableWidget(list);
        refreshList();
    }

    private Component sortLabel() {
        return Component.translatable("villager-trade-finder.ui.sort",
                Component.translatable("villager-trade-finder.ui.sort." + sort.name().toLowerCase(Locale.ROOT)));
    }

    private Component filterLabel(Filter f) {
        Component name = Component.translatable("villager-trade-finder.ui.filter." + f.name().toLowerCase(Locale.ROOT));
        if (f == Filter.SELECTED) {
            return Component.empty().append(name).append(" (" + selectedCount() + ")");
        }
        if (f == Filter.RECOMMENDED) {
            return Component.literal("★ ").withStyle(ChatFormatting.GOLD).append(name.copy().withStyle(ChatFormatting.RESET));
        }
        return name;
    }

    private void refreshList() {
        if (list == null) return;
        String query = search.trim().toLowerCase(Locale.ROOT);
        List<EnchantDraft> shown = new ArrayList<>();
        for (EnchantDraft draft : drafts) {
            EnchantInfo.Info info = EnchantInfo.of(draft);
            if (!filter.matches(draft, info)) continue;
            if (!query.isEmpty() && !matchesSearch(draft, info, query)) continue;
            shown.add(draft);
        }
        Comparator<EnchantDraft> byName = Comparator.comparing(d -> d.name().toLowerCase(Locale.ROOT));
        if (sort == Sort.SELECTED_FIRST) {
            shown.sort(Comparator.comparing((EnchantDraft d) -> !d.wanted).thenComparing(byName));
        } else {
            shown.sort(byName);
        }
        list.setRows(shown);

        if (addCustomButton != null) {
            boolean offer = shown.isEmpty() && !query.isEmpty() && !drafts.isEmpty();
            addCustomButton.setVisible(offer);
            if (offer) {
                Component label = Component.translatable("villager-trade-finder.ui.add-custom", customNameFromSearch().name());
                int w = Math.min(this.width - MARGIN * 4, this.font.width(label) + 20);
                addCustomButton.setMessage(label);
                addCustomButton.setWidth(w);
                addCustomButton.setX((this.width - w) / 2);
            }
        }
    }

    /** Search matches the name, the id (so "minecraft:" or a server's namespace works), or an item it goes on. */
    private static boolean matchesSearch(EnchantDraft draft, EnchantInfo.Info info, String query) {
        if (draft.name().toLowerCase(Locale.ROOT).contains(query)) return true;
        if (info.id() != null && info.id().toString().contains(query)) return true;
        if (info.plugin() && "plugin".contains(query)) return true;
        for (Component item : info.worksOnNames()) {
            if (item.getString().toLowerCase(Locale.ROOT).contains(query)) return true;
        }
        return false;
    }

    private LoreParser.Parsed customNameFromSearch() {
        String text = search.trim();
        LoreParser.Parsed parsed = LoreParser.parse(text);
        if (parsed != null && !parsed.name().isEmpty()) return parsed;
        // Not Title Case etc.: still allow it, capitalising the first letter.
        String name = text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
        return new LoreParser.Parsed(name, 1);
    }

    private void addCustomFromSearch() {
        LoreParser.Parsed parsed = customNameFromSearch();
        if (parsed.name().isBlank()) return;
        CustomEnchant custom = new CustomEnchant(parsed.name(), Math.max(5, parsed.level()));
        custom.minLevel = parsed.level();
        custom.wanted = true;
        forgottenCustom.remove(custom.key());
        drafts.removeIf(d -> custom.key().equals(d.customKey));
        drafts.add(new EnchantDraft(custom));
        refreshList();
    }

    private void forgetCustom(EnchantDraft draft) {
        drafts.remove(draft);
        if (config.customEnchants.containsKey(draft.customKey)) forgottenCustom.add(draft.customKey);
        refreshList();
    }

    // ---------------------------------------------------------------- settings tab

    private void addSettingsTab() {
        int listY = TOP_BAR + 4;
        settingsList = new SettingsList(this.minecraft, this.width, this.height - FOOTER - listY - 2, listY);
        Settings s = settings;
        SettingsList l = settingsList;

        l.header("searching");
        l.slider("action-delay", 0, 20, () -> s.actionDelayTicks, v -> s.actionDelayTicks = v,
                v -> v == 0 ? Component.translatable("villager-trade-finder.ui.value.fastest")
                        : Component.translatable("villager-trade-finder.ui.value.ticks", v), () -> true);
        l.slider("max-attempts", 0, 500, () -> s.maxAttempts, v -> s.maxAttempts = v,
                v -> v == 0 ? Component.translatable("villager-trade-finder.ui.value.no-limit") : Component.literal(String.valueOf(v)), () -> true);
        l.toggle("auto-lock", s.autoLockTrade, v -> s.autoLockTrade = v, () -> true, () -> s.autoLockTrade);
        l.toggle("show-all", s.showAllEnchantments, v -> s.showAllEnchantments = v, () -> true, () -> s.showAllEnchantments);

        l.header("pickup");
        l.toggle("collect", s.collectLecterns, v -> s.collectLecterns = v, () -> true, () -> s.collectLecterns);
        l.slider("collect-distance", 2, 12, () -> s.maxCollectDistance, v -> s.maxCollectDistance = v,
                v -> Component.translatable("villager-trade-finder.ui.value.blocks", v), () -> s.collectLecterns);
        if (BaritoneCompat.isAvailable()) {
            l.toggle("baritone", s.useBaritone, v -> s.useBaritone = v, () -> s.collectLecterns, () -> s.useBaritone);
        }

        l.header("looking");
        l.toggle("legit-mode", s.faceWhatYouClick, v -> s.faceWhatYouClick = v, () -> true, () -> s.faceWhatYouClick);
        l.toggle("slow-mode", s.smoothRotation, v -> s.smoothRotation = v, () -> s.faceWhatYouClick, () -> s.smoothRotation);
        l.slider("rotation-speed", 60, 720, () -> s.rotationSpeed, v -> s.rotationSpeed = v,
                v -> Component.translatable("villager-trade-finder.ui.value.degrees", v), () -> s.faceWhatYouClick && s.smoothRotation);

        l.header("safety");
        l.toggle("prevent-axe-break", s.saveTheAxe, v -> s.saveTheAxe = v, () -> true, () -> s.saveTheAxe);
        l.toggle("stop-damage", s.stopOnDamage, v -> s.stopOnDamage = v, () -> true, () -> s.stopOnDamage);
        l.toggle("stop-hungry", s.stopWhenHungry, v -> s.stopWhenHungry = v, () -> true, () -> s.stopWhenHungry);
        l.toggle("pause-players", s.pauseWhenPlayerNearby, v -> s.pauseWhenPlayerNearby = v, () -> true, () -> s.pauseWhenPlayerNearby);
        l.slider("player-radius", 4, 64, () -> s.playerNearbyRadius, v -> s.playerNearbyRadius = v,
                v -> Component.translatable("villager-trade-finder.ui.value.blocks", v), () -> s.pauseWhenPlayerNearby);

        l.header("notifications");
        l.toggle("sound", s.soundOnFound, v -> s.soundOnFound = v, () -> true, () -> s.soundOnFound);
        l.toggle("toast", s.toastOnFound, v -> s.toastOnFound = v, () -> true, () -> s.toastOnFound);
        l.toggle("hud", s.showHud, v -> s.showHud = v, () -> true, () -> s.showHud);

        l.header("villagers");
        l.toggle("labels", s.showVillagerLabels, v -> s.showVillagerLabels = v, () -> true, () -> s.showVillagerLabels);
        l.slider("label-range", 8, 64, () -> s.labelRange, v -> s.labelRange = v,
                v -> Component.translatable("villager-trade-finder.ui.value.blocks", v), () -> s.showVillagerLabels);

        l.header("leveling");
        l.toggle("store-bought", s.storeBought, v -> s.storeBought = v, () -> true, () -> s.storeBought);
        l.toggle("eat", s.eatWhenHungry, v -> s.eatWhenHungry = v, () -> true, () -> s.eatWhenHungry);
        l.toggle("sleep", s.sleepAtNight, v -> s.sleepAtNight = v, () -> true, () -> s.sleepAtNight);
        String[] dangers = { "PAUSE", "RETREAT", "WARN", "STOP" };
        l.slider("danger", 0, 3, () -> Math.max(0, java.util.Arrays.asList(dangers).indexOf(s.dangerResponse)), v -> s.dangerResponse = dangers[v],
                v -> Component.translatable("villager-trade-finder.ui.value.danger." + dangers[v].toLowerCase(Locale.ROOT)), () -> true);
        l.slider("danger-radius", 4, 24, () -> s.dangerRadius, v -> s.dangerRadius = v,
                v -> Component.translatable("villager-trade-finder.ui.value.blocks", v), () -> true);

        l.header("general");
        l.toggle("auto-save", s.autoSaveOnClose, v -> s.autoSaveOnClose = v, () -> true, () -> s.autoSaveOnClose);

        settingsList.setScrollAmount(settingsScroll);
        addRenderableWidget(settingsList);
    }

    // ---------------------------------------------------------------- profiles tab

    private void addProfilesTab() {
        int top = TOP_BAR + 8;
        int leftWidth = Math.min(180, (this.width - MARGIN * 3) / 2);
        int listHeight = this.height - FOOTER - top - 18;
        profileList = new TextList(this.minecraft, leftWidth, listHeight, top + 12, 16, true);
        profileList.setX(MARGIN);
        String server = Profiles.serverKey();
        for (String name : Profiles.list()) {
            Profiles.Profile profile = Profiles.load(name);
            boolean auto = server != null && name.equals(config.serverProfiles.get(server));
            Component left = auto
                    ? Component.literal(name + " ").append(Component.translatable("villager-trade-finder.ui.profiles.auto-tag").withStyle(ChatFormatting.AQUA))
                    : Component.literal(name);
            TextList.Line line = profileList.add(name, left,
                    Component.literal(profile == null ? "?" : String.valueOf(profile.enabledCount())));
            if (name.equals(selectedProfile)) profileList.setSelected(line);
        }
        if (profileList.getSelected() == null) selectedProfile = null;
        profileList.onSelect(line -> {
            selectedProfile = line.key;
            deleteArmed = null;
            rebuildWidgets();
        });
        addRenderableWidget(profileList);

        int x = MARGIN * 2 + leftWidth;
        int w = this.width - x - MARGIN;
        int half = (w - 4) / 2;
        profilePanelX = x;
        int y = top;

        // Selected profile
        profileInfoY = y;
        y += 12;
        boolean hasSelection = selectedProfile != null;
        Button load = Button.builder(Component.translatable("villager-trade-finder.ui.profiles.load"), b -> loadSelectedProfile())
                .bounds(x, y, half, 20).build();
        load.active = hasSelection;
        addRenderableWidget(load);
        Component deleteLabel = deleteArmed != null && deleteArmed.equals(selectedProfile)
                ? Component.translatable("villager-trade-finder.ui.profiles.delete-confirm").withStyle(ChatFormatting.RED)
                : Component.translatable("villager-trade-finder.ui.profiles.delete");
        Button delete = Button.builder(deleteLabel, b -> deleteSelectedProfile()).bounds(x + half + 4, y, w - half - 4, 20).build();
        delete.active = hasSelection;
        addRenderableWidget(delete);
        y += 24;

        boolean auto = hasSelection && server != null && selectedProfile.equals(config.serverProfiles.get(server));
        CycleButton<Boolean> autoLoad = CycleButton.onOffBuilder(auto)
                .create(x, y, w, 20, Component.translatable("villager-trade-finder.ui.profiles.auto-load"), (b, v) -> {
                    if (server == null || selectedProfile == null) return;
                    if (v) config.serverProfiles.put(server, selectedProfile);
                    else config.serverProfiles.remove(server);
                    config.save();
                    rebuildWidgets();
                });
        autoLoad.active = hasSelection && server != null;
        autoLoad.setTooltip(Tooltip.create(server == null
                ? Component.translatable("villager-trade-finder.ui.profiles.auto-load.singleplayer")
                : Component.translatable("villager-trade-finder.ui.profiles.auto-load.tooltip", server)));
        addRenderableWidget(autoLoad);
        y += 30;

        // Save the current choices as a profile
        EditBox nameBox = new EditBox(this.font, x, y, w - 64, 18, Component.translatable("villager-trade-finder.ui.profiles.name"));
        nameBox.setHint(Component.translatable("villager-trade-finder.ui.profiles.name.hint").withStyle(EditBox.SEARCH_HINT_STYLE));
        nameBox.setMaxLength(40);
        nameBox.setValue(profileName);
        nameBox.setResponder(v -> profileName = v);
        addRenderableWidget(nameBox);
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.profiles.save"), b -> saveProfile())
                .bounds(x + w - 60, y - 1, 60, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.profiles.save.tooltip")))
                .build());
        y += 24;

        // Share as text
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.profiles.copy"), b -> copyProfile())
                .bounds(x, y, half, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.profiles.copy.tooltip")))
                .build());
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.profiles.paste"), b -> pasteProfile())
                .bounds(x + half + 4, y, w - half - 4, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.profiles.paste.tooltip")))
                .build());
        y += 26;
        profileMessageY = y;
    }

    private Profiles.Profile profileFromDrafts() {
        Map<String, Profiles.Choice> enchantments = new LinkedHashMap<>();
        Map<String, CustomEnchant> custom = new LinkedHashMap<>();
        for (EnchantDraft draft : drafts) {
            if (draft.isCustom()) {
                CustomEnchant c = new CustomEnchant(draft.name(), draft.maxLevel());
                c.wanted = draft.wanted;
                c.minLevel = draft.minLevel;
                c.priceCap = draft.priceCap;
                custom.put(c.key(), c);
            } else {
                String id = TradeFinderConfig.idOf(draft.enchantment);
                if (id != null) enchantments.put(id, new Profiles.Choice(draft.wanted, draft.minLevel, draft.priceCap));
            }
        }
        return new Profiles.Profile(enchantments, custom);
    }

    /** Puts a profile into the drafts. Returns how many of its wanted enchantments aren't in this world. */
    private int applyProfile(Profiles.Profile profile) {
        Set<String> used = new HashSet<>();
        for (EnchantDraft draft : drafts) {
            if (draft.isCustom()) {
                CustomEnchant c = profile.custom().get(draft.customKey);
                draft.applyChoice(c == null ? null : new Profiles.Choice(c.wanted, c.minLevel, c.priceCap));
                if (c != null) used.add("custom:" + draft.customKey);
            } else {
                String id = TradeFinderConfig.idOf(draft.enchantment);
                draft.applyChoice(profile.enchantments().get(id));
                if (profile.enchantments().containsKey(id)) used.add(id);
            }
        }
        for (CustomEnchant c : profile.custom().values()) {
            if (used.contains("custom:" + c.key())) continue;
            forgottenCustom.remove(c.key());
            drafts.add(new EnchantDraft(c.copy()));
        }
        int missing = 0;
        for (Map.Entry<String, Profiles.Choice> e : profile.enchantments().entrySet()) {
            if (e.getValue().wanted() && !used.contains(e.getKey())) missing++;
        }
        return missing;
    }

    private void loadSelectedProfile() {
        if (selectedProfile == null) return;
        Profiles.Profile profile = Profiles.load(selectedProfile);
        if (profile == null) {
            profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.unreadable").withStyle(ChatFormatting.RED);
            return;
        }
        int missing = applyProfile(profile);
        profileMessage = loadedMessage(Component.translatable("villager-trade-finder.ui.profiles.msg.loaded", selectedProfile), missing);
    }

    private Component loadedMessage(MutableComponent base, int missing) {
        MutableComponent message = base.withStyle(ChatFormatting.GREEN);
        if (missing > 0) {
            message.append(" ").append(Component.translatable("villager-trade-finder.ui.profiles.msg.missing", missing).withStyle(ChatFormatting.YELLOW));
        }
        return message;
    }

    private void deleteSelectedProfile() {
        if (selectedProfile == null) return;
        if (!selectedProfile.equals(deleteArmed)) {
            deleteArmed = selectedProfile;
            rebuildWidgets();
            return;
        }
        String name = selectedProfile;
        Profiles.delete(name);
        config.serverProfiles.values().removeIf(name::equals);
        config.save();
        selectedProfile = null;
        deleteArmed = null;
        profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.deleted", name).withStyle(ChatFormatting.GRAY);
        rebuildWidgets();
    }

    private void saveProfile() {
        String name = Profiles.cleanName(profileName);
        if (name.isEmpty()) {
            profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.need-name").withStyle(ChatFormatting.YELLOW);
            return;
        }
        if (Profiles.save(name, profileFromDrafts())) {
            selectedProfile = name;
            profileName = "";
            profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.saved", name).withStyle(ChatFormatting.GREEN);
        } else {
            profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.save-failed").withStyle(ChatFormatting.RED);
        }
        rebuildWidgets();
    }

    private void copyProfile() {
        this.minecraft.keyboardHandler.setClipboard(Profiles.toJson(profileFromDrafts()));
        profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.copied", selectedCount()).withStyle(ChatFormatting.GREEN);
    }

    private void pasteProfile() {
        Profiles.Profile profile = Profiles.fromJson(this.minecraft.keyboardHandler.getClipboard());
        if (profile == null) {
            profileMessage = Component.translatable("villager-trade-finder.ui.profiles.msg.bad-clipboard").withStyle(ChatFormatting.RED);
            return;
        }
        int missing = applyProfile(profile);
        profileMessage = loadedMessage(Component.translatable("villager-trade-finder.ui.profiles.msg.pasted"), missing);
    }

    // ---------------------------------------------------------------- villagers tab

    private void addVillagersTab() {
        int top = TOP_BAR + 6;
        int buttonsWidth = 64 + 4 + 64 + 4 + 64 + 4 + 64;
        EditBox find = new EditBox(this.font, MARGIN, top, this.width - MARGIN * 2 - buttonsWidth - 4, 18,
                Component.translatable("villager-trade-finder.ui.villagers.search"));
        find.setHint(Component.translatable("villager-trade-finder.ui.villagers.search.hint").withStyle(EditBox.SEARCH_HINT_STYLE));
        find.setMaxLength(60);
        find.setValue(VillagerMemory.highlight);
        addRenderableWidget(find);

        int bx = this.width - MARGIN - buttonsWidth;
        Button forget = Button.builder(Component.translatable("villager-trade-finder.ui.villagers.forget"), b -> {
                    if (VillagerMemory.picked != null) {
                        VillagerMemory.forget(VillagerMemory.picked);
                        VillagerMemory.save();
                        fillVillagerList();
                    }
                })
                .bounds(bx, top - 1, 64, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.villagers.forget.tooltip")))
                .build();
        addRenderableWidget(forget);
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.villagers.clear"), b -> {
                    VillagerMemory.highlight = "";
                    VillagerMemory.picked = null;
                    rebuildWidgets();
                })
                .bounds(bx + 68, top - 1, 64, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.villagers.clear.tooltip")))
                .build());
        Button reroll = Button.builder(Component.translatable("villager-trade-finder.ui.villagers.reroll"), b -> {
                    if (TradeFinder.startForTrade(VillagerMemory.highlight, 64) > 0) onClose();
                })
                .bounds(bx + 136, top - 1, 64, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.villagers.reroll.tooltip")))
                .build();
        reroll.active = !VillagerMemory.highlight.isBlank() && TradeFinder.villager != null && !TradeFinder.isRunning();
        addRenderableWidget(reroll);
        Button level = Button.builder(Component.translatable(com.villagertradefinder.hall.Leveler.isRunning()
                        ? "villager-trade-finder.ui.villagers.level-stop" : "villager-trade-finder.ui.villagers.level"), b -> {
                    if (com.villagertradefinder.hall.Leveler.isRunning()) {
                        com.villagertradefinder.hall.Leveler.stop("villager-trade-finder.level.stopped");
                        rebuildWidgets();
                        return;
                    }
                    KnownVillager picked = VillagerMemory.picked == null ? null : VillagerMemory.get(VillagerMemory.picked);
                    if (picked == null) return;
                    com.villagertradefinder.hall.Leveler.addGoal(picked.profession, VillagerMemory.highlight);
                    if (com.villagertradefinder.hall.Leveler.start() > 0) onClose();
                })
                .bounds(bx + 204, top - 1, 64, 20)
                .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.villagers.level.tooltip")))
                .build();
        addRenderableWidget(level);
        find.setResponder(value -> {
            VillagerMemory.highlight = value;
            reroll.active = !value.isBlank() && TradeFinder.villager != null && !TradeFinder.isRunning();
            fillVillagerList();
        });

        int listTop = top + 24;
        int listHeight = this.height - FOOTER - listTop - 2;
        int leftWidth = (this.width - MARGIN * 2) * 11 / 20;
        villagerList = new TextList(this.minecraft, leftWidth, listHeight, listTop, 12, true);
        villagerList.setX(MARGIN);
        villagerList.onSelect(line -> {
            VillagerMemory.picked = line.key;
            fillTradeList();
        });
        tradeList = new TextList(this.minecraft, this.width - MARGIN * 2 - leftWidth - 6, listHeight, listTop, 12, false);
        tradeList.setX(MARGIN + leftWidth + 6);
        addRenderableWidget(villagerList);
        addRenderableWidget(tradeList);
        fillVillagerList();
    }

    private void fillVillagerList() {
        if (villagerList == null) return;
        villagerList.clear();
        String query = VillagerMemory.highlight.trim().toLowerCase(Locale.ROOT);
        var me = this.minecraft.player;
        List<KnownVillager> shown = new ArrayList<>();
        for (KnownVillager v : VillagerMemory.all()) {
            if (query.isEmpty() || VillagerMemory.matchesHighlight(v)) shown.add(v);
        }
        shown.sort(Comparator.comparingDouble(v -> me == null ? 0 : me.distanceToSqr(v.x + 0.5, v.y, v.z + 0.5)));
        for (KnownVillager v : shown) {
            MutableComponent left = Component.literal(VillagerMemory.professionName(v)).withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.translatable("merchant.level." + Math.clamp(v.level, 1, 5)).withStyle(ChatFormatting.GRAY));
            KnownVillager.Trade hit = query.isEmpty() ? null : v.tradeMentioning(query);
            if (v.note != null) left.append(Component.literal("  " + v.note).withStyle(ChatFormatting.AQUA));
            if (hit != null) {
                left.append(Component.literal("  " + hit.text()).withStyle(ChatFormatting.GREEN));
            } else if (!v.tradesKnown()) {
                left.append(Component.literal("  ").append(Component.translatable("villager-trade-finder.label.trades-unknown"))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            Component right = me == null ? null
                    : Component.translatable("villager-trade-finder.ui.villagers.distance",
                            (int) Math.sqrt(me.distanceToSqr(v.x + 0.5, v.y, v.z + 0.5)));
            TextList.Line line = villagerList.add(v.id, left, right);
            if (v.id.equals(VillagerMemory.picked)) villagerList.setSelected(line);
        }
        fillTradeList();
    }

    private void fillTradeList() {
        if (tradeList == null) return;
        tradeList.clear();
        KnownVillager v = VillagerMemory.picked == null ? null : VillagerMemory.get(VillagerMemory.picked);
        if (v == null) {
            tradeList.add("hint", Component.translatable(VillagerMemory.all().isEmpty()
                    ? "villager-trade-finder.ui.villagers.none" : "villager-trade-finder.ui.villagers.pick").withStyle(ChatFormatting.GRAY), null);
            return;
        }
        tradeList.add("where", Component.translatable("villager-trade-finder.ui.villagers.where", v.x, v.y, v.z)
                .withStyle(ChatFormatting.GRAY), null);
        if (v.note != null) tradeList.add("note", Component.literal(v.note).withStyle(ChatFormatting.AQUA), null);
        if (!v.tradesKnown()) {
            tradeList.add("unknown", Component.translatable("villager-trade-finder.ui.villagers.open-to-learn")
                    .withStyle(ChatFormatting.DARK_GRAY), null);
            return;
        }
        String query = VillagerMemory.highlight.trim().toLowerCase(Locale.ROOT);
        int i = 0;
        for (KnownVillager.Trade t : v.trades) {
            ChatFormatting colour = t.outOfStock() ? ChatFormatting.DARK_GRAY
                    : !query.isEmpty() && t.mentions(query) ? ChatFormatting.GREEN : ChatFormatting.WHITE;
            tradeList.add("t" + i++, Component.literal(t.text()).withStyle(colour),
                    Component.literal(t.uses() + "/" + t.maxUses()).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    // ---------------------------------------------------------------- history tab

    private void addHistoryTab() {
        int top = TOP_BAR + 22;
        historyList = new TextList(this.minecraft, this.width - MARGIN * 2, this.height - FOOTER - top - 2, top, 12, false);
        historyList.setX(MARGIN);
        for (TradeFinder.Roll roll : TradeFinder.history) {
            MutableComponent books = Component.empty();
            if (roll.books().isEmpty()) {
                books.append(Component.translatable("villager-trade-finder.hud.no-book").withStyle(ChatFormatting.DARK_GRAY));
            }
            for (int i = 0; i < roll.books().size(); i++) {
                if (i > 0) books.append(", ");
                books.append(roll.books().get(i));
            }
            MutableComponent left = Component.literal("#" + roll.number() + "  ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(books.withStyle(roll.matched() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            historyList.add(String.valueOf(roll.number()), left,
                    roll.matched() ? Component.translatable("villager-trade-finder.ui.history.match").withStyle(ChatFormatting.GREEN) : null);
        }
        addRenderableWidget(historyList);
    }

    // ---------------------------------------------------------------- footer

    private void addFooter() {
        int y = this.height - FOOTER + 4;
        int right = this.width - MARGIN;

        boolean running = TradeFinder.isRunning();
        Button start = Button.builder(Component.translatable(running ? "villager-trade-finder.ui.buttons.stop" : "villager-trade-finder.ui.buttons.start"),
                        b -> {
                            if (TradeFinder.isRunning()) {
                                TradeFinder.halt();
                                rebuildWidgets();
                            } else {
                                startSearch();
                            }
                        })
                .bounds(right - 100, y, 100, 20).build();
        start.active = running || !drafts.isEmpty();
        addRenderableWidget(start);

        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.buttons.save-only"), b -> save())
                .bounds(right - 100 - 4 - 60, y, 60, 20).build());

        if (tab == Tab.ENCHANTMENTS) {
            addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.reset"), b -> {
                        for (EnchantDraft draft : drafts) draft.reset();
                        refreshList();
                    })
                    .bounds(right - 100 - 4 - 60 - 4 - 60, y, 60, 20)
                    .tooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.reset.tooltip")))
                    .build());
        }
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        // Top bar and footer strips.
        g.fill(0, 0, this.width, TOP_BAR, 0x66000000);
        g.fill(0, TOP_BAR, this.width, TOP_BAR + 1, 0x33FFFFFF);
        g.fill(0, this.height - FOOTER, this.width, this.height, 0x66000000);
        g.fill(0, this.height - FOOTER - 1, this.width, this.height - FOOTER, 0x33FFFFFF);
        if (showTitle()) g.text(this.font, this.title, MARGIN, 8, 0xFFFFFFFF);

        switch (tab) {
            case ENCHANTMENTS -> drawEnchantmentsTab(g);
            case PROFILES -> drawProfilesTab(g);
            case HISTORY -> drawHistoryTab(g);
            case VILLAGERS -> { }
            case SETTINGS -> {
                if (settingsList != null) settingsScroll = settingsList.scrollAmount();
            }
        }

        super.extractRenderState(g);

        // Status line in the footer.
        Component status = hasUnsavedChanges()
                ? Component.translatable("villager-trade-finder.ui.status.unsaved", selectedCount()).withStyle(ChatFormatting.YELLOW)
                : Component.translatable("villager-trade-finder.ui.status.saved", selectedCount()).withStyle(ChatFormatting.GRAY);
        g.text(this.font, status, MARGIN, this.height - FOOTER + 10, 0xFFFFFFFF);
    }

    private void drawEnchantmentsTab(GuiGraphicsExtractor g) {
        if (list == null) return;
        if (selectedChip != null) selectedChip.setMessage(filterLabel(Filter.SELECTED));
        if (drafts.isEmpty()) {
            g.centeredText(this.font, Component.translatable("villager-trade-finder.ui.no-world"),
                    this.width / 2, list.getY() + list.getHeight() / 2 - 4, 0xFFA0A0A0);
        } else if (list.children().isEmpty()) {
            g.centeredText(this.font, Component.translatable("villager-trade-finder.ui.no-matches"),
                    this.width / 2, list.getY() + 16, 0xFFA0A0A0);
        } else {
            int color = 0xFFA0A0A0;
            g.text(this.font, Component.translatable("villager-trade-finder.ui.column.enchantment"), list.nameColumnX(), headerY, color);
            g.text(this.font, Component.translatable("villager-trade-finder.ui.column.works-on"), list.worksOnColumnX(), headerY, color);
            g.centeredText(this.font, Component.translatable("villager-trade-finder.ui.column.level"), list.levelColumnCenter(), headerY, color);
            g.centeredText(this.font, Component.translatable("villager-trade-finder.ui.column.price"), list.priceColumnCenter(), headerY, color);
        }
    }

    private void drawProfilesTab(GuiGraphicsExtractor g) {
        if (profileList == null) return;
        g.text(this.font, Component.translatable("villager-trade-finder.ui.profiles.saved").withStyle(ChatFormatting.GOLD),
                profileList.getX() + 2, TOP_BAR + 8, 0xFFFFFFFF);
        if (profileList.children().isEmpty()) {
            g.textWithWordWrap(this.font, Component.translatable("villager-trade-finder.ui.profiles.none"),
                    profileList.getX() + 4, profileList.getY() + 6, profileList.getWidth() - 8, 0xFF909090);
        }
        int w = this.width - profilePanelX - MARGIN;
        Component info = selectedProfile == null
                ? Component.translatable("villager-trade-finder.ui.profiles.pick").withStyle(ChatFormatting.GRAY)
                : Component.translatable("villager-trade-finder.ui.profiles.selected", selectedProfile).withStyle(ChatFormatting.WHITE);
        g.text(this.font, info, profilePanelX, profileInfoY, 0xFFFFFFFF);
        if (profileMessage != null) {
            g.textWithWordWrap(this.font, profileMessage, profilePanelX, profileMessageY, w, 0xFFFFFFFF);
        }
    }

    private void drawHistoryTab(GuiGraphicsExtractor g) {
        long seconds = TradeFinder.elapsedMillis() / 1000;
        Component stats = TradeFinder.history.isEmpty()
                ? Component.translatable("villager-trade-finder.ui.history.empty").withStyle(ChatFormatting.GRAY)
                : Component.translatable("villager-trade-finder.ui.history.stats", TradeFinder.history.size(),
                        String.format("%d:%02d", seconds / 60, seconds % 60)).withStyle(ChatFormatting.GRAY);
        g.text(this.font, stats, MARGIN + 2, TOP_BAR + 8, 0xFFFFFFFF);
    }

    // ---------------------------------------------------------------- closing and starting

    private void startSearch() {
        save();
        this.minecraft.gui.setScreen(parent);
        TradeFinder.startWithList();
    }

    @Override
    public void onClose() {
        if (!hasUnsavedChanges()) {
            this.minecraft.gui.setScreen(parent);
        } else if (settings.autoSaveOnClose) {
            save();
            this.minecraft.gui.setScreen(parent);
        } else {
            this.minecraft.gui.setScreen(new UnsavedChangesScreen(this,
                    () -> {
                        save();
                        this.minecraft.gui.setScreen(parent);
                    },
                    () -> this.minecraft.gui.setScreen(parent)));
        }
    }
}
