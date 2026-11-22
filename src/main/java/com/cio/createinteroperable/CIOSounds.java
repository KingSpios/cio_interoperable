package com.cio.createinteroperable;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * CIO's own sounds ({@code assets/createinteroperable/sounds.json}). Registered on
 * every install: the telephones that play them come from several modules.
 */
public class CIOSounds {
    private static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, CreateInteroperable.ID);

    /**
     * A telephone's dial tone, 350 + 440 Hz (the North American precise tone plan), a
     * seamless 2 s loop: played while a dial screen is open and while a placed call
     * waits to be answered.
     */
    public static final DeferredHolder<SoundEvent, SoundEvent> TELEPHONE_DIAL_TONE =
            SOUND_EVENTS.register("telephone.dial_tone",
                    () -> SoundEvent.createVariableRangeEvent(CreateInteroperable.rl("telephone.dial_tone")));

    /**
     * The busy signal, 480 + 620 Hz, half a second on and off for 3 s: a radio call
     * refused because its channel is taken.
     */
    public static final DeferredHolder<SoundEvent, SoundEvent> TELEPHONE_BUSY_TONE =
            SOUND_EVENTS.register("telephone.busy_tone",
                    () -> SoundEvent.createVariableRangeEvent(CreateInteroperable.rl("telephone.busy_tone")));

    /**
     * A telephone keypad's tones. The tones themselves are made as they play (each key's
     * pair of sines, {@code telephone.TelephoneKeypad}); this event names them and their
     * subtitle (its file entry is never read).
     */
    public static final DeferredHolder<SoundEvent, SoundEvent> TELEPHONE_KEYPAD =
            SOUND_EVENTS.register("telephone.keypad",
                    () -> SoundEvent.createVariableRangeEvent(CreateInteroperable.rl("telephone.keypad")));

    /**
     * An open radio receiver's hiss: band-limited noise (a receiver's audio passband) with a
     * slow flutter and faint crackle, a seamless 4 s loop. Played at Electric Speakers that a
     * radio modem feeds while nothing is on the air ({@code radio.ccee.RadioHiss}).
     */
    public static final DeferredHolder<SoundEvent, SoundEvent> RADIO_HISS =
            SOUND_EVENTS.register("radio.hiss",
                    () -> SoundEvent.createVariableRangeEvent(CreateInteroperable.rl("radio.hiss")));

    public static void register(IEventBus modEventBus) {
        SOUND_EVENTS.register(modEventBus);
    }
}
