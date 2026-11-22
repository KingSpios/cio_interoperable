package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.ForeignNodeNbt;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.grid.ScalableAppliance;
import com.cio.createinteroperable.urbandecor.UrbanColdMenu;
import com.cio.createinteroperable.urbandecor.UrbanSwitchable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.cio.createinteroperable.urbandecor.UrbanCold;
import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;


/**
 * Urban Decor's fridge and freezer as CIO appliances: a node a Power Kit links to (the nub),
 * billed like their peers ({@code ApplianceLoads}: the row is 100 W and this scales it to the
 * fridge's 85 W, Beachparty's mini fridge, or the freezer's 150 W, Refurbished Furniture's).
 * A compressor: it draws whenever it is linked. Running (cooling, so the fridge and freezer
 * transforms count, see {@code UrbanDecorAppliances}) = powered. The Crayfish half is
 * {@code UrbanColdBlockEntityMixin}.
 *
 * <p>Urban Decor's storage block entity is shared with its cupboards, so only a fridge or
 * freezer block is a node ({@link #applianceValid}, connection limit 0 otherwise). It declares
 * its own save/load (injected at TAIL here) but no syncing (real overrides here, which send only
 * the power state and links, never the contents). It has no ticker, so the node registers itself
 * when the block entity enters a chunk ({@code Appliances.track}) or loads.</p>
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.StorageDecorBlockEntity")
public abstract class UrbanColdNodeMixin extends RandomizableContainerBlockEntity
        implements ApplianceNode, ScalableAppliance, MeteredAppliance, UrbanCold, UrbanSwitchable {

    @Unique private final Set<GridConnection> cioCold$conns = new HashSet<>();
    @Unique private boolean cioCold$powered;
    @Unique private boolean cioCold$receiving;
    @Unique private boolean cioCold$registered;
    @Unique private boolean cioCold$off;

    private UrbanColdNodeMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Unique
    private UrbanFixtures.Kind cioCold$kind() {
        return UrbanFixtures.kindOf(getBlockState());
    }

    @Override
    public boolean cio$isCold() {
        UrbanFixtures.Kind kind = cioCold$kind();
        return kind == UrbanFixtures.Kind.FRIDGE || kind == UrbanFixtures.Kind.FREEZER;
    }

    @Override
    public boolean cio$coldPowered() {
        cioCold$ensureRegistered();
        return this.cioCold$powered;
    }

    @Override
    public boolean cio$coldRunning() {
        return cio$coldPowered() && !this.cioCold$off;
    }

    // --- the switch and the billing ---------------------------------------------------

    @Override
    public boolean cio$switchedOn() {
        return !this.cioCold$off;
    }

    @Override
    public void cio$setSwitchedOn(boolean on) {
        if (this.cioCold$off == !on) {
            return;
        }
        this.cioCold$off = !on;
        setChanged();
        Level level = getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 2);
        }
    }

    @Override
    public boolean cio$switchPowered() {
        return this.cioCold$powered;
    }

    /** Billed while switched on, whether or not the grid powers it right now (demand, never supply). */
    @Override
    public boolean cio$isConsuming() {
        return cio$isCold() && !this.cioCold$off;
    }

    /** CIO's own menu for a fridge or freezer: the storage and a power rocker. */
    @Inject(method = "createMenu", at = @At("HEAD"), cancellable = true, require = 0)
    private void cioCold$menu(int id, Inventory inventory, CallbackInfoReturnable<AbstractContainerMenu> cir) {
        if (cio$isCold()) {
            cir.setReturnValue(new UrbanColdMenu(id, inventory, this, UrbanColdMenu.data(this, cioCold$kind() == UrbanFixtures.Kind.FREEZER)));
        }
    }

    /** On both sides: the client draws native nodes from its own grid. */
    @Unique
    private void cioCold$ensureRegistered() {
        if (this.cioCold$registered || Mods.REFURBISHED_FURNITURE.present() || !cio$isCold()) {
            return;
        }
        Level level = getLevel();
        if (level != null) {
            ApplianceGrid.get(level).addNode(this);
            this.cioCold$registered = true;
        }
    }

    // --- load -------------------------------------------------------------------------

    /** The fridge's 85 W or the freezer's 150 W, from the 100 W row. */
    @Override
    public double cio$loadScale() {
        return cioCold$kind() == UrbanFixtures.Kind.FREEZER ? 1.5 : 0.85;
    }

    // --- the appliance node --------------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return this;
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return this.cioCold$conns;
    }

    @Override
    public int applianceConnectionLimit() {
        return cio$isCold() ? 6 : 0;
    }

    @Override
    public boolean applianceValid() {
        if (isRemoved() || !cio$isCold()) {
            this.cioCold$registered = false;
            return false;
        }
        return true;
    }

    @Override
    public boolean appliancePowered() {
        return this.cioCold$powered;
    }

    @Override
    public void setAppliancePowered(boolean powered) {
        if (this.cioCold$powered == powered) {
            return;
        }
        this.cioCold$powered = powered;
        setChanged();
        Level level = getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 2);
        }
    }

    @Override
    public boolean applianceReceivingPower() {
        return this.cioCold$receiving;
    }

    @Override
    public void setApplianceReceivingPower(boolean receiving) {
        this.cioCold$receiving = receiving;
    }

    // --- sync and saving -------------------------------------------------------------

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return cio$isCold() ? ClientboundBlockEntityDataPacket.create(this) : super.getUpdatePacket();
    }

    /** Only the power state and the links: the client never needs a fridge's contents. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        if (!cio$isCold()) {
            return super.getUpdateTag(provider);
        }
        cioCold$ensureRegistered();
        CompoundTag tag = new CompoundTag();
        cioCold$writeNode(tag);
        return tag;
    }

    @Unique
    private void cioCold$writeNode(CompoundTag tag) {
        tag.putBoolean("CioPowered", this.cioCold$powered);
        tag.putBoolean("CioOff", this.cioCold$off);
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$writeNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
        }
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"), require = 0)
    private void cioCold$save(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        if (cio$isCold()) {
            cioCold$writeNode(tag);
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"), require = 0)
    private void cioCold$load(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        if (!tag.contains("CioPowered")) {
            return;
        }
        this.cioCold$powered = tag.getBoolean("CioPowered");
        this.cioCold$off = tag.getBoolean("CioOff");
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$readNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
        }
        cioCold$ensureRegistered();
    }
}
