-- Publister: browse this computer's text files and print them on a CC:Tweaked printer.
-- Pages are 25x21 characters; each page uses one dye (the ink) and one paper.
-- Works on CC:Tweaked computers and the C:EE Electric Computer; the printer can be
-- on any side or on a wired modem network.
--
-- Settings live in /publister/settings.lua.

local VERSION = "1.0"
local SETTINGS_FILE = "publister/settings.lua"
local STARTUP = "startup/publister.lua"
local PAGE_W, PAGE_H = 25, 21
local MAX_BOUND = 16            -- Printed Pages / Printed Book hold up to 16 pages
local MAX_BYTES = 1024 * 1024

local DEFAULTS = { filter = "txt", wrap = "words", numbers = true, printer = "", sound = true, lastDir = "" }
local settings = {}

-- Theme: white paper, yellow and black. Paper white lives in the colours.lime slot so
-- the colours.white slot can be retuned to black: with CIO >= 0.1.96 the C:EE
-- Trackball Mouse pointer takes that colour, and a black pointer reads on paper.
local C = {
    paper = colours.lime, ink = colours.black, pointer = colours.white,
    yellow = colours.yellow, yellowDk = colours.orange, yellowLt = colours.magenta,
    muted = colours.grey, rule = colours.lightGrey, danger = colours.red, desk = colours.lightBlue,
}
local PALETTE = {
    [C.paper] = 0xFFFFFF, [C.ink] = 0x161616, [C.pointer] = 0x161616,
    [C.yellow] = 0xF7C928, [C.yellowDk] = 0xC99A06, [C.yellowLt] = 0xFFF3C4,
    [C.muted] = 0x6E6E6E, [C.rule] = 0xD2D2D2, [C.danger] = 0xC0392B, [C.desk] = 0xE9E6DC,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local S = {
    dir = "", entries = {}, sel = 1, scroll = 0, focus = "list",
    doc = nil, pages = nil, page = 1, pscroll = 0,
    status = "", statusKind = "info", quit = false, navHits = {}, hits = {},
    printers = {}, ink = nil, paper = nil, poll = nil,
}

local function setStatus(msg, kind) S.status, S.statusKind = msg, kind or "info" end

---------------------------------------------------------------- text

local function fit(s, w)
    s = tostring(s)
    if #s > w then return s:sub(1, w) end
    return s .. (" "):rep(w - #s)
end

local function trim(s, w)
    if #s <= w then return s end
    return s:sub(1, w - 2) .. ".."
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

local function formatSize(n)
    if n < 1000 then return n .. "b" end
    if n < 1000000 then return ("%.1fk"):format(n / 1024):gsub("%.0k", "k") end
    return ("%.1fM"):format(n / 1048576)
end

-- Unicode characters the CC font lacks, mapped to something readable (from Folio).
local FOLD = {
    [0x2018] = "'", [0x2019] = "'", [0x201A] = "'", [0x201B] = "'", [0x2032] = "'",
    [0x201C] = '"', [0x201D] = '"', [0x201E] = '"', [0x2033] = '"',
    [0x2010] = "-", [0x2011] = "-", [0x2012] = "-", [0x2013] = "-", [0x2014] = "-",
    [0x2015] = "-", [0x2212] = "-", [0x2026] = "...",
    [0x2022] = "\7", [0x25BA] = "\16", [0x25C4] = "\17", [0x25B2] = "\30", [0x25BC] = "\31",
    [0x2190] = "\27", [0x2191] = "\24", [0x2192] = "\26", [0x2193] = "\25", [0x2194] = "\29",
    [0x2195] = "\18", [0x2002] = " ", [0x2003] = " ", [0x2009] = " ", [0x200A] = " ",
    [0x202F] = " ", [0x200B] = "", [0xFEFF] = "", [0x20AC] = "EUR", [0x2122] = "TM",
    [0x2264] = "<=", [0x2265] = ">=", [0x2260] = "!=", [0x2248] = "~", [0x2713] = "v",
    [0x2714] = "v", [0x2717] = "x", [0x2718] = "x",
}
local CP1252 = {
    [0x80] = "EUR", [0x82] = "'", [0x84] = '"', [0x85] = "...", [0x8B] = "<", [0x91] = "'",
    [0x92] = "'", [0x93] = '"', [0x94] = '"', [0x95] = "\7", [0x96] = "-", [0x97] = "-",
    [0x99] = "TM", [0x9B] = ">",
}

-- Files copied from a PC are usually UTF-8; the printer (like the screen) is Latin-1.
-- Decodes leniently and returns the text plus how many characters became "?".
local function toCC(s)
    if not s:find("[\128-\255]") then return s, 0 end
    local out, lost, i, n = {}, 0, 1, #s
    while i <= n do
        local c = s:byte(i)
        local cp, len = c, 1
        local need = (c >= 0xC2 and c <= 0xDF and 2) or (c >= 0xE0 and c <= 0xEF and 3)
            or (c >= 0xF0 and c <= 0xF4 and 4) or nil
        if need and i + need - 1 <= n then
            local v = c - (need == 2 and 0xC0 or need == 3 and 0xE0 or 0xF0)
            for j = i + 1, i + need - 1 do
                local b = s:byte(j)
                if b < 0x80 or b > 0xBF then v = nil break end
                v = v * 64 + (b - 0x80)
            end
            if v then cp, len = v, need end
        end
        if len == 1 and c >= 0x80 and c <= 0x9F then
            if CP1252[c] then out[#out + 1] = CP1252[c] else out[#out + 1] = "?"; lost = lost + 1 end
        elseif cp < 256 then
            out[#out + 1] = string.char(cp)
        elseif FOLD[cp] then
            out[#out + 1] = FOLD[cp]
        elseif cp >= 0xDC00 and cp <= 0xDFFF then
            -- low half of a surrogate pair: its high half already became "?"
        else
            out[#out + 1] = "?"
            lost = lost + 1
        end
        i = i + len
    end
    return table.concat(out), lost
end

---------------------------------------------------------------- pagination

-- One source line -> printer lines of at most PAGE_W. Tabs become spaces (stops of 4);
-- "words" breaks at the last space that fits, keeping indentation; "cut" hard-cuts.
local function wrapLine(s, out)
    if s:find("\t") then
        local t, col = {}, 0
        for ch in s:gmatch(".") do
            if ch == "\t" then
                local n = 4 - col % 4
                t[#t + 1] = (" "):rep(n); col = col + n
            else
                t[#t + 1] = ch; col = col + 1
            end
        end
        s = table.concat(t)
    end
    s = s:gsub("%s+$", "")
    if s == "" then out[#out + 1] = ""; return end
    while #s > PAGE_W do
        local cut
        if settings.wrap == "words" then
            local head = s:sub(1, PAGE_W + 1)
            local sp = head:match(".*() ")
            if sp and sp > 1 and head:sub(1, sp - 1):find("%S") then cut = sp end
        end
        if cut then
            out[#out + 1] = s:sub(1, cut - 1):gsub("%s+$", "")
            s = s:sub(cut + 1)
        else
            out[#out + 1] = s:sub(1, PAGE_W)
            s = s:sub(PAGE_W + 1)
        end
    end
    out[#out + 1] = s
end

local BREAK = {}

-- Text -> pages, each a list of body lines. A form feed (\f) forces a new page.
local function paginate(text)
    local body = settings.numbers and PAGE_H - 2 or PAGE_H
    local lines = {}
    text = text:gsub("\r\n", "\n"):gsub("\r", "\n")
    for para in (text .. "\n"):gmatch("(.-)\n") do
        local first = true
        for piece in (para .. "\f"):gmatch("(.-)\f") do
            if not first then lines[#lines + 1] = BREAK end
            first = false
            wrapLine(piece, lines)
        end
    end
    while #lines > 0 and lines[#lines] == "" do lines[#lines] = nil end
    local pages, cur = {}, {}
    for _, l in ipairs(lines) do
        if l == BREAK then
            pages[#pages + 1] = cur; cur = {}
        else
            if #cur >= body then pages[#pages + 1] = cur; cur = {} end
            cur[#cur + 1] = l
        end
    end
    if #cur > 0 or #pages == 0 then pages[#pages + 1] = cur end
    return pages
end

-- The 21 lines of page n exactly as they will be printed.
local function pageLines(pages, n)
    local out = {}
    for i = 1, PAGE_H do out[i] = pages[n][i] or "" end
    if settings.numbers then
        out[PAGE_H - 1] = ""
        out[PAGE_H] = centreIn(("- %d/%d -"):format(n, #pages), PAGE_W)
    end
    return out
end

local function pageTitle(base, n, total)
    if not settings.numbers or total == 1 then return base:sub(1, 32) end
    local suffix = (" %d/%d"):format(n, total)
    return base:sub(1, 32 - #suffix) .. suffix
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
    if settings.filter ~= "txt" and settings.filter ~= "text" and settings.filter ~= "all" then settings.filter = "txt" end
    if settings.wrap ~= "words" and settings.wrap ~= "cut" then settings.wrap = "words" end
end

local function saveSettings()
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
    tick = { notes = { { "hat", 16 } }, volume = 0.4 },
    page = { cee = "computercraft_cee_addon:relay", notes = { { "hat", 8 } } },
    done = { notes = { { "pling", 18 }, { "pling", 22 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
}

local function sound(name)
    if not settings.sound then return end
    if not SPK.list then findSpeakers() end
    local s = SOUNDS[name]
    for _, sp in ipairs(SPK.list) do
        if SPK.ceeSounds and s.cee then pcall(sp.playSound, s.cee, s.volume or 1, 1)
        else for _, n in ipairs(s.notes) do pcall(sp.playNote, n[1], s.volume or 1, n[2]) end end
    end
end

---------------------------------------------------------------- printers

local function isPrinter(name)
    if peripheral.hasType then return peripheral.hasType(name, "printer") end
    return peripheral.getType(name) == "printer"
end

local function refreshPrinters()
    local list = {}
    for _, name in ipairs(peripheral.getNames()) do
        if isPrinter(name) then list[#list + 1] = name end
    end
    table.sort(list)
    S.printers = list
    local keep = false
    for _, n in ipairs(list) do if n == settings.printer then keep = true end end
    if not keep then settings.printer = list[1] or "" end
end

local function printer()
    if settings.printer == "" or not peripheral.isPresent(settings.printer) then return nil end
    return peripheral.wrap(settings.printer)
end

-- Ink and paper counts (not main-thread calls, so they are cheap and lose no events).
local function pollPrinter()
    local p = printer()
    if not p then S.ink, S.paper = nil, nil; return end
    local okI, ink = pcall(p.getInkLevel)
    local okP, paper = pcall(p.getPaperLevel)
    S.ink, S.paper = okI and ink or nil, okP and paper or nil
end

---------------------------------------------------------------- files

local TEXTY = { txt = true, md = true, log = true, lua = true, cfg = true, conf = true, ini = true,
    json = true, csv = true, text = true, nfo = true, toml = true, properties = true }

local function shows(name)
    local ext = name:match("%.([%w]+)$")
    ext = ext and ext:lower()
    if settings.filter == "all" then return true end
    if settings.filter == "txt" then return ext == "txt" end
    return ext == nil or TEXTY[ext] == true
end

local function listDir()
    local d = S.dir
    local ok, names = pcall(fs.list, d == "" and "/" or d)
    if not ok then names = {} end
    table.sort(names, function(a, b) return a:lower() < b:lower() end)
    local dirs, files = {}, {}
    for _, n in ipairs(names) do
        local p = fs.combine(d, n)
        if fs.isDir(p) then dirs[#dirs + 1] = { name = n, path = p, dir = true }
        elseif shows(n) then
            local okS, size = pcall(fs.getSize, p)
            files[#files + 1] = { name = n, path = p, size = okS and size or 0 }
        end
    end
    local e = {}
    if d ~= "" then e[1] = { name = "..", path = fs.getDir(d), dir = true, up = true } end
    for _, x in ipairs(dirs) do e[#e + 1] = x end
    for _, x in ipairs(files) do e[#e + 1] = x end
    S.entries = e
    S.sel = math.max(1, math.min(S.sel, #e))
end

local function repaginate()
    if S.doc then
        S.pages = paginate(S.doc.text)
        S.page = math.max(1, math.min(S.page, #S.pages))
        S.pscroll = 0
    end
end

local function openFile(path)
    local okS, size = pcall(fs.getSize, path)
    if okS and size > MAX_BYTES then
        setStatus("That file is over 1 MB - too big to print.", "error")
        return false
    end
    local f = fs.open(path, "rb")
    if not f then setStatus("Can't open " .. path, "error"); return false end
    local data = f.readAll() or ""
    f.close()
    local text, lost = toCC(data)
    S.doc = { path = path, name = fs.getName(path), text = text, lost = lost }
    S.page = 1
    repaginate()
    local n = #S.pages
    local msg = ("%s: %d page%s"):format(S.doc.name, n, n == 1 and "" or "s")
    if lost > 0 then msg = msg .. (", %d character%s the font lacks"):format(lost, lost == 1 and "" or "s") end
    setStatus(msg .. ". P to print.")
    return true
end

local function enterDir(path)
    local from = S.dir
    S.dir = path
    S.sel, S.scroll = 1, 0
    listDir()
    -- Going up: land on the folder we came from.
    for i, e in ipairs(S.entries) do if e.path == from and not e.up then S.sel = i end end
    settings.lastDir = path
    saveSettings()
end

---------------------------------------------------------------- drawing

local function fill(x, y, w, h, bg)
    if w <= 0 then return end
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

local L = {}

local function layout()
    L.listW = math.max(16, W - PAGE_W - 2)
    L.px = W - PAGE_W + 1                 -- the sheet's first column
    L.top, L.bottom = 3, H - 2
    L.rows = L.bottom - L.top + 1
end

-- The ink / paper chip on the right doubles as the printer menu.
local NAV = { { "File", "file" }, { "Print", "print" }, { "Help", "help" } }

local function drawNav()
    fill(1, 1, W, 1, C.yellow)
    put(1, 1, " \4 PUBLISTER ", C.yellow, C.ink)
    local x = 14
    S.navHits = {}
    for _, n in ipairs(NAV) do
        local label = " " .. n[1] .. " "
        put(x, 1, label, C.ink, C.yellow)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, id = n[2] }
        x = x + #label
    end
    local chip
    if settings.printer == "" then chip = " no printer "
    elseif S.ink == nil then chip = " printer? "
    else chip = (" ink %d  paper %d "):format(S.ink, S.paper or 0) end
    local warn = settings.printer == "" or S.ink == 0 or S.paper == 0
    put(W - #chip + 1, 1, chip, warn and C.paper or C.yellow, warn and C.danger or C.ink)
    S.navHits[#S.navHits + 1] = { x1 = W - #chip + 1, x2 = W, id = "printer" }
end

local function drawList()
    local w = L.listW
    local focused = S.focus == "list"
    local path = "/" .. S.dir
    put(1, 2, fit(" " .. (#path > w - 1 and ".." .. path:sub(-(w - 3)) or path), w), focused and C.yellow or C.ink,
        focused and C.ink or C.yellowLt)
    fill(1, L.top, w, L.rows, C.paper)
    if S.sel <= S.scroll then S.scroll = S.sel - 1 end
    if S.sel > S.scroll + L.rows then S.scroll = S.sel - L.rows end
    for i = 1, L.rows do
        local e = S.entries[S.scroll + i]
        if not e then break end
        local y = L.top + i - 1
        local sel = S.scroll + i == S.sel
        local open = S.doc and e.path == S.doc.path
        local bg = sel and (focused and C.yellow or C.yellowLt) or C.paper
        local icon, name, right
        if e.up then icon, name, right = "\24", "..", ""
        elseif e.dir then icon, name, right = "\16", e.name .. "/", ""
        else icon, name, right = open and "\7" or " ", e.name, formatSize(e.size) end
        local nameW = w - 3 - #right - 1
        put(1, y, " " .. icon .. " ", e.dir and C.yellowDk or C.ink, bg)
        put(4, y, fit(trim(name, nameW), nameW), C.ink, bg)
        put(4 + nameW, y, right .. " ", C.muted, bg)
    end
    if #S.entries == 0 then
        local msg = settings.filter == "txt" and "No .txt files here" or "Nothing here"
        put(3, L.top + 1, msg, C.muted, C.paper)
    end
    local hint = S.doc and " Enter/P print  Bksp up" or " Enter open  Bksp up"
    put(1, H - 1, fit(hint, w), C.muted, C.yellowLt)
end

local function drawPreview()
    local x0 = L.listW + 1
    fill(x0, 2, W - x0 + 1, H - 2, C.desk)
    local focused = S.focus == "preview"
    S.hits.prev, S.hits.next = nil, nil
    if not S.doc then
        local msg = { "Pick a text file", "on the left to", "preview it here." }
        for i, l in ipairs(msg) do put(L.px, 7 + i, centreIn(l, PAGE_W), C.muted, C.desk) end
        return
    end
    local n = #S.pages
    local head = ("\17 page %d/%d \16"):format(S.page, n)
    put(x0, 2, fit(" " .. trim(S.doc.name, W - x0 - #head - 1), W - x0 - #head + 1), focused and C.yellow or C.ink,
        focused and C.ink or C.yellowLt)
    put(W - #head + 1, 2, head, focused and C.yellow or C.ink, focused and C.ink or C.yellowLt)
    S.hits.prev = { x1 = W - #head + 1, x2 = W - #head + 1, y = 2 }
    S.hits.next = { x1 = W, x2 = W, y = 2 }
    local lines = pageLines(S.pages, S.page)
    local rows = H - 3
    local maxScroll = PAGE_H - rows
    S.pscroll = math.max(0, math.min(S.pscroll, maxScroll))
    for i = 1, rows do
        local l = lines[S.pscroll + i]
        if l then put(L.px, 2 + i, fit(l, PAGE_W), C.ink, C.paper) end
    end
    -- Where on the sheet we are: a small scroll marker in the desk column.
    if maxScroll > 0 then
        local pos = 3 + math.floor((rows - 1) * S.pscroll / maxScroll + 0.5)
        put(L.px - 1, pos, "\138", C.yellowDk, C.desk)
    end
end

local function drawStatus()
    fill(1, H, W, 1, C.ink)
    put(2, H, fit(S.status, W - 2), S.statusKind == "error" and C.yellow or C.paper, C.ink)
end

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    fill(1, 1, W, H, C.paper)
    if W < 45 or H < 16 then
        local l = wrap(("Publister needs a bigger screen (this is %dx%d). Hold Ctrl+T to quit."):format(W, H), W - 2)
        for k, s in ipairs(l) do put(2, 1 + k, s, C.ink, C.paper) end
        return
    end
    drawNav()
    drawList()
    drawPreview()
    drawStatus()
end

local function present(cx, cy)
    if cx then
        buf.setCursorPos(cx, cy)
        buf.setTextColour(C.ink)
        buf.setCursorBlink(true)
    end
    buf.setVisible(true)
end

local function render() drawAll(); present() end

-- The one event pump. The printer poll timer re-arms itself; printer and
-- peripheral events refresh the chip.
local function nextEvent()
    local ev = { os.pullEvent() }
    local e = ev[1]
    if e == "timer" and ev[2] == S.poll then
        pollPrinter()
        S.poll = os.startTimer(1)
    elseif e == "peripheral" or e == "peripheral_detach" then
        refreshPrinters()
        pollPrinter()
    elseif e == "term_resize" then
        W, H = native.getSize()
        buf.reposition(1, 1, W, H)
        layout()
    end
    return ev
end

---------------------------------------------------------------- splash

local BIG = {
    P = { "1110", "1001", "1110", "1000", "1000" },
    U = { "1001", "1001", "1001", "1001", "0110" },
    B = { "1110", "1001", "1110", "1001", "1110" },
    L = { "1000", "1000", "1000", "1000", "1111" },
    I = { "111", "010", "010", "010", "111" },
    S = { "0111", "1000", "0110", "0001", "1110" },
    T = { "111", "010", "010", "010", "010" },
    E = { "1111", "1000", "1110", "1000", "1111" },
    R = { "1110", "1001", "1110", "1010", "1001" },
}
local LOGO = "PUBLISTER"

-- A sheet feeds out of the printer, the head sweeps the logo onto it row by row,
-- and the tagline types itself.
local function splash(steps)
    local total = -1
    for i = 1, #LOGO do total = total + #BIG[LOGO:sub(i, i)][1] + 1 end
    local lx = math.floor((W - total) / 2) + 1
    local pixels = {}                      -- pixels[row] = list of x
    local x = lx
    for i = 1, #LOGO do
        local g = BIG[LOGO:sub(i, i)]
        for r, bits in ipairs(g) do
            pixels[r] = pixels[r] or {}
            for c = 1, #bits do if bits:sub(c, c) == "1" then table.insert(pixels[r], x + c - 1) end end
        end
        x = x + #g[1] + 1
    end
    local sheetX, sheetW = lx - 3, total + 6
    local top = math.max(1, math.floor((H - 18) / 2) + 1)
    local SHEET_H = 11
    local TAG = "Hot off the press!"
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1

    local fed, row, head, typed = 0, 0, lx - 1, 0
    local p, step, label = 0, 1, steps[1][2]
    local timer = os.startTimer(0.05)
    while true do
        buf.setVisible(false)
        buf.setCursorBlink(false)
        fill(1, 1, W, H, C.yellow)
        -- The printer: a black body with a slot.
        fill(sheetX - 2, top, sheetW + 4, 2, C.ink)
        put(sheetX, top, "PUBLISTER " .. VERSION, C.yellow, C.ink)
        put(sheetX + sheetW - 3, top, "\7", fed < SHEET_H and C.yellow or C.yellowDk, C.ink)
        fill(sheetX - 1, top + 1, sheetW + 2, 1, C.muted)
        -- The sheet, fed so far.
        fill(sheetX, top + 2, sheetW, fed, C.paper)
        for r = 1, 5 do
            local y = top + 3 + r
            if y < top + 2 + fed then
                for _, px in ipairs(pixels[r]) do
                    if r < row or (r == row and px <= head) then fill(px, y, 1, 1, C.ink) end
                end
                if r == row and head < lx + total then put(math.min(head + 1, lx + total), y, "\149", C.yellowDk, C.paper) end
            end
        end
        if typed > 0 then
            local t = TAG:sub(1, typed)
            put(math.floor((W - #TAG) / 2) + 1, top + 10, t, C.muted, C.paper)
        end
        fill(barX, top + 14, barW, 1, C.yellowDk)
        fill(barX, top + 14, math.floor(barW * p + 0.5), 1, C.ink)
        centre(top + 15, label, C.ink, C.yellow)
        centre(top + 17, "Print text files on CC printers", C.yellowDk, C.yellow)
        buf.setVisible(true)
        if p >= 1 and typed >= #TAG then break end

        local ev = nextEvent()
        if ev[1] == "timer" and ev[2] == timer then
            if fed < SHEET_H then
                fed = fed + 1
                if fed == SHEET_H then row, head = 1, lx - 1 end
            elseif row >= 1 and row <= 5 then
                head = head + 6
                if head >= lx + total then
                    sound("tick")
                    row, head = row + 1, lx - 1
                end
            elseif typed < #TAG then
                typed = typed + 2
            end
            p = math.min(1, p + ((p > 0.5 and p < 0.62) and 0.006 or 0.02))
            while steps[step + 1] and p >= steps[step + 1][1] do
                step = step + 1
                label = steps[step][3] and steps[step][3]() or steps[step][2]
            end
            timer = os.startTimer(0.05)
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            p, label, fed, row, typed = 1, "Ready to print!", SHEET_H, 6, #TAG
        end
    end
    local hold = os.startTimer(0.4)
    repeat local ev = nextEvent() until ev[1] == "timer" and ev[2] == hold
end

---------------------------------------------------------------- dialogs

local function box(w, h, title)
    w, h = math.min(w, W - 2), math.min(h, H - 2)
    local x = math.floor((W - w) / 2) + 1
    local y = math.floor((H - h) / 2) + 1
    fill(x + 1, y + 1, w, h, C.muted)
    fill(x, y, w, h, C.paper)
    put(x, y, fit(" " .. title, w), C.yellow, C.ink)
    return x, y, w, h
end

-- buttons: { label, primary? }
local function drawButtons(buttons, xRight, y, focused)
    local labels, total = {}, 0
    for i, b in ipairs(buttons) do
        labels[i] = (i == focused) and ("[" .. b[1] .. "]") or (" " .. b[1] .. " ")
        total = total + #labels[i] + (i > 1 and 1 or 0)
    end
    local x, hits = xRight - total + 1, {}
    for i, b in ipairs(buttons) do
        put(x, y, labels[i], C.ink, b[2] and C.yellow or C.rule)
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

local function page(title, text)
    local w, h = math.min(W - 2, 47), H - 2
    local lines = wrap(text, w - 4)
    local view = h - 4
    local scroll, maxScroll = 0, math.max(0, #lines - view)
    while true do
        drawAll()
        local x, y, bw, bh = box(w, h, title)
        for i = 1, view do
            local l = lines[scroll + i]
            if l then
                local head = l:match("^== (.*)")
                if head then put(x + 2, y + i, head, C.yellowDk, C.paper) else put(x + 2, y + i, l, C.ink, C.paper) end
            end
        end
        if maxScroll > 0 then put(x + 2, y + bh - 2, "\30\31 to scroll", C.muted, C.paper) end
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

-- Menu at (x, y). items: { label, hint }. Returns index or nil.
local function dropdown(x, y, items)
    local w = 0
    for _, it in ipairs(items) do w = math.max(w, #it[1] + (it[2] and #it[2] + 3 or 0)) end
    w = w + 2
    x = math.max(1, math.min(x, W - w))
    local cur = 1
    while true do
        drawAll()
        fill(x + 1, y + 1, w, #items, C.muted)
        for i, it in ipairs(items) do
            local sel = i == cur
            local hint = it[2] or ""
            put(x, y + i - 1, fit(" " .. it[1], w - #hint - 1) .. hint .. " ", C.ink, sel and C.yellow or C.yellowLt)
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

---------------------------------------------------------------- print options

local function numOpts(a, b)
    local t = {}
    for i = a, b do t[#t + 1] = { i, tostring(i) } end
    return t
end

-- Returns a job table or nil.
local function printDialog()
    local base = S.doc.name:gsub("%.[^.]+$", "")
    local o = { title = base:sub(1, 32), copies = 1, from = 1, to = #S.pages, wrap = settings.wrap, numbers = settings.numbers }
    local focus = 1
    local w = math.min(W - 2, 45)
    while true do
        -- Wrap and page numbers change the page count; the preview follows them live.
        if o.wrap ~= settings.wrap or o.numbers ~= settings.numbers then
            settings.wrap, settings.numbers = o.wrap, o.numbers
            repaginate()
        end
        local n = #S.pages
        o.to = math.max(1, math.min(o.to, n))
        o.from = math.max(1, math.min(o.from, o.to))
        local fields = {
            { key = "title", label = "Title", text = true },
            { key = "copies", label = "Copies", opts = numOpts(1, 16) },
            { key = "from", label = "From page", opts = numOpts(1, o.to) },
            { key = "to", label = "To page", opts = numOpts(o.from, n) },
            { key = "wrap", label = "Long lines", opts = { { "words", "wrap at words" }, { "cut", "cut at 25" } } },
            { key = "numbers", label = "Page numbers", opts = { { true, "on" }, { false, "off" } } },
        }
        local sheets = (o.to - o.from + 1) * o.copies
        local info = { ("%d sheet%s: %d paper and %d dye (ink)."):format(sheets, sheets == 1 and "" or "s", sheets, sheets) }
        if S.ink and S.paper then
            if S.ink < sheets or S.paper < sheets then
                info[#info + 1] = ("Has %d ink, %d paper: refill when asked."):format(S.ink, S.paper)
            end
        elseif settings.printer == "" then
            info[#info + 1] = "No printer attached yet."
        end
        if o.to - o.from + 1 > MAX_BOUND then
            info[#info + 1] = "Over 16 pages won't bind into one book."
        end

        drawAll()
        local x, y, bw, bh = box(w, #fields + #info + 6, "Print " .. S.doc.name)
        local hits, cx, cy = {}, nil, nil
        local vx = x + 16
        for i, f in ipairs(fields) do
            local fy = y + 1 + i
            local foc = i == focus
            put(x + 1, fy, fit(" " .. f.label, 14), foc and C.yellow or C.ink, foc and C.ink or C.paper)
            if f.text then
                local t = o.title
                local shown = #t > 25 and t:sub(-25) or t
                put(vx, fy, fit(shown, 26), C.ink, C.yellowLt)
                if foc then cx, cy = vx + #shown, fy end
                hits[#hits + 1] = { x1 = vx, x2 = vx + 25, y = fy, id = { i, 0 } }
            else
                local cur
                for _, op in ipairs(f.opts) do if op[1] == o[f.key] then cur = op[2] end end
                put(vx, fy, "\17", C.yellowDk, C.paper)
                put(vx + 1, fy, centreIn(cur or "?", 24), C.ink, foc and C.yellow or C.yellowLt)
                put(vx + 25, fy, "\16", C.yellowDk, C.paper)
                hits[#hits + 1] = { x1 = vx, x2 = vx, y = fy, id = { i, -1 } }
                hits[#hits + 1] = { x1 = vx + 1, x2 = vx + 25, y = fy, id = { i, 1 } }
            end
            hits[#hits + 1] = { x1 = x + 1, x2 = x + 14, y = fy, id = { i, 0 } }
        end
        for i, l in ipairs(info) do put(x + 2, y + #fields + 2 + i, fit(l, bw - 4), i == 1 and C.ink or C.danger, C.paper) end
        local bhits = drawButtons({ { "Print", true }, { "Cancel" } }, x + bw - 2, y + bh - 2)
        present(cx, cy)

        local ev = nextEvent()
        local f = fields[focus]
        local function step(fl, dir)
            local opts, idx = fl.opts, 1
            for k, op in ipairs(opts) do if op[1] == o[fl.key] then idx = k end end
            if type(opts[1][1]) == "number" then idx = math.max(1, math.min(#opts, idx + dir))
            else idx = (idx - 1 + dir) % #opts + 1 end
            o[fl.key] = opts[idx][1]
        end
        if ev[1] == "mouse_click" then
            local b = hitTest(bhits, ev[3], ev[4])
            if b == 1 then return o elseif b == 2 then return nil end
            local id = hitTest(hits, ev[3], ev[4])
            if id then
                focus = id[1]
                if id[2] ~= 0 then step(fields[id[1]], id[2]) end
            end
        elseif ev[1] == "mouse_scroll" then
            if f and not f.text then step(f, -ev[2]) end
        elseif ev[1] == "char" or ev[1] == "paste" then
            if f.text then o.title = (o.title .. ev[2]:gsub("[%c]", "")):sub(1, 32) end
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter then return o
            elseif k == keys.up then focus = (focus - 2) % #fields + 1
            elseif k == keys.down or k == keys.tab then focus = focus % #fields + 1
            elseif f.text then
                if k == keys.backspace then o.title = o.title:sub(1, -2) end
            elseif k == keys.backspace then return nil
            elseif k == keys.left then step(f, -1)
            elseif k == keys.right or k == keys.space then step(f, 1) end
        end
    end
end

---------------------------------------------------------------- printing

local function blockedReason(p)
    local okI, ink = pcall(p.getInkLevel)
    local okP, paper = pcall(p.getPaperLevel)
    if okI and ink == 0 then return "Out of ink: put a dye in the printer's side slot." end
    if okP and paper == 0 then return "Out of paper: add paper (top slots)." end
    return "Output tray is full: take the printed pages out."
end

-- Prints the job one page at a time. newPage/endPage run on the server thread and
-- drop other events while they wait, so the animation timer is re-armed after them.
local function runJob(o)
    local pages = S.pages
    local list = {}
    for c = 1, o.copies do for n = o.from, o.to do list[#list + 1] = { copy = c, n = n } end end
    local i, blocked, needEnd, frame, cancelled = 1, nil, false, 0, false
    local timer = os.startTimer(0.05)
    local w = math.min(W - 4, 40)
    while i <= #list do
        drawAll()
        local x, y, bw, bh = box(w, 11, "Printing " .. o.title)
        local job = list[i]
        put(x + 2, y + 2, fit(("Page %d of %d"):format(job.n, #pages) ..
            (o.copies > 1 and ("   copy %d of %d"):format(job.copy, o.copies) or ""), bw - 4), C.ink, C.paper)
        local barW = bw - 4
        fill(x + 2, y + 4, barW, 1, C.rule)
        fill(x + 2, y + 4, math.floor(barW * (i - 1) / #list + 0.5), 1, C.yellow)
        -- A sheet sliding out of the tray.
        local slide = frame % 6
        put(x + 2, y + 6, "\131\131\131\131\131\131", C.ink, C.paper)
        put(x + 2 + slide, y + 7, "\149", C.muted, C.paper)
        put(x + 10, y + 6, fit(("%d / %d sheets"):format(i - 1, #list), bw - 12), C.muted, C.paper)
        if blocked then
            local l = wrap(blocked, bw - 12)
            for k = 1, math.min(2, #l) do put(x + 10, y + 6 + k, l[k], C.danger, C.paper) end
        end
        local hits = drawButtons({ { "Cancel" } }, x + bw - 3, y + bh - 2, 1)
        present()

        local ev = nextEvent()
        if ev[1] == "mouse_click" and hitTest(hits, ev[3], ev[4]) then cancelled = true; break
        elseif ev[1] == "key" and (ev[2] == keys.backspace or ev[2] == keys.enter) then cancelled = true; break
        elseif ev[1] == "timer" and ev[2] == timer then
            frame = frame + 1
            local p = printer()
            if not p then
                blocked = "No printer attached. Place one next to the computer."
            else
                local ok, err = pcall(function()
                    if not needEnd then
                        if not p.newPage() then blocked = blockedReason(p); return end
                        p.setPageTitle(pageTitle(o.title, job.n, #pages))
                        for ly, l in ipairs(pageLines(pages, job.n)) do
                            if l ~= "" then p.setCursorPos(1, ly); p.write(l) end
                        end
                        needEnd = true
                    end
                    if not p.endPage() then blocked = "Output tray is full: take the printed pages out."; return end
                    needEnd, blocked = false, nil
                    i = i + 1
                    sound("page")
                end)
                if not ok then blocked = "Printer error: " .. tostring(err) end
            end
            pollPrinter()
            timer = os.startTimer(blocked and 1 or 0.25)
        end
    end
    -- Our poll timer may have been swallowed by a main-thread wait.
    S.poll = os.startTimer(1)
    pollPrinter()
    if cancelled then
        local done = i - 1
        setStatus(("Cancelled after %d of %d sheets."):format(done, #list) ..
            (needEnd and " One page is still in the printer." or ""), "error")
    else
        sound("done")
        local msg = ("Printed %d sheet%s of %s."):format(#list, #list == 1 and "" or "s", o.title)
        if o.to - o.from + 1 > 1 and o.to - o.from + 1 <= MAX_BOUND then msg = msg .. " Craft them with string to bind." end
        setStatus(msg)
    end
end

local function startPrint()
    if not S.doc then setStatus("Pick a text file first.", "error"); return end
    if S.doc.text:find("^%s*$") then setStatus("That file is empty - nothing to print.", "error"); return end
    local o = printDialog()
    saveSettings()
    if not o then setStatus("Print cancelled."); return end
    if o.title == "" then o.title = S.doc.name end
    runJob(o)
end

---------------------------------------------------------------- menus + input

local function autostartOn() return fs.exists(STARTUP) end

local function toggleAutostart()
    if autostartOn() then
        fs.delete(STARTUP)
        setStatus("Publister won't open on boot.")
        return
    end
    if fs.exists("startup") and not fs.isDir("startup") then
        ask("Open on boot", "This computer already has a startup file. Add shell.run(\"" ..
            shell.getRunningProgram() .. "\") to it yourself.")
        return
    end
    -- CC runs startup/ files one after another; a full-screen app blocks the rest.
    local others = {}
    if fs.isDir("startup") then
        for _, n in ipairs(fs.list("startup")) do if n ~= "publister.lua" then others[#others + 1] = n end end
    end
    if #others > 0 then
        local msg = "Also in /startup: " .. table.concat(others, ", ") .. ". Startup programs run one after another, " ..
            "so only the first full-screen app will open. Turn the others off first to be sure."
        if ask("Open on boot", msg, { { "Add anyway", true }, { "Cancel" } }, 2) ~= 1 then return end
    end
    local ok = pcall(function()
        local f = assert(fs.open(STARTUP, "w"))
        f.write(("shell.run(%q)\n"):format("/" .. shell.getRunningProgram()))
        f.close()
    end)
    setStatus(ok and "Publister opens when this computer boots." or "Could not write " .. STARTUP, ok and "info" or "error")
end

local HELP = [[
== Printing
1. Place a Printer next to the computer (any side, or on a wired modem).
2. Put a dye in its side slot: that is the ink. Each page uses one dye, and the whole page prints in that colour.
3. Put paper in the top slots (the printer's top face, or its GUI). Printed pages can go back in to print over them.
4. Pick a .txt file on the left, check the preview, press P.
Finished pages land in the bottom tray (6 slots). When it is full, Publister waits until you empty it.

== Pages
A page is 25 characters wide and 21 lines tall. Long lines wrap at words, or are cut at 25 (Print options). With page numbers on, each page gets a "- 2/5 -" footer and a numbered title. A form feed character starts a new page.

== Binding
Craft up to 16 printed pages with string for Printed Pages, and add leather for a Printed Book.

== Keys
Up/Down pick, Enter opens a folder or prints a file, Backspace goes up, Tab switches to the preview (Up/Down scroll, Left/Right turn pages), P prints, F shows other file types, Q quits.
]]

local function aboutText()
    return ("Publister %s\n\nPrints text files on CC:Tweaked printers, from any CC:Tweaked or C:EE computer.\n\nComputer #%d. Settings: /%s\n\nHot off the press!\n\nBuilt with Claude Code."):format(
        VERSION, os.getComputerID(), SETTINGS_FILE)
end

local FILTER_NAME = { txt = ".txt only", text = "text files", all = "all files" }

local function cycleFilter()
    settings.filter = ({ txt = "text", text = "all", all = "txt" })[settings.filter]
    saveSettings()
    listDir()
    setStatus("Showing " .. FILTER_NAME[settings.filter] .. ".")
end

local function quit()
    S.quit = true
end

local function menu(id, x)
    if id == "file" then
        local i = dropdown(x, 2, {
            { "Open on boot", autostartOn() and "on" or "off" },
            { "Show", FILTER_NAME[settings.filter] },
            { "Refresh", "R" },
            { "Sound", settings.sound and "on" or "off" },
            { "Quit", "Q" },
        })
        if i == 1 then toggleAutostart()
        elseif i == 2 then cycleFilter()
        elseif i == 3 then listDir(); setStatus("Refreshed.")
        elseif i == 4 then settings.sound = not settings.sound; saveSettings(); setStatus("Sound " .. (settings.sound and "on." or "off."))
        elseif i == 5 then quit() end
    elseif id == "print" then
        local i = dropdown(x, 2, {
            { "Print...", "P" },
            { "Long lines", settings.wrap == "words" and "wrap" or "cut" },
            { "Page numbers", settings.numbers and "on" or "off" },
        })
        if i == 1 then startPrint()
        elseif i == 2 then settings.wrap = settings.wrap == "words" and "cut" or "words"; saveSettings(); repaginate()
        elseif i == 3 then settings.numbers = not settings.numbers; saveSettings(); repaginate() end
    elseif id == "printer" then
        refreshPrinters()
        local items = {}
        for _, n in ipairs(S.printers) do items[#items + 1] = { n, n == settings.printer and "\7" or "" } end
        if #items == 0 then items[1] = { "No printer found" } end
        local i = dropdown(math.min(x, W - 24), 2, items)
        if i and S.printers[i] then
            settings.printer = S.printers[i]
            saveSettings()
            pollPrinter()
            setStatus(("Using %s: ink %s, paper %s."):format(settings.printer, tostring(S.ink), tostring(S.paper)))
        elseif i then
            setStatus("Place a Printer next to this computer, or on its wired modem network.", "error")
        end
    elseif id == "help" then
        local i = dropdown(x, 2, { { "How to print", "H" }, { "About" } })
        if i == 1 then page("How to print", HELP)
        elseif i == 2 then page("About", aboutText()) end
    end
end

local function activate(e)
    if e.dir then enterDir(e.path)
    elseif S.doc and S.doc.path == e.path then startPrint()
    else openFile(e.path) end
end

local function listKey(k)
    local n = #S.entries
    if k == keys.up then S.sel = math.max(1, S.sel - 1)
    elseif k == keys.down then S.sel = math.min(n, S.sel + 1)
    elseif k == keys.pageUp then S.sel = math.max(1, S.sel - L.rows)
    elseif k == keys.pageDown then S.sel = math.min(n, S.sel + L.rows)
    elseif k == keys.home then S.sel = 1
    elseif k == keys["end"] then S.sel = n
    elseif k == keys.enter or k == keys.numPadEnter then
        if S.entries[S.sel] then activate(S.entries[S.sel]) end
    elseif k == keys.backspace then
        if S.dir ~= "" then enterDir(fs.getDir(S.dir)) end
    elseif k == keys.tab or k == keys.right then
        if S.doc then S.focus = "preview" end
    end
    -- Moving onto a file previews it.
    local e = S.entries[S.sel]
    if e and not e.dir and (k == keys.up or k == keys.down or k == keys.home or k == keys["end"]
        or k == keys.pageUp or k == keys.pageDown) and (not S.doc or S.doc.path ~= e.path) then
        openFile(e.path)
    end
end

local function previewKey(k)
    if k == keys.up then S.pscroll = S.pscroll - 1
    elseif k == keys.down then S.pscroll = S.pscroll + 1
    elseif k == keys.left then
        if S.page > 1 then S.page = S.page - 1; S.pscroll = 0 else S.focus = "list" end
    elseif k == keys.right or k == keys.pageDown then
        if S.page < #S.pages then S.page = S.page + 1; S.pscroll = 0 end
    elseif k == keys.pageUp then
        if S.page > 1 then S.page = S.page - 1; S.pscroll = 0 end
    elseif k == keys.tab or k == keys.backspace then S.focus = "list"
    elseif k == keys.enter or k == keys.numPadEnter then startPrint() end
end

local function onClick(btn, x, y)
    if y == 1 then
        for _, h in ipairs(S.navHits) do
            if x >= h.x1 and x <= h.x2 then menu(h.id, h.x1); return end
        end
        return
    end
    if x <= L.listW then
        S.focus = "list"
        local i = S.scroll + (y - L.top + 1)
        if y >= L.top and y <= L.bottom and S.entries[i] then
            local e = S.entries[i]
            if S.sel == i or e.dir then activate(e) else S.sel = i; if not e.dir then openFile(e.path) end end
        end
    elseif S.doc then
        S.focus = "preview"
        if hitTest({ S.hits.prev }, x, y) and S.page > 1 then S.page = S.page - 1; S.pscroll = 0
        elseif hitTest({ S.hits.next }, x, y) and S.page < #S.pages then S.page = S.page + 1; S.pscroll = 0 end
    end
end

local function onScroll(dir, x)
    if x <= L.listW then
        S.scroll = math.max(0, math.min(math.max(0, #S.entries - L.rows), S.scroll + dir))
        S.sel = math.max(S.scroll + 1, math.min(S.sel, S.scroll + L.rows))
    elseif S.doc then
        S.pscroll = S.pscroll + dir * 2
    end
end

---------------------------------------------------------------- main

local function main()
    if not fs.exists("publister") then fs.makeDir("publister") end
    loadSettings()
    for c, rgb in pairs(PALETTE) do
        native.setPaletteColour(c, rgb)
        buf.setPaletteColour(c, rgb)
    end
    layout()
    refreshPrinters()
    pollPrinter()
    S.poll = os.startTimer(1)
    local speakers = findSpeakers()
    splash({
        { 0.00, "Warming the rollers..." },
        { 0.20, "", function()
            if settings.printer == "" then return "No printer attached (yet)" end
            return ("Printer found: ink %s, paper %s"):format(tostring(S.ink), tostring(S.paper))
        end },
        { 0.42, "Counting sheets..." },
        { 0.60, "", function()
            return speakers == 0 and "No speaker - printing quietly" or ("Found %d speaker%s"):format(speakers, speakers == 1 and "" or "s")
        end },
        { 0.80, "Mixing the ink..." },
        { 1.00, "Ready to print!" },
    })
    S.dir = (settings.lastDir ~= "" and fs.isDir(settings.lastDir)) and settings.lastDir or ""
    listDir()
    setStatus(settings.printer == "" and "No printer found - place one next to the computer." or "Pick a text file to print.")
    while not S.quit do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        if e == "mouse_click" then onClick(a, b, c)
        elseif e == "mouse_scroll" then onScroll(a, b)
        elseif e == "key" then
            if S.focus == "preview" and S.doc then previewKey(a) else listKey(a) end
        elseif e == "char" then
            local ch = a:lower()
            if ch == "q" then quit()
            elseif ch == "p" then startPrint()
            elseif ch == "f" then cycleFilter()
            elseif ch == "r" then refreshPrinters(); pollPrinter(); listDir(); setStatus("Refreshed.")
            elseif ch == "h" then page("How to print", HELP) end
        end
    end
end

local ok, err = pcall(main)
for c in pairs(PALETTE) do native.setPaletteColour(c, term.nativePaletteColour(c)) end
term.redirect(native)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
native.setCursorBlink(true)
if not ok and err ~= "Terminated" then printError("Publister crashed: " .. tostring(err)) end
