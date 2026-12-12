package com.cio.createinteroperable.api.computer;

/**
 * A block entity's connection to an installed computer mod: the CC: Tweaked +
 * ComputerCraft CEE Addon peripheral, today. Created by whichever integration
 * installed itself into {@link ComputerLinks}, and driven by the block
 * entity's {@link ComputerLinkBehaviour}. Carries no computer-mod type, so the
 * block entities that hold one load on any mod set.
 */
public interface ComputerLink {

    /** One server tick: find the computers cabled to the block, mount on them, register nodes. */
    void serverTick();

    /** The block was broken or its chunk unloaded: leave every computer. */
    void unload();

    /** Queue {@code name} on every computer this block is mounted on, with {@code args} after the peripheral's name. */
    void event(String name, Object... args);
}
