package com.cio.createinteroperable.mixin.letsdo;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.letsdo.LetsDoLampStates;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Set;

/**
 * Native (no-Crayfish) power node for Let's Do Furniture 1.1.7+'s street
 * lantern ({@code furniture:street_lantern}, now an {@code IronStreetLanternBlock}).
 * That block keeps its own {@code StreetLanternBlockEntity} for the flower pots,
 * so it can't take a {@code LetsDoLampBlockEntity} like the other lamps
 * ({@code LetsDoLampStates} excludes it); the node rides on Furniture's block
 * entity instead, the same way {@link GramophoneNodeMixin} does.
 *
 * <p>Only the head segment ({@code type = none}/{@code top}) is a node; Furniture
 * gives every pole segment a block entity too, and those report
 * {@link #applianceValid()} false so the grid drops them. The head's {@code lit}
 * blockstate is driven to {@link #appliancePowered()} every tick, and it is
 * billed its 3&nbsp;W only while lit. No manual toggle, as before.</p>
 *
 * <p>With Refurbished Furniture installed, {@code FurnitureStreetLanternBlockEntityMixin}
 * bolts Crayfish's {@code IModuleNode} on top and forwards here; only the
 * connection persistence + grid registration below are gated to the native path.
 * Name-targeted, non-required &mdash; a no-op without Let's Do Furniture 1.1.7+.</p>
 */
@Mixin(targets = "net.satisfy.furniture.core.block.entity.StreetLanternBlockEntity")
public abstract class FurnitureStreetLanternNodeMixin implements ApplianceNode, MeteredAppliance {

    @Unique private final Set<GridConnection> cioNode$conns = new HashSet<>();
    @Unique private boolean cioNode$powered;
    @Unique private boolean cioNode$receiving;
    @Unique private boolean cioNode$registered;

    @Unique
    private BlockEntity cioNode$be() {
        return (BlockEntity) (Object) this;
    }

    /** A head segment with the lamp integration on. */
    @Unique
    private boolean cioNode$managed() {
        return CIOConfig.LETSDO_LAMPS_REQUIRE_POWER.get()
                && LetsDoLampStates.isHeadSegment(cioNode$be().getBlockState());
    }

    /** Foreign BEs can't self-register from {@code setLevel}; hook every path that has a live level instead. */
    @Unique
    private void cioNode$ensureRegistered() {
        if (this.cioNode$registered || Mods.REFURBISHED_FURNITURE.present() || !cioNode$managed()) {
            return;
        }
        Level level = cioNode$be().getLevel();
        if (level != null && !level.isClientSide) {
            ApplianceGrid.get(level).addNode(this);
            this.cioNode$registered = true;
        }
    }

    // --- ApplianceNode ---------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return cioNode$be();
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return this.cioNode$conns;
    }

    @Override
    public int applianceConnectionLimit() {
        return 6;
    }

    @Override
    public boolean applianceValid() {
        if (cioNode$be().isRemoved() || !cioNode$managed()) {
            this.cioNode$registered = false;
            return false;
        }
        return true;
    }

    @Override
    public boolean appliancePowered() {
        return this.cioNode$powered;
    }

    @Override
    public void setAppliancePowered(boolean powered) {
        if (this.cioNode$powered == powered) {
            return;
        }
        this.cioNode$powered = powered;
        cioNode$be().setChanged();
        cio$applyLit();
    }

    @Override
    public boolean applianceReceivingPower() {
        return this.cioNode$receiving;
    }

    @Override
    public void setApplianceReceivingPower(boolean receiving) {
        this.cioNode$receiving = receiving;
    }

    /** Fold receiving&rarr;powered, then always repaint the light (it defaults lit). */
    @Override
    public void reconcileAppliancePower() {
        ApplianceNode.super.reconcileAppliancePower();
        cio$applyLit();
    }

    /** Drive the head's {@code lit} blockstate to the power state. */
    @Unique
    private void cio$applyLit() {
        BlockEntity be = cioNode$be();
        Level level = be.getLevel();
        if (level == null || level.isClientSide || !cioNode$managed()) {
            return;
        }
        BlockState state = be.getBlockState();
        Boolean lit = LetsDoLampStates.isLit(state);
        if (lit != null && lit != this.cioNode$powered) {
            level.setBlock(be.getBlockPos(), LetsDoLampStates.withLit(state, this.cioNode$powered), Block.UPDATE_ALL);
        }
    }

    // --- metered load: only while lit ------------------------------------

    @Override
    public boolean cio$isConsuming() {
        return this.cioNode$powered && cioNode$managed();
    }

    // --- registration / native persistence -------------------------------

    /** Sent when the lantern is placed or its chunk reaches a player, so a fresh lantern registers here. */
    @Inject(method = "getUpdateTag", at = @At("HEAD"), require = 0)
    private void cioNode$registerOnSync(HolderLookup.Provider provider, CallbackInfoReturnable<CompoundTag> cir) {
        cioNode$ensureRegistered();
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void cioNode$save(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
            tag.putBoolean("CioPowered", this.cioNode$powered);
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void cioNode$load(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
            this.cioNode$powered = tag.getBoolean("CioPowered");
        }
        cioNode$ensureRegistered();
    }
}
