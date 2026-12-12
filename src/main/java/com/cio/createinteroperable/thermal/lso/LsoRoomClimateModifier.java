package com.cio.createinteroperable.thermal.lso;

import com.cio.createinteroperable.thermal.TemperatureMods;
import com.cio.createinteroperable.thermal.climate.client.RoomClimateSyncClient;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import com.cio.createinteroperable.thermal.climate.SpotWarmth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;

/**
 * What CIO adds to LSO's temperature: the room's offset and the device surfaces as world influence (so the thermometer
 * sees them), a steam jet on the player as player influence. LSO shows its scale as degrees C, so one CIO degree is one
 * LSO degree. Armor resistance applies to this like to any other source, because LSO runs it after every modifier.
 *
 * <p>LSO computes a player's temperature on the server and the thermometer and cold breath on the client, where CIO's
 * rooms don't exist; those read the copy {@link RoomClimateSyncClient} keeps.</p>
 */
final class LsoRoomClimateModifier extends ModifierBase {

    @Override
    public float getWorldInfluence(@Nullable Player player, Level level, BlockPos pos) {
        if (!TemperatureMods.usingLegendarySurvival()) {
            return 0f;
        }
        return (float) (level.isClientSide() ? RoomClimateSyncClient.offsetCAt(pos) : RoomClimates.offsetCAtFeet(level, pos));
    }

    @Override
    public float getPlayerInfluence(Player player) {
        return TemperatureMods.usingLegendarySurvival() ? (float) SpotWarmth.offsetC(player) : 0f;
    }
}
