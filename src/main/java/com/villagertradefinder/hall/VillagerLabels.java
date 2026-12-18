package com.villagertradefinder.hall;

import com.villagertradefinder.config.Settings;
import com.villagertradefinder.config.TradeFinderConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Small labels over villagers you can see: job and level, and the trade you searched for on
 * the Villagers tab. Drawn on the HUD at each villager's screen position, so they work
 * with any renderer. Villagers behind walls get no label.
 */
public final class VillagerLabels {

    private static final int PLAIN = 0xFFE0E0E0, MATCH = 0xFF7CFC7C, DIM = 0xFFA0A0A0, GOLD = 0xFFF2A93B;

    private VillagerLabels() {}

    private record Placed(KnownVillager v, double x, double y, double distance) {}

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Settings settings = TradeFinderConfig.get().settings;
        if (mc.player == null || mc.level == null || mc.gui.hud.isHidden() || !settings.showVillagerLabels) return;
        if (mc.gui.screen() != null) return;
        Camera camera = mc.gameRenderer.mainCamera();
        if (!camera.isInitialized()) return;

        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        double yaw = Math.toRadians(camera.yRot()), pitch = Math.toRadians(camera.xRot());
        Vec3 forward = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 up = right.cross(forward);
        double focal = (height / 2.0) / Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        List<Placed> placed = new ArrayList<>();
        for (KnownVillager v : VillagerMemory.all()) {
            Villager entity = VillagerMemory.loaded(v.id);
            if (entity == null || !VillagerMemory.visible(v.id)) continue;
            Vec3 head = entity.getPosition(partial).add(0, entity.getBbHeight() + 0.25, 0);
            double distance = head.distanceTo(camera.position());
            if (distance > settings.labelRange) continue;
            Vec3 rel = head.subtract(camera.position());
            double depth = rel.dot(forward);
            if (depth < 0.3) continue;
            double sx = width / 2.0 + rel.dot(right) * focal / depth;
            double sy = height / 2.0 - rel.dot(up) * focal / depth;
            if (sx < -50 || sx > width + 50 || sy < -20 || sy > height + 20) continue;
            placed.add(new Placed(v, sx, sy, distance));
        }
        for (Storage.Chest c : Storage.all()) {
            Vec3 top = new Vec3(c.x + 0.5, c.y + 1.2, c.z + 0.5);
            double distance = top.distanceTo(camera.position());
            if (distance > Math.min(12, settings.labelRange)) continue;
            Vec3 rel = top.subtract(camera.position());
            double depth = rel.dot(forward);
            if (depth < 0.3) continue;
            double sx = width / 2.0 + rel.dot(right) * focal / depth;
            double sy = height / 2.0 - rel.dot(up) * focal / depth;
            Component text = Component.translatable("villager-trade-finder.label.storage")
                    .append(": ").append(c.only.isEmpty() ? Component.translatable("villager-trade-finder.label.storage-any") : Component.literal(c.onlyText()));
            int w = mc.font.width(text);
            int x = (int) sx - w / 2, y = (int) sy - 10;
            g.fill(x - 2, y - 1, x + w + 2, y + 9, 0x90000000);
            g.text(mc.font, text, x, y, 0xFFC8A2FF);
        }

        // Far ones first so near labels sit on top.
        placed.sort(Comparator.comparingDouble(Placed::distance).reversed());
        for (Placed p : placed) draw(g, mc.font, p);
    }

    private static void draw(GuiGraphicsExtractor g, Font font, Placed p) {
        KnownVillager v = p.v();
        boolean match = VillagerMemory.matchesHighlight(v);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(VillagerMemory.professionName(v) + " · ")
                .append(Component.translatable("merchant.level." + Math.clamp(v.level, 1, 5))));

        String query = VillagerMemory.highlight.trim().toLowerCase(Locale.ROOT);
        KnownVillager.Trade hit = query.isEmpty() ? null : v.tradeMentioning(query);
        if (v.note != null) lines.add(Component.literal(v.note));
        if (hit != null) {
            lines.add(Component.literal(hit.text()));
        } else if (!v.tradesKnown()) {
            lines.add(Component.translatable("villager-trade-finder.label.trades-unknown"));
        } else if (p.distance() < 6) {
            // Close up: every trade.
            for (KnownVillager.Trade t : v.trades) lines.add(Component.literal((t.outOfStock() ? "✕ " : "") + t.text()));
        }

        int w = 0;
        for (Component line : lines) w = Math.max(w, font.width(line));
        int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int x = Math.clamp((int) p.x() - w / 2, 4, Math.max(4, screenWidth - w - 4)), y = Math.max(4, (int) p.y() - lines.size() * 10);
        g.fill(x - 3, y - 2, x + w + 3, y + lines.size() * 10, match ? 0xA0103010 : 0x90000000);
        if (match) {
            g.outline(x - 4, y - 3, w + 8, lines.size() * 10 + 4, 0xFF7CFC7C);
        }
        for (int i = 0; i < lines.size(); i++) {
            int colour = i == 0 ? (match ? MATCH : GOLD) : (v.tradesKnown() ? PLAIN : DIM);
            if (i > 0 && hit != null && lines.get(i).getString().equals(hit.text())) colour = MATCH;
            if (i == 1 && v.note != null) colour = 0xFF8FD3FF;
            g.text(font, lines.get(i), x, y + i * 10, colour);
        }
    }
}
