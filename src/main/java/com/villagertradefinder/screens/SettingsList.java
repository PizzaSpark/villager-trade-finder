package com.villagertradefinder.screens;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** The Settings tab: section headings, each followed by full-width toggles and sliders. */
public class SettingsList extends ContainerObjectSelectionList<SettingsList.Entry> {

    private static final int ROW_HEIGHT = 24;
    private static final int MAX_WIDTH = 310;

    public SettingsList(Minecraft minecraft, int width, int height, int y) {
        super(minecraft, width, height, y, ROW_HEIGHT);
    }

    @Override
    public int getRowWidth() {
        return Math.min(MAX_WIDTH, getWidth() - 24);
    }

    @Override
    protected int scrollBarX() {
        return getRowLeft() + getRowWidth() + 8;
    }

    public void header(String key) {
        addEntry(new Header(Component.translatable("villager-trade-finder.ui.section." + key)));
    }

    /** An on/off button. {@code active} greys it out when another setting makes it pointless. */
    public void toggle(String key, boolean value, Consumer<Boolean> onChange, BooleanSupplier active, Supplier<Boolean> current) {
        CycleButton<Boolean> button = CycleButton.onOffBuilder(value)
                .create(0, 0, getRowWidth(), 20, Component.translatable("villager-trade-finder.ui.setting." + key),
                        (b, newValue) -> onChange.accept(newValue));
        button.setTooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.setting." + key + ".tooltip")));
        addEntry(new WidgetRow(button, active, () -> {
            if (button.getValue() != current.get()) button.setValue(current.get());
        }));
    }

    /** A slider for a whole number from {@code min} to {@code max}. */
    public void slider(String key, int min, int max, IntSupplier value, IntConsumer onChange, IntFunction<Component> format, BooleanSupplier active) {
        IntSlider slider = new IntSlider(getRowWidth(), Component.translatable("villager-trade-finder.ui.setting." + key),
                min, max, value.getAsInt(), onChange, format);
        slider.setTooltip(Tooltip.create(Component.translatable("villager-trade-finder.ui.setting." + key + ".tooltip")));
        addEntry(new WidgetRow(slider, active, () -> { }));
    }

    public abstract static class Entry extends ContainerObjectSelectionList.Entry<Entry> {}

    private class Header extends Entry {
        private final Component text;

        Header(Component text) {
            this.text = text.copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
            var font = Minecraft.getInstance().font;
            int y = getContentY() + getContentHeight() - 11;
            g.text(font, text, getRowLeft(), y, 0xFFFFFFFF);
            int lineX = getRowLeft() + font.width(text) + 6;
            g.fill(lineX, y + 4, getRowLeft() + getRowWidth(), y + 5, 0x40FFFFFF);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    private class WidgetRow extends Entry {
        private final AbstractWidget widget;
        private final BooleanSupplier active;
        private final Runnable refresh;

        WidgetRow(AbstractWidget widget, BooleanSupplier active, Runnable refresh) {
            this.widget = widget;
            this.active = active;
            this.refresh = refresh;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
            refresh.run();
            widget.active = active.getAsBoolean();
            widget.setPosition(getRowLeft(), getContentY() + 1);
            widget.setWidth(getRowWidth());
            widget.extractRenderState(g);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(widget);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(widget);
        }
    }

    /** Vanilla slider showing "Label: value", stepping in whole numbers. */
    static class IntSlider extends AbstractSliderButton {
        private final Component label;
        private final int min;
        private final int max;
        private final IntConsumer onChange;
        private final IntFunction<Component> format;

        IntSlider(int width, Component label, int min, int max, int value, IntConsumer onChange, IntFunction<Component> format) {
            super(0, 0, width, 20, Component.empty(), (Math.clamp(value, min, max) - min) / (double) (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            this.format = format;
            updateMessage();
        }

        private int intValue() {
            return min + (int) Math.round(this.value * (max - min));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("options.generic_value", label, format.apply(intValue())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(intValue());
        }
    }
}
