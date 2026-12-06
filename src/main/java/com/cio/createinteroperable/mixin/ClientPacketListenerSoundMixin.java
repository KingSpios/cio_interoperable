package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.telephone.client.TelephoneSoundClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the sounds the server sent while the client plays them, so the telephone relay
 * only reports sounds the server never heard ({@link TelephoneSoundClient}). Set after
 * the thread hand-off (the first call runs on the network thread and throws), cleared on
 * return.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerSoundMixin {
    @Inject(method = {"handleSoundEvent", "handleSoundEntityEvent"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
            shift = At.Shift.AFTER))
    private void cio$serverSoundStart(CallbackInfo ci) {
        TelephoneSoundClient.serverSound(true);
    }

    @Inject(method = {"handleSoundEvent", "handleSoundEntityEvent"}, at = @At("RETURN"))
    private void cio$serverSoundEnd(CallbackInfo ci) {
        TelephoneSoundClient.serverSound(false);
    }
}
