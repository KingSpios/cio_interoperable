package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.ThermalTooltip;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * A device's view of its room, copied from the server's {@link ClimateRoom} into the device's client sync so goggles
 * can show it. Immutable; {@link #NONE} until the device has a room.
 */
public record RoomReadout(int airBlocks, int leakFaces, boolean majorLeak, boolean open, float naturalC,
                          float temperatureC, float targetC, float heatingHU, float coolingHU, float loadPerC) {
    public static final RoomReadout NONE = new RoomReadout(0, 0, false, false, Float.NaN, Float.NaN, Float.NaN, 0, 0, 0);

    public static RoomReadout of(ClimateRoom room) {
        if (room == null || room.isRemoved()) {
            return NONE;
        }
        return new RoomReadout(room.airBlocks(), room.leakFaces(), room.majorLeak(), room.isOpen(), (float) room.naturalC(),
                (float) room.temperatureC(), (float) room.targetTemperatureC(), (float) room.heatingHU(),
                (float) room.coolingHU(), (float) room.loadPerC());
    }

    public boolean known() {
        return airBlocks > 0;
    }

    /** Whether this differs enough from {@code other} to be worth a client sync. */
    public boolean differsFrom(RoomReadout other) {
        return airBlocks != other.airBlocks || leakFaces != other.leakFaces || majorLeak != other.majorLeak
                || open != other.open || far(temperatureC, other.temperatureC, 0.05f) || far(targetC, other.targetC, 0.05f)
                || far(naturalC, other.naturalC, 0.05f) || far(heatingHU, other.heatingHU, 0.05f)
                || far(coolingHU, other.coolingHU, 0.05f);
    }

    private static boolean far(float a, float b, float eps) {
        if (Float.isNaN(a) || Float.isNaN(b)) {
            return Float.isNaN(a) != Float.isNaN(b);
        }
        return Math.abs(a - b) > eps;
    }

    public void write(CompoundTag tag) {
        if (!known()) {
            return;
        }
        CompoundTag t = new CompoundTag();
        t.putInt("Air", airBlocks);
        t.putInt("Leaks", leakFaces);
        t.putBoolean("Major", majorLeak);
        t.putBoolean("Open", open);
        t.putFloat("Natural", naturalC);
        t.putFloat("Temp", temperatureC);
        t.putFloat("Target", targetC);
        t.putFloat("Heat", heatingHU);
        t.putFloat("Cool", coolingHU);
        t.putFloat("Load", loadPerC);
        tag.put("CioRoom", t);
    }

    public static RoomReadout read(CompoundTag tag) {
        if (!tag.contains("CioRoom")) {
            return NONE;
        }
        CompoundTag t = tag.getCompound("CioRoom");
        return new RoomReadout(t.getInt("Air"), t.getInt("Leaks"), t.getBoolean("Major"), t.getBoolean("Open"),
                t.getFloat("Natural"),
                t.getFloat("Temp"), t.getFloat("Target"), t.getFloat("Heat"), t.getFloat("Cool"), t.getFloat("Load"));
    }

    /** The room lines every climate device shows under its own goggle lines. */
    public void addGoggleLines(List<Component> tooltip) {
        addGoggleLines(tooltip, true);
    }

    /** The room lines; {@code leaks} false leaves the leak lines out (the caller shows them elsewhere, see {@link #addLeakLines}). */
    public void addGoggleLines(List<Component> tooltip, boolean leaks) {
        if (!known()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "climate.tip.measuring");
            return;
        }
        if (open) {
            // No room to report on: the temperature is the outside's and the holes are the whole sky.
            ThermalTooltip.problem(tooltip, "climate.tip.open_space");
            return;
        }
        if (!Float.isNaN(temperatureC)) {
            ThermalTooltip.line(tooltip, feelColour(temperatureC), "climate.tip.room",
                    Lang.component("climate.tip.feel." + feel(temperatureC)), Lang.component("climate.tip.trend." + trend()));
        }
        if (leaks) {
            addLeakLines(tooltip);
        }
        if (heatingHU > 0.5f && coolingHU > 0.5f) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, "climate.tip.fighting");
        }
    }

    /** Whether {@link #addLeakLines} would add anything. */
    public boolean hasLeakLines() {
        return known() && !open && (majorLeak || leakFaces > 0);
    }

    /** The room's leak lines: heat pouring / cold spilling out of a major hole, or a draught. None in open space. */
    public void addLeakLines(List<Component> tooltip) {
        if (!known() || open) {
            return;
        }
        if (majorLeak) {
            ThermalTooltip.problem(tooltip, heatingHU >= coolingHU ? "climate.tip.heat_pouring" : "climate.tip.cold_spilling");
        } else if (leakFaces > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "climate.tip.draught");
        }
    }

    /** How a room at {@code celsius} feels, as a lang key suffix. */
    private static String feel(float celsius) {
        return celsius < 0f ? "freezing" : celsius < 10f ? "cold" : celsius < 16f ? "chilly" : celsius < 24f ? "comfortable"
                : celsius < 30f ? "warm" : celsius < 37f ? "hot" : "sweltering";
    }

    private static net.minecraft.ChatFormatting feelColour(float celsius) {
        return celsius < 16f ? ThermalTooltip.COLD : celsius < 24f ? ThermalTooltip.GOOD
                : celsius < 37f ? ThermalTooltip.WARM : ThermalTooltip.BAD;
    }

    /** Where the room is heading, as a lang key suffix. */
    private String trend() {
        float gap = targetC - temperatureC;
        if (Float.isNaN(gap) || Math.abs(gap) < 0.5f) {
            return "steady";
        }
        boolean slow = Math.abs(gap) < 4f;
        return gap > 0 ? (slow ? "slowly_warming" : "warming") : (slow ? "slowly_cooling" : "cooling");
    }

}
