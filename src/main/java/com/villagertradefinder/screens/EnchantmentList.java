package com.villagertradefinder.screens;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The scrolling list of enchantments. Each row: a checkbox, the name, item icons for what it
 * goes on, and -/+ controls for the level and the max price. Click a row to tick it.
 */
public class EnchantmentList extends ContainerObjectSelectionList<EnchantmentList.Row> {

    public static final int ROW_HEIGHT = 22;
    private static final int CONTROL = 14;
    private static final int LEVEL_WIDTH = CONTROL * 2 + 26;
    private static final int PRICE_WIDTH = CONTROL * 2 + 26;
    private static final int ICON = 16;
    private static final int MAX_ICONS = 4;
    private static final int WORKS_ON_WIDTH = MAX_ICONS * (ICON + 1) + 16;

    private final java.util.function.Consumer<EnchantDraft> onForget;

    /** {@code onForget} is called when a plugin enchantment row is right-clicked. */
    public EnchantmentList(Minecraft minecraft, int width, int height, int y, java.util.function.Consumer<EnchantDraft> onForget) {
        super(minecraft, width, height, y, ROW_HEIGHT);
        this.onForget = onForget;
    }

    public void setRows(List<EnchantDraft> drafts) {
        List<Row> rows = new ArrayList<>();
        for (EnchantDraft draft : drafts) rows.add(new Row(draft));
        replaceEntries(rows);
        setScrollAmount(0);
    }

    @Override
    public int getRowWidth() {
        return getWidth() - 14;
    }

    @Override
    public int getRowLeft() {
        return getX() + 4;
    }

    @Override
    protected int scrollBarX() {
        return getRight() - 7;
    }

    // Column positions, shared with the screen so it can draw matching header labels.
    public int priceColumnX() { return getRowLeft() + getRowWidth() - PRICE_WIDTH - 2; }
    public int levelColumnX() { return priceColumnX() - LEVEL_WIDTH - 6; }
    public int worksOnColumnX() { return levelColumnX() - WORKS_ON_WIDTH - 4; }
    public int nameColumnX() { return getRowLeft() + 20; }
    public int levelColumnCenter() { return levelColumnX() + LEVEL_WIDTH / 2; }
    public int priceColumnCenter() { return priceColumnX() + PRICE_WIDTH / 2; }

    /** "III" for level 3. Uses the game's numerals up to 10 and plain numbers above. */
    static Component levelName(int level) {
        return level >= 1 && level <= 10
                ? Component.translatable("enchantment.level." + level)
                : Component.literal(com.villagertradefinder.trade.LoreParser.toRoman(level));
    }

    public class Row extends ContainerObjectSelectionList.Entry<Row> {

        private final EnchantDraft draft;
        private final EnchantInfo.Info info;
        private final Button levelDown;
        private final Button levelUp;
        private final Button priceDown;
        private final Button priceUp;
        private final List<AbstractWidget> buttons;

        Row(EnchantDraft draft) {
            this.draft = draft;
            this.info = EnchantInfo.of(draft);
            this.levelDown = smallButton("-", () -> draft.setLevel(draft.minLevel - 1));
            this.levelUp = smallButton("+", () -> draft.setLevel(draft.minLevel + 1));
            this.priceDown = smallButton("-", () -> draft.setMaxPrice(draft.priceCap - priceStep()));
            this.priceUp = smallButton("+", () -> draft.setMaxPrice(draft.priceCap + priceStep()));
            this.buttons = List.of(levelDown, levelUp, priceDown, priceUp);
        }

        private static int priceStep() {
            return Minecraft.getInstance().hasShiftDown() ? 5 : 1;
        }

        private static Button smallButton(String label, Runnable action) {
            return Button.builder(Component.literal(label), b -> action.run()).size(CONTROL, CONTROL).build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
            Font font = Minecraft.getInstance().font;
            int left = getRowLeft();
            int right = left + getRowWidth();
            int top = getContentY();
            int height = ROW_HEIGHT - 2;
            int middle = top + height / 2;
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();

            // Background: green when ticked, light when hovered.
            if (draft.wanted) {
                g.fill(left, top, right, top + height, hovered ? 0x5530A030 : 0x40309030);
            } else if (hovered) {
                g.fill(left, top, right, top + height, 0x22FFFFFF);
            }

            // Checkbox.
            int boxX = left + 5;
            int boxY = middle - 5;
            g.fill(boxX, boxY, boxX + 10, boxY + 10, 0xFF000000);
            g.outline(boxX, boxY, 10, 10, draft.wanted ? 0xFF7FC97F : 0xFF8B8B8B);
            if (draft.wanted) g.fill(boxX + 2, boxY + 2, boxX + 8, boxY + 8, 0xFF7FC97F);

            // Name, with a star for recommended ones and a tag for server-added ones.
            int nameX = nameColumnX();
            int nameMax = worksOnColumnX() - nameX - 6;
            MutableComponent tag = null;
            if (info.plugin()) {
                tag = Component.translatable("villager-trade-finder.ui.tag.plugin").withStyle(ChatFormatting.LIGHT_PURPLE);
            } else if (info.serverCustom()) {
                tag = Component.translatable("villager-trade-finder.ui.tag.server").withStyle(ChatFormatting.LIGHT_PURPLE);
            }
            int tagWidth = tag == null ? 0 : font.width(tag) + 4;
            String name = draft.name();
            int available = nameMax - tagWidth - (info.recommended() ? 10 : 0);
            if (font.width(name) > available) {
                name = font.plainSubstrByWidth(name, Math.max(0, available - font.width("..."))) + "...";
            }
            int textY = middle - 4;
            g.text(font, name, nameX, textY, draft.wanted ? 0xFFFFFFFF : 0xFFD0D0D0);
            int afterName = nameX + font.width(name) + 3;
            if (info.recommended()) {
                g.text(font, Component.literal("★").withStyle(ChatFormatting.GOLD), afterName, textY, 0xFFFFAA00);
                afterName += 10;
            }
            if (tag != null) {
                g.text(font, tag, afterName + 1, textY, 0xFFFF55FF);
            }

            // Item icons for what it goes on.
            int iconX = worksOnColumnX();
            List<ItemStack> items = info.worksOn();
            int shown = Math.min(items.size(), items.size() > MAX_ICONS ? MAX_ICONS - 1 : MAX_ICONS);
            for (int i = 0; i < shown; i++) {
                g.item(items.get(i), iconX + i * (ICON + 1), middle - 8);
            }
            if (items.size() > shown) {
                g.text(font, "+" + (items.size() - shown), iconX + shown * (ICON + 1) + 2, textY, 0xFFA0A0A0);
            } else if (items.isEmpty()) {
                g.text(font, Component.translatable(info.plugin() ? "villager-trade-finder.ui.works-on.plugin" : "villager-trade-finder.ui.works-on.unknown"), iconX, textY, 0xFF808080);
            }

            // Level and max price: -/+ when ticked, plain grey values when not.
            Component levelText = levelName(draft.minLevel);
            Component priceText = Component.literal(String.valueOf(draft.priceCap));
            int levelX = levelColumnX();
            int priceX = priceColumnX();
            int buttonY = middle - CONTROL / 2;
            for (AbstractWidget button : buttons) button.setVisible(draft.wanted);
            if (draft.wanted) {
                levelDown.setPosition(levelX, buttonY);
                levelUp.setPosition(levelX + LEVEL_WIDTH - CONTROL, buttonY);
                priceDown.setPosition(priceX, buttonY);
                priceUp.setPosition(priceX + PRICE_WIDTH - CONTROL, buttonY);
                levelDown.active = draft.minLevel > 1;
                levelUp.active = draft.minLevel < draft.maxLevel();
                priceDown.active = draft.priceCap > 5;
                priceUp.active = draft.priceCap < 64;
                for (AbstractWidget button : buttons) button.extractRenderState(g);
            }
            int valueColor = draft.wanted ? 0xFFFFFFFF : 0xFF808080;
            g.centeredText(font, levelText, levelColumnCenter(), textY, valueColor);
            g.centeredText(font, priceText, priceColumnCenter(), textY, draft.wanted ? 0xFF7FFF7F : 0xFF808080);

            // Tooltip over the name or the icons.
            boolean overInfo = mouseY >= top && mouseY < top + height && mouseX >= nameX && mouseX < levelX - 2;
            if (overInfo) {
                g.setTooltipForNextFrame(font, tooltipLines(), Optional.empty(), mouseX, mouseY);
            }
        }

        private List<Component> tooltipLines() {
            List<Component> lines = new ArrayList<>();
            lines.add(draft.displayName().copy().withStyle(ChatFormatting.WHITE));
            if (info.recommended()) {
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.recommended").withStyle(ChatFormatting.GOLD));
            }
            if (info.plugin()) {
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.plugin").withStyle(ChatFormatting.LIGHT_PURPLE));
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.plugin-forget").withStyle(ChatFormatting.DARK_GRAY));
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.max-level", levelName(draft.maxLevel())).withStyle(ChatFormatting.GRAY));
                return lines;
            }
            if (info.serverCustom()) {
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.server", String.valueOf(info.id()))
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            if (info.worksOnNames().isEmpty()) {
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.works-on",
                        Component.translatable("villager-trade-finder.ui.works-on.unknown")).withStyle(ChatFormatting.GRAY));
            } else {
                MutableComponent list = Component.empty();
                for (int i = 0; i < info.worksOnNames().size(); i++) {
                    if (i > 0) list.append(", ");
                    list.append(info.worksOnNames().get(i));
                }
                lines.add(Component.translatable("villager-trade-finder.ui.tooltip.works-on", list).withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("villager-trade-finder.ui.tooltip.max-level", levelName(draft.maxLevel())).withStyle(ChatFormatting.GRAY));
            int[] range = EnchantInfo.priceRange(draft.enchantment, draft.minLevel);
            lines.add(Component.translatable("villager-trade-finder.ui.tooltip.price",
                    levelName(draft.minLevel), range[0], range[1])
                    .withStyle(ChatFormatting.GREEN));
            return lines;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (super.mouseClicked(event, doubleClick)) return true;
            if (event.button() == 1) {
                if (draft.isCustom()) {
                    onForget.accept(draft);
                    AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
                    return true;
                }
                return false;
            }
            draft.wanted = !draft.wanted;
            AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
            return true;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return buttons;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return buttons;
        }
    }
}
