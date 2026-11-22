package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.appliance.Appliances;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the universal appliance wrapper ({@link Appliances}) about every block
 * entity as it enters a chunk (placed, or loaded with the chunk), so it can drive
 * any addon's fridge and freezer without a mixin per addon.
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkAppliancesMixin {

    @Inject(method = "setBlockEntity", at = @At("TAIL"))
    private void cio$trackAppliance(BlockEntity blockEntity, CallbackInfo ci) {
        Appliances.track(blockEntity);
    }
}
