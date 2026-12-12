package com.cio.createinteroperable.mixin.ccee;

import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Registers the pin of Urban Decor's speaker ({@link UrbanSpeakerPinMixin}) with Electro
 * Energetics once per loaded speaker, from its own ticker, as {@link BeachpartyRadioNodesMixin}
 * does for the radio.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.SpeakerBlockEntity")
abstract class UrbanSpeakerNodesMixin {

    @Unique
    private static final Set<BlockEntity> CIO$ENSURED = Collections.newSetFromMap(new WeakHashMap<>());

    @Inject(method = "tick", at = @At("HEAD"), require = 0)
    private static void cio$ensurePin(Level level, BlockPos pos, BlockState state, @Coerce BlockEntity be, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || CIO$ENSURED.contains(be)) {
            return;
        }
        if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
            device.ensureNodesExist(server, pos, state);
            CIO$ENSURED.add(be);
        }
    }
}
