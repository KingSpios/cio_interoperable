package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.grid.Pool;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import com.cio.createinteroperable.powerkit.client.PowerKitClient;

/**
 * A Power Kit with a control panel GUI ({@link PowerKitPanelScreen}): the tier-4
 * kit of both families. The screen and {@link PowerKitPanelPacket} only ever see
 * this interface, so neither touches a Power Grid or Electro Energetics type.
 *
 * <p>Most readout methods are the kits' own public getters, declared here under
 * the same signatures. The intake tap is the kit's Create slider
 * ({@code ScrollValueBehaviour}) itself: {@link #setIntakeModeIndex} moves it, and
 * the screen reads it back every frame, so either control follows the other.</p>
 */
public interface PowerKitPanel {

    BlockPos panelPos();

    Component panelTitle();

    PowerKitControls controls();

    // --- intake tap (the Create slider) -----------------------------------

    int modeIndex();

    int intakeModeCount();

    /** Tap label with the volts glyph, as the Create slider shows it. */
    String intakeModeDisplay(int index);

    double intakeModeVolts(int index);

    /** Server side: drives the Create slider, which syncs itself. */
    void setIntakeModeIndex(int index);

    // --- Line Outlet voltage (independent of the intake tap) ---------------

    int lineVoltsCount();

    int lineVoltsIndex();

    double lineVoltsAt(int index);

    /** Server side: picks the Line Outlet's voltage. */
    void setLineVoltsIndex(int index);

    /** Line Outlet draw (W), synced. */
    float getLineFeedWatts();

    // --- readouts (synced fields, client-safe) ----------------------------

    /** Pool load as a fraction of its soft cap (linear, as the goggles show it). */
    float getRailLoad(Pool pool);

    boolean isRailFaulted(Pool pool);

    boolean sourceRailLive(Pool pool);

    float panelIntakeVolts();

    float getTotalUsageWatts();

    float getTemperatureC();

    double overheatCelsius();

    boolean isSwitchedOff();

    // --- protection / management (tier 4) ---------------------------------

    /** Intake overvoltage state (synced ratio and stress). */
    PowerKitGuard guard();

    /** Relay, auto tap, shedding, breaker, derate, meter and trip log (synced). */
    IndustrialControls industrial();

    /** What {@link IndustrialControls} reads from the kit (server side for reset). */
    IndustrialControls.Host industrialHost();

    /** The comparator output, 0-15: the busiest pool's load. */
    int comparatorSignal();

    // --- server-side hooks for PowerKitPanelPacket ------------------------

    /** One detent of travel: this family's step sound. */
    void playLeverSound(boolean towardOff);

    /** Persist and sync after a panel change. */
    void panelChanged();

    /** Right-click with an empty hand on a panel kit opens the screen; anything else passes. */
    static InteractionResult tryOpen(Level level, BlockPos pos, Player player) {
        if (!player.getMainHandItem().isEmpty() || !(level.getBlockEntity(pos) instanceof PowerKitPanel)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            PowerKitClient.openPanel(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
