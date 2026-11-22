-- Radiotronic: wire up, check and operate C:EE Radio Modems from an Electric Computer.
--
-- A radio station is two modems: a TX modem (computer -> signal in, TX antenna on
-- signal out) and an RX modem (RX antenna on signal in, signal out -> computer).
-- Radiotronic finds every modem on this computer's pins, checks each one's wiring
-- and power live, tunes channel and RF level, keeps a message console, and tests
-- links with ping / pong and a beacon between two computers running it.
-- With a CIO Telephone cabled to it, its Phones tab carries telephone calls
-- over the air (TeleLink, the protocol Telecontrol speaks too), and shows the
-- Radio Telephone Interconnects cabled here (CIO 0.1.188+): their band, switch
-- and the calls they carry between radio phones and wired ones.
--
-- Settings live in /radiotronic/settings.lua.

local VERSION = "1.7"
local SETTINGS_FILE = "radiotronic/settings.lua"
local STARTUP = "startup/radiotronic.lua"
local MAX_LEVEL, MAX_CHANNEL = 32, 6000

-- The C:EE radio model (read from the addon): range = 12 blocks per RF level,
-- times up to 1.5 for TX antenna height above y=96 (full at the build limit);
-- RF power = 0.375 x level^2 watts; every block on the straight path multiplies
-- the reach by its factor.
local RANGE_PER_LEVEL, HEIGHT_FLOOR, HEIGHT_BONUS, WORLD_TOP = 12, 96, 0.5, 319

local DEFAULTS = {
    channel = 1001, level = 16, callsign = "", autoReply = true, beacon = false, sound = true,
    showIds = true,        -- show "[#3]" after station labels
    plainConsole = false,  -- console sends bare strings, for non-Radiotronic listeners
    names = {},            -- labels learned from other stations, by computer id (as a string)
    relay = {},            -- Redstone Pulse Relay: { on = bool, faces = { [side] = face } }
    auto = {},             -- Automatic Operations: { on = bool, rules = { rule, ... } }
    phoneLine = false,     -- Phones: carry CIO telephone calls over the air (TeleLink)
}
local LABEL_MAX = 24
local settings = {}

-- Theme: cyan, black and white. Paper white lives in the colours.lime slot so the
-- colours.white slot can turn cyan: with CIO >= 0.1.96 the C:EE Trackball Mouse
-- pointer takes that colour.
local C = {
    paper = colours.lime, ink = colours.black, pointer = colours.white,
    cyan = colours.cyan, cyanDk = colours.blue, cyanLt = colours.lightBlue,
    panel = colours.grey, muted = colours.lightGrey, dim = colours.brown,
}
local PALETTE = {
    [C.paper] = 0xF2FBFC, [C.ink] = 0x0A0F12, [C.pointer] = 0x22D3EE,
    [C.cyan] = 0x18C6DE, [C.cyanDk] = 0x0B6E7C, [C.cyanLt] = 0xA8EEF6,
    [C.panel] = 0x1A2529, [C.muted] = 0x80939A, [C.dim] = 0x2C3A3F,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local S = {
    tab = "stations", sub = "tx", stations = {}, sel = 1, quit = false,
    status = "", statusKind = "info", hits = {}, navHits = {},
    log = {}, logScroll = 0, input = "", helpScroll = 0,
    pings = {}, links = {}, pingN = 0, beaconN = 0, lastBeacon = nil, heard = 0,
    beaconTimer = nil, ctrl = false, jobs = {}, rescan = false, scanning = false,
    phones = {}, ics = {}, casts = {},
}

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

-- Work that touches C:EE hardware (sends, tuning, speakers) is queued here and run
-- by the worker coroutine, so the UI never waits on the server thread and never
-- drops a click or a radio message.
local function enqueue(fn)
    S.jobs[#S.jobs + 1] = fn
    os.queueEvent("radiotronic_job")
end

-- This station's label: set in Options, else the computer's own label.
local function callsign()
    if settings.callsign ~= "" then return settings.callsign end
    return os.getComputerLabel() or ("Station " .. os.getComputerID())
end

local saveSettings

-- Remembers the label another station sent, so later messages from that computer
-- (even plain text from other programs) show it. Saved across restarts.
local function learn(id, label)
    if type(id) ~= "number" or type(label) ~= "string" then return end
    label = label:gsub("%c", ""):sub(1, LABEL_MAX)
    if label == "" or settings.names[tostring(id)] == label then return end
    settings.names[tostring(id)] = label
    saveSettings()
end

-- "Weather Station [#3]", or "Weather Station" with numbers off; "#3" when unknown.
local function stationName(id)
    if id == nil then return "?" end
    local label = settings.names[tostring(id)]
    if not label then return "#" .. tostring(id) end
    return settings.showIds and (label .. " [#" .. tostring(id) .. "]") or label
end

---------------------------------------------------------------- text

local function fit(s, w)
    s = tostring(s)
    if #s > w then return s:sub(1, w) end
    return s .. (" "):rep(w - #s)
end

local function centreIn(s, w)
    s = tostring(s):sub(1, w)
    local l = math.floor((w - #s) / 2)
    return (" "):rep(l) .. s .. (" "):rep(w - #s - l)
end

local function wrap(text, width)
    local out = {}
    for para in (text .. "\n"):gmatch("(.-)\n") do
        local line = ""
        for word in para:gmatch("%S+") do
            if line == "" then line = word
            elseif #line + 1 + #word <= width then line = line .. " " .. word
            else out[#out + 1] = line; line = word end
            while #line > width do out[#out + 1] = line:sub(1, width); line = line:sub(width + 1) end
        end
        out[#out + 1] = line
    end
    return out
end

local function heightFactor(y)
    if y <= HEIGHT_FLOOR then return 1 end
    return 1 + HEIGHT_BONUS * math.min(1, (y - HEIGHT_FLOOR) / (WORLD_TOP - HEIGHT_FLOOR))
end

local function rangeFor(level, y) return RANGE_PER_LEVEL * level * heightFactor(y or 64) end
local function wattsFor(level) return 0.375 * level * level end

-- Fraction of the reach left after the distance: 0..1, from an arrival's margin.
local function quality(dist, margin)
    if not margin or margin < 0 then return 0 end
    local reach = margin + (dist or 0)
    if reach <= 0 then return 0 end
    return math.max(0, math.min(1, margin / reach))
end

local function bars(q)
    local n = math.floor(q * 5 + 0.999)
    return ("\138"):rep(n) .. ("."):rep(5 - n)
end

---------------------------------------------------------------- settings

local function loadSettings()
    local data
    if fs.exists(SETTINGS_FILE) then
        local f = fs.open(SETTINGS_FILE, "r")
        if f then data = textutils.unserialize(f.readAll() or ""); f.close() end
    end
    for k, v in pairs(DEFAULTS) do
        settings[k] = (type(data) == "table" and type(data[k]) == type(v)) and data[k] or v
    end
    settings.channel = math.max(0, math.min(MAX_CHANNEL, math.floor(settings.channel)))
    settings.level = math.max(0, math.min(MAX_LEVEL, math.floor(settings.level)))
    settings.callsign = settings.callsign:gsub("%c", ""):sub(1, LABEL_MAX)
    for id, name in pairs(settings.names) do
        if type(id) ~= "string" or type(name) ~= "string" then settings.names[id] = nil end
    end
    -- Relay faces: { mode = "idle"|"send"|"recv", link = 1-99, from = 0 (any) or id, lost = "drop"|"hold" }
    local r = settings.relay
    if type(r.on) ~= "boolean" then r.on = true end
    if type(r.faces) ~= "table" then r.faces = {} end
    for _, side in ipairs({ "top", "bottom", "left", "right", "front", "back" }) do
        local f = type(r.faces[side]) == "table" and r.faces[side] or {}
        r.faces[side] = {
            mode = (f.mode == "send" or f.mode == "recv") and f.mode or "idle",
            link = type(f.link) == "number" and math.max(1, math.min(99, math.floor(f.link))) or 1,
            from = type(f.from) == "number" and math.max(0, math.floor(f.from)) or 0,
            lost = f.lost == "hold" and "hold" or "drop",
        }
    end
    -- Automatic Operations rules are checked against newRule()'s defaults further down.
    if type(settings.auto.on) ~= "boolean" then settings.auto.on = false end
    if type(settings.auto.rules) ~= "table" then settings.auto.rules = {} end
end

function saveSettings()
    local ok = pcall(function()
        local f = assert(fs.open(SETTINGS_FILE, "w"))
        f.write(textutils.serialize(settings))
        f.close()
    end)
    if not ok then setStatus("Could not save settings (disk full?)", "error") end
end

---------------------------------------------------------------- sound

local SPK = { list = nil, ceeSounds = false }

local function findSpeakers()
    local list = {}
    if type(cee) == "table" and type(cee.getSpeaker) == "function" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 9 do
            local ok, sp = pcall(cee.getSpeaker, pin)
            if ok and type(sp) == "table" then list[#list + 1] = sp end
        end
    end
    for _, sp in ipairs({ peripheral.find("speaker") }) do list[#list + 1] = sp end
    SPK.list, SPK.ceeSounds = list, type(cee) == "table"
    return #list
end

local SOUNDS = {
    send = { cee = "computercraft_cee_addon:keyboard_space", notes = { { "hat", 18 } } },
    receive = { notes = { { "bit", 16 }, { "bit", 21 } }, volume = 0.6 },
    pong = { notes = { { "pling", 20 } } },
    tick = { notes = { { "bit", 10 } }, volume = 0.4 },
    done = { cee = "computercraft_cee_addon:relay", notes = { { "pling", 15 }, { "pling", 22 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
}

local function sound(name, pitchShift)
    if not settings.sound or not SPK.list or #SPK.list == 0 or #S.jobs > 6 then return end
    local s = SOUNDS[name]
    enqueue(function()
        for _, sp in ipairs(SPK.list) do
            if SPK.ceeSounds and s.cee then pcall(sp.playSound, s.cee, s.volume or 1, 1)
            else for _, n in ipairs(s.notes) do pcall(sp.playNote, n[1], s.volume or 1, math.min(24, n[2] + (pitchShift or 0))) end end
        end
    end)
end

---------------------------------------------------------------- modems

-- Every read works on an unpowered modem; setChannel, setLevel, transmit and
-- publish throw "radio modem is unpowered". Everything goes through pcall.
-- Every C:EE call (cee.* and the modem's) runs on the server thread: it costs a
-- tick, and the calling coroutine drops every other event while it waits. So the
-- polling lives in its own coroutine (poller, below), never in the UI's.
local function call(h, name, ...)
    local f = h[name]
    if type(f) ~= "function" then return nil end
    local ok, v = pcall(f, ...)
    if ok then return v end
    return nil, v
end

-- Also notes the printers and monitors on C:EE pins, so Automatic Operations
-- can use them without scanning (each pin call costs a tick).
local function discover()
    local list, printers, monitors = {}, {}, {}
    if type(cee) == "table" and type(cee.getPeripherals) == "function" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 9 do
            local ok, ps = pcall(cee.getPeripherals, pin)
            if ok and type(ps) == "table" then
                local radios = {}
                for _, h in ipairs(ps) do
                    if type(h) == "table" and h.getRole and h.transmit then radios[#radios + 1] = h end
                    if type(h) == "table" and h.newPage and h.endPage then printers[#printers + 1] = h end
                end
                for i, h in ipairs(radios) do
                    list[#list + 1] = { h = h, where = "pin " .. pin .. (#radios > 1 and ("." .. i) or ""), pin = pin }
                end
            end
        end
    end
    if type(cee) == "table" and type(cee.getMonitor) == "function" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 9 do
            local ok, m = pcall(cee.getMonitor, pin)
            if ok and type(m) == "table" then monitors[#monitors + 1] = m end
        end
    end
    S.cePrinters, S.ceMonitors = printers, monitors
    if #list == 0 and peripheral then
        for _, n in ipairs(peripheral.getNames()) do
            if peripheral.getType(n) == "cee_radio" then list[#list + 1] = { h = peripheral.wrap(n), where = n } end
        end
    end
    -- Keep each station's last snapshot and send result across rediscovery.
    local old = {}
    for _, st in ipairs(S.stations) do old[st.where] = st end
    for _, st in ipairs(list) do
        local o = old[st.where]
        if o then st.s, st.sent = o.s, o.sent end
    end
    local selWhere = S.stations[S.sel] and S.stations[S.sel].where
    S.stations = list
    S.sel = 1
    for i, st in ipairs(list) do if st.where == selWhere then S.sel = i end end
end

local function probe(st)
    local h, s = st.h, {}
    s.role = call(h, "getRole") or "?"
    s.on = call(h, "isOn")
    s.ch = call(h, "getChannel")
    s.lvl = call(h, "getLevel")
    s.silent = call(h, "isSilent")
    s.hasTx = call(h, "hasTransmitAntenna")
    s.hasRx = call(h, "hasReceiveAntenna")
    s.canTx = call(h, "canTransmit")
    s.range = call(h, "getRange") or 0
    s.rf = call(h, "getWatts") or 0
    s.feed = call(h, "getFeedWatts") or 0
    s.out = call(h, "getOutputWatts") or 0
    s.margin = call(h, "getLastMargin")
    s.err = call(h, "getLastError")
    s.powered = s.feed > 0 or s.canTx == true
    st.s = s
end

local function probeAll()
    for _, st in ipairs(S.stations) do probe(st) end
end

local function txStation()
    for _, st in ipairs(S.stations) do if st.s and st.s.canTx then return st end end
    for _, st in ipairs(S.stations) do if st.s and st.s.role == "tx" then return st end end
end

local function stationOfRole(role)
    for _, st in ipairs(S.stations) do if st.s and st.s.role == role then return st end end
end

local ERR = {
    unpowered = "The modem has no power: feed its power in +/- with 110V or more, the right way round.",
    switched_off = "The modem's power button is off. Press it.",
    tx_antenna_unpowered = "The TX antenna has no power: wire the modem's power out +/- to its feed +/-.",
    rx_modem = "No TX antenna on this modem's signal out, so it can only receive.",
    silent = "RF level is 0: turn it up (Tune).",
    not_sender = "The computer is cabled to signal OUT. A sender needs the computer on signal IN.",
    publish_off = "Over-the-air publish is turned off in the server config.",
    rate_limited = "Too many sends this tick - slow down.",
    no_receiver = "Sent, but nobody heard it: out of range, blocked, other channel, or the receiver is at level 0.",
    unavailable = "The modem is not available right now.",
}

local function explain(err)
    if not err then return nil end
    return ERR[err] or tostring(err)
end

-- The wiring checklist for a station: { ok = true/false/nil (unknown), text, fix }.
local function checklist(st)
    local s = st.s or {}
    local items = { { ok = true, text = "Cabled to the computer (" .. st.where .. ")" } }
    local function add(ok, text, fix) items[#items + 1] = { ok = ok, text = text, fix = fix } end
    add(s.powered, "Power in: 110V+ on power in +/-", ERR.unpowered)
    add(s.on == true, "Power button on", ERR.switched_off)
    if s.role == "tx" then
        add(s.hasTx == true, "TX antenna on signal out", "Cable the TX antenna's signal pin to the modem's signal OUT.")
        add(s.canTx == true, "TX antenna powered, ready", ERR.tx_antenna_unpowered)
        add((s.lvl or 0) > 0, "RF level above 0", ERR.silent)
        -- Only a send can prove these two; until then they stay unknown.
        local sent = st.sent
        local onIn, heard
        if sent ~= nil then onIn, heard = s.err ~= "not_sender", sent > 0 end
        add(onIn, "Computer on signal IN", ERR.not_sender)
        add(heard, "Last send was heard", ERR.no_receiver)
    else
        add(s.hasRx == true, "RX antenna on signal in", "Cable the RX antenna's signal pin to the modem's signal IN. For a sender, put a TX antenna on signal OUT.")
        add((s.lvl or 0) > 0, "Level above 0 (needed to decode)", "A receiver at level 0 hears nothing: set its level to 1 or more (Tune).")
        add(S.heard > 0 or nil, "Computer on signal OUT",
            "A receiver delivers to the computer cabled to its signal OUT. If nothing arrives, check that side.")
    end
    return items
end

local function stationOk(st)
    for _, it in ipairs(checklist(st)) do if it.ok == false then return false end end
    return true
end

---------------------------------------------------------------- radio traffic

local function addLog(e)
    e.t = textutils.formatTime(os.time(), true)
    table.insert(S.log, e)
    while #S.log > 200 do table.remove(S.log, 1) end
    S.logScroll = 0
end

local function describeMsg(msg)
    if type(msg) == "table" then
        if msg.radiotronic == "msg" then return tostring(msg.text) end
        if msg.radiotronic == "ping" then return ("ping #%s"):format(tostring(msg.n)) end
        if msg.radiotronic == "pong" then return ("pong #%s"):format(tostring(msg.n)) end
        if msg.radiotronic == "beacon" then return ("beacon #%s"):format(tostring(msg.n)) end
        local ok, s = pcall(textutils.serialize, msg, { compact = true })
        return ok and s or tostring(msg)
    end
    return tostring(msg)
end

-- Queues a send on the best TX modem. done(n, st) runs once it has gone out, with
-- n = how many arrivals were accepted (nil when the send failed outright).
local function send(msg, quiet, done)
    local st = txStation()
    if not st then
        if not quiet then setStatus("No TX modem: wire a TX antenna to a modem's signal out (see Wiring).", "error"); sound("error") end
        if done then done(nil, nil) end
        return
    end
    enqueue(function()
        if type(msg) == "function" then msg = msg() end
        local n, err = call(st.h, "transmit", msg)
        st.s = st.s or {}
        st.s.err = call(st.h, "getLastError") or (n == nil and err) or nil
        st.s.margin = call(st.h, "getLastMargin")
        st.sent = n or 0
        if not quiet then
            if n and n > 0 then setStatus(("Sent on CH %s: heard by %d."):format(tostring(st.s.ch), n)); sound("send")
            else setStatus(explain(st.s.err) or "Nobody heard it.", "error"); sound("error") end
        end
        if done then done(n, st) end
    end)
end

local function ping()
    S.pingN = S.pingN + 1
    local n0 = S.pingN
    setStatus("Pinging...")
    send(function()
        S.pings[n0] = os.epoch("utc")
        addLog({ dir = "out", text = "ping #" .. n0, ch = txStation() and txStation().s.ch })
        return { radiotronic = "ping", n = n0, call = callsign(), id = os.getComputerID() }
    end, true, function(n, st)
        if n == nil then
            setStatus(st and (explain(st.s.err) or "Ping failed.") or "No TX modem to ping with.", "error"); sound("error")
        elseif n == 0 then
            setStatus("Ping #" .. n0 .. ": " .. (explain(st.s.err) or "nobody heard it."), "error")
        elseif S.lastPong ~= n0 then
            setStatus(("Ping #%d heard by %d - waiting for pongs..."):format(n0, n)); sound("send")
        end
    end)
end

-- BEGIN TELELINK 2
-- TeleLink: telephone calls over C:EE radio. Two computers, each with a CIO
-- Telephone on a Peripheral Cable and a Radio Modem station, running Telecontrol
-- or Radiotronic, carry calls between their phones as CIO "external calls":
--   dial      a phone here dials a number no wired phone has  -> {k="dial"}
--   ring      the station owning that number rings its phone  -> {k="ring"}
--   answer    it is picked up                                 -> {k="answer"}
--   audio     voice both ways, DFPWM (6 kB/s), base64         -> {k="audio"}
--   hang      either end hangs up                             -> {k="hang"}
--   dir       every station lists its numbers now and then    -> {k="dir"}
-- TeleLink 2 (still telelink = 1 on the air, so TeleLink 1 stations take part):
--   routes    a directory entry "AAA-*" (an area) or "*" (anything) names the
--             station that carries those numbers: an exchange. A dial goes to the
--             number's own station, else its area's, else "*", else to everyone.
--   v, ep     v = 2, and ep = a CIO Radio Telephone's place, ride on dial, ring
--             and answer; every station passes them on untouched, and two radio
--             phones that learn each other's ep talk directly, not as audio here.
--   exchange  a station with an area code (TL.ex), a local side (its own channel)
--             and a trunk side (a second modem pair on the trunk channel, dishes
--             and the addon's repeaters between villages). It relays a call leg
--             to leg under the same cid: a local dial for another area goes out
--             on the trunk (to that area's exchange), a trunk dial for its own
--             area comes in on the local side, and a local dial addressed to it
--             for its own area is relayed within the village. It announces "*"
--             locally and "AAA-*" on the trunk.
--   lines     an exchange's village side can be several modem pairs on a band:
--             pair 1 on the paging channel (TL.ex.base), pair n on base + n - 1.
--             Each call through it gets a free pair (a line) for its village
--             leg, named in ch on the dial / ring / answer it sends that leg. A
--             radio phone moves there; until the leg answers on the line, the
--             exchange sends to it on the paging channel and the line both, and a
--             leg that answers on the paging channel (a station that can't
--             retune) keeps the paging channel and frees the line.
-- Every message is a table with telelink = 1, from the host's TX modem. Phone
-- calls that wait on the server (ring, connect, hang up, routing) go through
-- host.job; readMic / playAudio don't, so they run straight away.
--
-- The host fills TL.phones ({ name, h, number, label } each) and calls
-- TL.init(host), TL.tick() about five times a second, TL.onRadio(msg, from,
-- side, pair) for every message with msg.telelink (side "local", or "trunk" when it
-- came in on the trunk modem; pair = which village modem pair heard it, 1 if
-- unsure), and TL.onPhoneEvent(ev) for every telephone_* event.
-- host = { transmit(msg, side, pair), job(fn), callsign(), myId(), log(text),
-- status(text, kind), heard(phoneName, samples) or nil }. Exchange mode: set
-- TL.ex.area (digits) and TL.ex.on, have transmit(msg, "trunk") send on the trunk
-- modem, and for lines set TL.ex.base (the paging channel) and TL.ex.pairs.
-- This block is kept identical in telecontrol.lua and radiotronic.lua.
local TL = {
    on = false, phones = {}, calls = {}, dir = {}, stations = {},
    n = 0, lastDir = -math.huge, lastLease = -math.huge, host = nil,
    ex = { on = false, area = "", routes = {}, bridges = {}, relayed = 0, base = 0, pairs = 1 },
}
-- Everything else is scoped, so the block costs its host one local: TL.
do
local TL_CHUNK = 9600          -- samples per audio message: 0.2 s
local TL_SILENCE = 3           -- peak below this (of 127) is not sent
local TL_DIR_EVERY, TL_DIR_TTL = 15, 60
local TL_LEASE_EVERY = 2       -- external routing lasts 5 s; renew well inside it
local TL_KEEPALIVE, TL_LOST = 2, 10
local TL_RING_WAIT = 8         -- no "ring" by then: nobody has the number
local TL_ENDINGS = { hang = true, nf = true, busy = true }
local TL_B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
local TL_B64INV = {}
for i = 1, 64 do TL_B64INV[TL_B64:byte(i)] = i - 1 end

local tlDfpwm
local function tlCodec()
    if tlDfpwm == nil then
        local ok, m = pcall(require, "cc.audio.dfpwm")
        tlDfpwm = ok and m or false
    end
    return tlDfpwm or nil
end

function TL.b64(s)
    local out, n = {}, #s
    for i = 1, n, 3 do
        local a, b, c = s:byte(i, i + 2)
        local v = a * 65536 + (b or 0) * 256 + (c or 0)
        local q1, q2 = math.floor(v / 262144) % 64, math.floor(v / 4096) % 64
        local q3, q4 = math.floor(v / 64) % 64, v % 64
        out[#out + 1] = TL_B64:sub(q1 + 1, q1 + 1) .. TL_B64:sub(q2 + 1, q2 + 1)
            .. (b and TL_B64:sub(q3 + 1, q3 + 1) or "=") .. (c and TL_B64:sub(q4 + 1, q4 + 1) or "=")
    end
    return table.concat(out)
end

function TL.unb64(s)
    local out = {}
    for i = 1, #s - 3, 4 do
        local a, b = TL_B64INV[s:byte(i)], TL_B64INV[s:byte(i + 1)]
        local c, d = TL_B64INV[s:byte(i + 2)], TL_B64INV[s:byte(i + 3)]
        if not (a and b) then break end
        local v = a * 262144 + b * 4096 + (c or 0) * 64 + (d or 0)
        out[#out + 1] = string.char(math.floor(v / 65536) % 256)
        if c then out[#out + 1] = string.char(math.floor(v / 256) % 256) end
        if d then out[#out + 1] = string.char(v % 256) end
    end
    return table.concat(out)
end

function TL.init(host) TL.host = host end

local function tlSend(msg, side, pair)
    msg.telelink = 1
    msg.v = 2
    TL.host.transmit(msg, side or "local", pair or 1)
end

-- "230-1001" -> "230"
local function tlArea(number)
    return type(number) == "string" and number:match("^(%d+)%-") or nil
end

-- The station that carries a number: its own, else its area's exchange, else "*".
local function tlRoute(number)
    local d = TL.dir[number] or TL.dir[(tlArea(number) or "?") .. "-*"] or TL.dir["*"]
    return d and d.station
end

local function tlPhone(name)
    for _, p in ipairs(TL.phones) do if p.name == name then return p end end
end

local function tlPhoneByNumber(number)
    for _, p in ipairs(TL.phones) do if p.number == number and number ~= "" then return p end end
end

local function tlCallOf(name)
    for cid, c in pairs(TL.calls) do if c.phone == name then return c, cid end end
end

local function tlEnd(cid, why)
    local c = TL.calls[cid]
    if not c then return end
    TL.calls[cid] = nil
    if why then TL.host.log(why) end
end

-- Hang up the local phone of a call the far end gave up on (or never took).
local function tlDrop(cid, why)
    local c = TL.calls[cid]
    if not c then return end
    tlEnd(cid, why)
    local p = tlPhone(c.phone)
    if p then TL.host.job(function() pcall(p.h.hangUp) end) end
end

function TL.setOn(on)
    TL.on = on
    if on then
        TL.lastDir, TL.lastLease = -math.huge, -math.huge
        return
    end
    for cid, c in pairs(TL.calls) do
        tlSend({ k = "hang", cid = cid, to = c.remote })
        tlDrop(cid)
    end
    for cid, b in pairs(TL.ex.bridges) do
        TL.legSend(b.a, { k = "hang", cid = cid, to = b.a.station })
        if b.b.station then TL.legSend(b.b, { k = "hang", cid = cid, to = b.b.station }) end
    end
    TL.ex.bridges = {}
    local phones = TL.phones
    TL.host.job(function()
        for _, p in ipairs(phones) do pcall(p.h.setExternalRouting, false) end
    end)
end

-- A shallow copy of a message to pass on, addressed to the next station.
local function tlRelay(msg, to)
    local out = {}
    for key, value in pairs(msg) do out[key] = value end
    out.to = to
    return out
end

local function tlDirectory()
    local list = {}
    for _, p in ipairs(TL.phones) do
        if p.number and p.number:match("%-.") then list[#list + 1] = { n = p.number, l = p.label or "" } end
    end
    if TL.ex.on then
        -- Everything the village can't reach goes through here; the other exchanges
        -- learn which area this one serves.
        list[#list + 1] = { n = "*", l = "Exchange " .. TL.ex.area }
        tlSend({ k = "dir", call = TL.host.callsign(), ph = { { n = TL.ex.area .. "-*", l = TL.host.callsign() } } }, "trunk")
    end
    tlSend({ k = "dir", call = TL.host.callsign(), ph = list })
end

-- A village pair no call through the exchange holds, from 2 up (1 is paging), or nil.
local function tlFreeLine(also)
    for p = 2, TL.ex.pairs or 1 do
        local used = p == also
        for _, b in pairs(TL.ex.bridges) do
            if b.a.line == p or b.b.line == p then used = true end
        end
        if not used then return p end
    end
end

-- Sends msg to one leg of a relayed call: on its line once told (ch), on the paging
-- channel and the line both until it answers on one of them.
function TL.legSend(leg, msg)
    local k = msg.k
    if leg.side == "local" and leg.line and not leg.told and (k == "dial" or k == "ring" or k == "answer") then
        msg.ch = TL.ex.base + leg.line - 1
        leg.told = true
    end
    if leg.side == "local" and leg.told and not leg.confirmed then
        local copy = tlRelay(msg, msg.to)
        tlSend(msg, "local", 1)
        tlSend(copy, "local", leg.line)
        return
    end
    tlSend(msg, leg.side, leg.side == "local" and (leg.pair or 1) or nil)
end

local function tlBridgeLog(b, text)
    TL.host.log(("Exchange: %s -> %s %s"):format(b.cn or "?", b.num or "?", text))
end

-- Exchange mode: a message on one leg of a relayed call goes out on the other.
-- True when the exchange took the message (TeleLink 1 handling is skipped).
local function tlExchange(msg, from, side, pair)
    local ex = TL.ex
    local k, cid, now = msg.k, msg.cid, os.clock()
    if k == "dir" then
        if side ~= "trunk" then return false end
        if type(msg.ph) == "table" then
            for _, e in ipairs(msg.ph) do
                local area = type(e) == "table" and type(e.n) == "string" and e.n:match("^(%d+)%-%*$")
                if area and area ~= ex.area then ex.routes[area] = { station = from, call = msg.call, t = now } end
            end
        end
        return true
    end
    if type(cid) ~= "string" then return false end
    local b = ex.bridges[cid]
    if b then
        local leg, other
        if b.a.side == side and b.a.station == from then leg, other = b.a, b.b
        elseif b.b.side == side and (b.b.station == nil or b.b.station == from) then leg, other = b.b, b.a
        else return true end -- a second answer to a broadcast dial: the first one won
        leg.station = leg.station or from
        if leg.side == "local" then
            if leg.told and not leg.confirmed then
                if pair == leg.line then leg.confirmed = true
                elseif pair == 1 then leg.line, leg.told = nil, false end -- can't retune: stays on paging
            end
            leg.pair = pair
        end
        b.t = now
        if k == "ring" then b.state = "ringing"; tlBridgeLog(b, "ringing")
        elseif k == "answer" then b.state = "live"; tlBridgeLog(b, "connected") end
        -- Before the far leg has answered, its station isn't known yet: send to everyone.
        TL.legSend(other, tlRelay(msg, other.station))
        if TL_ENDINGS[k] then
            ex.bridges[cid] = nil
            tlBridgeLog(b, k == "hang" and "ended" or ("refused (" .. k .. ")"))
        end
        return true
    end
    if k ~= "dial" or type(msg.num) ~= "string" or tlPhoneByNumber(msg.num) then return false end
    local area = tlArea(msg.num)
    if not area then return false end
    local me = TL.host.myId()
    local to
    if side == "trunk" then
        if area ~= ex.area then return false end
        to = { side = "local", station = TL.dir[msg.num] and TL.dir[msg.num].station }
    elseif area == ex.area then
        -- Within the village: only when the caller asked this exchange to carry it.
        if msg.to ~= me then return false end
        to = { side = "local", station = TL.dir[msg.num] and TL.dir[msg.num].station }
        if to.station == from then return false end
    else
        local route = ex.routes[area]
        to = { side = "trunk", station = route and route.station }
    end
    local from_leg = { side = side, station = from, pair = side == "local" and pair or nil }
    if side == "local" then from_leg.line = tlFreeLine() end
    if to.side == "local" then
        to.pair = 1
        to.line = tlFreeLine(from_leg.line)
    end
    local b = { a = from_leg, b = to, num = msg.num, cn = msg.cn, state = "dialing", started = now, t = now }
    ex.bridges[cid] = b
    ex.relayed = ex.relayed + 1
    local out = tlRelay(msg, to.station)
    out.ch = nil -- a line is this exchange's to name
    TL.legSend(to, out)
    tlBridgeLog(b, "via " .. (to.side == "trunk" and ("trunk" .. (to.station and "" or ", every exchange")) or "the village"))
    return true
end

-- Calls the exchange carries that stopped: nobody rang, or a leg went quiet.
local function tlExchangeTick(now)
    for cid, b in pairs(TL.ex.bridges) do
        if b.state == "dialing" and now - b.started > TL_RING_WAIT then
            TL.ex.bridges[cid] = nil
            TL.legSend(b.a, { k = "nf", cid = cid, to = b.a.station })
            tlBridgeLog(b, "not found")
        elseif b.state ~= "dialing" and now - b.t > TL_LOST then
            TL.ex.bridges[cid] = nil
            TL.legSend(b.a, { k = "hang", cid = cid, to = b.a.station })
            if b.b.station then TL.legSend(b.b, { k = "hang", cid = cid, to = b.b.station }) end
            tlBridgeLog(b, "lost")
        end
    end
    for area, r in pairs(TL.ex.routes) do
        if now - r.t > TL_DIR_TTL then TL.ex.routes[area] = nil end
    end
end

-- Encode and send what a live call's mouthpiece picked up, a chunk at a time.
local function tlPumpMic(cid, c, flush)
    local codec = tlCodec()
    while #c.mic >= TL_CHUNK or (flush and #c.mic > 0) do
        local chunk = {}
        local n = math.min(TL_CHUNK, #c.mic)
        local peak = 0
        for i = 1, n do
            local v = c.mic[i]
            chunk[i] = v
            if v > peak then peak = v elseif -v > peak then peak = -v end
        end
        local rest = {}
        for i = n + 1, #c.mic do rest[#rest + 1] = c.mic[i] end
        c.mic = rest
        if codec and peak >= TL_SILENCE then
            c.enc = c.enc or codec.make_encoder()
            c.seq = (c.seq or 0) + 1
            c.sent = os.clock()
            tlSend({ k = "audio", cid = cid, to = c.remote, seq = c.seq, a = TL.b64(c.enc(chunk)) })
        end
    end
end

function TL.tick()
    if not TL.host then return end
    local now = os.clock()
    if TL.on and now - TL.lastLease >= TL_LEASE_EVERY then
        TL.lastLease = now
        local phones = TL.phones
        TL.host.job(function()
            for _, p in ipairs(phones) do pcall(p.h.setExternalRouting, true) end
        end)
    end
    if TL.on and now - TL.lastDir >= TL_DIR_EVERY then
        TL.lastDir = now
        tlDirectory()
    end
    for n, d in pairs(TL.dir) do if now - d.t > TL_DIR_TTL then TL.dir[n] = nil end end
    if TL.on and TL.ex.on then tlExchangeTick(now) end
    for cid, c in pairs(TL.calls) do
        if c.state == "live" then tlPumpMic(cid, c, now - (c.sent or 0) > 0.5) end
        if c.state == "dialing" and now - c.t > TL_RING_WAIT then
            tlDrop(cid, "Nobody on the air has " .. c.num .. ".")
        elseif c.state ~= "dialing" and now - (c.heard or c.t) > TL_LOST then
            tlSend({ k = "hang", cid = cid, to = c.remote })
            tlDrop(cid, "Lost the radio link to " .. c.num .. ".")
        elseif c.remote and now - (c.sent or c.t) >= TL_KEEPALIVE then
            c.sent = now
            tlSend({ k = "alive", cid = cid, to = c.remote })
        end
    end
end

function TL.onPhoneEvent(ev)
    local e, name = ev[1], ev[2]
    local p = tlPhone(name)
    if not p then return end
    local c, cid = tlCallOf(name)
    if e == "telephone_dial" and TL.on and not c then
        local number = ev[3]
        TL.n = TL.n + 1
        cid = TL.host.myId() .. "-" .. TL.n .. "-" .. math.random(1000, 9999)
        local route = tlRoute(number)
        TL.calls[cid] = { phone = name, role = "caller", state = "dialing", num = number, t = os.clock(), mic = {},
            remote = route }
        tlSend({ k = "dial", cid = cid, to = route, num = number,
            cn = p.number or "", cl = p.label or "", call = TL.host.callsign() })
        TL.host.log("Calling " .. number .. " over the radio...")
    elseif e == "telephone_answer" and c and c.role == "callee" and c.state == "ringing" then
        c.state, c.t, c.heard = "live", os.clock(), os.clock()
        tlSend({ k = "answer", cid = cid, to = c.remote })
        TL.host.log("Radio call with " .. c.num .. " answered.")
    elseif e == "telephone_hangup" and c then
        tlSend({ k = "hang", cid = cid, to = c.remote })
        tlEnd(cid, "Radio call with " .. c.num .. " ended.")
    elseif e == "telephone_mic" and c and c.state == "live" then
        local ok, samples = pcall(p.h.readMic)
        if ok and type(samples) == "table" then
            local mic = c.mic
            for i = 1, #samples do mic[#mic + 1] = samples[i] end
            -- Never let a stalled radio pile up more than two seconds.
            if #mic > TL_CHUNK * 10 then c.mic = {} end
        end
    end
end

function TL.onRadio(msg, from, side, pair)
    if type(msg) ~= "table" or msg.telelink ~= 1 or type(msg.k) ~= "string" then return end
    local me = TL.host.myId()
    if msg.to ~= nil and msg.to ~= me then return end
    if TL.on and TL.ex.on and tlExchange(msg, from, side or "local", pair or 1) then return end
    local k, cid = msg.k, msg.cid
    if k == "dir" then
        TL.stations[from] = { call = msg.call, t = os.clock() }
        if type(msg.ph) == "table" then
            for _, e in ipairs(msg.ph) do
                if type(e) == "table" and type(e.n) == "string" then
                    TL.dir[e.n] = { station = from, label = tostring(e.l or ""), call = msg.call, t = os.clock() }
                end
            end
        end
        return
    end
    if not TL.on or type(cid) ~= "string" then return end
    local c = TL.calls[cid]
    if k == "dial" then
        if c then return end -- the same dial again (relayed)
        local p = tlPhoneByNumber(msg.num)
        if not p then
            if msg.to == me then tlSend({ k = "nf", cid = cid, to = from }) end
            return
        end
        if tlCallOf(p.name) then tlSend({ k = "busy", cid = cid, to = from }); return end
        local caller = tostring(msg.cn or "?")
        local label = (msg.cl and msg.cl ~= "") and tostring(msg.cl) or tostring(msg.call or "Radio")
        TL.calls[cid] = { phone = p.name, role = "callee", state = "ringing", num = caller, label = label,
            remote = from, t = os.clock(), heard = os.clock(), mic = {} }
        TL.host.job(function()
            local ok, rung, why = pcall(p.h.ringExternal, caller, label)
            if ok and rung then
                tlSend({ k = "ring", cid = cid, to = from, l = p.label or "" })
                TL.host.log(("Radio call from %s (%s) ringing %s."):format(caller, label, p.label ~= "" and p.label or p.number))
            else
                TL.calls[cid] = nil
                tlSend({ k = "busy", cid = cid, to = from, why = ok and why or "error" })
            end
        end)
        return
    end
    if not c then
        -- A call we no longer know: tell the other end, unless it is already hanging up.
        if k ~= "hang" and k ~= "nf" and k ~= "busy" then tlSend({ k = "hang", cid = cid, to = from }) end
        return
    end
    c.heard = os.clock()
    local p = tlPhone(c.phone)
    if k == "ring" and c.role == "caller" then
        c.state, c.remote = "ringing", from
        local label = (msg.l and msg.l ~= "") and tostring(msg.l) or nil
        if p and label then TL.host.job(function() pcall(p.h.setExternalLabel, label) end) end
        TL.host.status(c.num .. " is ringing...")
    elseif (k == "busy" or k == "nf") and c.role == "caller" then
        tlDrop(cid, k == "busy" and (c.num .. " is busy.") or ("No phone " .. c.num .. " at that station."))
    elseif k == "answer" and c.role == "caller" then
        c.state, c.t = "live", os.clock()
        if p then TL.host.job(function() pcall(p.h.connectExternal) end) end
        TL.host.log("Radio call with " .. c.num .. " connected.")
    elseif k == "audio" and c.state == "live" and type(msg.a) == "string" then
        local codec = tlCodec()
        if codec and p then
            c.dec = c.dec or codec.make_decoder()
            local samples = c.dec(TL.unb64(msg.a))
            pcall(p.h.playAudio, samples)
            if TL.host.heard then TL.host.heard(c.phone, samples) end
        end
    elseif k == "hang" then
        tlDrop(cid, "The far end hung up on " .. c.num .. ".")
    end
end

-- Calls for the UI: { cid, num, label, state, role, phone } sorted by start.
function TL.list()
    local out = {}
    for cid, c in pairs(TL.calls) do
        out[#out + 1] = { cid = cid, num = c.num, label = c.label, state = c.state, role = c.role, phone = c.phone, t = c.t }
    end
    table.sort(out, function(a, b) return a.t < b.t end)
    return out
end
end
-- END TELELINK

---------------------------------------------------------------- telephones (Phones tab)

-- CIO Telephones mounted on this computer's sides by their Peripheral Cable (C:EE
-- addon). TeleLink carries their calls over the air; see the engine above.
local function discoverPhones()
    local list, old = {}, {}
    for _, ph in ipairs(S.phones) do old[ph.name] = ph end
    for _, n in ipairs(peripheral.getNames()) do
        if peripheral.getType(n) == "cio_telephone" then
            local ph = old[n] or { name = n, number = "", label = "", state = "idle" }
            ph.h = peripheral.wrap(n)
            list[#list + 1] = ph
        end
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    S.phones = list
    TL.phones = list
    -- Radio Telephone Interconnects (cio_comms_relay), on their data cable.
    local ics, oldIc = {}, {}
    for _, ic in ipairs(S.ics) do oldIc[ic.name] = ic end
    for _, n in ipairs(peripheral.getNames()) do
        if peripheral.getType(n) == "cio_comms_relay" then
            local ic = oldIc[n] or { name = n }
            ic.h = peripheral.wrap(n)
            ics[#ics + 1] = ic
        end
    end
    table.sort(ics, function(a, b) return a.name < b.name end)
    S.ics = ics
end

local function probePhones()
    for _, ph in ipairs(S.phones) do
        ph.number = call(ph.h, "getNumber") or ph.number
        ph.label = call(ph.h, "getLabel") or ph.label
        ph.state = call(ph.h, "getState") or ph.state
    end
    -- One getStatus per interconnect: everything in one tick.
    for _, ic in ipairs(S.ics) do
        local st = call(ic.h, "getStatus")
        if type(st) == "table" then ic.st = st end
    end
end

local function wireTeleLink()
    TL.init({
        transmit = function(msg) send(msg, true) end,
        job = enqueue,
        callsign = callsign,
        myId = os.getComputerID,
        log = function(text) addLog({ dir = "sys", text = text }); setStatus(text) end,
        status = function(text, kind) setStatus(text, kind) end,
    })
end

---------------------------------------------------------------- redstone relay engine

-- Redstone Pulse Relay: faces set to "send" are read (strength 0-15 plus bundled
-- colours) and published over the air under RELAY_KEY as
--   { links = { [link] = { a = 0-15, b = colours, face = side } }, seq, call }
-- Faces set to "recv" copy a link back out. publish is latest-value, so a slow
-- receiver jumps to the newest state instead of queueing. Every change is queued
-- in order (short pulses survive), and a keepalive lets late listeners catch up.
local RELAY_KEY, RELAY_KEEPALIVE, RELAY_LOST, RELAY_TICK, RELAY_QUEUE = "rsr", 2, 6, 0.25, 16
local RS_SIDES = { "top", "right", "front", "left", "back", "bottom" }
local RS_NAME = { top = "TOP", bottom = "BOTTOM", left = "LEFT", right = "RIGHT", front = "FRONT", back = "BACK" }
-- Link numbers the Send all / Receive all presets use, so face X lands on face X.
local RS_MIRROR = { top = 1, bottom = 2, left = 3, right = 4, front = 5, back = 6 }
local getA = redstone.getAnalogInput or redstone.getAnalogueInput
local setA = redstone.setAnalogOutput or redstone.setAnalogueOutput
local band, bor = bit32.band, bit32.bor

local R = {
    inA = {}, inB = {}, out = {}, live = {}, src = {},
    heard = {},            -- [sender id] = { t, links, dist, margin }
    queue = {}, jobQueued = false, lastSig = nil, lastQueued = -math.huge,
    sent = 0, got = 0, lastSend = nil, err = nil, seq = 0, timer = nil, viaTransmit = false,
}

local function relayFaces() return settings.relay.faces end

local function readInputs()
    for _, sd in ipairs(RS_SIDES) do
        local okA, a = pcall(getA, sd)
        local okB, b = pcall(redstone.getBundledInput, sd)
        R.inA[sd], R.inB[sd] = okA and tonumber(a) or 0, okB and tonumber(b) or 0
    end
end

-- Current state of every send face, by link (faces sharing a link merge).
local function relaySnapshot()
    local links, any, sig = {}, false, {}
    for _, sd in ipairs(RS_SIDES) do
        local f = relayFaces()[sd]
        if f.mode == "send" then
            local l = links[f.link]
            local a, b = R.inA[sd], R.inB[sd]
            if l then a, b = math.max(a, l.a), bor(b, l.b) end
            links[f.link] = { a = a, b = b, face = sd }
            any = true
        end
    end
    if not any then return nil end
    for link, l in pairs(links) do sig[#sig + 1] = link .. ":" .. l.a .. ":" .. l.b end
    table.sort(sig)
    return links, table.concat(sig, ",")
end

-- Sends everything queued, oldest first. Runs in the worker (publish is a
-- server-thread call).
local function relayJob()
    R.jobQueued = false
    while #R.queue > 0 do
        local links = table.remove(R.queue, 1)
        local st = txStation()
        if not st then R.err = "No TX modem to send with."; R.queue = {}; return end
        R.seq = R.seq + 1
        local value = { links = links, seq = R.seq, call = callsign() }
        local n, err
        if not R.viaTransmit then
            n, err = call(st.h, "publish", RELAY_KEY, value)
            if call(st.h, "getLastError") == "publish_off" then R.viaTransmit = true end
        end
        if R.viaTransmit then
            -- The server turned over-the-air publish off: plain messages instead.
            value.radiotronic = "rs"
            n, err = call(st.h, "transmit", value)
        end
        local le = call(st.h, "getLastError")
        R.sent, R.lastSend = R.sent + 1, os.clock()
        if n == nil then R.err = explain(le) or tostring(err)
        elseif n == 0 then R.err = le == "no_receiver" and "Nobody is listening on this channel." or explain(le)
        else R.err = nil end
    end
end

local function queueSnapshot(links)
    if #R.queue >= RELAY_QUEUE then table.remove(R.queue, 2) end   -- keep the oldest and the newest
    R.queue[#R.queue + 1] = links
    R.lastQueued = os.clock()
    if not R.jobQueued then R.jobQueued = true; enqueue(relayJob) end
end

-- Reads the faces; queues a send when a send face changed, or for the keepalive.
local function relaySample(keepalive)
    readInputs()
    if not settings.relay.on then return end
    local links, sig = relaySnapshot()
    if not links then return end
    if sig ~= R.lastSig or (keepalive and os.clock() - R.lastQueued >= RELAY_KEEPALIVE) then
        R.lastSig = sig
        queueSnapshot(links)
    end
end

-- Drives every receive face from the freshest matching senders.
local function relayApply()
    local now = os.clock()
    for _, sd in ipairs(RS_SIDES) do
        local f = relayFaces()[sd]
        local a, b, wanted = 0, 0, false
        if f.mode == "recv" and settings.relay.on then
            wanted = true
            local fresh = false
            for id, h in pairs(R.heard) do
                if (f.from == 0 or f.from == id) and now - h.t <= RELAY_LOST and type(h.links) == "table" then
                    local l = h.links[f.link] or h.links[tostring(f.link)]
                    if type(l) == "table" then
                        fresh = true
                        a = math.max(a, math.max(0, math.min(15, tonumber(l.a) or 0)))
                        b = bor(b, band(tonumber(l.b) or 0, 0xFFFF))
                        R.src[sd] = { id = id, face = l.face }
                    end
                end
            end
            R.live[sd] = fresh
            if not fresh and f.lost == "hold" and R.out[sd] then a, b = R.out[sd].a, R.out[sd].b end
        else
            R.live[sd] = nil
        end
        local o = R.out[sd]
        if wanted or o then
            if not o or o.a ~= a then pcall(setA, sd, a) end
            if not o or o.b ~= b then pcall(redstone.setBundledOutput, sd, b) end
            R.out[sd] = wanted and { a = a, b = b } or nil
        end
    end
end

local function relayReceive(from, value, dist, margin)
    if type(value) ~= "table" or type(value.links) ~= "table" then return end
    learn(from, value.call)
    R.heard[from] = { t = os.clock(), links = value.links, dist = dist, margin = margin }
    R.got = R.got + 1
    relayApply()
end

-- Turns off everything the relay drove (on quit, or when the relay is switched off).
local function relayClear()
    for sd in pairs(R.out) do
        pcall(setA, sd, 0)
        pcall(redstone.setBundledOutput, sd, 0)
    end
    R.out = {}
end

---------------------------------------------------------------- automatic operations engine

-- Rules: IF a message the Console receives matches (has all of / is exactly /
-- starts with / any) FROM a station (any / #id / label) THEN do one action.
-- Every matching rule fires, in list order. Replies sent by rules are marked
-- auto = true and never trigger rules anywhere, so two listeners can't loop.
local AUTO_ACTIONS = {
    { "print", "Print on printer(s)" }, { "redstone", "Redstone output" }, { "bundled", "Bundled colour" },
    { "signal", "C:EE signal port" }, { "monitor", "Show on monitor(s)" }, { "sound", "Play a sound" },
    { "reply", "Reply over radio" }, { "log", "Append to log file" }, { "run", "Run a program" },
    { "shutdown", "Shut down computer" }, { "reboot", "Reboot computer" },
}
local AUTO_MATCH = { { "all", "has all of" }, { "exact", "is exactly" }, { "start", "starts with" }, { "any", "any message" } }
local COLOUR_NAMES = {
    { colours.white, "white" }, { colours.orange, "orange" }, { colours.magenta, "magenta" }, { colours.lightBlue, "light blue" },
    { colours.yellow, "yellow" }, { colours.lime, "lime" }, { colours.pink, "pink" }, { colours.grey, "grey" },
    { colours.lightGrey, "light grey" }, { colours.cyan, "cyan" }, { colours.purple, "purple" }, { colours.blue, "blue" },
    { colours.brown, "brown" }, { colours.green, "green" }, { colours.red, "red" }, { colours.black, "black" },
}
local INSTRUMENTS = { "pling", "bell", "chime", "harp", "bit", "bass", "basedrum", "snare", "hat", "guitar", "flute",
    "xylophone", "iron_xylophone", "cow_bell", "didgeridoo", "banjo" }
local AUTO_LOG_FILE = "radiotronic/auto.log"

local function newRule()
    return {
        on = true, match = "all", words = "", case = false, from = "any", fromLabel = "",
        kind = "print", text = "{msg}", printers = "all", side = "back", level = 15, how = "set", secs = 1,
        colour = colours.white, pin = 1, sound = "pling", pitch = 12,
    }
end

local function validRule(r)
    local d = newRule()
    if type(r) ~= "table" then return d end
    for k, v in pairs(d) do if type(r[k]) == type(v) then d[k] = r[k] end end
    local okKind = false
    for _, a in ipairs(AUTO_ACTIONS) do if a[1] == d.kind then okKind = true end end
    if not okKind then d.kind = "print" end
    d.level = math.max(0, math.min(15, math.floor(d.level)))
    d.pin = math.max(1, math.min(9, math.floor(d.pin)))
    d.pitch = math.max(0, math.min(24, math.floor(d.pitch)))
    d.secs = math.max(0.1, math.min(600, d.secs))
    return d
end

local A = { fired = 0, last = nil, timers = {} }

local function trim(t) return (t:gsub("^%s+", ""):gsub("%s+$", "")) end

-- 0.5 -> "0.5s", 2 -> "2s", 120 -> "2m".
local function secs(v)
    if v >= 60 and v % 60 == 0 then return math.floor(v / 60) .. "m" end
    if v == math.floor(v) then return math.floor(v) .. "s" end
    return tostring(v) .. "s"
end

-- "drawbridge + open" -> { "drawbridge", "open" }; quotes around a term are optional.
local function terms(words)
    local list = {}
    for part in (words .. "+"):gmatch("(.-)%+") do
        part = trim(part):gsub('^"(.*)"$', "%1")
        if part ~= "" then list[#list + 1] = part end
    end
    return list
end

-- Returns true and the rest of the message (the matched words taken out).
local function ruleMatches(rule, text, from, call)
    if rule.from ~= "any" then
        if rule.from == "label" then
            local label = call or settings.names[tostring(from)] or ""
            if label:lower() ~= trim(rule.fromLabel):lower() then return false end
        elseif rule.from ~= "id:" .. tostring(from) then
            return false
        end
    end
    local hay = rule.case and text or text:lower()
    local list = terms(rule.case and rule.words or rule.words:lower())
    if rule.match == "any" then return true, trim(text) end
    if #list == 0 then return false end
    if rule.match == "exact" then
        return trim(hay) == trim(table.concat(list, " + ")), ""
    elseif rule.match == "start" then
        local head = list[1]
        local body = hay:gsub("^%s+", "")
        if body:sub(1, #head) ~= head then return false end
        return true, trim(text:gsub("^%s+", ""):sub(#head + 1))
    end
    -- has all of: single words match whole words; terms with spaces match as phrases.
    local words, used = {}, {}
    for wd in text:gmatch("%S+") do words[#words + 1] = wd end
    local function norm(wd)
        wd = wd:gsub("^%p+", ""):gsub("%p+$", "")
        return rule.case and wd or wd:lower()
    end
    local restText = text
    for _, term in ipairs(list) do
        if term:find(" ", 1, true) then
            local i = hay:find(term, 1, true)
            if not i then return false end
            restText = restText:sub(1, i - 1) .. restText:sub(i + #term)
            hay = hay:sub(1, i - 1) .. hay:sub(i + #term)
        else
            local hit
            for i, wd in ipairs(words) do
                if not used[i] and norm(wd) == term then hit = i; break end
            end
            if not hit then return false end
            used[hit] = true
        end
    end
    local rest = {}
    for i, wd in ipairs(words) do if not used[i] then rest[#rest + 1] = wd end end
    -- Phrases were cut from restText; rebuild from the unused words when none were used.
    local phrase = false
    for _, term in ipairs(list) do if term:find(" ", 1, true) then phrase = true end end
    if phrase then
        rest = {}
        local i = 0
        for wd in restText:gmatch("%S+") do
            i = i + 1
            local n = norm(wd)
            local drop = false
            for _, term in ipairs(list) do if not term:find(" ", 1, true) and n == term then drop = true end end
            if not drop then rest[#rest + 1] = wd end
        end
    end
    return true, table.concat(rest, " ")
end

local function expand(tpl, ctx)
    return (tpl:gsub("{(%w+)}", function(k)
        local v = ctx[k]
        if v == nil then return "{" .. k .. "}" end
        return tostring(v)
    end))
end

-- Every printer / monitor this computer can reach: sides and wired modems now,
-- C:EE pins from the poller's last scan (see discover).
local function findPrinters()
    local list = { peripheral.find("printer") }
    for _, p in ipairs(S.cePrinters or {}) do list[#list + 1] = p end
    return list
end

local function findMonitors()
    local list = { peripheral.find("monitor") }
    for _, m in ipairs(S.ceMonitors or {}) do list[#list + 1] = m end
    return list
end

-- 25 x 21 printer pages, word-wrapped. Returns pages printed, or nil and why.
local function printOn(p, text, title)
    local lines = {}
    for para in (text .. "\n"):gmatch("(.-)\n") do
        if para == "" then lines[#lines + 1] = "" end
        for _, l in ipairs(wrap(para, 25)) do if l ~= "" or para ~= "" then lines[#lines + 1] = l end end
    end
    local pages = 0
    for first = 1, math.max(1, #lines), 21 do
        local ok, started = pcall(p.newPage)
        if not ok or not started then
            local okI, ink = pcall(p.getInkLevel)
            local okP, paper = pcall(p.getPaperLevel)
            local why = (okI and ink == 0) and "out of ink" or ((okP and paper == 0) and "out of paper" or "output tray full")
            return pages > 0 and pages or nil, why
        end
        pcall(p.setPageTitle, title)
        for i = 0, 20 do
            local l = lines[first + i]
            if l and l ~= "" then pcall(p.setCursorPos, 1, i + 1); pcall(p.write, l) end
        end
        pcall(p.endPage)
        pages = pages + 1
    end
    return pages
end

local function later(secs, fn)
    A.timers[os.startTimer(secs)] = fn
end

local getAOut = redstone.getAnalogOutput or redstone.getAnalogueOutput

-- Runs one rule's action in the worker. Returns a short report.
local function perform(rule, ctx)
    local kind = rule.kind
    local text = expand(rule.text, ctx)
    if kind == "print" then
        local printers = findPrinters()
        if #printers == 0 then return "no printer found" end
        if rule.printers == "first" then printers = { printers[1] } end
        local done, why = 0, nil
        for _, p in ipairs(printers) do
            local n, err = printOn(p, text, ("From %s %s"):format(ctx.label, ctx.time):sub(1, 32))
            done, why = done + (n or 0), why or err
        end
        return ("printed %d page%s"):format(done, done == 1 and "" or "s") .. (why and (" (" .. why .. ")") or "")
    elseif kind == "redstone" then
        local sd, lvl = rule.side, rule.level
        if rule.how == "toggle" then
            local okG, cur = pcall(getAOut, sd)
            lvl = (okG and (cur or 0) > 0) and 0 or rule.level
        end
        pcall(setA, sd, lvl)
        if rule.how == "pulse" then later(rule.secs, function() pcall(setA, sd, 0) end) end
        return ("%s %s %d%s"):format(RS_NAME[sd], rule.how == "toggle" and "toggled to" or "set to", lvl,
            rule.how == "pulse" and (" for " .. secs(rule.secs)) or "")
    elseif kind == "bundled" then
        local sd, c = rule.side, rule.colour
        local okG, cur = pcall(redstone.getBundledOutput, sd)
        cur = okG and cur or 0
        local new
        if rule.how == "off" then new = band(cur, bit32.bnot(c))
        elseif rule.how == "toggle" then new = bit32.bxor(cur, c)
        else new = bor(cur, c) end
        pcall(redstone.setBundledOutput, sd, band(new, 0xFFFF))
        if rule.how == "pulse" then
            later(rule.secs, function()
                local okC, now = pcall(redstone.getBundledOutput, sd)
                pcall(redstone.setBundledOutput, sd, band(okC and now or 0, band(bit32.bnot(c), 0xFFFF)))
            end)
        end
        local name = "colour"
        for _, cn in ipairs(COLOUR_NAMES) do if cn[1] == c then name = cn[2] end end
        return ("%s %s %s"):format(RS_NAME[sd], name, rule.how)
    elseif kind == "signal" then
        if type(cee) ~= "table" or type(cee.setAnalog) ~= "function" then return "no C:EE signal ports on this computer" end
        local pin, lvl = rule.pin, rule.level
        if rule.how == "toggle" then
            local okG, cur = pcall(cee.getAnalogOutput, pin)
            lvl = (okG and (cur or 0) > 0) and 0 or rule.level
        end
        local ok, err = pcall(cee.setAnalog, pin, lvl)
        if not ok then return "pin " .. pin .. ": " .. tostring(err) end
        if rule.how == "pulse" then later(rule.secs, function() pcall(cee.setAnalog, pin, 0) end) end
        return ("pin %d set to %d%s"):format(pin, lvl, rule.how == "pulse" and (" for " .. secs(rule.secs)) or "")
    elseif kind == "monitor" then
        local mons = findMonitors()
        if #mons == 0 then return "no monitor found" end
        for _, m in ipairs(mons) do
            pcall(function()
                local mw, mh = m.getSize()
                m.setBackgroundColour(colours.black); m.clear()
                m.setTextColour(colours.cyan); m.setCursorPos(1, 1)
                m.write((ctx.label .. "  " .. ctx.time):sub(1, mw))
                m.setTextColour(colours.white)
                for i, l in ipairs(wrap(text, mw)) do
                    if i + 2 > mh then break end
                    m.setCursorPos(1, i + 2); m.write(l)
                end
            end)
        end
        return ("shown on %d monitor%s"):format(#mons, #mons == 1 and "" or "s")
    elseif kind == "sound" then
        if not SPK.list or #SPK.list == 0 then return "no speaker found" end
        for _, sp in ipairs(SPK.list) do pcall(sp.playNote, rule.sound, 3, rule.pitch) end
        return "played " .. rule.sound
    elseif kind == "reply" then
        send({ radiotronic = "msg", call = callsign(), text = text, auto = true }, true)
        return "replied: " .. text
    elseif kind == "log" then
        local f = fs.open(AUTO_LOG_FILE, "a")
        if not f then return "cannot write " .. AUTO_LOG_FILE end
        f.write(("[day %s %s] %s: %s\n"):format(ctx.day, ctx.time, ctx.from, text))
        f.close()
        return "logged to /" .. AUTO_LOG_FILE
    elseif kind == "run" then
        if text == "" then return "no command" end
        -- On an advanced computer the program gets its own tab and the listener keeps
        -- running; otherwise it runs off-screen and the listener waits for it.
        if multishell and multishell.launch and shell.openTab then
            shell.openTab(text)
            return "started: " .. text
        end
        local hidden = window.create(native, 1, 1, W, H, false)
        local old = term.redirect(hidden)
        local ok = pcall(shell.run, text)
        term.redirect(old)
        return (ok and "ran: " or "failed: ") .. text
    elseif kind == "shutdown" or kind == "reboot" then
        relayClear()
        sleep(0.5)
        if kind == "shutdown" then os.shutdown() else os.reboot() end
    end
    return "?"
end

local function autoRun(text, from, call, ch)
    if not settings.auto.on then return end
    local ctx = {
        msg = text, from = stationName(from), id = from, label = call or settings.names[tostring(from)] or ("#" .. tostring(from)),
        time = textutils.formatTime(os.time(), true), day = os.day(), ch = ch,
    }
    for i, rule in ipairs(settings.auto.rules) do
        if rule.on then
            local ok, rest = ruleMatches(rule, text, from, call)
            if ok then
                ctx.rest = rest
                local snapshot = {}
                for k, v in pairs(ctx) do snapshot[k] = v end
                A.fired = A.fired + 1
                enqueue(function()
                    local okP, report = pcall(perform, rule, snapshot)
                    report = okP and report or ("error: " .. tostring(report))
                    A.last = { rule = i, t = textutils.formatTime(os.time(), true), report = report }
                    addLog({ dir = "sys", text = ("auto rule %d: %s"):format(i, report) })
                end)
            end
        end
    end
end

local function onRadio(ev)
    local kind, ch, from = ev[1], ev[2], ev[3]
    if kind == "cee_radio_state" then
        local key, value, dist, margin = ev[4], ev[5], ev[6], ev[7]
        S.heard = S.heard + 1
        if key == RELAY_KEY then relayReceive(from, value, dist, margin); return end
        addLog({ dir = "in", text = ("state %s = %s"):format(tostring(key), describeMsg(value)), ch = ch, from = from, dist = dist, margin = margin })
        return
    end
    local msg, dist, margin = ev[4], ev[5], ev[6]
    S.heard = S.heard + 1
    if type(msg) == "table" and msg.telelink then TL.onRadio(msg, from); return end
    -- A broadcast (C:EE typed audio, e.g. a CIO Microphone through Microcast, and
    -- Microcast's sound lists and beacons) comes in five times a second: one Console
    -- line when a station starts (or comes back after 15 s), no beeps.
    if type(msg) == "table" and (msg.type == "audio" or msg.microcast == 1) then
        local label = type(msg.st) == "string" and msg.st or nil
        if label then learn(from, label) end
        local c, now = S.casts[from], os.clock()
        if not c or now - c.t > 15 then
            addLog({ dir = "sys", who = from, text = msg.type == "audio" and "is broadcasting audio" or "is on the air", ch = ch })
        end
        S.casts[from] = { t = now }
        return
    end
    local r = type(msg) == "table" and msg.radiotronic
    if r == "rs" then relayReceive(from, msg, dist, margin); return end
    if r then learn(from, msg.call) end
    if r == "hello" or r == "hi" then
        -- A station came on the air (hello) or answered ours (hi): now both know
        -- each other's labels.
        if r == "hello" and settings.autoReply then send({ radiotronic = "hi", call = callsign() }, true) end
        addLog({ dir = "sys", who = from, text = r == "hello" and "is on the air" or "is listening", ch = ch })
        sound("receive")
        return
    end
    if r == "ping" and settings.autoReply then
        send({ radiotronic = "pong", n = msg.n, to = from, call = callsign(), dist = dist, margin = margin }, true)
    elseif r == "pong" and msg.to == os.getComputerID() then
        local sent = S.pings[msg.n]
        S.lastPong = msg.n
        S.links[from] = {
            call = msg.call, dist = dist, out = msg.margin, back = margin,
            rtt = sent and (os.epoch("utc") - sent) or nil, n = msg.n, t = os.clock(),
        }
        setStatus(("Pong from %s: %d blocks, out %s back %s."):format(stationName(from),
            math.floor(dist or 0), bars(quality(dist, msg.margin)), bars(quality(dist, margin))))
        sound("pong")
    elseif r == "beacon" then
        S.lastBeacon = { from = from, call = msg.call, dist = dist, margin = margin, t = os.clock(), n = msg.n }
        sound("tick", math.floor(quality(dist, margin) * 10))
    else
        sound("receive")
    end
    if r ~= "beacon" then
        addLog({ dir = "in", text = describeMsg(msg), ch = ch, from = from, dist = dist, margin = margin })
    end
    -- Automatic Operations look at what the Console shows: plain text, or a labelled
    -- message - never one another listener's rule sent (auto), so they can't loop.
    local text
    if type(msg) == "string" then text = msg
    elseif r == "msg" and type(msg.text) == "string" and not msg.auto then text = msg.text end
    if text then autoRun(text, from, type(msg) == "table" and msg.call or nil, ch) end
end

---------------------------------------------------------------- drawing

local function fill(x, y, w, h, bg)
    if w <= 0 or h <= 0 then return end
    buf.setBackgroundColour(bg)
    local line = (" "):rep(w)
    for r = y, y + h - 1 do
        buf.setCursorPos(x, r)
        buf.write(line)
    end
end

local function put(x, y, s, fg, bg)
    buf.setCursorPos(x, y)
    buf.setTextColour(fg)
    buf.setBackgroundColour(bg)
    buf.write(s)
end

local function centre(y, s, fg, bg)
    put(math.max(1, math.floor((W - #s) / 2) + 1), y, s, fg, bg)
end

-- Help lives in the Options menu (and key 7) to leave the bar room for Auto.
local TABS = { { "Stations", "stations" }, { "Wiring", "wiring" }, { "Console", "console" }, { "Link", "link" },
    { "Relay", "relay" }, { "Auto", "auto" }, { "Phones", "phones" } }

local function drawNav()
    fill(1, 1, W, 1, C.ink)
    put(1, 1, " RADIOTRONIC ", C.ink, C.cyan)
    local tx, rx = stationOfRole("tx"), stationOfRole("rx")
    local function chip(label, st)
        if not st then return label .. " -", C.muted end
        return label .. (stationOk(st) and " ok" or " !"), stationOk(st) and C.cyan or C.paper
    end
    local t1, c1 = chip("TX", tx)
    local t2, c2 = chip("RX", rx)
    local ch = tx and tx.s and tx.s.ch or (rx and rx.s and rx.s.ch)
    local right = { { " " .. t1 .. " ", c1 }, { " " .. t2 .. " ", c2 }, { ch and (" CH " .. ch .. " ") or " CH - ", C.paper }, { " Options ", C.ink } }
    local w = 0
    for _, r in ipairs(right) do w = w + #r[1] end
    local x = W - w + 1
    S.navHits = {}
    for i, r in ipairs(right) do
        local menuChip = i == #right
        local pressed = menuChip and S.flash == "menu" and os.clock() < S.flashUntil
        put(x, 1, r[1], menuChip and C.ink or r[2], menuChip and (pressed and C.paper or C.cyan) or C.ink)
        if i == #right then S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #r[1] - 1, y = 1, id = "menu" } end
        x = x + #r[1]
    end
    -- Tabs.
    fill(1, 2, W, 1, C.panel)
    x = 1
    for _, t in ipairs(TABS) do
        local on = S.tab == t[2]
        local label = on and (" " .. t[1] .. " ") or (" " .. t[1])
        put(x, 2, label, on and C.ink or C.paper, on and C.cyan or C.panel)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, y = 2, id = t[2] }
        x = x + #label
    end
end

local function drawStatus()
    fill(1, H, W, 1, C.panel)
    put(2, H, fit(S.status, W - 2), S.statusKind == "error" and C.cyanLt or C.paper, C.panel)
end

-- A button lights white for a moment when pressed (S.flash), so a click always
-- shows, even when the action itself takes a few ticks.
local function button(x, y, label, id, primary)
    local s = " " .. label .. " "
    local pressed = S.flash == id and os.clock() < S.flashUntil
    local fg, bg = primary and C.ink or C.paper, primary and C.cyan or C.dim
    if pressed then fg, bg = C.ink, C.paper end
    put(x, y, s, fg, bg)
    S.hits[#S.hits + 1] = { x1 = x, x2 = x + #s - 1, y = y, id = id, button = true }
    return x + #s + 1
end

---------------------------------------------------------------- page: stations

local function drawStations()
    local top = 3
    if #S.stations == 0 then
        local msg = {
            "No Radio Modem found.",
            "",
            "Cable a Radio Modem to one of this computer's",
            "pins with a data cable, then press Refresh.",
            "Wiring shows how a transmitter and a receiver",
            "are put together.",
        }
        for i, l in ipairs(msg) do centre(top + 2 + i, l, i == 1 and C.cyan or C.paper, C.ink) end
        local x = math.floor(W / 2) - 10
        x = button(x, top + 10, S.scanning and "Scanning..." or "Refresh", "refresh", true)
        button(x, top + 10, "Show wiring", "towiring")
        return
    end
    local lw = 15
    fill(1, top, lw, H - top, C.panel)
    for i, st in ipairs(S.stations) do
        local y = top + i
        if y > H - 2 then break end
        local s = st.s or {}
        local sel = i == S.sel
        local mark = stationOk(st) and "\7" or "!"
        local label = (s.role == "tx" and "TX " or "RX ") .. st.where
        put(1, y, " " .. mark .. " " .. fit(label, lw - 3), sel and C.ink or C.paper, sel and C.cyan or C.panel)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = lw, y = y, id = "sel", i = i }
    end
    put(1, top, fit(" STATIONS", lw), C.cyan, C.panel)

    local st = S.stations[S.sel]
    local s = st.s or {}
    local x, w = lw + 2, W - lw - 2
    put(x, top, fit((s.role == "tx" and "TRANSMITTER" or "RECEIVER") .. " - modem on " .. st.where, w), C.cyan, C.ink)
    local items = checklist(st)
    local firstFix
    for i, it in ipairs(items) do
        local mark, fg = "?", C.muted
        if it.ok == true then mark, fg = "\7", C.cyan elseif it.ok == false then mark, fg = "x", C.paper end
        put(x, top + i, mark .. " " .. fit(it.text, w - 2), fg, C.ink)
        if it.ok == false and not firstFix then firstFix = it.fix end
    end
    local ry = top + #items + 1
    local lvl = s.lvl or 0
    put(x, ry, fit(("CH %s   level %d/%d   RF %dW"):format(tostring(s.ch or "-"), lvl, MAX_LEVEL, math.floor(s.rf or 0)), w), C.paper, C.ink)
    if s.role == "tx" then
        local rng = s.range or 0
        put(x, ry + 1, fit(rng > 0 and ("Range %d blocks in clear air"):format(math.floor(rng)) or "Range 0 - not ready to send", w), C.paper, C.ink)
    else
        put(x, ry + 1, fit("Heard " .. S.heard .. " message" .. (S.heard == 1 and "" or "s") .. " so far", w), C.paper, C.ink)
    end
    put(x, ry + 2, fit(("Power in %dW   antennas %dW"):format(math.floor(s.feed or 0), math.floor(s.out or 0)), w), C.muted, C.ink)
    if firstFix then
        local l = wrap(firstFix, w)
        for i = 1, math.min(2, #l, H - 2 - (ry + 3) + 1) do put(x, ry + 2 + i, fit(l[i], w), C.cyanLt, C.ink) end
    elseif s.margin and s.margin >= 0 and st.sent then
        put(x, ry + 3, fit(("Last send: %d blocks to spare"):format(math.floor(s.margin)), w), C.cyanLt, C.ink)
    end
    local bx = button(x, H - 1, "Tune", "tune", true)
    if s.role == "tx" then bx = button(bx, H - 1, "Test", "test") end
    bx = button(bx, H - 1, "Wiring", "towiring")
    button(bx, H - 1, S.scanning and "Scanning..." or "Refresh", "refresh")
end

---------------------------------------------------------------- page: wiring

-- Boxes and wires, drawn per role. A box is lit when the live station confirms
-- that part works; otherwise it is dim.
local function wbox(x, y, w, rows, lit)
    local bg = lit == nil and C.cyanDk or (lit and C.cyan or C.dim)
    local fg = lit == false and C.muted or C.ink
    fill(x, y, w, #rows, bg)
    for i, r in ipairs(rows) do
        local text, align = r, "l"
        if type(r) == "table" then text, align = r[1], r[2] end
        local s = align == "c" and centreIn(text, w) or (align == "r" and (" "):rep(w - #text - 1) .. text .. " " or " " .. text)
        put(x, y + i - 1, s:sub(1, w), i == 1 and (lit == false and C.muted or C.paper) or fg, bg)
    end
end

local function wire(x1, x2, y, ch, head, fg)
    for x = x1, x2 do put(x, y, ch, fg or C.cyan, C.ink) end
    if head then put(head > 0 and x2 + 1 or x1 - 1, y, head > 0 and "\16" or "\17", fg or C.cyan, C.ink) end
end

local function vwire(x, y1, y2, fg)
    for y = y1, y2 do put(x, y, "|", fg or C.cyan, C.ink) end
end

local function drawWiring()
    local top = 3
    local x = 2
    for _, t in ipairs({ { "Transmitter", "tx" }, { "Receiver", "rx" }, { "Tips", "tips" } }) do
        local on = S.sub == t[2]
        local label = " " .. t[1] .. " "
        put(x, top, label, on and C.ink or C.paper, on and C.cyan or C.dim)
        S.hits[#S.hits + 1] = { x1 = x, x2 = x + #label - 1, y = top, id = "sub", sub = t[2] }
        x = x + #label + 1
    end
    if S.sub == "tips" then
        local tips = {
            "A full station is two modems: TX and RX. Both fit in one block (upper + lower half) and are still separate modems with their own wires.",
            "Data runs IN to OUT. Sender: computer -> signal in, signal out -> TX antenna. Receiver: RX antenna -> signal in, signal out -> computer.",
            "Same channel on both ends (0-6000). RF level 1-32 sets reach: 12 blocks per level, 384 at level 32.",
            "Height: a TX antenna above y=96 reaches up to 1.5x further (576 blocks at the build limit). The receiver's height does not matter.",
            "Every block between the two antennas cuts the reach: stone about x0.3, metal x0.15, water x0.4, glass barely. Keep the line clear.",
            "Antennas sit on posts or walls. Many antennas of one kind may share a modem; never TX and RX on one modem.",
            "A computer never hears its own sends - test with two computers.",
        }
        local y = top + 2
        for _, t in ipairs(tips) do
            for i, l in ipairs(wrap(t, W - 4)) do
                if y > H - 2 then break end
                put(2, y, (i == 1 and "\7 " or "  ") .. l, i == 1 and C.paper or C.paper, C.ink)
                y = y + 1
            end
        end
        return
    end

    local role = S.sub
    local st = stationOfRole(role)
    local s = st and st.s
    local live = s ~= nil
    local modemLit = live and (s.powered and s.on) or nil
    local antLit = live and ((role == "tx" and s.canTx) or (role == "rx" and s.hasRx)) or nil
    local y = top + 2
    local mw = 17
    local mx = math.floor((W - mw) / 2) + 1
    local MODEM = role == "tx" and "MODEM (TX)" or "MODEM (RX)"
    local modemRows = { { MODEM, "c" }, "signal in", { "signal out", "r" }, "power in +/-", { "power out +/-", "r" }, { live and ("CH " .. tostring(s.ch) .. " L" .. tostring(s.lvl)) or "knobs: CH, RF", "c" } }
    if role == "tx" then
        wbox(2, y, 11, { { "COMPUTER", "c" }, { "pin 1-9", "c" } }, live or nil)
        wire(13, mx - 2, y + 1, "=", 1)
        wbox(mx, y, mw, modemRows, modemLit)
        wbox(mx + mw + 4, y + 1, W - mx - mw - 4, { { "TX ANTENNA", "c" }, "signal", "", "feed +/-" }, antLit)
        wire(mx + mw, mx + mw + 2, y + 2, "=", 1)
        wire(mx + mw, mx + mw + 2, y + 4, "-", 1)
        wbox(2, y + 7, 13, { { "POWER", "c" }, { "110V or more", "c" } }, nil)
        vwire(8, y + 4, y + 6)
        put(8, y + 3, "+", C.cyan, C.ink)
        wire(9, mx - 2, y + 3, "-", 1)
    else
        wbox(2, y, 12, { { "RX ANTENNA", "c" }, "signal", "", "feed +/-" }, antLit)
        wire(14, mx - 2, y + 1, "=", 1)
        wbox(mx, y, mw, { { MODEM, "c" }, "signal in", { "signal out", "r" }, "power out +/-", "power in +/-", modemRows[6] }, modemLit)
        wbox(mx + mw + 4, y + 1, W - mx - mw - 4, { { "COMPUTER", "c" }, { "pin 1-9", "c" } }, live or nil)
        wire(mx + mw, mx + mw + 2, y + 2, "=", 1)
        wire(15, mx - 1, y + 3, "-", -1)
        wbox(2, y + 7, 13, { { "POWER", "c" }, { "110V or more", "c" } }, nil)
        vwire(15, y + 5, y + 7)
        put(15, y + 4, "+", C.cyan, C.ink)
        wire(16, mx - 2, y + 4, "-", 1)
    end
    put(mx, y + 8, "= data cable   - power wire", C.cyan, C.ink)
    put(mx, y + 9, "modem power out: 120V, 1000W max", C.muted, C.ink)
    local note
    if not live then
        note = "No " .. (role == "tx" and "TX" or "RX") .. " modem found yet - this is the plan. Lit boxes = working, dark = check it."
    else
        for _, it in ipairs(checklist(st)) do if it.ok == false then note = it.fix; break end end
        note = note or ("Your " .. (role == "tx" and "transmitter" or "receiver") .. " on " .. st.where .. " checks out.")
    end
    local l = wrap(note, W - 4)
    for i = 1, math.min(2, #l) do put(2, H - 3 + i, fit(l[i], W - 3), live and C.cyanLt or C.muted, C.ink) end
end

---------------------------------------------------------------- page: console

local function drawConsole()
    local top, bottom = 3, H - 3
    local rows = bottom - top + 1
    local lines = {}
    for _, e in ipairs(S.log) do
        local head
        if e.dir == "out" then head = ">> "
        elseif e.dir == "in" then head = "<< " .. (e.from and (stationName(e.from) .. ": ") or "")
        else head = "-- " .. (e.who and (stationName(e.who) .. " ") or "") end
        local tail = ""
        if e.dir == "in" and e.margin then tail = " " .. bars(quality(e.dist, e.margin)) end
        local w = W - 8 - #tail
        local body = wrap(head .. e.text, w)
        for i, b in ipairs(body) do
            lines[#lines + 1] = { t = i == 1 and e.t or "", s = b, tail = i == 1 and tail or "", dir = e.dir }
        end
    end
    local maxScroll = math.max(0, #lines - rows)
    S.logScroll = math.max(0, math.min(S.logScroll, maxScroll))
    local first = #lines - rows - S.logScroll + 1
    for i = 1, rows do
        local l = lines[first + i - 1]
        if l then
            put(1, top + i - 1, fit(l.t, 6), C.muted, C.ink)
            put(7, top + i - 1, fit(l.s, W - 7 - #l.tail), l.dir == "out" and C.cyan or C.paper, C.ink)
            if l.tail ~= "" then put(W - #l.tail + 1, top + i - 1, l.tail, C.cyanLt, C.ink) end
        end
    end
    if #S.log == 0 then
        centre(top + 4, "Nothing on the air yet.", C.muted, C.ink)
        centre(top + 5, "Type below and press Enter to transmit.", C.muted, C.ink)
    end
    local tx = txStation()
    local label = tx and ("TX CH " .. tostring(tx.s.ch) .. " ") or "no TX "
    put(1, H - 2, label, C.ink, tx and C.cyan or C.muted)
    local iw = W - #label
    local shown = #S.input >= iw - 1 and S.input:sub(-(iw - 2)) or S.input
    put(#label + 1, H - 2, fit(" " .. shown, iw), C.paper, C.dim)
    S.cursor = { #label + 2 + #shown, H - 2 }
    put(1, H - 1, fit(" Enter send  PgUp/PgDn scroll", W), C.muted, C.ink)
    local box = (settings.showIds and "[x]" or "[ ]") .. " show #numbers"
    put(W - #box, H - 1, box, settings.showIds and C.cyan or C.muted, C.ink)
    S.hits[#S.hits + 1] = { x1 = W - #box, x2 = W - 1, y = H - 1, id = "toggleids" }
end

---------------------------------------------------------------- page: link

local LINK_LEVELS = { 1, 2, 4, 8, 12, 16, 20, 24, 28, 32 }

local function drawLink()
    local top = 3
    local tx = txStation()
    put(2, top, "PING", C.cyan, C.ink)
    put(7, top, "- far stations running Radiotronic reply", C.muted, C.ink)
    local bx = button(2, top + 1, "Ping", "ping", true)
    bx = button(bx, top + 1, settings.beacon and "Beacon: ON" or "Beacon: off", "beacon", settings.beacon)
    button(bx, top + 1, settings.autoReply and "Auto-reply: on" or "Auto-reply: off", "autoreply")
    put(2, top + 3, fit("FROM                   DIST  OUT    BACK   RTT", W - 2), C.muted, C.ink)
    local ids = {}
    for id in pairs(S.links) do ids[#ids + 1] = id end
    table.sort(ids, function(a, b) return S.links[a].t > S.links[b].t end)
    for i = 1, math.min(4, #ids) do
        local k = S.links[ids[i]]
        local row = ("%-21s %5s  %s  %s  %s"):format(
            stationName(ids[i]):sub(1, 21), k.dist and math.floor(k.dist) or "?",
            bars(quality(k.dist, k.out)), bars(quality(k.dist, k.back)), k.rtt and (k.rtt .. "ms") or "-")
        put(2, top + 3 + i, fit(row, W - 2), C.paper, C.ink)
    end
    if #ids == 0 then put(2, top + 4, tx and "No pongs yet. Ping, and run Radiotronic on the far end." or "No TX modem here: pings need one.", C.muted, C.ink) end

    -- Beacon meter: the last beacon this station heard.
    local my = top + 9
    put(2, my, "BEACON", C.cyan, C.ink)
    local b = S.lastBeacon
    if b and os.clock() - b.t < 6 then
        local q = quality(b.dist, b.margin)
        local mw = W - 24
        fill(2, my + 1, mw, 1, C.dim)
        fill(2, my + 1, math.floor(mw * q + 0.5), 1, C.cyan)
        put(mw + 3, my + 1, ("%d%% %s"):format(math.floor(q * 100), stationName(b.from)):sub(1, W - mw - 3), C.paper, C.ink)
        put(2, my + 2, fit(("%d blocks away, %d blocks of reach to spare"):format(math.floor(b.dist or 0), math.floor(b.margin or 0)), W - 2), C.muted, C.ink)
    else
        put(2, my + 1, fit(b and "Beacon lost." or "Turn Beacon on at the far station to survey.", W - 2), C.muted, C.ink)
    end

    -- Reach calculator for the selected level and a few heights.
    local cy = my + 4
    local lvl = settings.level
    put(2, cy, ("REACH at level %d (%dW RF), clear air:"):format(lvl, math.floor(wattsFor(lvl))), C.cyan, C.ink)
    put(2, cy + 1, ("y 64: %d   y 160: %d   y 240: %d   top: %d"):format(
        math.floor(rangeFor(lvl, 64)), math.floor(rangeFor(lvl, 160)), math.floor(rangeFor(lvl, 240)), math.floor(rangeFor(lvl, WORLD_TOP))), C.paper, C.ink)
    local bxx = button(2, cy + 2, "-", "lvldown")
    bxx = button(bxx, cy + 2, "+", "lvlup")
    put(bxx, cy + 2, "level  (Tune sets the real modem)", C.muted, C.ink)
end

---------------------------------------------------------------- page: help

---------------------------------------------------------------- page: phones

local function drawPhones()
    local top = 3
    put(2, top + 1, " Phone Line ", C.paper, C.ink)
    put(15, top + 1, TL.on and "  ON  " or "  OFF ", TL.on and C.ink or C.paper, TL.on and C.cyan or C.dim)
    S.hits[#S.hits + 1] = { x1 = 15, x2 = 20, y = top + 1, id = "phoneline", button = true }
    put(22, top + 1, fit("telephone calls over the air", W - 22), C.muted, C.ink)
    put(2, top + 3, fit("Telephones here", 24), C.cyan, C.ink)
    local rows = 5
    if #S.phones == 0 then
        local l = wrap("Cable a CIO Telephone's tap nub to a signal pin with a Peripheral Cable.", 23)
        for i, line in ipairs(l) do put(2, top + 3 + i, line, C.muted, C.ink) end
    end
    for i = 1, math.min(rows, #S.phones) do
        local ph = S.phones[i]
        local y = top + 3 + i
        fill(2, y, 24, 1, C.panel)
        put(2, y, fit(ph.number ~= "" and ph.number or "?", 11), C.paper, C.panel)
        put(13, y, fit(ph.label ~= "" and ph.label or ph.name, 7), C.muted, C.panel)
        local st = ph.state == "in_call" and "talk" or (ph.state == "ringing" and "ring" or (ph.state == "calling" and "call" or ""))
        put(21, y, fit(st, 5), st ~= "" and C.cyan or C.muted, C.panel)
    end
    put(28, top + 3, fit("Numbers on the air", W - 28), C.cyan, C.ink)
    local list = {}
    for number, d in pairs(TL.dir) do list[#list + 1] = { number = number, d = d } end
    table.sort(list, function(a, b) return a.number < b.number end)
    for i = 1, rows do
        local e = list[i]
        local y = top + 3 + i
        fill(28, y, W - 28, 1, C.panel)
        if e then
            put(28, y, fit(e.number, 11), C.paper, C.panel)
            put(39, y, fit(e.d.label ~= "" and e.d.label or tostring(e.d.call or stationName(e.d.station)), W - 39), C.muted, C.panel)
        end
    end
    if #list == 0 then put(29, top + 4, fit("none heard yet", W - 30), C.muted, C.panel) end
    put(2, top + 10, fit("Radio calls", W - 2), C.cyan, C.ink)
    local calls = TL.list()
    for i = 1, 3 do
        local c = calls[i]
        local y = top + 10 + i
        if c then
            put(2, y, fit((c.role == "caller" and "\26 " or "\27 ") .. c.num .. "  " .. (c.label or "") .. "  " .. c.state, W - 3), C.paper, C.ink)
        elseif i == 1 then
            put(2, y, "none", C.muted, C.ink)
        end
    end
    if #S.ics > 0 then
        -- Interconnects: one line each (click to switch on / off), then their calls.
        -- Right under the radio calls actually listed (at least the "none" row).
        local y = top + 11 + math.max(1, math.min(3, #calls))
        put(2, y, fit("Interconnects (click: on/off)", W - 2), C.cyan, C.ink)
        y = y + 1
        for _, ic in ipairs(S.ics) do
            if y >= H then break end
            local st = ic.st or {}
            local name = (st.label and st.label ~= "") and st.label or ic.name
            local state = not ic.st and "..." or (not st.powered and "no power" or (st.enabled and "ON" or "OFF"))
            local text = ("%s %04d-%04d %s %d/%d"):format(name, st.low or 0, st.high or 0, state, st.inUse or 0, st.width or 1)
            fill(2, y, W - 2, 1, C.panel)
            put(2, y, fit(text, W - 3), (st.powered and st.enabled) and C.paper or C.muted, C.panel)
            S.hits[#S.hits + 1] = { x1 = 2, x2 = W - 1, y = y, id = "icswitch", ic = ic, button = true }
            y = y + 1
            for _, c in ipairs(st.calls or {}) do
                if y >= H then break end
                put(3, y, fit(("CH %04d %s <> %s %s"):format(c.channel or 0, c.radio or "?", c.wired or "?",
                    c.state == "in_call" and "talk" or (c.state or "")), W - 4), C.cyanLt, C.ink)
                y = y + 1
            end
        end
    else
        local note = TL.on and "Numbers no wired phone has now go out over the air."
            or "Turn Phone Line on to call far phones by radio."
        for i, l in ipairs(wrap(note, W - 4)) do if top + 14 + i < H then put(2, top + 14 + i, l, C.muted, C.ink) end end
    end
end

local HELP = [[
== What Lua sees
The computer never touches an antenna. It talks to a Radio Modem cabled to one of its pins. Every modem is a "cee_radio" peripheral: cee.getPeripheral(pin), or peripheral.find("cee_radio").

== Sending
r.setChannel(1001) r.setLevel(16)
n = r.transmit("hello")
n is how many receivers accepted it. 0 means nobody: r.getLastError() says why.

== Receiving
_, ch, from, msg, dist, margin = os.pullEvent("cee_radio_message")
The receiving modem needs level 1 or more, or it decodes nothing.

== Latest values
r.publish("speed", v) sends a value; the far end gets cee_radio_state(ch, id, key, value, dist, margin) or reads r.readState(id, key). One slot per key, never a queue.

== Station labels
Options > Station label names this station, e.g. Weather Station. Every Radiotronic message carries it, and each console remembers the labels it has heard, so messages show as "Weather Station [#3]". Untick "show #numbers" (Console, or Options) to hide the [#3]. Plain-text console sends bare strings, for listeners that are not Radiotronic.

== Automatic Operations
The Auto page turns this station into a listener. Each rule: IF a message (has all of / is exactly / starts with / any) arrives FROM a station (any, a number, or a label) THEN one action: print, redstone face, bundled colour, C:EE signal pin, monitor, sound, reply, log file, run a program, shut down or reboot. Every matching rule fires, top to bottom. Words: drawbridge + open. Text fields take {msg} {rest} {from} {id} {time} {day} {ch}; {rest} is the message without the matched words. Rules see what the Console receives. Replies sent by rules never trigger rules anywhere, so listeners can't loop. With the listener on, Radiotronic opens on the Auto page - add Run at boot for a dedicated listener.

== Redstone Pulse Relay
The Relay page carries redstone over the air. Click a face of the cube: Send reads that face (strength 0-15 and bundled colours) and sends it as a link number; Receive copies a link back out of a face. Pick From to listen to one station only, and On loss for what happens when the sender goes quiet for 6 seconds (drop to 0, or hold).
Direction is yours to choose: map link 3 to any face. Send all + Receive all (links 1-6, TOP=1 BOTTOM=2 LEFT=3 RIGHT=4 FRONT=5 BACK=6) mirror a whole computer face for face.
Every change is sent in order, so short pulses arrive as pulses; a keepalive every 2 seconds catches late listeners up. Several senders on one link merge like dust: strongest wins, colours add up. Both ends need the same channel, and the sender needs a TX modem.
Your own scripts can join in: r.publish("rsr", { links = { [3] = { a = 15, b = 0 } } }), and a cee_radio_state with key "rsr" carries the same table.

== Range
Range = 12 blocks x RF level (max 32 = 384 blocks), up to x1.5 when the TX antenna is above y=96. RF power is 0.375 x level squared watts (384W at 32). margin = reach left after the distance; below 0 the message is lost.

== Power
Modem and both antennas need 110V or more, the right way round, and drop out under 95V. The modem's power out gives 120V, at most 1000W, and only while an antenna is wired to it.

== Phones
With a CIO Telephone (Create: Interoperable) cabled to this computer by a Peripheral Cable on its tap nub, turn Phone Line on. Dialling a number no wired phone has then goes out over the air to the station that has it (stations list their numbers every 15 seconds), which rings its phone; voice travels both ways (needs Simple Voice Chat on the server). Telecontrol speaks the same protocol, TeleLink, so Radiotronic and Telecontrol stations call each other.

== Interconnects
A Radio Telephone Interconnect (Create: Interoperable) joins CIO Radio Telephones to the wired phones on its tap: a radio phone dials a wired number, or a wired phone a radio number, and the interconnect carries the call on its own channel of its band. Cable its data connector (middle, on top) to this computer and the Phones page lists it with its band, switch and calls; click its line to switch it on or off. Telecontrol's Relays page sets everything else. From Lua: peripheral.find("cio_comms_relay"), then getStatus(), setBand(low, high), setLevel(n), setAreaCode(n), setEnabled(b), getCalls(), hangUp(channel); events comms_relay_call and comms_relay_end. In game: help interconnect.

A broadcast (a CIO Microphone through Microcast, or any C:EE typed audio) shows in the Console as one line per station; Radiotronic doesn't play it. To hear one, run Microcast's Listen mode, or cable Electric Speakers to the Signal out of an RX modem that has no computer on it: the addon plays typed audio by itself. CIO radio receivers on the channel play the voice too.

== Keys
Tab / Shift+Tab or 1-7 switch pages, 8 is this help. On Stations: Up/Down pick a modem, T tunes, S test-sends. On Link: P pings, B beacon. Ctrl+Q quits anywhere.
]]

local function drawHelp()
    local top = 3
    local lines = wrap(HELP, W - 4)
    local rows = H - top - 1
    S.helpScroll = math.max(0, math.min(S.helpScroll, math.max(0, #lines - rows)))
    for i = 1, rows do
        local l = lines[S.helpScroll + i]
        if l then
            local head = l:match("^== (.*)")
            if head then put(2, top + i - 1, head, C.cyan, C.ink) else put(2, top + i - 1, l, C.paper, C.ink) end
        end
    end
end

---------------------------------------------------------------- frame

-- relay is filled in once its page is defined, further down.
local PAGES = { stations = drawStations, wiring = drawWiring, console = drawConsole, link = drawLink, help = drawHelp,
    relay = function() end, auto = function() end, phones = drawPhones }

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.ink)
    S.hits, S.cursor = {}, nil
    if W < 45 or H < 17 then
        local l = wrap(("Radiotronic needs a 51x19 screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
        for k, s in ipairs(l) do put(2, 1 + k, s, C.paper, C.ink) end
        return
    end
    drawNav()
    PAGES[S.tab]()
    drawStatus()
end

local function present(cx, cy)
    if cx then
        buf.setCursorPos(cx, cy)
        buf.setTextColour(C.cyan)
        buf.setCursorBlink(true)
    end
    buf.setVisible(true)
end

local function render()
    drawAll()
    if S.tab == "console" and S.cursor then present(S.cursor[1], S.cursor[2]) else present() end
end

-- The UI's one event pump: beacons and radio events are handled here, so they
-- keep working while any dialog is open. Modem polling runs in the poller.
local ctrlDown, altGrDown, shiftDown = false, false, false
local function nextEvent()
    local ev = { os.pullEvent() }
    local e = ev[1]
    if e == "timer" and ev[2] == S.beaconTimer then
        if settings.beacon then
            S.beaconN = S.beaconN + 1
            send({ radiotronic = "beacon", n = S.beaconN, call = callsign() }, true)
            S.beaconTimer = os.startTimer(2)
        end
    elseif e == "cee_radio_message" or e == "cee_radio_state" then
        onRadio(ev)
    elseif type(e) == "string" and e:sub(1, 10) == "telephone_" then
        TL.onPhoneEvent(ev)
    elseif e == "comms_relay_call" or e == "comms_relay_end" then
        local name = ev[2]
        for _, ic in ipairs(S.ics) do if ic.name == name and ic.st and ic.st.label ~= "" then name = ic.st.label end end
        addLog({ dir = "sys", text = e == "comms_relay_call"
            and ("%s: CH %s %s <> %s"):format(name, tostring(ev[3]), tostring(ev[4]), tostring(ev[5]))
            or ("%s: CH %s free"):format(name, tostring(ev[3])) })
        S.rescan = true
    elseif e == "timer" and ev[2] == S.tlTimer then
        TL.tick()
        S.tlTimer = os.startTimer(0.2)
    elseif e == "redstone" then
        relaySample(false)
    elseif e == "timer" and A.timers[ev[2]] then
        local fn = A.timers[ev[2]]
        A.timers[ev[2]] = nil
        enqueue(fn)
    elseif e == "timer" and ev[2] == R.timer then
        relaySample(true)
        relayApply()
        R.timer = os.startTimer(RELAY_TICK)
    elseif e == "key" or e == "key_up" then
        local down, k = e == "key", ev[2]
        if k == keys.leftCtrl or k == keys.rightCtrl then ctrlDown = down
        elseif k == keys.rightAlt then altGrDown = down
        elseif k == keys.leftShift or k == keys.rightShift then shiftDown = down end
        S.ctrl = ctrlDown and not altGrDown
    elseif e == "term_resize" then
        W, H = native.getSize()
        buf.reposition(1, 1, W, H)
    end
    return ev
end

---------------------------------------------------------------- splash

local BIG = {
    R = { "1110", "1001", "1110", "1010", "1001" },
    A = { "0110", "1001", "1111", "1001", "1001" },
    D = { "1110", "1001", "1001", "1001", "1110" },
    I = { "111", "010", "010", "010", "111" },
    O = { "0110", "1001", "1001", "1001", "0110" },
    T = { "111", "010", "010", "010", "010" },
    N = { "1001", "1101", "1011", "1001", "1001" },
    C = { "011", "100", "100", "100", "011" },
}
local LOGO = "RADIOTRONIC"
local NOISE = { "\127", "\153", "\149", "\140", "\131", "\143", ":", ".", "\7" }

-- The logo starts as static and tunes in while a needle sweeps the dial and the
-- frequency readout climbs to this station's channel.
local function splash(steps)
    local total = -1
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    local lx = math.max(1, math.floor((W - total) / 2) + 1)
    local px = {}
    local x = lx
    for i = 1, #LOGO do
        local g = BIG[LOGO:sub(i, i)]
        for r, bits in ipairs(g) do
            for c = 1, #bits do px[(r * 100) + (x + c - 1)] = bits:sub(c, c) == "1" end
        end
        x = x + #g[1] + 1
    end
    local top = math.max(1, math.floor((H - 16) / 2) + 1)
    local seed = {}
    for k = 1, 600 do seed[k] = math.random() end
    local dialW = math.min(41, W - 10)
    local dialX = math.floor((W - dialW) / 2) + 1
    local TAG = "Loud and clear!"
    local SPLASH_ANIM, SPLASH_HOLD, SPLASH_MAX = 2.2, 0.5, 3.0
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1

    -- Driven by the clock, not by counting frames: a lost timer can't stall it,
    -- and it is over within SPLASH_MAX seconds whatever happens.
    local t0, skipped, frame, typed, chimed = os.clock(), false, 0, 0, false
    local timer, armed = os.startTimer(0.05), os.clock()
    while true do
        frame = frame + 1
        local el = os.clock() - t0
        local p = skipped and 1 or math.min(1, el / SPLASH_ANIM)
        local tune = math.min(1, p / 0.8)
        typed = math.floor(#TAG * math.max(0, math.min(1, (p - 0.75) / 0.25)) + 0.5)
        local label = steps[1][2]
        for _, st in ipairs(steps) do
            if p >= st[1] then label = st[3] and st[3]() or st[2] end
        end
        buf.setVisible(false)
        buf.setCursorBlink(false)
        fill(1, 1, W, H, C.ink)
        -- Logo through the static.
        for r = 1, 5 do
            for cx = lx, lx + total - 1 do
                local k = ((r * 53 + cx * 7 + frame) % 600) + 1
                local on = px[r * 100 + cx]
                if seed[k] < tune then
                    if on then put(cx, top + r, " ", C.paper, C.cyan) end
                elseif seed[(k * 3) % 600 + 1] < 0.45 * (1 - tune) then
                    put(cx, top + r, NOISE[(k % #NOISE) + 1], seed[k] > 0.5 and C.muted or C.dim, C.ink)
                end
            end
        end
        -- Waves from the mast in the middle of the dial.
        local dy = top + 8
        for i = 0, 3 do
            local wx = math.floor((frame / 2 + i * 3) % 12)
            if wx > 0 then
                put(math.floor(W / 2) - wx, dy - 1, "(", C.cyanDk, C.ink)
                put(math.floor(W / 2) + wx, dy - 1, ")", C.cyanDk, C.ink)
            end
        end
        put(math.floor(W / 2), dy - 1, "\30", C.cyan, C.ink)
        -- Dial with a sweeping needle.
        for i = 0, dialW - 1 do
            put(dialX + i, dy, i % 5 == 0 and "|" or ".", i % 5 == 0 and C.muted or C.dim, C.ink)
        end
        put(dialX + math.floor((dialW - 1) * tune + 0.5), dy, "\25", C.cyan, C.ink)
        centre(dy + 1, ("CH %04d"):format(math.floor(settings.channel * tune + 0.5)), C.cyanLt, C.ink)
        if typed > 0 then centre(dy + 3, fit(TAG:sub(1, typed), #TAG), C.paper, C.ink) end
        fill(barX, dy + 5, barW, 1, C.dim)
        fill(barX, dy + 5, math.floor(barW * p + 0.5), 1, C.cyan)
        centre(dy + 6, label, C.muted, C.ink)
        centre(H, "v" .. VERSION .. " - Built with Claude Code", C.dim, C.ink)
        buf.setVisible(true)
        if el >= SPLASH_MAX or (p >= 1 and el >= SPLASH_ANIM + SPLASH_HOLD) or (skipped and el >= 0.2) then break end
        if typed > 0 and not chimed then chimed = true; sound("done") end

        local ev = nextEvent()
        if ev[1] == "timer" and ev[2] == timer then
            if frame % 6 == 0 and tune < 1 then sound("tick", math.floor(tune * 12)) end
            timer, armed = os.startTimer(0.05), os.clock()
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            skipped = true
        end
        -- A timer can still go missing (a server-thread wait elsewhere); re-arm.
        if os.clock() - armed > 0.25 then timer, armed = os.startTimer(0.05), os.clock() end
    end
end

---------------------------------------------------------------- dialogs

local function box(w, h, title)
    w, h = math.min(w, W - 2), math.min(h, H - 2)
    local x = math.floor((W - w) / 2) + 1
    local y = math.floor((H - h) / 2) + 1
    fill(x + 1, y + 1, w, h, C.dim)
    fill(x, y, w, h, C.paper)
    put(x, y, fit(" " .. title, w), C.ink, C.cyan)
    return x, y, w, h
end

local function drawButtons(buttons, xRight, y, focused)
    local labels, total = {}, 0
    for i, b in ipairs(buttons) do
        labels[i] = (i == focused) and ("[" .. b[1] .. "]") or (" " .. b[1] .. " ")
        total = total + #labels[i] + (i > 1 and 1 or 0)
    end
    local x, hits = xRight - total + 1, {}
    for i, b in ipairs(buttons) do
        put(x, y, labels[i], b[2] and C.ink or C.paper, b[2] and C.cyan or C.panel)
        hits[#hits + 1] = { x1 = x, x2 = x + #labels[i] - 1, y = y, id = i }
        x = x + #labels[i] + 1
    end
    return hits
end

local function hitTest(hits, x, y)
    for _, h in ipairs(hits) do
        local rowOk
        if h.y1 then rowOk = y >= h.y1 and y <= h.y2 else rowOk = h.y == nil or h.y == y end
        if rowOk and x >= h.x1 and x <= h.x2 then return h.id, h end
    end
end

local function ask(title, message, buttons, default)
    buttons = buttons or { { "OK", true } }
    local w = math.min(W - 4, 42)
    local lines = wrap(message, w - 4)
    while #lines > H - 8 do table.remove(lines) end
    local focus = default or 1
    while true do
        drawAll()
        local x, y, bw, bh = box(w, #lines + 5, title)
        for i, l in ipairs(lines) do put(x + 2, y + 1 + i, l, C.ink, C.paper) end
        local hits = drawButtons(buttons, x + bw - 3, y + bh - 2, focus)
        present()
        local ev = nextEvent()
        if ev[1] == "mouse_click" then
            local i = hitTest(hits, ev[3], ev[4])
            if i then return i end
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter or k == keys.space then return focus
            elseif k == keys.backspace then return #buttons
            elseif k == keys.left then focus = math.max(1, focus - 1)
            elseif k == keys.right or k == keys.tab then focus = focus % #buttons + 1 end
        end
    end
end

local function prompt(title, message, value, maxLen)
    value = value or ""
    local w = math.min(W - 4, 40)
    while true do
        drawAll()
        local x, y, bw, bh = box(w, 7, title)
        put(x + 2, y + 2, fit(message, bw - 4), C.ink, C.paper)
        put(x + 2, y + 3, fit(value, bw - 4), C.ink, C.cyanLt)
        local hits = drawButtons({ { "OK", true }, { "Cancel" } }, x + bw - 3, y + bh - 2)
        present(x + 2 + #value, y + 3)
        local ev = nextEvent()
        if ev[1] == "mouse_click" then
            local i = hitTest(hits, ev[3], ev[4])
            if i == 1 then return value elseif i == 2 then return nil end
        elseif ev[1] == "char" or ev[1] == "paste" then
            value = (value .. ev[2]:gsub("%c", "")):sub(1, maxLen or 30)
        elseif ev[1] == "key" then
            if ev[2] == keys.enter or ev[2] == keys.numPadEnter then return value
            elseif ev[2] == keys.backspace then value = value:sub(1, -2) end
        end
    end
end

local function dropdown(x, y, items)
    local w = 0
    for _, it in ipairs(items) do w = math.max(w, #it[1] + (it[2] and #it[2] + 3 or 0)) end
    w = w + 2
    x = math.max(1, math.min(x, W - w))
    local cur = 1
    while true do
        drawAll()
        fill(x + 1, y + 1, w, #items, C.dim)
        for i, it in ipairs(items) do
            local sel = i == cur
            local hint = it[2] or ""
            put(x, y + i - 1, fit(" " .. it[1], w - #hint - 1) .. hint .. " ", C.ink, sel and C.cyan or C.paper)
        end
        present()
        local ev = nextEvent()
        if ev[1] == "mouse_click" then
            local i = ev[4] - y + 1
            if ev[3] >= x and ev[3] < x + w and items[i] then return i end
            return nil
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.up then cur = (cur - 2) % #items + 1
            elseif k == keys.down then cur = cur % #items + 1
            elseif k == keys.enter or k == keys.numPadEnter then return cur
            elseif k == keys.backspace or k == keys.left then return nil end
        end
    end
end

---------------------------------------------------------------- tuning

-- Channel and RF level for the selected modem; the channel can go to every modem
-- at once, since sender and receiver must match.
local function tune()
    local st = S.stations[S.sel]
    if not st then setStatus("No modem to tune.", "error"); return end
    local s = st.s or {}
    local o = { ch = s.ch or settings.channel, lvl = s.lvl or settings.level, all = true }
    local focus, typing = 1, nil
    local w = math.min(W - 2, 45)
    while true do
        drawAll()
        local x, y, bw, bh = box(w, 13, "Tune " .. (s.role == "tx" and "TX" or "RX") .. " modem on " .. st.where)
        local hits = {}
        local function row(i, label, value, ry)
            local foc = focus == i
            put(x + 1, ry, fit(" " .. label, 12), foc and C.ink or C.ink, foc and C.cyan or C.paper)
            local vx = x + 14
            local cells = { { "<<", -100 }, { "<", -1 }, { centreIn(value, 9), 0 }, { ">", 1 }, { ">>", 100 } }
            if i == 2 then cells[1][2], cells[5][2] = -8, 8 end
            if i == 3 then cells = { { centreIn(value, 9), 0 } } end
            for _, c in ipairs(cells) do
                local isVal = c[2] == 0
                put(vx, ry, " " .. c[1] .. " ", isVal and C.ink or C.paper, isVal and C.cyanLt or C.cyanDk)
                hits[#hits + 1] = { x1 = vx, x2 = vx + #c[1] + 1, y = ry, id = { i, c[2] } }
                vx = vx + #c[1] + 3
            end
        end
        row(1, "Channel", typing and (typing .. "_") or tostring(o.ch), y + 2)
        row(2, "RF level", o.lvl .. " / " .. MAX_LEVEL, y + 4)
        row(3, "Channel to", o.all and "all" or "only this", y + 6)
        local info
        if s.role == "tx" then
            info = ("Reach %d blocks (%d above y=96 max), RF %dW."):format(math.floor(rangeFor(o.lvl, 64)),
                math.floor(rangeFor(o.lvl, WORLD_TOP)), math.floor(wattsFor(o.lvl)))
        else
            info = o.lvl > 0 and "A receiver only needs level 1 or more to decode." or "Level 0: this receiver will hear nothing."
        end
        local l = wrap(info, bw - 4)
        for i = 1, math.min(2, #l) do put(x + 2, y + 7 + i, l[i], C.cyanDk, C.paper) end
        local bhits = drawButtons({ { "Apply", true }, { "Cancel" } }, x + bw - 3, y + bh - 2)
        present()
        local ev = nextEvent()
        local function nudge(i, d)
            if i == 1 then o.ch = math.max(0, math.min(MAX_CHANNEL, o.ch + d)); typing = nil
            elseif i == 2 then o.lvl = math.max(0, math.min(MAX_LEVEL, o.lvl + d))
            elseif i == 3 then o.all = not o.all end
        end
        local apply = false
        if ev[1] == "mouse_click" then
            local b = hitTest(bhits, ev[3], ev[4])
            if b == 1 then apply = true elseif b == 2 then return end
            local id = hitTest(hits, ev[3], ev[4])
            if id then focus = id[1]; if id[2] ~= 0 or id[1] == 3 then nudge(id[1], id[2]) end end
        elseif ev[1] == "mouse_scroll" then
            nudge(focus, -ev[2])
        elseif ev[1] == "char" then
            if focus == 1 and ev[2]:match("%d") then
                typing = ((typing or "") .. ev[2]):sub(1, 4)
                o.ch = math.min(MAX_CHANNEL, tonumber(typing))
            end
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter then apply = true
            elseif k == keys.backspace then
                if typing then typing = typing:sub(1, -2); o.ch = tonumber(typing) or 0; if typing == "" then typing = nil end
                else return end
            elseif k == keys.up then focus = (focus - 2) % 3 + 1; typing = nil
            elseif k == keys.down or k == keys.tab then focus = focus % 3 + 1; typing = nil
            elseif k == keys.left then nudge(focus, shiftDown and -10 or -1)
            elseif k == keys.right or k == keys.space then nudge(focus, shiftDown and 10 or 1) end
        end
        if apply then
            local targets = o.all and S.stations or { st }
            settings.channel, settings.level = o.ch, o.lvl
            saveSettings()
            setStatus("Tuning...")
            enqueue(function()
                local errs, done = {}, 0
                for _, t in ipairs(targets) do
                    local _, err = call(t.h, "setChannel", o.ch)
                    if err then errs[#errs + 1] = t.where .. ": " .. tostring(err) else done = done + 1 end
                    if t.s then t.s.ch = call(t.h, "getChannel") or t.s.ch end
                end
                local _, err = call(st.h, "setLevel", o.lvl)
                if err then errs[#errs + 1] = "level: " .. tostring(err) end
                if st.s then st.s.lvl = call(st.h, "getLevel") or st.s.lvl end
                if #errs > 0 then
                    setStatus((errs[1]:gsub("needs >= 110V the right way round", "needs 110V+")), "error"); sound("error")
                else
                    setStatus(("Channel %d on %d modem%s, level %d on %s."):format(o.ch, done, done == 1 and "" or "s", o.lvl, st.where))
                    sound("done")
                end
                S.rescan = true
            end)
            return
        end
    end
end

---------------------------------------------------------------- page: relay

local RTW, RTH = 8, 4
local RS_NET = { top = { 1, 0 }, right = { 0, 1 }, front = { 1, 1 }, left = { 2, 1 }, back = { 3, 1 }, bottom = { 1, 2 } }
local RS_MOVE = {
    top = { down = "front", left = "right", right = "left" },
    bottom = { up = "front", left = "right", right = "left" },
    right = { up = "top", down = "bottom", left = "back", right = "front" },
    front = { up = "top", down = "bottom", left = "right", right = "left" },
    left = { up = "top", down = "bottom", left = "front", right = "back" },
    back = { up = "top", down = "bottom", left = "left", right = "right" },
}
S.relaySel = "front"

local function relayOrigin() return math.floor((W - (RTW * 4 + 3)) / 2) + 1, 3 end

local function relayTilePos(sd)
    local x0, y0 = relayOrigin()
    return x0 + RS_NET[sd][1] * (RTW + 1), y0 + RS_NET[sd][2] * (RTH + 1)
end

local function bitCount(m)
    local n = 0
    while m > 0 do n = n + m % 2; m = math.floor(m / 2) end
    return n
end

local function lvl(a, b)
    local t = ("%02d"):format(a or 0)
    local n = bitCount(b or 0)
    if n > 0 then t = t .. "+" .. (n > 9 and "*" or n) end
    return t
end

local function fromName(id) return id == 0 and "any station" or stationName(id) end

local function describeFace(sd)
    local f = relayFaces()[sd]
    if f.mode == "send" then
        return ("Reads this face and sends it as link %d."):format(f.link)
    elseif f.mode == "recv" then
        local t = ("Copies link %d from %s onto this face; on loss it %s."):format(f.link, fromName(f.from),
            f.lost == "hold" and "holds the last value" or "drops to 0")
        local src = R.src[sd]
        if R.live[sd] and src then
            -- face is optional: scripts that publish "rsr" themselves may leave it out
            local where = type(src.face) == "string" and RS_NAME[src.face]
            t = t .. " Now: " .. (where and (where .. " face of ") or "") .. stationName(src.id) .. "."
        end
        return t
    end
    return "Not relayed. Click to send or receive here."
end

local function drawRelayTile(sd)
    local x, y = relayTilePos(sd)
    local f = relayFaces()[sd]
    local sel = S.relaySel == sd
    local inOn = (R.inA[sd] or 0) > 0 or (R.inB[sd] or 0) > 0
    local o = R.out[sd]
    local outOn = o and (o.a > 0 or o.b > 0)
    put(x, y, centreIn(RS_NAME[sd], RTW), C.ink, sel and C.cyan or C.muted)
    local tag = f.mode == "send" and ("SEND L" .. f.link) or (f.mode == "recv" and ("RECV L" .. f.link) or "idle")
    put(x, y + 1, centreIn(tag, RTW), f.mode == "idle" and C.muted or C.paper, C.panel)
    if f.mode == "recv" then
        local live = R.live[sd]
        local word = live and "\7 live" or (R.out[sd] and f.lost == "hold" and "- held" or "- lost")
        if not settings.relay.on then word = "- off" end
        put(x, y + 2, fit(" " .. word, RTW), live and C.cyan or C.muted, C.panel)
    else
        put(x, y + 2, fit(" in " .. lvl(R.inA[sd], R.inB[sd]), RTW), inOn and C.paper or C.muted, C.panel)
    end
    put(x, y + 3, fit("out " .. lvl(o and o.a, o and o.b), RTW), outOn and C.ink or C.muted, outOn and C.cyan or C.panel)
    S.hits[#S.hits + 1] = { x1 = x, x2 = x + RTW - 1, y1 = y, y2 = y + RTH - 1, id = "rface", side = sd }
end

local function drawRelay()
    local x0, y0 = relayOrigin()
    for _, sd in ipairs(RS_SIDES) do drawRelayTile(sd) end
    local rx = x0 + 2 * (RTW + 1)
    local rw = W - rx
    local by = y0 + 2 * (RTH + 1)
    -- Top right: the selected face.
    local sd = S.relaySel
    local f = relayFaces()[sd]
    put(rx, y0, fit(RS_NAME[sd] .. " - " .. ({ idle = "Idle", send = "Send", recv = "Receive" })[f.mode], rw), C.cyan, C.ink)
    local lines = wrap(describeFace(sd), rw)
    if #lines > 3 then lines[3] = lines[3]:sub(1, rw - 3) .. "..." end
    for k = 1, 3 do put(rx, y0 + k, fit(lines[k] or "", rw), C.paper, C.ink) end
    -- Bottom right: the relay as a whole.
    local tx = txStation()
    local sending = false
    for _, s2 in ipairs(RS_SIDES) do if relayFaces()[s2].mode == "send" then sending = true end end
    local head = settings.relay.on and "RELAY ON" or "RELAY OFF"
    if settings.relay.on and sending then head = head .. (tx and (" - TX " .. tx.where) or " - no TX!") end
    put(rx, by, fit(head, rw), settings.relay.on and C.cyan or C.muted, C.ink)
    put(rx, by + 1, fit(("Sent %d, heard %d updates"):format(R.sent, R.got), rw), C.paper, C.ink)
    local note = R.err or (R.viaTransmit and "Publish is off: using messages.") or "Seen facing the screen."
    local nl = wrap(note, rw)
    put(rx, by + 2, fit(nl[1] or "", rw), R.err and C.cyanLt or C.muted, C.ink)
    put(rx, by + 3, fit(nl[2] or "", rw), R.err and C.cyanLt or C.muted, C.ink)
    -- Left corners.
    local lw = x0 - 2
    if lw >= 6 then
        put(1, y0, fit(" Pulse", lw), C.cyan, C.ink)
        put(1, y0 + 1, fit(" Relay", lw), C.cyan, C.ink)
        local nIn, nOut = 0, 0
        for _, s2 in ipairs(RS_SIDES) do
            local m = relayFaces()[s2].mode
            if m == "send" then nIn = nIn + 1 elseif m == "recv" then nOut = nOut + 1 end
        end
        put(1, by, fit(" " .. nIn .. " send", lw), C.paper, C.ink)
        put(1, by + 1, fit(" " .. nOut .. " recv", lw), C.paper, C.ink)
    end
    -- Buttons.
    local bx = button(2, H - 1, settings.relay.on and "Relay ON" or "Relay OFF", "relayonoff", settings.relay.on)
    bx = button(bx, H - 1, "Send all", "relaysendall")
    bx = button(bx, H - 1, "Receive all", "relayrecvall")
    button(bx, H - 1, "Clear", "relayclear")
end
PAGES.relay = drawRelay

-- Small cycle-field form: fields are { key, label, opts = { {value, text}, ... }, num }.
local function cycleForm(title, o, fieldsFor, summary)
    local focus, typing = 1, nil
    local w = math.min(W - 2, 45)
    while true do
        local fields = fieldsFor(o)
        focus = math.max(1, math.min(focus, #fields))
        drawAll()
        local x, y, bw, bh = box(w, #fields * 2 + 6, title)
        local hits = {}
        for i, f in ipairs(fields) do
            local fy = y + i * 2
            local foc = i == focus
            put(x + 1, fy, fit(" " .. f.label, 14), C.ink, foc and C.cyan or C.paper)
            local cur = "?"
            for _, op in ipairs(f.opts) do if op[1] == o[f.key] then cur = op[2] end end
            if foc and typing and f.num then cur = typing .. "_" end
            local vx = x + 16
            put(vx, fy, " \17 ", C.paper, C.cyanDk)
            put(vx + 3, fy, centreIn(cur, 21):sub(1, 21), C.ink, C.cyanLt)
            put(vx + 24, fy, " \16 ", C.paper, C.cyanDk)
            hits[#hits + 1] = { x1 = vx, x2 = vx + 2, y = fy, id = { i, -1 } }
            hits[#hits + 1] = { x1 = vx + 3, x2 = vx + 26, y = fy, id = { i, 1 } }
            hits[#hits + 1] = { x1 = x + 1, x2 = x + 14, y = fy, id = { i, 0 } }
        end
        local sm = wrap(summary(o), bw - 4)
        for i = 1, math.min(2, #sm) do put(x + 2, y + #fields * 2 + 1 + i, sm[i], C.cyanDk, C.paper) end
        local bhits = drawButtons({ { "Save", true }, { "Cancel" } }, x + bw - 3, y + bh - 1)
        present()
        local ev = nextEvent()
        local f = fields[focus]
        local function step(fl, dir)
            local idx = 1
            for k, op in ipairs(fl.opts) do if op[1] == o[fl.key] then idx = k end end
            if fl.num then idx = math.max(1, math.min(#fl.opts, idx + dir)) else idx = (idx - 1 + dir) % #fl.opts + 1 end
            o[fl.key] = fl.opts[idx][1]
            typing = nil
        end
        if ev[1] == "mouse_click" then
            local b = hitTest(bhits, ev[3], ev[4])
            if b == 1 then return o elseif b == 2 then return nil end
            local id = hitTest(hits, ev[3], ev[4])
            if id then focus = id[1]; typing = nil; if id[2] ~= 0 then step(fields[id[1]], id[2]) end end
        elseif ev[1] == "mouse_scroll" then
            if f then step(f, -ev[2]) end
        elseif ev[1] == "char" and f and f.num and ev[2]:match("%d") then
            typing = ((typing or "") .. ev[2]):sub(1, 2)
            local v = tonumber(typing)
            for _, op in ipairs(f.opts) do if op[1] == v then o[f.key] = v end end
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter then return o
            elseif k == keys.backspace then
                if typing then typing = typing:sub(1, -2); if typing == "" then typing = nil end else return nil end
            elseif k == keys.up then focus = (focus - 2) % #fields + 1; typing = nil
            elseif k == keys.down or k == keys.tab then focus = focus % #fields + 1; typing = nil
            elseif k == keys.left and f then step(f, -1)
            elseif (k == keys.right or k == keys.space) and f then step(f, 1) end
        end
    end
end

local LINK_OPTS = {}
for i = 1, 99 do LINK_OPTS[i] = { i, "link " .. i } end

local function fromOpts()
    local ids, seen = {}, {}
    for id in pairs(settings.names) do local n = tonumber(id); if n and not seen[n] then seen[n] = true; ids[#ids + 1] = n end end
    for id in pairs(R.heard) do if not seen[id] then seen[id] = true; ids[#ids + 1] = id end end
    table.sort(ids)
    local t = { { 0, "any station" } }
    for _, id in ipairs(ids) do t[#t + 1] = { id, stationName(id) } end
    return t
end

-- batch = true leaves saving and sending to the caller (presets change six faces).
local function setFace(sd, f, batch)
    relayFaces()[sd] = f
    if f.mode ~= "recv" then R.live[sd], R.src[sd] = nil, nil end
    if batch then return end
    saveSettings()
    R.lastSig = nil          -- send the new picture at once
    relaySample(false)
    relayApply()
end

local function editFace(sd, mode)
    local f = {}
    for k, v in pairs(relayFaces()[sd]) do f[k] = v end
    f.mode = mode
    local o = cycleForm(RS_NAME[sd] .. " \26 " .. (mode == "send" and "SEND" or "RECEIVE"), f, function(cur)
        if cur.mode == "send" then
            return { { key = "link", label = "Send as", opts = LINK_OPTS, num = true } }
        end
        local fo = fromOpts()
        local ok = false
        for _, op in ipairs(fo) do if op[1] == cur.from then ok = true end end
        if not ok then fo[#fo + 1] = { cur.from, stationName(cur.from) } end
        return {
            { key = "link", label = "Receive", opts = LINK_OPTS, num = true },
            { key = "from", label = "From", opts = fo },
            { key = "lost", label = "On loss", opts = { { "drop", "drop to 0" }, { "hold", "hold last value" } } },
        }
    end, function(cur)
        if cur.mode == "send" then
            return ("Stations receiving link %d will copy this face's strength and colours."):format(cur.link)
        end
        return ("Link %d from %s comes out of %s. Same link on several senders: strongest wins."):format(cur.link,
            fromName(cur.from), RS_NAME[sd])
    end)
    if o then
        setFace(sd, o)
        setStatus(RS_NAME[sd] .. ": " .. describeFace(sd))
    end
end

local function relayFaceMenu(sd)
    S.relaySel = sd
    local x, y = relayTilePos(sd)
    local cur = relayFaces()[sd].mode
    local i = dropdown(x + RTW + 1, y, {
        { "Idle", cur == "idle" and "\7" or "" },
        { "Send", cur == "send" and "\7" or "" },
        { "Receive", cur == "recv" and "\7" or "" },
    })
    if i == 1 then
        local f = relayFaces()[sd]
        setFace(sd, { mode = "idle", link = f.link, from = f.from, lost = f.lost })
        setStatus(RS_NAME[sd] .. " is no longer relayed.")
    elseif i == 2 then editFace(sd, "send")
    elseif i == 3 then editFace(sd, "recv") end
end

local function relayPreset(mode)
    local word = mode == "send" and "send" or (mode == "recv" and "receive" or "idle")
    local msg = mode == "idle" and "Set all six faces to Idle?" or
        ("Set all six faces to %s, TOP = link 1 ... BACK = link 6? A station that sends all and one that receives all mirror each other face for face."):format(word)
    if ask("Relay preset", msg, { { "OK", true }, { "Cancel" } }) ~= 1 then return end
    for _, sd in ipairs(RS_SIDES) do
        local f = relayFaces()[sd]
        setFace(sd, { mode = mode, link = mode == "idle" and f.link or RS_MIRROR[sd], from = f.from, lost = f.lost }, true)
    end
    saveSettings()
    R.lastSig = nil
    relaySample(false)
    relayApply()
    setStatus(mode == "idle" and "All faces idle." or ("All faces %s links 1-6 (TOP=1 BOTTOM=2 LEFT=3 RIGHT=4 FRONT=5 BACK=6)."):format(mode == "send" and "send" or "receive"))
end

local function relayToggle()
    settings.relay.on = not settings.relay.on
    saveSettings()
    if settings.relay.on then R.lastSig = nil; relaySample(false); relayApply(); setStatus("Relay on.")
    else relayClear(); relayApply(); setStatus("Relay off: receive faces are dark, nothing is sent.") end
end

---------------------------------------------------------------- page: automatic operations

S.autoSel, S.autoScroll = 1, 0

local function actionName(kind)
    for _, a in ipairs(AUTO_ACTIONS) do if a[1] == kind then return a[2] end end
    return kind
end

local function matchShort(r)
    if r.match == "any" then return "any message" end
    local list = terms(r.words)
    for i, t in ipairs(list) do list[i] = '"' .. t .. '"' end
    local q = #list > 0 and table.concat(list, "+") or '""'
    return (r.match == "exact" and "=" or (r.match == "start" and "^" or "")) .. q
end

local function fromShort(r)
    if r.from == "any" then return "any" end
    if r.from == "label" then return r.fromLabel ~= "" and r.fromLabel or "?" end
    return stationName(tonumber(r.from:sub(4)))
end

local function actionShort(r)
    local k = r.kind
    if k == "print" then return "print " .. r.text
    elseif k == "redstone" then return ("%s %d %s"):format(RS_NAME[r.side], r.level, r.how == "pulse" and secs(r.secs) or r.how)
    elseif k == "bundled" then
        local name = "?"
        for _, cn in ipairs(COLOUR_NAMES) do if cn[1] == r.colour then name = cn[2] end end
        return ("%s %s %s"):format(RS_NAME[r.side], name, r.how)
    elseif k == "signal" then return ("pin %d %d %s"):format(r.pin, r.level, r.how == "pulse" and secs(r.secs) or r.how)
    elseif k == "monitor" then return "monitor " .. r.text
    elseif k == "sound" then return "sound " .. r.sound
    elseif k == "reply" then return "reply " .. r.text
    elseif k == "log" then return "log " .. r.text
    elseif k == "run" then return "run " .. r.text
    end
    return k
end

local function describeRule(r)
    local cond
    if r.match == "any" then cond = "any message arrives"
    else
        local list = terms(r.words)
        for i, t in ipairs(list) do list[i] = '"' .. t .. '"' end
        local q = table.concat(list, " and ")
        cond = "a message " .. (r.match == "exact" and "is exactly " or (r.match == "start" and "starts with " or "has ")) ..
            (q ~= "" and q or "(no words yet)")
    end
    local who = r.from == "any" and "any station" or (r.from == "label" and ('a station called "' .. r.fromLabel .. '"') or fromShort(r))
    local act
    local k = r.kind
    if k == "print" then act = ("print \"%s\" on %s"):format(r.text, r.printers == "first" and "the first printer" or "every printer")
    elseif k == "redstone" then
        act = ("%s strength %d on %s%s"):format(r.how == "toggle" and "toggle" or "output", r.level, RS_NAME[r.side],
            r.how == "pulse" and (" for " .. secs(r.secs)) or (r.how == "set" and " (stays)" or ""))
    elseif k == "bundled" then act = "turn bundled " .. actionShort(r)
    elseif k == "signal" then act = ("drive C:EE signal pin %d at %d%s"):format(r.pin, r.level, r.how == "pulse" and (" for " .. secs(r.secs)) or "")
    elseif k == "monitor" then act = ("show \"%s\" on the monitors"):format(r.text)
    elseif k == "sound" then act = ("play %s (pitch %d)"):format(r.sound, r.pitch)
    elseif k == "reply" then act = ("reply \"%s\" over the radio"):format(r.text)
    elseif k == "log" then act = ("append \"%s\" to /%s"):format(r.text, AUTO_LOG_FILE)
    elseif k == "run" then act = ("run the program \"%s\""):format(r.text)
    elseif k == "shutdown" then act = "SHUT THIS COMPUTER DOWN"
    elseif k == "reboot" then act = "REBOOT THIS COMPUTER" end
    return ("IF %s from %s THEN %s."):format(cond, who, act)
end

local function drawAuto()
    local top = 3
    local rules = settings.auto.rules
    put(2, top, "AUTOMATIC OPERATIONS", C.cyan, C.ink)
    button(W - 18, top, settings.auto.on and "Listener: ON " or "Listener: OFF", "autoonoff", settings.auto.on)
    put(2, top + 1, fit(settings.auto.on and "Rules run on every message the Console receives." or
        "Off: messages are only shown, no rule runs.", W - 2), C.muted, C.ink)
    local listTop, rows = top + 2, 9
    if S.autoSel > #rules then S.autoSel = #rules end
    if S.autoSel < 1 then S.autoSel = 1 end
    if S.autoSel <= S.autoScroll then S.autoScroll = S.autoSel - 1 end
    if S.autoSel > S.autoScroll + rows then S.autoScroll = S.autoSel - rows end
    for i = 1, rows do
        local n = S.autoScroll + i
        local r = rules[n]
        local y = listTop + i - 1
        if r then
            local sel = n == S.autoSel
            local line = ("%2d %s IF %s | %s -> %s"):format(n, r.on and "\7" or "o", matchShort(r), fromShort(r), actionShort(r))
            put(1, y, fit(line, W), sel and C.ink or (r.on and C.paper or C.muted), sel and C.cyan or C.ink)
            S.hits[#S.hits + 1] = { x1 = 1, x2 = W, y = y, id = "autosel", i = n }
        end
    end
    if #rules == 0 then
        put(3, listTop + 1, "No rules yet. New makes one, e.g.:", C.muted, C.ink)
        put(3, listTop + 2, 'IF "drawbridge" + "open" from any THEN BACK 14', C.cyanDk, C.ink)
        put(3, listTop + 3, 'IF exactly "Kill" from #3 THEN shut down', C.cyanDk, C.ink)
    end
    local r = rules[S.autoSel]
    local dy = listTop + rows
    fill(1, dy, W, 1, C.ink)
    if r then
        local l = wrap(describeRule(r), W - 2)
        for i = 1, 2 do put(2, dy + i - 1, fit(l[i] or "", W - 2), C.cyanLt, C.ink) end
    end
    local last = A.last and ("Last: rule %d at %s - %s"):format(A.last.rule, A.last.t, A.last.report) or
        ("Fired %d time%s."):format(A.fired, A.fired == 1 and "" or "s")
    put(2, H - 2, fit(last, W - 2), C.muted, C.ink)
    local bx = button(1, H - 1, "New", "autonew", true)
    bx = button(bx, H - 1, "Edit", "autoedit")
    bx = button(bx, H - 1, "Delete", "autodel")
    bx = button(bx, H - 1, r and r.on and "Disable" or "Enable", "autotoggle")
    bx = button(bx, H - 1, "Test", "autotest")
    bx = button(bx, H - 1, "\24", "autoup")
    button(bx, H - 1, "\25", "autodown")
end
PAGES.auto = drawAuto

-- One-row-per-field form with cycle, number and text fields.
-- Fields: { key, label, opts = { {value, text} } [, num] } or { key, label, text = true, max }.
local function lineForm(title, o, fieldsFor, summary)
    local focus = 1
    local w = math.min(W, 51)
    while true do
        local fields = fieldsFor(o)
        focus = math.max(1, math.min(focus, #fields))
        drawAll()
        local x, y, bw, bh = box(w, #fields + 6, title)
        local hits, cx, cy = {}, nil, nil
        local vx, vw = x + 13, bw - 15
        for i, f in ipairs(fields) do
            local fy = y + i
            local foc = i == focus
            put(x + 1, fy, fit(" " .. f.label, 11), C.ink, foc and C.cyan or C.paper)
            if f.text then
                local t = o[f.key]
                local shown = #t > vw - 1 and t:sub(-(vw - 1)) or t
                put(vx, fy, fit(shown, vw), C.ink, foc and C.cyanLt or C.paper)
                if foc then cx, cy = vx + #shown, fy end
                hits[#hits + 1] = { x1 = vx, x2 = vx + vw - 1, y = fy, id = { i, 0 } }
            else
                local cur = "?"
                for _, op in ipairs(f.opts) do if op[1] == o[f.key] then cur = op[2] end end
                put(vx, fy, "\17", C.cyanDk, C.paper)
                put(vx + 1, fy, centreIn(cur, vw - 2), C.ink, foc and C.cyanLt or C.paper)
                put(vx + vw - 1, fy, "\16", C.cyanDk, C.paper)
                hits[#hits + 1] = { x1 = vx, x2 = vx, y = fy, id = { i, -1 } }
                hits[#hits + 1] = { x1 = vx + 1, x2 = vx + vw - 1, y = fy, id = { i, 1 } }
            end
            hits[#hits + 1] = { x1 = x + 1, x2 = x + 11, y = fy, id = { i, 0 } }
        end
        local f = fields[focus]
        local sm = wrap((f and f.text and f.hint) or summary(o), bw - 4)
        for i = 1, math.min(3, #sm) do put(x + 2, y + #fields + 1 + i, fit(sm[i], bw - 4), C.cyanDk, C.paper) end
        local bhits = drawButtons({ { "Save", true }, { "Cancel" } }, x + bw - 2, y + bh - 1)
        present(cx, cy)
        local ev = nextEvent()
        local function step(fl, dir)
            local idx = 1
            for k, op in ipairs(fl.opts) do if op[1] == o[fl.key] then idx = k end end
            if fl.num then idx = math.max(1, math.min(#fl.opts, idx + dir)) else idx = (idx - 1 + dir) % #fl.opts + 1 end
            o[fl.key] = fl.opts[idx][1]
        end
        if ev[1] == "mouse_click" then
            local b = hitTest(bhits, ev[3], ev[4])
            if b == 1 then return o elseif b == 2 then return nil end
            local id = hitTest(hits, ev[3], ev[4])
            if id then focus = id[1]; if id[2] ~= 0 and not fields[id[1]].text then step(fields[id[1]], id[2]) end end
        elseif ev[1] == "mouse_scroll" then
            if f and not f.text then step(f, -ev[2]) end
        elseif (ev[1] == "char" or ev[1] == "paste") and f and f.text then
            o[f.key] = (o[f.key] .. ev[2]:gsub("%c", "")):sub(1, f.max or 200)
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter then return o
            elseif k == keys.up then focus = (focus - 2) % #fields + 1
            elseif k == keys.down or k == keys.tab then focus = focus % #fields + 1
            elseif f and f.text then
                if k == keys.backspace then o[f.key] = o[f.key]:sub(1, -2) end
            elseif k == keys.backspace then return nil
            elseif k == keys.left and f then step(f, -1)
            elseif (k == keys.right or k == keys.space) and f then step(f, 1) end
        end
    end
end

local SIDE_OPTS = {}
for _, sd in ipairs({ "top", "bottom", "left", "right", "front", "back" }) do SIDE_OPTS[#SIDE_OPTS + 1] = { sd, RS_NAME[sd] } end
local LEVEL_OPTS, PIN_OPTS, PITCH_OPTS = {}, {}, {}
for i = 0, 15 do LEVEL_OPTS[#LEVEL_OPTS + 1] = { i, tostring(i) } end
for i = 1, 9 do PIN_OPTS[#PIN_OPTS + 1] = { i, "pin " .. i } end
for i = 0, 24 do PITCH_OPTS[#PITCH_OPTS + 1] = { i, tostring(i) } end
local SECS_OPTS = {}
for _, v in ipairs({ 0.1, 0.2, 0.5, 1, 2, 3, 5, 10, 15, 30, 60, 120, 300 }) do SECS_OPTS[#SECS_OPTS + 1] = { v, secs(v) } end
local COLOUR_OPTS, SOUND_OPTS = {}, {}
for _, cn in ipairs(COLOUR_NAMES) do COLOUR_OPTS[#COLOUR_OPTS + 1] = { cn[1], cn[2] } end
for _, n in ipairs(INSTRUMENTS) do SOUND_OPTS[#SOUND_OPTS + 1] = { n, n } end
local TEXT_HINT = "Placeholders: {msg} whole message, {rest} message minus the matched words, {from} sender, {id}, {time}, {day}, {ch}."

local function stationOpts()
    local t = { { "any", "any station" } }
    local ids, seen = {}, {}
    for id in pairs(settings.names) do local n = tonumber(id); if n and not seen[n] then seen[n] = true; ids[#ids + 1] = n end end
    for id in pairs(R.heard) do if not seen[id] then seen[id] = true; ids[#ids + 1] = id end end
    table.sort(ids)
    for _, id in ipairs(ids) do t[#t + 1] = { "id:" .. id, stationName(id) } end
    t[#t + 1] = { "label", "label is..." }
    return t
end

local function editRule(rule, isNew)
    local o = {}
    for k, v in pairs(rule) do o[k] = v end
    local ACTION_OPTS = {}
    for _, a in ipairs(AUTO_ACTIONS) do ACTION_OPTS[#ACTION_OPTS + 1] = { a[1], a[2] } end
    local result = lineForm(isNew and "New rule" or "Edit rule", o, function(e)
        local f = { { key = "match", label = "IF message", opts = AUTO_MATCH } }
        if e.match ~= "any" then
            f[#f + 1] = { key = "words", label = "  words", text = true, max = 120,
                hint = 'Words to look for, joined with +: drawbridge + open. Single words match whole words; "two words" match as a phrase.' }
            f[#f + 1] = { key = "case", label = "  case", opts = { { false, "ignore case" }, { true, "match case" } } }
        end
        local so = stationOpts()
        local known = false
        for _, op in ipairs(so) do if op[1] == e.from then known = true end end
        if not known then table.insert(so, #so, { e.from, fromShort(e) }) end
        f[#f + 1] = { key = "from", label = "FROM", opts = so }
        if e.from == "label" then
            f[#f + 1] = { key = "fromLabel", label = "  label", text = true, max = LABEL_MAX,
                hint = "The sender's station label (callsign), any case." }
        end
        f[#f + 1] = { key = "kind", label = "THEN", opts = ACTION_OPTS }
        local k = e.kind
        if k == "print" or k == "monitor" or k == "reply" or k == "log" then
            f[#f + 1] = { key = "text", label = "  text", text = true, max = 200, hint = TEXT_HINT }
            if k == "print" then f[#f + 1] = { key = "printers", label = "  printers", opts = { { "all", "every printer" }, { "first", "first printer only" } } } end
        elseif k == "run" then
            f[#f + 1] = { key = "text", label = "  program", text = true, max = 200,
                hint = "A shell command, e.g. door open. " .. TEXT_HINT }
        elseif k == "redstone" or k == "signal" then
            if k == "redstone" then f[#f + 1] = { key = "side", label = "  face", opts = SIDE_OPTS }
            else f[#f + 1] = { key = "pin", label = "  pin", opts = PIN_OPTS, num = true } end
            f[#f + 1] = { key = "level", label = "  strength", opts = LEVEL_OPTS, num = true }
            f[#f + 1] = { key = "how", label = "  how", opts = { { "set", "set (stays)" }, { "pulse", "pulse" }, { "toggle", "toggle on/off" } } }
            if e.how ~= "set" and e.how ~= "pulse" and e.how ~= "toggle" then e.how = "set" end
            if e.how == "pulse" then f[#f + 1] = { key = "secs", label = "  for", opts = SECS_OPTS, num = true } end
        elseif k == "bundled" then
            f[#f + 1] = { key = "side", label = "  face", opts = SIDE_OPTS }
            f[#f + 1] = { key = "colour", label = "  colour", opts = COLOUR_OPTS }
            f[#f + 1] = { key = "how", label = "  how", opts = { { "on", "on" }, { "off", "off" }, { "pulse", "pulse" }, { "toggle", "toggle" } } }
            if e.how ~= "on" and e.how ~= "off" and e.how ~= "pulse" and e.how ~= "toggle" then e.how = "on" end
            if e.how == "pulse" then f[#f + 1] = { key = "secs", label = "  for", opts = SECS_OPTS, num = true } end
        elseif k == "sound" then
            f[#f + 1] = { key = "sound", label = "  sound", opts = SOUND_OPTS }
            f[#f + 1] = { key = "pitch", label = "  pitch", opts = PITCH_OPTS, num = true }
        end
        return f
    end, describeRule)
    return result
end

local function autoAction(id)
    local rules = settings.auto.rules
    local r = rules[S.autoSel]
    if id == "autoonoff" then
        settings.auto.on = not settings.auto.on
        saveSettings()
        setStatus(settings.auto.on and "Listener on: rules run on incoming messages." or "Listener off.")
    elseif id == "autonew" then
        local n = editRule(newRule(), true)
        if n then
            rules[#rules + 1] = validRule(n)
            S.autoSel = #rules
            saveSettings()
            setStatus("Rule " .. #rules .. " added." .. (settings.auto.on and "" or " Turn the listener on to run it."))
        end
    elseif id == "autoedit" and r then
        local n = editRule(r, false)
        if n then rules[S.autoSel] = validRule(n); saveSettings(); setStatus("Rule " .. S.autoSel .. " saved.") end
    elseif id == "autodel" and r then
        if ask("Delete rule", "Delete rule " .. S.autoSel .. "? " .. describeRule(r), { { "Delete", true }, { "Cancel" } }, 2) == 1 then
            table.remove(rules, S.autoSel)
            saveSettings()
            setStatus("Rule deleted.")
        end
    elseif id == "autotoggle" and r then
        r.on = not r.on
        saveSettings()
    elseif id == "autoup" and r and S.autoSel > 1 then
        rules[S.autoSel], rules[S.autoSel - 1] = rules[S.autoSel - 1], rules[S.autoSel]
        S.autoSel = S.autoSel - 1
        saveSettings()
    elseif id == "autodown" and r and S.autoSel < #rules then
        rules[S.autoSel], rules[S.autoSel + 1] = rules[S.autoSel + 1], rules[S.autoSel]
        S.autoSel = S.autoSel + 1
        saveSettings()
    elseif id == "autotest" then
        local text = prompt("Test the rules", "Pretend this message arrived (from this station):", "", 120)
        if text and text ~= "" then
            if not settings.auto.on then setStatus("Turn the listener on first - rules only run while it is on.", "error"); return end
            local before = A.fired
            addLog({ dir = "sys", text = "auto test: " .. text })
            autoRun(text, os.getComputerID(), callsign(), nil)
            local n = A.fired - before
            setStatus(n == 0 and "No rule matched that message." or (n .. " rule" .. (n == 1 and "" or "s") .. " fired - see the Console."))
        end
    end
end

---------------------------------------------------------------- input

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then fs.delete(STARTUP); setStatus("Radiotronic won't run at boot."); return end
    if fs.exists("startup") and not fs.isDir("startup") then
        ask("Run at boot", "This computer already has a startup file. Add shell.run(\"" .. shell.getRunningProgram() .. "\") to it yourself.")
        return
    end
    local others = {}
    if fs.isDir("startup") then
        for _, n in ipairs(fs.list("startup")) do if n ~= "radiotronic.lua" then others[#others + 1] = n end end
    end
    if #others > 0 and ask("Run at boot", "Also in /startup: " .. table.concat(others, ", ") ..
        ". Startup programs run one after another, so only the first full-screen app opens.",
        { { "Add anyway", true }, { "Cancel" } }, 2) ~= 1 then return end
    local ok = pcall(function()
        local f = assert(fs.open(STARTUP, "w"))
        f.write(("shell.run(%q)\n"):format("/" .. shell.getRunningProgram()))
        f.close()
    end)
    setStatus(ok and "Radiotronic runs at boot - a relay that answers pings by itself." or "Could not write " .. STARTUP, ok and "info" or "error")
end

local function toggleBeacon()
    settings.beacon = not settings.beacon
    saveSettings()
    if settings.beacon then S.beaconTimer = os.startTimer(0.1); setStatus("Beacon on: transmitting every 2 seconds.")
    else setStatus("Beacon off.") end
end

local function menu(x)
    local i = dropdown(x, 2, {
        { "Station label", callsign():sub(1, 16) },
        { "Show computer numbers", settings.showIds and "[x]" or "[ ]" },
        { "Plain-text console", settings.plainConsole and "[x]" or "[ ]" },
        { "Auto-reply to pings", settings.autoReply and "on" or "off" },
        { "Beacon", settings.beacon and "on" or "off" },
        { "Sound", settings.sound and "on" or "off" },
        { "Run at boot", autostartOn() and "on" or "off" },
        { "Help", "8" },
        { "Quit", "Ctrl+Q" },
    })
    if i == 1 then
        local v = prompt("Station label", "Other consoles show this station as:", settings.callsign, LABEL_MAX)
        if v then
            settings.callsign = v:gsub("%c", "")
            saveSettings()
            -- Announce the new label now if we can send, else once the TX is ready.
            local tx = txStation()
            S.helloSent = tx and tx.s and tx.s.canTx or false
            if S.helloSent then send({ radiotronic = "hello", call = callsign() }, true) end
            setStatus("This station is now \"" .. callsign() .. "\" on the air.")
        end
    elseif i == 2 then
        settings.showIds = not settings.showIds; saveSettings()
    elseif i == 3 then
        settings.plainConsole = not settings.plainConsole; saveSettings()
        setStatus(settings.plainConsole and "Console sends plain text: other programs read it, labels come from the directory."
            or "Console sends labelled messages.")
    elseif i == 4 then settings.autoReply = not settings.autoReply; saveSettings()
    elseif i == 5 then toggleBeacon()
    elseif i == 6 then settings.sound = not settings.sound; saveSettings()
    elseif i == 7 then toggleAutostart()
    elseif i == 8 then S.tab = "help"
    elseif i == 9 then S.quit = true end
end

-- Test-sends on the selected modem when it is a transmitter, else on the TX modem.
local function testSend()
    local st = S.stations[S.sel]
    if not (st and st.s and st.s.role == "tx") then st = txStation() end
    if not st then setStatus("No TX modem to test: see Wiring > Transmitter.", "error"); return end
    setStatus("Sending a test on " .. st.where .. "...")
    enqueue(function()
        local n, err = call(st.h, "transmit", "Radiotronic test from " .. callsign())
        st.s = st.s or {}
        st.s.err = call(st.h, "getLastError") or (n == nil and err) or nil
        st.s.margin = call(st.h, "getLastMargin")
        st.sent = n or 0
        if n and n > 0 then setStatus(("Test heard by %d receiver%s."):format(n, n == 1 and "" or "s")); sound("send")
        else setStatus(explain(st.s.err) or tostring(err or "Nobody heard it."), "error"); sound("error") end
        addLog({ dir = "out", text = "test" .. (n and (" (heard by " .. n .. ")") or " (failed)"), ch = st.s.ch })
    end)
end

local function act(h)
    local id = h.id
    if PAGES[id] then S.tab = id; return end
    if id == "menu" then menu(h.x1)
    elseif id == "sel" then S.sel = h.i
    elseif id == "icswitch" and h.ic and h.ic.st then
        local ic, on = h.ic, not h.ic.st.enabled
        enqueue(function()
            call(ic.h, "setEnabled", on)
            local st = call(ic.h, "getStatus")
            if type(st) == "table" then ic.st = st end
            setStatus(((ic.st.label ~= "" and ic.st.label) or ic.name) .. (on and " switched on." or " switched off."))
        end)
    elseif id == "sub" then S.sub = h.sub
    elseif id == "tune" then tune()
    elseif id == "test" then testSend()
    elseif id == "towiring" then
        S.tab = "wiring"
        local st = S.stations[S.sel]
        if st and st.s then S.sub = st.s.role == "tx" and "tx" or "rx" end
    elseif id == "refresh" then
        if not S.scanning then
            S.scanning, S.rescan = true, true
            setStatus("Scanning the pins for radio modems...")
            os.queueEvent("radiotronic_rescan")
        end
    elseif id == "ping" then ping()
    elseif id == "beacon" then toggleBeacon()
    elseif id == "autoreply" then settings.autoReply = not settings.autoReply; saveSettings()
    elseif id == "toggleids" then settings.showIds = not settings.showIds; saveSettings()
    elseif id == "rface" then relayFaceMenu(h.side)
    elseif id == "relayonoff" then relayToggle()
    elseif id == "relaysendall" then relayPreset("send")
    elseif id == "relayrecvall" then relayPreset("recv")
    elseif id == "relayclear" then relayPreset("idle")
    elseif id == "autosel" then
        if S.autoSel == h.i then autoAction("autoedit") else S.autoSel = h.i end
    elseif type(id) == "string" and id:sub(1, 4) == "auto" and id ~= "autoreply" then autoAction(id)
    elseif id == "phoneline" then
        if not TL.on and not txStation() then
            setStatus("No TX modem: wire a transmitter first (see Wiring).", "error"); sound("error")
        else
            TL.setOn(not TL.on)
            settings.phoneLine = TL.on
            saveSettings()
            setStatus(TL.on and "Phone Line on: far numbers go out over the air." or "Phone Line off.")
        end
    elseif id == "lvlup" then settings.level = math.min(MAX_LEVEL, settings.level + 1); saveSettings()
    elseif id == "lvldown" then settings.level = math.max(1, settings.level - 1); saveSettings() end
end

local TAB_ORDER = { "stations", "wiring", "console", "link", "relay", "auto", "phones", "help" }

local function switchTab(d)
    local i = 1
    for k, t in ipairs(TAB_ORDER) do if t == S.tab then i = k end end
    S.tab = TAB_ORDER[(i - 1 + d) % #TAB_ORDER + 1]
end

local function onKey(k)
    if k == keys.tab then switchTab(shiftDown and -1 or 1); return end
    if S.ctrl and k == keys.q then S.quit = true; return end
    if S.tab == "console" then
        if k == keys.enter or k == keys.numPadEnter then
            if S.input ~= "" then
                local text = S.input
                local tx = txStation()
                local entry = { dir = "out", text = text, ch = tx and tx.s and tx.s.ch }
                addLog(entry)
                local packet = settings.plainConsole and text or { radiotronic = "msg", call = callsign(), text = text }
                send(packet, false, function(n)
                    if not (n and n > 0) then entry.text = text .. " (unheard)" end
                end)
                S.input = ""
            end
        elseif k == keys.backspace then S.input = S.input:sub(1, -2)
        elseif k == keys.pageUp then S.logScroll = S.logScroll + 5
        elseif k == keys.pageDown then S.logScroll = math.max(0, S.logScroll - 5) end
    elseif S.tab == "stations" then
        if k == keys.up then S.sel = math.max(1, S.sel - 1)
        elseif k == keys.down then S.sel = math.min(#S.stations, S.sel + 1)
        elseif k == keys.enter or k == keys.numPadEnter then tune() end
    elseif S.tab == "wiring" then
        local order = { "tx", "rx", "tips" }
        local i = 1
        for n, v in ipairs(order) do if v == S.sub then i = n end end
        if k == keys.left then S.sub = order[math.max(1, i - 1)]
        elseif k == keys.right then S.sub = order[math.min(3, i + 1)] end
    elseif S.tab == "auto" then
        if k == keys.up then S.autoSel = math.max(1, S.autoSel - 1)
        elseif k == keys.down then S.autoSel = math.min(#settings.auto.rules, S.autoSel + 1)
        elseif k == keys.enter or k == keys.numPadEnter then autoAction(#settings.auto.rules > 0 and "autoedit" or "autonew")
        elseif k == keys.delete then autoAction("autodel") end
    elseif S.tab == "relay" then
        local dir = ({ [keys.up] = "up", [keys.down] = "down", [keys.left] = "left", [keys.right] = "right" })[k]
        if dir then S.relaySel = RS_MOVE[S.relaySel][dir] or S.relaySel
        elseif k == keys.enter or k == keys.numPadEnter then relayFaceMenu(S.relaySel)
        elseif k == keys.space then relayToggle() end
    elseif S.tab == "help" then
        if k == keys.up then S.helpScroll = S.helpScroll - 1
        elseif k == keys.down then S.helpScroll = S.helpScroll + 1
        elseif k == keys.pageUp then S.helpScroll = S.helpScroll - 10
        elseif k == keys.pageDown then S.helpScroll = S.helpScroll + 10 end
    end
end

local function onChar(c)
    if S.ctrl then return end
    if S.tab == "console" then S.input = (S.input .. c):sub(1, 200); return end
    local n = tonumber(c)
    if n and TAB_ORDER[n] then S.tab = TAB_ORDER[n]; return end
    c = c:lower()
    if S.tab == "stations" then
        if c == "t" then tune() elseif c == "s" then testSend() elseif c == "r" then act({ id = "refresh" }) end
    elseif S.tab == "link" then
        if c == "p" then ping() elseif c == "b" then toggleBeacon() end
    elseif S.tab == "phones" then
        if c == "o" then act({ id = "phoneline" }) end
    end
end

---------------------------------------------------------------- main

local function summarise()
    if #S.stations == 0 then setStatus("No radio modem found - see Wiring.", "error"); return end
    local bad = 0
    for _, st in ipairs(S.stations) do if not stationOk(st) then bad = bad + 1 end end
    setStatus(bad == 0 and "All modems check out. You're on the air." or
        (bad .. " modem" .. (bad == 1 and "" or "s") .. " need attention (marked !)."), bad == 0 and "info" or "error")
end

-- Finds speakers and modems, then reads every modem about once a second. Runs
-- beside the UI (parallel), so its server-thread waits never eat UI events.
local function poller()
    findSpeakers()
    local lastDiscover = -math.huge
    while true do
        if S.rescan or os.clock() - lastDiscover >= 5 then
            local manual = S.scanning
            S.rescan = false
            discover()
            discoverPhones()
            lastDiscover = os.clock()
            probeAll()
            S.scanned = true
            if manual then
                S.scanning = false
                setStatus(("Found %d radio modem%s."):format(#S.stations, #S.stations == 1 and "" or "s"))
            end
        else
            probeAll()
        end
        probePhones()
        os.queueEvent("radiotronic_polled")
        -- A rescan request can arrive while this coroutine waits on the server and
        -- miss its event, so the flag is what counts; the event only wakes us early.
        local t = os.startTimer(1)
        while not S.rescan do
            local e, a = os.pullEvent()
            if e == "timer" and a == t then break end
            if e == "peripheral" or e == "peripheral_detach" then S.rescan = true end
        end
    end
end

-- Runs queued hardware jobs one at a time. A "radiotronic_job" event that arrives
-- mid-job is missed, but the queue is checked again before waiting.
local function worker()
    while true do
        local job = table.remove(S.jobs, 1)
        if job then
            local ok, err = pcall(job)
            if not ok then setStatus("Error: " .. tostring(err), "error") end
            os.queueEvent("radiotronic_redraw")
        else
            os.pullEvent("radiotronic_job")
        end
    end
end

local function ui()
    for i, r in ipairs(settings.auto.rules) do settings.auto.rules[i] = validRule(r) end
    if settings.auto.on then S.tab = "auto" end   -- a listener opens on its rules
    if settings.beacon then S.beaconTimer = os.startTimer(2) end
    R.timer = os.startTimer(RELAY_TICK)
    S.tlTimer = os.startTimer(0.2)
    readInputs()
    splash({
        { 0.00, "Warming up the valves..." },
        { 0.25, "", function()
            if not S.scanned then return "Searching the pins for modems..." end
            local n = #S.stations
            return n == 0 and "No radio modem on any pin yet" or ("Found %d radio modem%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.45, "Raising the antennas..." },
        { 0.60, "", function()
            if not SPK.list then return "Listening for speakers..." end
            local n = #SPK.list
            return n == 0 and "No speaker - silent running" or ("Found %d speaker%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.80, "Tuning in..." },
        { 1.00, "On the air!" },
    })
    if settings.phoneLine then TL.setOn(true) end
    local summaryPending = not S.scanned
    if summaryPending then setStatus("Scanning the pins for radio modems...") else summarise() end
    while not S.quit do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "radiotronic_polled" then
            if summaryPending and S.scanned then summaryPending = false; summarise() end
            local tx = txStation()
            if not S.helloSent and tx and tx.s and tx.s.canTx then
                S.helloSent = true
                send({ radiotronic = "hello", call = callsign() }, true)
            end
        elseif e == "timer" and a == S.flashTimer then
            S.flash = nil
        elseif e == "mouse_click" then
            local _, h = hitTest(S.navHits, b, c)
            if not h then _, h = hitTest(S.hits, b, c) end
            if h then
                if h.button or h.id == "menu" then
                    -- Show the press before the action runs.
                    S.flash, S.flashUntil = h.id, os.clock() + 0.2
                    S.flashTimer = os.startTimer(0.25)
                    render()
                end
                act(h)
            end
        elseif e == "mouse_scroll" then
            if S.tab == "console" then S.logScroll = math.max(0, S.logScroll - a * 2)
            elseif S.tab == "help" then S.helpScroll = S.helpScroll + a * 2
            elseif S.tab == "stations" then S.sel = math.max(1, math.min(#S.stations, S.sel + a)) end
        elseif e == "key" then onKey(a)
        elseif e == "char" then onChar(a)
        elseif e == "paste" and S.tab == "console" then S.input = (S.input .. a):sub(1, 200)
        end
    end
end

local function main()
    if not fs.exists("radiotronic") then fs.makeDir("radiotronic") end
    loadSettings()
    wireTeleLink()
    for c, rgb in pairs(PALETTE) do
        native.setPaletteColour(c, rgb)
        buf.setPaletteColour(c, rgb)
    end
    parallel.waitForAny(ui, poller, worker)
end

local ok, err = pcall(main)
relayClear()
if TL.on then
    -- Leave no phone holding a radio call nobody carries any more.
    for _, ph in ipairs(S.phones) do pcall(ph.h.setExternalRouting, false) end
end
for c in pairs(PALETTE) do native.setPaletteColour(c, term.nativePaletteColour(c)) end
term.redirect(native)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
native.setCursorBlink(true)
if not ok and err ~= "Terminated" then printError("Radiotronic crashed: " .. tostring(err)) end
