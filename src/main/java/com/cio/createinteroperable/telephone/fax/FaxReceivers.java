package com.cio.createinteroperable.telephone.fax;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.telephone.TelephoneNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

/**
 * Where a fax arriving at a phone goes: the {@link FaxReceiver}s at that phone, and the
 * computers cabled to it (event {@code telephone_fax(name, number, label, fax)}).
 */
public final class FaxReceivers {

    private static final List<BiFunction<Level, BlockPos, List<FaxReceiver>>> FINDERS = new CopyOnWriteArrayList<>();

    private FaxReceivers() {
    }

    /** Adds a way to find the fax receivers that serve the phone at a position (e.g. a cabled fax machine). */
    public static void register(BiFunction<Level, BlockPos, List<FaxReceiver>> finder) {
        FINDERS.add(finder);
    }

    /** The receivers serving {@code phone}: the phone's own block entity if it is one, then every finder's. */
    public static List<FaxReceiver> at(TelephoneNode phone) {
        List<FaxReceiver> out = new ArrayList<>();
        if (phone instanceof FaxReceiver self) {
            out.add(self);
        }
        if (phone instanceof BlockEntity be && be.getLevel() != null) {
            for (BiFunction<Level, BlockPos, List<FaxReceiver>> finder : FINDERS) {
                try {
                    List<FaxReceiver> found = finder.apply(be.getLevel(), phone.telephonePos());
                    if (found != null) {
                        out.addAll(found);
                    }
                } catch (RuntimeException ignored) {
                    // One broken integration must not stop the fax reaching the others.
                }
            }
        }
        return out;
    }

    /** Whether a receiver at {@code phone} answers fax calls by itself. */
    public static boolean answersFax(TelephoneNode phone) {
        for (FaxReceiver receiver : at(phone)) {
            if (receiver.answersFax() && receiver.canReceiveFax()) {
                return true;
            }
        }
        return false;
    }

    /** Hands {@code fax} to everything at {@code phone}; returns how many receivers took it (computers not counted). */
    public static int deliver(TelephoneNode phone, FaxDocument fax) {
        if (phone instanceof BlockEntity be) {
            ComputerLinkBehaviour.event(be, "telephone_fax", fax.fromNumber(), fax.fromLabel(), fax.toLua());
        }
        int taken = 0;
        for (FaxReceiver receiver : at(phone)) {
            if (receiver.canReceiveFax()) {
                receiver.receiveFax(fax);
                taken++;
            }
        }
        return taken;
    }
}
