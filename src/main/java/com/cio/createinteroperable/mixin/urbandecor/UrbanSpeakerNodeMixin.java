package com.cio.createinteroperable.mixin.urbandecor;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.grid.ApplianceGrid;
import com.cio.createinteroperable.grid.ApplianceNode;
import com.cio.createinteroperable.grid.ForeignNodeNbt;
import com.cio.createinteroperable.grid.GridConnection;
import com.cio.createinteroperable.grid.MeteredAppliance;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import com.cio.createinteroperable.urbandecor.UrbanSpeaker;
import com.cio.createinteroperable.urbandecor.UrbanSpeakers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.HashSet;
import java.util.Set;

/**
 * Urban Decor's speaker as a CIO appliance ({@link UrbanSpeaker}): the native (no-Crayfish)
 * power node, its own on/off switch, and whether it can play a radio wired to it (powered and
 * on). Losing power or being switched off silences it at once. Billed only while it plays
 * ({@link MeteredAppliance}). The Crayfish half is {@code UrbanSpeakerBlockEntityMixin}.
 *
 * <p>Urban Decor's block entity declares no saving, syncing or {@code setLevel} of its own, so
 * this mixin extends its superclass and adds real overrides (injecting into methods it doesn't
 * declare would silently do nothing). Name-targeted: nothing without Urban Decor.</p>
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block_entity.entity.SpeakerBlockEntity")
public abstract class UrbanSpeakerNodeMixin extends BlockEntity implements ApplianceNode, MeteredAppliance, UrbanSpeaker {

    @Unique private final Set<GridConnection> cioSpeaker$conns = new HashSet<>();
    @Unique private boolean cioSpeaker$powered;
    @Unique private boolean cioSpeaker$receiving;
    @Unique private boolean cioSpeaker$off;

    private UrbanSpeakerNodeMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Unique
    private BlockEntity cioSpeaker$be() {
        return (BlockEntity) (Object) this;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (!Mods.REFURBISHED_FURNITURE.present()) {
            ApplianceGrid.get(level).addNode(this);
        }
    }

    // --- the speaker --------------------------------------------------------------

    @Override
    public boolean cio$speakerOn() {
        return !this.cioSpeaker$off;
    }

    @Override
    public void cio$setSpeakerOn(boolean on) {
        if (this.cioSpeaker$off == !on) {
            return;
        }
        this.cioSpeaker$off = !on;
        cio$changed();
        if (!on) {
            UrbanSpeakers.silence(cioSpeaker$be());
        }
    }

    @Override
    public boolean cio$speakerLive() {
        return this.cioSpeaker$powered && !this.cioSpeaker$off;
    }

    @Unique
    private void cio$changed() {
        BlockEntity be = cioSpeaker$be();
        be.setChanged();
        Level level = be.getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 2);
        }
    }

    // --- the appliance node -------------------------------------------------------

    @Override
    public BlockEntity applianceOwner() {
        return cioSpeaker$be();
    }

    @Override
    public Set<GridConnection> applianceConnections() {
        return this.cioSpeaker$conns;
    }

    @Override
    public int applianceConnectionLimit() {
        return 6;
    }

    @Override
    public boolean appliancePowered() {
        return this.cioSpeaker$powered;
    }

    @Override
    public void setAppliancePowered(boolean powered) {
        if (this.cioSpeaker$powered == powered) {
            return;
        }
        this.cioSpeaker$powered = powered;
        cio$changed();
        if (!powered) {
            UrbanSpeakers.silence(cioSpeaker$be());
        }
    }

    @Override
    public boolean applianceReceivingPower() {
        return this.cioSpeaker$receiving;
    }

    @Override
    public void setApplianceReceivingPower(boolean receiving) {
        this.cioSpeaker$receiving = receiving;
    }

    @Override
    public boolean cio$isConsuming() {
        BlockEntity be = cioSpeaker$be();
        return be.getLevel() != null && TelephoneListeners.isSpeaker(be.getLevel().dimension(), be.getBlockPos());
    }

    // --- sync and saving ----------------------------------------------------------

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        return saveWithoutMetadata(provider);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putBoolean("CioSpeakerOff", this.cioSpeaker$off);
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$writeNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            writeApplianceNbt(tag);
            tag.putBoolean("CioPowered", this.cioSpeaker$powered);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        this.cioSpeaker$off = tag.getBoolean("CioSpeakerOff");
        if ((Object) this instanceof ForeignNodeNbt crayfish) {
            crayfish.cio$readNodeNbt(tag);
        } else if (!Mods.REFURBISHED_FURNITURE.present()) {
            readApplianceNbt(tag);
            this.cioSpeaker$powered = tag.getBoolean("CioPowered");
        }
    }
}
