-- Frostfire: watch and run CIO Thermostats from a computer.
--
-- Cable a Thermostat's data pin (under its frame, there with the C:EE addon
-- installed) to this computer's signal pin with a Peripheral Cable, and
-- Frostfire finds it. Climate: the room's temperature in big digits, the
-- target, on / off, whether it is heating or cooling and how hard, what the
-- units draw, and quick presets. Room: the room's size, heat flows, where the
-- heat escapes (open doors and gaps, into a sealed room or to the outside),
-- its label and role (thermostat or auxiliary thermometer). Vents: the zone's
-- venters, to open, shut or limit. Zone: TURBO and AUTO DOORS for the zone,
-- its doors, and the EFFICIENCY advice (can the units hold the target, and
-- what to add). History: the temperature against the target over the last
-- minutes. Program: a daily schedule (game time) that sets every thermostat.
--
-- Temperatures follow the thermostat's own scale (C or F). Settings live in
-- /frostfire/settings.lua.

local VERSION = "1.2.1"
local SETTINGS_FILE = "frostfire/settings.lua"
local STARTUP = "startup/frostfire.lua"
local HISTORY = 45          -- graph columns
local SAMPLE = 2            -- seconds per column

local DEFAULTS = {
    sound = true,
    presets = { { name = "Comfort", t = 21 }, { name = "Eco", t = 17 }, { name = "Boost", t = 24 } },
    program = {},           -- { on = bool, time = hours 0-24, action = "off" | preset index }
}
local settings = {}

-- Theme: ember orange and flame against icy blues and frosty whites, on a
-- deep winter-night navy. Nothing is pure white, so the C:EE mouse pointer
-- stays visible.
local C = {
    bg = colours.black, panel = colours.grey, dim = colours.brown, muted = colours.lightGrey,
    paper = colours.lime, ink = colours.purple,
    ice = colours.lightBlue, iceDk = colours.blue, frost = colours.cyan,
    ember = colours.orange, emberDk = colours.magenta, flame = colours.yellow,
    red = colours.red, green = colours.green,
}
local PALETTE = {
    [C.bg] = 0x0E1824, [C.panel] = 0x182736, [C.dim] = 0x2A3F55, [C.muted] = 0x8EA6BD,
    [C.paper] = 0xE6F1F8, [C.ink] = 0x0A121B,
    [C.ice] = 0x6CCBF2, [C.iceDk] = 0x2B6F9E, [C.frost] = 0xBFE8FA,
    [C.ember] = 0xFF7F2A, [C.emberDk] = 0x9C4517, [C.flame] = 0xFFC25C,
    [C.red] = 0xE8473A, [C.green] = 0x6FCF8E,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local S = {
    tab = "climate", stats = {}, sel = 1, quit = false, status = "", statusKind = "info",
    hits = {}, navHits = {}, jobs = {}, rescan = false, scanned = false, refresh = false,
    log = {}, logScroll = 0, flash = nil, flashUntil = 0, helpScroll = 0, holeScroll = 0,
    lastClock = nil, ventSel = 1, ventScroll = 0, edit = nil,
}

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

local function enqueue(fn)
    S.jobs[#S.jobs + 1] = fn
    os.queueEvent("frostfire_job")
end

local function addLog(text, kind)
    table.insert(S.log, { t = textutils.formatTime(os.time(), true), text = text, kind = kind })
    while #S.log > 200 do table.remove(S.log, 1) end
    S.logScroll = 0
end

---------------------------------------------------------------- text

local function fit(s, w)
    s = tostring(s)
    if w <= 0 then return "" end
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

local function clockText(hours)
    hours = hours % 24
    local h = math.floor(hours)
    local m = math.floor((hours - h) * 60 + 0.5)
    if m == 60 then h, m = (h + 1) % 24, 0 end
    return ("%02d:%02d"):format(h, m)
end

---------------------------------------------------------------- settings

local function copy(v)
    if type(v) ~= "table" then return v end
    local t = {}
    for k, x in pairs(v) do t[k] = copy(x) end
    return t
end

local function loadSettings()
    settings = {}
    for k, v in pairs(DEFAULTS) do settings[k] = copy(v) end
    if not fs.exists(SETTINGS_FILE) then return end
    local f = fs.open(SETTINGS_FILE, "r")
    if not f then return end
    local data = textutils.unserialize(f.readAll() or "")
    f.close()
    if type(data) ~= "table" then return end
    for k, v in pairs(DEFAULTS) do
        if type(data[k]) == type(v) then settings[k] = data[k] end
    end
    -- Keep three well-formed presets whatever the file says.
    for i, d in ipairs(DEFAULTS.presets) do
        local p = settings.presets[i]
        if type(p) ~= "table" or type(p.t) ~= "number" then settings.presets[i] = copy(d)
        elseif type(p.name) ~= "string" then p.name = d.name end
    end
    local prog = {}
    for _, e in ipairs(settings.program) do
        if type(e) == "table" and type(e.time) == "number" then
            prog[#prog + 1] = { on = e.on ~= false, time = e.time % 24, action = e.action == "off" and "off" or (tonumber(e.action) or 1) }
        end
    end
    settings.program = prog
end

local function saveSettings()
    local f = fs.open(SETTINGS_FILE, "w")
    if f then f.write(textutils.serialize(settings)); f.close() end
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
end

local SOUNDS = {
    click = { cee = "computercraft_cee_addon:relay", notes = { { "hat", 12 } }, volume = 0.5 },
    warm = { notes = { { "flute", 10 }, { "flute", 14 } }, volume = 0.6 },
    cool = { notes = { { "chime", 18 }, { "chime", 22 } }, volume = 0.6 },
    chime = { notes = { { "chime", 13 }, { "chime", 20 } }, volume = 0.6 },
    alarm = { notes = { { "bell", 20 }, { "bell", 14 } } },
    tick = { notes = { { "hat", 18 } }, volume = 0.3 },
}

local function sound(name)
    if not settings.sound or not SPK.list or #SPK.list == 0 or #S.jobs > 6 then return end
    local s = SOUNDS[name]
    enqueue(function()
        for _, sp in ipairs(SPK.list) do
            if SPK.ceeSounds and s.cee then pcall(sp.playSound, s.cee, s.volume or 1, 1)
            else for _, n in ipairs(s.notes) do pcall(sp.playNote, n[1], s.volume or 1, n[2]) end end
        end
    end)
end

---------------------------------------------------------------- thermostats

local function call(h, name, ...)
    local f = h and h[name]
    if type(f) ~= "function" then return nil end
    local ok, a, b, c = pcall(f, ...)
    if ok then return a, b, c end
    return nil, a
end

local function statName(t)
    local label = t.s and t.s.label
    if type(label) == "string" and label ~= "" then return label end
    local n = t.name:match("_(%d+)$")
    return "Room " .. (n or t.name)
end

-- An auxiliary thermometer: no setting of its own, it reports its spot to the network's thermostat.
local function isSensor(t) return t and t.s and t.s.role == "thermometer" end

-- Thermostats are the ones mounted on this computer's sides by their Peripheral Cable.
local function discover()
    local list, old = {}, {}
    for _, t in ipairs(S.stats) do old[t.name] = t end
    for _, n in ipairs(peripheral.getNames()) do
        if peripheral.getType(n) == "cio_thermostat" then
            local t = old[n] or { name = n, hist = {} }
            t.h = peripheral.wrap(n)
            list[#list + 1] = t
        end
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    local selName = S.stats[S.sel] and S.stats[S.sel].name
    S.stats = list
    S.sel = 1
    for i, t in ipairs(list) do if t.name == selName then S.sel = i end end
end

local function probe(t, wantRoom, wantVents, wantZone)
    local s = call(t.h, "getStatus")
    if type(s) ~= "table" then t.lost = true; return end
    t.lost = false
    t.prev = t.s
    t.s = s
    t.prevReal = t.real
    t.real = { turbo = s.turbo, autoDoors = s.autoDoors }
    if not t.range then t.range = call(t.h, "getRange") or { min = -20, max = 60 } end
    if wantRoom and (not t.roomAt or os.clock() - t.roomAt >= 5) then
        t.room = call(t.h, "getRoom") or t.room
        t.escapes = call(t.h, "getEscapes") or t.escapes
        t.net = call(t.h, "getNetwork") or t.net
        t.roomAt = os.clock()
    end
    if wantVents and (not t.ventsAt or os.clock() - t.ventsAt >= 2) then
        t.venters = call(t.h, "getVenters") or t.venters
        t.ventsAt = os.clock()
    end
    -- The Zone page: doors every 2 s, the advice (a heavier call) every 5 s.
    if wantZone then t.turboInfo = call(t.h, "getTurbo") or t.turboInfo end
    if wantZone and (not t.doorsAt or os.clock() - t.doorsAt >= 2) then
        t.doors = call(t.h, "getDoors") or t.doors
        t.doorsAt = os.clock()
    end
    if wantZone and (not t.adviceAt or os.clock() - t.adviceAt >= 5) then
        t.advice = call(t.h, "getAdvice") or t.advice
        t.adviceAt = os.clock()
    end
    if not t.sampledAt or os.clock() - t.sampledAt >= SAMPLE then
        t.sampledAt = os.clock()
        local hist = t.hist
        hist[#hist + 1] = { room = s.temperature, target = s.target, outside = s.outside, on = s.on }
        while #hist > HISTORY do table.remove(hist, 1) end
    end
end

local function selStat() return S.stats[S.sel] end

-- Display units follow the thermostat's own scale.
local function fahrenheit(t) return t and t.s and t.s.fahrenheit end
local function toUnit(t, c)
    if c == nil then return nil end
    return fahrenheit(t) and (c * 9 / 5 + 32) or c
end
local function unit(t) return fahrenheit(t) and "\176F" or "\176C" end
local function temp(t, c)
    if c == nil then return "--" end
    return ("%.1f%s"):format(toUnit(t, c), unit(t))
end

-- Watts as "300 W" or "4.2 kW".
local function kw(w)
    w = w or 0
    if w >= 1000 then return ("%.1f kW"):format(w / 1000) end
    return ("%d W"):format(math.floor(w + 0.5))
end

-- Colour of a temperature, cold to hot.
local function tempColour(c)
    if c == nil then return C.muted end
    if c < 0 then return C.iceDk elseif c < 12 then return C.ice elseif c < 18 then return C.frost
    elseif c < 24 then return C.paper elseif c < 30 then return C.flame end
    return C.ember
end

local MODE = {
    heating = { "HEATING", C.ember, C.ink }, cooling = { "COOLING", C.ice, C.ink },
    ventilating = { "VENTING", C.frost, C.ink }, idle = { "IDLE", C.panel, C.paper }, off = { "OFF", C.panel, C.muted },
}
local function modeLook(m) return MODE[m or "off"] or { tostring(m):upper(), C.panel, C.paper } end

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

local function button(x, y, label, id, style, extra)
    local s = " " .. label .. " "
    local pressed = S.flash == id and os.clock() < S.flashUntil
    local fg, bg = C.paper, C.dim
    if style == "ember" then fg, bg = C.ink, C.ember
    elseif style == "ice" then fg, bg = C.ink, C.ice
    elseif style == "frost" then fg, bg = C.ink, C.frost end
    if pressed then fg, bg = C.ink, C.paper end
    put(x, y, s, fg, bg)
    local hit = { x1 = x, x2 = x + #s - 1, y = y, id = id, button = true }
    if extra then for k, v in pairs(extra) do hit[k] = v end end
    S.hits[#S.hits + 1] = hit
    return x + #s + 1
end

local function tick(x, y, on, label, id, extra)
    put(x, y, on and "[\215]" or "[ ]", on and C.flame or C.muted, C.bg)
    put(x + 4, y, label, C.paper, C.bg)
    local hit = { x1 = x, x2 = x + 3 + #label, y = y, id = id, button = true }
    if extra then for k, v in pairs(extra) do hit[k] = v end end
    S.hits[#S.hits + 1] = hit
    return x + 5 + #label + 1
end

local function meter(x, y, w, frac, colour)
    frac = math.max(0, math.min(1, frac or 0))
    fill(x, y, w, 1, C.panel)
    fill(x, y, math.floor(w * frac + 0.5), 1, colour)
end

-- Big 3x5 digits.
local DIG = {
    ["0"] = { "111", "101", "101", "101", "111" }, ["1"] = { "010", "110", "010", "010", "111" },
    ["2"] = { "111", "001", "111", "100", "111" }, ["3"] = { "111", "001", "011", "001", "111" },
    ["4"] = { "101", "101", "111", "001", "001" }, ["5"] = { "111", "100", "111", "001", "111" },
    ["6"] = { "111", "100", "111", "101", "111" }, ["7"] = { "111", "001", "010", "010", "010" },
    ["8"] = { "111", "101", "111", "101", "111" }, ["9"] = { "111", "101", "111", "001", "111" },
    ["."] = { "0", "0", "0", "0", "1" }, ["-"] = { "000", "000", "111", "000", "000" },
}

local function bigText(x, y, text, colour)
    for i = 1, #text do
        local g = DIG[text:sub(i, i)]
        if g then
            for r, bits in ipairs(g) do
                for c = 1, #bits do
                    if bits:sub(c, c) == "1" then put(x + c - 1, y + r - 1, " ", colour, colour) end
                end
            end
            x = x + #g[1] + 1
        end
    end
    return x
end

local TABS = { { "Climate", "climate" }, { "Room", "room" }, { "Vents", "vents" }, { "Zone", "zone" }, { "History", "history" }, { "Program", "program" }, { "Log", "log" } }

local function drawNav()
    fill(1, 1, W, 1, C.bg)
    put(1, 1, " FROST", C.ink, C.ice)
    put(7, 1, "FIRE ", C.ink, C.ember)
    local heating, cooling = 0, 0
    for _, t in ipairs(S.stats) do
        local m = t.s and t.s.mode
        if m == "heating" then heating = heating + 1 elseif m == "cooling" then cooling = cooling + 1 end
    end
    local t = selStat()
    local right = {
        { heating > 0 and (" \30%d "):format(heating) or "", C.ember },
        { cooling > 0 and (" \31%d "):format(cooling) or "", C.ice },
        { t and t.s and (" " .. temp(t, t.s.temperature) .. " ") or "", t and t.s and tempColour(t.s.temperature) or C.muted },
        { " Options ", C.ink },
    }
    local w = 0
    for _, r in ipairs(right) do w = w + #r[1] end
    local x = W - w + 1
    S.navHits = {}
    for i, r in ipairs(right) do
        local menuChip = i == #right
        local pressed = menuChip and S.flash == "menu" and os.clock() < S.flashUntil
        put(x, 1, r[1], menuChip and C.ink or r[2], menuChip and (pressed and C.paper or C.frost) or C.bg)
        if menuChip then S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #r[1] - 1, y = 1, id = "menu" } end
        x = x + #r[1]
    end
    fill(1, 2, W, 1, C.panel)
    x = 1
    for _, tb in ipairs(TABS) do
        local sel = S.tab == tb[2]
        local label = " " .. tb[1] .. " "
        put(x, 2, label, sel and C.ink or C.paper, sel and C.frost or C.panel)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, y = 2, id = tb[2] }
        x = x + #label   -- the labels' own spaces part them: seven tabs fill a 51-wide screen
    end
end

local function drawStatus()
    fill(1, H, W, 1, C.panel)
    local col = S.statusKind == "error" and C.red or (S.statusKind == "warm" and C.flame or (S.statusKind == "cool" and C.ice or C.paper))
    put(2, H, fit(S.status, W - 2), col, C.panel)
end

local function noStats(top)
    local msg = {
        "No Thermostat found.",
        "",
        "Run a Peripheral Cable from a Thermostat's",
        "data pin (under its frame) to one of this",
        "computer's signal pins, then press Refresh.",
    }
    for i, l in ipairs(msg) do centre(top + 2 + i, l, i == 1 and C.flame or C.paper, C.bg) end
    button(math.floor(W / 2) - 5, top + 9, "Refresh", "refresh", "frost")
end

-- The thermostat list down the left of the Climate and Room pages.
local LW = 14
local function drawList(top)
    fill(1, top, LW, H - top, C.panel)
    for i, t in ipairs(S.stats) do
        local y = top + i - 1
        if y > H - 3 then break end
        local sel = i == S.sel
        local s = t.s or {}
        local dot = t.lost and C.muted or (s.mode == "heating" and C.ember or (s.mode == "cooling" and C.ice or (s.on and C.green or C.muted)))
        if s.leaksOutside then dot = C.red end
        put(1, y, isSensor(t) and " \4" or " \7", dot, sel and C.ink or C.panel)
        put(3, y, fit(" " .. statName(t), LW - 2), sel and C.ink or C.paper, sel and C.frost or C.panel)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = LW, y = y, id = "sel", i = i }
    end
    button(2, H - 2, "Refresh", "refresh")
end

---------------------------------------------------------------- page: climate

local function drawClimate()
    local top = 3
    if #S.stats == 0 then noStats(top); return end
    drawList(top)
    local t = selStat()
    local s = t.s
    local x = LW + 3
    if not s then put(x, top + 2, "Reading the thermostat...", C.muted, C.bg); return end
    if t.lost then put(x, top + 2, "This thermostat stopped answering.", C.red, C.bg); return end
    -- The room in big digits, coloured against the target.
    local room = s.temperature
    local col = C.paper
    if room and s.on then
        if room > s.target + 0.5 then col = C.ember elseif room < s.target - 0.5 then col = C.ice end
    elseif room then col = tempColour(room) end
    local text = room and ("%.1f"):format(toUnit(t, room)) or "--"
    bigText(x, top + 1, text, col)
    local rx = W - 12
    put(rx, top + 1, "ROOM", C.muted, C.bg)
    put(rx + 5, top + 1, unit(t), col, C.bg)
    put(rx, top + 3, "Outside", C.muted, C.bg)
    put(rx, top + 4, fit(temp(t, s.outside), 12), tempColour(s.outside), C.bg)
    -- The scale: a thermometer from the dial's min to its max.
    local lo, hi = t.range.min or -20, t.range.max or 60
    local bw = W - x - 1
    local function pos(c) return x + math.floor((math.max(lo, math.min(hi, c)) - lo) / (hi - lo) * (bw - 1) + 0.5) end
    for i = 0, bw - 1 do
        local c = lo + (hi - lo) * i / (bw - 1)
        local filled = room and c <= room
        put(x + i, top + 7, " ", C.ink, filled and tempColour(c) or C.panel)
    end
    fill(x, top + 8, bw, 1, C.bg)
    put(x, top + 8, tostring(math.floor(toUnit(t, lo) + 0.5)), C.muted, C.bg)
    local hiText = tostring(math.floor(toUnit(t, hi) + 0.5))
    put(x + bw - #hiText, top + 8, hiText, C.muted, C.bg)
    if s.outside then put(pos(s.outside), top + 8, "o", C.muted, C.bg) end
    put(pos(s.target), top + 8, "\30", s.on and C.flame or C.muted, C.bg)
    -- Target and switch (a sensor shows the network's target; it is set on a thermostat).
    put(x, top + 10, "Target", C.muted, C.bg)
    local bx
    if isSensor(t) then
        put(x + 7, top + 10, fit(temp(t, s.target) .. "  (sensor)", W - x - 7), C.flame, C.bg)
    else
        bx = button(x + 7, top + 10, "-", "target", "ice", { dir = -1 })
        put(bx - 1, top + 10, " " .. fit(temp(t, s.target), 7) .. " ", C.flame, C.bg)
        button(bx + 8, top + 10, "+", "target", "ember", { dir = 1 })
        local sw = s.on and " ON  \7" or " OFF  "
        put(W - 7, top + 10, sw, s.on and C.ink or C.paper, s.on and C.frost or C.dim)
        S.hits[#S.hits + 1] = { x1 = W - 7, x2 = W - 1, y = top + 10, id = "power", button = true }
    end
    -- What it is doing.
    local look = modeLook(s.mode)
    put(x, top + 11, " " .. look[1] .. " ", look[3], look[2])
    local note, noteCol = "", C.muted
    if s.leaksOutside then note, noteCol = "escaping outside!", C.red
    elseif s.leaksIntoSealedRoom then note, noteCol = "spills next door", C.flame
    elseif s.majorLeak then note, noteCol = "major leak!", C.red
    elseif (s.leakFaces or 0) > 0 then note = s.leakFaces .. " leaky faces"
    elseif (s.doorGrace or 0) > 0 then note, noteCol = ("door open, %d s"):format(s.doorGrace), C.flame
    elseif s.settling then note = ("settling %d%%"):format(s.settling)
    elseif s.turbo == "on" and s.on then note, noteCol = "TURBO", C.ember end
    put(x + #look[1] + 3, top + 11, fit(note, W - x - #look[1] - 3), noteCol, C.bg)
    if isSensor(t) then
        put(x, top + 12, fit("Room average " .. temp(t, s.average), W - x), C.paper, C.bg)
        local nr = s.networkRooms or 1
        put(x, top + 13, fit(nr > 1 and ("Zone of %d rooms: %d cold, %d warm"):format(nr, s.roomsCold or 0, s.roomsWarm or 0)
            or "Its zone is this room", W - x), ((s.roomsCold or 0) + (s.roomsWarm or 0)) > 0 and C.flame or C.muted, C.bg)
        return
    end
    put(x, top + 12, "Heat", C.muted, C.bg)
    meter(x + 5, top + 12, 12, s.heaterThrottle, C.ember)
    put(x + 18, top + 12, fit(("%d%% %d radiator%s"):format(math.floor((s.heaterThrottle or 0) * 100 + 0.5), s.heaters or 0,
        (s.heaters or 0) == 1 and "" or "s"), W - x - 18), C.paper, C.bg)
    put(x, top + 13, "Cool", C.muted, C.bg)
    -- The units' draw against what they could all draw together (the panel's DRAW row).
    local max = s.maxWatts or 0
    local acFrac = max > 0 and (s.watts or 0) / max or ((s.acMotors or 0) > 0 and (s.acMotorsOn or 0) / s.acMotors or 0)
    meter(x + 5, top + 13, 12, acFrac, C.ice)
    local draw = ("%d/%d AC %s"):format(s.acMotorsOn or 0, s.acMotors or 0, kw(s.watts))
    if max > 0 then draw = draw .. (" %d%%"):format(math.floor(acFrac * 100 + 0.5)) end
    put(x + 18, top + 13, fit(draw, W - x - 18), C.paper, C.bg)
    -- Presets.
    bx = LW + 2
    for i, p in ipairs(settings.presets) do
        bx = button(bx, H - 2, p.name, "preset", i == 1 and "ember" or (i == 2 and "ice" or "frost"), { i = i })
    end
    button(bx, H - 2, "Off", "poweroff")
end

---------------------------------------------------------------- page: room

local function drawRoom()
    local top = 3
    if #S.stats == 0 then noStats(top); return end
    drawList(top)
    local t = selStat()
    local s, r = t.s, t.room
    local x = LW + 3
    local rw = W - x
    if not s then return end
    put(x, top + 1, fit(statName(t) .. " - " .. (s.roomBlocks or 0) .. " air blocks", rw), C.flame, C.bg)
    -- Who it is: label (renamed in place), role, the door option.
    if S.edit and S.edit.t == t then
        put(x, top + 2, "Label", C.muted, C.bg)
        put(x + 6, top + 2, fit(S.edit.text .. "_", rw - 18), C.ink, C.paper)
        local ex = button(W - 11, top + 2, "OK", "rename_ok", "frost")
        button(ex - 1, top + 2, "X", "rename_cancel")
    else
        put(x, top + 2, fit("Label " .. ((s.label and s.label ~= "") and s.label or "(none)"), rw - 9), C.paper, C.bg)
        button(W - 8, top + 2, "Rename", "rename")
    end
    put(x, top + 3, "Role", C.muted, C.bg)
    local rx = button(x + 5, top + 3, "Thermostat", "role", isSensor(t) and nil or "frost", { sensor = false })
    rx = button(rx, top + 3, "Sensor", "role", isSensor(t) and "frost" or nil, { sensor = true })
    tick(x, top + 4, s.ignoreNetworkDoors ~= false, "Skip doors into its zone", "ignore")
    local nr = s.networkRooms or 1
    put(x, top + 5, fit(nr > 1 and ("Zone %d rooms %d sensors: %d cold %d warm"):format(nr, s.sensors or 1,
        s.roomsCold or 0, s.roomsWarm or 0) or ("%d sensor%s; zone = this room"):format(s.sensors or 1,
        (s.sensors or 1) == 1 and "" or "s"), rw), ((s.roomsCold or 0) + (s.roomsWarm or 0)) > 0 and C.flame or C.muted, C.bg)
    if not r then put(x, top + 7, "Reading the room...", C.muted, C.bg); return end
    put(x, top + 6, fit(("Heat %.1f Cool %.1f Loss %.1f/deg"):format(r.heating or 0, r.cooling or 0, r.loadHeating or 0), rw),
        C.paper, C.bg)
    -- Where the heat goes (red: to the outside, yellow: into a sealed room), then the holes.
    local lines = {}
    for _, e in ipairs(t.escapes or {}) do
        local what = (e.through == "door" and "Open door" or "Gap") .. (e.into == "outside" and "  outside" or "  sealed room")
        lines[#lines + 1] = { fit(("%s (%d %s)"):format(what, e.size or 0, e.into == "outside" and "faces" or "blocks"), rw),
            e.into == "outside" and C.red or C.flame }
    end
    for _, h in ipairs(r.holes or {}) do
        lines[#lines + 1] = { fit(("Hole %-5s %3d face%s  %s%s"):format(h.facing or "?", h.area or 0, (h.area or 0) == 1 and " " or "s",
            h.kind or "", h.major and "  MAJOR" or ""), rw), h.major and C.red or C.paper }
    end
    if #lines == 0 then lines[1] = { "Sealed: nothing escapes.", C.green } end
    local rows = H - 3 - (top + 7) + 1
    S.holeScroll = math.max(0, math.min(S.holeScroll, #lines - rows))
    for i = 1, rows do
        local l = lines[i + S.holeScroll]
        if not l then break end
        put(x, top + 6 + i, l[1], l[2], C.bg)
    end
    button(LW + 2, H - 2, "Climate", "climate")
end

---------------------------------------------------------------- page: vents

local function ventLine(v)
    local state = v.closed and "SHUT" or ("%3d%%"):format(math.floor((v.damper or 0) * 100 + 0.5))
    local lim = v.limit and ("max%3d%%"):format(math.floor(v.limit * 100 + 0.5)) or "auto   "
    local who = (v.sensor and v.sensor ~= "") and v.sensor or (v.sensorRole or "-")
    return ("#%-2d %s %s %-5s %s"):format(v.id, state, lim, v.air or "", who)
end

local function drawVents()
    local top = 3
    if #S.stats == 0 then noStats(top); return end
    drawList(top)
    local t = selStat()
    local x = LW + 3
    local rw = W - x
    local vs = t.venters
    put(x, top + 1, fit("Venters of " .. statName(t) .. "'s zone", rw), C.flame, C.bg)
    if not vs then put(x, top + 3, "Reading the venters...", C.muted, C.bg); return end
    if #vs == 0 then put(x, top + 3, fit("No venters in these rooms.", rw), C.muted, C.bg); return end
    S.ventSel = math.max(1, math.min(S.ventSel, #vs))
    local rows = H - 3 - (top + 2)
    S.ventScroll = math.max(0, math.min(S.ventScroll, #vs - rows))
    S.ventScroll = math.max(S.ventScroll, S.ventSel - rows)
    S.ventScroll = math.min(S.ventScroll, S.ventSel - 1)
    for i = 1, rows do
        local k = i + S.ventScroll
        local v = vs[k]
        if not v then break end
        local sel = k == S.ventSel
        local col = v.closed and C.muted or (v.air == "hot" and C.ember or (v.air == "cold" and C.ice or (v.air == "steam" and C.flame or C.paper)))
        put(x, top + 1 + i, fit(ventLine(v), rw), sel and C.ink or col, sel and C.frost or C.bg)
        S.hits[#S.hits + 1] = { x1 = x, x2 = W, y = top + 1 + i, id = "vsel", i = k }
    end
    local v = vs[S.ventSel]
    local bx = button(LW + 2, H - 2, v.closed and "Open" or "Shut", "vtoggle", v.closed and "ember" or "ice")
    bx = button(bx, H - 2, "-", "vlim", "ice", { dir = -1 })
    bx = button(bx, H - 2, "+", "vlim", "ember", { dir = 1 })
    button(bx, H - 2, "Auto", "vauto")
end

---------------------------------------------------------------- page: zone

-- The EFFICIENCY tab's advice as sentences, and the colour of the first one.
local VERDICT = { easy = C.green, tight = C.flame, short = C.red, nothing = C.red, idle = C.frost, no_data = C.muted }

local function adviceLines(t, a)
    local v = a.verdict or "no_data"
    local way = a.way == "cool" and "cool" or "heat"
    local out = {}
    local target = temp(t, a.target)
    if v == "no_data" then out[1] = "Reading the zone: the advice comes once its rooms are measured."
    elseif v == "idle" then out[1] = ("At %s already: nothing to %s."):format(target, way)
    elseif v == "nothing" then
        out[1] = ("Nothing here can %s this zone. Add an HVAC unit with venters in these rooms."):format(way)
    elseif v == "easy" then
        out[1] = ("Easy: holding %s takes %d%% of the units' power, %.1f kW."):format(target, a.percent or 0, a.kw or 0)
    elseif v == "tight" then
        out[1] = ("Tight: holding %s takes %d%% of the units' power, %.1f kW; open doors set it back."):format(target,
            a.percent or 0, a.kw or 0)
    else
        out[1] = ("Short: the units can't %s it to %s; they settle near %s."):format(way, target, temp(t, a.settle))
    end
    if v ~= "no_data" then
        out[#out + 1] = ("Need %d HU/t, units give %d HU/t; %d venters, %d blocks."):format(math.floor((a.need or 0) + 0.5),
            math.floor((a.deliver or 0) + 0.5), a.venters or 0, a.volume or 0)
    end
    if (v == "easy" or v == "tight") and (a.seconds or 0) > 0 then
        local function wait(sec) return sec < 90 and (sec .. " s") or (math.floor(sec / 60 + 0.5) .. " min") end
        if (t.s and t.s.turbo) == "on" then
            out[#out + 1] = ("TURBO is on: about %s from %s to the target."):format(wait(a.seconds), temp(t, a.reading))
        else
            out[#out + 1] = ("About %s from %s to the target; %s with TURBO."):format(wait(a.seconds), temp(t, a.reading),
                wait(a.secondsTurbo or a.seconds))
        end
    end
    local add = a.add or {}
    if (add.motors or 0) > 0 then
        local s = ("Add %d HU/t: %d more %s motor%s"):format(math.floor((add.hu or 0) + 0.5), add.motors, add.tierName or "",
            add.motors == 1 and "" or "s")
        if way == "heat" and (add.heaters or 0) > 0 then s = s .. (", or %d Duct Heaters"):format(add.heaters) end
        out[#out + 1] = s .. "."
    end
    if (add.venters or 0) > 0 then out[#out + 1] = ("Add %d more venters (50 HU/t each)."):format(add.venters) end
    if (a.leakPercent or 0) >= 20 then
        out[#out + 1] = ("Leaks take %d%% of the load: sealing them saves %d HU/t."):format(a.leakPercent,
            math.floor((a.sealHU or 0) + 0.5))
    end
    if (add.motors or 0) > 0 or (add.venters or 0) > 0 then out[#out + 1] = "Sized so the units run at 80% at most." end
    return out, VERDICT[v] or C.paper
end

-- One OFF / ON row: a caption, the two buttons (a sensor gets none) and what it does.
local function switchRow(x, y, caption, on, id, state, stateCol, sensor)
    put(x, y, caption, on and C.flame or C.muted, C.bg)
    local bx = x + 11
    if not sensor then
        bx = button(bx, y, "Off", id, (not on) and "frost" or nil, { on = false })
        bx = button(bx, y, "On", id, on and "ember" or nil, { on = true })
    end
    put(bx, y, fit(state, W - bx), stateCol, C.bg)
end

local function drawZone()
    local top = 3
    if #S.stats == 0 then noStats(top); return end
    drawList(top)
    local t = selStat()
    local s = t.s
    local x = LW + 3
    local rw = W - x
    if not s then return end
    local nr = s.networkRooms or 1
    put(x, top + 1, fit(("%s's zone: %d room%s"):format(statName(t), nr, nr == 1 and "" or "s"), rw), C.flame, C.bg)
    local sensor = isSensor(t)
    -- TURBO: the units' own switch, set for the whole zone.
    local ts = s.turbo or "none"
    local tState, tCol = "off", C.muted
    if sensor then tState = "set at the thermostat"
    elseif ts == "none" then tState = "no HVAC unit"
    elseif ts == "some" then tState, tCol = "some units", C.flame
    elseif ts == "on" then
        if not s.on then tState = "waits for ON"
        elseif t.turboInfo and (t.turboInfo.boosting or 0) > 0 then tState, tCol = ("flat out: %d"):format(t.turboInfo.boosting), C.ember
        else tState, tCol = "holding", C.green end
    end
    switchRow(x, top + 2, "TURBO", ts == "on", "turbo", tState, tCol, sensor)
    -- AUTO DOORS: shut 4 s after opening.
    local ad = s.autoDoors ~= false
    local dState, dCol = "stay as left", C.muted
    if sensor then dState = "set at the thermostat"
    elseif ad and not s.on then dState = "waits for ON"
    elseif ad and (s.doorCloseIn or 0) > 0 then dState, dCol = ("shuts in %d s"):format(s.doorCloseIn), C.flame
    elseif ad then dState, dCol = ("%d doors, 4 s"):format(s.doorsWatched or 0), C.green end
    switchRow(x, top + 3, "AUTO DOORS", ad, "doors", dState, dCol, sensor)
    -- The zone's doors.
    local doors = t.doors or {}
    local open, passing, outside = 0, 0, 0
    for _, d in ipairs(doors) do
        if d.open then open = open + 1 end
        if d.flowing then passing = passing + 1; if d.into == "outside" then outside = outside + 1 end end
    end
    local dl = #doors == 0 and "No doors on the zone's edges." or
        ("Doors %d: %d open, %d passing%s"):format(#doors, open, passing, outside > 0 and (", " .. outside .. " out") or "")
    put(x, top + 4, fit(dl, rw), outside > 0 and C.red or (passing > 0 and C.flame or C.muted), C.bg)
    -- The EFFICIENCY advice.
    fill(x, top + 5, rw, 1, C.bg)
    put(x, top + 5, "EFFICIENCY", C.muted, C.bg)
    if not t.advice then put(x, top + 6, "Weighing the zone...", C.muted, C.bg); return end
    local lines, col = adviceLines(t, t.advice)
    local y = top + 6
    for i, sentence in ipairs(lines) do
        for _, l in ipairs(wrap(sentence, rw)) do
            if y > H - 1 then return end
            put(x, y, l, i == 1 and col or C.paper, C.bg)
            y = y + 1
        end
    end
end

---------------------------------------------------------------- page: history

local function drawHistory()
    local top = 3
    if #S.stats == 0 then noStats(top); return end
    local t = selStat()
    local hist = t.hist
    put(2, top, fit(statName(t) .. ": last " .. (HISTORY * SAMPLE) .. " s", W - 2), C.flame, C.bg)
    local gx, gw, gy, gh = 7, HISTORY, top + 2, 10
    local lo, hi = math.huge, -math.huge
    for _, p in ipairs(hist) do
        for _, v in ipairs({ p.room, p.target }) do
            if v then lo = math.min(lo, v); hi = math.max(hi, v) end
        end
    end
    if lo == math.huge then put(gx, gy + 4, "Gathering readings...", C.muted, C.bg); return end
    lo, hi = math.floor(lo - 1), math.ceil(hi + 1)
    local function row(v) return gy + gh - 1 - math.floor((v - lo) / (hi - lo) * (gh - 1) + 0.5) end
    fill(gx, gy, gw, gh, C.panel)
    put(1, gy, fit(("%5.1f"):format(toUnit(t, hi)), 5), C.muted, C.bg)
    put(1, gy + gh - 1, fit(("%5.1f"):format(toUnit(t, lo)), 5), C.muted, C.bg)
    for c = 1, gw do
        local p = hist[#hist - gw + c]
        if p and p.room then
            local ry = row(p.room)
            local over = p.target and p.room > p.target + 0.3
            local under = p.target and p.room < p.target - 0.3
            local colour = over and C.ember or (under and C.ice or C.frost)
            for y = ry, gy + gh - 1 do put(gx + c - 1, y, " ", C.ink, y == ry and colour or (over and C.emberDk or (under and C.iceDk or C.dim))) end
            if p.target and p.on then
                local ty = row(p.target)
                local bg = ty >= ry and (over and C.emberDk or (under and C.iceDk or C.dim)) or C.panel
                if ty == ry then bg = colour end
                put(gx + c - 1, ty, "-", C.flame, bg)
            end
        end
    end
    local now = hist[#hist]
    local mn, mx = math.huge, -math.huge
    for _, p in ipairs(hist) do if p.room then mn = math.min(mn, p.room); mx = math.max(mx, p.room) end end
    put(gx, gy + gh + 1, fit(("now %s   min %s   max %s"):format(temp(t, now.room), temp(t, mn), temp(t, mx)), W - gx), C.paper, C.bg)
    put(gx, gy + gh + 2, "-", C.flame, C.bg)
    put(gx + 2, gy + gh + 2, "target", C.muted, C.bg)
    put(gx + 10, gy + gh + 2, " ", C.ink, C.ember)
    put(gx + 12, gy + gh + 2, "too warm", C.muted, C.bg)
    put(gx + 22, gy + gh + 2, " ", C.ink, C.ice)
    put(gx + 24, gy + gh + 2, "too cold", C.muted, C.bg)
    put(gx + 34, gy + gh + 2, " ", C.ink, C.frost)
    put(gx + 36, gy + gh + 2, "on target", C.muted, C.bg)
end

---------------------------------------------------------------- page: program

local function actionName(a)
    if a == "off" then return "Off" end
    local p = settings.presets[a]
    return p and p.name or "?"
end

local function drawProgram()
    local top = 3
    put(2, top, fit("Daily program, game time - sets every thermostat", W - 2), C.flame, C.bg)
    put(2, top + 1, fit("Now " .. clockText(os.time()), 12), C.muted, C.bg)
    button(W - 8, top + 1, "+ Add", "padd", "frost")
    local prog = settings.program
    if #prog == 0 then put(2, top + 3, "No steps yet: Add one, e.g. Comfort at 06:00.", C.muted, C.bg) end
    for i, e in ipairs(prog) do
        local y = top + 2 + i
        tick(2, y, e.on, "", "pon", { i = i })
        local bx = button(7, y, "-", "ptime", nil, { i = i, dir = -1 })
        put(bx - 1, y, " " .. clockText(e.time) .. " ", C.paper, C.bg)
        bx = button(bx + 6, y, "+", "ptime", nil, { i = i, dir = 1 })
        local name = actionName(e.action)
        local p = e.action ~= "off" and settings.presets[e.action]
        local label = fit(name .. (p and (" " .. ("%.1f"):format(p.t)) or ""), 12)
        put(bx, y, "\17", C.muted, C.bg)
        S.hits[#S.hits + 1] = { x1 = bx, x2 = bx, y = y, id = "pact", i = i, dir = -1, button = true }
        put(bx + 1, y, " " .. label .. " ", C.ink, e.action == "off" and C.dim or (e.action == 1 and C.ember or (e.action == 2 and C.ice or C.frost)))
        S.hits[#S.hits + 1] = { x1 = bx + 1, x2 = bx + 14, y = y, id = "pact", i = i, dir = 1, button = true }
        put(bx + 15, y, "\16", C.muted, C.bg)
        S.hits[#S.hits + 1] = { x1 = bx + 15, x2 = bx + 15, y = y, id = "pact", i = i, dir = 1, button = true }
        button(W - 4, y, "x", "pdel", nil, { i = i })
    end
    -- The presets (C, whatever the thermostats show).
    local py = H - 5
    put(2, py, "Presets, \176C", C.muted, C.bg)
    for i, p in ipairs(settings.presets) do
        local x = 2 + (i - 1) * 17
        put(x, py + 1, fit(p.name, 8), i == 1 and C.ember or (i == 2 and C.ice or C.frost), C.bg)
        local bx = button(x, py + 2, "-", "pset", nil, { i = i, dir = -1 })
        put(bx - 1, py + 2, (" %4.1f "):format(p.t), C.flame, C.bg)
        button(bx + 5, py + 2, "+", "pset", nil, { i = i, dir = 1 })
    end
end

---------------------------------------------------------------- page: log / help

local function drawLog()
    local top = 3
    local rows = H - top - 1
    local n = #S.log
    S.logScroll = math.max(0, math.min(S.logScroll, n - rows))
    for i = 1, rows do
        local e = S.log[n - rows + i - S.logScroll]
        if e then
            put(1, top + i - 1, " " .. e.t .. " ", C.muted, C.bg)
            local col = e.kind == "error" and C.red or (e.kind == "warm" and C.ember or (e.kind == "cool" and C.ice or C.paper))
            put(9, top + i - 1, fit(e.text, W - 9), col, C.bg)
        end
    end
    if n == 0 then centre(top + 3, "Nothing has happened yet.", C.muted, C.bg) end
end

local HELP = [[
Frostfire watches and runs CIO Thermostats.

CABLING: run a Peripheral Cable (C:EE addon) from a Thermostat's data pin, under its frame, to a signal pin. Every thermostat on the cable shows up on the left (a diamond marks an auxiliary thermometer). A thermostat runs a zone: its own room plus the rooms joined to it on its MAP tab (doors join nothing). Thermostats of one zone copy each other's settings, so one is enough.

CLIMATE: the room's temperature in big digits: orange while warmer than the target, blue while colder. The thermometer runs over the dial's range; the arrow is the target, the o the outside. - and + move the target (half a degree C, or one F), the switch turns the zone's heaters and air conditioners on or off. Beside the mode: leaks, a door just opened (with its countdown), the room settling, or TURBO. The Cool bar is what the units draw against all they could draw. The presets set a target and switch on.

ROOM: the label (Rename), the role (Thermostat runs the rooms, Sensor only reports its spot so the venters near it are steered by it), whether doors into its own zone count as escapes, the zone's rooms, the heat flows, and where the heat goes: red to the outside, yellow into a space next door, then every hole.

VENTS: the zone's venters: how open each is, a computer limit, what it blows and which sensor steers it. Shut / Open, - / + for the limit, Auto to hand it back.

ZONE: TURBO (the HVAC units' own switch, for every unit of the zone: flat out until each room is within a quarter of a degree) and AUTO DOORS (the zone's doors, trapdoors and gates shut 4 s after opening; on by default), the doors on the zone's edges, and the EFFICIENCY advice: whether the units can hold the target, how hard and how long, and what to add (motors, Duct Heaters or venters, sized for 80 % of their power).

HISTORY: the room against the target, a column every 2 seconds.

PROGRAM: steps that run each game day at their time and set EVERY thermostat on the cable to a preset or off. Edit the three presets at the bottom.

KEYS: Tab / Shift+Tab or 1-8 switch tabs, Up / Down pick a thermostat, Left / Right or - / + move the target, Space switches on or off, Ctrl+Q quits.
]]

local function drawHelp()
    local top = 3
    local lines = wrap(HELP, W - 3)
    local rows = H - top - 1
    S.helpScroll = math.max(0, math.min(S.helpScroll, #lines - rows))
    for i = 1, rows do
        local l = lines[i + S.helpScroll]
        if l then put(2, top + i - 1, l, l:match("^%u+:") and C.flame or C.paper, C.bg) end
    end
end

local PAGES = { climate = drawClimate, room = drawRoom, vents = drawVents, zone = drawZone, history = drawHistory, program = drawProgram, log = drawLog, help = drawHelp }

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.bg)
    S.hits = {}
    if W < 45 or H < 17 then
        local l = wrap(("Frostfire needs a 51x19 screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
        for k, s in ipairs(l) do put(2, 1 + k, s, C.paper, C.bg) end
        return
    end
    drawNav()
    PAGES[S.tab]()
    drawStatus()
end

local function render()
    drawAll()
    buf.setVisible(true)
end

---------------------------------------------------------------- events

local ctrlDown, altGrDown, shiftDown = false, false, false

local function nextEvent()
    local ev = { os.pullEvent() }
    local e = ev[1]
    if e == "key" or e == "key_up" then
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
    F = { "111", "100", "110", "100", "100" },
    R = { "1110", "1001", "1110", "1010", "1001" },
    O = { "0110", "1001", "1001", "1001", "0110" },
    S = { "111", "100", "111", "001", "111" },
    T = { "111", "010", "010", "010", "010" },
    I = { "111", "010", "010", "010", "111" },
    E = { "111", "100", "110", "100", "111" },
}
local LOGO = "FROSTFIRE"

-- Frost creeps into FROST from the left while FIRE catches from the right,
-- snow falls on one side and sparks rise on the other, and the bar warms
-- from ice to ember.
local function splash(steps)
    local total = -1
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    local lx = math.max(1, math.floor((W - total) / 2) + 1)
    local top = math.max(1, math.floor((H - 15) / 2) + 1)
    local split = lx
    for i = 1, 5 do split = split + #BIG[LOGO:sub(i, i)][1] + 1 end
    local TAG = "Warm when you want it. Cool when you don't."
    local ANIM, HOLD, MAX = 2.4, 0.5, 3.2
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1
    local t0, skipped, frame, chimed, started = os.clock(), false, 0, false, false
    local timer, armed = os.startTimer(0.05), os.clock()
    local flakes, sparks = {}, {}
    for i = 1, 7 do flakes[i] = { x = 2 + (i * 7) % math.max(1, lx + 6), y = (i * 3) % (H - 3) + 1 } end
    for i = 1, 7 do sparks[i] = { x = split + 4 + (i * 5) % math.max(1, W - split - 4), y = H - 3 - (i * 2) % (H - 4) } end
    while true do
        frame = frame + 1
        local el = os.clock() - t0
        local p = skipped and 1 or math.min(1, el / ANIM)
        local label = steps[1][2]
        for _, st in ipairs(steps) do if p >= st[1] then label = st[3] and st[3]() or st[2] end end
        buf.setVisible(false)
        buf.setCursorBlink(false)
        fill(1, 1, W, H, C.bg)
        -- Snow drifts down on the frost side, sparks float up on the fire side
        -- (never across the slogan, bar and label rows).
        local wy = top + 8
        local function free(y) return y < wy or y > wy + 3 end
        for _, f in ipairs(flakes) do
            local y = math.floor(f.y + el * 4) % (H - 2) + 1
            if free(y) then put(math.min(W, f.x), y, "*", C.frost, C.bg) end
        end
        for i, s in ipairs(sparks) do
            local y = H - 2 - math.floor((H - 2 - s.y) + el * 5) % (H - 2)
            if free(y) then put(math.min(W, s.x), y, (frame + i) % 2 == 0 and "'" or ".", (frame + i) % 3 == 0 and C.flame or C.ember, C.bg) end
        end
        -- The logo: FROST freezes left to right, FIRE catches right to left.
        local q = math.max(0, math.min(1, (p - 0.1) / 0.6))
        local frostFront = lx + math.floor((split - lx + 1) * q)
        local fireFront = (lx + total) - math.floor((lx + total - split + 1) * q)
        local x = lx
        for i = 1, #LOGO do
            local g = BIG[LOGO:sub(i, i)]
            local frost = i <= 5
            for r, bits in ipairs(g) do
                for c = 1, #bits do
                    if bits:sub(c, c) == "1" then
                        local cx = x + c - 1
                        local bg = C.dim
                        if frost and cx < frostFront then
                            bg = cx >= frostFront - 1 and C.paper or (r <= 2 and C.frost or C.ice)
                        elseif not frost and cx > fireFront then
                            local flick = (cx + r + frame) % 4 == 0
                            bg = cx <= fireFront + 1 and C.flame or ((r <= 2 or flick) and C.flame or C.ember)
                        end
                        put(cx, top + 1 + r, " ", C.ink, bg)
                    end
                end
            end
            x = x + #g[1] + 1
        end
        local typed = math.floor(#TAG * math.max(0, math.min(1, (p - 0.7) / 0.3)) + 0.5)
        if typed > 0 then centre(wy, fit(TAG:sub(1, typed), #TAG), C.paper, C.bg) end
        -- The bar: a thermometer warming from ice to ember.
        fill(barX, wy + 2, barW, 1, C.dim)
        local filled = math.floor(barW * p + 0.5)
        for i = 0, filled - 1 do
            local f = i / barW
            local colour = f < 0.2 and C.iceDk or (f < 0.4 and C.ice or (f < 0.55 and C.frost or (f < 0.75 and C.flame or C.ember)))
            put(barX + i, wy + 2, " ", C.ink, colour)
        end
        centre(wy + 3, label, C.muted, C.bg)
        centre(H - 1, "Frostfire v" .. VERSION .. " - Built with Claude Code", C.muted, C.bg)
        centre(H, "for Create: Interoperable Thermostats", C.dim, C.bg)
        buf.setVisible(true)
        if el >= MAX or (p >= 1 and el >= ANIM + HOLD) or (skipped and el >= 0.2) then break end
        if not started and p > 0.05 then started = true; sound("cool") end
        if typed > 0 and not chimed then chimed = true; sound("warm") end
        local ev = nextEvent()
        if ev[1] == "timer" and ev[2] == timer then
            timer, armed = os.startTimer(0.05), os.clock()
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            skipped = true
        end
        if os.clock() - armed > 0.25 then timer, armed = os.startTimer(0.05), os.clock() end
    end
end

---------------------------------------------------------------- dialogs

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
            put(x, y + i - 1, fit(" " .. it[1], w - #hint - 1) .. hint .. " ", C.ink, i == cur and C.frost or C.paper)
        end
        buf.setVisible(true)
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

local function hitTest(hits, x, y)
    for _, h in ipairs(hits) do
        local rowOk
        if h.y1 then rowOk = y >= h.y1 and y <= h.y2 else rowOk = h.y == nil or h.y == y end
        if rowOk and x >= h.x1 and x <= h.x2 then return h.id, h end
    end
end

---------------------------------------------------------------- actions

local function statJob(t, fn)
    enqueue(function()
        fn(t.h)
        S.refresh = true
        os.queueEvent("frostfire_refresh")
    end)
end

local function setOn(t, on)
    if not (t and t.s) or isSensor(t) then return end
    t.s.on = on
    statJob(t, function(h) call(h, "setOn", on) end)
end

local function setTarget(t, c)
    if not (t and t.s) or isSensor(t) then return end
    local lo, hi = (t.range and t.range.min) or -20, (t.range and t.range.max) or 60
    c = math.max(lo, math.min(hi, c))
    t.s.target = c
    statJob(t, function(h) call(h, "setTarget", c) end)
    return c
end

local function nudge(t, dir)
    if not (t and t.s) then return end
    if isSensor(t) then setStatus("A sensor has no target: set it on a thermostat.", "error"); return end
    local step = fahrenheit(t) and 5 / 9 or 0.5
    local c = t.s.target + dir * step
    -- Land on whole display steps so F targets stay round.
    if fahrenheit(t) then c = (math.floor(toUnit(t, c) + 0.5) - 32) * 5 / 9
    else c = math.floor(c * 2 + 0.5) / 2 end
    c = setTarget(t, c)
    setStatus("Target " .. temp(t, c) .. ".", dir > 0 and "warm" or "cool")
    sound("tick")
end

local function applyPreset(t, i)
    local p = settings.presets[i]
    if not (p and t and t.s) then return end
    if not t.s.on then setOn(t, true) end
    setTarget(t, p.t)
end

local function togglePower(t)
    if not (t and t.s) or isSensor(t) then return end
    local on = not t.s.on
    setOn(t, on)
    addLog(statName(t) .. (on and ": switched on" or ": switched off"))
    setStatus(statName(t) .. (on and " switched on." or " switched off."))
    sound("click")
end

-- The daily program: fire every step whose time passed since the last look.
local function runProgram()
    local now = os.time()
    local last = S.lastClock
    S.lastClock = now
    if last == nil or now == last then return end
    local function passed(at)
        if now >= last then return at > last and at <= now end
        return at > last or at <= now         -- midnight wrap
    end
    -- A jump of more than six hours (sleeping, /time set) fires nothing.
    local span = (now - last) % 24
    if span > 6 then return end
    for _, e in ipairs(settings.program) do
        if e.on and passed(e.time) then
            for _, t in ipairs(S.stats) do
                if not isSensor(t) then
                    if e.action == "off" then setOn(t, false) else applyPreset(t, e.action) end
                end
            end
            local name = actionName(e.action)
            addLog(("Program %s: %s for every room"):format(clockText(e.time), name), e.action == "off" and nil or "warm")
            setStatus(("Program: %s at %s."):format(name, clockText(e.time)))
            sound("chime")
        end
    end
end

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then fs.delete(STARTUP); setStatus("Frostfire will no longer start at boot."); return end
    local prog = shell and shell.getRunningProgram() or "frostfire.lua"
    local f = fs.open(STARTUP, "w")
    if f then f.write(('shell.run("/%s")\n'):format(prog)); f.close() end
    setStatus("Frostfire starts at boot.")
end

local function menu(x)
    local t = selStat()
    local i = dropdown(x, 2, {
        { "Sound", settings.sound and "on" or "off" },
        { "Scale on thermostat", fahrenheit(t) and "F" or "C" },
        { "Run at boot", autostartOn() and "on" or "off" },
        { "Help", "8" },
        { "Quit", "Ctrl+Q" },
    })
    if i == 1 then settings.sound = not settings.sound; saveSettings()
    elseif i == 2 and t and t.s then
        local f = not t.s.fahrenheit
        t.s.fahrenheit = f
        statJob(t, function(h) call(h, "setFahrenheit", f) end)
        setStatus(statName(t) .. " now shows " .. (f and "Fahrenheit." or "Celsius."))
    elseif i == 3 then toggleAutostart()
    elseif i == 4 then S.tab = "help"
    elseif i == 5 then S.quit = true end
end

local function s_not(v) return v == false end

local function act(h)
    local id = h.id
    local t = selStat()
    if PAGES[id] then S.tab = id; return end
    if id == "menu" then menu(h.x1)
    elseif id == "sel" then S.sel = h.i; S.holeScroll = 0
    elseif id == "refresh" then S.rescan = true; os.queueEvent("frostfire_refresh"); setStatus("Looking for thermostats...")
    elseif id == "target" then nudge(t, h.dir)
    elseif id == "power" then togglePower(t)
    elseif id == "poweroff" then if t and t.s and t.s.on then togglePower(t) end
    elseif id == "preset" then
        applyPreset(t, h.i)
        local p = settings.presets[h.i]
        if t and t.s then
            addLog(("%s: %s, %s"):format(statName(t), p.name, temp(t, p.t)), "warm")
            setStatus(("%s: %s at %s."):format(statName(t), p.name, temp(t, p.t)))
        end
        sound("chime")
    elseif id == "padd" then
        if #settings.program >= 8 then setStatus("The program holds 8 steps.", "error"); return end
        local last = settings.program[#settings.program]
        settings.program[#settings.program + 1] = { on = true, time = last and (last.time + 6) % 24 or 6, action = last and "off" or 1 }
        saveSettings()
    elseif id == "pon" then local e = settings.program[h.i]; e.on = not e.on; saveSettings()
    elseif id == "ptime" then local e = settings.program[h.i]; e.time = (e.time + h.dir * 0.5) % 24; saveSettings()
    elseif id == "pact" then
        local e = settings.program[h.i]
        local order = { 1, 2, 3, "off" }
        local n = 1
        for k, v in ipairs(order) do if v == e.action then n = k end end
        e.action = order[(n - 1 + h.dir) % #order + 1]
        saveSettings()
    elseif id == "pdel" then table.remove(settings.program, h.i); saveSettings()
    elseif id == "role" and t and t.s then
        local sensor = h.sensor
        t.s.role = sensor and "thermometer" or "thermostat"
        statJob(t, function(hh) call(hh, "setRole", sensor and "thermometer" or "thermostat") end)
        addLog(statName(t) .. (sensor and ": now a sensor" or ": now a thermostat"))
        setStatus(statName(t) .. (sensor and " reports its spot to the network's thermostat." or " runs its rooms."))
        sound("click")
    elseif id == "ignore" and t and t.s then
        local v = s_not(t.s.ignoreNetworkDoors)
        t.s.ignoreNetworkDoors = v
        statJob(t, function(hh) call(hh, "setIgnoreNetworkDoors", v) end)
    elseif id == "rename" and t and t.s then
        S.edit = { t = t, text = t.s.label or "" }
    elseif id == "rename_ok" then
        local e = S.edit
        S.edit = nil
        if e and e.t.s then
            local label = e.text
            e.t.s.label = label
            statJob(e.t, function(hh) call(hh, "setLabel", label) end)
            setStatus(label == "" and "Label cleared." or ("Named " .. label .. "."))
        end
    elseif id == "rename_cancel" then S.edit = nil
    elseif id == "vsel" then S.ventSel = h.i
    elseif (id == "vtoggle" or id == "vlim" or id == "vauto") and t and t.venters then
        local v = t.venters[S.ventSel]
        if not v then return end
        if id == "vtoggle" then
            local open = v.closed
            v.closed = not open
            statJob(t, function(hh) call(hh, "setVenterOpen", v.id, open) end)
            setStatus(("Venter #%d %s."):format(v.id, open and "opened" or "shut"))
        elseif id == "vlim" then
            local lim = math.max(0, math.min(1, (v.limit or 1) + h.dir * 0.1))
            lim = math.floor(lim * 10 + 0.5) / 10
            v.limit = lim
            statJob(t, function(hh) call(hh, "setVenterLimit", v.id, lim) end)
            setStatus(("Venter #%d opens at most %d%%."):format(v.id, math.floor(lim * 100 + 0.5)))
        else
            v.limit = nil
            statJob(t, function(hh) call(hh, "setVenterLimit", v.id, nil) end)
            setStatus(("Venter #%d is back on the thermostat."):format(v.id))
        end
        t.ventsAt = nil
        sound("tick")
    elseif id == "turbo" and t and t.s then
        if isSensor(t) then return end
        local on = h.on
        t.s.turbo = on and "on" or "off"
        statJob(t, function(hh) call(hh, "setTurbo", on) end)
        setStatus(on and "TURBO: the zone's units run flat out until each room is there." or "TURBO off: the units ease off near the target.")
        sound("click")
    elseif id == "doors" and t and t.s then
        if isSensor(t) then return end
        local on = h.on
        t.s.autoDoors = on
        statJob(t, function(hh) call(hh, "setAutoDoors", on) end)
        setStatus(on and "AUTO DOORS: the zone's doors shut 4 s after opening." or "AUTO DOORS off: doors stay as left.")
        sound("click")
    elseif id == "pset" then
        local p = settings.presets[h.i]
        p.t = math.max(-20, math.min(60, p.t + h.dir * 0.5))
        saveSettings()
    end
end

local TAB_ORDER = { "climate", "room", "vents", "zone", "history", "program", "log", "help" }

local function onKey(k)
    if S.edit then
        if k == keys.enter or k == keys.numPadEnter then act({ id = "rename_ok" })
        elseif k == keys.backspace then
            if S.edit.text == "" then S.edit = nil else S.edit.text = S.edit.text:sub(1, -2) end
        end
        return
    end
    if k == keys.tab then
        local i = 1
        for n, tb in ipairs(TAB_ORDER) do if tb == S.tab then i = n end end
        S.tab = TAB_ORDER[(i - 1 + (shiftDown and -1 or 1)) % #TAB_ORDER + 1]
        return
    end
    if S.ctrl and k == keys.q then S.quit = true; return end
    if S.tab == "log" then
        if k == keys.up then S.logScroll = S.logScroll + 1 elseif k == keys.down then S.logScroll = math.max(0, S.logScroll - 1) end
        return
    end
    if S.tab == "help" then
        if k == keys.up then S.helpScroll = S.helpScroll - 1 elseif k == keys.down then S.helpScroll = S.helpScroll + 1 end
        return
    end
    if S.tab == "vents" then
        if k == keys.up then S.ventSel = math.max(1, S.ventSel - 1) elseif k == keys.down then S.ventSel = S.ventSel + 1 end
        return
    end
    local t = selStat()
    if k == keys.up then S.sel = math.max(1, S.sel - 1)
    elseif k == keys.down then S.sel = math.min(math.max(1, #S.stats), S.sel + 1)
    elseif k == keys.left then nudge(t, -1)
    elseif k == keys.right then nudge(t, 1)
    elseif k == keys.space then togglePower(t) end
end

local function onChar(c)
    if S.ctrl then return end
    if S.edit then
        if #S.edit.text < 32 then S.edit.text = S.edit.text .. c end
        return
    end
    local n = tonumber(c)
    if n and TAB_ORDER[n] then S.tab = TAB_ORDER[n]; return end
    if c == "-" then nudge(selStat(), -1)
    elseif c == "+" or c == "=" then nudge(selStat(), 1)
    elseif c:lower() == "r" then act({ id = "refresh" }) end
end

-- Things worth a log line, comparing the last two readings.
local function watch(t)
    local s, p = t.s, t.prev
    if not (s and p) then return end
    if s.mode ~= p.mode and s.on and p.on then
        if s.mode == "heating" then addLog(statName(t) .. ": heating", "warm")
        elseif s.mode == "cooling" then addLog(statName(t) .. ": cooling", "cool")
        else addLog(statName(t) .. ": " .. tostring(s.mode)) end
    end
    if s.on ~= p.on then addLog(statName(t) .. (s.on and ": switched on" or ": switched off")) end
    if s.majorLeak and not p.majorLeak then
        addLog(statName(t) .. ": a major leak opened", "error")
        setStatus(statName(t) .. " has a major leak - see Room.", "error")
        sound("alarm")
    end
    if s.leaksOutside and not p.leaksOutside then
        addLog(statName(t) .. ": heat escapes to the outside", "error")
        setStatus(statName(t) .. ": heat escapes to the outside - see Room.", "error")
        sound("alarm")
    elseif s.leaksIntoSealedRoom and not p.leaksIntoSealedRoom then
        addLog(statName(t) .. ": spilling into a room next door", "warm")
    end
    local r, pr = t.real, t.prevReal
    if r and pr then
        if r.turbo ~= pr.turbo and (r.turbo == "on" or pr.turbo == "on") then
            addLog(statName(t) .. (r.turbo == "on" and ": TURBO on" or ": TURBO off"), r.turbo == "on" and "warm" or nil)
        end
        if r.autoDoors ~= pr.autoDoors and r.autoDoors ~= nil then
            addLog(statName(t) .. (r.autoDoors and ": AUTO DOORS on" or ": AUTO DOORS off"))
        end
    end
    if s.role ~= p.role then addLog(statName(t) .. (s.role == "thermometer" and ": now a sensor" or ": now a thermostat")) end
    if s.on and p.target ~= s.target and math.abs((p.target or 0) - (s.target or 0)) > 0.01 then
        addLog(statName(t) .. ": target " .. temp(t, s.target))
    end
end

---------------------------------------------------------------- coroutines

-- Reads every thermostat once a second (getStatus: one server-thread call
-- each; the room's details every 5 s while the Room page is open), beside the
-- UI so it never eats the UI's events.
local function poller()
    findSpeakers()
    local lastDiscover = -math.huge
    while true do
        if S.rescan or os.clock() - lastDiscover >= 5 then
            local manual = S.rescan
            S.rescan = false
            discover()
            if manual then findSpeakers() end
            lastDiscover = os.clock()
            if manual then setStatus(("Found %d thermostat%s."):format(#S.stats, #S.stats == 1 and "" or "s")) end
        end
        S.refresh = false
        for i, t in ipairs(S.stats) do probe(t, (S.tab == "room" or S.tab == "climate") and i == S.sel, S.tab == "vents" and i == S.sel,
            S.tab == "zone" and i == S.sel) end
        S.scanned = true
        os.queueEvent("frostfire_polled")
        local tm = os.startTimer(1)
        while not S.rescan and not S.refresh do
            local e, a = os.pullEvent()
            if e == "timer" and a == tm then break end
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
            os.queueEvent("frostfire_redraw")
        else
            os.pullEvent("frostfire_job")
        end
    end
end

local function ui()
    splash({
        { 0.00, "Stoking the boilers..." },
        { 0.30, "", function()
            if not S.scanned then return "Looking for thermostats..." end
            local n = #S.stats
            return n == 0 and "No thermostat cabled yet" or ("Found %d thermostat%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.65, "Reading the rooms..." },
        { 1.00, "Just right!" },
    })
    setStatus(#S.stats == 0 and "No Thermostat found - cable its data pin to a signal pin." or "Ready.")
    S.lastClock = os.time()
    while not S.quit do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "timer" and a == S.flashTimer then
            S.flash = nil
        elseif e == "frostfire_polled" then
            for _, t in ipairs(S.stats) do watch(t) end
            runProgram()
        elseif e == "mouse_click" then
            local _, h = hitTest(S.navHits, b, c)
            if not h then _, h = hitTest(S.hits, b, c) end
            if h then
                if h.button or h.id == "menu" then
                    S.flash, S.flashUntil = h.id, os.clock() + 0.2
                    S.flashTimer = os.startTimer(0.25)
                    render()
                end
                act(h)
            end
        elseif e == "mouse_scroll" then
            if S.tab == "log" then S.logScroll = math.max(0, S.logScroll - a * 2)
            elseif S.tab == "help" then S.helpScroll = S.helpScroll + a * 2
            elseif S.tab == "room" and b > LW then S.holeScroll = math.max(0, S.holeScroll + a)
            elseif S.tab == "vents" and b > LW then S.ventSel = math.max(1, S.ventSel + a)
            elseif S.tab == "climate" and b > LW then nudge(selStat(), -a)
            else S.sel = math.max(1, math.min(#S.stats, S.sel + a)) end
        elseif e == "paste" and S.edit then S.edit.text = (S.edit.text .. a):sub(1, 32)
        elseif e == "key" then onKey(a)
        elseif e == "char" then onChar(a)
        end
    end
end

local function main()
    if not fs.exists("frostfire") then fs.makeDir("frostfire") end
    loadSettings()
    for c, rgb in pairs(PALETTE) do
        native.setPaletteColour(c, rgb)
        buf.setPaletteColour(c, rgb)
    end
    parallel.waitForAny(ui, poller, worker)
end

local ok, err = pcall(main)
for c in pairs(PALETTE) do native.setPaletteColour(c, term.nativePaletteColour(c)) end
term.redirect(native)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
native.setCursorBlink(true)
if not ok and err ~= "Terminated" then printError("Frostfire crashed: " .. tostring(err)) end
