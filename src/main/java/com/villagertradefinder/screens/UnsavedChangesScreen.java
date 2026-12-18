package com.villagertradefinder.screens;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Asked when you close the trade finder with unsaved changes: save, discard, or keep editing. */
public class UnsavedChangesScreen extends Screen {

    private final Screen editor;
    private final Runnable save;
    private final Runnable discard;

    public UnsavedChangesScreen(Screen editor, Runnable save, Runnable discard) {
        super(Component.translatable("villager-trade-finder.ui.unsaved.title"));
        this.editor = editor;
        this.save = save;
        this.discard = discard;
    }

    @Override
    protected void init() {
        int buttonWidth = 110;
        int gap = 6;
        int total = buttonWidth * 3 + gap * 2;
        int x = (this.width - total) / 2;
        int y = this.height / 2 + 10;
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.unsaved.save"), b -> save.run())
                .bounds(x, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.unsaved.discard"), b -> discard.run())
                .bounds(x + buttonWidth + gap, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("villager-trade-finder.ui.unsaved.keep"), b -> onClose())
                .bounds(x + (buttonWidth + gap) * 2, y, buttonWidth, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 24, 0xFFFFFFFF);
        g.centeredText(this.font, Component.translatable("villager-trade-finder.ui.unsaved.message"),
                this.width / 2, this.height / 2 - 10, 0xFFC0C0C0);
        super.extractRenderState(g);
    }

    /** Esc or "Keep editing" goes back to the editor with the changes still there. */
    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(editor);
    }
}
