package com.cio.createinteroperable.appliance;

import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * One addon's appliances, seen through the universal wrapper. An adapter says
 * which of an addon's block entities are which {@link ApplianceKind}, where
 * their items are, and whether the appliance is running right now (a freezer
 * is only running while powered and switched on); everything CIO does to an
 * appliance's contents (see {@link ApplianceTransforms}) is written once against
 * this and so works for every addon's fridge and freezer.
 */
public interface ApplianceAdapter {

    /** The addon, for logs ("Urban Decor", "Refurbished Furniture"). */
    String addon();

    /** The kind of appliance {@code be} is, or null if it is none of this addon's. Must be cheap: called for every block entity that loads. */
    @Nullable
    ApplianceKind kind(BlockEntity be);

    /** The appliance's items. */
    Container items(BlockEntity be);

    /** Whether the appliance is running (cooling) now; progress only accrues while it is. */
    boolean running(BlockEntity be);
}
