package com.villagertradefinder;

import com.villagertradefinder.config.TradeFinderConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A small panel in the top left while searching: what it's doing, how many rerolls, how long,
 * lecterns left, and the last few books the librarian offered. Shows the result for a few
 * seconds when a trade is found.
 */
public final class StatusHud {

    private static final long FOUND_SHOW_MILLIS = 8000;

    private StatusHud() {}

    public static void render(GuiGraphicsExtractor g) {
        RotationTools.render();

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden() || !TradeFinderConfig.get().settings.showHud) return;
        if (com.villagertradefinder.hall.Leveler.isRunning()) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("villager-trade-finder.hud.leveling").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(com.villagertradefinder.hall.Leveler.status.copy().withStyle(ChatFormatting.WHITE)));
            lines.add(Component.translatable("villager-trade-finder.hud.leveling-stats",
                    com.villagertradefinder.hall.Leveler.villagersDone, com.villagertradefinder.hall.Leveler.tradesDone).withStyle(ChatFormatting.GRAY));
            for (var goal : com.villagertradefinder.hall.Leveler.goals) lines.add(goal.describe().copy().withStyle(ChatFormatting.DARK_GRAY));
            lines.add(Component.translatable("villager-trade-finder.hud.keys",
                    TradeFinderClient.startStopKeyName(), TradeFinderClient.pauseKeyName()).withStyle(ChatFormatting.DARK_GRAY));
            draw(g, mc, lines, false);
            return;
        }
        boolean running = TradeFinder.isRunning();
        boolean showFound = !running && TradeFinder.lastFound != null
                && System.currentTimeMillis() - TradeFinder.lastFoundMillis < FOUND_SHOW_MILLIS;
        if (!running && !showFound) return;

        Font font = mc.font;
        List<Component> lines = new ArrayList<>();
        if (showFound) {
            lines.add(Component.translatable("villager-trade-finder.hud.found").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
            lines.add(TradeFinder.lastFound);
        } else {
            boolean paused = TradeFinder.step == Step.PAUSED;
            lines.add(Component.translatable("villager-trade-finder.hud.title").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(TradeFinder.statusText().copy().withStyle(paused ? ChatFormatting.YELLOW : ChatFormatting.WHITE)));

            long seconds = TradeFinder.elapsedMillis() / 1000;
            String time = String.format("%d:%02d", seconds / 60, seconds % 60);
            double perMinute = seconds > 5 ? TradeFinder.rerolls * 60.0 / seconds : 0;
            lines.add(Component.translatable("villager-trade-finder.hud.stats", TradeFinder.rerolls, time,
                    String.format("%.1f", perMinute), TradeFinder.countWorkstations(mc.player)).withStyle(ChatFormatting.GRAY));

            Iterator<TradeFinder.Roll> rolls = TradeFinder.history.iterator();
            for (int i = 0; i < 3 && rolls.hasNext(); i++) {
                TradeFinder.Roll roll = rolls.next();
                Component books = roll.books().isEmpty()
                        ? Component.translatable("villager-trade-finder.hud.no-book").withStyle(ChatFormatting.DARK_GRAY)
                        : joined(roll.books());
                lines.add(Component.literal("#" + roll.number() + " ").withStyle(ChatFormatting.DARK_GRAY)
                        .append(books.copy().withStyle(ChatFormatting.GRAY)));
            }
            lines.add(Component.translatable("villager-trade-finder.hud.keys",
                    TradeFinderClient.startStopKeyName(), TradeFinderClient.pauseKeyName()).withStyle(ChatFormatting.DARK_GRAY));
        }

        draw(g, mc, lines, showFound);
    }

    private static void draw(GuiGraphicsExtractor g, Minecraft mc, List<Component> lines, boolean showFound) {
        Font font = mc.font;
        int width = 0;
        for (Component line : lines) width = Math.max(width, font.width(line));
        width = Math.min(width, mc.getWindow().getGuiScaledWidth() / 2);
        int x = 4;
        int y = 4;
        int height = lines.size() * 10 + 6;
        g.fill(x - 2, y - 2, x + width + 6, y + height - 2, 0x90000000);
        g.fill(x - 2, y - 2, x - 1, y + height - 2, showFound ? 0xFF55FF55 : 0xFFFFAA00);
        int lineY = y + 1;
        for (Component line : lines) {
            String text = line.getString();
            if (font.width(line) > width) {
                g.text(font, font.plainSubstrByWidth(text, width - font.width("...")) + "...", x + 2, lineY, 0xFFAAAAAA);
            } else {
                g.text(font, line, x + 2, lineY, 0xFFFFFFFF);
            }
            lineY += 10;
        }
    }

    private static Component joined(List<Component> parts) {
        var out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(parts.get(i));
        }
        return out;
    }
}
