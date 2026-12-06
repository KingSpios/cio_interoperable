package com.cio.createinteroperable.thermal.steam;

/**
 * Added to Advanced Chimneys' smoke particles by {@code AdChimneysSteamSmokeMixin}: marks a particle made from
 * piped steam ({@link ChimneySteamClient}), which stays white.
 */
public interface SteamSmokeMark {
    boolean cio$isSteam();

    void cio$markSteam();
}
