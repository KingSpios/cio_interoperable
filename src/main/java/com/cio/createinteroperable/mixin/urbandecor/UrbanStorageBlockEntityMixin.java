package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.appliance.ApplianceTransforms;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Makes Urban Decor's freezer take only what it can do something with: food,
 * bottles, potions and buckets of water ({@link ApplianceTransforms#freezerAccepts}).
 * Urban Decor's storage block entity is shared with its cupboards and fridge, so
 * the block decides. It declares no {@code canPlaceItem}, so this mixin extends
 * its superclass and adds a real override; the chest menu, hoppers and the
 * shift-click all ask the container this way. Name-targeted: nothing without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.StorageDecorBlockEntity")
public abstract class UrbanStorageBlockEntityMixin extends RandomizableContainerBlockEntity {

    private UrbanStorageBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return UrbanFixtures.kindOf(getBlockState()) != UrbanFixtures.Kind.FREEZER
                || ApplianceTransforms.freezerAccepts(stack);
    }
}
