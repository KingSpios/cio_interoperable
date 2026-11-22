package com.cio.createinteroperable.radio;

/**
 * A block entity that can be wired to a radio receiver's speaker pin and play what the radio
 * plays (Urban Decor's speaker, as CIO extends it). The network's own speakers (the
 * ComputerCraft CEE Addon's Electric Speaker) are recognised by the backend itself.
 */
public interface RadioSpeaker {

    /** Whether it can sound now: powered, and switched on. Server thread. */
    boolean cio$speakerLive();
}
