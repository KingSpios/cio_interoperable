package com.cio.createinteroperable.thermal.steam;

import com.cio.createinteroperable.CIOFluids;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.thermal.climate.ClimatePlugs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Steam piped into an Advanced Chimneys chimney leaves through the top of its stack as WHITE smoke, whatever
 * Advanced Chimneys' own colour settings say.
 *
 * <p>Every chimney block takes steam on every face (a fluid capability registered on the block, so Create pipes
 * connect to it). Each chimney block a pipe fills keeps a small buffer and vents up to {@link #VENT_PER_TICK} mB/t.
 * The server tells players near the stack's top how hard it is venting ({@link ChimneySteamPacket}); their client
 * draws Advanced Chimneys' own smoke particle there, forced white ({@link ChimneySteamClient}). The steam is simply
 * released: no heat goes into any room. Advanced Chimneys is never compiled against: chimneys are recognised by
 * id ({@link ClimatePlugs#isAdvancedChimney}).</p>
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class ChimneySteam {
    /** Same as the Aircon Venter's steam side. */
    public static final int VENT_PER_TICK = 48;
    private static final int BUFFER_MB = VENT_PER_TICK * 4;
    /** How often clients near a venting stack are told about it, ticks. */
    public static final int SEND_INTERVAL_TICKS = 10;
    private static final double ACTIVITY_SMOOTHING = 0.1;
    private static final int MAX_STACK_HEIGHT = 64;

    private static final class Vent {
        int stored;
        double activity;
    }

    private static final Map<Level, Map<BlockPos, Vent>> VENTS = new WeakHashMap<>();

    private ChimneySteam() {
    }

    @SubscribeEvent
    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        List<Block> chimneys = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (ClimatePlugs.isAdvancedChimney(block)) {
                chimneys.add(block);
            }
        }
        if (chimneys.isEmpty()) {
            return;
        }
        event.registerBlock(Capabilities.FluidHandler.BLOCK,
                (level, pos, state, be, side) -> new Intake(level, pos.immutable()),
                chimneys.toArray(new Block[0]));
    }

    /** A chimney block's steam intake: takes steam only, gives nothing back. */
    private record Intake(Level level, BlockPos pos) implements IFluidHandler {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            Vent vent = level.isClientSide ? null : vents(level).get(pos);
            return vent == null || vent.stored <= 0 ? FluidStack.EMPTY
                    : new FluidStack(CIOFluids.STEAM_STILL.get(), vent.stored);
        }

        @Override
        public int getTankCapacity(int tank) {
            return BUFFER_MB;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return stack.getFluid() == CIOFluids.STEAM_STILL.get();
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty() || !isFluidValid(0, resource) || level.isClientSide) {
                return 0;
            }
            Map<BlockPos, Vent> vents = vents(level);
            Vent vent = vents.get(pos);
            int stored = vent == null ? 0 : vent.stored;
            int accepted = Math.min(resource.getAmount(), BUFFER_MB - stored);
            if (accepted > 0 && action.execute()) {
                if (vent == null) {
                    vent = new Vent();
                    vents.put(pos, vent);
                }
                vent.stored += accepted;
            }
            return Math.max(0, accepted);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    }

    private static Map<BlockPos, Vent> vents(Level level) {
        return VENTS.computeIfAbsent(level, l -> new HashMap<>());
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Map<BlockPos, Vent> vents = VENTS.get(level);
        if (vents == null || vents.isEmpty()) {
            return;
        }
        boolean send = level.getGameTime() % SEND_INTERVAL_TICKS == 0;
        Iterator<Map.Entry<BlockPos, Vent>> it = vents.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Vent> entry = it.next();
            BlockPos pos = entry.getKey();
            Vent vent = entry.getValue();
            if (!level.isLoaded(pos) || !ClimatePlugs.isAdvancedChimney(level.getBlockState(pos).getBlock())) {
                it.remove();
                continue;
            }
            int burnt = Math.min(vent.stored, VENT_PER_TICK);
            vent.stored -= burnt;
            vent.activity += ((double) burnt / VENT_PER_TICK - vent.activity) * ACTIVITY_SMOOTHING;
            if (vent.stored <= 0 && vent.activity < 0.01) {
                it.remove();
                continue;
            }
            if (send && vent.activity >= 0.02) {
                BlockPos top = topOfStack(level, pos);
                PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(top),
                        new ChimneySteamPacket(top, (float) vent.activity));
            }
        }
    }

    /** The highest chimney block of the stack {@code pos} belongs to: where the smoke comes out. */
    static BlockPos topOfStack(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = pos.mutable();
        for (int i = 0; i < MAX_STACK_HEIGHT; i++) {
            cursor.move(0, 1, 0);
            if (!ClimatePlugs.isAdvancedChimney(level.getBlockState(cursor).getBlock())) {
                cursor.move(0, -1, 0);
                return cursor.immutable();
            }
        }
        return cursor.immutable();
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            VENTS.remove(level);
        }
    }
}
