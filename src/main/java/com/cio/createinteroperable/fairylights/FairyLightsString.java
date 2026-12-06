package com.cio.createinteroperable.fairylights;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * What CIO needs from a Fairy Lights string ({@code de.lucalabs.fairylights.main.connection.Connection}),
 * added to it by {@code mixin.fairylights.FairyLightsConnectionMixin}, so CIO code never names a
 * Fairy Lights class.
 */
public interface FairyLightsString {
    /** The string's id, the same on server and client and kept in its save. */
    UUID cio$id();

    Level cio$level();

    /** Has Fairy Lights lay out the string's lamps again next tick (its own {@code computeCatenary}). */
    void cio$relayLamps();

    /** Where the string leaves its origin fastener, as of the last tick; null before the first. */
    @Nullable
    Vec3 cio$from();

    /** Where it reaches its destination fastener, as of the last tick; null before the first. */
    @Nullable
    Vec3 cio$to();

    /** Either end is moving (a player is still carrying one end, or a fastener on a contraption). */
    boolean cio$dynamic();

    /** Cuts the string as Fairy Lights' own left-click does: it drops as an item (burnt out). */
    void cio$cut();
}
