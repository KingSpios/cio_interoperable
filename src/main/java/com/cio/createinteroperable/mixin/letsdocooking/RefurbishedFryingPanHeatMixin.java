package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.cooking.PanHeatState;
import com.cio.createinteroperable.cooking.RefurbishedCooking;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mrcrayfish.furniture.refurbished.blockentity.FryingPanBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The frying pan's side of Let's Do heat: it holds CIO's cooking progress ({@link PanHeatState},
 * saved with the pan) and reads as cooking while Let's Do heat is under it. RF's
 * {@code ICookingBlock.isCooking()} default only asks an RF heating source below, so its four
 * callers in the pan (sizzle particles, the place sound in {@code setItem}, the frying audio and
 * its volume; javap, RF 1.0.22) are widened here rather than overriding the interface default.
 */
@Mixin(FryingPanBlockEntity.class)
public abstract class RefurbishedFryingPanHeatMixin implements PanHeatState {

    @Unique
    private int createinteroperable$heatProgress;

    @Override
    public int cio$heatProgress() {
        return this.createinteroperable$heatProgress;
    }

    @Override
    public void cio$setHeatProgress(int ticks) {
        this.createinteroperable$heatProgress = ticks;
    }

    @ModifyExpressionValue(
            method = {"spawnParticles", "setItem", "canPlayAudio", "getAudioVolume"},
            at = @At(value = "INVOKE",
                    target = "Lcom/mrcrayfish/furniture/refurbished/blockentity/FryingPanBlockEntity;isCooking()Z"),
            require = 0)
    private boolean createinteroperable$cookingOnCookingHeat(boolean cooking) {
        return cooking || RefurbishedCooking.cookingOnCookingHeat((FryingPanBlockEntity) (Object) this);
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void createinteroperable$saveHeat(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (this.createinteroperable$heatProgress > 0) {
            tag.putInt(PanHeatState.NBT_KEY, this.createinteroperable$heatProgress);
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void createinteroperable$loadHeat(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        this.createinteroperable$heatProgress = tag.getInt(PanHeatState.NBT_KEY);
    }
}
