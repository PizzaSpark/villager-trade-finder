package com.villagertradefinder.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** A scrolling list of text lines, used for saved profiles and for the reroll history. */
public class TextList extends ObjectSelectionList<TextList.Line> {

    private final boolean selectable;
    private Consumer<Line> onSelect = line -> { };

    public TextList(Minecraft minecraft, int width, int height, int y, int rowHeight, boolean selectable) {
        super(minecraft, width, height, y, rowHeight);
        this.selectable = selectable;
    }

    public void onSelect(Consumer<Line> onSelect) {
        this.onSelect = onSelect;
    }

    public Line add(String key, Component left, Component right) {
        Line line = new Line(key, left, right);
        addEntry(line);
        return line;
    }

    public void clear() {
        clearEntries();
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

    public class Line extends ObjectSelectionList.Entry<Line> {
        public final String key;
        private final Component left;
        private final Component right;

        Line(String key, Component left, Component right) {
            this.key = key;
            this.left = left;
            this.right = right;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, boolean hovered) {
            Font font = Minecraft.getInstance().font;
            int x = getContentX() + 2;
            int y = getContentYMiddle() - 4;
            boolean selected = selectable && getSelected() == this;
            if (selected) {
                g.fill(getContentX(), getContentY(), getContentRight(), getContentBottom(), 0x40FFAA00);
            } else if (hovered && selectable) {
                g.fill(getContentX(), getContentY(), getContentRight(), getContentBottom(), 0x22FFFFFF);
            }
            int rightWidth = right == null ? 0 : font.width(right) + 6;
            int max = getContentWidth() - 4 - rightWidth;
            String text = left.getString();
            if (font.width(left) > max) {
                g.text(font, font.plainSubstrByWidth(text, Math.max(0, max - font.width("..."))) + "...", x, y, 0xFFD0D0D0);
            } else {
                g.text(font, left, x, y, selected ? 0xFFFFFFFF : 0xFFD0D0D0);
            }
            if (right != null) g.text(font, right, getContentRight() - font.width(right) - 2, y, 0xFF909090);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (!selectable) return false;
            setSelected(this);
            onSelect.accept(this);
            return true;
        }

        @Override
        public Component getNarration() {
            return left;
        }
    }
}
