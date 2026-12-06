package com.cio.createinteroperable.telephone.ccee.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.newclear.ccceaddon.client.FanSoundInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * The Radio Telephone Exchange hums like the ComputerCraft CEE Addon's Electric Computer:
 * this is the addon's own {@code CEEComputerSounds.clientTick} (read from its 1.0.0+314b2cb
 * jar) driven by "the exchange is on" instead of the computer's state, with the addon's
 * own {@code FanSoundInstance}. Switching on plays the startup sound (0.3) and, 126 ticks in,
 * hands over to the fan loop with a 20-tick cross-fade; switching off plays the shutdown
 * sound (0.238) and cuts the fan short. As in the addon, a box already on when it comes
 * into view just starts its fan, no startup. The server side (its chatter) is in
 * {@link CommsRelayBlockEntity}.
 *
 * <p>{@code FanSoundInstance} is addon internals (a stub in {@code src/ccceStubs}), so every
 * call is fenced: if a later addon changes it, this logs once and the box goes quiet.</p>
 */
public final class CommsRelaySoundClient {
    private static final int FAN_DELAY_TICKS = 126;
    private static final int HANDOVER_TICKS = 20;
    private static final float SHUTDOWN_VOLUME = 0.238f;
    private static final float STARTUP_VOLUME = 0.3f;

    private static final Map<BlockPos, FanSoundInstance> FANS = new HashMap<>();
    private static final Map<BlockPos, FanSoundInstance> STARTUPS = new HashMap<>();
    private static final Map<BlockPos, FanSoundInstance> SHUTDOWNS = new HashMap<>();
    private static final Map<BlockPos, Integer> DELAYS = new HashMap<>();
    private static final Map<BlockPos, Boolean> WAS_ON = new HashMap<>();
    private static boolean broken;

    private CommsRelaySoundClient() {
    }

    /** One client tick of the box at {@code pos}, which is {@code on} or not. */
    public static void tick(BlockPos at, boolean on) {
        if (broken || Minecraft.getInstance().level == null) {
            return;
        }
        try {
            run(at.immutable(), on);
        } catch (LinkageError | RuntimeException e) {
            broken = true;
            forgetAll();
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: Radio Telephone Exchanges "
                    + "no longer make computer sounds", e);
        }
    }

    private static void run(BlockPos pos, boolean on) {
        Boolean wasOn = WAS_ON.put(pos, on);
        if (!on) {
            boolean sounding = FANS.containsKey(pos) || STARTUPS.containsKey(pos);
            if (wasOn != null && wasOn && sounding && !SHUTDOWNS.containsKey(pos)) {
                SoundEvent shutdown = sound("shutdown");
                if (shutdown != null) {
                    FanSoundInstance sound = new FanSoundInstance(shutdown, pos, false, SHUTDOWN_VOLUME);
                    Minecraft.getInstance().getSoundManager().play(sound);
                    SHUTDOWNS.put(pos, sound);
                }
            }
            FanSoundInstance fan = FANS.remove(pos);
            if (fan != null && SHUTDOWNS.containsKey(pos)) {
                fan.cutShort();
            }
            STARTUPS.remove(pos);
            DELAYS.remove(pos);
            FanSoundInstance shutdown = SHUTDOWNS.get(pos);
            if (shutdown != null) {
                if (shutdown.isStopped()) {
                    SHUTDOWNS.remove(pos);
                } else {
                    shutdown.keepAlive();
                }
            }
            return;
        }

        SHUTDOWNS.remove(pos);
        if (wasOn != null && !wasOn) {
            SoundEvent startup = sound("startup");
            if (startup != null) {
                FanSoundInstance sound = new FanSoundInstance(startup, pos, false, STARTUP_VOLUME);
                Minecraft.getInstance().getSoundManager().play(sound);
                STARTUPS.put(pos, sound);
                DELAYS.put(pos, FAN_DELAY_TICKS);
            }
        }
        FanSoundInstance startup = STARTUPS.get(pos);
        if (startup != null) {
            if (startup.isStopped()) {
                STARTUPS.remove(pos);
                startup = null;
            } else {
                startup.keepAlive();
            }
        }
        Integer delay = DELAYS.get(pos);
        if (delay != null && delay > 0) {
            DELAYS.put(pos, delay - 1);
            return;
        }
        DELAYS.remove(pos);
        FanSoundInstance fan = FANS.get(pos);
        if (fan == null || fan.isStopped()) {
            fan = new FanSoundInstance(pos);
            if (startup != null) {
                fan.crossFadeIn(HANDOVER_TICKS);
            }
            Minecraft.getInstance().getSoundManager().play(fan);
            FANS.put(pos, fan);
        } else {
            fan.keepAlive();
        }
        fan.setLoad(0f);
    }

    /** The box at {@code pos} is gone or unloaded: its sounds stop once nothing keeps them alive. */
    public static void forget(BlockPos pos) {
        FANS.remove(pos);
        STARTUPS.remove(pos);
        SHUTDOWNS.remove(pos);
        DELAYS.remove(pos);
        WAS_ON.remove(pos);
    }

    private static void forgetAll() {
        FANS.clear();
        STARTUPS.clear();
        SHUTDOWNS.clear();
        DELAYS.clear();
        WAS_ON.clear();
    }

    @Nullable
    private static SoundEvent sound(String name) {
        return BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.fromNamespaceAndPath("computercraft_cee_addon", name));
    }
}
