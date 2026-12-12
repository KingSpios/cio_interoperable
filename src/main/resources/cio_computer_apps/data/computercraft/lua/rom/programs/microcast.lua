-- Microcast: put a CIO Microphone on the air, or listen to one, and chat on the channel.
--
-- Broadcast: a CIO Microphone (Create: Interoperable) cabled to this computer's
-- signal pin hears voices (Simple Voice Chat) and the world's other sounds. Microcast
-- sends the voice from every TX Radio Modem here as C:EE typed audio
--   { type = "audio", format = "dfpwm", stream, seq, data }
-- (the addon's own radio audio), and the other sounds as sound lists
--   { microcast = 1, k = "snd", st = label, e = { { o, s, v, p, i, g, t, c }, ... } }
-- (o = play/start/update/stop, s = sound, v = volume, p = pitch, i = id of a loop or
-- song, g = it is a song, t = ticks into it, c = category), plus a beacon every 2 s
--   { microcast = 1, k = "hi", st = label, ch, np = { what is playing now, as starts } }
-- so a receiver tuned in part-way joins the songs and loops part-way.
--
-- Listen: Typed DFPWM audio from any station (or the one picked) is decoded and played
-- on the speakers on this computer's pins; sound lists are played with playSound. With
-- two speakers or more, the last one plays the sounds and the others the voice (one
-- speaker can't do both at once: it refuses playSound while audio plays).
--
-- Chat (either mode): text messages go out on every TX modem as Radiotronic console
-- messages { radiotronic = "msg", call = label, text }, so Radiotronic shows them as
-- they are; messages from Radiotronic or other Microcasts on the RX modems are shown.
--
-- Tuning follows the modems: turn a modem's knob and Microcast shows the new channel.
-- Microcast only writes a channel or level to the modems when it is changed here.
--
-- Without a computer, a broadcast is also heard on:
--   * an RX modem whose Signal pin goes to Electric Speakers and no computer
--     (the addon plays typed audio by itself; voice only);
--   * a CIO radio receiver (e.g. Beachparty's radio) tuned to the channel: voice,
--     music and sounds;
--   * an idle CIO Radio Telephone on the channel (quietly; its visor says "Noise").
--
-- Every C:EE call (modems, cee.*) takes a tick on the server thread and its
-- coroutine drops other events meanwhile, so: the UI makes no peripheral calls,
-- the radio coroutine only decodes, and the hardware work runs in its own
-- coroutines (pump, worker, speakers), each re-arming its timer after its calls.

local VERSION = "1.1"
local CHUNK_BYTES = 1200      -- DFPWM bytes per audio message: 9600 samples, 0.2 s
local READ_SAMPLES = 48000    -- most samples one pump cycle reads (1 s)
local PUMP_EVERY = 0.2
local BEACON_EVERY = 2
local STATION_TTL = 30        -- a station not heard for this long leaves the list
local MAX_BEHIND = 10         -- voice chunks a speaker may lag before it skips ahead (2 s)
local VOICE_HOLD = 0.6        -- the VOICE light stays on this long after the last voice
local CHAT_MAX = 100
local CHAT_TEXT_MAX = 200
local DIR = "/microcast"
local SETTINGS_FILE = DIR .. "/settings.lua"
local BOOT_FILE = "/startup/microcast.lua"

local dfpwm = require("cc.audio.dfpwm")

---------------------------------------------------------------- settings

local DEFAULTS = {
    mode = "broadcast", label = "", channel = 1200, level = 16,
    station = false, gain = 1.0, sounds = true, autostart = false,
}
local cfg = {}

local function loadSettings()
    for k, v in pairs(DEFAULTS) do cfg[k] = v end
    if not fs.exists(SETTINGS_FILE) then return end
    local f = fs.open(SETTINGS_FILE, "r")
    if not f then return end
    local ok, t = pcall(textutils.unserialize, f.readAll())
    f.close()
    if not ok or type(t) ~= "table" then return end
    for k, v in pairs(DEFAULTS) do
        if t[k] ~= nil and (type(t[k]) == type(v) or (k == "station" and type(t[k]) == "number")) then cfg[k] = t[k] end
    end
    if cfg.mode ~= "broadcast" and cfg.mode ~= "listen" then cfg.mode = "broadcast" end
end

local function saveSettings()
    pcall(function()
        if not fs.exists(DIR) then fs.makeDir(DIR) end
        local f = fs.open(SETTINGS_FILE, "w")
        f.write(textutils.serialize(cfg))
        f.close()
    end)
end

local function callsign()
    if cfg.label ~= "" then return cfg.label end
    local l = os.getComputerLabel and os.getComputerLabel()
    return (l and l ~= "") and l or ("Microcast #" .. os.getComputerID())
end

---------------------------------------------------------------- state

local S = {
    mics = {}, txs = {}, rxs = {}, speakers = {},
    mic = nil,          -- getStatus() of the first microphone
    on = false,         -- on the air / listening
    since = 0,
    stream = nil, seq = 0,
    sentAudio = 0, sentSounds = 0, reached = nil, voiceSeconds = 0,
    soundsWaiting = false,
    airSounds = {},     -- broadcast: loops and songs the microphone hears now, id -> { s, g, c, v, p, startMs }
    stations = {},      -- by sender id: { label, t, chunks, sounds }
    voice = { first = 1, last = 0, chunks = {} },
    soundQueue = {},
    played = 0, playedSounds = 0,
    started = {},       -- listen: loops / songs this computer started: id -> true
    inSounds = {},      -- listen: loops and songs the station has on now, "from|id" -> { s, g }
    decoders = {},
    jobs = {},
    pending = nil,      -- a retune sent to the modems, not yet read back: { channel, level, untilT }
    rediscover = true, polls = 0,
    meter = { out = 0, outT = -math.huge, inn = 0, innT = -math.huge, innFrom = nil, lastOut = nil, lastIn = nil,
              lastOutT = -math.huge, lastInT = -math.huge },
    chat = {}, chatText = "", chatScroll = 0, unread = 0,
    view = "main",      -- "main" (the mode's page) or "chat"
    menu = nil,         -- the open dropdown's name
    dialog = nil,       -- { title, text, numeric, min, max, apply }
    log = {},
    status = "", dirty = true, quit = false,
}

local function addLog(text)
    local t = textutils.formatTime and textutils.formatTime(os.time(), true) or ""
    table.insert(S.log, 1, ("%5s %s"):format(t, text))
    while #S.log > 40 do table.remove(S.log) end
    S.dirty = true
end

local function setStatus(text)
    S.status, S.dirty = text, true
end

local function enqueue(fn)
    S.jobs[#S.jobs + 1] = fn
    os.queueEvent("microcast_job")
end

local function call(h, name, ...)
    local f = h and h[name]
    if type(f) ~= "function" then return nil end
    local ok, v, w = pcall(f, ...)
    if ok then return v, w end
    return nil, v
end

-- "minecraft:music_disc.cat" -> "cat"; "powergrid:alarm_bell" -> "alarm bell".
local function soundName(s)
    s = tostring(s or "")
    local tail = s:match("music_disc%.(.+)$") or s:match("([^%.:/]+)$") or s
    return (tail:gsub("_", " "))
end

local function addChat(who, text, kind)
    local t = textutils.formatTime and textutils.formatTime(os.time(), true) or ""
    S.chat[#S.chat + 1] = { t = t, who = who, text = text, kind = kind }
    while #S.chat > CHAT_MAX do table.remove(S.chat, 1) end
    if kind == "in" and S.view ~= "chat" then S.unread = S.unread + 1 end
    if S.view == "chat" then S.chatScroll = 0 end
    S.dirty = true
end

---------------------------------------------------------------- devices

local function isSpeaker(h)
    return type(h) == "table" and type(h.playAudio) == "function" and type(h.playSound) == "function"
end

local function addSpeakers(list, got, where)
    if isSpeaker(got) then
        list[#list + 1] = { h = got, where = where }
    elseif type(got) == "table" then
        for i, h in ipairs(got) do
            if isSpeaker(h) then list[#list + 1] = { h = h, where = where .. "." .. i } end
        end
    end
end

-- Worker only: every call here is a main-thread call.
local function discover()
    local mics, radios, speakers = {}, {}, {}
    for _, n in ipairs(peripheral.getNames()) do
        local t = peripheral.getType(n)
        if t == "cio_microphone" then mics[#mics + 1] = { h = peripheral.wrap(n), where = n } end
    end
    if type(cee) == "table" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 9 do
            if type(cee.getPeripherals) == "function" then
                local ok, ps = pcall(cee.getPeripherals, pin)
                if ok and type(ps) == "table" then
                    for _, h in ipairs(ps) do
                        if type(h) == "table" and h.getRole and h.transmit then
                            radios[#radios + 1] = { h = h, where = "pin " .. pin }
                        elseif type(h) == "table" and h.readSounds and #mics == 0 then
                            -- Not mounted (no events), but reads keep it listening.
                            mics[#mics + 1] = { h = h, where = "pin " .. pin }
                        end
                    end
                end
            end
            local getter = cee.getSpeakers or cee.getSpeaker
            if type(getter) == "function" then
                local ok, sp = pcall(getter, pin)
                if ok then addSpeakers(speakers, sp, "pin " .. pin) end
            end
        end
    end
    for _, n in ipairs(peripheral.getNames()) do
        local t = peripheral.getType(n)
        if t == "cee_radio" and #radios == 0 then radios[#radios + 1] = { h = peripheral.wrap(n), where = n } end
        -- Electric Speakers mounted on a side are the pin's speakers again: only plain CC ones.
        if t == "speaker" or (t == "cee_speaker" and type(cee) ~= "table") then
            speakers[#speakers + 1] = { h = peripheral.wrap(n), where = n }
        end
    end
    local txs, rxs = {}, {}
    for _, r in ipairs(radios) do
        if call(r.h, "getRole") == "tx" then txs[#txs + 1] = r else rxs[#rxs + 1] = r end
    end
    S.mics, S.txs, S.rxs, S.speakers = mics, txs, rxs, speakers
    S.dirty = true
end

-- The modem whose tuning the page shows: the mode's own kind first.
local function primary()
    if cfg.mode == "broadcast" then return S.txs[1] or S.rxs[1] end
    return S.rxs[1] or S.txs[1]
end

local function allModems()
    local out = {}
    for _, r in ipairs(S.txs) do out[#out + 1] = r end
    for _, r in ipairs(S.rxs) do out[#out + 1] = r end
    return out
end

-- Whether the modems here are on different channels.
local function mixed()
    local p = primary()
    if not p or p.ch == nil then return false end
    for _, r in ipairs(allModems()) do
        if r.ch ~= nil and r.ch ~= p.ch then return true end
    end
    return false
end

-- RX modems at level 0 decode nothing.
local function deafRx()
    for _, r in ipairs(S.rxs) do if r.lvl == 0 then return true end end
    return false
end

-- Worker only. Reads the modems; their channel and level become the program's (a knob
-- turned by hand shows here), unless a retune of ours hasn't been read back yet.
local function poll()
    local m = S.mics[1]
    S.mic = m and call(m.h, "getStatus") or nil
    for _, list in ipairs({ S.txs, S.rxs }) do
        for _, r in ipairs(list) do
            r.ch = call(r.h, "getChannel")
            r.lvl = call(r.h, "getLevel")
            r.range = call(r.h, "getRange")
            r.err = call(r.h, "getLastError")
            if list == S.txs then r.ok = call(r.h, "canTransmit") else r.ok = call(r.h, "isOn") end
        end
    end
    local p, tx = primary(), S.txs[1]
    local pend = S.pending
    if pend and os.clock() > pend.untilT then S.pending, pend = nil, nil end
    if pend then
        if (pend.channel == nil or (p and p.ch == pend.channel)) and (pend.level == nil or (tx and tx.lvl == pend.level)) then
            S.pending = nil
        end
    else
        local changed = false
        if p and type(p.ch) == "number" and p.ch ~= cfg.channel then
            if S.polls > 0 then addLog(("Modem retuned to channel %d."):format(p.ch)) end
            cfg.channel, changed = p.ch, true
        end
        if tx and type(tx.lvl) == "number" and tx.lvl ~= cfg.level then
            if S.polls > 0 then addLog(("TX level set to %d on the modem."):format(tx.lvl)) end
            cfg.level, changed = tx.lvl, true
        end
        if changed then saveSettings() end
    end
    S.polls = S.polls + 1
    S.dirty = true
end

-- From the menus: put the modems on cfg.channel / cfg.level (only then are they written).
local function retune(channel, level)
    S.pending = { channel = channel, level = level, untilT = os.clock() + 3 }
    enqueue(function()
        for _, r in ipairs(allModems()) do
            if channel then call(r.h, "setChannel", channel) end
        end
        if level then
            for _, r in ipairs(S.txs) do call(r.h, "setLevel", level) end
            -- An RX modem only needs to be above 0.
            for _, r in ipairs(S.rxs) do call(r.h, "setLevel", math.max(1, level)) end
        end
        poll()
    end)
    S.dirty = true
end

local function wakeRx()
    enqueue(function()
        for _, r in ipairs(S.rxs) do
            if r.lvl == 0 then call(r.h, "setLevel", 1) end
        end
        poll()
    end)
end

---------------------------------------------------------------- broadcasting

local function transmitAll(msg)
    local best
    for _, r in ipairs(S.txs) do
        local n, err = call(r.h, "transmit", msg)
        if type(n) == "number" then best = math.max(best or 0, n) else r.err = err end
    end
    return best
end

local encoder
local function readVoice(mic)
    local bytes = call(mic.h, "readDfpwm", READ_SAMPLES)
    if bytes == nil and mic.h.readDfpwm == nil then
        -- An older CIO: encode here.
        local samples = call(mic.h, "readAudio", READ_SAMPLES)
        if samples then
            encoder = encoder or dfpwm.make_encoder()
            bytes = encoder(samples)
        end
    end
    return bytes
end

-- The loudest sample of a decoded chunk, 0-1.
local function peak(samples)
    local p = 0
    for i = 1, #samples, 4 do
        local v = samples[i]
        if v < 0 then v = -v end
        if v > p then p = v end
    end
    return math.min(1, p / 127)
end

local meterDecoder
local function meterOut(bytes)
    meterDecoder = meterDecoder or dfpwm.make_decoder()
    local m = S.meter
    m.out, m.outT = peak(meterDecoder(bytes)), os.clock()
end

local function goOnAir()
    S.on, S.since = true, os.clock()
    S.stream = ("microcast-%d-%d"):format(os.getComputerID(), os.epoch("utc"))
    S.seq, S.sentAudio, S.sentSounds, S.voiceSeconds = 0, 0, 0, 0
    addLog(("On the air: %s, channel %d."):format(callsign(), cfg.channel))
end

-- The end of a stream (a few bytes of silence, eos), so receivers stop at once.
local function endOfStream(stream, seq)
    return { type = "audio", format = "dfpwm", stream = stream, seq = seq,
        data = ("\85"):rep(16), eos = true, microcast = 1, st = callsign() }
end

local function goOffAir()
    if not S.on then return end
    S.on = false
    -- The pump sends it on its next cycle (the worker may be busy finding devices).
    S.ending = endOfStream(S.stream, S.seq)
    addLog("Off the air.")
end

-- What the microphone has playing now, as starts, for the beacon.
local function nowPlaying()
    local np, now = {}, os.epoch("utc")
    for id, a in pairs(S.airSounds) do
        np[#np + 1] = { o = "start", s = a.s, i = id, g = a.g or nil, c = a.c, v = a.v, p = a.p,
            t = a.startMs and math.floor((now - a.startMs) / 50) or nil }
    end
    return np
end

-- Keeps S.airSounds in step with what the microphone reported.
local function trackAir(s)
    local m = S.meter
    if s.op == "play" then
        m.lastOut, m.lastOutT = s.sound, os.clock()
    elseif s.op == "start" then
        S.airSounds[s.id or 0] = { s = s.sound, g = s.song, c = s.category, v = s.volume, p = s.pitch,
            startMs = os.epoch("utc") - (tonumber(s.elapsed) or 0) * 50 }
        if s.song then m.lastOut, m.lastOutT = s.sound, os.clock() end
    elseif s.op == "update" then
        local a = S.airSounds[s.id or 0]
        if a then a.v, a.p = s.volume, s.pitch end
    elseif s.op == "stop" then
        S.airSounds[s.id or 0] = nil
    end
end

-- The pump: reads the microphone and transmits, every PUMP_EVERY seconds.
local function pump()
    local lastBeacon, lastSounds = -math.huge, -math.huge
    while not S.quit do
        local mic = S.mics[1]
        if S.ending then
            local msg = S.ending
            S.ending = nil
            transmitAll(msg)
            S.airSounds = {}
        end
        if cfg.mode == "broadcast" and S.on and mic and #S.txs > 0 then
            local bytes = readVoice(mic)
            if type(bytes) == "string" and #bytes > 0 then
                meterOut(bytes)
                for i = 1, #bytes, CHUNK_BYTES do
                    local n = transmitAll({ type = "audio", format = "dfpwm", stream = S.stream, seq = S.seq,
                        data = bytes:sub(i, i + CHUNK_BYTES - 1), microcast = 1, st = callsign() })
                    S.seq = S.seq + 1
                    S.sentAudio = S.sentAudio + 1
                    S.reached = n
                end
                S.voiceSeconds = S.voiceSeconds + #bytes * 8 / 48000
                S.dirty = true
            end
            -- Mounted microphones say when sounds arrive; check the others every second.
            if cfg.sounds and (S.soundsWaiting or os.clock() - lastSounds >= 1) then
                S.soundsWaiting, lastSounds = false, os.clock()
                local list = call(mic.h, "readSounds")
                if type(list) == "table" and #list > 0 then
                    local e = {}
                    for _, s in ipairs(list) do
                        trackAir(s)
                        e[#e + 1] = { o = s.op, s = s.sound, v = s.volume, p = s.pitch, i = s.id, g = s.song or nil,
                            t = s.elapsed, c = s.category }
                    end
                    transmitAll({ microcast = 1, k = "snd", st = callsign(), e = e })
                    S.sentSounds = S.sentSounds + #e
                    S.dirty = true
                end
            end
            if os.clock() - lastBeacon >= BEACON_EVERY then
                lastBeacon = os.clock()
                local p = primary()
                transmitAll({ microcast = 1, k = "hi", st = callsign(), ch = (p and p.ch) or cfg.channel,
                    np = cfg.sounds and nowPlaying() or nil })
            end
        elseif cfg.mode == "broadcast" and S.on and mic then
            -- Keep a cee.getPeripheral microphone listening even with no modem yet.
            call(mic.h, "isLive")
        end
        local id = os.startTimer(PUMP_EVERY)
        repeat local _, t = os.pullEvent("timer") until t == id
    end
end

---------------------------------------------------------------- listening

local function voiceSpeakers()
    local n = #S.speakers
    if n >= 2 and cfg.sounds then return 1, n - 1, S.speakers[n] end
    return 1, n, S.speakers[1]
end

local function accepts(from)
    return cfg.station == false or cfg.station == from
end

local function station(from, label)
    local st = S.stations[from]
    if not st then
        st = { chunks = 0, sounds = 0 }
        S.stations[from] = st
        addLog(("Heard %s (#%d)."):format(label or ("#" .. from), from))
    end
    st.t = os.clock()
    if label then st.label = label end
    return st
end

local function senderName(from, call)
    if type(call) == "string" and call ~= "" then return call end
    local st = S.stations[from]
    return (st and st.label) or ("#" .. tostring(from))
end

-- A sound entry for the listen indicators.
local function trackIn(from, s)
    local m, key = S.meter, from .. "|" .. tostring(s.i)
    if s.o == "play" then
        m.lastIn, m.lastInT = s.s, os.clock()
    elseif s.o == "start" or s.o == "update" then
        S.inSounds[key] = { s = s.s, g = s.g, from = from }
        if s.g then m.lastIn, m.lastInT = s.s, os.clock() end
    elseif s.o == "stop" then
        S.inSounds[key] = nil
    end
end

local function forgetIn(from)
    for k, v in pairs(S.inSounds) do if v.from == from then S.inSounds[k] = nil end end
end

local function queueSound(s)
    S.soundQueue[#S.soundQueue + 1] = s
    while #S.soundQueue > 64 do table.remove(S.soundQueue, 1) end
end

-- Chat: Radiotronic console messages (labelled or plain text) and our own.
local function onChat(from, msg)
    if from == os.getComputerID() then return end
    if type(msg) == "string" then
        addChat(senderName(from), msg, "in")
    elseif type(msg) == "table" and msg.radiotronic == "msg" and type(msg.text) == "string" then
        if type(msg.call) == "string" and S.stations[from] then S.stations[from].label = msg.call end
        addChat(senderName(from, msg.call), msg.text, "in")
    end
end

-- The radio coroutine: no peripheral calls here, only decoding.
local function onRadio(ch, from, msg)
    if type(msg) == "string" or (type(msg) == "table" and msg.radiotronic == "msg") then
        onChat(from, msg)
        return
    end
    if cfg.mode ~= "listen" or type(msg) ~= "table" then return end
    if msg.type == "audio" and msg.format == "dfpwm" and type(msg.data) == "string" then
        local st = station(from, msg.st)
        st.chunks = st.chunks + 1
        S.dirty = true
        if msg.eos then forgetIn(from) end
        if not S.on or not accepts(from) then return end
        local key = from .. "|" .. tostring(msg.stream)
        local d = S.decoders[key]
        if not d then
            d = { dec = dfpwm.make_decoder() }
            S.decoders[key] = d
        end
        d.t = os.clock()
        local samples = d.dec(msg.data)
        if not msg.eos then
            S.meter.inn, S.meter.innT, S.meter.innFrom = peak(samples), os.clock(), from
        end
        local v = S.voice
        v.last = v.last + 1
        v.chunks[v.last] = samples
        os.queueEvent("microcast_feed")
    elseif msg.microcast == 1 and msg.k == "snd" and type(msg.e) == "table" then
        local st = station(from, msg.st)
        st.sounds = st.sounds + #msg.e
        if not S.on or not accepts(from) then return end
        for _, s in ipairs(msg.e) do
            if type(s) == "table" and type(s.s) == "string" then
                trackIn(from, s)
                if cfg.sounds then queueSound(s) end
            end
        end
        S.dirty = true
        os.queueEvent("microcast_feed")
    elseif msg.microcast == 1 and msg.k == "hi" then
        station(from, msg.st)
        -- What the station has playing: start what we missed (tuned in part-way).
        if S.on and accepts(from) and type(msg.np) == "table" then
            for _, s in ipairs(msg.np) do
                if type(s) == "table" and type(s.s) == "string" then
                    local key = from .. "|" .. tostring(s.i)
                    if not S.inSounds[key] then
                        trackIn(from, s)
                        if cfg.sounds then queueSound(s) end
                    end
                end
            end
            os.queueEvent("microcast_feed")
        end
        S.dirty = true
    end
end

local function playOne(sp, s, dedicated)
    local vol = math.max(0, math.min(3, (tonumber(s.v) or 1) * cfg.gain))
    local pitch = math.max(0.5, math.min(2, tonumber(s.p) or 1))
    if s.o == "play" then
        if vol > 0.01 and call(sp.h, "playSound", s.s, vol, pitch) then S.playedSounds = S.playedSounds + 1 end
    elseif s.o == "start" or s.o == "update" then
        -- Loops often start silent and get louder: play once it is heard.
        if s.i and not S.started[s.i] and vol > 0.05 and call(sp.h, "playSound", s.s, vol, pitch) then
            S.started[s.i] = true
            S.playedSounds = S.playedSounds + 1
        end
    elseif s.o == "stop" and s.i and S.started[s.i] then
        S.started[s.i] = nil
        -- stop() silences the whole speaker: only on one that plays sounds alone.
        if dedicated then call(sp.h, "stop") end
    end
end

-- The speakers coroutine: feeds decoded voice to each voice speaker, plays sounds.
local function speakers()
    while not S.quit do
        local v = S.voice
        if cfg.mode == "listen" and S.on and #S.speakers > 0 then
            local a, b, soundSp = voiceSpeakers()
            local oldest = v.last + 1
            for i = a, b do
                local sp = S.speakers[i]
                sp.next = math.max(sp.next or v.first, v.first)
                if v.last - sp.next >= MAX_BEHIND then sp.next = v.last - 1 end
                while sp.next <= v.last do
                    local ok = call(sp.h, "playAudio", v.chunks[sp.next], math.min(3, cfg.gain))
                    if not ok then break end
                    sp.next = sp.next + 1
                    S.played = S.played + 1
                end
                oldest = math.min(oldest, sp.next)
            end
            for i = v.first, oldest - 1 do v.chunks[i] = nil end
            v.first = math.max(v.first, oldest)
            local queue = S.soundQueue
            S.soundQueue = {}
            for _, s in ipairs(queue) do playOne(soundSp, s, b < #S.speakers) end
        else
            for i = v.first, v.last do v.chunks[i] = nil end
            v.first = v.last + 1
            S.soundQueue = {}
        end
        local id = os.startTimer(0.25)
        while true do
            local e, p = os.pullEvent()
            if (e == "timer" and p == id) or e == "speaker_audio_empty" or e == "microcast_feed" then break end
        end
    end
end

local function radio()
    while not S.quit do
        local ev = table.pack(os.pullEvent())
        local e = ev[1]
        if e == "cee_radio_message" then
            onRadio(ev[2], ev[3], ev[4])
        elseif e == "microphone_sound" then
            S.soundsWaiting = true
        elseif e == "peripheral" or e == "peripheral_detach" then
            S.rediscover = true
        end
    end
end

---------------------------------------------------------------- worker

local function worker()
    local lastPoll, lastFind = -math.huge, -math.huge
    while not S.quit do
        while #S.jobs > 0 do
            local job = table.remove(S.jobs, 1)
            local ok, err = pcall(job)
            if not ok then addLog("Error: " .. tostring(err)) end
        end
        if S.rediscover or os.clock() - lastFind >= 10 then
            S.rediscover, lastFind = false, os.clock()
            discover()
            lastPoll = -math.huge
        end
        if os.clock() - lastPoll >= 1 then
            lastPoll = os.clock()
            poll()
        end
        local now = os.clock()
        for k, d in pairs(S.decoders) do if now - d.t > 10 then S.decoders[k] = nil end end
        for id, st in pairs(S.stations) do
            if now - st.t > STATION_TTL then S.stations[id] = nil; forgetIn(id); S.dirty = true end
        end
        if #S.jobs == 0 then
            local id = os.startTimer(0.25)
            while true do
                local e, p = os.pullEvent()
                if (e == "timer" and p == id) or e == "microcast_job" then break end
            end
        end
    end
end

---------------------------------------------------------------- drawing

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)
local BG, FG, DIM, ACC, OK, BAD, WARN = colours.black, colours.white, colours.lightGrey, colours.cyan, colours.lime,
    colours.red, colours.yellow
local BAR, MENU = colours.blue, colours.grey
local buttons = {}
local actions = {}

local function put(x, y, s, fg, bg)
    buf.setCursorPos(x, y)
    buf.setTextColour(fg or FG)
    buf.setBackgroundColour(bg or BG)
    buf.write(s)
end

local function fit(s, n)
    s = tostring(s)
    if n <= 0 then return "" end
    if #s > n then return s:sub(1, math.max(0, n - 1)) .. "~" end
    return s .. (" "):rep(n - #s)
end

local function button(x, y, text, fg, bg, action)
    put(x, y, text, fg, bg)
    buttons[#buttons + 1] = { x1 = x, x2 = x + #text - 1, y = y, action = action }
end

local function clock(seconds)
    seconds = math.floor(seconds)
    return ("%02d:%02d"):format(math.floor(seconds / 60), seconds % 60)
end

local function stationName(id)
    local st = S.stations[id]
    return ((st and st.label) or "station") .. " #" .. id
end

local function sortedStations()
    local ids = {}
    for id in pairs(S.stations) do ids[#ids + 1] = id end
    table.sort(ids)
    return ids
end

local function row(y, label, value, colour)
    put(2, y, fit(label, 9), DIM)
    put(11, y, fit(value, W - 11), colour or FG)
end

-- A light and a 10-cell level bar: "(*) [#######...] text".
local function meterRow(y, label, on, level, text, colour)
    put(2, y, fit(label, 9), DIM)
    put(11, y, "  ", FG, on and OK or colours.grey)
    local cells = on and math.max(1, math.floor(level * 10 + 0.5)) or 0
    put(14, y, ("|"):rep(cells), on and OK or DIM)
    put(14 + cells, y, ("."):rep(10 - cells), colours.grey)
    put(25, y, fit(text, W - 25), colour or (on and FG or DIM))
end

local function musicRow(y, sounds, last, lastT)
    local song, loops = nil, 0
    for _, a in pairs(sounds) do
        if a.g then song = song or a.s else loops = loops + 1 end
    end
    local recent = os.clock() - lastT < 1.5
    local on = song ~= nil or loops > 0 or recent
    put(2, y, fit("Music", 9), DIM)
    put(11, y, "  ", FG, song and colours.purple or (on and OK or colours.grey))
    local text
    if song then text = "playing " .. soundName(song)
    elseif loops > 0 then text = ("%d sound%s playing"):format(loops, loops == 1 and "" or "s")
    elseif recent and last then text = soundName(last)
    else text = "nothing" end
    if (song and loops > 0) then text = text .. (" +%d"):format(loops) end
    put(14, y, fit(text, W - 14), on and FG or DIM)
end

local function modemLine(list, what)
    if #list == 0 then return "none - cable a " .. what .. " modem's Signal pin here", BAD end
    local r = list[1]
    local s = ("%s  ch %s  lvl %s"):format(r.where, tostring(r.ch or "?"), tostring(r.lvl or "?"))
    if what == "TX" and r.range then s = s .. "  reach " .. r.range end
    if #list > 1 then s = s .. ("  (+%d)"):format(#list - 1) end
    if r.ok == false then return s .. "  " .. tostring(r.err or "off"), BAD end
    if what == "RX" and r.lvl == 0 then return s .. "  level 0 hears nothing", WARN end
    return s, OK
end

---------------------------------------------------------------- menus

local MENUS = { "Air", "Tune", "Station", "Options" }

local function check(on) return on and "[x] " or "[ ] " end

-- Each item: { label, action } or { "-" } for a rule; nil action = greyed.
local function menuItems(name)
    local items = {}
    local function add(label, action) items[#items + 1] = { label = label, action = action } end
    if name == "Air" then
        if cfg.mode == "broadcast" then
            add(S.on and "Go off the air" or "Go on the air", actions.toggle)
            add("Switch to Listen", function() actions.mode("listen") end)
        else
            add(S.on and "Stop listening" or "Start listening", actions.toggle)
            add("Switch to Broadcast", function() actions.mode("broadcast") end)
        end
        add("Chat", function() actions.view("chat") end)
        add("-")
        add("Clear log", function() S.log = {}; S.dirty = true end)
        add("Quit Microcast", function() S.quit = true end)
    elseif name == "Tune" then
        add(("Channel %d..."):format(cfg.channel), function() actions.ask("channel") end)
        add("Channel +1", function() actions.step("channel", 1) end)
        add("Channel -1", function() actions.step("channel", -1) end)
        add(("TX level %d..."):format(cfg.level), function() actions.ask("level") end)
        add("TX level +1", function() actions.step("level", 1) end)
        add("TX level -1", function() actions.step("level", -1) end)
        if mixed() then add(("Put every modem on %d"):format(cfg.channel), function() retune(cfg.channel, nil) end) end
        if deafRx() then add("Wake RX modems (level 0)", wakeRx) end
        add("-")
        add("Find devices again", function() S.rediscover = true; os.queueEvent("microcast_job") end)
    elseif name == "Station" then
        if cfg.mode == "broadcast" then
            add("Name: " .. callsign() .. "...", function() actions.ask("label") end)
            if cfg.label ~= "" then add("Use the computer's label", function() cfg.label = ""; saveSettings(); S.dirty = true end) end
        else
            add(check(cfg.station == false) .. "Any station", function() cfg.station = false; saveSettings(); S.dirty = true end)
            for _, id in ipairs(sortedStations()) do
                add(check(cfg.station == id) .. stationName(id), function() actions.pick(id) end)
            end
            if next(S.stations) == nil then add("(no station heard yet)") end
        end
    elseif name == "Options" then
        if cfg.mode == "broadcast" then
            add(check(cfg.sounds) .. "Send music and sounds", function() actions.toggleSounds() end)
        else
            add(check(cfg.sounds) .. "Play music and sounds", function() actions.toggleSounds() end)
            add(("Volume %.1f  louder"):format(cfg.gain), function() actions.volume(0.1) end)
            add(("Volume %.1f  quieter"):format(cfg.gain), function() actions.volume(-0.1) end)
        end
        add(check(cfg.autostart) .. (cfg.mode == "broadcast" and "Go on air at launch" or "Listen at launch"),
            function() cfg.autostart = not cfg.autostart; saveSettings(); S.dirty = true end)
        add(check(fs.exists(BOOT_FILE)) .. "Run at boot", actions.toggleBoot)
    end
    return items
end

local MENU_X = {}

local function drawMenuBar()
    put(1, 2, (" "):rep(W), FG, MENU)
    local x = 2
    for _, name in ipairs(MENUS) do
        local open = S.menu == name
        local label = " " .. name .. " "
        MENU_X[name] = x
        button(x, 2, label, open and colours.black or FG, open and ACC or MENU, function()
            S.menu = (S.menu ~= name) and name or nil
            S.dirty = true
        end)
        x = x + #label + 1
    end
    local state, colour
    if cfg.mode == "broadcast" then state, colour = S.on and " ON AIR " or " OFF AIR ", S.on and BAD or colours.grey
    else state, colour = S.on and " LISTENING " or " NOT LISTENING ", S.on and OK or colours.grey end
    put(W - #state + 1, 2, state, colours.black, colour)
end

local function drawDropdown()
    local name = S.menu
    if not name then return end
    local items = menuItems(name)
    local width = 0
    for _, it in ipairs(items) do width = math.max(width, #it.label) end
    width = width + 2
    local x = math.min(MENU_X[name] or 2, W - width + 1)
    for i, it in ipairs(items) do
        local y = 2 + i
        if y > H then break end
        if it.label == "-" then
            put(x, y, ("-"):rep(width), colours.grey, colours.white)
        elseif it.action then
            button(x, y, " " .. fit(it.label, width - 1), colours.black, colours.white, function()
                S.menu = nil
                it.action()
                S.dirty = true
            end)
        else
            put(x, y, " " .. fit(it.label, width - 1), colours.grey, colours.white)
        end
    end
end

-- A small box in the middle: a text field (with steppers for numbers), OK and Cancel.
local function drawDialog()
    local d = S.dialog
    if not d then return end
    local w = math.min(W - 4, 40)
    local x, y = math.floor((W - w) / 2) + 1, math.floor(H / 2) - 2
    for r = y, y + 4 do put(x, r, (" "):rep(w), colours.black, colours.white) end
    put(x + 1, y, fit(d.title, w - 2), colours.black, colours.white)
    local field = d.numeric and 8 or w - 4
    local fx = d.numeric and x + math.floor((w - field) / 2) or x + 2
    put(fx, y + 2, fit(d.text .. "_", field), FG, colours.grey)
    if d.numeric then
        local function stepper(bx, label, delta)
            button(bx, y + 2, label, colours.black, colours.lightGrey, function()
                local n = (tonumber(d.text) or d.min) + delta
                d.text = tostring(math.max(d.min, math.min(d.max, n)))
                S.dirty = true
            end)
        end
        local big = d.max >= 1000 and 100 or 10
        stepper(fx - 10, " -" .. big .. " ", -big)
        stepper(fx - 4, " - ", -1)
        stepper(fx + field + 1, " + ", 1)
        stepper(fx + field + 5, " +" .. big .. " ", big)
    end
    button(x + w - 18, y + 4, "  OK  ", colours.black, OK, actions.commit)
    button(x + w - 10, y + 4, " Cancel ", colours.black, colours.lightGrey, function() S.dialog = nil; S.dirty = true end)
end

---------------------------------------------------------------- pages

local function drawBroadcast()
    local m, st = S.mics[1], S.mic
    if not m then
        row(4, "Mic", "none - cable a Microphone's data pin here", BAD)
    elseif not st then
        row(4, "Mic", m.where, DIM)
    else
        local state, colour = "live", OK
        if not st.powered then state, colour = ("no power (%s V)"):format(tostring(st.voltage)), BAD
        elseif not st.enabled then state, colour = "off (flip its switch)", BAD
        elseif not st.live then state, colour = "idle", DIM end
        row(4, "Mic", (st.label ~= "" and st.label or m.where) .. "  " .. state, colour)
    end
    local mt = S.meter
    local talking = os.clock() - mt.outT < VOICE_HOLD
    if st and not st.voice then
        meterRow(5, "Voice", false, 0, "needs Simple Voice Chat", WARN)
    else
        meterRow(5, "Voice", talking, mt.out, talking and "talking" or "quiet")
    end
    if cfg.sounds then
        musicRow(6, S.airSounds, mt.lastOut, mt.lastOutT)
    else
        row(6, "Music", "not sent (Options)", DIM)
    end
    local text, colour = modemLine(S.txs, "TX")
    row(7, "TX modem", text, colour)
    row(8, "Tuned", ("channel %d  level %d%s"):format(cfg.channel, cfg.level, mixed() and "  modems differ!" or ""),
        mixed() and WARN or FG)
    row(9, "Station", callsign())
    if S.on then
        row(10, "On air", ("%s  voice %.1f s  sounds %d  rx %s"):format(clock(os.clock() - S.since),
            S.voiceSeconds, S.sentSounds, tostring(S.reached or 0)), OK)
    end
    local label = S.on and "  ON AIR - stop  " or "  GO ON AIR  "
    button(math.floor((W - #label) / 2) + 1, 12, label, colours.black, S.on and BAD or OK, function() actions.toggle() end)
end

local function drawListen()
    local text, colour = modemLine(S.rxs, "RX")
    row(4, "RX modem", text, colour)
    local a, b = voiceSpeakers()
    local n = #S.speakers
    row(5, "Speakers", n == 0 and "none - cable Electric Speakers to a pin" or
        (b < n and ("%d voice + 1 for sounds"):format(b - a + 1) or ("%d, voice and sounds shared"):format(n)),
        n == 0 and BAD or FG)
    row(6, "Tuned", ("channel %d%s  volume %.1f"):format(cfg.channel, mixed() and " (modems differ!)" or "", cfg.gain),
        mixed() and WARN or FG)
    local mt = S.meter
    local talking = S.on and os.clock() - mt.innT < VOICE_HOLD
    meterRow(7, "Voice", talking, mt.inn, talking and ("from " .. senderName(mt.innFrom)) or "quiet")
    if cfg.sounds then
        musicRow(8, S.on and S.inSounds or {}, mt.lastIn, S.on and mt.lastInT or -math.huge)
    else
        row(8, "Music", "not played (Options)", DIM)
    end
    row(9, "Station", cfg.station == false and "any (Station menu to pick one)" or stationName(cfg.station))
    local ids = sortedStations()
    local line = {}
    for _, id in ipairs(ids) do
        local st = S.stations[id]
        line[#line + 1] = ("%s %ds"):format(senderName(id), math.floor(os.clock() - st.t))
    end
    row(10, "Heard", #ids == 0 and "no station yet" or table.concat(line, ", "), #ids == 0 and DIM or FG)
    local label = S.on and "  LISTENING - stop  " or "  LISTEN  "
    button(math.floor((W - #label) / 2) + 1, 12, label, colours.black, S.on and BAD or OK, function() actions.toggle() end)
end

local function wrap(text, width)
    local lines = {}
    text = tostring(text)
    while #text > width do
        local cut = text:sub(1, width):match("^.*() ") or (width + 1)
        if cut <= 1 then cut = width + 1 end
        lines[#lines + 1] = text:sub(1, cut - 1)
        text = text:sub(cut):gsub("^ +", "")
    end
    lines[#lines + 1] = text
    return lines
end

local function drawChat()
    local top, bottom = 4, H - 3
    local lines = {}
    for _, c in ipairs(S.chat) do
        local head = c.kind == "sys" and "" or (c.who .. ": ")
        local body = wrap(head .. c.text, W - 8)
        for i, l in ipairs(body) do
            lines[#lines + 1] = { t = i == 1 and c.t or "", text = l, kind = c.kind, head = i == 1 and #head or 0 }
        end
    end
    local rows = bottom - top + 1
    local maxScroll = math.max(0, #lines - rows)
    S.chatScroll = math.max(0, math.min(S.chatScroll, maxScroll))
    local first = math.max(1, #lines - rows + 1 - S.chatScroll)
    if #lines == 0 then
        put(2, top, "No messages yet. Type below and press Enter or Send.", DIM)
        put(2, top + 1, "Radiotronic and Microcast stations on this channel see them.", DIM)
    end
    for i = 0, rows - 1 do
        local l = lines[first + i]
        if l then
            put(2, top + i, fit(l.t, 6), DIM)
            local colour = l.kind == "out" and ACC or (l.kind == "sys" and DIM or FG)
            if l.head > 0 then
                put(8, top + i, l.text:sub(1, l.head), l.kind == "out" and ACC or WARN)
                put(8 + l.head, top + i, l.text:sub(l.head + 1), colour)
            else
                put(8, top + i, l.text, colour)
            end
        end
    end
    -- Where it goes: TX modems send, RX modems hear.
    local tx, rx = S.txs[1], S.rxs[1]
    local via = ("ch %d  send: %s  hear: %s"):format(cfg.channel,
        tx and ("%d TX"):format(#S.txs) or "no TX modem", rx and ("%d RX"):format(#S.rxs) or "no RX modem")
    put(1, H - 2, fit(" " .. via, W), (tx and rx) and DIM or WARN, BG)
    put(1, H - 1, (" "):rep(W), FG, colours.grey)
    local room = W - 10
    local shown = S.chatText
    if #shown > room - 1 then shown = shown:sub(#shown - room + 2) end
    put(2, H - 1, fit(shown .. "_", room), FG, colours.grey)
    button(W - 7, H - 1, " Send ", colours.black, (#S.chatText > 0 and tx) and OK or colours.lightGrey,
        function() actions.send() end)
end

local function draw()
    buttons = {}
    buf.setVisible(false)
    buf.setBackgroundColour(BG)
    buf.clear()
    put(1, 1, (" "):rep(W), FG, BAR)
    put(2, 1, "MICROCAST " .. VERSION, FG, BAR)
    local tabs = {
        { "broadcast", " Broadcast " }, { "listen", " Listen " },
        { "chat", S.unread > 0 and (" Chat (%d) "):format(S.unread) or " Chat " },
    }
    local x = W + 1
    for i = #tabs, 1, -1 do x = x - #tabs[i][2] - (i < #tabs and 1 or 0) end
    for i, t in ipairs(tabs) do
        local current = (t[1] == "chat" and S.view == "chat") or (S.view == "main" and cfg.mode == t[1])
        local fg = current and colours.black or (t[1] == "chat" and S.unread > 0 and WARN or FG)
        button(x, 1, t[2], fg, current and ACC or BAR, function()
            if t[1] == "chat" then actions.view("chat") else actions.mode(t[1]); actions.view("main") end
        end)
        x = x + #t[2] + 1
    end
    drawMenuBar()

    if S.view == "chat" then
        drawChat()
    else
        if cfg.mode == "broadcast" then drawBroadcast() else drawListen() end
        for i = 1, H - 15 do
            local line = S.log[i]
            if line then put(2, 13 + i, fit(line, W - 2), DIM) end
        end
        if S.status ~= "" then put(2, H, fit(S.status, W - 2), ACC) end
    end
    if S.view == "chat" and S.status ~= "" then put(2, H, fit(S.status, W - 2), ACC) end
    if S.dialog then
        -- Only the dialog takes clicks.
        buttons = {}
        drawDialog()
    elseif S.menu then
        -- Only the menu bar and the open menu take clicks; anywhere else closes it.
        local bar = {}
        for _, b in ipairs(buttons) do if b.y == 2 then bar[#bar + 1] = b end end
        buttons = bar
        drawDropdown()
    end
    buf.setVisible(true)
    S.dirty = false
end

---------------------------------------------------------------- actions

function actions.view(view)
    S.view = view
    if view == "chat" then S.unread, S.chatScroll = 0, 0 end
    S.dirty = true
end

function actions.mode(mode)
    if cfg.mode == mode then return end
    if S.on then
        if cfg.mode == "broadcast" then goOffAir() else S.on = false end
    end
    cfg.mode = mode
    S.pending = nil
    saveSettings()
    S.dirty = true
end

function actions.toggle()
    if cfg.mode == "broadcast" then
        if S.on then goOffAir()
        elseif not S.mics[1] then setStatus("No microphone: cable its data pin to this computer.")
        elseif #S.txs == 0 then setStatus("No TX modem: its Signal in to this computer, TX antenna on its out.")
        else
            goOnAir()
            if S.txs[1].lvl == 0 then setStatus("The TX modem is at level 0 and reaches nobody: Tune > TX level.") end
        end
    else
        S.on = not S.on
        if S.on then
            S.started, S.inSounds = {}, {}
            addLog(("Listening on channel %d."):format(cfg.channel))
            if deafRx() then setStatus("An RX modem is at level 0 and hears nothing: Tune > Wake RX modems.") end
        else
            addLog("Stopped listening.")
        end
    end
    S.dirty = true
end

function actions.pick(id)
    cfg.station = (cfg.station == id) and false or id
    saveSettings()
    S.dirty = true
end

function actions.toggleSounds()
    cfg.sounds = not cfg.sounds
    saveSettings()
    S.dirty = true
end

function actions.volume(delta)
    cfg.gain = math.floor((math.max(0.1, math.min(3, cfg.gain + delta))) * 10 + 0.5) / 10
    saveSettings()
    S.dirty = true
end

function actions.toggleBoot()
    if fs.exists(BOOT_FILE) then
        fs.delete(BOOT_FILE)
        setStatus("Microcast no longer runs at boot.")
        return
    end
    local path = shell and shell.getRunningProgram and shell.getRunningProgram() or "microcast.lua"
    pcall(function()
        if not fs.exists("/startup") then fs.makeDir("/startup") end
        local f = fs.open(BOOT_FILE, "w")
        f.write(("shell.run(%q)\n"):format("/" .. path))
        f.close()
    end)
    setStatus("Microcast now runs when this computer starts.")
end

local LIMITS = { channel = { 0, 6000 }, level = { 0, 32 } }

function actions.step(field, delta)
    local lim = LIMITS[field]
    local v = math.max(lim[1], math.min(lim[2], cfg[field] + delta))
    if v == cfg[field] then return end
    cfg[field] = v
    saveSettings()
    if field == "channel" then retune(v, nil) else retune(nil, v) end
end

function actions.ask(field)
    if field == "label" then
        S.dialog = { field = field, title = "Station name (shown to listeners)", text = cfg.label }
    else
        local lim = LIMITS[field]
        S.dialog = { field = field, numeric = true, min = lim[1], max = lim[2], text = tostring(cfg[field]),
            title = field == "channel" and "Channel (0-6000), on every modem here" or "TX level (0-32): reach is 12 x level" }
    end
    S.dirty = true
end

function actions.commit()
    local d = S.dialog
    S.dialog = nil
    if not d then return end
    if d.field == "label" then
        cfg.label = d.text:sub(1, 24)
        saveSettings()
    else
        local n = tonumber(d.text)
        if n then
            n = math.max(d.min, math.min(d.max, math.floor(n)))
            cfg[d.field] = n
            saveSettings()
            if d.field == "channel" then retune(n, nil) else retune(nil, n) end
        end
    end
    S.dirty = true
end

function actions.send()
    local text = S.chatText
    if text:match("^%s*$") then return end
    if #S.txs == 0 then
        setStatus("No TX modem to send with: cable one's Signal in to this computer.")
        return
    end
    S.chatText = ""
    enqueue(function()
        local n = transmitAll({ radiotronic = "msg", call = callsign(), text = text })
        if n then
            addChat(callsign(), text, "out")
            if n == 0 then setStatus("Sent, but no radio heard it.") else setStatus(("Sent to %d receiver%s."):format(n, n == 1 and "" or "s")) end
        else
            addChat("", "Not sent: the TX modem refused (" .. tostring(S.txs[1] and S.txs[1].err or "?") .. ").", "sys")
        end
    end)
    S.dirty = true
end

---------------------------------------------------------------- input

local function onChar(c)
    if S.dialog then
        local d = S.dialog
        if not d.numeric or c:match("%d") then
            if #d.text < 24 then d.text = d.text .. c end
            S.dirty = true
        end
    elseif S.view == "chat" then
        if #S.chatText < CHAT_TEXT_MAX then S.chatText = S.chatText .. c end
        S.dirty = true
    end
end

local function onKey(k)
    if S.dialog then
        local d = S.dialog
        if k == keys.enter or k == keys.numPadEnter then actions.commit()
        elseif k == keys.backspace then d.text = d.text:sub(1, -2); S.dirty = true
        elseif k == keys.up and d.numeric then d.text = tostring(math.min(d.max, (tonumber(d.text) or d.min) + 1)); S.dirty = true
        elseif k == keys.down and d.numeric then d.text = tostring(math.max(d.min, (tonumber(d.text) or d.min) - 1)); S.dirty = true
        end
        return
    end
    if S.menu then
        S.menu, S.dirty = nil, true
        return
    end
    if S.view == "chat" then
        if k == keys.enter or k == keys.numPadEnter then actions.send()
        elseif k == keys.backspace then S.chatText = S.chatText:sub(1, -2); S.dirty = true
        elseif k == keys.pageUp then S.chatScroll = S.chatScroll + (H - 7); S.dirty = true
        elseif k == keys.pageDown then S.chatScroll = math.max(0, S.chatScroll - (H - 7)); S.dirty = true
        end
    end
end

local function onClick(x, y)
    for i = #buttons, 1, -1 do
        local b = buttons[i]
        if y == b.y and x >= b.x1 and x <= b.x2 then b.action(); S.dirty = true; return end
    end
    if S.menu then S.menu, S.dirty = nil, true end
end

local function ui()
    local timer = os.startTimer(0.5)
    while not S.quit do
        if S.dirty then draw() end
        local ev = table.pack(os.pullEvent())
        local e = ev[1]
        if e == "char" then onChar(ev[2])
        elseif e == "key" then onKey(ev[2])
        elseif e == "paste" then
            if S.dialog then S.dialog.text = (S.dialog.text .. ev[2]):sub(1, 24); S.dirty = true
            elseif S.view == "chat" then S.chatText = (S.chatText .. ev[2]):sub(1, CHAT_TEXT_MAX); S.dirty = true end
        elseif e == "mouse_click" or e == "monitor_touch" then onClick(ev[3], ev[4])
        elseif e == "mouse_scroll" and S.view == "chat" then
            S.chatScroll = math.max(0, S.chatScroll - ev[2]); S.dirty = true
        elseif e == "term_resize" then
            W, H = native.getSize()
            buf.reposition(1, 1, W, H)
            S.dirty = true
        elseif e == "timer" and ev[2] == timer then
            S.dirty = true
            timer = os.startTimer(0.25)
        end
    end
end

---------------------------------------------------------------- main

local function main()
    loadSettings()
    addLog("Microcast " .. VERSION .. ". Finding devices...")
    if cfg.autostart then
        S.autostart = true
    end
    parallel.waitForAny(ui, radio, pump, speakers, worker, function()
        -- Autostart once the devices are found.
        while S.autostart do
            sleep(1.5)
            if S.mics[1] or #S.rxs > 0 then S.autostart = false; if not S.on then actions.toggle() end end
        end
        while not S.quit do os.pullEvent("microcast_never") end
    end)
end

local ok, err = pcall(main)
-- Close the stream on the way out.
if S.on and cfg.mode == "broadcast" then S.ending = endOfStream(S.stream, S.seq) end
if S.ending then pcall(transmitAll, S.ending) end
term.redirect(native)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
if not ok and err ~= "Terminated" then printError(err) end
