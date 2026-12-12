package com.cio.createinteroperable.thermal.steam.client;

import com.cio.createinteroperable.CIOParticles;
import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import com.cio.createinteroperable.thermal.steam.ChimneySteam;

/**
 * Draws the white smoke for {@link ChimneySteam}: while a stack is venting, every {@link #PUFF_INTERVAL_TICKS}
 * ticks, Advanced Chimneys' own {@code ModernSmokeParticle.generate} at the stack's top with a white {@code Smoke}.
 * Every {@code Smoke} made here is remembered in {@link #WHITE}, and {@code AdChimneysSteamSmokeMixin} keeps
 * particles made from one white (their colour would otherwise come from Advanced Chimneys' colour settings, or be
 * tinted by a painted chimney).
 *
 * <p>Advanced Chimneys is reached by reflection (CIO does not compile against it); if anything there is missing,
 * this falls back to CIO's own white steam puff.</p>
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class ChimneySteamClient {
    private static final int PUFF_INTERVAL_TICKS = 2;
    /** A stack keeps smoking this long past its last update from the server. */
    private static final int HOLD_TICKS = ChimneySteam.SEND_INTERVAL_TICKS * 2 + 5;
    private static final int WHITE_ARGB = 0xFFFFFFFF;

    /** The {@code Smoke} objects this class made: particles built from them stay white. */
    public static final Set<Object> WHITE = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private record Stack(float strength, long until) {
    }

    private static final Map<BlockPos, Stack> STACKS = new HashMap<>();

    private static boolean resolved;
    private static Constructor<?> smokeCtor;
    private static Method colorFrom;
    private static Method windAt;
    private static Method generate;

    private ChimneySteamClient() {
    }

    public static void vent(BlockPos top, float strength) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        STACKS.put(top, new Stack(strength, level.getGameTime() + HOLD_TICKS));
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            STACKS.clear();
            return;
        }
        if (STACKS.isEmpty() || Minecraft.getInstance().isPaused()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<Map.Entry<BlockPos, Stack>> it = STACKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Stack> entry = it.next();
            if (now > entry.getValue().until()) {
                it.remove();
                continue;
            }
            if ((now + entry.getKey().hashCode()) % PUFF_INTERVAL_TICKS == 0) {
                puff(level, entry.getKey(), entry.getValue().strength());
            }
        }
    }

    private static void puff(ClientLevel level, BlockPos top, float strength) {
        if (resolve()) {
            try {
                Object white = colorFrom.invoke(null, WHITE_ARGB);
                // amount (particles per puff), intensity, scale: a steady white plume growing with the flow.
                Object smoke = smokeCtor.newInstance(0.5f + 2.0f * strength, 0.4f + 0.6f * strength, 2.0f, white);
                WHITE.add(smoke);
                Object wind = windAt.invoke(null, level, top);
                generate.invoke(null, level, wind, smoke, top, 1.0f);
                return;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
                CreateInteroperable.LOGGER.warn("[Create: Interoperable] Advanced Chimneys smoke unavailable, using plain steam: {}",
                        broken.toString());
                generate = null;
            }
        }
        double x = top.getX() + 0.5 + (level.random.nextDouble() - 0.5) * 0.3;
        double z = top.getZ() + 0.5 + (level.random.nextDouble() - 0.5) * 0.3;
        level.addParticle(CIOParticles.RADIATOR_SMOKE.get(), x, top.getY() + 1.05, z, 0.0, 0.03 + 0.04 * strength, 0.0);
    }

    private static boolean resolve() {
        if (!resolved) {
            resolved = true;
            try {
                Class<?> smoke = Class.forName("com.endertech.minecraft.mods.adchimneys.smoke.Smoke");
                Class<?> color = Class.forName("com.endertech.minecraft.forge.configs.ColorARGB");
                Class<?> wind = Class.forName("com.endertech.minecraft.forge.world.IWind");
                Class<?> world = Class.forName("com.endertech.minecraft.forge.world.GameWorld");
                Class<?> particle = Class.forName("com.endertech.minecraft.mods.adchimneys.particles.ModernSmokeParticle");
                smokeCtor = smoke.getConstructor(float.class, float.class, float.class, color);
                colorFrom = color.getMethod("from", int.class);
                windAt = world.getMethod("getWindAt", Level.class, BlockPos.class);
                generate = particle.getMethod("generate", Level.class, wind, smoke, BlockPos.class, float.class);
            } catch (ReflectiveOperationException | LinkageError missing) {
                CreateInteroperable.LOGGER.warn("[Create: Interoperable] Advanced Chimneys smoke API not found, using plain steam: {}",
                        missing.toString());
                generate = null;
            }
        }
        return generate != null;
    }
}
