package com.cio.createinteroperable.mixin;

import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.inventory.ContainerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * A furnace's burn timers, so a powered Urban Decor oven can keep itself lit
 * without fuel (see {@code mixin.urbandecor.UrbanOvenNodeMixin}).
 */
@Mixin(AbstractFurnaceBlockEntity.class)
public interface AbstractFurnaceAccessor {

    @Accessor("litTime")
    int cio$getLitTime();

    @Accessor("litTime")
    void cio$setLitTime(int litTime);

    @Accessor("litDuration")
    void cio$setLitDuration(int litDuration);

    /** The furnace's own synced numbers (lit time, lit duration, cooking progress, total), for CIO's cooker menu. */
    @Accessor("dataAccess")
    ContainerData cio$dataAccess();
}
