-- Telecontrol: run CIO Telephones from a computer.
--
-- Cable a CIO Telephone's tap to this computer's signal pin with a Peripheral
-- Cable (C:EE addon) and Telecontrol finds it: see its number, label, power and
-- call, answer and hang up, dial from a keypad or the directory, change its
-- number, area code, label, Auto-Answer and Pulse, put calls on the speakers
-- (Speakerphone), and, with Radio Modems, carry calls to far-away phones over
-- the air (Radio Line, the TeleLink protocol Radiotronic speaks too). As an
-- Exchange it also relays calls for its area: between the village's phones
-- (CIO Radio Telephones and Telecontrol / Radiotronic stations) and the other
-- exchanges, over a second "trunk" modem pair with dishes. With more than one
-- village modem pair, each call through it gets its own channel (a line) in the
-- village's band.
--
-- Radio Telephone Interconnects (CIO 0.1.188+) cabled here show under Relays:
-- band, TX level, area code, the on/off switch, and the calls they carry
-- between radio phones and wired phones (hang any one up).
--
-- Call audio needs Simple Voice Chat on the server. Settings live in
-- /telecontrol/settings.lua.

local VERSION = "1.3"
local SETTINGS_FILE = "telecontrol/settings.lua"
local STARTUP = "startup/telecontrol.lua"
local LABEL_MAX = 24

local DEFAULTS = {
    station = "", sound = true, radio = false, channel = 1201, level = 16,
    exchange = false, area = "", trunkChannel = 4000, trunkLevel = 32, width = 1,
    trunkPins = "",     -- where the trunk modem halves are: "pin 3 pin 4" or side names
    speaker = {},       -- Speakerphone on, by phone name
    volume = 1.0,
}
local settings = {}

-- Theme: telephone orange on faded dark blue. Cream paper lives in the lime slot
-- and nothing is pure white, so the C:EE mouse pointer stays visible.
local C = {
    bg = colours.black, panel = colours.grey, dim = colours.brown, muted = colours.lightGrey,
    paper = colours.lime, ink = colours.blue, orange = colours.orange, orangeDk = colours.purple,
    orangeLt = colours.yellow, red = colours.red, green = colours.green, pointer = colours.white,
}
local PALETTE = {
    [C.bg] = 0x1B2638, [C.panel] = 0x2B3B57, [C.dim] = 0x3C4E6D, [C.muted] = 0x8D9BB4,
    [C.paper] = 0xF4EBDD, [C.ink] = 0x141D2C, [C.orange] = 0xE8832C, [C.orangeDk] = 0xA5541B,
    [C.orangeLt] = 0xF7C690, [C.red] = 0xE0533F, [C.green] = 0x6CC072, [C.pointer] = 0xF2A65A,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local S = {
    tab = "phones", phones = {}, sel = 1, quit = false, status = "", statusKind = "info",
    hits = {}, navHits = {}, jobs = {}, rescan = false, scanned = false, refresh = false,
    log = {}, logScroll = 0, dial = "", radios = {}, speakers = nil, spkBuf = {}, meter = {},
    flash = nil, flashUntil = 0, helpScroll = 0, dirScroll = 0,
    relays = {}, rsel = 1,
}

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

local function enqueue(fn)
    S.jobs[#S.jobs + 1] = fn
    os.queueEvent("telecontrol_job")
end

local function station()
    if settings.station ~= "" then return settings.station end
    return os.getComputerLabel() or ("Station " .. os.getComputerID())
end

local function addLog(text, kind)
    table.insert(S.log, { t = textutils.formatTime(os.time(), true), text = text, kind = kind })
    while #S.log > 200 do table.remove(S.log, 1) end
    S.logScroll = 0
end

---------------------------------------------------------------- text

local function fit(s, w)
    s = tostring(s)
    if #s > w then return s:sub(1, w) end
    return s .. (" "):rep(w - #s)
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

---------------------------------------------------------------- settings

local function loadSettings()
    settings = {}
    for k, v in pairs(DEFAULTS) do settings[k] = type(v) == "table" and {} or v end
    if not fs.exists(SETTINGS_FILE) then return end
    local f = fs.open(SETTINGS_FILE, "r")
    if not f then return end
    local data = textutils.unserialize(f.readAll() or "")
    f.close()
    if type(data) ~= "table" then return end
    for k, v in pairs(DEFAULTS) do
        if type(data[k]) == type(v) then settings[k] = data[k] end
    end
end

local function saveSettings()
    local f = fs.open(SETTINGS_FILE, "w")
    if f then f.write(textutils.serialize(settings)); f.close() end
end

---------------------------------------------------------------- sound

local SPK = { list = nil, ceeSounds = false }

local function findSpeakers()
    local list = {}
    if peripheral and peripheral.getNames then
        for _, n in ipairs(peripheral.getNames()) do
            local t = peripheral.getType(n)
            if t == "cee_speaker" or t == "speaker" then list[#list + 1] = peripheral.wrap(n) end
        end
    end
    if #list == 0 and type(cee) == "table" and type(cee.getSpeaker) == "function" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 9 do
            local ok, sp = pcall(cee.getSpeaker, pin)
            if ok and type(sp) == "table" then list[#list + 1] = sp end
        end
    end
    SPK.list, SPK.ceeSounds = list, type(cee) == "table"
end

local SOUNDS = {
    click = { notes = { { "hat", 14 } }, volume = 0.4 },
    dial = { notes = { { "bit", 18 } }, volume = 0.5 },
    ok = { cee = "computercraft_cee_addon:relay", notes = { { "pling", 15 }, { "pling", 20 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
    ring = { notes = { { "bell", 18 }, { "bell", 14 } }, volume = 0.8 },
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

---------------------------------------------------------------- phones

local function call(h, name, ...)
    local f = h and h[name]
    if type(f) ~= "function" then return nil end
    local ok, a, b = pcall(f, ...)
    if ok then return a, b end
    return nil, a
end

local function phoneName(p)
    if p.label and p.label ~= "" then return p.label end
    if p.number and p.number:match("%-.") then return p.number end
    return p.name
end

-- Phones are the ones mounted on this computer's sides by their Peripheral Cable,
-- so their events (ring, answer, hang up, audio) reach us.
local function discoverPhones()
    local list, old = {}, {}
    for _, p in ipairs(S.phones) do old[p.name] = p end
    for _, n in ipairs(peripheral.getNames()) do
        if peripheral.getType(n) == "cio_telephone" then
            local p = old[n] or { name = n, number = "", label = "", state = "idle", slowAt = -math.huge }
            p.h = peripheral.wrap(n)
            list[#list + 1] = p
        end
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    local selName = S.phones[S.sel] and S.phones[S.sel].name
    S.phones = list
    S.sel = 1
    for i, p in ipairs(list) do if p.name == selName then S.sel = i end end
end

local function probePhone(p, full)
    local h = p.h
    p.state = call(h, "getState") or "?"
    local n, l = call(h, "getPartner")
    p.partner, p.partnerLabel = n, l
    p.powered = call(h, "isPowered")
    p.external = call(h, "isExternalCall")
    if full then
        p.number = call(h, "getNumber") or p.number
        p.area = call(h, "getAreaCode")
        p.localNumber = call(h, "getLocalNumber")
        p.label = call(h, "getLabel") or p.label
        p.kind = call(h, "getKind") or p.kind
        p.auto = call(h, "isAutoAnswer")
        p.pulse = call(h, "isPulse")
        p.target = call(h, "getDialTarget")
        p.hot = call(h, "isOverheating")
        p.audio = call(h, "hasAudio")
        p.slowAt = os.clock()
    end
end

local function selPhone() return S.phones[S.sel] end

-- Radio Telephone Interconnects (cio_comms_relay), mounted on a side by their data cable.
local function discoverRelays()
    local list, old = {}, {}
    for _, r in ipairs(S.relays) do old[r.name] = r end
    for _, n in ipairs(peripheral.getNames()) do
        if peripheral.getType(n) == "cio_comms_relay" then
            local r = old[n] or { name = n, st = nil }
            r.h = peripheral.wrap(n)
            list[#list + 1] = r
        end
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    local selName = S.relays[S.rsel] and S.relays[S.rsel].name
    S.relays = list
    S.rsel = 1
    for i, r in ipairs(list) do if r.name == selName then S.rsel = i end end
end

-- One call reads everything (getStatus), so a relay costs one tick a round.
local function probeRelay(r)
    local st = call(r.h, "getStatus")
    if type(st) == "table" then r.st = st end
end

local function selRelay() return S.relays[S.rsel] end

local function relayName(r)
    if r.st and r.st.label and r.st.label ~= "" then return r.st.label end
    return r.name
end

-- Radio modems, as Radiotronic finds them: on C:EE pins, or mounted on a side.
local function discoverRadios()
    local list = {}
    if type(cee) == "table" and type(cee.getPeripherals) == "function" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 9 do
            local ok, ps = pcall(cee.getPeripherals, pin)
            if ok and type(ps) == "table" then
                for _, h in ipairs(ps) do
                    if type(h) == "table" and h.getRole and h.transmit then list[#list + 1] = { h = h, where = "pin " .. pin } end
                end
            end
        end
    end
    if #list == 0 then
        for _, n in ipairs(peripheral.getNames()) do
            if peripheral.getType(n) == "cee_radio" then list[#list + 1] = { h = peripheral.wrap(n), where = n } end
        end
    end
    -- Keep what each modem last read as, so a rescan never blanks the transmitter.
    local old = {}
    for _, r in ipairs(S.radios) do old[r.where] = r end
    for _, r in ipairs(list) do
        local o = old[r.where]
        if o then r.role, r.ch, r.lvl, r.on, r.canTx, r.err = o.role, o.ch, o.lvl, o.on, o.canTx, o.err end
    end
    S.radios = list
end

local function probeRadio(r)
    r.role = call(r.h, "getRole") or "?"
    r.ch = call(r.h, "getChannel")
    r.lvl = call(r.h, "getLevel")
    r.on = call(r.h, "isOn")
    r.canTx = call(r.h, "canTransmit")
    r.err = call(r.h, "getLastError")
end

-- Exchange mode: the modem halves listed in Trunk pins carry the trunk; the rest
-- are the village's (local) side.
local function isTrunk(r)
    if not settings.exchange then return false end
    local where = r.where
    for token in settings.trunkPins:gmatch("[^,%s]+") do
        if token == where or ("pin " .. token) == where then return true end
    end
    return false
end

-- "pin 3" -> 3, so pin 10 sorts after pin 2; sides after every pin.
local function pinOrder(r)
    return tonumber(r.where:match("^pin (%d+)$")) or 100
end

-- The village side's modem pairs, by pin: pair 1 pages (the band's first channel),
-- pair n is the line on the band's channel n. Only pairs inside the band count.
local function localPairs()
    local tx, rx = {}, {}
    for _, r in ipairs(S.radios) do
        if not isTrunk(r) then
            if r.canTx then tx[#tx + 1] = r elseif r.role == "rx" then rx[#rx + 1] = r end
        end
    end
    local byPin = function(a, b) return pinOrder(a) < pinOrder(b) end
    table.sort(tx, byPin)
    table.sort(rx, byPin)
    local list, n = {}, math.min(#tx, #rx)
    if settings.exchange then n = math.min(n, settings.width) end
    for i = 1, math.max(n, 1) do list[i] = { tx = tx[i], rx = rx[i] } end
    return list
end

local function txRadio()
    return localPairs()[1].tx
end

local function rxRadio()
    return localPairs()[1].rx
end

local function trunkTx()
    for _, r in ipairs(S.radios) do if r.canTx and isTrunk(r) then return r end end
end

local function trunkRx()
    for _, r in ipairs(S.radios) do if r.role == "rx" and isTrunk(r) then return r end end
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

---------------------------------------------------------------- speakerphone

-- Call audio for the speakers: what a phone's earpiece hears (and, on a radio
-- call, what TeleLink plays into it), gathered and pushed to every speaker in
-- quarter-second chunks by the worker.
local SPK_CHUNK = 12000

local function speakerFeed(name, samples)
    if not settings.speaker[name] then return end
    local b = S.spkBuf[name] or {}
    local peak = 0
    for i = 1, #samples do
        local v = samples[i]
        b[#b + 1] = v
        if v > peak then peak = v elseif -v > peak then peak = -v end
    end
    if #b > SPK_CHUNK * 8 then b = {} end
    S.spkBuf[name] = b
    S.meter[name] = { peak = peak, t = os.clock() }
end

local function speakerFlush(force)
    if not SPK.list or #SPK.list == 0 then return end
    for name, b in pairs(S.spkBuf) do
        if #b >= SPK_CHUNK or (force and #b > 0) then
            S.spkBuf[name] = {}
            local vol = settings.volume
            enqueue(function()
                for _, sp in ipairs(SPK.list) do pcall(sp.playAudio, b, vol) end
            end)
        end
    end
end

---------------------------------------------------------------- TeleLink host

local function wireTeleLink()
    TL.init({
        transmit = function(msg, side, pair)
            local r
            if side == "trunk" then r = trunkTx()
            else
                local p = localPairs()[pair or 1] or localPairs()[1]
                r = p.tx
            end
            if not r then return end
            enqueue(function() call(r.h, "transmit", msg) end)
        end,
        job = enqueue,
        callsign = station,
        myId = os.getComputerID,
        log = function(text) addLog(text, "radio"); setStatus(text) end,
        status = function(text, kind) setStatus(text, kind) end,
        heard = function(name, samples) speakerFeed(name, samples) end,
    })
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

local function centreIn(x, w, y, s, fg, bg)
    s = tostring(s):sub(1, w)
    put(x + math.floor((w - #s) / 2), y, s, fg, bg)
end

local function button(x, y, label, id, primary, extra)
    local s = " " .. label .. " "
    local pressed = S.flash == id and os.clock() < S.flashUntil
    local fg, bg = primary and C.ink or C.paper, primary and C.orange or C.dim
    if pressed then fg, bg = C.ink, C.paper end
    put(x, y, s, fg, bg)
    local hit = { x1 = x, x2 = x + #s - 1, y = y, id = id, button = true }
    if extra then for k, v in pairs(extra) do hit[k] = v end end
    S.hits[#S.hits + 1] = hit
    return x + #s + 1
end

local function tick(x, y, on, label, id)
    put(x, y, on and "[\215]" or "[ ]", on and C.orange or C.muted, C.bg)
    put(x + 4, y, label, C.paper, C.bg)
    S.hits[#S.hits + 1] = { x1 = x, x2 = x + 3 + #label, y = y, id = id, button = true }
    return x + 5 + #label + 2
end

local STATE_NAME = { idle = "Idle", calling = "Calling", ringing = "Ringing", in_call = "In call" }
local function stateColour(st)
    if st == "ringing" then return C.orange elseif st == "in_call" then return C.orangeLt
    elseif st == "calling" then return C.orangeLt elseif st == "idle" then return C.green end
    return C.muted
end

local TABS = { { "Phones", "phones" }, { "Dial", "dial" }, { "Speaker", "speaker" }, { "Radio", "radio" },
    { "Relays", "relays" }, { "Log", "log" } }

local function drawNav()
    fill(1, 1, W, 1, C.bg)
    put(1, 1, " TELECONTROL ", C.ink, C.orange)
    local ringing = 0
    for _, p in ipairs(S.phones) do if p.state == "ringing" then ringing = ringing + 1 end end
    -- A ringing phone takes the phone count's place, so the bar never overflows.
    local right = {
        ringing > 0 and { (" %d ringing "):format(ringing), C.orange }
            or { (" %d phone%s "):format(#S.phones, #S.phones == 1 and "" or "s"), C.paper },
        { TL.on and " RADIO on " or " RADIO off ", TL.on and C.orangeLt or C.muted },
        { " Options ", C.ink },
    }
    local w = 0
    for _, r in ipairs(right) do w = w + #r[1] end
    local x = W - w + 1
    S.navHits = {}
    for i, r in ipairs(right) do
        local menuChip = i == #right
        local pressed = menuChip and S.flash == "menu" and os.clock() < S.flashUntil
        put(x, 1, r[1], menuChip and C.ink or r[2], menuChip and (pressed and C.paper or C.orange) or C.bg)
        if menuChip then S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #r[1] - 1, y = 1, id = "menu" } end
        x = x + #r[1]
    end
    fill(1, 2, W, 1, C.panel)
    x = 1
    for _, t in ipairs(TABS) do
        local on = S.tab == t[2]
        local label = " " .. t[1] .. " "
        put(x, 2, label, on and C.ink or C.paper, on and C.orange or C.panel)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, y = 2, id = t[2] }
        x = x + #label + 1
    end
end

local function drawStatus()
    fill(1, H, W, 1, C.panel)
    put(2, H, fit(S.status, W - 2), S.statusKind == "error" and C.orangeLt or C.paper, C.panel)
end

local function noPhones(top)
    local msg = {
        "No telephone found.",
        "",
        "Run a Peripheral Cable from a CIO Telephone's",
        "tap nub to one of this computer's signal pins,",
        "then press Refresh. (Needs the C:EE addon and",
        "Create: Interoperable 0.1.170 or newer.)",
    }
    for i, l in ipairs(msg) do centre(top + 2 + i, l, i == 1 and C.orange or C.paper, C.bg) end
    button(math.floor(W / 2) - 5, top + 10, "Refresh", "refresh", true)
end

---------------------------------------------------------------- page: phones

local function drawPhones()
    local top = 3
    if #S.phones == 0 then noPhones(top); return end
    local lw = 17
    fill(1, top, lw, H - top, C.panel)
    for i, p in ipairs(S.phones) do
        local y = top + i - 1
        if y > H - 3 then break end
        local sel = i == S.sel
        local glyph = p.state == "ringing" and ((math.floor(os.clock() * 3) % 2 == 0) and "\7" or " ") or "\7"
        put(1, y, " " .. glyph, stateColour(p.state), sel and C.orange or C.panel)
        put(3, y, fit(" " .. phoneName(p), lw - 2), sel and C.ink or C.paper, sel and C.orange or C.panel)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = lw, y = y, id = "sel", i = i }
    end
    button(2, H - 2, "Refresh", "refresh")

    local p = selPhone()
    local x = lw + 2
    local rw = W - x
    put(x, top + 1, fit(phoneName(p), rw), C.orange, C.bg)
    put(x, top + 2, fit((p.kind and p.kind:upper() or "?") .. " Telephone on " .. p.name, rw), C.muted, C.bg)
    local function row(y, k, v, col)
        put(x, y, fit(k, 9), C.muted, C.bg)
        put(x + 9, y, fit(v, rw - 9), col or C.paper, C.bg)
    end
    row(top + 4, "Number", (p.localNumber and p.localNumber ~= "") and p.number or "(not set)")
    row(top + 5, "Power", p.powered and (p.hot and "yes - OVERHEATING" or "yes") or "no", p.powered and (p.hot and C.red or C.green) or C.red)
    row(top + 6, "State", (STATE_NAME[p.state] or p.state) .. (p.external and "  (radio)" or ""), stateColour(p.state))
    local partner = p.partner and (p.partner ~= "" and p.partner or "?") .. ((p.partnerLabel and p.partnerLabel ~= "") and (" - " .. p.partnerLabel) or "") or "-"
    row(top + 7, "With", partner)
    row(top + 8, "Calls", (p.target and p.target ~= "") and ("handset dials " .. p.target) or "handset dials nothing yet")

    local tx = tick(x, top + 10, p.auto, "Auto-Answer", "auto")
    tick(tx, top + 10, p.pulse, "Pulse", "pulse")
    tick(x, top + 11, settings.speaker[p.name], "Speakerphone", "spk")

    local by = top + 12
    if p.state == "ringing" then
        local blink = math.floor(os.clock() * 3) % 2 == 0
        put(x, by, fit(" RINGING  " .. ((p.partnerLabel and p.partnerLabel ~= "") and p.partnerLabel or (p.partner or "")), rw),
            C.ink, blink and C.orange or C.orangeLt)
        local bx = button(x, by + 2, "Answer", "answer", true)
        button(bx, by + 2, "Reject", "hangup")
    elseif p.state == "calling" or p.state == "in_call" then
        put(x, by, fit(p.state == "calling" and " Calling... " or " On the line ", rw), C.ink, C.orangeLt)
        button(x, by + 2, "Hang up", "hangup", true)
    else
        local bx = button(x, by + 2, "Dial", "todial", true)
        bx = button(bx, by + 2, "Number", "number")
        button(bx, by + 2, "Label", "label")
    end
end

---------------------------------------------------------------- page: dial

local KEYPAD = { { "1", "2", "3" }, { "4", "5", "6" }, { "7", "8", "9" }, { "*", "0", "#" } }

local function directory()
    local out = {}
    local p = selPhone()
    for _, e in ipairs(p and p.reach or {}) do
        out[#out + 1] = { number = e.number, label = e.label, tag = e.busy and "busy" or "wire" }
    end
    for number, d in pairs(TL.dir) do
        local mine = false
        for _, q in ipairs(S.phones) do if q.number == number then mine = true end end
        if not mine then out[#out + 1] = { number = number, label = d.label ~= "" and d.label or (d.call or ""), tag = "radio" } end
    end
    table.sort(out, function(a, b) return a.number < b.number end)
    return out
end

local function drawDial()
    local top = 3
    if #S.phones == 0 then noPhones(top); return end
    local p = selPhone()
    put(2, top + 1, fit("Dial from " .. phoneName(p), 24), C.muted, C.bg)
    fill(2, top + 2, 23, 1, C.ink)
    put(3, top + 2, fit(S.dial, 21), C.orange, C.ink)
    S.cursor = { 3 + math.min(#S.dial, 20), top + 2 }
    for r, rowKeys in ipairs(KEYPAD) do
        for c, k in ipairs(rowKeys) do
            local kx, ky = 2 + (c - 1) * 8, top + 4 + (r - 1) * 3
            local pressed = S.flash == ("key" .. k) and os.clock() < S.flashUntil
            local bg = pressed and C.paper or C.dim
            fill(kx, ky, 7, 2, bg)
            put(kx + 3, ky, k, pressed and C.ink or C.orange, bg)
            S.hits[#S.hits + 1] = { x1 = kx, x2 = kx + 6, y1 = ky, y2 = ky + 1, id = "key", k = k, button = true }
        end
    end
    -- Directory.
    local dx = 27
    local dw = W - dx + 1
    put(dx, top + 1, fit("Directory", dw), C.orange, C.bg)
    local list = directory()
    local rows = H - top - 6
    S.dirScroll = math.max(0, math.min(S.dirScroll, #list - rows))
    for i = 1, rows do
        local e = list[i + S.dirScroll]
        local y = top + 2 + i
        if e then
            local tag = e.tag == "radio" and "\19" or (e.tag == "busy" and "x" or " ")
            put(dx, y, fit(e.number, 11), C.paper, C.panel)
            put(dx + 11, y, fit(" " .. (e.label or ""), dw - 13), C.muted, C.panel)
            put(W - 1, y, tag .. " ", e.tag == "radio" and C.orangeLt or (e.tag == "busy" and C.red or C.muted), C.panel)
            S.hits[#S.hits + 1] = { x1 = dx, x2 = W, y = y, id = "dirpick", number = e.number }
        else
            fill(dx, y, dw, 1, C.panel)
        end
    end
    if #list == 0 then put(dx + 1, top + 3, fit("No numbers yet", dw - 2), C.muted, C.panel) end
    put(dx, H - 3, fit("\19 radio   x busy", dw), C.muted, C.bg)
    local bx = dx
    if p.state == "idle" then bx = button(bx, H - 2, "Call", "call", true)
    else bx = button(bx, H - 2, "Hang up", "hangup", true) end
    bx = button(bx, H - 2, "\27", "del")
    button(bx, H - 2, "Clear", "clear")
end

---------------------------------------------------------------- page: speaker

local function drawSpeaker()
    local top = 3
    if #S.phones == 0 then noPhones(top); return end
    local p = selPhone()
    put(2, top + 1, "Speakerphone for " .. phoneName(p), C.orange, C.bg)
    local lines = wrap("Plays this phone's calls on every speaker cabled to this computer: the far end's voice, or a radio caller's.", W - 4)
    for i, l in ipairs(lines) do put(2, top + 2 + i, l, C.muted, C.bg) end
    local y = top + 3 + #lines + 1
    local on = settings.speaker[p.name]
    put(2, y, " Speakerphone ", C.paper, C.bg)
    put(17, y, on and "  ON  " or "  OFF ", on and C.ink or C.paper, on and C.orange or C.dim)
    S.hits[#S.hits + 1] = { x1 = 17, x2 = 22, y = y, id = "spk", button = true }
    -- Volume.
    put(2, y + 2, " Volume", C.paper, C.bg)
    local vx = 17
    button(vx, y + 2, "-", "voldown")
    local barW = 20
    fill(vx + 4, y + 2, barW, 1, C.dim)
    fill(vx + 4, y + 2, math.floor(barW * settings.volume / 3 + 0.5), 1, C.orange)
    button(vx + 5 + barW, y + 2, "+", "volup")
    put(vx + 9 + barW, y + 2, ("%.1f"):format(settings.volume), C.muted, C.bg)
    -- Level meter.
    local m = S.meter[p.name]
    local level = (m and os.clock() - m.t < 0.6) and (m.peak / 128) or 0
    put(2, y + 4, " Level", C.paper, C.bg)
    fill(vx, y + 4, 30, 1, C.panel)
    fill(vx, y + 4, math.floor(30 * level + 0.5), 1, level > 0.8 and C.red or C.orangeLt)
    local n = SPK.list and #SPK.list or 0
    put(2, y + 6, fit((" Speakers: %d found"):format(n), W - 4), n > 0 and C.paper or C.red, C.bg)
    if p.audio == false then
        put(2, y + 7, fit(" No call audio: needs Simple Voice Chat on the server.", W - 3), C.orangeLt, C.bg)
    elseif n == 0 then
        put(2, y + 7, fit(" Cable an Electric Speaker to this computer.", W - 3), C.orangeLt, C.bg)
    end
end

---------------------------------------------------------------- page: radio

local function ago(t)
    local s = math.floor(os.clock() - t)
    return s < 60 and (s .. "s") or (math.floor(s / 60) .. "m")
end

local function drawRadio()
    local top = 3
    put(2, top + 1, " Radio Line ", C.paper, C.bg)
    put(15, top + 1, TL.on and "  ON  " or "  OFF ", TL.on and C.ink or C.paper, TL.on and C.orange or C.dim)
    S.hits[#S.hits + 1] = { x1 = 15, x2 = 20, y = top + 1, id = "radio", button = true }
    put(22, top + 1, fit("calls far phones over the air", W - 22), C.muted, C.bg)
    local tx, rx = txRadio(), rxRadio()
    local function modem(y, label, r, fix)
        put(2, y, fit(label, 4), C.muted, C.bg)
        if r then
            put(6, y, fit(("%s  CH %s  LVL %s"):format(r.where, tostring(r.ch or "?"), tostring(r.lvl or "?")), W - 18), C.paper, C.bg)
        else
            put(6, y, fit(fix, W - 18), C.orangeLt, C.bg)
        end
    end
    modem(top + 3, "TX", tx, "no transmitter ready (see Radiotronic > Wiring)")
    modem(top + 4, "RX", rx, "no receiver on a pin")
    button(W - 9, top + 3, "Tune", "tune")
    put(2, top + 6, fit("Numbers on the air", 24), C.orange, C.bg)
    local list = {}
    for number, d in pairs(TL.dir) do list[#list + 1] = { number = number, d = d } end
    table.sort(list, function(a, b) return a.number < b.number end)
    local rows = 5
    for i = 1, rows do
        local e = list[i]
        local y = top + 6 + i
        fill(2, y, 24, 1, C.panel)
        if e then
            put(2, y, fit(e.number, 11), C.paper, C.panel)
            put(13, y, fit(e.d.label ~= "" and e.d.label or (e.d.call or "?"), 9), C.muted, C.panel)
            put(23, y, fit(ago(e.d.t), 3), C.muted, C.panel)
        end
    end
    if #list == 0 then put(3, top + 7, fit("none heard yet", 22), C.muted, C.panel) end
    put(28, top + 6, fit("Radio calls", W - 28), C.orange, C.bg)
    local calls = TL.list()
    for i = 1, rows do
        local c = calls[i]
        local y = top + 6 + i
        fill(28, y, W - 28, 1, C.panel)
        if c then
            put(28, y, fit((c.role == "caller" and "\26 " or "\27 ") .. c.num, 13), C.paper, C.panel)
            put(41, y, fit(c.state, W - 41), stateColour(c.state == "live" and "in_call" or "ringing"), C.panel)
        end
    end
    if #calls == 0 then put(29, top + 7, fit("none", W - 30), C.muted, C.panel) end
    button(W - 18, top + 3, "Exchange", "exchange")
    if settings.exchange then
        local ttx, trx = trunkTx(), trunkRx()
        local routes = {}
        for area in pairs(TL.ex.routes) do routes[#routes + 1] = area end
        table.sort(routes)
        local bridges = 0
        for _ in pairs(TL.ex.bridges) do bridges = bridges + 1 end
        put(2, top + 12, fit(("Village CH %d-%d: paging + %d line%s"):format(settings.channel,
            settings.channel + settings.width - 1, TL.ex.pairs - 1, TL.ex.pairs == 2 and "" or "s"), W - 3), C.muted, C.bg)
        put(2, top + 13, fit(("Exchange %s  trunk CH %d  %s %s"):format(settings.area, settings.trunkChannel,
            ttx and ("TX " .. ttx.where) or "no trunk TX", trx and ("RX " .. trx.where) or "no trunk RX"), W - 3),
            (ttx and trx) and C.orange or C.orangeLt, C.bg)
        put(2, top + 14, fit(("Areas reached: %s   calls now %d, relayed %d"):format(
            #routes > 0 and table.concat(routes, " ") or "none yet", bridges, TL.ex.relayed), W - 3), C.muted, C.bg)
    else
        local note = TL.on and "Dial a number no wired phone has: it goes out over the air."
            or "Turn Radio Line on to send and take calls by radio."
        for i, l in ipairs(wrap(note, W - 4)) do put(2, top + 12 + i, l, C.muted, C.bg) end
    end
end

---------------------------------------------------------------- page: log

---------------------------------------------------------------- page: relays

local function drawRelays()
    local top = 3
    if #S.relays == 0 then
        local msg = {
            "No Radio Telephone Interconnect found.",
            "",
            "Run a Peripheral Cable from an interconnect's",
            "data connector (middle, on top) to one of this",
            "computer's signal pins, then press Refresh.",
            "(Create: Interoperable 0.1.188 or newer.)",
        }
        for i, l in ipairs(msg) do centre(top + 2 + i, l, i == 1 and C.orange or C.paper, C.bg) end
        button(math.floor(W / 2) - 5, top + 10, "Refresh", "refresh", true)
        return
    end
    local lw = 17
    fill(1, top, lw, H - top, C.panel)
    for i, r in ipairs(S.relays) do
        local y = top + i - 1
        if y > H - 3 then break end
        local sel = i == S.rsel
        local st = r.st or {}
        local col = (st.powered and st.enabled) and ((st.inUse or 0) > 0 and C.orangeLt or C.green) or C.muted
        put(1, y, " ", col, sel and C.orange or C.panel)
        put(3, y, fit(" " .. relayName(r), lw - 2), sel and C.ink or C.paper, sel and C.orange or C.panel)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = lw, y = y, id = "rsel", i = i }
    end
    button(2, H - 2, "Refresh", "refresh")

    local r = selRelay()
    local st = r.st or {}
    local x = lw + 2
    local rw = W - x
    put(x, top + 1, fit(relayName(r), rw), C.orange, C.bg)
    put(x, top + 2, fit("Interconnect on " .. r.name, rw), C.muted, C.bg)
    local function row(y, k, v, col)
        put(x, y, fit(k, 9), C.muted, C.bg)
        put(x + 9, y, fit(v, rw - 9), col or C.paper, C.bg)
    end
    if not r.st then row(top + 4, "State", "reading...", C.muted); return end
    row(top + 4, "Band", ("%04d-%04d (%d ch)"):format(st.low or 0, st.high or 0, st.width or 1))
    row(top + 5, "Level", ("%d / 32, reach %d"):format(st.level or 0, st.reach or 0))
    row(top + 6, "Area", st.areaCode and ("%03d"):format(st.areaCode) or "every area")
    local state, scol
    if not st.powered then state, scol = "no power", C.red
    elseif st.enabled then state, scol = "ON - connecting calls", C.green
    else state, scol = "switched OFF", C.orange end
    row(top + 7, "State", state, scol)
    local ant = ("TX %d  RX %d"):format(st.txAntennas or 0, st.rxAntennas or 0)
    if st.radioAvailable == false then ant = "radio unavailable" end
    row(top + 8, "Antennas", ant, ((st.txAntennas or 0) == 0 or (st.rxAntennas or 0) == 0) and C.orange or nil)
    row(top + 9, "In use", ("%d / %d"):format(st.inUse or 0, st.width or 1), (st.inUse or 0) > 0 and C.orangeLt or nil)

    -- Calls carried: one row each, with a Hang button.
    local calls = st.calls or {}
    local cy, last = top + 10, H - 4
    for i, c in ipairs(calls) do
        if cy > last then
            put(x, last, fit(("+%d more"):format(#calls - i + 1), rw), C.muted, C.bg)
            break
        end
        local text = ("%04d %s<>%s"):format(c.channel or 0, c.radio or "?", c.wired or "?")
        put(x, cy, fit(text, rw - 7), c.state == "in_call" and C.orangeLt or C.paper, C.bg)
        button(W - 6, cy, "Hang", "rhang", false, { ch = c.channel })
        cy = cy + 1
    end
    if #calls == 0 then put(x, cy, fit("No calls carried.", rw), C.muted, C.bg) end

    local bx = button(x, H - 3, st.enabled and "Off" or "On", "rswitch", true)
    bx = button(bx, H - 3, "Band", "rband")
    button(bx, H - 3, "Level", "rlevel")
    bx = button(x, H - 2, "Area", "rarea")
    button(bx, H - 2, "Label", "rlabel")
end

local function drawLog()
    local top = 3
    local rows = H - top - 1
    local n = #S.log
    S.logScroll = math.max(0, math.min(S.logScroll, n - rows))
    for i = 1, rows do
        local e = S.log[n - rows + i - S.logScroll]
        if e then
            put(1, top + i - 1, " " .. e.t .. " ", C.muted, C.bg)
            put(9, top + i - 1, fit(e.text, W - 9), e.kind == "radio" and C.orangeLt or (e.kind == "error" and C.red or C.paper), C.bg)
        end
    end
    if n == 0 then centre(top + 3, "No calls yet.", C.muted, C.bg) end
end

---------------------------------------------------------------- page: help

local HELP = [[
Telecontrol runs CIO Telephones from this computer.

CABLING: run a Peripheral Cable (C:EE addon) from a telephone's tap nub to a signal pin. Every phone on the cable shows up under Phones. Power the phone as usual.

PHONES: pick a phone on the left. Answer, Reject and Hang up work like the handset. Number sets its area code and number, Label its name. Tick Auto-Answer, Pulse or Speaker.

DIAL: type or click the number (AAA-NNNNNN, or just the number for this phone's own area), or pick one from the directory, then Call. Enter calls, Backspace deletes.

SPEAKER: plays the selected phone's calls on every speaker cabled here. Needs Simple Voice Chat on the server for call audio.

EXCHANGE: makes this station the exchange for one area code. Give it one village modem pair per channel of the village's band (Exchange asks for the width; the first pair pages, the others are lines, each call through the exchange gets one, and radio phones move to it), and a second modem pair for the trunk (dishes aimed at the other exchanges, on its own channel; the addon's repeaters can relay it) and list where its halves are cabled under Trunk pins. Phones in the village dial far numbers through it: a number in another area goes out on the trunk to that area's exchange, which rings it in its village. A call within the village that the phones can't make directly is relayed too. CIO Radio Telephones talk to it on their own, no computer needed, and two radio phones joined through exchanges talk directly.

RADIO: with Radio Modems (a TX and an RX station, see Radiotronic), turn Radio Line on. A number no wired phone has then goes out over the air to the station that has it, which rings its phone. Voice travels both ways. Radiotronic's Phones tab speaks the same TeleLink protocol, so both apps reach each other. Both stations need the same channel.

RELAYS: Radio Telephone Interconnects cabled here (data connector, the middle one on top). An interconnect joins CIO Radio Telephones to the wired phones on its tap: a radio phone dials a wired number, or a wired phone a radio number, and the interconnect carries the call on its own channel of its band. Band sets the lowest and highest channel (up to 32), Level the TX level, Area the area code it serves (blank: every area), On / Off its switch (off drops every call), Label its name. Hang ends one call. Keys: O on/off, B band, L level, A area, N label.

KEYS: Tab / Shift+Tab switch tabs (1-6 too, except on Dial, where digits dial), Up / Down pick a phone or interconnect, Ctrl+Q quits.
]]

local function drawHelp()
    local top = 3
    local lines = wrap(HELP, W - 3)
    local rows = H - top - 1
    S.helpScroll = math.max(0, math.min(S.helpScroll, #lines - rows))
    for i = 1, rows do
        local l = lines[i + S.helpScroll]
        if l then put(2, top + i - 1, l, l:match("^%u+:") and C.orange or C.paper, C.bg) end
    end
end

local PAGES = { phones = drawPhones, dial = drawDial, speaker = drawSpeaker, radio = drawRadio, relays = drawRelays,
    log = drawLog, help = drawHelp }

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.bg)
    S.hits, S.cursor = {}, nil
    if W < 45 or H < 17 then
        local l = wrap(("Telecontrol needs a 51x19 screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
        for k, s in ipairs(l) do put(2, 1 + k, s, C.paper, C.bg) end
        return
    end
    drawNav()
    PAGES[S.tab]()
    drawStatus()
end

local function present(cx, cy)
    if cx then
        buf.setCursorPos(cx, cy)
        buf.setTextColour(C.orange)
        buf.setCursorBlink(true)
    end
    buf.setVisible(true)
end

local function render()
    drawAll()
    if S.tab == "dial" and S.cursor then present(S.cursor[1], S.cursor[2]) else present() end
end

---------------------------------------------------------------- events

local TICK = 0.2
local ctrlDown, altGrDown, shiftDown = false, false, false

local function onPhoneEvent(ev)
    local e, name = ev[1], ev[2]
    local p
    for _, q in ipairs(S.phones) do if q.name == name then p = q end end
    if e == "telephone_audio" then
        if p then
            local ok, samples = pcall(p.h.readAudio)
            if ok and type(samples) == "table" then speakerFeed(name, samples) end
        end
        return
    end
    if e == "telephone_mic" then TL.onPhoneEvent(ev); return end
    TL.onPhoneEvent(ev)
    S.refresh = true
    os.queueEvent("telecontrol_refresh")
    if not p then return end
    local who = phoneName(p)
    local other = (ev[4] and ev[4] ~= "") and ev[4] or ev[3] or "?"
    if e == "telephone_ring" then
        p.state = "ringing"
        addLog(who .. ": call from " .. other)
        setStatus(who .. " is ringing: " .. other .. ".")
    elseif e == "telephone_answer" then
        p.state = "in_call"
        addLog(who .. ": talking to " .. other)
    elseif e == "telephone_hangup" then
        p.state = "idle"
        addLog(who .. ": hung up")
        speakerFlush(true)
    elseif e == "telephone_dial" then
        p.state = "calling"
        if not TL.on then addLog(who .. ": dialled " .. tostring(ev[3]) .. " (no Radio Line)", "error") end
    end
end

local function nextEvent()
    local ev = { os.pullEvent() }
    local e = ev[1]
    if e == "timer" and ev[2] == S.tickTimer then
        TL.tick()
        speakerFlush(false)
        S.tickTimer = os.startTimer(TICK)
    elseif type(e) == "string" and e:sub(1, 10) == "telephone_" then
        onPhoneEvent(ev)
    elseif e == "comms_relay_call" or e == "comms_relay_end" then
        local name = ev[2]
        for _, r in ipairs(S.relays) do if r.name == name then name = relayName(r) end end
        if e == "comms_relay_call" then
            addLog(("%s: CH %s %s <> %s"):format(name, tostring(ev[3]), tostring(ev[4]), tostring(ev[5])), "radio")
        else
            addLog(("%s: CH %s free"):format(name, tostring(ev[3])))
        end
        S.refresh = true
        os.queueEvent("telecontrol_refresh")
    elseif e == "cee_radio_message" then
        local msg, from = ev[4], ev[3]
        local side = (settings.exchange and ev[2] == settings.trunkChannel) and "trunk" or "local"
        local pair = 1
        if side == "local" and settings.exchange and type(ev[2]) == "number" then
            local n = ev[2] - settings.channel + 1
            if n >= 1 and n <= TL.ex.pairs then pair = n end
        end
        if type(msg) == "table" and msg.telelink then TL.onRadio(msg, from, side, pair) end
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
    T = { "111", "010", "010", "010", "010" },
    E = { "111", "100", "110", "100", "111" },
    L = { "100", "100", "100", "100", "111" },
    C = { "011", "100", "100", "100", "011" },
    O = { "0110", "1001", "1001", "1001", "0110" },
    N = { "1001", "1101", "1011", "1001", "1001" },
    R = { "1110", "1001", "1110", "1010", "1001" },
}
local LOGO = "TELECONTROL"
local HANDSET = { "  ____  ", " (|__|) ", "  /  \\  ", " [____] " }

-- A phone rings on the left of the screen, the line connects letter by letter
-- across the logo, and the dial tone settles into the slogan.
local function splash(steps)
    local total = -1
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    local lx = math.max(1, math.floor((W - total) / 2) + 1)
    local top = math.max(1, math.floor((H - 18) / 2) + 1)
    local TAG = "Ring ring - it's for you!"
    local ANIM, HOLD, MAX = 2.2, 0.5, 3.0
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1
    local t0, skipped, frame, chimed, rung = os.clock(), false, 0, false, 0
    local timer, armed = os.startTimer(0.05), os.clock()
    while true do
        frame = frame + 1
        local el = os.clock() - t0
        local p = skipped and 1 or math.min(1, el / ANIM)
        local label = steps[1][2]
        for _, st in ipairs(steps) do if p >= st[1] then label = st[3] and st[3]() or st[2] end end
        buf.setVisible(false)
        buf.setCursorBlink(false)
        fill(1, 1, W, H, C.bg)
        -- Handset with ring waves, shaking while it rings.
        local ringing = p < 0.55
        local shake = (ringing and frame % 2 == 0) and 1 or 0
        local hx = math.floor(W / 2) - 4 + shake
        for i, l in ipairs(HANDSET) do put(hx, top + i - 1, l, ringing and C.orange or C.orangeLt, C.bg) end
        if ringing then
            for k = 1, 3 do
                if (frame + k) % 4 < 3 then
                    put(hx - 2 * k, top + 1, ")", C.orangeDk, C.bg)
                    put(hx + 7 + 2 * k, top + 1, "(", C.orangeDk, C.bg)
                end
            end
        end
        -- Logo: each letter lights as the line reaches it.
        local lit = math.floor(#LOGO * math.max(0, math.min(1, (p - 0.2) / 0.6)) + 0.5)
        local x = lx
        for i = 1, #LOGO do
            local g = BIG[LOGO:sub(i, i)]
            local on = i <= lit
            for r, bits in ipairs(g) do
                for c = 1, #bits do
                    if bits:sub(c, c) == "1" then put(x + c - 1, top + 5 + r, " ", C.paper, on and C.orange or C.dim) end
                end
            end
            x = x + #g[1] + 1
        end
        -- The wire, a pulse running along it.
        local wy = top + 11
        for i = 0, total - 1 do
            local pulse = (i - math.floor(frame * 1.5)) % 12 == 0
            put(lx + i, wy, pulse and "\7" or "-", pulse and C.orangeLt or C.dim, C.bg)
        end
        local typed = math.floor(#TAG * math.max(0, math.min(1, (p - 0.75) / 0.25)) + 0.5)
        if typed > 0 then centre(wy + 1, fit(TAG:sub(1, typed), #TAG), C.paper, C.bg) end
        fill(barX, wy + 2, barW, 1, C.dim)
        fill(barX, wy + 2, math.floor(barW * p + 0.5), 1, C.orange)
        centre(wy + 3, label, C.muted, C.bg)
        centre(H - 1, "Telecontrol v" .. VERSION .. " - Built with Claude Code", C.muted, C.bg)
        centre(H, "for Create: Interoperable telephones", C.dim, C.bg)
        buf.setVisible(true)
        if el >= MAX or (p >= 1 and el >= ANIM + HOLD) or (skipped and el >= 0.2) then break end
        if typed > 0 and not chimed then chimed = true; sound("ok") end
        local ev = nextEvent()
        if ev[1] == "timer" and ev[2] == timer then
            if ringing and frame % 8 == 0 and rung < 3 then rung = rung + 1; sound("ring") end
            timer, armed = os.startTimer(0.05), os.clock()
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            skipped = true
        end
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
    put(x, y, fit(" " .. title, w), C.ink, C.orange)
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
        put(x, y, labels[i], b[2] and C.ink or C.paper, b[2] and C.orange or C.panel)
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

local function prompt(title, message, value, maxLen, allowed)
    value = value or ""
    local w = math.min(W - 4, 40)
    while true do
        drawAll()
        local x, y, bw, bh = box(w, 7, title)
        put(x + 2, y + 2, fit(message, bw - 4), C.ink, C.paper)
        put(x + 2, y + 3, fit(value, bw - 4), C.ink, C.orangeLt)
        local hits = drawButtons({ { "OK", true }, { "Cancel" } }, x + bw - 3, y + bh - 2)
        present(x + 2 + #value, y + 3)
        local ev = nextEvent()
        if ev[1] == "mouse_click" then
            local i = hitTest(hits, ev[3], ev[4])
            if i == 1 then return value elseif i == 2 then return nil end
        elseif ev[1] == "char" or ev[1] == "paste" then
            local add = ev[2]:gsub("%c", "")
            if allowed then add = add:gsub("[^" .. allowed .. "]", "") end
            value = (value .. add):sub(1, maxLen or 30)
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
            local hint = it[2] or ""
            put(x, y + i - 1, fit(" " .. it[1], w - #hint - 1) .. hint .. " ", C.ink, i == cur and C.orange or C.paper)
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

---------------------------------------------------------------- actions

-- Runs a phone call on the worker, then has the poller read the phone again.
local function phoneJob(p, fn)
    enqueue(function()
        fn(p.h)
        p.slowAt = -math.huge
        S.refresh = true
        os.queueEvent("telecontrol_refresh")
    end)
end

local DIAL_WHY = {
    in_call = "That phone is already on a call.", unpowered = "That phone has no power.",
    no_number = "Type a number first.", own_number = "That is this phone's own number.",
    not_found = "No phone with that number on the wire (turn Radio Line on for far ones).",
    busy = "That number is busy.",
}

local function dialNow()
    local p = selPhone()
    if not p then return end
    local number = S.dial
    if number == "" then setStatus("Type a number first.", "error"); sound("error"); return end
    setStatus("Dialling " .. number .. "...")
    phoneJob(p, function(h)
        local ok, why = call(h, "dial", number)
        if ok then setStatus("Calling " .. number .. "..."); addLog(phoneName(p) .. ": dialled " .. number)
        else setStatus(DIAL_WHY[why] or ("Can't call: " .. tostring(why)), "error"); sound("error") end
    end)
end

local function editNumber()
    local p = selPhone()
    if not p then return end
    local area = prompt("Area code", "Area code for " .. phoneName(p) .. " (0-999):", tostring(p.area or 0), 3, "%d")
    if not area or area == "" then return end
    local num = prompt("Number", "Number (digits, # and *, up to 6):", p.localNumber or "", 6, "%d#*")
    if not num then return end
    phoneJob(p, function(h)
        local ok, why = call(h, "setNumber", tonumber(area) or 0, num)
        if ok then setStatus(("Number set: %03d-%s."):format(tonumber(area) or 0, num)); sound("ok")
        else setStatus(why == "taken" and "Another phone already has that number." or tostring(why), "error"); sound("error") end
    end)
end

local function editLabel()
    local p = selPhone()
    if not p then return end
    local v = prompt("Label", "Name for this phone:", p.label or "", LABEL_MAX)
    if not v then return end
    phoneJob(p, function(h) call(h, "setLabel", v); setStatus("Label set.") end)
end

local function tune()
    local ch = prompt("Channel", (settings.exchange and "Channel for the village modems" or "Channel for every modem")
        .. " (0-6000):", tostring(settings.channel), 4, "%d")
    if not ch or ch == "" then return end
    local lvl = prompt("RF level", "Transmit level, 1-32 (12 blocks each):", tostring(settings.level), 2, "%d")
    if not lvl or lvl == "" then return end
    settings.channel = math.max(0, math.min(6000, tonumber(ch) or settings.channel))
    settings.level = math.max(1, math.min(32, tonumber(lvl) or settings.level))
    saveSettings()
    local radios = S.radios
    local lines = localPairs()
    enqueue(function()
        local bad = 0
        -- Exchange: village pair n goes on the band's channel n, the trunk on its own.
        local lineOf = {}
        if settings.exchange then
            for n, p in ipairs(lines) do
                if p.tx then lineOf[p.tx] = n end
                if p.rx then lineOf[p.rx] = n end
            end
        end
        for _, r in ipairs(radios) do
            local trunk = isTrunk(r)
            local ch = trunk and settings.trunkChannel or (settings.channel + (lineOf[r] or 1) - 1)
            if not pcall(r.h.setChannel, ch) then bad = bad + 1 end
            if r.role == "tx" then pcall(r.h.setLevel, trunk and settings.trunkLevel or settings.level) end
            if r.role == "rx" then pcall(r.h.setLevel, math.max(1, r.lvl or 1)) end
        end
        TL.lastDir = -math.huge -- announce again, on the channels just set
        if bad > 0 then setStatus(bad .. " modem(s) unpowered: power them and tune again.", "error")
        else setStatus(("Tuned to CH %d."):format(settings.channel)); sound("ok") end
    end)
end

-- A job on the selected interconnect, then read it again.
local function relayJob(r, fn)
    enqueue(function()
        fn(r.h)
        probeRelay(r)
    end)
end

local function relayBand()
    local r = selRelay()
    if not r or not r.st then return end
    local low = prompt("Band", "Lowest channel (0-6000):", tostring(r.st.low or 0), 4, "%d")
    if not low or low == "" then return end
    local high = prompt("Band", "Highest channel (at most 31 above the lowest):", tostring(r.st.high or low), 4, "%d")
    if not high or high == "" then return end
    low, high = math.max(0, math.min(6000, tonumber(low))), math.max(0, math.min(6000, tonumber(high)))
    if high < low then low, high = high, low end
    relayJob(r, function(h)
        local ok, a, b = pcall(h.setBand, low, high)
        if ok then setStatus(("%s: band %04d-%04d."):format(relayName(r), a or low, b or high)); sound("ok")
        else setStatus("Can't set the band: " .. tostring(a), "error") end
    end)
end

local function relayLevel()
    local r = selRelay()
    if not r or not r.st then return end
    local lvl = prompt("TX level", "Transmit level, 0-32 (0 is silent):", tostring(r.st.level or 16), 2, "%d")
    if not lvl or lvl == "" then return end
    relayJob(r, function(h) call(h, "setLevel", math.max(0, math.min(32, tonumber(lvl)))) end)
end

local function relayArea()
    local r = selRelay()
    if not r or not r.st then return end
    local area = prompt("Area code", "Area code it serves (0-999, blank = every area):",
        r.st.areaCode and tostring(r.st.areaCode) or "", 3, "%d")
    if not area then return end
    relayJob(r, function(h)
        if area == "" then call(h, "setAreaCode") else call(h, "setAreaCode", tonumber(area)) end
    end)
end

local function relayLabel()
    local r = selRelay()
    if not r or not r.st then return end
    local v = prompt("Label", "Interconnect label (up to 16):", r.st.label or "", 16)
    if not v then return end
    relayJob(r, function(h) call(h, "setLabel", (v:gsub("%c", ""))) end)
end

local function relaySwitch()
    local r = selRelay()
    if not r or not r.st then return end
    local on = not r.st.enabled
    relayJob(r, function(h)
        call(h, "setEnabled", on)
        setStatus(relayName(r) .. (on and " switched on." or " switched off."))
    end)
end

-- Exchange setup: area code (blank turns it off), trunk channel and level, trunk pins.
local function exchangeSetup()
    local area = prompt("Exchange", "Area code this exchange serves (blank = not an exchange):",
        settings.exchange and settings.area or "", 3, "%d")
    if area == nil then return end
    if area == "" then
        settings.exchange = false
        TL.ex.on = false
        saveSettings()
        setStatus("Not an exchange any more.")
        return
    end
    local ch = prompt("Trunk", "Trunk channel, shared by every exchange (0-6000):", tostring(settings.trunkChannel), 4, "%d")
    if not ch or ch == "" then return end
    local lvl = prompt("Trunk", "Trunk transmit level, 1-32:", tostring(settings.trunkLevel), 2, "%d")
    if not lvl or lvl == "" then return end
    local pins = prompt("Trunk", "Pins (or sides) the trunk modem halves are cabled to, e.g. 3 4:",
        settings.trunkPins, 30)
    if not pins then return end
    local width = prompt("Village band", "Channels the village's phones use, 1-32 (their band width). One "
        .. "village modem pair per channel: the first pages, the rest are lines:", tostring(settings.width), 2, "%d")
    if not width or width == "" then return end
    settings.width = math.max(1, math.min(32, tonumber(width) or 1))
    settings.exchange = true
    settings.area = tostring(tonumber(area) or 0)
    settings.trunkChannel = math.max(0, math.min(6000, tonumber(ch) or settings.trunkChannel))
    settings.trunkLevel = math.max(1, math.min(32, tonumber(lvl) or settings.trunkLevel))
    settings.trunkPins = pins
    saveSettings()
    TL.ex.area = settings.area
    TL.ex.base = settings.channel
    TL.ex.pairs = #localPairs()
    TL.ex.on = true
    TL.lastDir = -math.huge
    if settings.trunkChannel == settings.channel then
        setStatus("The trunk needs its own channel, not the village's.", "error"); sound("error")
    elseif not trunkTx() then
        setStatus("Exchange " .. settings.area .. " on. No trunk TX on those pins yet: Tune once it is wired.", "error")
    else
        setStatus("Exchange " .. settings.area .. " on. Tune to set the trunk modems' channel.")
    end
    addLog("Exchange " .. settings.area .. ", trunk CH " .. settings.trunkChannel, "radio")
end

local function toggleRadio()
    if not TL.on and not txRadio() then
        setStatus("No transmitter ready: wire a TX station first (Radiotronic shows how).", "error"); sound("error")
        return
    end
    TL.setOn(not TL.on)
    settings.radio = TL.on
    saveSettings()
    setStatus(TL.on and "Radio Line on: far numbers go out over the air." or "Radio Line off.")
    addLog(TL.on and "Radio Line on" or "Radio Line off", "radio")
end

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then fs.delete(STARTUP); setStatus("Telecontrol will no longer start at boot."); return end
    local prog = shell and shell.getRunningProgram() or "telecontrol.lua"
    local f = fs.open(STARTUP, "w")
    if f then f.write(('shell.run("/%s")\n'):format(prog)); f.close() end
    setStatus("Telecontrol starts at boot.")
end

local function menu(x)
    local i = dropdown(x, 2, {
        { "Station name", station():sub(1, 16) },
        { "Sound", settings.sound and "on" or "off" },
        { "Run at boot", autostartOn() and "on" or "off" },
        { "Help", "7" },
        { "Quit", "Ctrl+Q" },
    })
    if i == 1 then
        local v = prompt("Station name", "Other stations show this one as:", settings.station, LABEL_MAX)
        if v then settings.station = v:gsub("%c", ""); saveSettings() end
    elseif i == 2 then settings.sound = not settings.sound; saveSettings()
    elseif i == 3 then toggleAutostart()
    elseif i == 4 then S.tab = "help"
    elseif i == 5 then S.quit = true end
end

local function act(h)
    local id = h.id
    local p = selPhone()
    if PAGES[id] then S.tab = id; return end
    if id == "menu" then menu(h.x1)
    elseif id == "sel" then S.sel = h.i
    elseif id == "rsel" then S.rsel = h.i
    elseif id == "rswitch" then relaySwitch()
    elseif id == "rband" then relayBand()
    elseif id == "rlevel" then relayLevel()
    elseif id == "rarea" then relayArea()
    elseif id == "rlabel" then relayLabel()
    elseif id == "rhang" then
        local r = selRelay()
        if r then relayJob(r, function(hh) call(hh, "hangUp", h.ch) end); addLog(relayName(r) .. ": hung up CH " .. tostring(h.ch)) end
    elseif id == "refresh" then S.rescan = true; os.queueEvent("telecontrol_refresh"); setStatus("Looking for telephones...")
    elseif id == "answer" and p then phoneJob(p, function(hh) call(hh, "answer") end)
    elseif id == "hangup" and p then phoneJob(p, function(hh) call(hh, "hangUp") end)
    elseif id == "auto" and p then phoneJob(p, function(hh) call(hh, "setAutoAnswer", not p.auto) end)
    elseif id == "pulse" and p then phoneJob(p, function(hh) call(hh, "setPulse", not p.pulse) end)
    elseif id == "spk" and p then
        settings.speaker[p.name] = not settings.speaker[p.name] or nil
        saveSettings()
        setStatus(settings.speaker[p.name] and "Speakerphone on." or "Speakerphone off.")
    elseif id == "todial" then S.tab = "dial"
    elseif id == "number" then editNumber()
    elseif id == "label" then editLabel()
    elseif id == "key" then S.dial = (S.dial .. h.k):sub(1, 10); sound("dial", tonumber(h.k) or 6)
    elseif id == "dirpick" then S.dial = h.number
    elseif id == "del" then S.dial = S.dial:sub(1, -2)
    elseif id == "clear" then S.dial = ""
    elseif id == "call" then dialNow()
    elseif id == "voldown" then settings.volume = math.max(0, settings.volume - 0.25); saveSettings()
    elseif id == "volup" then settings.volume = math.min(3, settings.volume + 0.25); saveSettings()
    elseif id == "radio" then toggleRadio()
    elseif id == "tune" then tune()
    elseif id == "exchange" then exchangeSetup() end
end

local TAB_ORDER = { "phones", "dial", "speaker", "radio", "relays", "log", "help" }

local function onKey(k)
    if k == keys.tab then
        local i = 1
        for n, t in ipairs(TAB_ORDER) do if t == S.tab then i = n end end
        S.tab = TAB_ORDER[(i - 1 + (shiftDown and -1 or 1)) % #TAB_ORDER + 1]
        return
    end
    if S.ctrl and k == keys.q then S.quit = true; return end
    if S.tab == "dial" then
        if k == keys.backspace then S.dial = S.dial:sub(1, -2)
        elseif k == keys.enter or k == keys.numPadEnter then dialNow() end
        return
    end
    if S.tab == "log" then
        if k == keys.up then S.logScroll = S.logScroll + 1 elseif k == keys.down then S.logScroll = math.max(0, S.logScroll - 1) end
        return
    end
    if S.tab == "help" then
        if k == keys.up then S.helpScroll = S.helpScroll - 1 elseif k == keys.down then S.helpScroll = S.helpScroll + 1 end
        return
    end
    if S.tab == "relays" then
        if k == keys.up then S.rsel = math.max(1, S.rsel - 1)
        elseif k == keys.down then S.rsel = math.min(math.max(1, #S.relays), S.rsel + 1) end
        return
    end
    if k == keys.up then S.sel = math.max(1, S.sel - 1)
    elseif k == keys.down then S.sel = math.min(math.max(1, #S.phones), S.sel + 1) end
end

local function onChar(c)
    if S.ctrl then return end
    if S.tab == "dial" then
        if c:match("[%d#%*%-]") then S.dial = (S.dial .. c):sub(1, 10); sound("dial", tonumber(c) or 6) end
        return
    end
    local n = tonumber(c)
    if n and TAB_ORDER[n] then S.tab = TAB_ORDER[n]; return end
    local p = selPhone()
    c = c:lower()
    if S.tab == "phones" and p then
        if c == "a" then act({ id = "answer" }) elseif c == "h" then act({ id = "hangup" })
        elseif c == "d" then S.tab = "dial" elseif c == "r" then act({ id = "refresh" }) end
    elseif S.tab == "radio" then
        if c == "r" then toggleRadio() elseif c == "t" then tune() elseif c == "x" then exchangeSetup() end
    elseif S.tab == "relays" then
        if c == "o" then relaySwitch() elseif c == "b" then relayBand() elseif c == "l" then relayLevel()
        elseif c == "a" then relayArea() elseif c == "n" then relayLabel() elseif c == "r" then act({ id = "refresh" }) end
    end
end

---------------------------------------------------------------- coroutines

-- Finds phones, radios and speakers and reads them; every read is a server-thread
-- call, so this runs beside the UI and never eats its events.
local function poller()
    findSpeakers()
    local lastDiscover, lastRadio, round = -math.huge, -math.huge, 0
    while true do
        round = round + 1
        if S.rescan or os.clock() - lastDiscover >= 5 then
            local manual = S.rescan
            S.rescan = false
            discoverPhones()
            discoverRelays()
            TL.phones = S.phones
            local before = #S.radios
            discoverRadios()
            if #S.radios ~= before then lastRadio = -math.huge end
            if manual then findSpeakers() end
            lastDiscover = os.clock()
            if manual then
                setStatus(("Found %d telephone%s, %d interconnect%s."):format(#S.phones, #S.phones == 1 and "" or "s",
                    #S.relays, #S.relays == 1 and "" or "s"))
            end
        end
        S.refresh = false
        local sp = selPhone()
        if S.tab == "dial" and sp and (not sp.reachAt or os.clock() - sp.reachAt > 5) then
            sp.reach = call(sp.h, "listReachable") or {}
            sp.reachAt = os.clock()
        end
        for _, p in ipairs(S.phones) do probePhone(p, os.clock() - p.slowAt >= 5) end
        for _, r in ipairs(S.relays) do probeRelay(r) end
        if os.clock() - lastRadio >= 2 then
            for _, r in ipairs(S.radios) do probeRadio(r) end
            lastRadio = os.clock()
            TL.ex.base = settings.channel
            TL.ex.pairs = settings.exchange and #localPairs() or 1
        end
        S.scanned = true
        os.queueEvent("telecontrol_polled")
        local t = os.startTimer(1)
        while not S.rescan and not S.refresh do
            local e, a = os.pullEvent()
            if e == "timer" and a == t then break end
            if e == "peripheral" or e == "peripheral_detach" then S.rescan = true end
        end
    end
end

local function worker()
    while true do
        local job = table.remove(S.jobs, 1)
        if job then
            local ok, err = pcall(job)
            if not ok then setStatus("Error: " .. tostring(err), "error") end
            os.queueEvent("telecontrol_redraw")
        else
            os.pullEvent("telecontrol_job")
        end
    end
end

local function ui()
    S.tickTimer = os.startTimer(TICK)
    splash({
        { 0.00, "Picking up the line..." },
        { 0.25, "", function()
            if not S.scanned then return "Looking for telephones..." end
            local n = #S.phones
            return n == 0 and "No telephone cabled yet" or ("Found %d telephone%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.55, "", function()
            local n = #S.radios
            return n == 0 and "No radio modem - wired calls only" or ("Found %d radio modem%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.80, "Checking the dial tone..." },
        { 1.00, "Dial tone!" },
    })
    TL.ex.area, TL.ex.on, TL.ex.base = settings.area, settings.exchange, settings.channel
    if settings.radio then TL.setOn(true) end
    setStatus(#S.phones == 0 and "No telephone found - cable a phone's tap to a signal pin." or "Ready.")
    local lastTab = S.tab
    while not S.quit do
        if S.tab ~= lastTab then
            lastTab = S.tab
            -- The Dial page's directory is read by the poller: wake it now.
            if S.tab == "dial" then S.refresh = true; os.queueEvent("telecontrol_refresh") end
        end
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "timer" and a == S.flashTimer then
            S.flash = nil
        elseif e == "mouse_click" then
            local _, h = hitTest(S.navHits, b, c)
            if not h then _, h = hitTest(S.hits, b, c) end
            if h then
                if h.button or h.id == "menu" then
                    S.flash, S.flashUntil = h.id == "key" and ("key" .. h.k) or h.id, os.clock() + 0.2
                    S.flashTimer = os.startTimer(0.25)
                    render()
                end
                act(h)
            end
        elseif e == "mouse_scroll" then
            if S.tab == "log" then S.logScroll = math.max(0, S.logScroll - a * 2)
            elseif S.tab == "help" then S.helpScroll = S.helpScroll + a * 2
            elseif S.tab == "dial" then S.dirScroll = math.max(0, S.dirScroll + a)
            elseif S.tab == "relays" then S.rsel = math.max(1, math.min(#S.relays, S.rsel + a))
            else S.sel = math.max(1, math.min(#S.phones, S.sel + a)) end
        elseif e == "key" then onKey(a)
        elseif e == "char" then onChar(a)
        elseif e == "paste" and S.tab == "dial" then S.dial = (S.dial .. a:gsub("[^%d#%*%-]", "")):sub(1, 10)
        end
    end
end

local function main()
    if not fs.exists("telecontrol") then fs.makeDir("telecontrol") end
    loadSettings()
    wireTeleLink()
    for c, rgb in pairs(PALETTE) do
        native.setPaletteColour(c, rgb)
        buf.setPaletteColour(c, rgb)
    end
    parallel.waitForAny(ui, poller, worker)
end

local ok, err = pcall(main)
if TL.on then
    -- Leave no phone holding a radio call nobody carries any more.
    for _, p in ipairs(S.phones) do pcall(p.h.setExternalRouting, false) end
end
for c in pairs(PALETTE) do native.setPaletteColour(c, term.nativePaletteColour(c)) end
term.redirect(native)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
native.setCursorBlink(true)
if not ok and err ~= "Terminated" then printError("Telecontrol crashed: " .. tostring(err)) end
