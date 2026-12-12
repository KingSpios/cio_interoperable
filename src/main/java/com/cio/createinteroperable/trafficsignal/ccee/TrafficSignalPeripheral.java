package com.cio.createinteroperable.trafficsignal.ccee;

import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;
import com.cio.createinteroperable.trafficsignal.TrafficSignal;
import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity;
import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity.Mode;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The CEE Traffic Signal as a computer peripheral, type {@code cio_traffic_signal}, cabled from
 * its data pin (set into the back of the junction box). Each lamp ({@code "red"},
 * {@code "yellow"}, {@code "green"}) can be off, on or blinking (1 Hz, all blinking lamps in step);
 * the program makes its own sequences out of those. The first lamp command takes the signal off
 * the signal's own program; {@code setControl("redstone")} or {@code ("timer")} hands it back, and so does unmounting the last
 * computer (after 5 s without calls).
 *
 * <p>Lamp states accept {@code true}/{@code false} or {@code "on"}/{@code "off"}/{@code "blink"}.</p>
 *
 * <p>Event, on mounted computers: {@code traffic_signal_power(name, powered)} when the supply
 * comes or goes.</p>
 */
public final class TrafficSignalPeripheral extends CioPeripheral {

    private final TrafficSignalBlockEntity signal;

    TrafficSignalPeripheral(SmartBlockEntity be, TrafficSignalBlockEntity signal) {
        super(be);
        this.signal = signal;
    }

    @Override
    public String getType() {
        return "cio_traffic_signal";
    }

    @Override
    protected void onComputersChanged(int count) {
        signal.setMountedComputers(count);
    }

    private static int lampIndex(String name) throws LuaException {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "red" -> 0;
            case "yellow", "amber" -> 1;
            case "green" -> 2;
            default -> throw new LuaException("lamp must be \"red\", \"yellow\" or \"green\"");
        };
    }

    private static Mode mode(Object value) throws LuaException {
        if (value instanceof Boolean on) {
            return on ? Mode.ON : Mode.OFF;
        }
        if (value instanceof String text) {
            switch (text.toLowerCase(Locale.ROOT)) {
                case "on":
                    return Mode.ON;
                case "off":
                    return Mode.OFF;
                case "blink":
                    return Mode.BLINK;
                default:
                    break;
            }
        }
        throw new LuaException("lamp state must be true, false, \"on\", \"off\" or \"blink\"");
    }

    /** Sets one lamp: {@code setLamp("red", true)}, {@code setLamp("yellow", "blink")}. Takes control from redstone. */
    @LuaFunction(mainThread = true)
    public void setLamp(String lamp, Object state) throws LuaException {
        checkPresent();
        signal.setMode(lampIndex(lamp), mode(state));
    }

    /** Sets all three at once: {@code setLamps(red, yellow, green)}. Takes control from redstone. */
    @LuaFunction(mainThread = true)
    public void setLamps(IArguments args) throws LuaException {
        checkPresent();
        signal.setModes(mode(args.get(0)), mode(args.get(1)), mode(args.get(2)));
    }

    /** All lamps off (still under computer control). */
    @LuaFunction(mainThread = true)
    public void clear() throws LuaException {
        checkPresent();
        signal.setModes(Mode.OFF, Mode.OFF, Mode.OFF);
    }

    /** What the computer has set: {@code {red="on", yellow="off", green="blink"}}. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getLamps() throws LuaException {
        checkPresent();
        signal.touch();
        Map<String, Object> lamps = new LinkedHashMap<>();
        for (int i = 0; i < 3; i++) {
            lamps.put(TrafficSignal.lampName(TrafficSignal.LAMP_BITS[i]), signal.mode(i).key());
        }
        return lamps;
    }

    /** Which lamps are actually lit right now (needs power): {@code {red=false, yellow=true, green=false}}. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getLit() throws LuaException {
        checkPresent();
        signal.touch();
        int lit = signal.litLamps();
        Map<String, Object> lamps = new LinkedHashMap<>();
        for (int bit : TrafficSignal.LAMP_BITS) {
            lamps.put(TrafficSignal.lampName(bit), (lit & bit) != 0);
        }
        return lamps;
    }

    /** Who drives the lamps now: {@code "computer"}, {@code "auxiliary"}, {@code "timer"} or {@code "redstone"}. */
    @LuaFunction(mainThread = true)
    public String getControl() throws LuaException {
        checkPresent();
        signal.touch();
        return signal.source().key();
    }

    /** {@code "computer"} takes the lamps; {@code "timer"} runs the phase program; {@code "redstone"} goes back to redstone. */
    @LuaFunction(mainThread = true)
    public String setControl(String control) throws LuaException {
        checkPresent();
        switch (control.toLowerCase(Locale.ROOT)) {
            case "computer" -> signal.takeComputer();
            case "timer" -> signal.setTimer(true);
            case "redstone" -> signal.setTimer(false);
            default -> throw new LuaException("control must be \"computer\", \"timer\" or \"redstone\"");
        }
        return signal.source().key();
    }

    /** The phase program's position: {index=, count=, secondsLeft=, timer=, auxiliary=} (index from 1). */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getPhase() throws LuaException {
        checkPresent();
        signal.touch();
        Map<String, Object> phase = new LinkedHashMap<>();
        phase.put("index", signal.phaseIndex() + 1);
        phase.put("count", signal.phases().size());
        phase.put("secondsLeft", signal.secondsLeft());
        phase.put("timer", signal.isTimer());
        phase.put("auxiliary", signal.isAuxiliary());
        return phase;
    }

    /** Jumps to phase {@code index} (from 1) and restarts its time; auxiliaries linked to this signal follow. */
    @LuaFunction(mainThread = true)
    public int setPhase(int index) throws LuaException {
        checkPresent();
        if (signal.phases().isEmpty()) {
            throw new LuaException("this signal has no phases");
        }
        if (index < 1 || index > signal.phases().size()) {
            throw new LuaException("phase must be 1 to " + signal.phases().size());
        }
        signal.setPhase(index - 1);
        return signal.phaseIndex() + 1;
    }

    /** The program: a list of {red=, yellow=, green= ("on", "off", "blink"), seconds=}. */
    @LuaFunction(mainThread = true)
    public java.util.List<Map<String, Object>> getPhases() throws LuaException {
        checkPresent();
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (com.cio.createinteroperable.trafficsignal.TrafficSignalPhase phase : signal.phases()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            for (int i = 0; i < 3; i++) {
                entry.put(TrafficSignal.lampName(TrafficSignal.LAMP_BITS[i]), phase.lamp(i).key());
            }
            entry.put("seconds", phase.seconds());
            out.add(entry);
        }
        return out;
    }

    /** The strongest redstone signal into the signal (0-15), whoever is in control. */
    @LuaFunction(mainThread = true)
    public int getRedstone() throws LuaException {
        checkPresent();
        signal.touch();
        return signal.redstone();
    }

    /** Everything at once. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("control", signal.source().key());
        status.put("phase", getPhase());
        status.put("links", signal.links().size());
        status.put("powered", signal.isPowered());
        status.put("brownout", signal.isBrownout());
        status.put("poleFed", signal.isPoleFed());
        status.put("volts", signal.volts());
        status.put("watts", signal.watts());
        status.put("redstone", signal.redstone());
        status.put("redstoneAspect", TrafficSignal.lampName(TrafficSignal.aspectFor(signal.redstone())));
        status.put("lamps", getLamps());
        status.put("lit", getLit());
        return status;
    }
}
