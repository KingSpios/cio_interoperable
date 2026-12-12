package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.letsdo.AlpineFixture;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The cistern of an Urban Decor toilet, attached by {@code UrbanToiletBlockMixin}.
 * It works the way Refurbished Furniture's toilet does: it holds a bucket of
 * water (here filled by Create pipes, buckets and bottles rather than from thin
 * air), and with water in it a click on the top half flushes the items lying in
 * the bowl away, followed 40 ticks later by a splash.
 *
 * <p>The bowl shows the water: {@code UrbanToiletRenderer} draws a thin surface in
 * it that rises with the cistern (the bowl is only painted on the seat, so the
 * rise is less than a pixel). Sitting on the toilet cures poison (Poison, and the
 * Hunger of food poisoning), once when the player sits down and then every
 * second while seated.
 */
public class UrbanToiletBlockEntity extends BlockEntity {
    /** Refurbished Furniture's toilet splashes 40 ticks after a flush. */
    private static final int SPLASH_DELAY = 40;
    /** Height (in blocks) above which a click counts as on the cistern / bowl rim, as Refurbished Furniture's. */
    private static final double TOP_HALF = 0.625D;
    private static final int SYNC_INTERVAL = 4;

    private final PipeFluidBuffer tank = new PipeFluidBuffer(this, UrbanFixtures::supplyRequired,
            CIOConfig.UD_TOILET_CAPACITY_MB::get);
    private int splashIn;
    private boolean dirty;
    // client
    private float shownMb;
    private boolean shownInit;

    public UrbanToiletBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_TOILET.get(), pos, state);
        tank.onChange(() -> dirty = true);
    }

    public PipeFluidBuffer tank() {
        return tank;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, UrbanToiletBlockEntity toilet) {
        if (toilet.splashIn > 0 && --toilet.splashIn == 0 && toilet.tank.isSupplied() && level instanceof ServerLevel server) {
            Vec3 center = Vec3.atCenterOf(pos);
            server.sendParticles(ParticleTypes.SPLASH, center.x, center.y, center.z, 10, 0, 0, 0, 0);
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        if (toilet.dirty && level.getGameTime() % SYNC_INTERVAL == 0) {
            toilet.dirty = false;
            level.sendBlockUpdated(pos, state, state, 2);
        }
        if (level.getGameTime() % 20 == 0) {
            for (Player player : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(0, 0.5, 0), Player::isPassenger)) {
                cure(player);
            }
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, UrbanToiletBlockEntity toilet) {
        float target = toilet.tank.amount();
        float step = Math.max(10.0F, toilet.tank.capacity() / 40.0F);
        if (toilet.shownMb < target) {
            toilet.shownMb = Math.min(target, toilet.shownMb + step);
        } else if (toilet.shownMb > target) {
            toilet.shownMb = Math.max(target, toilet.shownMb - step);
        }
    }

    /** Client: how full the bowl is drawn this frame, 0..1. */
    public float shownRatio() {
        return Math.min(1.0F, shownMb / tank.capacity());
    }

    /** Sitting on a toilet: no more poison, nor the hunger of food poisoning. */
    public static void cure(Player player) {
        UrbanCleansing.curePoison(player);
    }

    /**
     * An empty-handed click at height {@code hitY} (blocks above the toilet's floor):
     * flushes the items in the bowl if there are any. Null = not a flush (the
     * click carries on to sitting).
     */
    public InteractionResult useEmptyHand(Player player, double hitY) {
        if (level == null || !hasItemsToFlush(hitY)) {
            return null;
        }
        if (!tank.isSupplied()) {
            AlpineFixture.refuse(level, player, tank, worldPosition);
            return InteractionResult.CONSUME;
        }
        itemsInBowl().forEach(ItemEntity::discard);
        splashIn = SPLASH_DELAY;
        level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 0.8F);
        return InteractionResult.SUCCESS;
    }

    /** Whether a click at this height is a flush attempt (the server decides the outcome). */
    public boolean hasItemsToFlush(double hitY) {
        return level != null && hitY > TOP_HALF && !itemsInBowl().isEmpty();
    }

    private List<ItemEntity> itemsInBowl() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(worldPosition));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tank.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tank.load(tag);
        if (!shownInit) {
            shownMb = tank.amount();
            shownInit = true;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
