package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.telephone.CioTelephone;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneBlockEntity;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneNumbers;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import com.cio.createinteroperable.voice.CallAudio;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.IArguments;
import com.cio.createinteroperable.telephone.fax.FaxDocument;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.LuaValues;
import dan200.computercraft.api.lua.MethodResult;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * A CIO Telephone (CPG, CEE or Interoperable) as a computer peripheral, type
 * {@code cio_telephone}, cabled from its tap. Reads and sets the number, area code,
 * label and the other settings; places, answers and ends calls; lists the phones
 * this one can reach; and, with Simple Voice Chat, carries call audio both ways:
 * {@link #readAudio} gives what the earpiece hears as 48&nbsp;kHz 8-bit samples,
 * the format a speaker's {@code playAudio} takes, and {@link #sendAudio} plays
 * audio from the computer out of the phone at the other end.
 *
 * <p>External calls let a computer be the far end itself (Telecontrol / Radiotronic carry
 * them over radio): it holds external routing, rings the phone with
 * {@link #ringExternal}, hears about numbers dialled off the wire ({@code telephone_dial}),
 * connects with {@link #connectExternal}, and carries the voice with {@link #readMic} and
 * {@link #playAudio}.</p>
 *
 * <p>Events, on mounted computers: {@code telephone_ring(name, number, label)},
 * {@code telephone_answer(name, number, label)}, {@code telephone_hangup(name)},
 * {@code telephone_dial(name, number)} (an external call was placed),
 * {@code telephone_audio(name)} and {@code telephone_mic(name)} (earpiece / mouthpiece
 * audio waiting to be read, at most every 50 ms each).</p>
 *
 * <p>Strings a script compares ({@code "idle"}, {@code "not_found"}, ...) are API
 * values, not translated text.</p>
 *
 * <p>Every phone number argument takes a string or a whole number ({@link #numberText}):
 * {@code dial(1234)} works like {@code dial("1234")}. A number can't carry a dash, a
 * leading zero, # or *, so those need the string.</p>
 */
final class TelephonePeripheral extends CioPeripheral {

    /** The tap: CEE node 2 on every CIO telephone (the CPG phone's comes from a mixin). */
    static final int TAP_NODE = 2;
    /** Longest label the label screen allows. */
    private static final int MAX_LABEL = 100;
    /** Most samples one sendAudio call takes, as CC's own speaker. */
    private static final int MAX_SEND = 128 * 1024;

    private final CioTelephone phone;
    private final String audioKey;
    private final Runnable onAudio = () -> queue("telephone_audio");
    private final Runnable onMic = () -> queue("telephone_mic");

    TelephonePeripheral(SmartBlockEntity be, CioTelephone phone) {
        super(be);
        this.phone = phone;
        this.audioKey = CallAudio.key(be.getLevel().dimension(), be.getBlockPos());
    }

    @Override
    public String getType() {
        return "cio_telephone";
    }

    @Override
    protected void onComputersChanged(int count) {
        CallAudio.EARPIECE.unlisten(audioKey, onAudio);
        CallAudio.MIC.unlisten(audioKey, onMic);
        if (count > 0) {
            CallAudio.EARPIECE.listen(audioKey, onAudio);
            CallAudio.MIC.listen(audioKey, onMic);
        }
    }

    @Override
    protected void unload() {
        CallAudio.EARPIECE.unlisten(audioKey, onAudio);
        CallAudio.MIC.unlisten(audioKey, onMic);
    }

    private TelephoneCore core() {
        return phone.telephoneCore();
    }

    // --- identity and settings ------------------------------------------------

    /** "cpg", "cee", "interoperable" or "radio". */
    @LuaFunction(mainThread = true)
    public String getKind() throws LuaException {
        checkPresent();
        return phone.kindId();
    }

    /** The full number, {@code AAA-NNNNNN}. */
    @LuaFunction(mainThread = true)
    public String getNumber() throws LuaException {
        checkPresent();
        return phone.ownNumber();
    }

    @LuaFunction(mainThread = true)
    public int getAreaCode() throws LuaException {
        checkPresent();
        return phone.getAreaCode();
    }

    /** The number without its area code; empty until set. */
    @LuaFunction(mainThread = true)
    public String getLocalNumber() throws LuaException {
        checkPresent();
        return phone.getOwnNumberText();
    }

    /** setNumber(areaCode, number): sets both. Returns false, "taken" when another phone already has them. */
    @LuaFunction(mainThread = true)
    public MethodResult setNumber(IArguments args) throws LuaException {
        checkPresent();
        return applyNumber(args.getInt(0), numberText(args, 1));
    }

    /** Keeps the local number. Returns false, "taken" when that combination is in use. */
    @LuaFunction(mainThread = true)
    public MethodResult setAreaCode(int areaCode) throws LuaException {
        checkPresent();
        return applyNumber(areaCode, phone.getOwnNumberText());
    }

    /** setLocalNumber(number): keeps the area code. Digits, # and *, up to 6. Returns false, "taken" when that combination is in use. */
    @LuaFunction(mainThread = true)
    public MethodResult setLocalNumber(IArguments args) throws LuaException {
        checkPresent();
        return applyNumber(phone.getAreaCode(), numberText(args, 0));
    }

    private MethodResult applyNumber(int areaCode, String number) throws LuaException {
        if (areaCode < 0 || areaCode > 999) {
            throw new LuaException("Area code must be 0 to 999");
        }
        return phone.setOwnNumber(areaCode, number) ? MethodResult.of(true) : MethodResult.of(false, "taken");
    }

    @LuaFunction(mainThread = true)
    public String getLabel() throws LuaException {
        checkPresent();
        return phone.getLabel();
    }

    @LuaFunction(mainThread = true)
    public void setLabel(String label) throws LuaException {
        checkPresent();
        phone.setLabel(label.length() > MAX_LABEL ? label.substring(0, MAX_LABEL) : label);
    }

    @LuaFunction(mainThread = true)
    public boolean isPowered() throws LuaException {
        checkPresent();
        return phone.isPowered();
    }

    @LuaFunction(mainThread = true)
    public boolean isOverheating() throws LuaException {
        checkPresent();
        return core().isOverheating();
    }

    @LuaFunction(mainThread = true)
    public boolean isAutoAnswer() throws LuaException {
        checkPresent();
        return phone.isAutoAnswer();
    }

    @LuaFunction(mainThread = true)
    public void setAutoAnswer(boolean on) throws LuaException {
        checkPresent();
        phone.setAutoAnswer(on);
    }

    /** "Pulse (3s)": calls placed from here make the answering phone's outputs cycle. */
    @LuaFunction(mainThread = true)
    public boolean isPulse() throws LuaException {
        checkPresent();
        return phone.isPulse();
    }

    @LuaFunction(mainThread = true)
    public void setPulse(boolean on) throws LuaException {
        checkPresent();
        phone.setPulse(on);
    }

    /** The number the handset calls, empty when none is set. */
    @LuaFunction(mainThread = true)
    public String getDialTarget() throws LuaException {
        checkPresent();
        return phone.getDialingTarget();
    }

    /** setDialTarget(number): {@code AAA-NNNNNN}, or a bare number meaning this phone's own area code. */
    @LuaFunction(mainThread = true)
    public void setDialTarget(IArguments args) throws LuaException {
        checkPresent();
        phone.setDialingTarget(normalize(numberText(args, 0)));
    }

    // --- radio (Radio Telephone only) ---------------------------------------

    /** True for a Radio Telephone: the methods below work on it and throw on any other phone. */
    @LuaFunction(mainThread = true)
    public boolean isRadio() throws LuaException {
        checkPresent();
        return phone instanceof RadioTelephoneBlockEntity;
    }

    /**
     * getBand(): the band's first channel (the paging channel, where an idle phone listens)
     * and its width (1 to 32). Calls move to a free channel in the band.
     */
    @LuaFunction(mainThread = true)
    public MethodResult getBand() throws LuaException {
        RadioTelephoneBlockEntity radio = radio();
        return MethodResult.of(radio.channel(), radio.bandWidth());
    }

    /** setBand(start, [width]): 0 to 6000, 1 to 32 (default 1, one channel). Retuning mid-call drops the call. */
    @LuaFunction(mainThread = true)
    public void setBand(int start, Optional<Integer> width) throws LuaException {
        RadioTelephoneBlockEntity radio = radio();
        int w = width.orElse(1);
        if (start < RadioTuning.MIN_CHANNEL || start > RadioTuning.MAX_CHANNEL) {
            throw new LuaException("Expected start in range " + RadioTuning.MIN_CHANNEL + "-" + RadioTuning.MAX_CHANNEL);
        }
        if (w < 1 || w > RadioTuning.MAX_WIDTH || start + w - 1 > RadioTuning.MAX_CHANNEL) {
            throw new LuaException("Expected width 1-" + RadioTuning.MAX_WIDTH + " (and the band within 0-6000)");
        }
        radio.setRadioTuning(new RadioTuning(start, radio.txLevel(), w));
    }

    /** The channel the current call moved to; nil when idle (the phone is on its paging channel). */
    @LuaFunction(mainThread = true)
    public MethodResult getCallChannel() throws LuaException {
        RadioTelephoneBlockEntity radio = radio();
        return radio.callChannel() < 0 ? MethodResult.of() : MethodResult.of(radio.callChannel());
    }

    /** The band's first channel (the paging channel), 0 to 6000: as the addon's Radio Modem's channels. */
    @LuaFunction(mainThread = true)
    public int getFrequency() throws LuaException {
        return radio().channel();
    }

    /** setFrequency(channel): moves the band to start at {@code channel} (0 to 6000), keeping its width. */
    @LuaFunction(mainThread = true)
    public void setFrequency(int channel) throws LuaException {
        RadioTelephoneBlockEntity radio = radio();
        if (channel < RadioTuning.MIN_CHANNEL || channel > RadioTuning.MAX_CHANNEL) {
            throw new LuaException("Expected number in range " + RadioTuning.MIN_CHANNEL + "-" + RadioTuning.MAX_CHANNEL);
        }
        radio.setRadioTuning(new RadioTuning(channel, radio.txLevel(), radio.bandWidth()));
    }

    /** The lowest and highest channel: 0, 6000. */
    @LuaFunction
    public MethodResult getFrequencyRange() {
        return MethodResult.of(RadioTuning.MIN_CHANNEL, RadioTuning.MAX_CHANNEL);
    }

    /** The transmit level, 0 to 32 as on a Radio Modem; 0 is silent. */
    @LuaFunction(mainThread = true)
    public int getTxLevel() throws LuaException {
        return radio().txLevel();
    }

    /** setTxLevel(level): 0 to 32. Every level adds 40 blocks to an omni antenna's reach (190 to a dish's) and costs RF watts. */
    @LuaFunction(mainThread = true)
    public void setTxLevel(int level) throws LuaException {
        RadioTelephoneBlockEntity radio = radio();
        if (level < 0 || level > RadioTuning.MAX_LEVEL) {
            throw new LuaException("Expected number in range 0-" + RadioTuning.MAX_LEVEL);
        }
        radio.setRadioTuning(new RadioTuning(radio.channel(), level, radio.bandWidth()));
    }

    @LuaFunction
    public int getMaxTxLevel() {
        return RadioTuning.MAX_LEVEL;
    }

    /**
     * Everything about the radio at once: {@code frequency}, {@code txLevel},
     * {@code txAntennas} / {@code rxAntennas} (found on the TX / RX pins), {@code range}
     * (blocks, before path loss), {@code transmitting} (on the addon's air), {@code available}
     * (false when the addon no longer matches what CIO was built against), and on a radio
     * call {@code signal} (0-3 bars), {@code margin} (blocks to spare, -1 off a radio call),
     * {@code interference} (another transmitter on the channel reaches this phone) and
     * {@code breakingUp} (it out-shouts the call, which drops after 3 s). {@code lastError}
     * is why the radio last failed: "channel_busy", "interference", "no_signal", "busy",
     * "not_found", or nil. {@code stationId} is the phone's TeleLink station id: the
     * {@code from} a computer sees in {@code cee_radio_message} from it.
     */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getRadioStatus() throws LuaException {
        RadioTelephoneBlockEntity radio = radio();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("frequency", radio.channel());
        out.put("bandWidth", radio.bandWidth());
        out.put("activeChannel", radio.activeChannel());
        out.put("txLevel", radio.txLevel());
        out.put("txAntennas", radio.txAntennas());
        out.put("rxAntennas", radio.rxAntennas());
        out.put("range", radio.reach());
        out.put("transmitting", radio.isTransmitting());
        out.put("available", radio.radioAvailable());
        out.put("stationId", radio.stationId());
        out.put("signal", radio.signalBars());
        out.put("margin", radio.signalMargin());
        out.put("interference", radio.hasInterference());
        out.put("breakingUp", radio.isBreakingUp());
        out.put("noise", radio.hearsAir());
        if (radio.lastError() != null) {
            out.put("lastError", radio.lastError());
        }
        return out;
    }

    private RadioTelephoneBlockEntity radio() throws LuaException {
        checkPresent();
        if (!(phone instanceof RadioTelephoneBlockEntity radio)) {
            throw new LuaException("Not a radio telephone");
        }
        return radio;
    }

    // --- calls ------------------------------------------------------------

    /** "idle", "calling" (placed, not yet answered), "ringing" (incoming) or "in_call". */
    @LuaFunction(mainThread = true)
    public String getState() throws LuaException {
        checkPresent();
        return core().callState();
    }

    /** The other end of the current or ringing call: its number and label; nil when there is none. */
    @LuaFunction(mainThread = true)
    public MethodResult getPartner() throws LuaException {
        checkPresent();
        if (core().callState().equals("idle")) {
            return MethodResult.of();
        }
        return MethodResult.of(core().partnerNumber(), core().partnerLabel());
    }

    /**
     * Calls {@code number} ({@code AAA-NNNNNN}, or a bare number in this phone's
     * area), or the dial target when left out. Returns true when it rings, else
     * false and why: "in_call", "unpowered", "no_number", "own_number",
     * "not_found" (no reachable phone has it), "busy" or, for a radio call,
     * "channel_busy" (another transmitter already uses the channel near either phone).
     */
    @LuaFunction(mainThread = true)
    public MethodResult dial(IArguments args) throws LuaException {
        checkPresent();
        String target = args.count() > 0 && args.get(0) != null ? normalize(numberText(args, 0)) : null;
        TelephoneCore.DialResult result = core().computerDial(target);
        return result == TelephoneCore.DialResult.CALLING
                ? MethodResult.of(true)
                : MethodResult.of(false, result.name().toLowerCase(Locale.ROOT));
    }

    // --- fax ---------------------------------------------------------------

    /**
     * Faxes a document: {@code fax(number, doc)} dials {@code number}, waits up to 30 s for an
     * answer, sends and hangs up; {@code fax(doc)} sends over the call already answered.
     * {@code doc} is a string (one page) or {@code {title=, owner=, pages={"...", ...}}}.
     * Returns true when under way, else false and why: "fax_busy", "no_call", "external",
     * "in_call", or what {@link #dial} would say. Progress: {@link #getFaxStatus} and the
     * {@code telephone_fax_*} events; the far phone's computers get {@code telephone_fax}.
     */
    @LuaFunction(mainThread = true)
    public MethodResult fax(IArguments args) throws LuaException {
        checkPresent();
        String number = null;
        Object doc;
        if (args.count() >= 2) {
            number = args.get(0) != null ? normalize(numberText(args, 0)) : null;
            doc = args.get(1);
        } else {
            doc = args.count() == 1 ? args.get(0) : null;
        }
        FaxDocument fax;
        try {
            fax = FaxDocument.fromLua(doc);
        } catch (IllegalArgumentException e) {
            throw new LuaException(e.getMessage());
        }
        String why = core().computerFax(number, fax);
        return why == null ? MethodResult.of(true) : MethodResult.of(false, why);
    }

    /** The fax going out: {@code {state=, number=, title=, pages=, sent=, total=, seconds=}}, or nil. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getFaxStatus() throws LuaException {
        checkPresent();
        return core().faxStatus();
    }

    /** Stops the fax going out (hanging up a call it placed). False when none is. */
    @LuaFunction(mainThread = true)
    public boolean cancelFax() throws LuaException {
        checkPresent();
        return core().cancelFax();
    }

    /** Characters a second a fax crosses the line. */
    @LuaFunction
    public int getFaxRate() {
        return TelephoneCore.faxBytesPerSecond();
    }

    /** Picks up a ringing call. False when nothing rings. */
    @LuaFunction(mainThread = true)
    public boolean answer() throws LuaException {
        checkPresent();
        return core().computerAnswer();
    }

    /** Ends the call, cancels one being placed, or rejects one ringing. False when idle. */
    @LuaFunction(mainThread = true)
    public boolean hangUp() throws LuaException {
        checkPresent();
        return core().computerHangUp();
    }

    // --- external calls (the far end is this computer, e.g. a radio link) ------

    /**
     * Takes (true) or gives up (false) calls to numbers no wired phone has, for 5 seconds:
     * call it again every second or two to keep it. While held, dialling such a number from
     * the handset (or {@link #dial}) places an external call and queues
     * {@code telephone_dial(name, number)}; carry it, then {@link #connectExternal} when the
     * far end answers or {@link #hangUp} when it can't. Letting it lapse ends an external call.
     */
    @LuaFunction(mainThread = true)
    public void setExternalRouting(boolean on) throws LuaException {
        checkPresent();
        core().holdExternalRouting(on);
    }

    @LuaFunction(mainThread = true)
    public boolean isExternalRouting() throws LuaException {
        checkPresent();
        return core().externalRoutingHeld();
    }

    /** True while the current call's far end is this computer rather than a phone. */
    @LuaFunction(mainThread = true)
    public boolean isExternalCall() throws LuaException {
        checkPresent();
        return core().isExternalCall();
    }

    /**
     * Rings this phone with a call from {@code number} (and {@code label}) that the computer
     * carries. Answering it queues {@code telephone_answer}. Returns false, "busy" or
     * "unpowered" when it can't ring. Needs external routing held.
     */
    @LuaFunction(mainThread = true)
    public MethodResult ringExternal(IArguments args) throws LuaException {
        checkPresent();
        String number = numberText(args, 0);
        Optional<String> label = args.optString(1);
        if (!core().externalRoutingHeld()) {
            return MethodResult.of(false, "no_routing");
        }
        if (!phone.isPowered()) {
            return MethodResult.of(false, "unpowered");
        }
        String name = label.orElse("");
        return core().computerRingExternal(number, name.length() > MAX_LABEL ? name.substring(0, MAX_LABEL) : name)
                ? MethodResult.of(true) : MethodResult.of(false, "busy");
    }

    /** The far end answered the external call this phone placed: it goes "in_call". False when none is waiting. */
    @LuaFunction(mainThread = true)
    public boolean connectExternal() throws LuaException {
        checkPresent();
        return core().computerConnectExternal();
    }

    /** Names the far end of the current external call (shown in the goggles and by getPartner). */
    @LuaFunction(mainThread = true)
    public void setExternalLabel(String label) throws LuaException {
        checkPresent();
        core().setExternalLabel(label.length() > MAX_LABEL ? label.substring(0, MAX_LABEL) : label);
    }

    /** Every numbered phone this one can reach: {@code {number=, label=, busy=}} each. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> listReachable() throws LuaException {
        checkPresent();
        List<Map<String, Object>> out = new ArrayList<>();
        for (TelephoneNode other : TelephoneRegistry.serverPhones()) {
            if (other == phone || other.getOwnNumberText().isEmpty()
                    || !(other instanceof BlockEntity otherBe) || otherBe.getLevel() != be.getLevel()
                    || !phone.canReach(other)) {
                continue;
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("number", other.ownNumber());
            entry.put("label", other.getLabel());
            entry.put("busy", other.isBusy());
            out.add(entry);
        }
        return out;
    }

    // --- call audio (thread-safe buffers, so not on the main thread) ---------

    /** True when call audio can flow: Simple Voice Chat installed and the voice relay on. */
    @LuaFunction
    public boolean hasAudio() {
        return CallAudio.available();
    }

    /**
     * What the earpiece heard since the last read (the far end's voices), every voice
     * mixed, as a table of 48 kHz samples from -128 to 127 (a speaker's {@code playAudio}
     * takes it as is); nil when nothing is waiting. {@code max} caps the count.
     */
    @LuaFunction
    public List<Integer> readAudio(Optional<Integer> max) {
        return toLua(CallAudio.EARPIECE.read(audioKey, limit(max)));
    }

    /** Samples waiting for {@link #readAudio}. */
    @LuaFunction
    public int getAudioWaiting() {
        return CallAudio.EARPIECE.waiting(audioKey);
    }

    /**
     * What the mouthpiece picked up since the last read (voices around this phone, on any
     * answered call), in the same format as {@link #readAudio}; nil when nothing is waiting.
     * On an external call this is what to carry to the far end.
     */
    @LuaFunction
    public List<Integer> readMic(Optional<Integer> max) {
        return toLua(CallAudio.MIC.read(audioKey, limit(max)));
    }

    /** Samples waiting for {@link #readMic}. */
    @LuaFunction
    public int getMicWaiting() {
        return CallAudio.MIC.waiting(audioKey);
    }

    /**
     * Plays {@code samples} (48 kHz, -128 to 127, as for a speaker) down the line, out of the
     * phone at the other end of an answered call. Returns false, and plays nothing, when not
     * in a call ("not_in_call"), on an external call ("external": the far end is this
     * computer), when voice is unavailable ("no_audio") or when the 3 s queue can't take it
     * all yet ("full": wait and retry).
     */
    @LuaFunction
    public MethodResult sendAudio(IArguments args) throws LuaException {
        short[] pcm = fromLua(args.getTable(0));
        if (phone.isExternalCall()) {
            return MethodResult.of(false, "external");
        }
        return offer(CallAudio.SENT, pcm);
    }

    /** Samples still queued by {@link #sendAudio}. */
    @LuaFunction
    public int getAudioQueued() {
        return CallAudio.SENT.waiting(audioKey);
    }

    /**
     * Plays {@code samples} out of this phone itself, as if they came down the line: on an
     * external call, the far end's voice. Same results as {@link #sendAudio}, without
     * "external".
     */
    @LuaFunction
    public MethodResult playAudio(IArguments args) throws LuaException {
        return offer(CallAudio.PLAYED, fromLua(args.getTable(0)));
    }

    /** Samples still queued by {@link #playAudio}. */
    @LuaFunction
    public int getPlayQueued() {
        return CallAudio.PLAYED.waiting(audioKey);
    }

    private MethodResult offer(CallAudio.Queues queue, short[] pcm) {
        if (!CallAudio.available()) {
            return MethodResult.of(false, "no_audio");
        }
        if (!phone.isCallAnswered()) {
            return MethodResult.of(false, "not_in_call");
        }
        return queue.offer(audioKey, pcm) ? MethodResult.of(true) : MethodResult.of(false, "full");
    }

    private static int limit(Optional<Integer> max) {
        return Math.max(1, max.orElse(CallAudio.SAMPLE_RATE * 2));
    }

    private static List<Integer> toLua(short[] pcm) {
        if (pcm == null) {
            return null;
        }
        List<Integer> out = new ArrayList<>(pcm.length);
        for (short sample : pcm) {
            out.add(sample >> 8);
        }
        return out;
    }

    private static short[] fromLua(Map<?, ?> table) throws LuaException {
        int length = table.size();
        if (length > MAX_SEND) {
            throw new LuaException("Too many samples (at most " + MAX_SEND + ")");
        }
        short[] pcm = new short[length];
        for (int i = 0; i < length; i++) {
            Object value = table.get((double) (i + 1));
            if (!(value instanceof Number number)) {
                throw new LuaException("Sample " + (i + 1) + " is not a number");
            }
            int sample = (int) number.doubleValue();
            if (sample < -128 || sample > 127) {
                throw new LuaException("Sample " + (i + 1) + " must be -128 to 127");
            }
            pcm[i] = (short) (sample << 8);
        }
        return pcm;
    }

    // --- helpers ------------------------------------------------------------

    /**
     * Argument {@code index} as phone-number text: a string as it is, or a whole number
     * (Lua scripts naturally write {@code dial(1234)}) as its digits.
     */
    private static String numberText(IArguments args, int index) throws LuaException {
        Object value = args.get(index);
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (d >= 0 && d < 1e15 && d == Math.floor(d)) {
                return Long.toString((long) d);
            }
        }
        throw LuaValues.badArgumentOf(args, index, "string or number");
    }

    /** {@code AAA-NNNNNN}, or a bare number in this phone's own area, to the formatted number. */
    private String normalize(String raw) throws LuaException {
        String text = raw.trim();
        int dash = text.indexOf('-');
        int area = phone.getAreaCode();
        if (dash >= 0) {
            String code = text.substring(0, dash).trim();
            if (code.isEmpty() || code.length() > 3 || !code.chars().allMatch(Character::isDigit)) {
                throw new LuaException("Bad area code in '" + raw + "'");
            }
            area = Integer.parseInt(code);
            text = text.substring(dash + 1);
        }
        String local = TelephoneNumbers.sanitizeNumberText(text);
        if (local.isEmpty()) {
            throw new LuaException("Bad number '" + raw + "'");
        }
        return TelephoneNumbers.formatNumber(area, local);
    }
}
