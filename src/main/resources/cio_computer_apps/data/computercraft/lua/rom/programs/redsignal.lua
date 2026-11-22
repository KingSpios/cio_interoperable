-- Redsignal: program this computer's six redstone faces from an unwrapped cube.
-- Every face runs one behaviour:
--   Idle         drives nothing, shows its input live
--   Always       emits a fixed signal (strength 1-15, or bundled colours)
--   Timer        emits it on a clock: every P seconds, for D seconds
--   Conditional  IF this face reads something THEN another face emits, emits
--                colours, or relays this face's input minus an amount
-- Faces a Conditional drives merge like redstone does: strongest level wins,
-- colours are OR-ed. Works on CC:Tweaked computers and the C:EE Electric
-- Computer (the same redstone API on the block's six faces).
--
-- Face programs and settings live in /redsignal/config.lua.

local VERSION = "1.0"
local CONFIG = "redsignal/config.lua"
local STARTUP = "startup/redsignal.lua"
local TICK = 0.1

---------------------------------------------------------------- faces

local SIDES = { "top", "right", "front", "left", "back", "bottom" }
local NAME = { top = "TOP", bottom = "BOTTOM", left = "LEFT", right = "RIGHT", front = "FRONT", back = "BACK" }
-- CC's left/right are the computer's own (DirectionUtil.toLocal), so facing the
-- screen its "right" face is on your left. The net is drawn as you see it.
local NET = { top = { 1, 0 }, right = { 0, 1 }, front = { 1, 1 }, left = { 2, 1 }, back = { 3, 1 }, bottom = { 1, 2 } }
local MOVE = {
    top = { down = "front", left = "right", right = "left" },
    bottom = { up = "front", left = "right", right = "left" },
    right = { up = "top", down = "bottom", left = "back", right = "front" },
    front = { up = "top", down = "bottom", left = "right", right = "left" },
    left = { up = "top", down = "bottom", left = "front", right = "back" },
    back = { up = "top", down = "bottom", left = "left", right = "right" },
}
local HINT = {
    top = "the face on top", bottom = "the face underneath", front = "the screen face",
    back = "the face behind the screen", left = "the computer's own left (your right)",
    right = "the computer's own right (your left)",
}

---------------------------------------------------------------- theme

-- Red / white / black. Only red, black, grey, lightGrey and white are retuned, and
-- only slightly, so the 16 bundled-colour swatches still look like their dyes.
local C = {
    bg = colours.black, ink = colours.white, red = colours.red,
    panel = colours.grey, muted = colours.lightGrey,
}
local PALETTE = {
    [colours.red] = 0xD62839, [colours.black] = 0x0E0E0E, [colours.white] = 0xF6F6F6,
    [colours.grey] = 0x363636, [colours.lightGrey] = 0x9C9C9C,
}

local DYES = {
    { "white", colours.white, true }, { "orange", colours.orange, true }, { "magenta", colours.magenta, true },
    { "light blue", colours.lightBlue, true }, { "yellow", colours.yellow, true }, { "lime", colours.lime, true },
    { "pink", colours.pink, true }, { "grey", colours.grey }, { "light grey", colours.lightGrey, true },
    { "cyan", colours.cyan }, { "purple", colours.purple }, { "blue", colours.blue },
    { "brown", colours.brown }, { "green", colours.green }, { "red", colours.red }, { "black", colours.black },
}

local band, bor, bnot = bit32.band, bit32.bor, bit32.bnot

---------------------------------------------------------------- options

local SECS = { 0.1, 0.2, 0.3, 0.4, 0.5, 0.75, 1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10, 15, 20, 30, 45, 60, 90, 120, 180, 300, 600 }

local function secs(s)
    if s >= 60 and s % 60 == 0 then return (s / 60) .. "m" end
    if s == math.floor(s) then return ("%ds"):format(s) end
    return (tostring(s):gsub("^0", "")) .. "s"
end

local function numOpts(a, b)
    local t = {}
    for i = a, b do t[#t + 1] = { i, tostring(i) } end
    return t
end

local SEC_OPTS = {}
for _, s in ipairs(SECS) do SEC_OPTS[#SEC_OPTS + 1] = { s, secs(s) } end

local MODES = { { "idle", "Idle" }, { "always", "Always" }, { "timer", "Timer" }, { "cond", "Conditional" } }
local OUTS = { { "signal", "Emit Signal" }, { "colour", "Emit Colored Signal" } }
local READS = { { "signal", "Read Signal" }, { "colour", "Read Colored Signal" } }
local TESTS = { { "on", "is on (1+)" }, { ">=", "at least N" }, { "<=", "at most N" }, { "=", "exactly N" }, { "off", "is off (0)" } }
local RTESTS = { { "any", "any of" }, { "all", "all of" }, { "none", "none of" } }
local ACTIONS = { { "emit", "Emit Signal" }, { "emitc", "Emit Colored Signal" }, { "relay", "Subtract and Relay" } }
local TRIGGERS = { { "while", "while true" }, { "pulse", "pulse on rise" }, { "toggle", "toggle on rise" } }
local INVERT = { { false, "no" }, { true, "yes (NOT)" } }

local function optValid(opts, v)
    for _, o in ipairs(opts) do if o[1] == v then return true end end
    return false
end

local function newRule()
    return {
        mode = "idle", out = "signal", level = 15, mask = colours.red,
        period = 1, on = 0.5,
        read = "signal", test = "on", thr = 8, rtest = "any", rmask = colours.white, invert = false,
        target = nil, action = "emit", sub = 1, smask = 0, trigger = "while", pulse = 1,
    }
end

local function copyRule(r)
    local t = {}
    for k, v in pairs(r) do t[k] = v end
    return t
end

---------------------------------------------------------------- state

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local rules = {}
local settings = { sound = true, running = true }
local S = { sel = "front", status = "", statusKind = "info", quit = false, navHits = {}, ctrl = false }

-- Engine: IN/OUT are the live readings, last what was really written, st the
-- per-face edge/pulse/toggle memory of Conditionals.
local E = { t0 = 0, st = {}, last = {}, IN = {}, OUT = {}, timer = nil }

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

---------------------------------------------------------------- config

local function sanitize(saved)
    local r = newRule()
    if type(saved) ~= "table" then return r end
    for k, def in pairs(r) do
        if saved[k] ~= nil and type(saved[k]) == type(def) then r[k] = saved[k] end
    end
    if type(saved.target) == "string" and NAME[saved.target] then r.target = saved.target end
    local enums = { mode = MODES, out = OUTS, read = READS, test = TESTS, rtest = RTESTS, action = ACTIONS, trigger = TRIGGERS }
    local def = newRule()
    for k, opts in pairs(enums) do if not optValid(opts, r[k]) then r[k] = def[k] end end
    r.level = math.max(1, math.min(15, math.floor(r.level)))
    r.thr = math.max(0, math.min(15, math.floor(r.thr)))
    r.sub = math.max(0, math.min(15, math.floor(r.sub)))
    for _, k in ipairs({ "mask", "rmask", "smask" }) do r[k] = band(math.floor(r[k]), 0xFFFF) end
    for _, k in ipairs({ "period", "on", "pulse" }) do r[k] = math.max(0.05, math.min(3600, r[k])) end
    return r
end

local function loadConfig()
    local data
    if fs.exists(CONFIG) then
        local f = fs.open(CONFIG, "r")
        if f then data = textutils.unserialize(f.readAll() or ""); f.close() end
    end
    if type(data) ~= "table" then data = {} end
    local sides = type(data.sides) == "table" and data.sides or {}
    for _, s in ipairs(SIDES) do rules[s] = sanitize(sides[s]) end
    for _, s in ipairs(SIDES) do
        local r = rules[s]
        if r.target == s or (r.target and rules[r.target].mode == "cond") then r.target = nil end
    end
    if type(data.sound) == "boolean" then settings.sound = data.sound end
    if type(data.running) == "boolean" then settings.running = data.running end
end

local function saveConfig()
    local ok, err = pcall(function()
        local f = assert(fs.open(CONFIG, "w"))
        f.write(textutils.serialize({ sides = rules, sound = settings.sound, running = settings.running }))
        f.close()
    end)
    if not ok then setStatus("Could not save: " .. tostring(err), "error") end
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
    if peripheral and peripheral.find then
        for _, sp in ipairs({ peripheral.find("speaker") }) do list[#list + 1] = sp end
    end
    SPK.list, SPK.ceeSounds = list, type(cee) == "table"
    return #list
end

local SOUNDS = {
    select = { notes = { { "hat", 12 } }, volume = 0.5 },
    save = { cee = "computercraft_cee_addon:relay", notes = { { "pling", 18 } } },
    run = { cee = "computercraft_cee_addon:relay", notes = { { "bit", 18 } } },
    pause = { notes = { { "bit", 6 } } },
    lamp = { cee = "computercraft_cee_addon:relay", notes = { { "pling", 24 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
}

local function playNotes(notes, volume)
    for _, sp in ipairs(SPK.list or {}) do
        for _, n in ipairs(notes) do pcall(sp.playNote, n[1], volume or 1, n[2]) end
    end
end

local function sound(name)
    if not settings.sound then return end
    if not SPK.list then findSpeakers() end
    local s = SOUNDS[name]
    if SPK.ceeSounds and s.cee then
        for _, sp in ipairs(SPK.list) do pcall(sp.playSound, s.cee, s.volume or 1, 1) end
    else
        playNotes(s.notes, s.volume)
    end
end

---------------------------------------------------------------- engine

local getA = redstone.getAnalogInput or redstone.getAnalogueInput
local setA = redstone.setAnalogOutput or redstone.setAnalogueOutput

local function readInputs()
    for _, s in ipairs(SIDES) do
        local okA, a = pcall(getA, s)
        local okB, b = pcall(redstone.getBundledInput, s)
        E.IN[s] = { a = okA and tonumber(a) or 0, b = okB and tonumber(b) or 0 }
    end
end

local function condTrue(s, r)
    local i, t = E.IN[s], false
    if r.read == "signal" then
        local a = i.a
        if r.test == "on" then t = a > 0
        elseif r.test == "off" then t = a == 0
        elseif r.test == ">=" then t = a >= r.thr
        elseif r.test == "<=" then t = a <= r.thr
        else t = a == r.thr end
    else
        local hit = band(i.b, r.rmask)
        if r.rtest == "any" then t = hit ~= 0
        elseif r.rtest == "all" then t = r.rmask ~= 0 and hit == r.rmask
        else t = hit == 0 end
    end
    if r.invert then t = not t end
    return t
end

local function evaluate(now)
    local d = {}
    for _, s in ipairs(SIDES) do d[s] = { a = 0, b = 0 } end
    if not settings.running then return d end
    local function emit(t, a, b)
        d[t].a = math.max(d[t].a, a)
        d[t].b = bor(d[t].b, b)
    end
    local function emitOwn(s, r)
        if r.out == "signal" then emit(s, r.level, 0) else emit(s, 0, r.mask) end
    end
    for _, s in ipairs(SIDES) do
        local r = rules[s]
        if r.mode == "always" then
            emitOwn(s, r)
        elseif r.mode == "timer" then
            if (now - E.t0) % math.max(r.period, 0.05) < r.on then emitOwn(s, r) end
        elseif r.mode == "cond" then
            local st = E.st[s] or { prev = false, untilT = 0, latch = false }
            E.st[s] = st
            local t = condTrue(s, r)
            local rise = t and not st.prev
            st.prev = t
            local active
            if r.trigger == "while" then
                active = t
            elseif r.trigger == "pulse" then
                if rise then st.untilT = now + r.pulse end
                active = now < st.untilT
            else
                if rise then st.latch = not st.latch end
                active = st.latch
            end
            st.active = active
            local tg = r.target
            if active and tg and rules[tg].mode ~= "cond" then
                if r.action == "emit" then emit(tg, r.level, 0)
                elseif r.action == "emitc" then emit(tg, 0, r.mask)
                elseif r.read == "signal" then emit(tg, math.max(0, E.IN[s].a - r.sub), 0)
                else emit(tg, 0, band(E.IN[s].b, band(bnot(r.smask), 0xFFFF))) end
            end
        end
    end
    return d
end

local function apply(d)
    for _, s in ipairs(SIDES) do
        local last = E.last[s] or { a = -1, b = -1 }
        if last.a ~= d[s].a then pcall(setA, s, d[s].a) end
        if last.b ~= d[s].b then pcall(redstone.setBundledOutput, s, d[s].b) end
        E.last[s] = { a = d[s].a, b = d[s].b }
    end
    E.OUT = d
end

local function engineTick()
    readInputs()
    apply(evaluate(os.clock()))
end

local function allOff()
    for _, s in ipairs(SIDES) do
        pcall(setA, s, 0)
        pcall(redstone.setBundledOutput, s, 0)
    end
end

---------------------------------------------------------------- text + drawing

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

local function fill(x, y, w, h, bg)
    if w <= 0 then return end
    buf.setBackgroundColour(bg)
    for r = y, y + h - 1 do
        buf.setCursorPos(x, r)
        buf.write((" "):rep(w))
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

---------------------------------------------------------------- describing rules

local function colourList(mask)
    local names = {}
    for _, d in ipairs(DYES) do if band(mask, d[2]) ~= 0 then names[#names + 1] = d[1] end end
    if #names == 0 then return "no colours" end
    if #names > 3 then return #names .. " colours" end
    return table.concat(names, ", ")
end

local function bitCount(m)
    local n = 0
    while m > 0 do n = n + m % 2; m = math.floor(m / 2) end
    return n
end

local function ownWhat(r)
    if r.out == "signal" then return "strength " .. r.level end
    return colourList(r.mask)
end

local function describe(s, r)
    if r.mode == "idle" then return "Idle: drives nothing; its input is shown live." end
    if r.mode == "always" then return "Always emits " .. ownWhat(r) .. "." end
    if r.mode == "timer" then
        local t = ("Every %s, emits %s for %s."):format(secs(r.period), ownWhat(r), secs(r.on))
        if r.on >= r.period then t = t .. " (on-time >= period: never off)" end
        return t
    end
    local cond
    if r.read == "signal" then
        local tests = { on = "has a signal", off = "has no signal", [">="] = "is at least " .. r.thr,
            ["<="] = "is at most " .. r.thr, ["="] = "is exactly " .. r.thr }
        cond = NAME[s] .. " " .. tests[r.test]
    else
        cond = NAME[s] .. " has " .. r.rtest .. " of " .. colourList(r.rmask)
    end
    if r.invert then cond = "NOT (" .. cond .. ")" end
    local tg = r.target and NAME[r.target] or "(no face)"
    local act
    if r.action == "emit" then act = tg .. " emits " .. r.level
    elseif r.action == "emitc" then act = tg .. " emits " .. colourList(r.mask)
    elseif r.read == "signal" then act = tg .. " relays it minus " .. r.sub
    else act = tg .. " relays it minus " .. colourList(r.smask) end
    local when = ({ ["while"] = "", pulse = ", pulsing " .. secs(r.pulse) .. " on each rise",
        toggle = ", toggling on each rise" })[r.trigger]
    return "If " .. cond .. " then " .. act .. when .. "."
end

-- Sides whose Conditional drives face s.
local function driversOf(s)
    local list = {}
    for _, o in ipairs(SIDES) do
        local r = rules[o]
        if o ~= s and r.mode == "cond" and r.target == s then list[#list + 1] = o end
    end
    return list
end

---------------------------------------------------------------- main screen

local TW, TH = 8, 4

local function netOrigin()
    return math.floor((W - (TW * 4 + 3)) / 2) + 1, 3
end

local function tilePos(s)
    local x0, y0 = netOrigin()
    return x0 + NET[s][1] * (TW + 1), y0 + NET[s][2] * (TH + 1)
end

local function tileTag(s)
    local r = rules[s]
    if r.mode == "always" then return "ALWAYS"
    elseif r.mode == "timer" then return "TIMER"
    elseif r.mode == "cond" then
        return r.target and ("IF>" .. NAME[r.target]:sub(1, 5)) or "IF>?"
    end
    local d = driversOf(s)
    if #d == 1 then return "<" .. NAME[d[1]]:sub(1, 6) end
    if #d > 1 then return "<" .. #d .. " IFS" end
    return "idle"
end

local function level(v, bundled)
    local t = ("%02d"):format(v)
    local n = bitCount(bundled)
    if n > 0 then t = t .. "+" .. (n > 9 and "*" or n) end
    return t
end

local function drawTile(s)
    local x, y = tilePos(s)
    local sel = S.sel == s
    local r = rules[s]
    local i, o = E.IN[s] or { a = 0, b = 0 }, E.OUT[s] or { a = 0, b = 0 }
    local inOn, outOn = i.a > 0 or i.b > 0, o.a > 0 or o.b > 0
    local drivers = #driversOf(s) > 0
    put(x, y, centreIn(NAME[s], TW), sel and C.ink or C.bg, sel and C.red or C.muted)
    local busy = r.mode ~= "idle" or drivers
    put(x, y + 1, centreIn(tileTag(s), TW), busy and C.ink or C.muted, C.panel)
    put(x, y + 2, fit(" in " .. level(i.a, i.b), TW), inOn and C.ink or C.muted, C.panel)
    put(x, y + 3, fit("out " .. level(o.a, o.b), TW), outOn and C.ink or C.muted, outOn and C.red or C.panel)
    if r.mode == "cond" and E.st[s] and E.st[s].active and settings.running then
        put(x + TW - 1, y + 1, "\7", C.red, C.panel)
    end
end

local NAV = {
    { "File", "file" }, { "Face", "face" }, { "Engine", "engine" }, { "Help", "help" },
}

local function drawNav()
    fill(1, 1, W, 1, C.red)
    put(1, 1, " \4 REDSIGNAL ", C.ink, C.bg)
    local x = 14
    S.navHits = {}
    for _, n in ipairs(NAV) do
        local label = " " .. n[1] .. " "
        put(x, 1, label, C.ink, C.red)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, id = n[2] }
        x = x + #label
    end
    local chip = settings.running and " \16 LIVE " or " || PAUSED "
    local cx = W - #chip + 1
    put(cx, 1, chip, settings.running and C.red or C.ink, settings.running and C.ink or C.panel)
    S.navHits[#S.navHits + 1] = { x1 = cx, x2 = W, id = "run" }
end

local function drawPanels()
    local x0, y0 = netOrigin()
    local rx = x0 + 2 * (TW + 1)
    local rw = W - rx
    local lw = x0 - 2
    local by = y0 + 2 * (TH + 1)
    local s, r = S.sel, rules[S.sel]
    -- Top right: the selected face in words.
    put(rx, y0, fit(NAME[s] .. " - " .. ({ idle = "Idle", always = "Always", timer = "Timer", cond = "Conditional" })[r.mode], rw), C.red, C.bg)
    local text = describe(s, r)
    local d = driversOf(s)
    if #d > 0 then
        local names = {}
        for _, o in ipairs(d) do names[#names + 1] = NAME[o] end
        text = text .. " Driven by " .. table.concat(names, ", ") .. "."
    end
    local lines = wrap(text, rw)
    if #lines > 3 then lines[3] = lines[3]:sub(1, rw - 3) .. "..." end
    for k = 1, 3 do put(rx, y0 + k, fit(lines[k] or "", rw), C.ink, C.bg) end
    -- Bottom right: where this face is on the real block.
    put(rx, by, fit("Seen facing the screen;", rw), C.muted, C.bg)
    local where = wrap(NAME[s] .. " is " .. HINT[s] .. ".", rw)
    for k = 1, 3 do put(rx, by + k, fit(where[k] or "", rw), C.muted, C.bg) end
    -- Left corners: motto and engine.
    if lw >= 6 then
        put(1, y0, fit(" Good", lw), C.red, C.bg)
        put(1, y0 + 1, fit(" Signs!", lw), C.red, C.bg)
        local live, lit = 0, 0
        for _, sd in ipairs(SIDES) do
            if rules[sd].mode ~= "idle" then live = live + 1 end
            local o = E.OUT[sd]
            if o and (o.a > 0 or o.b > 0) then lit = lit + 1 end
        end
        put(1, by, fit(settings.running and " \16 LIVE" or " PAUSED", lw), settings.running and C.red or C.muted, C.bg)
        put(1, by + 1, fit(" " .. live .. " prog", lw), C.ink, C.bg)
        put(1, by + 2, fit(" " .. lit .. " emit", lw), C.ink, C.bg)
    end
    if H >= by + 5 then
        centre(by + 5, "Arrows move  Enter edit  Space run/pause  Q quit", C.muted, C.bg)
    end
end

local function drawStatus()
    local fg = S.statusKind == "error" and C.red or C.ink
    fill(1, H, W, 1, C.panel)
    put(2, H, fit(S.status, W - 2), fg, C.panel)
end

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.bg)
    if W < 45 or H < 18 then
        local l = wrap(("Redsignal needs a 51x19 screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
        for k, s in ipairs(l) do put(2, 1 + k, s, C.ink, C.bg) end
        return
    end
    drawNav()
    for _, s in ipairs(SIDES) do drawTile(s) end
    drawPanels()
    drawStatus()
end

local function present() buf.setVisible(true) end

local function render() drawAll(); present() end

-- The one event pump: keeps the engine ticking while any dialog is open.
local function nextEvent()
    local ev = { os.pullEvent() }
    if ev[1] == "timer" and ev[2] == E.timer then
        engineTick()
        E.timer = os.startTimer(TICK)
    elseif ev[1] == "redstone" then
        engineTick()
    elseif ev[1] == "term_resize" then
        W, H = native.getSize()
        buf.reposition(1, 1, W, H)
    end
    return ev
end

---------------------------------------------------------------- splash

-- 4x5 block letters, one cell per pixel.
local BIG = {
    R = { "1110", "1001", "1110", "1010", "1001" },
    E = { "1111", "1000", "1110", "1000", "1111" },
    D = { "1110", "1001", "1001", "1001", "1110" },
    S = { "0111", "1000", "0110", "0001", "1110" },
    I = { "111", "010", "010", "010", "111" },
    G = { "0111", "1000", "1011", "1001", "0111" },
    N = { "1001", "1101", "1011", "1001", "1001" },
    A = { "0110", "1001", "1111", "1001", "1001" },
    L = { "1000", "1000", "1000", "1000", "1111" },
}
local LOGO = "REDSIGNAL"
local SCALE = { 6, 8, 10, 11, 13, 15, 17, 18, 20 }   -- a note per letter as the signal reaches it

local function logoLayout(x)
    local spans = {}
    for i = 1, #LOGO do
        local w = #BIG[LOGO:sub(i, i)][1]
        spans[i] = { x, x + w - 1 }
        x = x + w + 1
    end
    return spans, x - 2
end

local function splash(steps)
    local total = 0
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    total = total - 1
    local lx = math.floor((W - total) / 2) + 1
    local spans, rx = logoLayout(lx)
    local top = math.max(1, math.floor((H - 15) / 2) + 1)
    local wireL, wireR = lx - 2, rx + 2
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1
    local TAG = "Good Signs!"

    local head, lit, flash, typed, lamp = wireL - 1, 0, 0, 0, false
    local p, step, label = 0, 1, steps[1][2]
    local timer = os.startTimer(0.05)
    while true do
        buf.setVisible(false)
        buf.setCursorBlink(false)
        fill(1, 1, W, H, C.bg)
        -- Logo: letters light up as the signal passes under them; hot letter is white.
        for i = 1, #LOGO do
            local g = BIG[LOGO:sub(i, i)]
            local col = C.panel
            if flash > 0 then col = C.ink
            elseif i <= lit then col = C.red end
            if i == lit and head <= spans[i][2] + 2 and flash == 0 and head < wireR then col = C.ink end
            for r, bits in ipairs(g) do
                for c = 1, #bits do
                    if bits:sub(c, c) == "1" then fill(spans[i][1] + c - 1, top + r - 1, 1, 1, col) end
                end
            end
        end
        -- Wire: a travelling pulse, strength fading behind it like dust.
        local wy = top + 6
        put(wireL - 1, wy, "\7", C.red, C.bg)                       -- the torch
        for x = wireL, wireR do
            local dist = head - x
            local fg = C.panel
            if dist == 0 then fg = C.ink elseif dist > 0 and dist < 15 then fg = C.red end
            if head >= wireR then fg = C.red end
            put(x, wy, "\140", fg, C.bg)
        end
        put(wireR + 1, wy, lamp and "\4" or "o", lamp and C.ink or C.muted, lamp and C.red or C.bg)   -- the lamp
        -- Tagline types in once the lamp is lit.
        if typed > 0 then centre(top + 8, fit(TAG:sub(1, typed), #TAG), C.ink, C.bg) end
        fill(barX, top + 10, barW, 1, C.panel)
        fill(barX, top + 10, math.floor(barW * p + 0.5), 1, C.red)
        centre(top + 11, label, C.muted, C.bg)
        centre(top + 13, "v" .. VERSION .. " - programmable redstone for CC & C:EE", C.muted, C.bg)
        centre(top + 14, "Built with Claude Code", C.panel, C.bg)
        buf.setVisible(true)
        if p >= 1 and typed >= #TAG then break end

        local ev = nextEvent()
        if ev[1] == "timer" and ev[2] == timer then
            if head < wireR then
                head = head + 1
                for i = lit + 1, #LOGO do
                    if head >= spans[i][1] then
                        lit = i
                        if settings.sound then playNotes({ { "bit", SCALE[i] } }, 0.8) end
                    end
                end
                if head >= wireR then lamp, flash = true, 3; sound("lamp") end
            elseif flash > 0 then
                flash = flash - 1
            elseif typed < #TAG then
                typed = typed + 1
            end
            p = math.min(1, p + ((p > 0.55 and p < 0.68) and 0.006 or 0.022))
            while steps[step + 1] and p >= steps[step + 1][1] do
                step = step + 1
                label = steps[step][3] and steps[step][3]() or steps[step][2]
            end
            timer = os.startTimer(0.05)
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            p, label, head, lit, lamp, flash, typed = 1, "Ready!", wireR, #LOGO, true, 0, #TAG
        end
    end
    local hold = os.startTimer(0.5)
    repeat local ev = nextEvent() until ev[1] == "timer" and ev[2] == hold
end

---------------------------------------------------------------- dialogs

local function box(w, h, title)
    w, h = math.min(w, W - 2), math.min(h, H - 2)
    local x = math.floor((W - w) / 2) + 1
    local y = math.floor((H - h) / 2) + 1
    fill(x + 1, y + 1, w, h, C.panel)
    fill(x, y, w, h, C.ink)
    put(x, y, fit(" " .. title, w), C.ink, C.red)
    return x, y, w, h
end

-- buttons: { label, primary? }. Returns hit boxes.
local function drawButtons(buttons, xRight, y, focused)
    local total = 0
    local labels = {}
    for i, b in ipairs(buttons) do
        labels[i] = (i == focused) and ("[" .. b[1] .. "]") or (" " .. b[1] .. " ")
        total = total + #labels[i] + (i > 1 and 1 or 0)
    end
    local x, hits = xRight - total + 1, {}
    for i, b in ipairs(buttons) do
        put(x, y, labels[i], C.ink, b[2] and C.red or C.bg)
        hits[#hits + 1] = { x1 = x, x2 = x + #labels[i] - 1, y = y, id = i }
        x = x + #labels[i] + 1
    end
    return hits
end

local function hitTest(hits, x, y)
    for _, h in ipairs(hits) do
        if (h.y == nil or h.y == y) and x >= h.x1 and x <= h.x2 then return h.id end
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
        for i, l in ipairs(lines) do put(x + 2, y + 1 + i, l, C.bg, C.ink) end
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

-- Scrollable text page.
local function page(title, text)
    local w = math.min(W - 2, 47)
    local h = H - 2
    local lines = wrap(text, w - 4)
    local view = h - 4
    local scroll = 0
    local maxScroll = math.max(0, #lines - view)
    while true do
        drawAll()
        local x, y, bw, bh = box(w, h, title)
        for i = 1, view do
            local l = lines[scroll + i]
            if l then
                local head = l:match("^== (.*)")
                if head then put(x + 2, y + i, head, C.red, C.ink) else put(x + 2, y + i, l, C.bg, C.ink) end
            end
        end
        if maxScroll > 0 then
            put(x + 2, y + bh - 2, ("\30\31 scroll  %d/%d"):format(scroll + 1, maxScroll + 1), C.muted, C.ink)
        end
        local hits = drawButtons({ { "Close", true } }, x + bw - 3, y + bh - 2, 1)
        present()
        local ev = nextEvent()
        if ev[1] == "mouse_click" then
            if hitTest(hits, ev[3], ev[4]) then return end
        elseif ev[1] == "mouse_scroll" then
            scroll = math.max(0, math.min(maxScroll, scroll + ev[2] * 2))
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.up then scroll = math.max(0, scroll - 1)
            elseif k == keys.down then scroll = math.min(maxScroll, scroll + 1)
            elseif k == keys.pageUp then scroll = math.max(0, scroll - view)
            elseif k == keys.pageDown then scroll = math.min(maxScroll, scroll + view)
            elseif k == keys.enter or k == keys.numPadEnter or k == keys.backspace or k == keys.space then return end
        end
    end
end

-- Menu at (x, y). items: { label, hint, current? }. Returns index or nil.
local function dropdown(x, y, items)
    local w = 0
    for _, it in ipairs(items) do w = math.max(w, #it[1] + (it[2] and #it[2] + 3 or 0)) end
    w = w + 3
    x = math.max(1, math.min(x, W - w))
    y = math.max(2, math.min(y, H - #items - 1))
    local cur = 1
    for i, it in ipairs(items) do if it[3] then cur = i end end
    while true do
        drawAll()
        fill(x + 1, y + 1, w, #items, C.panel)
        for i, it in ipairs(items) do
            local sel = i == cur
            local hint = it[2] or ""
            local mark = it[3] and "\7" or " "
            put(x, y + i - 1, mark .. fit(" " .. it[1], w - #hint - 2) .. hint .. " ", sel and C.ink or C.bg, sel and C.red or C.ink)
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

---------------------------------------------------------------- the behaviour editor

local function targetOpts(side)
    local t = {}
    for _, s in ipairs(SIDES) do
        if s ~= side and rules[s].mode ~= "cond" then t[#t + 1] = { s, NAME[s] } end
    end
    if #t == 0 then t[1] = { nil, "(no free face)" } end
    return t
end

local function fieldsFor(side, r)
    local f = {}
    local function add(t) f[#f + 1] = t end
    local LV1, LV0 = numOpts(1, 15), numOpts(0, 15)
    if r.mode == "always" or r.mode == "timer" then
        add { key = "out", label = "Output", opts = OUTS }
        if r.out == "signal" then add { key = "level", label = "Strength", opts = LV1, num = true }
        else add { key = "mask", label = "Colours", mask = true } end
        if r.mode == "timer" then
            add { key = "period", label = "Every", opts = SEC_OPTS, num = true }
            add { key = "on", label = "On for", opts = SEC_OPTS, num = true }
        end
    elseif r.mode == "cond" then
        add { key = "read", label = "IF " .. NAME[side], opts = READS }
        if r.read == "signal" then
            add { key = "test", label = "  signal", opts = TESTS }
            if r.test ~= "on" and r.test ~= "off" then add { key = "thr", label = "  N", opts = LV0, num = true } end
        else
            add { key = "rtest", label = "  has", opts = RTESTS }
            add { key = "rmask", label = "  colours", mask = true }
        end
        add { key = "invert", label = "  invert", opts = INVERT }
        local tOpts = targetOpts(side)
        if not optValid(tOpts, r.target) then r.target = tOpts[1][1] end
        add { key = "target", label = "THEN face", opts = tOpts }
        add { key = "action", label = "  does", opts = ACTIONS }
        if r.action == "emit" then add { key = "level", label = "  strength", opts = LV1, num = true }
        elseif r.action == "emitc" then add { key = "mask", label = "  colours", mask = true }
        elseif r.read == "signal" then add { key = "sub", label = "  subtract", opts = LV0, num = true }
        else add { key = "smask", label = "  remove", mask = true } end
        add { key = "trigger", label = "  when", opts = TRIGGERS }
        if r.trigger == "pulse" then add { key = "pulse", label = "  pulse for", opts = SEC_OPTS, num = true } end
    end
    return f
end

local function optIndex(f, v)
    local best, bestD = 1, math.huge
    for i, o in ipairs(f.opts) do
        if o[1] == v then return i end
        if f.num and type(v) == "number" then
            local d = math.abs(o[1] - v)
            if d < bestD then best, bestD = i, d end
        end
    end
    return best
end

local function stepField(r, f, dir)
    local i = optIndex(f, r[f.key])
    if f.num then i = math.max(1, math.min(#f.opts, i + dir))
    else i = (i - 1 + dir) % #f.opts + 1 end
    r[f.key] = f.opts[i][1]
end

-- Edit face `side` as `mode`. Returns the new rule, or nil if cancelled.
local function editRule(side, mode)
    local r = copyRule(rules[side])
    r.mode = mode
    local focus, cursor = 1, 0
    local w = math.min(W - 2, 47)
    while true do
        local fields = fieldsFor(side, r)
        focus = math.max(1, math.min(focus, #fields))
        local rows = 0
        for _, f in ipairs(fields) do rows = rows + (f.mask and 2 or 1) end
        drawAll()
        local title = NAME[side] .. " \26 " .. ({ always = "ALWAYS", timer = "TIMER", cond = "CONDITIONAL" })[mode]
        local x, y, bw, bh = box(w, rows + 6, title)
        local hits, cy = {}, y + 1
        local vx = x + 16
        for fi, f in ipairs(fields) do
            local focused = fi == focus
            put(x + 1, cy, fit(" " .. f.label, 14), focused and C.ink or C.bg, focused and C.red or C.ink)
            if f.mask then
                local v = r[f.key]
                fill(vx - 1, cy, 26, 2, C.bg)
                for i, d in ipairs(DYES) do
                    local sx, sy = vx + ((i - 1) % 8) * 3, cy + math.floor((i - 1) / 8)
                    local on = band(v, d[2]) ~= 0
                    local fg = d[3] and C.bg or C.ink
                    local mid = on and "\4" or " "
                    local cell = (focused and cursor == i - 1) and ("[" .. mid .. "]") or (" " .. mid .. " ")
                    -- The black swatch sits on the black strip: outline it in grey.
                    if d[2] == C.bg and cell:sub(1, 1) == " " then cell = "(" .. mid .. ")"; fg = C.muted end
                    put(sx, sy, cell, fg, d[2])
                    hits[#hits + 1] = { x1 = sx, x2 = sx + 2, y = sy, id = { fi, "dye", i - 1 } }
                end
                cy = cy + 2
            else
                local cur = f.opts[optIndex(f, r[f.key])][2]
                put(vx, cy, "\17", C.red, C.ink)
                put(vx + 1, cy, centreIn(cur, 22), focused and C.ink or C.bg, focused and C.bg or C.ink)
                put(vx + 23, cy, "\16", C.red, C.ink)
                hits[#hits + 1] = { x1 = vx, x2 = vx, y = cy, id = { fi, -1 } }
                hits[#hits + 1] = { x1 = vx + 1, x2 = vx + 22, y = cy, id = { fi, 1 } }
                hits[#hits + 1] = { x1 = vx + 23, x2 = vx + 23, y = cy, id = { fi, 1 } }
                hits[#hits + 1] = { x1 = x + 1, x2 = x + 14, y = cy, id = { fi, 0 } }
                cy = cy + 1
            end
        end
        local summary = wrap(describe(side, r), bw - 4)
        put(x + 2, y + rows + 2, summary[1] or "", C.red, C.ink)
        put(x + 2, y + rows + 3, summary[2] and (summary[3] and summary[2]:sub(1, bw - 7) .. "..." or summary[2]) or "", C.red, C.ink)
        local bhits = drawButtons({ { "Save", true }, { "Cancel" } }, x + bw - 2, y + bh - 1, nil)
        present()

        local ev = nextEvent()
        local f = fields[focus]
        if ev[1] == "mouse_click" then
            local b = hitTest(bhits, ev[3], ev[4])
            if b == 1 then return r elseif b == 2 then return nil end
            local id = hitTest(hits, ev[3], ev[4])
            if id then
                focus = id[1]
                local hf = fields[id[1]]
                if id[2] == "dye" then
                    cursor = id[3]
                    r[hf.key] = bit32.bxor(r[hf.key], DYES[id[3] + 1][2])
                elseif id[2] ~= 0 then
                    stepField(r, hf, id[2])
                end
            end
        elseif ev[1] == "mouse_scroll" then
            if f and not f.mask then stepField(r, f, -ev[2]) end
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter then return r
            elseif k == keys.backspace then return nil
            elseif k == keys.up then focus = (focus - 2) % #fields + 1; cursor = 0
            elseif k == keys.down or k == keys.tab then focus = focus % #fields + 1; cursor = 0
            elseif f and f.mask then
                if k == keys.left then cursor = (cursor - 1) % 16
                elseif k == keys.right then cursor = (cursor + 1) % 16
                elseif k == keys.space then r[f.key] = bit32.bxor(r[f.key], DYES[cursor + 1][2]) end
            elseif f then
                if k == keys.left then stepField(r, f, -1)
                elseif k == keys.right or k == keys.space then stepField(r, f, 1) end
            end
        end
    end
end

---------------------------------------------------------------- actions

local function setRule(side, r)
    -- A face that becomes an input can't be driven; unlink the Conditionals aiming at it.
    if r.mode == "cond" then
        local d = driversOf(side)
        if #d > 0 then
            local names = {}
            for _, o in ipairs(d) do names[#names + 1] = NAME[o] end
            local msg = table.concat(names, ", ") .. (#d == 1 and " drives " or " drive ") .. NAME[side] ..
                ". A Conditional face is an input, so " .. (#d == 1 and "that rule" or "those rules") ..
                " will lose " .. (#d == 1 and "its" or "their") .. " THEN face."
            if ask("Unlink?", msg, { { "Unlink", true }, { "Cancel" } }) ~= 1 then return false end
            for _, o in ipairs(d) do rules[o].target = nil end
        end
    end
    rules[side] = r
    E.st[side] = nil
    saveConfig()
    engineTick()
    return true
end

local function chooseMode(side, x, y)
    local cur = rules[side].mode
    local items = {}
    for _, m in ipairs(MODES) do items[#items + 1] = { m[2], nil, m[1] == cur } end
    local i = dropdown(x, y, items)
    if not i then return end
    local mode = MODES[i][1]
    if mode == "idle" then
        local r = copyRule(rules[side]); r.mode = "idle"
        setRule(side, r)
        setStatus(NAME[side] .. " is idle.")
        return
    end
    local r = editRule(side, mode)
    if r and setRule(side, r) then
        sound("save")
        setStatus(NAME[side] .. ": " .. describe(side, r))
    else
        setStatus("No changes to " .. NAME[side] .. ".")
    end
end

local function editSelected()
    local x, y = tilePos(S.sel)
    chooseMode(S.sel, x + TW + 1, y)
end

local function toggleRun()
    settings.running = not settings.running
    saveConfig()
    engineTick()
    sound(settings.running and "run" or "pause")
    setStatus(settings.running and "Running: faces follow their programs." or "Paused: every face is off.")
end

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then
        fs.delete(STARTUP)
        setStatus("Redsignal won't start on boot.")
        return
    end
    if fs.exists("startup") and not fs.isDir("startup") then
        ask("Start on boot", "This computer already has a startup file. Add shell.run(\"" ..
            shell.getRunningProgram() .. "\") to it yourself.")
        return
    end
    local ok = pcall(function()
        local f = assert(fs.open(STARTUP, "w"))
        f.write(("shell.run(%q)\n"):format("/" .. shell.getRunningProgram()))
        f.close()
    end)
    setStatus(ok and "Redsignal starts on boot, so your faces survive a reload." or "Could not write " .. STARTUP, ok and "info" or "error")
end

local function copyTo()
    local items, sides = {}, {}
    for _, s in ipairs(SIDES) do
        if s ~= S.sel then items[#items + 1] = { NAME[s] }; sides[#sides + 1] = s end
    end
    local x, y = tilePos(S.sel)
    local i = dropdown(x + TW + 1, y, items)
    if not i then return end
    local dst = sides[i]
    local r = copyRule(rules[S.sel])
    if r.mode == "cond" and r.target == dst then r.target = nil end
    if setRule(dst, r) then
        setStatus("Copied " .. NAME[S.sel] .. " to " .. NAME[dst] .. ".")
        S.sel = dst
    end
end

local HELP = [[
== The cube
Each square is one face of this computer, unfolded as you see it facing the screen. CC names faces from the computer's side, so its RIGHT face is on your left.
Each square shows the live input (in) and what Redsignal drives (out), 0-15. "+3" means three bundled colours are on.

== Behaviours
Idle - drives nothing. Use it to watch an input.
Always - emits a fixed strength or set of colours.
Timer - emits every P seconds, for D seconds.
Conditional - IF this face reads something, THEN another face acts.

== Conditional: the IF half
Read Signal - the face's strength: on, off, at least N, at most N, exactly N.
Read Colored Signal - bundled colours: any of, all of, none of a set.
Invert flips the answer (NOT).

== Conditional: the THEN half
Emit Signal - the other face emits a strength.
Emit Colored Signal - it emits a set of colours.
Subtract and Relay - it copies this face's input, minus N strength (or minus some colours). With 0 it is a plain relay.

== When
while true - acts as long as the IF holds.
pulse on rise - acts for a set time each time the IF becomes true.
toggle on rise - each new rise flips it on or off (a T flip-flop).

== Merging
A face can be driven by several Conditionals and its own Always or Timer at once. Like dust, the strongest level wins and colours add up. A face with a Conditional is an input, so nothing can drive it.

== Keeping it running
Logic only runs while Redsignal does. File > Start on boot makes it survive chunk reloads. Quitting turns every face off.
]]

local COLOURS_HELP = [[
Colored signals use bundled cables: 16 channels, one per dye, in one cable. Vanilla Minecraft has none, so you need a mod that adds bundled cables. Without one every colored read is 0 and colored output goes nowhere.

On a bundled face the plain strength still works as normal redstone.

In the colour picker click a swatch, or use the arrows and Space. A diamond marks a chosen colour.
]]

local function aboutText()
    local n = SPK.list and #SPK.list or 0
    return ("Redsignal %s\n\nProgrammable redstone for CC:Tweaked and C:EE computers.\n\nComputer #%d%s, %d speaker%s.\nFace programs: /%s\n\nGood Signs!\n\nBuilt with Claude Code."):format(
        VERSION, os.getComputerID(), os.getComputerLabel() and (" (" .. os.getComputerLabel() .. ")") or "",
        n, n == 1 and "" or "s", CONFIG)
end

local function resetAll()
    if ask("Reset all faces", "Set all six faces to Idle?", { { "Reset", true }, { "Cancel" } }, 2) ~= 1 then return end
    for _, s in ipairs(SIDES) do
        local r = copyRule(rules[s]); r.mode, r.target = "idle", nil
        rules[s] = r
    end
    E.st = {}
    saveConfig()
    engineTick()
    setStatus("All faces are idle.")
end

local function quit()
    if ask("Quit Redsignal", "Every face switches off, and no logic runs until you start Redsignal again.",
        { { "Quit", true }, { "Cancel" } }, 2) == 1 then
        S.quit = true
    end
end

local function menu(id, x)
    if id == "file" then
        local i = dropdown(x, 2, {
            { "Start on boot", autostartOn() and "on" or "off" },
            { "Sound", settings.sound and "on" or "off" },
            { "Reset all faces" },
            { "Quit", "Q" },
        })
        if i == 1 then toggleAutostart()
        elseif i == 2 then
            settings.sound = not settings.sound
            saveConfig()
            setStatus("Sound " .. (settings.sound and "on." or "off."))
        elseif i == 3 then resetAll()
        elseif i == 4 then quit() end
    elseif id == "face" then
        local i = dropdown(x, 2, { { "Edit " .. NAME[S.sel], "Enter" }, { "Set to Idle", "Del" }, { "Copy to..." } })
        if i == 1 then editSelected()
        elseif i == 2 then
            local r = copyRule(rules[S.sel]); r.mode = "idle"
            setRule(S.sel, r)
            setStatus(NAME[S.sel] .. " is idle.")
        elseif i == 3 then copyTo() end
    elseif id == "engine" then
        local i = dropdown(x, 2, { { settings.running and "Pause" or "Run", "Space" }, { "Sync timers" }, { "Find speakers" } })
        if i == 1 then toggleRun()
        elseif i == 2 then E.t0 = os.clock(); setStatus("Timers restarted together.")
        elseif i == 3 then
            local n = findSpeakers()
            setStatus(n == 0 and "No speaker found." or ("Found %d speaker%s."):format(n, n == 1 and "" or "s"))
        end
    elseif id == "help" then
        local i = dropdown(x, 2, { { "How it works", "H" }, { "Colored signals" }, { "About" } })
        if i == 1 then page("How it works", HELP)
        elseif i == 2 then page("Colored signals", COLOURS_HELP)
        elseif i == 3 then page("About", aboutText()) end
    end
end

local function tileAt(x, y)
    for _, s in ipairs(SIDES) do
        local tx, ty = tilePos(s)
        if x >= tx and x < tx + TW and y >= ty and y < ty + TH then return s end
    end
end

local function onClick(btn, x, y)
    if y == 1 then
        for _, h in ipairs(S.navHits) do
            if x >= h.x1 and x <= h.x2 then
                if h.id == "run" then toggleRun() else menu(h.id, h.x1) end
                return
            end
        end
        return
    end
    local s = tileAt(x, y)
    if s then
        S.sel = s
        sound("select")
        local tx, ty = tilePos(s)
        chooseMode(s, tx + TW + 1, ty)
    end
end

local function onKey(k)
    local dir = ({ [keys.up] = "up", [keys.down] = "down", [keys.left] = "left", [keys.right] = "right" })[k]
    if dir then
        local n = MOVE[S.sel][dir]
        if n then S.sel = n; sound("select") end
    elseif k == keys.enter or k == keys.numPadEnter then
        editSelected()
    elseif k == keys.space then
        toggleRun()
    elseif k == keys.delete or k == keys.backspace then
        if rules[S.sel].mode ~= "idle" then
            local r = copyRule(rules[S.sel]); r.mode = "idle"
            setRule(S.sel, r)
            setStatus(NAME[S.sel] .. " is idle.")
        end
    end
end

---------------------------------------------------------------- main

local function main()
    if not fs.exists("redsignal") then fs.makeDir("redsignal") end
    loadConfig()
    for c, rgb in pairs(PALETTE) do
        native.setPaletteColour(c, rgb)
        buf.setPaletteColour(c, rgb)
    end
    E.t0 = os.clock()
    engineTick()
    E.timer = os.startTimer(TICK)
    local speakers = findSpeakers()
    local programmed = 0
    for _, s in ipairs(SIDES) do if rules[s].mode ~= "idle" then programmed = programmed + 1 end end
    splash({
        { 0.00, "Probing six faces..." },
        { 0.18, "Tracing bundled cables..." },
        { 0.34, "", function()
            if speakers == 0 then return "No speaker found - staying quiet" end
            return ("Found %d speaker%s"):format(speakers, speakers == 1 and "" or "s")
        end },
        { 0.52, "Counting to fifteen..." },
        { 0.70, "", function()
            return programmed == 0 and "Fresh cube, nothing programmed yet"
                or ("Loaded %d programmed face%s"):format(programmed, programmed == 1 and "" or "s")
        end },
        { 0.88, "Charging repeaters..." },
        { 1.00, "Good Signs!" },
    })
    setStatus(settings.running and "Click a face to give it a behaviour." or "Paused - press Space to run.")
    while not S.quit do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "mouse_click" then
            onClick(a, b, c)
        elseif e == "key" then
            onKey(a)
        elseif e == "char" then
            local ch = a:lower()
            if ch == "q" then quit()
            elseif ch == "h" then page("How it works", HELP)
            elseif ch == "f" then menu("file", S.navHits[1].x1)
            elseif ch == "e" then menu("engine", S.navHits[3].x1) end
        end
    end
end

local ok, err = pcall(main)
allOff()
for c in pairs(PALETTE) do native.setPaletteColour(c, term.nativePaletteColour(c)) end
term.redirect(native)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
native.setCursorBlink(true)
if not ok and err ~= "Terminated" then printError("Redsignal crashed: " .. tostring(err)) end
