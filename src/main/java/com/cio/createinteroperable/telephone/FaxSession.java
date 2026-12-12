package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.telephone.fax.FaxDocument;
import com.cio.createinteroperable.telephone.fax.FaxReceivers;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One fax going out of a phone, over an ordinary call: dial (or use the call already up),
 * wait for the far end to answer, two seconds of handshake tones, then the pages cross at
 * {@link #BYTES_PER_TICK} characters a tick (6,000 a second, the bit rate of the 48&nbsp;kHz
 * one-bit DFPWM audio a call carries), and the far phone hands the whole fax to its
 * {@link com.cio.createinteroperable.telephone.fax.FaxReceiver}s and computers. A fax it
 * dialled for hangs up when done. The line is busy throughout, exactly as a voice call.
 *
 * <p>Events on the sending phone's computers: {@code telephone_fax_start(name, number,
 * bytes)}, {@code telephone_fax_sent(name, number, pages, receivers)},
 * {@code telephone_fax_failed(name, number, reason)}. On the far phone's:
 * {@code telephone_fax_ring(name, number, label)} (the ringing call is a fax),
 * {@code telephone_fax_incoming(name, number, label, title, bytes)} and finally
 * {@code telephone_fax(name, number, label, fax)}.</p>
 *
 * <p>Not saved: a fax in flight when the chunk unloads is lost, the call itself is not.</p>
 */
final class FaxSession {

    /** Characters a tick: 6,000 a second, one DFPWM voice line's bit rate. */
    static final int BYTES_PER_TICK = 300;
    /** The handshake tones before the first page (2 s). */
    static final int HANDSHAKE_TICKS = 40;
    /** How long a dialled fax waits for an answer (30 s). */
    static final int ANSWER_TIMEOUT_TICKS = 600;
    /** How long a fax receiver lets it ring before picking up (two rings). */
    static final int RECEIVER_ANSWER_TICKS = 40;

    private enum State { DIALING, SENDING }

    private final FaxDocument fax;
    private final String number;
    /** Whether this fax placed the call (and so hangs up when done). */
    private final boolean dialed;
    private State state;
    private int ticks;
    private int ringTicks;
    private boolean ringMarked;
    private long sent;
    private long total;

    private FaxSession(FaxDocument fax, String number, boolean dialed, State state) {
        this.fax = fax;
        this.number = number;
        this.dialed = dialed;
        this.state = state;
    }

    /** A fax on a call this phone is placing now. */
    static FaxSession dialing(FaxDocument fax, String number) {
        return new FaxSession(fax, number, true, State.DIALING);
    }

    /** A fax on the call already answered. */
    static FaxSession onCall(TelephoneCore core, FaxDocument fax) {
        FaxSession session = new FaxSession(fax, core.partnerNumber(), false, State.SENDING);
        session.startSending(core);
        return session;
    }

    /** One server tick. False once it is over (sent or failed). */
    boolean tick(TelephoneCore core) {
        String call = core.callState();
        if (state == State.DIALING) {
            ticks++;
            if (call.equals("in_call")) {
                startSending(core);
                return true;
            }
            if (call.equals("idle")) {
                return fail(core, "rejected");
            }
            TelephoneNode partner = core.partner();
            if (partner instanceof CioTelephone far && far.telephoneCore().callState().equals("ringing")) {
                if (!ringMarked && partner instanceof BlockEntity farBe) {
                    ringMarked = true;
                    ComputerLinkBehaviour.event(farBe, "telephone_fax_ring", core.ownNumber(), core.label());
                }
                if (++ringTicks >= RECEIVER_ANSWER_TICKS && FaxReceivers.answersFax(partner)) {
                    far.telephoneCore().computerAnswer();
                }
            }
            if (ticks > ANSWER_TIMEOUT_TICKS) {
                core.computerHangUp();
                return fail(core, "no_answer");
            }
            return true;
        }
        if (!call.equals("in_call") || core.isExternalCall()) {
            return fail(core, "line_dropped");
        }
        if (++ticks <= HANDSHAKE_TICKS) {
            return true;
        }
        sent = Math.min(total, sent + BYTES_PER_TICK);
        if (sent < total) {
            return true;
        }
        TelephoneNode partner = core.partner();
        if (partner == null) {
            return fail(core, "line_dropped");
        }
        int taken = FaxReceivers.deliver(partner, fax.from(core.ownNumber(), core.label()));
        ComputerLinkBehaviour.event(core.blockEntity(), "telephone_fax_sent", number, fax.pages().size(), taken);
        if (dialed) {
            core.computerHangUp();
        }
        return false;
    }

    private void startSending(TelephoneCore core) {
        state = State.SENDING;
        ticks = 0;
        sent = 0;
        total = fax.bytes();
        TelephoneNode partner = core.partner();
        if (partner instanceof BlockEntity farBe) {
            ComputerLinkBehaviour.event(farBe, "telephone_fax_incoming", core.ownNumber(), core.label(), fax.title(), fax.bytes());
        }
        ComputerLinkBehaviour.event(core.blockEntity(), "telephone_fax_start", number, fax.bytes());
    }

    private boolean fail(TelephoneCore core, String reason) {
        ComputerLinkBehaviour.event(core.blockEntity(), "telephone_fax_failed", number, reason);
        return false;
    }

    /** A computer gives up on it: hangs up a call it placed. */
    void cancel(TelephoneCore core) {
        if (dialed) {
            core.computerHangUp();
        }
        fail(core, "cancelled");
    }

    /** {@code {state=, number=, title=, pages=, sent=, total=, seconds=}} for a computer. */
    Map<String, Object> describe() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("state", state == State.DIALING ? "dialing" : ticks <= HANDSHAKE_TICKS ? "handshake" : "sending");
        out.put("number", number);
        out.put("title", fax.title());
        out.put("pages", fax.pages().size());
        out.put("sent", sent);
        out.put("total", state == State.DIALING ? fax.bytes() : total);
        long left = (state == State.DIALING ? fax.bytes() : total - sent);
        int handshakeLeft = state == State.DIALING ? HANDSHAKE_TICKS : Math.max(0, HANDSHAKE_TICKS - ticks);
        out.put("seconds", Math.round((handshakeLeft + (double) left / BYTES_PER_TICK) / 20.0 * 10) / 10.0);
        return out;
    }
}
