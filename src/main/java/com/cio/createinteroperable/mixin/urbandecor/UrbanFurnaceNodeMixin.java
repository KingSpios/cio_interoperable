package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.ForeignNodeNbt;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.grid.ScalableAppliance;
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
 * Urban Decor's microwave and stove as CIO appliances, the oven ({@link UrbanOvenNodeMixin})
 * on the furnace block entity they share: each cooks only while a Power Kit powers it and its
 * switch is on, without fuel, and draws power while it has something to cook. The stove runs
 * at full speed and draws 1500 W; the microwave takes twice as long (every other furnace tick
 * is skipped) and draws half, 750 W ({@link ScalableAppliance} scales the row's 750 W for the
 * stove). The Crayfish half is {@code UrbanFurnaceBlockEntityMixin}; the ticker wrapper is
 * {@code UrbanFurnaceBlockMixin}. Name-targeted: nothing without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.FurnaceDecorBlockEntity")
public abstract class UrbanFurnaceNodeMixin extends AbstractFurnaceBlockEntity
        implements ApplianceNode, MeteredAppliance, ScalableAppliance, UrbanOven, UrbanSwitchable {

    @Unique private final Set<GridConnection> cioFn$conns = new HashSet<>();
    @Unique private boolean cioFn$powered;
    @Unique private boolean cioFn$receiving;
    @Unique private boolean cioFn$registered;
    @Unique private boolean cioFn$off;
    @Unique private boolean cioFn$work;

    private UrbanFurnaceNodeMixin(BlockEntityType<?> type, BlockPos pos, BlockState state,
                               RecipeType<? extends AbstractCookingRecipe> recipeType) {
        super(type, pos, state, recipeType);
    }

    @Unique
    private BlockEntity cioFn$be() {
        return (BlockEntity) (Object) this;
    }

    /** Whether this is a microwave or a stove (they share this block entity class). */
    @Unique
    private boolean cioFn$isManaged() {
        UrbanFixtures.Kind kind = UrbanFixtures.kindOf(cioFn$be().getBlockState());
        return kind == UrbanFixtures.Kind.MICROWAVE || kind == UrbanFixtures.Kind.STOVE;
    }

    /** The microwave cooks at half the stove's speed. */
    @Unique
    private boolean cioFn$isMicrowave() {
        return UrbanFixtures.kindOf(cioFn$be().getBlockState()) == UrbanFixtures.Kind.MICROWAVE;
    }

    /** Foreign BEs can't self-register from {@code setLevel}; hook every path that has a live level instead. */
    @Unique
    private void cioFn$ensureRegistered() {
        if (this.cioFn$registered || Mods.REFURBISHED_FURNITURE.present() || !cioFn$isManaged()) {
            return;
        }
        Level level = cioFn$be().getLevel();
        if (level != null && !level.isClientSide) {
            ApplianceGrid.get(level).addNode(this);
            this.cioFn$registered = true;
        }
    }

    @Unique
    private void cioFn$changed() {
        BlockEntity be = cioFn$be();
        be.setChanged();
        Level level = be.getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 2);
        }
    }

    // --- the furnace ----------------------------------------------------------------

    /**
     * A powered, switched-on oven with something to cook stays lit, so the furnace
     * cooks without touching the fuel slot; one that is off or unpowered is put out
     * and its tick skipped, which also keeps it from lighting itself from fuel.
     */
    @Override
    public boolean cio$ovenTick(Level level, BlockPos pos, BlockState state) {
        if (!cioFn$isManaged()) {
            return true;
        }
        cioFn$ensureRegistered();
        this.cioFn$work = UrbanFurnaces.hasWork(level, this, true);
        AbstractFurnaceAccessor timers = (AbstractFurnaceAccessor) (Object) this;
        if (!this.cioFn$powered || this.cioFn$off) {
            timers.cio$setLitTime(0);
            if (state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT)) {
                level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, false), Block.UPDATE_ALL);
            }
            return false;
        }
        if (this.cioFn$work && timers.cio$getLitTime() < 2) {
            timers.cio$setLitTime(2);
            timers.cio$setLitDuration(2);
        }
        // The furnace only flips LIT when its burn state changes within one tick; ours is set before it
        // runs, so no change is ever seen and the lit model would never show. Light it here.
        if (this.cioFn$work && state.hasProperty(AbstractFurnaceBlock.LIT) && !state.getValue(AbstractFurnaceBlock.LIT)) {
            level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, true), Block.UPDATE_ALL);
        }
        // The microwave is half speed: the furnace only ticks every other game tick.
        return !cioFn$isMicrowave() || (level.getGameTime() & 1L) == 0L;
    }

    /** The row is the microwave's 750 W; the stove draws twice that. */
    @Override
    public double cio$loadScale() {
        return cioFn$isMicrowave() ? 1.0 : 2.0;
    }

    /** Draws while it has something to cook and is switched on, whether or not the grid powers it right now. */
    @Override
    public boolean cio$isConsuming() {
        return cioFn$isManaged() && !this.cioFn$off && this.cioFn$work;
    }

    // --- the switch ----------------------------------------------------------------

    @Override
    public boolean cio$switchedOn() {
        return !this.cioFn$off;
    }

    @Override
    public void cio$setSwitchedOn(boolean on) {
        if (this.cioFn$off == !on) {
            return;
        }
        this.cioFn$off = !on;
        cioFn$changed();
    }

    @Override
    public boolean cio$switchPowered() {
        return this.cioFn$powered;
    }

    // --- the appliance node --------------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return cioFn$be();
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return this.cioFn$conns;
    }

    @Override
    public int applianceConnectionLimit() {
        return cioFn$isManaged() ? 6 : 0;
    }

    @Override
    public boolean applianceValid() {
        if (cioFn$be().isRemoved() || !cioFn$isManaged()) {
            this.cioFn$registered = false;
            return false;
        }
        return true;
    }

    @Override
    public boolean appliancePowered() {
        return this.cioFn$powered;
    }

    @Override
    public void setAppliancePowered(boolean powered) {
        if (this.cioFn$powered == powered) {
            return;
        }
        this.cioFn$powered = powered;
        cioFn$changed();
    }

    @Override
    public boolean applianceReceivingPower() {
        return this.cioFn$receiving;
    }

    @Override
    public void setApplianceReceivingPower(boolean receiving) {
        this.cioFn$receiving = receiving;
    }

    // --- sync and saving -------------------------------------------------------------

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        cioFn$ensureRegistered();
        return saveWithoutMetadata(provider);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putBoolean("CioSwitchOff", this.cioFn$off);
        tag.putBoolean("CioPowered", this.cioFn$powered);
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$writeNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        this.cioFn$off = tag.getBoolean("CioSwitchOff");
        this.cioFn$powered = tag.getBoolean("CioPowered");
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$readNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
        }
        cioFn$ensureRegistered();
    }

    // --- CIO's cooker menu ----------------------------------------------------------

    /** Opens CIO's cooker menu (no fuel slot, a power switch) instead of the vanilla furnace one. */
    @Inject(method = "createMenu", at = @At("HEAD"), cancellable = true, require = 0)
    private void cioFn$cookerMenu(int id, Inventory inventory, CallbackInfoReturnable<AbstractContainerMenu> cir) {
        if (cioFn$isManaged()) {
            cir.setReturnValue(UrbanCookerMenu.create(id, inventory, cioFn$be(),
                    ((AbstractFurnaceAccessor) (Object) this).cio$dataAccess(), this, cioFn$isMicrowave() ? UrbanCookerMenu.KIND_MICROWAVE : UrbanCookerMenu.KIND_STOVE));
        }
    }
}
