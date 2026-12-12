-- Greenlight: watch and run CIO's CEE-wired signals from a computer.
--
-- Cable a signal's data pin (set into the back of its junction box, there with
-- the C:EE addon installed) to this computer's signal pin with a Peripheral
-- Cable, and Greenlight finds it. Traffic Lights: who drives the lamps
-- (computer, phase timer or redstone), every lamp off / on / blinking, quick
-- aspects (go, slow, stop, flashing yellow, dark) and the phase program.
-- Train Signals, Searchlights, Indicators and Crossing Lights: their named
-- aspects (click one to show it), the mode and the scan depth. Overview shows
-- every signal at once, with All stop and Release all.
--
-- Settings live in /greenlight/settings.lua.

local VERSION = "1.0"
local SETTINGS_FILE = "greenlight/settings.lua"
local STARTUP = "startup/greenlight.lua"

local DEFAULTS = {
    sound = true,
}
local settings = {}

-- Theme: signal red, yellow and green on asphalt grey. Light text lives in the
-- lime slot and nothing is pure white, so the C:EE mouse pointer stays visible.
local C = {
    bg = colours.black, panel = colours.grey, dim = colours.brown, muted = colours.lightGrey,
    paper = colours.lime, ink = colours.purple,
    red = colours.red, redDk = colours.pink, yellow = colours.yellow, yellowDk = colours.magenta,
    green = colours.green, greenDk = colours.cyan, blue = colours.blue, orange = colours.orange,
    lens = colours.lightBlue,
}
local PALETTE = {
    [C.bg] = 0x1B1C1F, [C.panel] = 0x2B2D32, [C.dim] = 0x45484F, [C.muted] = 0x8E929B,
    [C.paper] = 0xE3E5E9, [C.ink] = 0x121316,
    [C.red] = 0xE8442F, [C.redDk] = 0x5A1E17, [C.yellow] = 0xF4C534, [C.yellowDk] = 0x5C4914,
    [C.green] = 0x4DCB66, [C.greenDk] = 0x1C4A26, [C.blue] = 0x3A8CFF, [C.orange] = 0xFF8A2A,
    [C.lens] = 0xF4F0E2,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local S = {
    tab = "signals", sigs = {}, sel = 1, quit = false, status = "", statusKind = "info",
    hits = {}, navHits = {}, jobs = {}, rescan = false, scanned = false, refresh = false,
    log = {}, logScroll = 0, flash = nil, flashUntil = 0, helpScroll = 0, blinkOn = true,
    aspectScroll = 0, overScroll = 0,
}

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

local function enqueue(fn)
    S.jobs[#S.jobs + 1] = fn
    os.queueEvent("greenlight_job")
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

local function pretty(name)
    name = tostring(name or ""):gsub("_", " ")
    return (name:gsub("^%l", string.upper))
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
    go = { notes = { { "pling", 12 }, { "pling", 19 } }, volume = 0.6 },
    stop = { notes = { { "bass", 8 }, { "bass", 1 } } },
    beep = { notes = { { "bit", 18 } }, volume = 0.5 },
    boop = { notes = { { "bit", 11 } }, volume = 0.5 },
    alarm = { notes = { { "bell", 20 }, { "bell", 14 } } },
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

---------------------------------------------------------------- signals

local function call(h, name, ...)
    local f = h and h[name]
    if type(f) ~= "function" then return nil end
    local ok, a, b, c = pcall(f, ...)
    if ok then return a, b, c end
    return nil, a
end

local HEADS = {
    traffic = { title = "CEE-wired Traffic Light", short = "Traffic" },
    flaresley = { title = "CEE-wired Train Signal", short = "Train" },
    searchsley = { title = "CEE-wired Searchlight", short = "Search" },
    topsley = { title = "CEE-wired Indicator", short = "Indic." },
    crossingsley = { title = "CEE-wired Crossing Light", short = "Crossing" },
}

local LAMPS = { "red", "yellow", "green" }
local LAMP_COLOUR = { red = { "red", C.red, C.redDk }, yellow = { "yellow", C.yellow, C.yellowDk }, green = { "green", C.green, C.greenDk } }

-- A lens colour key -> lit colour, dark colour, glyph (Indicator symbols).
local LENS = {
    green = { C.green, C.greenDk }, blue = { C.blue, C.dim }, orange = { C.orange, C.dim },
    yellow = { C.yellow, C.yellowDk }, red = { C.red, C.redDk }, white = { C.lens, C.dim },
    o_green = { C.green, C.panel, "O" }, x_red = { C.red, C.panel, "X" }, forward = { C.lens, C.panel, "\24" },
    left = { C.lens, C.panel, "\27" }, right = { C.lens, C.panel, "\26" },
}
for i = 1, 6 do LENS["digit_" .. i] = { C.lens, C.panel, tostring(i) } end
local function lensLook(key) return LENS[key] or { C.lens, C.dim } end

local function headOf(g) return g.kind == "traffic" and "traffic" or (g.head or "flaresley") end

local function sigName(g)
    local short = (HEADS[headOf(g)] or HEADS.flaresley).short
    local n = g.name:match("_(%d+)$")
    return short .. " " .. (n or g.name)
end

-- Signals are the ones mounted on this computer's sides by their Peripheral Cable.
local function discover()
    local list, old = {}, {}
    for _, g in ipairs(S.sigs) do old[g.name] = g end
    for _, n in ipairs(peripheral.getNames()) do
        local t = peripheral.getType(n)
        if t == "cio_traffic_signal" or t == "cio_train_signal" then
            local g = old[n] or { name = n, kind = t == "cio_traffic_signal" and "traffic" or "train" }
            g.h = peripheral.wrap(n)
            list[#list + 1] = g
        end
    end
    -- Traffic lights first, then by name.
    table.sort(list, function(a, b)
        if a.kind ~= b.kind then return a.kind == "traffic" end
        return a.name < b.name
    end)
    local selName = S.sigs[S.sel] and S.sigs[S.sel].name
    S.sigs = list
    S.sel = 1
    for i, g in ipairs(list) do if g.name == selName then S.sel = i end end
end

local function probe(g)
    local s = call(g.h, "getStatus")
    if type(s) ~= "table" then g.lost = true; return end
    g.lost = false
    g.s = s
    local slow = not g.slowAt or os.clock() - g.slowAt >= 10 or g.stale
    if g.kind == "traffic" then
        if slow then g.phases = call(g.h, "getPhases") or g.phases or {}; g.slowAt, g.stale = os.clock(), false end
    else
        g.head = s.head
        if not g.lenses then g.lenses = call(g.h, "getLenses") or {} end
        if slow then g.aspects = call(g.h, "getAspects") or g.aspects or {}; g.slowAt, g.stale = os.clock(), false end
    end
end

local function selSig() return S.sigs[S.sel] end

-- What each lamp of a traffic light shows: "on", "off" or "blink", by who drives it.
local function trafficModes(g)
    local s = g.s
    if not s then return {} end
    local ctl = s.control
    if ctl == "computer" then return s.lamps or {} end
    if ctl == "timer" or ctl == "auxiliary" then
        local p = g.phases and s.phase and g.phases[s.phase.index]
        if p then return { red = p.red, yellow = p.yellow, green = p.green } end
        return s.lamps or {}
    end
    local a = s.redstoneAspect
    return { red = a == "red" and "on" or "off", yellow = a == "yellow" and "on" or "off", green = a == "green" and "on" or "off" }
end

local function lit(state)
    return state == "on" or (state == "blink" and S.blinkOn)
end

-- The train signal's shown aspect table, or nil when dark.
local function shownAspect(g)
    local a = g.s and g.s.aspect
    if not a or not g.aspects then return nil end
    return g.aspects[a.index]
end

local function aspectIndexByName(g, patterns)
    for _, p in ipairs(patterns) do
        for i, a in ipairs(g.aspects or {}) do
            if tostring(a.name):lower():find(p) then return i end
        end
    end
end

-- "Stop" for a train signal: the aspect named danger / stop / red, else the last one.
local function stopAspect(g)
    return aspectIndexByName(g, { "danger", "stop", "^red", "x_red", "red" }) or #(g.aspects or {})
end

local function clearAspect(g)
    return aspectIndexByName(g, { "^green", "clear", "proceed", "green_o" }) or 1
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

local function button(x, y, label, id, style, extra)
    local s = " " .. label .. " "
    local pressed = S.flash == id and os.clock() < S.flashUntil
    local fg, bg = C.paper, C.dim
    if style == true or style == "yellow" then fg, bg = C.ink, C.yellow
    elseif style == "green" then fg, bg = C.ink, C.green
    elseif style == "red" then fg, bg = C.paper, C.red
    elseif style == "sel" then fg, bg = C.ink, C.paper end
    if pressed then fg, bg = C.ink, C.paper end
    put(x, y, s, fg, bg)
    local hit = { x1 = x, x2 = x + #s - 1, y = y, id = id, button = true }
    if extra then for k, v in pairs(extra) do hit[k] = v end end
    S.hits[#S.hits + 1] = hit
    return x + #s + 1
end

-- A "< value >" chip that cycles through choices.
local function cycler(x, y, value, id, colour)
    put(x, y, "\17", C.muted, C.bg)
    S.hits[#S.hits + 1] = { x1 = x, x2 = x, y = y, id = id, dir = -1, button = true }
    local v = " " .. value .. " "
    put(x + 1, y, v, C.ink, colour or C.yellow)
    S.hits[#S.hits + 1] = { x1 = x + 1, x2 = x + #v, y = y, id = id, dir = 1, button = true }
    put(x + 1 + #v, y, "\16", C.muted, C.bg)
    S.hits[#S.hits + 1] = { x1 = x + 1 + #v, x2 = x + 1 + #v, y = y, id = id, dir = 1, button = true }
    return x + #v + 3
end

local function powerLine(x, y, w, s)
    if not s then return end
    local text, col
    if not s.powered then text, col = "no power", C.red
    elseif s.brownout then text, col = ("brownout %.0f V"):format(s.volts or 0), C.yellow
    else text, col = ("%.0f V  %.0f W"):format(s.volts or 0, s.watts or 0), C.green end
    if s.poleFed then text = text .. "  pole" end
    put(x, y, fit(text, w), col, C.bg)
end

-- One lamp: a w x h block of colour, or a dark lens with a glyph for symbols.
local function lamp(x, y, w, h, look, on)
    local litC, darkC, glyph = look[1], look[2], look[3]
    if glyph then
        fill(x, y, w, h, C.ink)
        if on then put(x + math.floor((w - 1) / 2), y + math.floor((h - 1) / 2), glyph, litC, C.ink) end
    else
        fill(x, y, w, h, on and litC or darkC)
    end
end

-- The signal head, drawn as a housing with its lamps top to bottom.
-- Returns the lamps as { look, on } for a one-row mini version too.
local function headLamps(g)
    local out = {}
    local powered = g.s and g.s.powered
    if g.kind == "traffic" then
        local m = trafficModes(g)
        for _, l in ipairs(LAMPS) do
            local lc = LAMP_COLOUR[l]
            out[#out + 1] = { { lc[2], lc[3] }, powered and lit(m[l]) }
        end
    else
        local a = shownAspect(g)
        for _, lens in ipairs(g.lenses or {}) do
            local st = a and a.lenses and a.lenses[lens.name]
            local key = (st and st.colour) or (lens.colours and lens.colours[1]) or "white"
            out[#out + 1] = { lensLook(key), powered and st ~= nil and lit(st.state) }
        end
    end
    return out
end

local function drawHead(x, y, g)
    local lamps = headLamps(g)
    local n = math.max(1, #lamps)
    local hgt = n * 2 + (n - 1) + 2
    fill(x, y, 7, hgt, C.panel)
    for i, l in ipairs(lamps) do
        lamp(x + 1, y + 1 + (i - 1) * 3, 5, 2, l[1], l[2])
    end
    -- A pole under it.
    for r = y + hgt, math.min(H - 3, y + hgt + 2) do put(x + 3, r, " ", C.dim, C.dim) end
end

local function miniHead(x, y, g)
    for i, l in ipairs(headLamps(g)) do
        local look = l[1]
        if look[3] then put(x + i - 1, y, l[2] and look[3] or " ", look[1], C.ink)
        else put(x + i - 1, y, " ", C.ink, l[2] and look[1] or look[2]) end
    end
end

local TABS = { { "Signals", "signals" }, { "Overview", "overview" }, { "Log", "log" }, { "Help", "help" } }

local function drawNav()
    fill(1, 1, W, 1, C.bg)
    put(1, 1, " ", C.ink, C.red)
    put(2, 1, " ", C.ink, C.yellow)
    put(3, 1, " ", C.ink, C.green)
    put(4, 1, " GREENLIGHT ", C.ink, C.paper)
    local computer, dark = 0, 0
    for _, g in ipairs(S.sigs) do
        if g.s and (g.s.control == "computer" or g.s.mode == "computer") then computer = computer + 1 end
        if g.s and not g.s.powered then dark = dark + 1 end
    end
    local right = {
        { (" %d signal%s "):format(#S.sigs, #S.sigs == 1 and "" or "s"), C.paper },
        { dark > 0 and (" %d dark "):format(dark) or "", C.red },
        { " Options ", C.ink },
    }
    local w = 0
    for _, r in ipairs(right) do w = w + #r[1] end
    local x = W - w + 1
    S.navHits = {}
    for i, r in ipairs(right) do
        local menuChip = i == #right
        local pressed = menuChip and S.flash == "menu" and os.clock() < S.flashUntil
        put(x, 1, r[1], menuChip and C.ink or r[2], menuChip and (pressed and C.paper or C.yellow) or C.bg)
        if menuChip then S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #r[1] - 1, y = 1, id = "menu" } end
        x = x + #r[1]
    end
    fill(1, 2, W, 1, C.panel)
    x = 1
    for _, t in ipairs(TABS) do
        local sel = S.tab == t[2]
        local label = " " .. t[1] .. " "
        put(x, 2, label, sel and C.ink or C.paper, sel and C.yellow or C.panel)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, y = 2, id = t[2] }
        x = x + #label + 1
    end
end

local function drawStatus()
    fill(1, H, W, 1, C.panel)
    local col = S.statusKind == "error" and C.red or (S.statusKind == "go" and C.green or C.paper)
    put(2, H, fit(S.status, W - 2), col, C.panel)
end

local function noSignals(top)
    local msg = {
        "No signal found.",
        "",
        "Run a Peripheral Cable from a CEE-wired",
        "signal's data pin (set into the back of its",
        "junction box) to one of this computer's",
        "signal pins, then press Refresh.",
    }
    for i, l in ipairs(msg) do centre(top + 2 + i, l, i == 1 and C.yellow or C.paper, C.bg) end
    button(math.floor(W / 2) - 5, top + 10, "Refresh", "refresh", true)
end

-- The signal list down the left of the Signals page.
local LW = 14
local function drawList(top)
    fill(1, top, LW, H - top, C.panel)
    for i, g in ipairs(S.sigs) do
        local y = top + i - 1
        if y > H - 3 then break end
        local sel = i == S.sel
        local bg = sel and C.yellow or C.panel
        local s = g.s or {}
        -- The dot: the colour it shows, red when unpowered.
        local dotC = C.muted
        if g.lost then dotC = C.muted
        elseif s.powered == false then dotC = C.red
        else
            for _, l in ipairs(headLamps(g)) do if l[2] then dotC = l[1][1]; break end end
        end
        put(1, y, " \7", dotC, sel and C.ink or C.panel)
        put(3, y, fit(" " .. sigName(g), LW - 2), sel and C.ink or C.paper, bg)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = LW, y = y, id = "sel", i = i }
    end
    button(2, H - 2, "Refresh", "refresh")
end

---------------------------------------------------------------- page: signals

local CONTROLS = { "computer", "timer", "redstone" }
local MODES = { "redstone", "create", "manual", "computer" }
local MODE_COLOUR = { computer = C.yellow, timer = C.green, redstone = C.red, auxiliary = C.muted, create = C.lens, manual = C.paper }

local function drawTraffic(g, x, top)
    local s = g.s
    local rw = W - x + 1
    put(x, top + 1, fit(HEADS.traffic.title, rw), C.yellow, C.bg)
    powerLine(x, top + 2, rw, s)
    put(x, top + 4, "Driven by", C.muted, C.bg)
    if s.control == "auxiliary" then
        put(x + 10, top + 4, " auxiliary ", C.ink, C.muted)
        S.hits[#S.hits + 1] = { x1 = x + 10, x2 = x + 20, y = top + 4, id = "control", dir = 1, button = true }
    else
        cycler(x + 10, top + 4, s.control or "?", "control", MODE_COLOUR[s.control])
    end
    -- One row per lamp: off / on / blink.
    local m = trafficModes(g)
    put(x, top + 6, fit(s.control == "computer" and "Lamps" or "Lamps (click to take over)", rw), C.muted, C.bg)
    for i, l in ipairs(LAMPS) do
        local y = top + 6 + i
        local lc = LAMP_COLOUR[l]
        put(x, y, fit(pretty(l), 7), lc[2], C.bg)
        local bx = x + 7
        for _, st in ipairs({ "off", "on", "blink" }) do
            local here = m[l] == st
            bx = button(bx, y, pretty(st), "lamp", here and "sel" or nil, { lamp = l, state = st })
        end
    end
    -- Phase program or redstone.
    local p = s.phase or {}
    if s.control == "redstone" then
        put(x, top + 11, fit(("Redstone %d: %s"):format(s.redstone or 0, s.redstoneAspect or "-"), rw), C.paper, C.bg)
    elseif (p.count or 0) > 0 then
        local text = ("Phase %d/%d"):format(p.index or 0, p.count or 0)
        if s.control ~= "computer" then text = text .. ("  %ds left"):format(math.floor(p.secondsLeft or 0)) end
        put(x, top + 11, fit(text, rw - 8), C.paper, C.bg)
        local bx = button(W - 7, top + 11, "\17", "phase", nil, { dir = -1 })
        button(bx - 1, top + 11, "\16", "phase", nil, { dir = 1 })
    end
    if (s.links or 0) > 0 then put(x, top + 12, fit(("%d linked signal%s"):format(s.links, s.links == 1 and "" or "s"), rw), C.muted, C.bg) end
    local bx = button(LW + 2, H - 2, "Go", "preset", "green", { preset = "go" })
    bx = button(bx, H - 2, "Slow", "preset", "yellow", { preset = "slow" })
    bx = button(bx, H - 2, "Stop", "preset", "red", { preset = "stop" })
    bx = button(bx, H - 2, "Flash", "preset", nil, { preset = "flash" })
    button(bx, H - 2, "Dark", "preset", nil, { preset = "dark" })
end

local function drawTrain(g, x, top)
    local s = g.s
    local rw = W - x + 1
    put(x, top + 1, fit((HEADS[headOf(g)] or HEADS.flaresley).title, rw), C.yellow, C.bg)
    powerLine(x, top + 2, rw, s)
    put(x, top + 4, "Mode", C.muted, C.bg)
    cycler(x + 6, top + 4, s.mode or "?", "mode", MODE_COLOUR[s.mode])
    local a = s.aspect
    put(x, top + 5, "Showing", C.muted, C.bg)
    put(x + 8, top + 5, fit(a and pretty(a.name) or "dark", rw - 8), a and C.paper or C.muted, C.bg)
    -- Scan depth and what it reads below.
    if s.mode == "redstone" or s.mode == "create" then
        put(x, top + 6, "Scan", C.muted, C.bg)
        local bx = button(x + 5, top + 6, "-", "scan", nil, { dir = -1 })
        put(bx - 1, top + 6, (" %2d "):format(s.scanRange or 0), C.yellow, C.bg)
        button(bx + 3, top + 6, "+", "scan", nil, { dir = 1 })
        local r = s.reading or {}
        local text
        if s.mode == "create" then
            text = r.create and ("Create: " .. r.create) or "no Create signal"
        else
            text = ("rs %d"):format(r.redstone or 0) .. ((r.dustDepth or 0) > 0 and (" @" .. r.dustDepth) or "")
        end
        put(x + 15, top + 6, fit(text, rw - 15), C.muted, C.bg)
    end
    -- The aspects: click one to show it.
    put(x, top + 8, fit("Aspects (click to show)", rw), C.muted, C.bg)
    local rows = H - 3 - (top + 8)
    local list = g.aspects or {}
    S.aspectScroll = math.max(0, math.min(S.aspectScroll, #list - rows))
    for r = 1, rows do
        local i = r + S.aspectScroll
        local asp = list[i]
        if not asp then break end
        local y = top + 8 + r
        local here = a and a.index == i
        local bg = here and C.paper or C.bg
        put(x, y, fit((here and "\16 " or "  ") .. pretty(asp.name), rw - 12), here and C.ink or C.paper, bg)
        put(W - 11, y, fit(("%d-%d"):format(asp.min or 0, asp.max or 0), 6), here and C.ink or C.muted, bg)
        -- The aspect's lenses in miniature.
        local lx = W - 5
        for j, lens in ipairs(g.lenses or {}) do
            local st = asp.lenses and asp.lenses[lens.name]
            local look = lensLook(st and st.colour or "white")
            local on = st and st.state ~= "off"
            if look[3] then put(lx + j - 1, y, on and look[3] or " ", look[1], C.ink)
            else put(lx + j - 1, y, st and st.state == "blink" and "\7" or " ", C.ink, on and look[1] or C.panel) end
        end
        S.hits[#S.hits + 1] = { x1 = x, x2 = W, y = y, id = "aspect", i = i }
    end
    if #list > rows then put(W, top + 9, "\30", C.muted, C.bg); put(W, top + 8 + rows, "\31", C.muted, C.bg) end
    local bx = button(LW + 2, H - 2, "Clear", "tpreset", "green", { preset = "clear" })
    bx = button(bx, H - 2, "Stop", "tpreset", "red", { preset = "stop" })
    bx = button(bx, H - 2, "\17", "step", nil, { dir = -1 })
    bx = button(bx, H - 2, "\16", "step", nil, { dir = 1 })
    button(bx, H - 2, "Release", "release")
end

local function drawSignals()
    local top = 3
    if #S.sigs == 0 then noSignals(top); return end
    drawList(top)
    local g = selSig()
    if not g.s then put(LW + 3, top + 2, "Reading the signal...", C.muted, C.bg); return end
    if g.lost then put(LW + 3, top + 2, "This signal stopped answering.", C.red, C.bg); return end
    drawHead(LW + 2, top + 1, g)
    local x = LW + 11
    if g.kind == "traffic" then drawTraffic(g, x, top) else drawTrain(g, x, top) end
end

---------------------------------------------------------------- page: overview

local function drawOverview()
    local top = 3
    if #S.sigs == 0 then noSignals(top); return end
    put(2, top, fit("Lamps", 7), C.muted, C.bg)
    put(9, top, fit("Signal", 13), C.muted, C.bg)
    put(22, top, fit("Driven by", 11), C.muted, C.bg)
    put(33, top, fit("Showing", W - 33), C.muted, C.bg)
    local rows = H - 3 - (top + 1)
    S.overScroll = math.max(0, math.min(S.overScroll, #S.sigs - rows))
    for r = 1, rows do
        local i = r + S.overScroll
        local g = S.sigs[i]
        if not g then break end
        local y = top + r
        local s = g.s or {}
        fill(1, y, W, 1, i == S.sel and C.panel or C.bg)
        local rowBg = i == S.sel and C.panel or C.bg
        miniHead(2, y, g)
        put(9, y, fit(sigName(g), 13), C.paper, rowBg)
        local ctl = g.kind == "traffic" and s.control or s.mode
        put(22, y, fit(ctl or "?", 11), MODE_COLOUR[ctl] or C.muted, rowBg)
        local showing
        if g.lost then showing = "not answering"
        elseif s.powered == false then showing = "no power"
        elseif g.kind == "traffic" then
            local m = trafficModes(g)
            local parts = {}
            for _, l in ipairs(LAMPS) do
                if m[l] == "on" then parts[#parts + 1] = l elseif m[l] == "blink" then parts[#parts + 1] = l .. "*" end
            end
            showing = #parts > 0 and table.concat(parts, "+") or "dark"
        else showing = s.aspect and pretty(s.aspect.name) or "dark" end
        put(33, y, fit(showing, W - 33), (s.powered == false or g.lost) and C.red or C.paper, rowBg)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = W, y = y, id = "osel", i = i }
    end
    local bx = button(2, H - 2, "All stop", "allstop", "red")
    bx = button(bx, H - 2, "All go", "allgo", "green")
    bx = button(bx, H - 2, "Release all", "releaseall")
    button(bx, H - 2, "Refresh", "refresh")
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
            local col = e.kind == "error" and C.red or (e.kind == "go" and C.green or (e.kind == "warn" and C.yellow or C.paper))
            put(9, top + i - 1, fit(e.text, W - 9), col, C.bg)
        end
    end
    if n == 0 then centre(top + 3, "Nothing has happened yet.", C.muted, C.bg) end
end

local HELP = [[
Greenlight watches and runs CIO's CEE-wired signals.

CABLING: run a Peripheral Cable (C:EE addon) from a signal's data pin, set into the back of its junction box, to a signal pin. Every Traffic Light, Train Signal, Searchlight, Indicator and Crossing Light on the cable shows up on the left.

TRAFFIC LIGHTS: "Driven by" cycles computer, timer (the light's own phase program) and redstone. Clicking a lamp's Off / On / Blink, or Go, Slow, Stop, Flash and Dark, takes the lamps for this computer. The arrows by the phase jump through the program; linked auxiliaries follow.

TRAIN SIGNALS: click an aspect to show it (the signal goes to computer mode). Mode cycles redstone, create, manual and computer. Scan sets how deep it looks for dust or a Create signal. Release hands it back to the mode it had before.

OVERVIEW: every signal on one page. All stop shows red or the stop aspect everywhere; All go the clear one; Release all hands every signal back.

KEYS: Tab / Shift+Tab or 1-4 switch tabs, Up / Down pick a signal, Left / Right step the phase or aspect, G go, S slow, R stop (red), F flash, D dark, C cycles control, Space releases, Ctrl+Q quits.
]]

local function drawHelp()
    local top = 3
    local lines = wrap(HELP, W - 3)
    local rows = H - top - 1
    S.helpScroll = math.max(0, math.min(S.helpScroll, #lines - rows))
    for i = 1, rows do
        local l = lines[i + S.helpScroll]
        if l then put(2, top + i - 1, l, l:match("^%u+[%u ]*:") and C.yellow or C.paper, C.bg) end
    end
end

local PAGES = { signals = drawSignals, overview = drawOverview, log = drawLog, help = drawHelp }

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.bg)
    S.hits = {}
    if W < 45 or H < 17 then
        local l = wrap(("Greenlight needs a 51x19 screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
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

local function findSig(name)
    for _, g in ipairs(S.sigs) do if g.name == name then return g end end
end

local function nextEvent()
    local ev = { os.pullEvent() }
    local e = ev[1]
    if e == "traffic_signal_power" or e == "train_signal_power" then
        local g = findSig(ev[2])
        if g then
            addLog(sigName(g) .. (ev[3] and ": power back" or ": lost power"), ev[3] and "go" or "error")
            if not ev[3] then sound("alarm") end
        end
        S.refresh = true
        os.queueEvent("greenlight_refresh")
    elseif e == "train_signal_aspect" then
        local g = findSig(ev[2])
        if g then
            if g.s then g.s.aspect = (ev[4] or 0) > 0 and { index = ev[4], name = ev[3] } or nil end
            addLog(sigName(g) .. ": " .. ((ev[4] or 0) > 0 and pretty(ev[3]) or "dark"))
        end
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
    G = { "0111", "1000", "1011", "1001", "0111" },
    R = { "1110", "1001", "1110", "1010", "1001" },
    E = { "111", "100", "110", "100", "111" },
    N = { "1001", "1101", "1011", "1001", "1001" },
    L = { "100", "100", "100", "100", "111" },
    I = { "111", "010", "010", "010", "111" },
    H = { "1001", "1001", "1111", "1001", "1001" },
    T = { "111", "010", "010", "010", "010" },
}
local LOGO = "GREENLIGHT"

-- A traffic light on its side runs red, yellow, green; on green the logo
-- lights from the left, the slogan types itself and the bar fills.
local function splash(steps)
    local total = -1
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    local lx = math.max(1, math.floor((W - total) / 2) + 1)
    local top = math.max(1, math.floor((H - 17) / 2) + 1)
    local TAG = "Stop. Steady. Go!"
    local ANIM, HOLD, MAX = 2.4, 0.5, 3.2
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1
    local t0, skipped, frame = os.clock(), false, 0
    local heard = {}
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
        -- The light: red, then red+yellow, then green.
        local phase = p < 0.25 and 1 or (p < 0.45 and 2 or 3)
        local hx = math.floor((W - 19) / 2) + 1
        fill(hx, top, 19, 4, C.panel)
        local looks = { { C.red, C.redDk }, { C.yellow, C.yellowDk }, { C.green, C.greenDk } }
        local on = { phase <= 2, phase == 2, phase == 3 }
        for i = 1, 3 do fill(hx + 1 + (i - 1) * 6, top + 1, 5, 2, on[i] and looks[i][1] or looks[i][2]) end
        fill(hx + 9, top + 4, 1, 1, C.dim)
        -- The logo lights left to right once the light turns green.
        local front = lx + math.floor((total + 2) * math.max(0, math.min(1, (p - 0.45) / 0.35)))
        local x = lx
        for i = 1, #LOGO do
            local g = BIG[LOGO:sub(i, i)]
            for r, bits in ipairs(g) do
                for c = 1, #bits do
                    if bits:sub(c, c) == "1" then
                        local cx = x + c - 1
                        local litC = cx < front
                        local edge = cx >= front - 2 and cx < front
                        put(cx, top + 5 + r, " ", C.ink, litC and (edge and C.paper or C.green) or C.dim)
                    end
                end
            end
            x = x + #g[1] + 1
        end
        local wy = top + 12
        local typed = math.floor(#TAG * math.max(0, math.min(1, (p - 0.8) / 0.2)) + 0.5)
        if typed > 0 then centre(wy, fit(TAG:sub(1, typed), #TAG), C.paper, C.bg) end
        fill(barX, wy + 2, barW, 1, C.dim)
        local filled = math.floor(barW * p + 0.5)
        -- The bar runs red, yellow, green along its length.
        for i = 0, filled - 1 do
            local f = i / barW
            put(barX + i, wy + 2, " ", C.ink, f < 0.33 and C.red or (f < 0.66 and C.yellow or C.green))
        end
        centre(wy + 3, label, C.muted, C.bg)
        centre(H - 1, "Greenlight v" .. VERSION .. " - Built with Claude Code", C.muted, C.bg)
        centre(H, "for Create: Interoperable signals", C.dim, C.bg)
        buf.setVisible(true)
        if el >= MAX or (p >= 1 and el >= ANIM + HOLD) or (skipped and el >= 0.2) then break end
        if not heard[phase] then
            heard[phase] = true
            sound(phase == 3 and "go" or (phase == 2 and "beep" or "boop"))
        end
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
            put(x, y + i - 1, fit(" " .. it[1], w - #hint - 1) .. hint .. " ", C.ink, i == cur and C.yellow or C.paper)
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

local function sigJob(g, fn)
    enqueue(function()
        fn(g.h)
        g.stale = true
        S.refresh = true
        os.queueEvent("greenlight_refresh")
    end)
end

-- Remember who drove a signal before this computer took it, for Release.
local function remember(g)
    if not g.s then return end
    if g.kind == "traffic" then
        if g.s.control ~= "computer" and g.s.control ~= "auxiliary" then g.before = g.s.control end
    elseif g.s.mode ~= "computer" then g.before = g.s.mode end
end

local PRESETS = {
    go = { "off", "off", "on" }, slow = { "off", "on", "off" }, stop = { "on", "off", "off" },
    flash = { "off", "blink", "off" }, dark = { "off", "off", "off" },
}

local function trafficPreset(g, name)
    local p = PRESETS[name]
    remember(g)
    if g.s then
        g.s.control = "computer"
        g.s.lamps = { red = p[1], yellow = p[2], green = p[3] }
    end
    sigJob(g, function(h) call(h, "setLamps", p[1], p[2], p[3]) end)
end

local function showAspect(g, i)
    local a = g.aspects and g.aspects[i]
    if not a then return end
    remember(g)
    if g.s then g.s.mode = "computer"; g.s.aspect = { index = i, name = a.name } end
    sigJob(g, function(h)
        local _, err = call(h, "setAspect", i)
        if err then setStatus(tostring(err), "error") end
    end)
end

local function release(g)
    if not g.s then return end
    if g.kind == "traffic" then
        local to = g.before or ((g.s.phase and g.s.phase.timer) and "timer" or "redstone")
        sigJob(g, function(h) call(h, "setControl", to) end)
        if g.s.control == "computer" then addLog(sigName(g) .. ": released to " .. to) end
        g.s.control = to
    else
        local to = g.before or "redstone"
        sigJob(g, function(h) call(h, "setMode", to) end)
        if g.s.mode == "computer" then addLog(sigName(g) .. ": released to " .. to) end
        g.s.mode = to
    end
    g.before = nil
end

local function stopSig(g)
    if g.kind == "traffic" then trafficPreset(g, "stop") else showAspect(g, stopAspect(g)) end
end

local function goSig(g)
    if g.kind == "traffic" then trafficPreset(g, "go") else showAspect(g, clearAspect(g)) end
end

local function cycle(list, cur, dir)
    local i = 1
    for n, v in ipairs(list) do if v == cur then i = n end end
    return list[(i - 1 + dir) % #list + 1]
end

local function cycleControl(g, dir)
    if not (g and g.s) then return end
    if g.kind == "traffic" then
        local to = cycle(CONTROLS, g.s.control, dir or 1)
        if to == "computer" then remember(g) end
        g.s.control = to
        sigJob(g, function(h) call(h, "setControl", to) end)
        setStatus(sigName(g) .. " now driven by " .. to .. ".")
    else
        local to = cycle(MODES, g.s.mode, dir or 1)
        if to == "computer" then remember(g) end
        g.s.mode = to
        sigJob(g, function(h) call(h, "setMode", to) end)
        setStatus(sigName(g) .. " now in " .. to .. " mode.")
    end
    sound("click")
end

local function stepSig(g, dir)
    if not (g and g.s) then return end
    if g.kind == "traffic" then
        local p = g.s.phase
        if not p or (p.count or 0) == 0 then return end
        local to = ((p.index or 1) - 1 + dir) % p.count + 1
        p.index = to
        sigJob(g, function(h) call(h, "setPhase", to) end)
        setStatus(("%s: phase %d."):format(sigName(g), to))
    else
        local n = #(g.aspects or {})
        if n == 0 then return end
        local cur = g.s.aspect and g.s.aspect.index or 0
        local to = (cur - 1 + dir) % n + 1
        if cur == 0 then to = dir > 0 and 1 or n end
        showAspect(g, to)
        setStatus(sigName(g) .. ": " .. pretty(g.aspects[to].name) .. ".")
    end
    sound("click")
end

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then fs.delete(STARTUP); setStatus("Greenlight will no longer start at boot."); return end
    local prog = shell and shell.getRunningProgram() or "greenlight.lua"
    local f = fs.open(STARTUP, "w")
    if f then f.write(('shell.run("/%s")\n'):format(prog)); f.close() end
    setStatus("Greenlight starts at boot.")
end

local function menu(x)
    local i = dropdown(x, 2, {
        { "Sound", settings.sound and "on" or "off" },
        { "Run at boot", autostartOn() and "on" or "off" },
        { "Help", "4" },
        { "Quit", "Ctrl+Q" },
    })
    if i == 1 then settings.sound = not settings.sound; saveSettings()
    elseif i == 2 then toggleAutostart()
    elseif i == 3 then S.tab = "help"
    elseif i == 4 then S.quit = true end
end

local function act(h)
    local id = h.id
    local g = selSig()
    if PAGES[id] then S.tab = id; return end
    if id == "menu" then menu(h.x1)
    elseif id == "sel" then S.sel = h.i; S.aspectScroll = 0
    elseif id == "osel" then S.sel = h.i; S.tab = "signals"; S.aspectScroll = 0
    elseif id == "refresh" then S.rescan = true; os.queueEvent("greenlight_refresh"); setStatus("Looking for signals...")
    elseif id == "allstop" then
        for _, s in ipairs(S.sigs) do if s.s then stopSig(s) end end
        addLog("All stop", "error"); setStatus("Every signal shows stop.", "error"); sound("stop")
    elseif id == "allgo" then
        for _, s in ipairs(S.sigs) do if s.s then goSig(s) end end
        addLog("All go", "go"); setStatus("Every signal shows go.", "go"); sound("go")
    elseif id == "releaseall" then
        for _, s in ipairs(S.sigs) do release(s) end
        setStatus("Every signal handed back."); sound("click")
    elseif not g then return
    elseif id == "control" or id == "mode" then cycleControl(g, h.dir)
    elseif id == "lamp" then
        remember(g)
        local m = trafficModes(g)
        local modes = { red = m.red or "off", yellow = m.yellow or "off", green = m.green or "off" }
        modes[h.lamp] = h.state
        g.s.control, g.s.lamps = "computer", modes
        sigJob(g, function(hd) call(hd, "setLamps", modes.red, modes.yellow, modes.green) end)
        sound("click")
    elseif id == "preset" then
        trafficPreset(g, h.preset)
        addLog(sigName(g) .. ": " .. h.preset, h.preset == "stop" and "error" or (h.preset == "go" and "go" or nil))
        sound(h.preset == "go" and "go" or (h.preset == "stop" and "stop" or "click"))
    elseif id == "phase" or id == "step" then stepSig(g, h.dir)
    elseif id == "aspect" then
        showAspect(g, h.i)
        setStatus(sigName(g) .. ": " .. pretty(g.aspects[h.i].name) .. ".")
        sound("click")
    elseif id == "tpreset" then
        if h.preset == "stop" then stopSig(g); sound("stop") else goSig(g); sound("go") end
        local a = g.s.aspect
        if a then addLog(sigName(g) .. ": " .. pretty(a.name), h.preset == "stop" and "error" or "go") end
    elseif id == "release" then release(g); setStatus(sigName(g) .. " handed back."); sound("click")
    elseif id == "scan" then
        local to = math.max(1, math.min(15, (g.s.scanRange or 8) + h.dir))
        g.s.scanRange = to
        sigJob(g, function(hd) call(hd, "setScanRange", to) end)
    end
end

local TAB_ORDER = { "signals", "overview", "log", "help" }

local function onKey(k)
    if k == keys.tab then
        local i = 1
        for n, t in ipairs(TAB_ORDER) do if t == S.tab then i = n end end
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
    local g = selSig()
    if k == keys.up then S.sel = math.max(1, S.sel - 1); S.aspectScroll = 0
    elseif k == keys.down then S.sel = math.min(math.max(1, #S.sigs), S.sel + 1); S.aspectScroll = 0
    elseif k == keys.left then stepSig(g, -1)
    elseif k == keys.right then stepSig(g, 1)
    elseif k == keys.space and g then release(g); setStatus(sigName(g) .. " handed back.")
    end
end

local CHAR_ACTIONS = { g = "go", s = "slow", r = "stop", f = "flash", d = "dark" }

local function onChar(c)
    if S.ctrl then return end
    local n = tonumber(c)
    if n and TAB_ORDER[n] then S.tab = TAB_ORDER[n]; return end
    local g = selSig()
    if not (g and g.s) then return end
    c = c:lower()
    if c == "c" then cycleControl(g, 1); return end
    local p = CHAR_ACTIONS[c]
    if not p then return end
    if g.kind == "traffic" then act({ id = "preset", preset = p })
    elseif p == "go" or p == "stop" then act({ id = "tpreset", preset = p == "go" and "clear" or "stop" }) end
end

---------------------------------------------------------------- coroutines

-- Reads every signal once a second (getStatus: one server-thread call each,
-- the phase program / aspects every 10 s), beside the UI so it never eats the
-- UI's events.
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
            if manual then setStatus(("Found %d signal%s."):format(#S.sigs, #S.sigs == 1 and "" or "s")) end
        end
        S.refresh = false
        for _, g in ipairs(S.sigs) do probe(g) end
        S.scanned = true
        os.queueEvent("greenlight_polled")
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
            os.queueEvent("greenlight_redraw")
        else
            os.pullEvent("greenlight_job")
        end
    end
end

local function ui()
    splash({
        { 0.00, "Warming the bulbs..." },
        { 0.30, "", function()
            if not S.scanned then return "Looking for signals..." end
            local n = #S.sigs
            return n == 0 and "No signal cabled yet" or ("Found %d signal%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.65, "Reading the aspects..." },
        { 1.00, "Green across the board!" },
    })
    setStatus(#S.sigs == 0 and "No signal found - cable a signal's data pin to a signal pin." or "Ready.")
    local blink = os.startTimer(0.5)
    while not S.quit do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "timer" and a == S.flashTimer then
            S.flash = nil
        elseif e == "timer" and a == blink then
            S.blinkOn = not S.blinkOn
            blink = os.startTimer(0.5)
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
            elseif S.tab == "overview" then S.overScroll = math.max(0, S.overScroll + a)
            elseif b <= LW then S.sel = math.max(1, math.min(#S.sigs, S.sel + a)); S.aspectScroll = 0
            else S.aspectScroll = math.max(0, S.aspectScroll + a) end
        elseif e == "key" then onKey(a)
        elseif e == "char" then onChar(a)
        end
    end
end

local function main()
    if not fs.exists("greenlight") then fs.makeDir("greenlight") end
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
if not ok and err ~= "Terminated" then printError("Greenlight crashed: " .. tostring(err)) end
