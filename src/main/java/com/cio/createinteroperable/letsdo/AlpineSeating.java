package com.cio.createinteroperable.letsdo;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.urbandecor.UrbanCleansing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Alpine Whispers' bathtub and privy: sitting, and what sitting does.
 *
 * <p>Alpine Whispers seats players with its own {@code ChairEntity}
 * ({@code GeneralUtil.onUse}); the privy already does that, the bathtub did not.
 * This reaches {@code onUse} by reflection (no compile-time dependency) so a
 * click on the tub's foot can seat the player exactly as its chairs do. While
 * seated, once a second: a privy cures Poison and food-poisoning Hunger (as every
 * toilet does), a tub at least {@link com.cio.createinteroperable.urbandecor.UrbanBathtubBlockEntity#BATH_LEVEL}
 * full washes every harmful effect off (as every bathtub does).
 * Touches no Alpine Whispers type, so it is safe on every install.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class AlpineSeating {
    private static final String CHAIR_ENTITY = "net.satisfy.alpinewhispers.core.entity.ChairEntity";
    private static final String UTIL = "net.satisfy.alpinewhispers.core.util.GeneralUtil";
    /** Same fraction as Urban Decor's tub. */
    private static final float BATH_LEVEL = 0.4F;

    private static MethodHandle onUse;
    private static boolean onUseLooked;

    private AlpineSeating() {
    }

    /** Seats the player on the clicked block like Alpine Whispers' chairs do; null if that failed or Alpine Whispers has no such method. */
    public static ItemInteractionResult sit(Level level, Player player, InteractionHand hand, BlockHitResult hit, double yOffset) {
        if (!onUseLooked) {
            onUseLooked = true;
            try {
                onUse = MethodHandles.publicLookup().findStatic(Class.forName(UTIL), "onUse",
                        MethodType.methodType(ItemInteractionResult.class, Level.class, Player.class,
                                InteractionHand.class, BlockHitResult.class, double.class));
            } catch (ReflectiveOperationException | LinkageError e) {
                onUse = null;
            }
        }
        if (onUse == null) {
            return null;
        }
        try {
            return (ItemInteractionResult) onUse.invokeExact(level, player, hand, hit, yOffset);
        } catch (Throwable t) {
            return null;
        }
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % 20 != 0) {
            return;
        }
        Entity vehicle = player.getVehicle();
        if (vehicle == null || !vehicle.getClass().getName().equals(CHAIR_ENTITY)) {
            return;
        }
        Level level = player.level();
        BlockPos at = vehicle.blockPosition();
        for (BlockPos pos : new BlockPos[]{at, at.below(), at.above()}) {
            BlockState state = level.getBlockState(pos);
            if (SinkStates.isBathtub(state)) {
                if (CIOConfig.UD_BATH_CLEANSES.get()
                        && level.getBlockEntity(SinkStates.bathtubHead(state, pos)) instanceof AlpineFixture.Bathtub tub
                        && tub.cio$fillRatio() >= BATH_LEVEL) {
                    UrbanCleansing.removeHarmful(player);
                }
                return;
            }
            var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (id.getNamespace().equals("alpinewhispers") && id.getPath().endsWith("privy")) {
                UrbanCleansing.curePoison(player);
                return;
            }
        }
    }
}
