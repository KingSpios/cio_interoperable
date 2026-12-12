package com.cio.createinteroperable.trafficsignal.ccee;

import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;
import com.cio.createinteroperable.trafficsignal.TrainSignalHead;
import com.cio.createinteroperable.trafficsignal.TrainSignalAspect;
import com.cio.createinteroperable.trafficsignal.TrainSignalBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A CEE-wired train signal (Train Signal or Searchlight Signal) as a computer peripheral, type {@code cio_train_signal}, cabled from its
 * data pin. Computers read the aspects by name and show one with {@code setAspect(name)} (or its
 * number), which puts the signal in computer mode.
 *
 * <p>Events, on mounted computers: {@code train_signal_aspect(name, aspectName, index)} when the
 * shown aspect changes ({@code ""}, 0 when dark), {@code train_signal_power(name, powered)}.</p>
 */
public final class TrainSignalPeripheral extends CioPeripheral {

    private final TrainSignalBlockEntity signal;

    TrainSignalPeripheral(SmartBlockEntity be, TrainSignalBlockEntity signal) {
        super(be);
        this.signal = signal;
    }

    @Override
    public String getType() {
        return "cio_train_signal";
    }

    /** The aspects' names, in order (the first whose range matches wins). */
    @LuaFunction(mainThread = true)
    public List<String> getAspectNames() throws LuaException {
        checkPresent();
        List<String> names = new ArrayList<>();
        for (TrainSignalAspect aspect : signal.aspects()) {
            names.add(aspect.name());
        }
        return names;
    }

    /** Every aspect: {name=, min=, max=, lenses={<lens>={state= ("on", "off", "blink"), colour=}, ...}}. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getAspects() throws LuaException {
        checkPresent();
        TrainSignalHead head = signal.head();
        List<Map<String, Object>> out = new ArrayList<>();
        for (TrainSignalAspect aspect : signal.aspects()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", aspect.name());
            entry.put("min", aspect.min());
            entry.put("max", aspect.max());
            Map<String, Object> lenses = new LinkedHashMap<>();
            for (int i = 0; i < head.lensCount(); i++) {
                Map<String, Object> lens = new LinkedHashMap<>();
                lens.put("state", aspect.lamp(i).key());
                lens.put("colour", head.colours(i)[Math.min(aspect.colour(i), head.colours(i).length - 1)].key());
                lenses.put(head.lensName(i), lens);
            }
            entry.put("lenses", lenses);
            out.add(entry);
        }
        return out;
    }

    /** Which head this is: {@code "flaresley"} or {@code "searchsley"}. */
    @LuaFunction(mainThread = true)
    public String getHead() throws LuaException {
        checkPresent();
        return signal.head().id;
    }

    /** The head's lenses, top to bottom: {name=, colours={...}}. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getLenses() throws LuaException {
        checkPresent();
        TrainSignalHead head = signal.head();
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < head.lensCount(); i++) {
            Map<String, Object> lens = new LinkedHashMap<>();
            lens.put("name", head.lensName(i));
            List<String> colours = new ArrayList<>();
            for (com.cio.createinteroperable.trafficsignal.LensColour colour : head.colours(i)) {
                colours.add(colour.key());
            }
            lens.put("colours", colours);
            out.add(lens);
        }
        return out;
    }

    /** The aspect shown: {index= (from 1), name=}, or nil when dark. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getAspect() throws LuaException {
        checkPresent();
        int current = signal.current();
        if (current < 0 || current >= signal.aspects().size()) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("index", current + 1);
        out.put("name", signal.aspects().get(current).name());
        return out;
    }

    /** Shows an aspect by name (case-insensitive) or number (from 1), in computer mode. Returns its name. */
    @LuaFunction(mainThread = true)
    public String setAspect(Object aspect) throws LuaException {
        checkPresent();
        int index;
        if (aspect instanceof Number number) {
            index = number.intValue() - 1;
        } else if (aspect instanceof String name) {
            index = signal.indexOf(name);
        } else {
            throw new LuaException("aspect must be a name or a number");
        }
        if (index < 0 || index >= signal.aspects().size()) {
            throw new LuaException("no such aspect: " + aspect);
        }
        signal.showComputer(index);
        return signal.aspects().get(index).name();
    }

    /** {@code "redstone"}, {@code "create"}, {@code "manual"} or {@code "computer"}; a Searchsley or Topsley paired with a TPS monitor has {@code "tps"} instead of the first two. */
    @LuaFunction(mainThread = true)
    public String getMode() throws LuaException {
        checkPresent();
        return signal.source().key();
    }

    @LuaFunction(mainThread = true)
    public String setMode(String mode) throws LuaException {
        checkPresent();
        TrainSignalBlockEntity.Source source = null;
        for (TrainSignalBlockEntity.Source offered : signal.sources()) {
            if (offered.key().equalsIgnoreCase(mode.strip())) {
                source = offered;
            }
        }
        if (source == null) {
            StringBuilder names = new StringBuilder();
            for (TrainSignalBlockEntity.Source offered : signal.sources()) {
                names.append(names.length() == 0 ? "" : ", ").append('"').append(offered.key()).append('"');
            }
            throw new LuaException("mode must be one of " + names);
        }
        signal.setSource(source);
        return signal.source().key();
    }

    /** How deep it looks for dust or a Create signal, 1-15 blocks. */
    @LuaFunction(mainThread = true)
    public int getScanRange() throws LuaException {
        checkPresent();
        return signal.scanRange();
    }

    @LuaFunction(mainThread = true)
    public int setScanRange(int blocks) throws LuaException {
        checkPresent();
        signal.setScanRange(blocks);
        return signal.scanRange();
    }

    /**
     * What it reads below: {redstone=, dustDepth= (0: no dust, redstone is the signal's own input),
     * create= ("red", "yellow", "green", "invalid" or nil), createDepth=}.
     */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getReading() throws LuaException {
        checkPresent();
        Map<String, Object> out = new LinkedHashMap<>();
        if (signal.isTpsPaired()) {
            out.put("tps", Math.round(signal.tps() * 100) / 100.0);
            out.put("tpsWhole", com.cio.createinteroperable.trafficsignal.ServerTps.whole(signal.tps()));
            out.put("tpsWindow", signal.tpsWindow());
            return out;
        }
        out.put("redstone", signal.redstone());
        out.put("dustDepth", signal.dustDepth());
        if (signal.createState() >= 0) {
            out.put("create", com.simibubi.create.content.trains.signal.SignalBlockEntity.SignalState.values()[signal.createState()]
                    .name().toLowerCase(Locale.ROOT));
            out.put("createDepth", signal.createDepth());
        }
        return out;
    }

    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("head", signal.head().id);
        status.put("mode", signal.source().key());
        status.put("aspect", getAspect());
        status.put("powered", signal.isPowered());
        status.put("brownout", signal.isBrownout());
        status.put("poleFed", signal.isPoleFed());
        status.put("volts", signal.volts());
        status.put("watts", signal.watts());
        status.put("scanRange", signal.scanRange());
        status.put("reading", getReading());
        return status;
    }
}
