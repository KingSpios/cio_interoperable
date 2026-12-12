package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.ForeignNodeNbt;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.mixin.AbstractFurnaceAccessor;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import com.cio.createinteroperable.urbandecor.UrbanFurnaces;
import com.cio.createinteroperable.urbandecor.UrbanOven;
import com.cio.createinteroperable.urbandecor.UrbanSwitchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.urbandecor.UrbanCookerMenu;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.HashSet;
import java.util.Set;

/**
 * Urban Decor's oven as a CIO appliance: it cooks only while a Power Kit powers it
 * and its switch is on, and then without fuel (Refurbished Furniture's stove runs
 * the same way and draws the same 1500 W, see {@code ApplianceLoads}). The switch is
 * the flip switch in its GUI ({@link UrbanSwitchable}). It draws power while it has
 * something to cook, never depending on whether it is powered ({@link UrbanFurnaces#hasWork}).
 * The Crayfish half is {@code UrbanOvenBlockEntityMixin}; the ticker wrapper is
 * {@code UrbanOvenBlockMixin}.
 *
 * <p>Urban Decor's oven and microwave use different block entity classes but the oven's is
 * shared with nothing else; the class declares no syncing or {@code setLevel} of its own, so
 * this mixin extends its superclass and adds real overrides. Name-targeted: nothing without
 * Urban Decor.</p>
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.SmokerDecorBlockEntity")
public abstract class UrbanOvenNodeMixin extends AbstractFurnaceBlockEntity
        implements ApplianceNode, MeteredAppliance, UrbanOven, UrbanSwitchable {

    @Unique private final Set<GridConnection> cioOven$conns = new HashSet<>();
    @Unique private boolean cioOven$powered;
    @Unique private boolean cioOven$receiving;
    @Unique private boolean cioOven$registered;
    @Unique private boolean cioOven$off;
    @Unique private boolean cioOven$work;

    private UrbanOvenNodeMixin(BlockEntityType<?> type, BlockPos pos, BlockState state,
                               RecipeType<? extends AbstractCookingRecipe> recipeType) {
        super(type, pos, state, recipeType);
    }

    @Unique
    private BlockEntity cioOven$be() {
        return (BlockEntity) (Object) this;
    }

    /** Whether this is an oven. */
    @Unique
    private boolean cioOven$isOven() {
        return UrbanFixtures.kindOf(cioOven$be().getBlockState()) == UrbanFixtures.Kind.OVEN;
    }

    /** Foreign BEs can't self-register from {@code setLevel}; hook every path that has a live level instead. */
    @Unique
    private void cioOven$ensureRegistered() {
        if (this.cioOven$registered || Mods.REFURBISHED_FURNITURE.present() || !cioOven$isOven()) {
            return;
        }
        Level level = cioOven$be().getLevel();
        if (level != null && !level.isClientSide) {
            ApplianceGrid.get(level).addNode(this);
            this.cioOven$registered = true;
        }
    }

    @Unique
    private void cioOven$changed() {
        BlockEntity be = cioOven$be();
        be.setChanged();
        Level level = be.getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 2);
        }
    }

    // --- the oven ----------------------------------------------------------------

    /**
     * A powered, switched-on oven with something to cook stays lit, so the furnace
     * cooks without touching the fuel slot; one that is off or unpowered is put out
     * and its tick skipped, which also keeps it from lighting itself from fuel.
     */
    @Override
    public boolean cio$ovenTick(Level level, BlockPos pos, BlockState state) {
        if (!cioOven$isOven()) {
            return true;
        }
        cioOven$ensureRegistered();
        this.cioOven$work = UrbanFurnaces.hasWork(level, this, false);
        AbstractFurnaceAccessor timers = (AbstractFurnaceAccessor) (Object) this;
        if (!this.cioOven$powered || this.cioOven$off) {
            timers.cio$setLitTime(0);
            if (state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT)) {
                level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, false), Block.UPDATE_ALL);
            }
            return false;
        }
        if (this.cioOven$work && timers.cio$getLitTime() < 2) {
            timers.cio$setLitTime(2);
            timers.cio$setLitDuration(2);
        }
        // The furnace only flips LIT when its burn state changes within one tick; ours is set before it
        // runs, so no change is ever seen and the lit model would never show. Light it here.
        if (this.cioOven$work && state.hasProperty(AbstractFurnaceBlock.LIT) && !state.getValue(AbstractFurnaceBlock.LIT)) {
            level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, true), Block.UPDATE_ALL);
        }
        return true;
    }

    /** Draws while it has something to cook and is switched on, whether or not the grid powers it right now. */
    @Override
    public boolean cio$isConsuming() {
        return cioOven$isOven() && !this.cioOven$off && this.cioOven$work;
    }

    // --- the switch ----------------------------------------------------------------

    @Override
    public boolean cio$switchedOn() {
        return !this.cioOven$off;
    }

    @Override
    public void cio$setSwitchedOn(boolean on) {
        if (this.cioOven$off == !on) {
            return;
        }
        this.cioOven$off = !on;
        cioOven$changed();
    }

    @Override
    public boolean cio$switchPowered() {
        return this.cioOven$powered;
    }

    // --- the appliance node --------------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return cioOven$be();
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return this.cioOven$conns;
    }

    @Override
    public int applianceConnectionLimit() {
        return cioOven$isOven() ? 6 : 0;
    }

    @Override
    public boolean applianceValid() {
        if (cioOven$be().isRemoved() || !cioOven$isOven()) {
            this.cioOven$registered = false;
            return false;
        }
        return true;
    }

    @Override
    public boolean appliancePowered() {
        return this.cioOven$powered;
    }

    @Override
    public void setAppliancePowered(boolean powered) {
        if (this.cioOven$powered == powered) {
            return;
        }
        this.cioOven$powered = powered;
        cioOven$changed();
    }

    @Override
    public boolean applianceReceivingPower() {
        return this.cioOven$receiving;
    }

    @Override
    public void setApplianceReceivingPower(boolean receiving) {
        this.cioOven$receiving = receiving;
    }

    // --- sync and saving -------------------------------------------------------------

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        cioOven$ensureRegistered();
        return saveWithoutMetadata(provider);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putBoolean("CioSwitchOff", this.cioOven$off);
        tag.putBoolean("CioPowered", this.cioOven$powered);
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$writeNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        this.cioOven$off = tag.getBoolean("CioSwitchOff");
        this.cioOven$powered = tag.getBoolean("CioPowered");
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$readNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
        }
        cioOven$ensureRegistered();
    }

    // --- CIO's cooker menu ----------------------------------------------------------

    /** Opens CIO's cooker menu (no fuel slot, a power switch) instead of the vanilla furnace one. */
    @Inject(method = "createMenu", at = @At("HEAD"), cancellable = true, require = 0)
    private void cioOven$cookerMenu(int id, Inventory inventory, CallbackInfoReturnable<AbstractContainerMenu> cir) {
        if (cioOven$isOven()) {
            cir.setReturnValue(UrbanCookerMenu.create(id, inventory, cioOven$be(),
                    ((AbstractFurnaceAccessor) (Object) this).cio$dataAccess(), this, UrbanCookerMenu.KIND_OVEN));
        }
    }
}
