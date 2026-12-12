package com.cio.createinteroperable.compat;

import com.alex.test.village.VillageManager;
import com.cio.createinteroperable.thermal.HeatLevel;
import com.cio.createinteroperable.thermal.steam.SteamHearth;
import com.cio.createinteroperable.thermal.steam.SteamHearths;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * Steam heaters (the Multi Radiator run and the Urban Decor radiator, both {@link SteamHearth}) at WARM or above count as
 * campfires for TownTopia's leisure "stand around the fire" step (special integration, see
 * {@link TowntopiaDoors#active()}). TownTopia reads its fire list from {@code CampfireBlockEntity}s and checks
 * {@code CampfireBlock.LIT}; two hooks widen both. The fire position is the heater's block entity position.
 */
public final class TowntopiaHearthFires {
    /** TownTopia lists at most this many fires per village. */
    private static final int MAX_FIRES = 16;

    private TowntopiaHearthFires() {
    }

    /** A loaded steam heater at {@code pos} working at WARM or harder. */
    public static boolean isWarmHearth(ServerLevel level, BlockPos pos) {
        if (!TowntopiaDoors.active() || !level.isLoaded(pos)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof SteamHearth hearth && hearth.getHeatTier().ordinal() >= HeatLevel.WARM.ordinal();
    }

    /** {@code fires} plus every warm heater inside the village, up to TownTopia's cap. */
    public static List<BlockPos> withHearths(List<BlockPos> fires, VillageManager village, ServerLevel level) {
        if (!TowntopiaDoors.active() || fires.size() >= MAX_FIRES) {
            return fires;
        }
        java.util.ArrayList<BlockPos> out = new java.util.ArrayList<>(fires);
        for (SteamHearth hearth : SteamHearths.snapshot()) {
            if (out.size() >= MAX_FIRES) {
                break;
            }
            if (hearth.getLevel() != level) {
                continue;
            }
            BlockPos pos = hearth.getBlockPos();
            if (!out.contains(pos) && village.contains(pos) && isWarmHearth(level, pos)) {
                out.add(pos.immutable());
            }
        }
        return List.copyOf(out);
    }
}
