package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.radio.message.Dfpwm;
import com.cio.createinteroperable.radio.station.StationIds;
import com.cio.createinteroperable.CIOSounds;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import com.cio.createinteroperable.voice.CallAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * A Radio Telephone as a TeleLink station on the ComputerCraft CEE Addon's air, so it
 * calls, and is called by, computers running Telecontrol or Radiotronic (and the
 * exchanges built on them) without a computer of its own. The protocol is TeleLink 1,
 * as in Telecontrol's {@code telelink_block.lua}: tables with {@code telelink = 1} and
 * {@code k} = dir / dial / ring / busy / nf / answer / audio / alive / hang, addressed
 * by {@code to} = the station id ({@code from} in {@code cee_radio_message}). Same
 * timings: keepalive 2 s, lost after 10 s, no ring within 8 s = nobody has the number,
 * directory every 15 s, kept 60 s. A dial goes to the number's own station, else to its
 * area's exchange ({@code "AAA-*"} in the directory), else to the village exchange
 * ({@code "*"}), else to everyone (TeleLink 2 routes; exchanges are Telecontrol 1.1+).
 * An exchange with lines (Telecontrol 1.2+) names a channel of the band for the call in
 * {@code ch} on its dial, ring or answer; the phone moves the call there.
 *
 * <p>The phone's station id is a fixed negative number ({@link #stationId}), so it never
 * clashes with a computer's. A number the phone can't reach directly by radio is dialled
 * on the air as a CIO external call (the phone holds its own external routing while its
 * radio is up). TeleLink 2 additions, ignored by TeleLink 1 stations: {@code v = 2} and
 * {@code ep} = the phone's place ("dimension|x|y|z") on dial / ring / answer. When both
 * ends of a call are radio phones that learned each other's {@code ep} (an exchange
 * passes it along), Simple Voice Chat carries the voice between them directly and no
 * audio goes on the air; otherwise the phone sends and plays TeleLink's DFPWM audio
 * itself ({@link Dfpwm}), as a computer would.</p>
 */
final class TeleLinkPhone {
    private static final int KEEPALIVE_TICKS = 40;
    private static final int LOST_TICKS = 200;
    private static final int RING_WAIT_TICKS = 160;
    private static final int DIR_EVERY_TICKS = 300;
    private static final int DIR_TTL_TICKS = 1200;
    /** External routing lasts 100 ticks; renewed well inside that while the radio is up. */
    private static final int LEASE_EVERY_TICKS = 40;
    /** Samples per audio message (0.2 s), TeleLink's own chunk. */
    private static final int CHUNK = 9600;
    /** A chunk whose peak stays under this (of 127) is silence and isn't sent. */
    private static final int SILENCE = 3;
    /** A part chunk goes out after this long, so speech doesn't wait for a full one. */
    private static final int FLUSH_TICKS = 10;
    private static final int MAX_MIC = CHUNK * 10;
    private static final int FORGET_HEARD_TICKS = 200;
    private static final Set<String> ENDINGS = Set.of("hang", "nf", "busy");

    private final RadioTelephoneBlockEntity phone;
    private final Map<String, DirEntry> directory = new HashMap<>();
    private final Map<Long, Long> heard = new LinkedHashMap<>();
    @Nullable
    private Call call;
    private int counter;
    private long lastDir = Long.MIN_VALUE / 2;
    private long lastLease = Long.MIN_VALUE / 2;

    private record DirEntry(int station, long tick) {
    }

    private static final class Call {
        final String cid;
        final boolean caller;
        final String number;
        String state;
        @Nullable
        Integer remote;
        @Nullable
        BlockPos farPhone;
        long started;
        long heard;
        long sent;
        long lastAudio;
        int seq;
        Dfpwm.Encoder encoder;
        Dfpwm.Decoder decoder;
        int[] mic = new int[CHUNK * 2];
        int micLength;

        Call(String cid, boolean caller, String state, String number, @Nullable Integer remote, long now) {
            this.cid = cid;
            this.caller = caller;
            this.state = state;
            this.number = number;
            this.remote = remote;
            this.started = now;
            this.heard = now;
            this.sent = now;
            this.lastAudio = now;
        }
    }

    TeleLinkPhone(RadioTelephoneBlockEntity phone) {
        this.phone = phone;
    }

    static boolean isTeleLink(Map<?, ?> message) {
        return number(message.get("telelink")) == 1.0 && message.get("k") instanceof String;
    }

    /** This phone's TeleLink station id: fixed for its position, negative so it never clashes with a computer's. */
    int stationId() {
        return StationIds.of(phone.getBlockPos());
    }

    /** The far phone's position while a radio call is up and both ends learned each other's place, for the voice bridge. */
    @Nullable
    BlockPos voicePartner() {
        Call c = call;
        return c != null && "live".equals(c.state) ? c.farPhone : null;
    }

    private TelephoneCore core() {
        return phone.telephoneCore();
    }

    // --- ticking ----------------------------------------------------------------

    void tick(ServerLevel level, boolean radioUp) {
        long now = level.getGameTime();
        if (radioUp) {
            if (now - lastLease >= LEASE_EVERY_TICKS) {
                lastLease = now;
                core().holdExternalRouting(true);
            }
            if (now - lastDir >= DIR_EVERY_TICKS && !phone.getOwnNumberText().isEmpty() && call == null) {
                lastDir = now;
                sendDirectory();
            }
        }
        directory.values().removeIf(entry -> now - entry.tick() > DIR_TTL_TICKS || now < entry.tick());
        heard.values().removeIf(tick -> now - tick > FORGET_HEARD_TICKS || now < tick);

        Call c = call;
        if (c == null) {
            return;
        }
        if (!phone.isBusy()) {
            call = null; // ended on this side by something that didn't tell us
            return;
        }
        if ("dialing".equals(c.state)) {
            if (now - c.started > RING_WAIT_TICKS) {
                drop(c, "not_found", true);
            }
            return;
        }
        if (now - c.heard > LOST_TICKS) {
            send(message("hang", c));
            drop(c, "no_signal", false);
            return;
        }
        if (c.remote != null && now - c.sent >= KEEPALIVE_TICKS) {
            c.sent = now;
            send(message("alive", c));
        }
        if ("live".equals(c.state) && !bridged(level, c)) {
            pumpMic(level, c, now);
        }
    }

    // --- the phone's own call events (from TelephoneCore) --------------------------

    void onCallEvent(String name, Object[] args) {
        if (!(phone.getLevel() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        Call c = call;
        switch (name) {
            case "telephone_dial" -> {
                if (c == null && args.length > 0 && args[0] instanceof String number && phone.canTransmitRadio()) {
                    startDial(number, now);
                }
            }
            case "telephone_answer" -> {
                if (c != null && !c.caller && "ringing".equals(c.state)) {
                    c.state = "live";
                    c.started = now;
                    c.heard = now;
                    Map<String, Object> answer = message("answer", c);
                    answer.put("ep", endpoint());
                    send(answer);
                }
            }
            case "telephone_hangup" -> {
                if (c != null) {
                    call = null;
                    send(message("hang", c));
                }
            }
            default -> {
            }
        }
    }

    private void startDial(String number, long now) {
        counter++;
        String cid = stationId() + "-" + counter + "-" + (1000 + phone.getLevel().random.nextInt(9000));
        Call c = new Call(cid, true, "dialing", number, route(number), now);
        call = c;
        Map<String, Object> dial = message("dial", c);
        dial.put("num", number);
        dial.put("cn", phone.ownNumber());
        dial.put("cl", phone.getLabel());
        dial.put("call", callsign());
        dial.put("ep", endpoint());
        send(dial);
    }

    /**
     * The station that carries {@code number} (TeleLink 2 routes): its own, else its area's
     * exchange ({@code "AAA-*"}), else the exchange that takes everything ({@code "*"}); null
     * to call out to everyone.
     */
    @Nullable
    private Integer route(String number) {
        DirEntry entry = directory.get(number);
        int dash = number.indexOf('-');
        if (entry == null && dash > 0) {
            entry = directory.get(number.substring(0, dash) + "-*");
        }
        if (entry == null) {
            entry = directory.get("*");
        }
        return entry == null ? null : entry.station();
    }

    // --- what the air brings ---------------------------------------------------

    /** A TeleLink message heard from station {@code from}; true when it was for this phone. */
    boolean receive(Map<?, ?> message, int from, long transmissionId) {
        if (from == stationId() || !(phone.getLevel() instanceof ServerLevel level)) {
            return false;
        }
        Object to = message.get("to");
        boolean addressed = to != null;
        if (addressed && number(to) != stationId()) {
            return false;
        }
        long now = level.getGameTime();
        // A repeater's relay of something already heard.
        if (heard.containsKey(transmissionId)) {
            return false;
        }
        heard.put(transmissionId, now);

        String k = (String) message.get("k");
        if ("dir".equals(k)) {
            noteDirectory(message, from, now);
            return true;
        }
        if (!(message.get("cid") instanceof String cid)) {
            return false;
        }
        if ("dial".equals(k)) {
            return incomingDial(message, from, cid, addressed, now);
        }
        Call c = call;
        if (c == null || !c.cid.equals(cid)) {
            // A call this phone no longer has: tell the other end, unless it is already ending.
            if (addressed && !ENDINGS.contains(k)) {
                sendTo(from, cid, "hang");
            }
            return addressed;
        }
        c.heard = now;
        switch (k) {
            case "ring" -> {
                if (c.caller && "dialing".equals(c.state)) {
                    c.state = "ringing";
                    c.remote = from;
                    c.farPhone = place(message.get("ep"));
                    takeChannel(message);
                    if (message.get("l") instanceof String label && !label.isEmpty()) {
                        core().setExternalLabel(label);
                    }
                }
            }
            case "busy", "nf" -> {
                if (c.caller) {
                    drop(c, "busy".equals(k) ? "busy" : "not_found", true);
                }
            }
            case "answer" -> {
                if (c.caller && !"live".equals(c.state)) {
                    c.state = "live";
                    c.remote = from;
                    BlockPos far = place(message.get("ep"));
                    if (far != null) {
                        c.farPhone = far;
                    }
                    takeChannel(message);
                    core().computerConnectExternal();
                }
            }
            case "audio" -> {
                if ("live".equals(c.state) && message.get("a") instanceof String audio && !bridged(level, c)) {
                    play(level, c, audio);
                }
            }
            case "hang" -> drop(c, null, false);
            default -> {
            }
        }
        return true;
    }

    private boolean incomingDial(Map<?, ?> message, int from, String cid, boolean addressed, long now) {
        String wanted = message.get("num") instanceof String n ? n : "";
        if (phone.getOwnNumberText().isEmpty() || !wanted.equals(phone.ownNumber())) {
            if (addressed) {
                sendTo(from, cid, "nf");
            }
            return addressed;
        }
        if (call != null && call.cid.equals(cid)) {
            return true; // the same dial again, relayed
        }
        if (call != null || phone.isBusy()) {
            sendTo(from, cid, "busy");
            return true;
        }
        String caller = message.get("cn") instanceof String cn && !cn.isEmpty() ? cn : "?";
        String label = message.get("cl") instanceof String cl && !cl.isEmpty() ? cl
                : message.get("call") instanceof String sign && !sign.isEmpty() ? sign : "Radio";
        if (!core().computerRingExternal(caller, label)) {
            Map<String, Object> busy = raw("busy", cid, from);
            busy.put("why", phone.isPowered() ? "busy" : "unpowered");
            send(busy);
            return true;
        }
        Call c = new Call(cid, false, "ringing", caller, from, now);
        c.farPhone = place(message.get("ep"));
        call = c;
        takeChannel(message); // the ring already goes out on the exchange's line
        Map<String, Object> ring = message("ring", c);
        ring.put("l", phone.getLabel());
        ring.put("ep", endpoint());
        send(ring);
        return true;
    }

    private void noteDirectory(Map<?, ?> message, int from, long now) {
        if (!(message.get("ph") instanceof Map<?, ?> list)) {
            return;
        }
        for (Object entry : list.values()) {
            if (entry instanceof Map<?, ?> e && e.get("n") instanceof String number) {
                directory.put(number, new DirEntry(from, now));
            }
        }
    }

    /** An exchange put this call on a line of its own: {@code ch}, a channel of the band; the call moves there. */
    private void takeChannel(Map<?, ?> message) {
        double ch = number(message.get("ch"));
        if (ch >= 0 && ch <= 6000 && ch == Math.floor(ch)) {
            phone.setCallChannel((int) ch);
        }
    }

    /** Ends {@code c} on this phone (the far end already knows, or is told by the caller). */
    private void drop(Call c, @Nullable String error, boolean busyTone) {
        if (call == c) {
            call = null;
        }
        phone.setLastError(error);
        if (busyTone && phone.getLevel() != null) {
            phone.getLevel().playSound(null, phone.getBlockPos(), CIOSounds.TELEPHONE_BUSY_TONE.get(), SoundSource.BLOCKS, 0.6f, 1f);
        }
        if (phone.isBusy()) {
            core().computerHangUp();
        }
    }

    // --- voice ------------------------------------------------------------------

    /** Whether this phone sends its call's audio as TeleLink audio now (a live call whose far end is a computer). */
    boolean carriesAudio(ServerLevel level) {
        Call c = call;
        return c != null && "live".equals(c.state) && !bridged(level, c);
    }

    /** Both ends are radio phones that know each other's place: Simple Voice Chat carries the call. */
    private boolean bridged(ServerLevel level, Call c) {
        return c.farPhone != null && TelephoneRegistry.get(level, c.farPhone) instanceof TelephoneNode far
                && far.isCallAnswered() && phone.getBlockPos().equals(far.voicePartnerPos());
    }

    /** What the mouthpiece picked up, as TeleLink audio: DFPWM, base64, 0.2 s a message, silence skipped. */
    private void pumpMic(ServerLevel level, Call c, long now) {
        if (!CallAudio.available()) {
            return;
        }
        short[] got = CallAudio.MIC_ON_AIR.read(CallAudio.key(level.dimension(), phone.getBlockPos()), CallAudio.SAMPLE_RATE);
        if (got != null) {
            if (c.micLength + got.length > MAX_MIC) {
                c.micLength = 0; // never let a stalled radio pile up more than two seconds
            }
            if (c.mic.length < c.micLength + got.length) {
                c.mic = java.util.Arrays.copyOf(c.mic, Math.max(c.mic.length * 2, c.micLength + got.length));
            }
            for (short sample : got) {
                c.mic[c.micLength++] = sample >> 8;
            }
        }
        while (c.micLength >= CHUNK || (c.micLength > 0 && now - c.lastAudio >= FLUSH_TICKS)) {
            int n = Math.min(CHUNK, c.micLength);
            int[] chunk = java.util.Arrays.copyOf(c.mic, n);
            System.arraycopy(c.mic, n, c.mic, 0, c.micLength - n);
            c.micLength -= n;
            c.lastAudio = now;
            int peak = 0;
            for (int v : chunk) {
                peak = Math.max(peak, Math.abs(v));
            }
            if (peak >= SILENCE) {
                if (c.encoder == null) {
                    c.encoder = new Dfpwm.Encoder();
                }
                Map<String, Object> audio = message("audio", c);
                audio.put("seq", ++c.seq);
                audio.put("a", Base64.getEncoder().encodeToString(c.encoder.encode(chunk)));
                c.sent = now;
                send(audio);
            }
        }
    }

    private void play(ServerLevel level, Call c, String base64) {
        if (!CallAudio.available()) {
            return;
        }
        byte[] dfpwm;
        try {
            dfpwm = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (c.decoder == null) {
            c.decoder = new Dfpwm.Decoder();
        }
        int[] samples = c.decoder.decode(dfpwm);
        short[] pcm = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            pcm[i] = (short) (samples[i] << 8);
        }
        CallAudio.PLAYED.offer(CallAudio.key(level.dimension(), phone.getBlockPos()), pcm);
    }

    // --- sending ------------------------------------------------------------------

    private void sendDirectory() {
        Map<String, Object> entry = new HashMap<>();
        entry.put("n", phone.ownNumber());
        entry.put("l", phone.getLabel());
        Map<Integer, Object> list = new HashMap<>();
        list.put(1, entry);
        Map<String, Object> dir = base("dir");
        dir.put("call", callsign());
        dir.put("ph", list);
        send(dir);
    }

    private void sendTo(int station, String cid, String k) {
        send(raw(k, cid, station));
    }

    private Map<String, Object> message(String k, Call c) {
        return raw(k, c.cid, c.remote);
    }

    private static Map<String, Object> raw(String k, String cid, @Nullable Integer to) {
        Map<String, Object> m = base(k);
        m.put("cid", cid);
        if (to != null) {
            m.put("to", to);
        }
        return m;
    }

    private static Map<String, Object> base(String k) {
        Map<String, Object> m = new HashMap<>();
        m.put("telelink", 1);
        m.put("v", 2);
        m.put("k", k);
        return m;
    }

    private void send(Map<String, Object> message) {
        PhoneAir.send(phone, message, false);
    }

    private String callsign() {
        return phone.getLabel().isEmpty() ? "Radio Telephone " + phone.ownNumber() : phone.getLabel();
    }

    /** "dimension|x|y|z": where this phone is, for a TeleLink 2 voice bridge. */
    private String endpoint() {
        BlockPos pos = phone.getBlockPos();
        return phone.getLevel().dimension().location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    /** A TeleLink 2 {@code ep} in this phone's dimension, or null. */
    @Nullable
    private BlockPos place(@Nullable Object ep) {
        if (!(ep instanceof String text)) {
            return null;
        }
        String[] parts = text.split("\\|");
        if (parts.length != 4 || !parts[0].equals(phone.getLevel().dimension().location().toString())) {
            return null;
        }
        try {
            return new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double number(@Nullable Object value) {
        return value instanceof Number n ? n.doubleValue() : Double.NaN;
    }
}
