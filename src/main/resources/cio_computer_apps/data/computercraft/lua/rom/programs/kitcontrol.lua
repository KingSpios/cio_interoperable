-- KitControl: watch and run CIO Power Kits from a computer.
--
-- Cable a Tier 2-4 Power Kit's signal nub (the 1 px nub under its body, there
-- with the C:EE addon installed) to this computer's signal pin with a Peripheral
-- Cable, and KitControl finds it: intake, usage, both rails, temperature and the
-- fault fuse at a glance; the master switch, the intake tap and (Industrial kit)
-- the control-panel levers from the screen; a usage graph; and Guard, which
-- switches a kit off before it cooks or blows and back on once it has cooled.
--
-- Settings live in /kitcontrol/settings.lua.

local VERSION = "1.0"
local SETTINGS_FILE = "kitcontrol/settings.lua"
local STARTUP = "startup/kitcontrol.lua"
local HISTORY = 48

local DEFAULTS = {
    sound = true,
    guard = {},          -- by kit name: { heat = bool, heatPct = n, fault = bool, restart = bool, coolPct = n }
}
local settings = {}

-- Theme: dull steel blue with electricity yellow. Light paper lives in the lime
-- slot and nothing is pure white, so the C:EE mouse pointer stays visible.
local C = {
    bg = colours.black, panel = colours.grey, dim = colours.brown, muted = colours.lightGrey,
    paper = colours.lime, ink = colours.blue, steel = colours.lightBlue, yellow = colours.yellow,
    yellowDk = colours.orange, red = colours.red, green = colours.green, pointer = colours.white,
}
local PALETTE = {
    [C.bg] = 0x1A2433, [C.panel] = 0x27364B, [C.dim] = 0x394B63, [C.muted] = 0x8A9BB1,
    [C.paper] = 0xE6ECF2, [C.ink] = 0x111925, [C.steel] = 0x5B7FA6, [C.yellow] = 0xF5D33A,
    [C.yellowDk] = 0xB38E16, [C.red] = 0xE2533F, [C.green] = 0x63BE6E, [C.pointer] = 0xF5E27A,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local S = {
    tab = "kits", kits = {}, sel = 1, quit = false, status = "", statusKind = "info",
    hits = {}, navHits = {}, jobs = {}, rescan = false, scanned = false, refresh = false,
    log = {}, logScroll = 0, flash = nil, flashUntil = 0, helpScroll = 0,
}

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

local function enqueue(fn)
    S.jobs[#S.jobs + 1] = fn
    os.queueEvent("kitcontrol_job")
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

-- 1234 -> "1234 W", 12345 -> "12.3 kW".
local function watts(w)
    w = tonumber(w) or 0
    if w >= 10000 then return ("%.1f kW"):format(w / 1000) end
    return ("%d W"):format(math.floor(w + 0.5))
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

local function guardOf(kit)
    local g = settings.guard[kit.name]
    if type(g) ~= "table" then
        g = { heat = true, heatPct = 85, fault = true, restart = false, coolPct = 50 }
        settings.guard[kit.name] = g
    end
    return g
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
    zap = { notes = { { "bit", 20 }, { "bit", 24 } }, volume = 0.5 },
    alarm = { notes = { { "bell", 20 }, { "bell", 14 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
    hum = { notes = { { "didgeridoo", 3 } }, volume = 0.4 },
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

---------------------------------------------------------------- kits

local function call(h, name, ...)
    local f = h and h[name]
    if type(f) ~= "function" then return nil end
    local ok, a, b, c = pcall(f, ...)
    if ok then return a, b, c end
    return nil, a
end

local TIER_NAME = { [2] = "Domestic", [3] = "Commercial", [4] = "Industrial" }
local TIER_SHORT = { [2] = "Domestic", [3] = "Commerc.", [4] = "Industr." }

local function kitName(k)
    if k.label then return k.label end
    return k.name
end

-- Kits are the ones mounted on this computer's sides by their Peripheral Cable.
local function discoverKits()
    local list, old = {}, {}
    for _, k in ipairs(S.kits) do old[k.name] = k end
    for _, n in ipairs(peripheral.getNames()) do
        if peripheral.getType(n) == "cio_power_kit" then
            local k = old[n] or { name = n, hist = {} }
            k.h = peripheral.wrap(n)
            list[#list + 1] = k
        end
    end
    table.sort(list, function(a, b) return a.name < b.name end)
    local selName = S.kits[S.sel] and S.kits[S.sel].name
    S.kits = list
    S.sel = 1
    for i, k in ipairs(list) do if k.name == selName then S.sel = i end end
end

local function probeKit(k)
    local s = call(k.h, "getStatus")
    if type(s) ~= "table" then k.lost = true; return end
    k.lost = false
    k.s = s
    if not k.taps then k.taps = call(k.h, "getIntakeTaps") or {} end
    if not k.label then
        local nm = call(k.h, "getName")
        if nm then k.label = (TIER_SHORT[s.tier] or nm):sub(1, 8) .. (s.grid and (" " .. s.grid:upper()) or "") end
    end
    local hist = k.hist
    hist[#hist + 1] = s.usage or 0
    while #hist > HISTORY do table.remove(hist, 1) end
end

local function selKit() return S.kits[S.sel] end

---------------------------------------------------------------- guard

-- Guard reads every status the poller brings and switches a kit off before it
-- overheats or a faulting rail burns its fuse down; optionally back on once it
-- has cooled. It only ever turns back on a kit it switched off itself.
local function guard(k)
    local s = k.s
    if not s then return end
    local g = guardOf(k)
    local over = s.overheatTemperature or 0
    if s.on then
        local why
        if g.heat and over > 0 and s.temperature >= over * g.heatPct / 100 then
            why = ("core at %d C (%d%% of %d)"):format(math.floor(s.temperature), g.heatPct, math.floor(over))
        elseif g.fault and (s.faultProgress or 0) > 0 then
            local rail = (s.rails["12v"].faulted and "12V") or (s.rails["120v"].faulted and "120V") or "a"
            why = rail .. " rail overloaded, fuse at " .. math.floor(s.faultProgress * 100) .. "%"
        end
        if why and not k.guardBusy then
            k.guardBusy = true
            enqueue(function()
                call(k.h, "setOn", false)
                k.guardOff, k.guardBusy = true, false
                S.refresh = true
                os.queueEvent("kitcontrol_refresh")
            end)
            addLog(kitName(k) .. ": Guard switched it off - " .. why, "guard")
            setStatus("Guard switched " .. kitName(k) .. " off: " .. why .. ".", "error")
            sound("alarm")
        end
    elseif k.guardOff and g.restart and over > 0 and s.temperature <= over * g.coolPct / 100
        and (s.faultProgress or 0) == 0 and not k.guardBusy then
        -- A load that keeps cooking the kit would cycle it for ever: three restarts
        -- in five minutes and Guard leaves it off for a person to look at.
        local recent = {}
        for _, t in ipairs(k.restarts or {}) do if os.clock() - t < 300 then recent[#recent + 1] = t end end
        k.restarts = recent
        if #recent >= 3 then
            if not k.gaveUp then
                k.gaveUp = true
                addLog(kitName(k) .. ": restarted 3 times in 5 minutes - Guard leaves it off", "error")
                setStatus(kitName(k) .. " keeps overheating: Guard leaves it off. Lower its load.", "error")
            end
            return
        end
        recent[#recent + 1] = os.clock()
        k.guardBusy = true
        enqueue(function()
            call(k.h, "setOn", true)
            k.guardOff, k.guardBusy = false, false
            S.refresh = true
            os.queueEvent("kitcontrol_refresh")
        end)
        addLog(kitName(k) .. ": cooled down, Guard switched it back on", "guard")
        sound("zap")
    end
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

local function button(x, y, label, id, primary, extra)
    local s = " " .. label .. " "
    local pressed = S.flash == id and os.clock() < S.flashUntil
    local fg, bg = primary and C.ink or C.paper, primary and C.yellow or C.dim
    if pressed then fg, bg = C.ink, C.paper end
    put(x, y, s, fg, bg)
    local hit = { x1 = x, x2 = x + #s - 1, y = y, id = id, button = true }
    if extra then for k, v in pairs(extra) do hit[k] = v end end
    S.hits[#S.hits + 1] = hit
    return x + #s + 1
end

local function tick(x, y, on, label, id)
    put(x, y, on and "[\215]" or "[ ]", on and C.yellow or C.muted, C.bg)
    put(x + 4, y, label, C.paper, C.bg)
    S.hits[#S.hits + 1] = { x1 = x, x2 = x + 3 + #label, y = y, id = id, button = true }
    return x + 5 + #label + 2
end

-- A horizontal meter; frac 1.0 fills it, past 1.0 the overflow shows red.
local function meter(x, y, w, frac, colour)
    frac = math.max(0, frac or 0)
    fill(x, y, w, 1, C.panel)
    local n = math.floor(w * math.min(1, frac) + 0.5)
    fill(x, y, n, 1, frac > 1 and C.red or colour)
end

local function loadColour(frac)
    if frac >= 1 then return C.red elseif frac >= 0.8 then return C.yellowDk end
    return C.yellow
end

local TABS = { { "Kits", "kits" }, { "Rails", "rails" }, { "Levers", "levers" }, { "Guard", "guard" }, { "Log", "log" } }

local function drawNav()
    fill(1, 1, W, 1, C.bg)
    put(1, 1, " KITCONTROL ", C.ink, C.yellow)
    local on, total = 0, 0
    for _, k in ipairs(S.kits) do total = total + ((k.s and k.s.usage) or 0); if k.s and k.s.on then on = on + 1 end end
    local right = {
        { (" %d/%d on "):format(on, #S.kits), C.paper },
        { " " .. watts(total) .. " ", C.yellow },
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
    put(2, H, fit(S.status, W - 2), S.statusKind == "error" and C.yellow or C.paper, C.panel)
end

local function noKits(top)
    local msg = {
        "No Power Kit found.",
        "",
        "Run a Peripheral Cable from a Tier 2, 3 or 4",
        "Power Kit's signal nub (the small nub under",
        "its body) to one of this computer's signal",
        "pins, then press Refresh.",
    }
    for i, l in ipairs(msg) do centre(top + 2 + i, l, i == 1 and C.yellow or C.paper, C.bg) end
    button(math.floor(W / 2) - 5, top + 10, "Refresh", "refresh", true)
end

-- The kit list down the left of the Kits / Rails / Levers / Guard pages.
local LW = 15
local function drawList(top)
    fill(1, top, LW, H - top, C.panel)
    for i, k in ipairs(S.kits) do
        local y = top + i - 1
        if y > H - 3 then break end
        local sel = i == S.sel
        local s = k.s or {}
        local dot = k.lost and C.muted or (s.on and (((s.faultProgress or 0) > 0) and C.red or C.green) or C.yellowDk)
        put(1, y, " \7", dot, sel and C.yellow or C.panel)
        put(3, y, fit(" " .. kitName(k), LW - 2), sel and C.ink or C.paper, sel and C.yellow or C.panel)
        S.hits[#S.hits + 1] = { x1 = 1, x2 = LW, y = y, id = "sel", i = i }
    end
    button(2, H - 2, "Refresh", "refresh")
end

---------------------------------------------------------------- page: kits

local function drawKits()
    local top = 3
    if #S.kits == 0 then noKits(top); return end
    drawList(top)
    local k = selKit()
    local s = k.s
    local x = LW + 2
    local rw = W - x
    if not s then put(x, top + 2, "Reading the kit...", C.muted, C.bg); return end
    put(x, top + 1, fit(((TIER_NAME[s.tier] or "?") .. " Power Kit"), rw - 10), C.yellow, C.bg)
    put(W - 9, top + 1, fit(s.grid and s.grid:upper() or "", 4), C.steel, C.bg)
    -- The master switch, drawn as a knife switch.
    local swOn = s.on
    put(x, top + 3, "Switch", C.muted, C.bg)
    put(x + 8, top + 3, swOn and " ON \26\26\26 " or " OFF \27\27 ", swOn and C.ink or C.paper, swOn and C.yellow or C.dim)
    S.hits[#S.hits + 1] = { x1 = x + 8, x2 = x + 17, y = top + 3, id = "switch", button = true }
    put(x + 20, top + 3, fit(s.powered and "intake live" or "no intake", rw - 20), s.powered and C.green or C.red, C.bg)
    -- Intake and tap.
    put(x, top + 5, "Intake", C.muted, C.bg)
    put(x + 8, top + 5, fit(("%.1f V"):format(s.intakeVoltage or 0), 9), C.paper, C.bg)
    put(x + 17, top + 5, "tap", C.muted, C.bg)
    local bx = button(x + 21, top + 5, "\27", "tapdown")
    put(bx - 1, top + 5, fit(" " .. (s.intakeTapLabel or "?") .. " ", 7), C.yellow, C.bg)
    button(bx + 6, top + 5, "\26", "tapup")
    -- Usage.
    put(x, top + 6, "Usage", C.muted, C.bg)
    put(x + 8, top + 6, fit(watts(s.usage), 10), C.yellow, C.bg)
    -- Line Outlet (tiers 3-4); hvFeedWatts is its old name, on older CIO versions.
    local lineW = s.lineOutletWatts or s.hvFeedWatts or 0
    if lineW > 0 then put(x + 19, top + 6, fit("Line " .. watts(lineW), rw - 19), C.muted, C.bg) end
    -- Rails.
    local function rail(y, label, r)
        put(x, y, fit(label, 6), C.muted, C.bg)
        local frac = r.load or 0
        meter(x + 6, y, 14, frac, loadColour(frac))
        local tag = r.faulted and " FAULT" or (r.live and "" or " off")
        put(x + 21, y, fit(("%3d%% %s%s"):format(math.floor(frac * 100 + 0.5), watts(r.watts), tag), rw - 21),
            r.faulted and C.red or C.paper, C.bg)
    end
    rail(top + 8, "12V", s.rails["12v"])
    rail(top + 9, "120V", s.rails["120v"])
    -- Temperature and fuse.
    local over = s.overheatTemperature or 1
    local heat = (s.temperature or 0) / over
    put(x, top + 11, "Core", C.muted, C.bg)
    meter(x + 6, top + 11, 14, heat, heat >= 0.8 and C.red or (heat >= 0.6 and C.yellowDk or C.steel))
    put(x + 21, top + 11, fit(("%d / %d C"):format(math.floor(s.temperature or 0), math.floor(over)), rw - 21), C.paper, C.bg)
    put(x, top + 12, "Fuse", C.muted, C.bg)
    local fuse = s.faultProgress or 0
    meter(x + 6, top + 12, 14, fuse, C.red)
    put(x + 21, top + 12, fit(fuse > 0 and ("burning %d%%"):format(math.floor(fuse * 100)) or "healthy", rw - 21),
        fuse > 0 and C.red or C.green, C.bg)
    local g = guardOf(k)
    put(x, top + 13, fit("Guard " .. ((g.heat or g.fault) and "watching" or "off") .. (k.guardOff and " - switched it off" or ""), rw),
        (g.heat or g.fault) and C.steel or C.muted, C.bg)
    bx = button(x, H - 2, s.on and "Switch off" or "Switch on", "switch", true)
    if s.levers then button(bx, H - 2, "Levers", "tolevers") end
end

---------------------------------------------------------------- page: rails

local function drawRails()
    local top = 3
    if #S.kits == 0 then noKits(top); return end
    drawList(top)
    local k = selKit()
    local s = k.s
    local x = LW + 2
    local rw = W - x
    if not s then return end
    local function box(y, title, r)
        put(x, y, fit(title, rw), C.yellow, C.bg)
        local frac = r.load or 0
        meter(x, y + 1, rw - 1, frac, loadColour(frac))
        put(x, y + 2, fit(("%s of %s, trips %s"):format(watts(r.watts), watts(r.softCap), watts(r.hardCap)), rw), C.paper, C.bg)
        put(x, y + 3, fit(("%.1f V   %d appliance%s   %s"):format(r.voltage or 0, r.appliances or 0,
            (r.appliances or 0) == 1 and "" or "s", r.faulted and "FAULT" or (r.live and "live" or "dead")), rw),
            r.faulted and C.red or C.muted, C.bg)
    end
    box(top + 1, "12 V rail (lights, 12 V feed)", s.rails["12v"])
    box(top + 6, "120 V rail (appliances, feeds)", s.rails["120v"])
    -- Usage over the last HISTORY seconds, in watts.
    put(x, top + 11, fit("Usage, last " .. HISTORY .. " s", rw), C.yellow, C.bg)
    local hist = k.hist
    local peak = 1
    for _, v in ipairs(hist) do if v > peak then peak = v end end
    local gw = math.min(rw - 1, HISTORY)
    local gh = 3
    for c = 1, gw do
        local v = hist[#hist - gw + c] or 0
        local level = v / peak * gh
        for r = 1, gh do
            -- Bars grow up from the bottom row; a cell lights once half full.
            local lit = level - (gh - r) >= 0.5 or (r == gh and v > 0)
            put(x + c - 1, top + 11 + r, " ", C.yellow, lit and C.yellow or C.panel)
        end
    end
    put(x, top + 15, fit("peak " .. watts(peak), rw), C.muted, C.bg)
end

---------------------------------------------------------------- page: levers

-- "hv" is the Line Outlet lever's old name; every CIO version accepts it.
local LEVERS = { { "main", "MAIN" }, { "hv", "LINE" }, { "120v", "120V" }, { "12v", "12V" } }

local function drawLevers()
    local top = 3
    if #S.kits == 0 then noKits(top); return end
    drawList(top)
    local k = selKit()
    local s = k.s
    local x = LW + 2
    if not s then return end
    if not s.levers then
        local l = wrap("Only the Industrial (tier 4) Power Kit has control-panel levers. Use the master switch on the Kits page.", W - x - 1)
        for i, line in ipairs(l) do put(x, top + 2 + i, line, C.muted, C.bg) end
        return
    end
    put(x, top + 1, "Control panel: -20% power a step", C.yellow, C.bg)
    for i, lv in ipairs(LEVERS) do
        local cx = x + 1 + (i - 1) * 8
        local step = s.levers[lv[1]] or 0
        put(cx, top + 3, fit(lv[2], 6), C.paper, C.bg)
        for st = 0, 5 do
            local y = top + 4 + st * 2
            local here = st == step
            local bg = here and C.yellow or (st < step and C.panel or C.dim)
            fill(cx, y, 3, 1, bg)
            if here then put(cx, y, "===", C.ink, bg) end
            put(cx + 4, y, st == 5 and "off" or tostring(100 - st * 20), st == 5 and C.red or C.muted, C.bg)
            S.hits[#S.hits + 1] = { x1 = cx, x2 = cx + 2, y = y, id = "lever", lever = lv[1], step = st, button = true }
        end
    end
end

---------------------------------------------------------------- page: guard

local function drawGuard()
    local top = 3
    if #S.kits == 0 then noKits(top); return end
    drawList(top)
    local k = selKit()
    local g = guardOf(k)
    local x = LW + 2
    local rw = W - x
    put(x, top + 1, fit("Guard for " .. kitName(k), rw), C.yellow, C.bg)
    local l = wrap("Switches the kit off before it overheats or an overloaded rail burns its fuse down (a kit explodes when either runs out).", rw)
    for i, line in ipairs(l) do put(x, top + 2 + i, line, C.muted, C.bg) end
    local y = top + 4 + #l
    tick(x, y, g.heat, "Off at", "gheat")
    button(x + 12, y, "-", "gheatdown")
    put(x + 16, y, ("%d%%"):format(g.heatPct), C.yellow, C.bg)
    button(x + 21, y, "+", "gheatup")
    put(x + 4, y + 1, "of the overheat point", C.muted, C.bg)
    tick(x, y + 2, g.fault, "Off when a rail faults", "gfault")
    tick(x, y + 4, g.restart, "Back on at", "grestart")
    button(x + 16, y + 4, "-", "gcooldown")
    put(x + 20, y + 4, ("%d%%"):format(g.coolPct), C.yellow, C.bg)
    button(x + 25, y + 4, "+", "gcoolup")
    put(x + 4, y + 5, "once cooled to this", C.muted, C.bg)
    local note = k.guardOff and "Guard has this kit switched off." or "Guard only restarts kits it switched off."
    put(x, y + 7, fit(note, rw), k.guardOff and C.yellow or C.muted, C.bg)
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
            put(9, top + i - 1, fit(e.text, W - 9), e.kind == "guard" and C.yellow or (e.kind == "error" and C.red or C.paper), C.bg)
        end
    end
    if n == 0 then centre(top + 3, "Nothing has happened yet.", C.muted, C.bg) end
end

local HELP = [[
KitControl watches and runs CIO Power Kits.

CABLING: run a Peripheral Cable (C:EE addon) from a Tier 2, 3 or 4 Power Kit's signal nub, the small nub under its body, to a signal pin. Every kit on the cable shows up on the left.

KITS: the switch throws the kit's master switch (slide switch, E-Stop, or the Industrial kit's main lever). The arrows move the intake tap. Rails show their load against the rated (soft) cap: past it the rail faults and its fuse starts to burn.

RAILS: both rails in detail, and the kit's usage over the last minute.

LEVERS: the Industrial kit's control panel. Click a step: each one passes 20% less power, the bottom one is off.

GUARD: switches a kit off when its core nears the overheat point or a rail faults, and optionally back on once it has cooled. It never restarts a kit you switched off yourself.

KEYS: Tab / Shift+Tab or 1-5 switch tabs, Up / Down pick a kit, Space throws the switch, Left / Right move the tap, Ctrl+Q quits.
]]

local function drawHelp()
    local top = 3
    local lines = wrap(HELP, W - 3)
    local rows = H - top - 1
    S.helpScroll = math.max(0, math.min(S.helpScroll, #lines - rows))
    for i = 1, rows do
        local l = lines[i + S.helpScroll]
        if l then put(2, top + i - 1, l, l:match("^%u+:") and C.yellow or C.paper, C.bg) end
    end
end

local PAGES = { kits = drawKits, rails = drawRails, levers = drawLevers, guard = drawGuard, log = drawLog, help = drawHelp }

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.bg)
    S.hits = {}
    if W < 45 or H < 17 then
        local l = wrap(("KitControl needs a 51x19 screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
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
    if e == "power_kit_state" then
        S.refresh = true
        os.queueEvent("kitcontrol_refresh")
        for _, k in ipairs(S.kits) do
            if k.name == ev[2] then
                local was = k.s and k.s.on
                if was ~= nil and was ~= ev[3] then addLog(kitName(k) .. (ev[3] and ": switched on" or ": switched off")) end
                if k.s then k.s.on, k.s.powered = ev[3], ev[4] end
            end
        end
    elseif e == "kitcontrol_polled" then
        for _, k in ipairs(S.kits) do
            local s = k.s
            if s then
                local faulted = s.rails["12v"].faulted or s.rails["120v"].faulted
                if faulted and not k.wasFaulted then addLog(kitName(k) .. ": rail overloaded, fuse burning", "error"); sound("alarm") end
                k.wasFaulted = faulted
                guard(k)
            end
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
    K = { "1001", "1010", "1100", "1010", "1001" },
    I = { "111", "010", "010", "010", "111" },
    T = { "111", "010", "010", "010", "010" },
    C = { "011", "100", "100", "100", "011" },
    O = { "0110", "1001", "1001", "1001", "0110" },
    N = { "1001", "1101", "1011", "1001", "1001" },
    R = { "1110", "1001", "1110", "1010", "1001" },
    L = { "100", "100", "100", "100", "111" },
}
local LOGO = "KITCONTROL"
local BOLT = { "  /|", " / |", "/__ ", "  //", " / ", "/" }

-- A bolt strikes, current runs into the logo from the left and lights it
-- letter by letter, and a meter climbs to full scale.
local function splash(steps)
    local total = -1
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    local lx = math.max(1, math.floor((W - total) / 2) + 1)
    local top = math.max(1, math.floor((H - 18) / 2) + 1)
    local TAG = "Power, under control!"
    local ANIM, HOLD, MAX = 2.2, 0.5, 3.0
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1
    local t0, skipped, frame, chimed, zapped = os.clock(), false, 0, false, false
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
        -- The bolt, flickering while it strikes.
        local strike = p < 0.3
        if not strike or frame % 3 ~= 0 then
            local bx = math.floor(W / 2) - 1
            for i, l in ipairs(BOLT) do put(bx, top + i - 1, l, strike and C.paper or C.yellow, C.bg) end
        end
        -- Current flows into the logo from the left.
        local front = lx + math.floor((total + 2) * math.max(0, math.min(1, (p - 0.25) / 0.55)))
        local x = lx
        for i = 1, #LOGO do
            local g = BIG[LOGO:sub(i, i)]
            for r, bits in ipairs(g) do
                for c = 1, #bits do
                    if bits:sub(c, c) == "1" then
                        local cx = x + c - 1
                        local lit = cx < front
                        local edge = cx >= front - 2 and cx < front
                        put(cx, top + 6 + r, " ", C.ink, lit and (edge and C.paper or C.yellow) or C.dim)
                    end
                end
            end
            x = x + #g[1] + 1
        end
        -- A sparking wire into the first letter.
        if p < 0.85 then
            local sx = lx - 2
            put(sx, top + 9, frame % 2 == 0 and "*" or "+", C.yellow, C.bg)
        end
        local wy = top + 13
        local typed = math.floor(#TAG * math.max(0, math.min(1, (p - 0.75) / 0.25)) + 0.5)
        if typed > 0 then centre(wy, fit(TAG:sub(1, typed), #TAG), C.paper, C.bg) end
        fill(barX, wy + 2, barW, 1, C.dim)
        fill(barX, wy + 2, math.floor(barW * p + 0.5), 1, C.yellow)
        centre(wy + 3, label, C.muted, C.bg)
        centre(H - 1, "KitControl v" .. VERSION .. " - Built with Claude Code", C.muted, C.bg)
        centre(H, "for Create: Interoperable Power Kits", C.dim, C.bg)
        buf.setVisible(true)
        if el >= MAX or (p >= 1 and el >= ANIM + HOLD) or (skipped and el >= 0.2) then break end
        if not zapped and p > 0.05 then zapped = true; sound("zap") end
        if typed > 0 and not chimed then chimed = true; sound("click") end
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

local function kitJob(k, fn)
    enqueue(function()
        fn(k.h)
        S.refresh = true
        os.queueEvent("kitcontrol_refresh")
    end)
end

local function toggleSwitch()
    local k = selKit()
    if not (k and k.s) then return end
    local on = not k.s.on
    -- The player decided: Guard leaves it alone, and starts counting afresh.
    k.guardOff, k.gaveUp, k.restarts = false, false, {}
    kitJob(k, function(h)
        call(h, "setOn", on)
        setStatus(kitName(k) .. (on and " switched on." or " switched off."))
    end)
    addLog(kitName(k) .. (on and ": switched on from here" or ": switched off from here"))
    sound("click")
end

local function moveTap(d)
    local k = selKit()
    if not (k and k.s) then return end
    local n = #(k.taps or {})
    local to = (k.s.intakeTap or 1) + d
    if to < 1 or to > n then return end
    kitJob(k, function(h)
        call(h, "setIntakeTap", to)
        setStatus(("Intake tap: %s."):format(k.taps[to] and k.taps[to].label or tostring(to)))
    end)
    sound("click")
end

local function setLever(lever, step)
    local k = selKit()
    if not (k and k.s and k.s.levers) then return end
    k.s.levers[lever] = step
    kitJob(k, function(h) call(h, "setLever", lever, step) end)
end

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then fs.delete(STARTUP); setStatus("KitControl will no longer start at boot."); return end
    local prog = shell and shell.getRunningProgram() or "kitcontrol.lua"
    local f = fs.open(STARTUP, "w")
    if f then f.write(('shell.run("/%s")\n'):format(prog)); f.close() end
    setStatus("KitControl starts at boot.")
end

local function menu(x)
    local i = dropdown(x, 2, {
        { "Sound", settings.sound and "on" or "off" },
        { "Run at boot", autostartOn() and "on" or "off" },
        { "Help", "6" },
        { "Quit", "Ctrl+Q" },
    })
    if i == 1 then settings.sound = not settings.sound; saveSettings()
    elseif i == 2 then toggleAutostart()
    elseif i == 3 then S.tab = "help"
    elseif i == 4 then S.quit = true end
end

local function act(h)
    local id = h.id
    local k = selKit()
    if PAGES[id] then S.tab = id; return end
    if id == "menu" then menu(h.x1)
    elseif id == "sel" then S.sel = h.i
    elseif id == "refresh" then S.rescan = true; os.queueEvent("kitcontrol_refresh"); setStatus("Looking for Power Kits...")
    elseif id == "switch" then toggleSwitch()
    elseif id == "tapdown" then moveTap(-1)
    elseif id == "tapup" then moveTap(1)
    elseif id == "tolevers" then S.tab = "levers"
    elseif id == "lever" then setLever(h.lever, h.step)
    elseif k then
        local g = guardOf(k)
        if id == "gheat" then g.heat = not g.heat
        elseif id == "gheatdown" then g.heatPct = math.max(50, g.heatPct - 5)
        elseif id == "gheatup" then g.heatPct = math.min(98, g.heatPct + 5)
        elseif id == "gfault" then g.fault = not g.fault
        elseif id == "grestart" then g.restart = not g.restart
        elseif id == "gcooldown" then g.coolPct = math.max(10, g.coolPct - 5)
        elseif id == "gcoolup" then g.coolPct = math.min(g.heatPct - 5, g.coolPct + 5) end
        saveSettings()
    end
end

local TAB_ORDER = { "kits", "rails", "levers", "guard", "log", "help" }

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
    if k == keys.up then S.sel = math.max(1, S.sel - 1)
    elseif k == keys.down then S.sel = math.min(math.max(1, #S.kits), S.sel + 1)
    elseif k == keys.space then toggleSwitch()
    elseif k == keys.left and S.tab == "kits" then moveTap(-1)
    elseif k == keys.right and S.tab == "kits" then moveTap(1) end
end

local function onChar(c)
    if S.ctrl then return end
    local n = tonumber(c)
    if n and TAB_ORDER[n] then S.tab = TAB_ORDER[n]; return end
    if c:lower() == "r" then act({ id = "refresh" }) end
end

---------------------------------------------------------------- coroutines

-- Reads every kit once a second (getStatus: one server-thread call each),
-- beside the UI so it never eats the UI's events.
local function poller()
    findSpeakers()
    local lastDiscover = -math.huge
    while true do
        if S.rescan or os.clock() - lastDiscover >= 5 then
            local manual = S.rescan
            S.rescan = false
            discoverKits()
            if manual then findSpeakers() end
            lastDiscover = os.clock()
            if manual then setStatus(("Found %d Power Kit%s."):format(#S.kits, #S.kits == 1 and "" or "s")) end
        end
        S.refresh = false
        for _, k in ipairs(S.kits) do probeKit(k) end
        S.scanned = true
        os.queueEvent("kitcontrol_polled")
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
            os.queueEvent("kitcontrol_redraw")
        else
            os.pullEvent("kitcontrol_job")
        end
    end
end

local function ui()
    splash({
        { 0.00, "Charging the capacitors..." },
        { 0.30, "", function()
            if not S.scanned then return "Looking for Power Kits..." end
            local n = #S.kits
            return n == 0 and "No Power Kit cabled yet" or ("Found %d Power Kit%s"):format(n, n == 1 and "" or "s")
        end },
        { 0.65, "Reading the meters..." },
        { 1.00, "All systems live!" },
    })
    setStatus(#S.kits == 0 and "No Power Kit found - cable a kit's signal nub to a signal pin." or "Ready.")
    local blink = os.startTimer(0.5)
    while not S.quit do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "timer" and a == S.flashTimer then
            S.flash = nil
        elseif e == "timer" and a == blink then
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
            else S.sel = math.max(1, math.min(#S.kits, S.sel + a)) end
        elseif e == "key" then onKey(a)
        elseif e == "char" then onChar(a)
        end
    end
end

local function main()
    if not fs.exists("kitcontrol") then fs.makeDir("kitcontrol") end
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
if not ok and err ~= "Terminated" then printError("KitControl crashed: " .. tostring(err)) end
