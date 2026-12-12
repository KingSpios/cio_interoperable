package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.cooking.CookingHeat;
import com.cio.createinteroperable.cooking.RefurbishedCooking;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Let's Do cooking vessels heat on a powered, switched-on Refurbished Furniture stove.
 *
 * <p>Each vessel asks {@code blockBelow.is(<mod>:allows_cooking)}, but the method doing it
 * moves between versions ({@code isBeingBurned}, {@code isHeated}, inline in Bakery's
 * {@code serverTick}, static in Meadow's fondue pot), so this wraps every
 * {@code BlockState.is(TagKey)} call in the targets and only adds "or a lit RF stove" when
 * the tag is an {@code allows_cooking} tag. Targets checked with javap: Farm &amp; Charm
 * 1.1.23/1.1.29 cooking pot + roaster, Candlelight 2.1.12 pan + large pot (2.1.15 extends
 * the Farm &amp; Charm classes, so nothing matches there and they inherit this), Bakery
 * 2.1.6/2.1.11 small cooking pot, Meadow 1.4.8/1.4.10 cooking cauldron + fondue pot. Herbal
 * Brews' kettle checks a holder set instead: {@code HerbalBrewsKettleStoveHeatMixin}.</p>
 *
 * <p>The handler is static, so it is valid in the static targets (Bakery {@code serverTick},
 * fondue {@code isHeated}) as well as the instance ones.</p>
 */
@Mixin(targets = {
        "net.satisfy.farm_and_charm.core.block.entity.CookingPotBlockEntity",
        "net.satisfy.farm_and_charm.core.block.entity.RoasterBlockEntity",
        "net.satisfy.candlelight.core.block.entity.CookingPanBlockEntity",
        "net.satisfy.candlelight.core.block.entity.LargeCookingPotBlockEntity",
        "net.satisfy.bakery.core.block.entity.SmallCookingPotBlockEntity",
        "net.satisfy.meadow.core.block.entity.CookingCauldronBlockEntity",
        "net.satisfy.meadow.core.block.FonduePotBlock"
}, remap = false)
public abstract class LetsDoVesselStoveHeatMixin {

    @WrapOperation(
            method = "*",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"),
            require = 0)
    private static boolean createinteroperable$refurbishedStoveHeats(BlockState state, TagKey<Block> tag, Operation<Boolean> original) {
        if (original.call(state, tag)) {
            return true;
        }
        return CookingHeat.isCookingTag(tag) && RefurbishedCooking.isLitStove(state);
    }
}
