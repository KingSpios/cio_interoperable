package com.cio.createinteroperable.mixin.letsdo;

import com.cio.createinteroperable.letsdo.BeachpartyRadio;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Beachparty Radio's visor ({@link BeachpartyRadio.Display}): the frequency, and the label
 * of the station heard, set by the radio receiver on the server, sent to clients in the block
 * entity's update packet ({@link RadioNodeMixin} makes the radio send one), drawn by
 * {@code BeachpartyRadioRenderer} (the frequency) and the tuning screen (the station).
 */
@Mixin(targets = "net.satisfy.beachparty.core.block.entity.RadioBlockEntity")
public abstract class RadioDisplayMixin implements BeachpartyRadio.Display {

    @Unique private String cioDisplay$text = "";
    @Unique private String cioDisplay$station = "";

    @Override
    public String cio$radioDisplay() {
        return this.cioDisplay$text;
    }

    @Override
    public String cio$radioStation() {
        return this.cioDisplay$station;
    }

    @Override
    public void cio$setRadioDisplay(String frequency, String station) {
        String text = frequency == null ? "" : frequency;
        String label = station == null ? "" : station;
        if (text.equals(this.cioDisplay$text) && label.equals(this.cioDisplay$station)) {
            return;
        }
        this.cioDisplay$text = text;
        this.cioDisplay$station = label;
        BlockEntity be = (BlockEntity) (Object) this;
        Level level = be.getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 2);
        }
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void cioDisplay$save(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        // Always written: an update packet has to clear the client's text too.
        tag.putString("CioDisplay", this.cioDisplay$text);
        tag.putString("CioStation", this.cioDisplay$station);
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void cioDisplay$load(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        this.cioDisplay$text = tag.getString("CioDisplay");
        this.cioDisplay$station = tag.getString("CioStation");
    }
}
