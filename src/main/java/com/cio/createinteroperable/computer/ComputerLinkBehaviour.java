package com.cio.createinteroperable.computer;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import com.cio.createinteroperable.api.computer.ComputerLink;

/**
 * Added by every block entity that computers may drive (the Telephones and the
 * Tier 2&ndash;4 Power Kits). Server side it holds the block's
 * {@link ComputerLink}, created lazily on first use and dropped when the block
 * is broken or unloaded (Create calls {@link #unload} from both). Client side,
 * and on an install without a computer integration, it does nothing.
 */
public class ComputerLinkBehaviour extends BlockEntityBehaviour {

    public static final BehaviourType<ComputerLinkBehaviour> TYPE = new BehaviourType<>("cio_computer_link");

    @Nullable
    private ComputerLink link;
    private boolean asked;

    public ComputerLinkBehaviour(SmartBlockEntity be) {
        super(be);
    }

    @Override
    public BehaviourType<?> getType() {
        return TYPE;
    }

    @Override
    public void tick() {
        ComputerLink current = link();
        if (current != null) {
            current.serverTick();
        }
    }

    @Override
    public void unload() {
        if (link != null) {
            link.unload();
        }
        link = null;
        asked = false;
    }

    /** This block's link, created on first call; null client side or with no integration installed. */
    @Nullable
    public ComputerLink link() {
        Level level = getWorld();
        if (level == null || level.isClientSide || blockEntity.isRemoved()) {
            return null;
        }
        if (!asked) {
            asked = true;
            link = ComputerLinks.create(blockEntity);
        }
        return link;
    }

    /** The link of {@code be}, if it carries this behaviour and has one. */
    @Nullable
    public static ComputerLink linkOf(BlockEntity be) {
        if (be instanceof SmartBlockEntity smart) {
            ComputerLinkBehaviour behaviour = smart.getBehaviour(TYPE);
            if (behaviour != null) {
                return behaviour.link();
            }
        }
        return null;
    }

    /** Queues {@code name} on the computers {@code be} is mounted on; a no-op when it has no link. */
    public static void event(BlockEntity be, String name, Object... args) {
        ComputerLink link = linkOf(be);
        if (link != null) {
            link.event(name, args);
        }
    }
}
