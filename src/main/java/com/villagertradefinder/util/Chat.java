package com.villagertradefinder.util;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Lines for the player: chat messages and the action bar above the hotbar. */
public final class Chat {

    private Chat() {}

    /** A translated chat line in one colour. Quietly does nothing when no world is loaded. */
    public static void say(ChatFormatting colour, String key, Object... args) {
        say(Component.translatable(key, args).withStyle(colour));
    }

    public static void say(Component line) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null) me.sendSystemMessage(line);
    }

    public static void actionBar(Component text, boolean animated) {
        Minecraft.getInstance().gui.hud.setOverlayMessage(text, animated);
    }
}
