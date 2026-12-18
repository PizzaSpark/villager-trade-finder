package com.villagertradefinder.mixin;

import com.villagertradefinder.Step;
import com.villagertradefinder.TradeFinder;
import com.villagertradefinder.hall.VillagerMemory;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks the two packets a villager conversation sends, right after each handler has moved onto
 * the game thread. During a search the trade screen never opens (we only need its list); while
 * buying a found trade it opens normally.
 */
@Mixin(ClientPacketListener.class)
abstract class MerchantPacketsMixin {

    private static final String ON_GAME_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread"
            + "(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleOpenScreen", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void villagerTradeFinder$skipTradeScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        boolean searching = TradeFinder.isRunning() && TradeFinder.step != Step.BUY;
        if (searching && packet.getType() == MenuType.MERCHANT) {
            ((ClientPacketListener) (Object) this).send(new ServerboundContainerClosePacket(packet.getContainerId()));
            ci.cancel();
        }
    }

    @Inject(method = "handleMerchantOffers", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void villagerTradeFinder$readOffers(ClientboundMerchantOffersPacket packet, CallbackInfo ci) {
        VillagerMemory.onOffers(packet.getOffers(), packet.getVillagerLevel());
        if (TradeFinder.step == Step.LISTEN) TradeFinder.onOffers(packet.getOffers(), packet.getVillagerXp());
    }
}
