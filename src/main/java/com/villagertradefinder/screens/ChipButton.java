package com.villagertradefinder.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/**
 * A small clickable label used for the screen's tabs and its filter chips.
 * Tabs draw as text with an underline when selected; chips draw as a filled pill.
 */
public class ChipButton extends AbstractWidget {

    public enum Style { TAB, CHIP }

    private final Style style;
    private final BooleanSupplier selected;
    private final Runnable onPress;

    public ChipButton(int x, int y, Component message, Style style, BooleanSupplier selected, Runnable onPress) {
        this(x, y, widthFor(message, style), message, style, selected, onPress);
    }

    public ChipButton(int x, int y, int width, Component message, Style style, BooleanSupplier selected, Runnable onPress) {
        super(x, y, width, style == Style.TAB ? 20 : 14, message);
        this.style = style;
        this.selected = selected;
        this.onPress = onPress;
    }

    public static int widthFor(Component message, Style style) {
        int textWidth = Minecraft.getInstance().font.width(message);
        return textWidth + (style == Style.TAB ? 12 : 10);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        Font font = Minecraft.getInstance().font;
        boolean isSelected = selected.getAsBoolean();
        boolean hovered = isHovered() || isFocused();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();

        if (style == Style.TAB) {
            int color = isSelected ? 0xFFFFFFFF : hovered ? 0xFFE0E0E0 : 0xFFA0A0A0;
            g.centeredText(font, getMessage(), x + w / 2, y + (h - 8) / 2, color);
            if (isSelected) {
                g.fill(x + 2, y + h - 2, x + w - 2, y + h, 0xFFFFFFFF);
            } else if (hovered) {
                g.fill(x + 2, y + h - 1, x + w - 2, y + h, 0xFF808080);
            }
        } else {
            int fill = isSelected ? 0xFF2F5F2F : 0xA0000000;
            int border = isSelected ? 0xFF7FC97F : hovered ? 0xFFB0B0B0 : 0xFF505050;
            int text = isSelected ? 0xFFFFFFFF : hovered ? 0xFFFFFFFF : 0xFFC8C8C8;
            g.fill(x, y, x + w, y + h, fill);
            g.outline(x, y, w, h, border);
            g.centeredText(font, getMessage(), x + w / 2, y + (h - 8) / 2 + 1, text);
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        onPress.run();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
