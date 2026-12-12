package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;

/**
 * One half of an Urban Decor bathtub, attached by {@code UrbanBathtubBlockMixin}.
 * Urban Decor's two halves are plain blocks; once both are in place (the tub is
 * "assembled") the <em>head</em> half's entity holds the water for the whole tub,
 * like Refurbished Furniture's bath: Create pipes can feed either half, and the
 * client renderer draws one rising surface across both.
 *
 * <p>The tub has no tap of its own, so filling is the pipe running into it: the
 * water level rises as the pipes deliver, a thin stream falls from the head end
 * while they do, and the tub stays full until it is bailed (bucket / bottle) or
 * the plug is pulled (sneak + empty hand). Sitting in a tub that is at least
 * {@link #BATH_LEVEL} full washes harmful effects off whoever sits there.
 */
public class UrbanBathtubBlockEntity extends BlockEntity {
    /** Fraction of the tub that must be full for sitting in it to count as a bath. */
    public static final float BATH_LEVEL = 0.4F;
    private static final int SYNC_INTERVAL = 4;
    private static final int DRAIN_MB_PER_TICK = 100;
    /** A delivery this recent (ticks) counts as the pipe still running. */
    private static final long POURING_WINDOW = 5L;
    /** Client: most the shown surface moves per tick, millibuckets. */
    private static final float SHOWN_STEP_MB = 80.0F;

    private final PipeFluidBuffer own = new PipeFluidBuffer(this, UrbanFixtures::supplyRequired,
            CIOConfig.UD_BATHTUB_CAPACITY_MB::get);
    private boolean draining;
    private boolean dirty;
    private boolean pouring;
    // client
    private float shownMb;
    private boolean shownInit;

    public UrbanBathtubBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_BATHTUB.get(), pos, state);
        own.onChange(() -> dirty = true);
    }

    // --- the two halves ----------------------------------------------------------

    public boolean isHead() {
        return getBlockState().hasProperty(BlockStateProperties.BED_PART)
                && getBlockState().getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;
    }

    public Direction facing() {
        return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    /** The other half's position (the foot lies behind the head along the facing). */
    public BlockPos otherPos() {
        return isHead() ? worldPosition.relative(facing().getOpposite()) : worldPosition.relative(facing());
    }

    /** Both halves stand together, facing the same way. */
    public boolean assembled() {
        if (level == null) {
            return false;
        }
        BlockState other = level.getBlockState(otherPos());
        BlockState self = getBlockState();
        return other.is(self.getBlock())
                && other.getValue(BlockStateProperties.BED_PART) != self.getValue(BlockStateProperties.BED_PART)
                && other.getValue(BlockStateProperties.HORIZONTAL_FACING) == self.getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    /** The head half's entity (this one if it is the head), or null if the tub is not assembled. */
    @Nullable
    public UrbanBathtubBlockEntity head() {
        if (!assembled()) {
            return null;
        }
        if (isHead()) {
            return this;
        }
        return level.getBlockEntity(otherPos()) instanceof UrbanBathtubBlockEntity head ? head : null;
    }

    /** The tub's shared water (held by the head half), or null if the tub is not assembled. */
    @Nullable
    public PipeFluidBuffer tank() {
        UrbanBathtubBlockEntity head = head();
        return head == null ? null : head.own;
    }

    /** Faces a pipe may feed this half from: anything but the top. */
    public boolean acceptsPipe(@Nullable Direction side) {
        return side != Direction.UP && assembled();
    }

    // --- water ---------------------------------------------------------------------

    public float ratio() {
        return Math.min(1.0F, own.amount() / (float) own.capacity());
    }

    /** Client: the surface as drawn this frame, 0..1 of the tub's depth. */
    public float shownRatio() {
        return Math.min(1.0F, shownMb / own.capacity());
    }

    public boolean isPouring() {
        return pouring;
    }

    public void toggleDraining() {
        draining = !draining;
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.6F, 0.7F);
        }
    }

    // --- ticking ---------------------------------------------------------------------

    public static void serverTick(Level level, BlockPos pos, BlockState state, UrbanBathtubBlockEntity tub) {
        if (!tub.isHead() || !tub.assembled()) {
            return;
        }
        if (tub.draining) {
            if (tub.own.take(DRAIN_MB_PER_TICK) == 0) {
                tub.draining = false;
            } else if (level.getGameTime() % 10 == 0) {
                level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.5F, 0.8F);
            }
        }
        boolean nowPouring = tub.own.deliveredWithin(POURING_WINDOW) && tub.own.amount() < tub.own.capacity();
        if (nowPouring != tub.pouring) {
            tub.pouring = nowPouring;
            tub.dirty = true;
        }
        if (tub.dirty && level.getGameTime() % SYNC_INTERVAL == 0) {
            tub.dirty = false;
            level.sendBlockUpdated(pos, state, state, 2);
        }
        if (level.getGameTime() % 20 == 0 && tub.ratio() >= BATH_LEVEL && CIOConfig.UD_BATH_CLEANSES.get()) {
            tub.cleanseSitters();
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, UrbanBathtubBlockEntity tub) {
        if (!tub.isHead()) {
            return;
        }
        float target = tub.own.amount();
        if (tub.shownMb < target) {
            tub.shownMb = Math.min(target, tub.shownMb + SHOWN_STEP_MB);
        } else if (tub.shownMb > target) {
            tub.shownMb = Math.max(target, tub.shownMb - SHOWN_STEP_MB);
        }
        if (tub.pouring) {
            // A thin stream falling from the head end wall into the tub.
            Direction face = tub.facing();
            double x = pos.getX() + 0.5 + face.getStepX() * 0.36 + (level.random.nextDouble() - 0.5) * 0.05;
            double z = pos.getZ() + 0.5 + face.getStepZ() * 0.36 + (level.random.nextDouble() - 0.5) * 0.05;
            level.addParticle(ParticleTypes.FALLING_WATER, x, pos.getY() + 0.97, z, 0, -0.05, 0);
            if (level.getGameTime() % 8 == 0) {
                level.addParticle(ParticleTypes.SPLASH, x, pos.getY() + 0.2 + tub.shownRatio() * 0.7, z, 0, 0.02, 0);
            }
        }
    }

    // --- bathing -----------------------------------------------------------------------

    /** Washes harmful effects off a player who has just got into the tub. */
    public void cleanse(Player player) {
        UrbanCleansing.removeHarmful(player);
    }

    /** Whoever is seated over either half. */
    private void cleanseSitters() {
        for (BlockPos half : new BlockPos[]{worldPosition, otherPos()}) {
            for (Player player : level.getEntitiesOfClass(Player.class, new AABB(half).inflate(0, 0.5, 0), Player::isPassenger)) {
                cleanse(player);
            }
        }
    }

    // --- sync / nbt ----------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        own.save(tag);
        tag.putBoolean("Pouring", pouring);
        tag.putBoolean("Draining", draining);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        own.load(tag);
        pouring = tag.getBoolean("Pouring");
        draining = tag.getBoolean("Draining");
        if (!shownInit) {
            // First sight of the tub (or a server load): start at the real level, not at empty.
            shownMb = own.amount();
            shownInit = true;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
