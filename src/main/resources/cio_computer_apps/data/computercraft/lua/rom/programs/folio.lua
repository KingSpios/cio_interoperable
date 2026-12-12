-- Folio: a text-file manager with a Claude chat, for CC:Tweaked (blue / white / cream).
-- Files live in /folio/docs on this computer. Import, Export, Send and the bridge
-- Claude backends talk to folio_bridge.py on the PC; the ClaudeCraft mod is used
-- directly when it is installed.
--
-- Text on this computer is Latin-1 (what the CC font can show); text on the PC is
-- UTF-8. toCC / toPC convert at that boundary.

local VERSION = "1.3"
local ROOT = "folio/docs"
local CHATS = "folio/docs/Claude chats"
local SETTINGS_FILE = "folio/settings.lua"

local DEFAULTS = {
    bridge = "http://127.0.0.1:8765",
    importDir = "",
    exportDir = "",
    sendUrl = "http://127.0.0.1:8765/inbox",
    sendFormat = "text",
    token = "",
    wrap = false,
    sidebar = true,
    sound = true,
    claudeVia = "auto",
    claudeModel = "default",
    claudeEffort = "low",
    claudeNotes = "",
}
local settings = {}

-- Theme: palette slots are repurposed, then restored on exit.
-- No background is pure white: the C:EE Trackball Mouse pointer is a pure-white
-- square, so paper and light cream are tinted just enough for it to stay visible.
local C = {
    paper = colours.white, ink = colours.black,
    navy = colours.blue, navyHi = colours.cyan, sky = colours.lightBlue,
    cream = colours.orange, creamDk = colours.magenta, creamLt = colours.yellow,
    muted = colours.grey, rule = colours.lightGrey, danger = colours.red,
}
local PALETTE = {
    [C.paper] = 0xEDF1F7, [C.ink] = 0x17243A,
    [C.navy] = 0x1F4E8C, [C.navyHi] = 0x3A73BF, [C.sky] = 0xB4CFEF,
    [C.cream] = 0xF3EAD3, [C.creamDk] = 0xE4D5B0, [C.creamLt] = 0xF6EEDC,
    [C.muted] = 0x5E6E84, [C.rule] = 0xAEB9C8, [C.danger] = 0xB8322A,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)
local L = {}

local S = {
    mode = "files",
    tree = {}, sel = 0, treeScroll = 0, expanded = {},
    focus = "tree", doc = nil,
    status = "", statusKind = "info",
    ctrl = false, running = true, active = nil, navHits = {}, navPos = {},
}

-- Claude chat state. msgs: { role = "user" | "assistant" | "note", text, partial }.
local AI = {
    msgs = {}, attach = {}, title = nil, path = nil, dirty = false,
    input = { text = "", cur = 1, off = 0 },
    scroll = 0, busy = nil, session = nil, via = nil, stopHit = nil,
}

local actions = {}
local run, aiEvent

---------------------------------------------------------------- text utilities

local function trim(s, w)
    if w <= 0 then return "" end
    if #s <= w then return s end
    return s:sub(1, w - 1) .. "\187"
end

local function fit(s, w)
    s = trim(s, w)
    return s .. (" "):rep(math.max(0, w - #s))
end

local function tail(s, w)
    if #s <= w then return s end
    return "\171" .. s:sub(-(w - 1))
end

-- Last three segments of a PC path, e.g. "«config\folio\import".
local function shortPath(p)
    p = tostring(p or "?")
    local segs = {}
    for s in p:gmatch("[^\\/]+") do segs[#segs + 1] = s end
    if #segs <= 3 then return p end
    return "\171" .. table.concat(segs, "\\", #segs - 2, #segs)
end

local function wrap(text, width)
    local out = {}
    for para in (text .. "\n"):gmatch("(.-)\n") do
        local line = ""
        for word in para:gmatch("%S+") do
            while #word > width do
                if #line > 0 then out[#out + 1] = line; line = "" end
                out[#out + 1] = word:sub(1, width)
                word = word:sub(width + 1)
            end
            if #line == 0 then line = word
            elseif #line + 1 + #word <= width then line = line .. " " .. word
            else out[#out + 1] = line; line = word end
        end
        out[#out + 1] = line
    end
    return out
end

-- Start columns of the rows a line occupies when word-wrapped to width w.
-- Spaces are kept, so a row can be joined back into the original line.
local function segments(line, w)
    local starts, s = { 1 }, 1
    while #line - s + 1 > w do
        local sp = line:sub(s, s + w - 1):find(" [^ ]*$")
        local nextS = (sp and sp > 1) and (s + sp) or (s + w)
        starts[#starts + 1] = nextS
        s = nextS
    end
    return starts
end

local function formatSize(n)
    if n >= 1048576 then return ("%.1fM"):format(n / 1048576) end
    if n >= 1024 then return ("%dK"):format(math.floor(n / 1024)) end
    return n .. "B"
end

local function displayPath(p)
    if p == ROOT then return "" end
    return p:sub(#ROOT + 2)
end

local function isInside(p, parent)
    return p == parent or p:sub(1, #parent + 1) == parent .. "/"
end

local function trimSpaces(s) return (s:gsub("^%s+", ""):gsub("%s+$", "")) end

local function validName(name)
    if name == "" then return false, "The name can't be empty." end
    if name:find('[/\\:*?"<>|]') then return false, 'Names can\'t contain / \\ : * ? " < > |' end
    if name == "." or name == ".." then return false, "That name is reserved." end
    return true
end

local function uniqueName(folder, base)
    if not fs.exists(fs.combine(folder, base)) then return base end
    local stem, ext = base:match("^(.-)(%.[^.]*)$")
    if not stem or stem == "" then stem, ext = base, "" end
    for n = 2, 999 do
        local candidate = stem .. "-" .. n .. ext
        if not fs.exists(fs.combine(folder, candidate)) then return candidate end
    end
    return base
end

---------------------------------------------------------------- encoding

-- Unicode characters the CC font lacks, mapped to something readable.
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

-- Windows-1252 bytes 0x80-0x9F, for PC files that aren't UTF-8.
local CP1252 = {
    [0x80] = "EUR", [0x82] = "'", [0x84] = '"', [0x85] = "...", [0x8B] = "<", [0x91] = "'",
    [0x92] = "'", [0x93] = '"', [0x94] = '"', [0x95] = "\7", [0x96] = "-", [0x97] = "-",
    [0x99] = "TM", [0x9B] = ">",
}

-- PC (UTF-8) -> CC (Latin-1). Decodes leniently: a byte that doesn't start a
-- valid UTF-8 sequence is taken as Windows-1252/Latin-1. Emoji arrive from CC's
-- JSON decoder as split surrogate pairs; each pair becomes one "?".
-- Returns the text and how many characters had to become "?".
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

-- CC (Latin-1) -> PC (UTF-8). Text that is already valid UTF-8 is left alone.
local function toPC(s)
    if not s:find("[\128-\255]") or utf8.len(s) then return s end
    return (s:gsub("[\128-\255]", function(c) return utf8.char(c:byte()) end))
end

---------------------------------------------------------------- files

local function readFile(path)
    local h, err = fs.open(path, "rb")
    if not h then return nil, err end
    local data = h.readAll() or ""
    h.close()
    return data
end

local function writeFile(path, data)
    local dir = fs.getDir(path)
    if dir ~= "" and not fs.exists(dir) then fs.makeDir(dir) end
    local h, err = fs.open(path, "wb")
    if not h then return false, err end
    local ok, werr = pcall(h.write, data)
    local cok, cerr = pcall(h.close)
    if not ok then return false, werr end
    if not cok then return false, cerr end
    return true
end

local function splitLines(data)
    local crlf = data:find("\r\n", 1, true) ~= nil
    local lines = {}
    for line in (data .. "\n"):gmatch("(.-)\n") do
        if crlf then line = line:gsub("\r$", "") end
        lines[#lines + 1] = line
    end
    return lines, crlf and "\r\n" or "\n"
end

local function docText(d) return table.concat(d.lines, d.eol) end

local function toJSON(t)
    local ok, s = pcall(textutils.serializeJSON, t, { unicode_strings = true })
    if ok then return s end
    return textutils.serializeJSON(t)
end

local function setStatus(msg, kind)
    S.status, S.statusKind = msg, kind or "info"
end

---------------------------------------------------------------- settings

local function loadSettings()
    for k, v in pairs(DEFAULTS) do settings[k] = v end
    if not fs.exists(SETTINGS_FILE) then return end
    local h = fs.open(SETTINGS_FILE, "r")
    local data = textutils.unserialize(h.readAll() or "")
    h.close()
    if type(data) ~= "table" then return end
    for k in pairs(DEFAULTS) do
        if type(data[k]) == type(DEFAULTS[k]) then settings[k] = data[k] end
    end
end

local function saveSettings()
    local h = fs.open(SETTINGS_FILE, "w")
    h.write(textutils.serialize(settings))
    h.close()
end

---------------------------------------------------------------- sound

-- Speakers: CEE Electric Speakers wired to this computer's signal pins, plus
-- any ordinary CC speaker. When the CEE addon is present its own sound events
-- (clunks, chatter, relays) are used; otherwise note-block tones.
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
    send = { cee = "computercraft_cee_addon:keyboard_space", notes = { { "hat", 14 } } },
    receive = { cee = "computercraft_cee_addon:random_com_sounds", volume = 0.6, notes = { { "bit", 14 }, { "bit", 18 } } },
    done = { cee = "computercraft_cee_addon:relay", notes = { { "pling", 19 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
}

-- Notes in one call play together as a chord.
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

---------------------------------------------------------------- tree

local function sortedChildren(dir)
    local ok, names = pcall(fs.list, dir)
    if not ok then return {}, {} end
    table.sort(names, function(a, b) return a:lower() < b:lower() end)
    local dirs, files = {}, {}
    for _, n in ipairs(names) do
        if fs.isDir(fs.combine(dir, n)) then dirs[#dirs + 1] = n else files[#files + 1] = n end
    end
    return dirs, files
end

local function refreshTree(keepPath)
    local path = keepPath or (S.tree[S.sel] and S.tree[S.sel].path)
    local nodes = {}
    local function walk(dir, depth)
        local dirs, files = sortedChildren(dir)
        for _, n in ipairs(dirs) do
            local p = fs.combine(dir, n)
            nodes[#nodes + 1] = { path = p, name = n, dir = true, depth = depth }
            if S.expanded[p] then walk(p, depth + 1) end
        end
        for _, n in ipairs(files) do
            nodes[#nodes + 1] = { path = fs.combine(dir, n), name = n, dir = false, depth = depth }
        end
    end
    walk(ROOT, 0)
    S.tree, S.sel = nodes, 0
    if path then
        for i, n in ipairs(nodes) do
            if n.path == path then S.sel = i break end
        end
    end
end

local function expandFolder(folder)
    local dir = folder
    while #dir > #ROOT do
        S.expanded[dir] = true
        dir = fs.getDir(dir)
    end
end

local function clampTreeScroll()
    S.treeScroll = math.max(0, math.min(S.treeScroll, #S.tree - L.listH))
end

local function scrollTreeToSel()
    if S.sel > 0 then
        if S.sel <= S.treeScroll then S.treeScroll = S.sel - 1
        elseif S.sel > S.treeScroll + L.listH then S.treeScroll = S.sel - L.listH end
    end
    clampTreeScroll()
end

local function selectedFolder()
    local n = S.tree[S.sel]
    if not n then return ROOT end
    if n.dir then return n.path end
    return fs.getDir(n.path)
end

local function collect(dir, prefix, out)
    local dirs, files = sortedChildren(dir)
    for _, n in ipairs(files) do
        out[#out + 1] = { name = prefix == "" and n or (prefix .. "/" .. n), path = fs.combine(dir, n) }
    end
    for _, n in ipairs(dirs) do
        collect(fs.combine(dir, n), prefix == "" and n or (prefix .. "/" .. n), out)
    end
end

---------------------------------------------------------------- drawing primitives

local function layout()
    W, H = native.getSize()
    buf.reposition(1, 1, W, H)
    if settings.sidebar then
        L.sideW = math.max(12, math.min(22, math.floor(W * 0.3)))
        L.edX = L.sideW + 2
        L.edW = W - L.sideW - 1
    else
        L.sideW, L.edX, L.edW = 0, 1, W
    end
    L.listY = 3
    L.listH = math.max(0, H - 4)
end

local function fill(x, y, w, h, bg)
    if w <= 0 or h <= 0 then return end
    buf.setBackgroundColour(bg)
    local s = (" "):rep(w)
    for row = y, y + h - 1 do
        buf.setCursorPos(x, row)
        buf.write(s)
    end
end

local function put(x, y, s, fg, bg)
    if bg then buf.setBackgroundColour(bg) end
    buf.setTextColour(fg)
    buf.setCursorPos(x, y)
    buf.write(s)
end

-- A row of navbar buttons. Returns the x after the last button.
local function drawButtonsRow(list, key, x)
    for _, b in ipairs(list) do
        local label = " " .. (b[key] or b.full) .. " "
        put(x, 1, label, C.paper, S.active == b.id and C.navyHi or C.navy)
        S.navHits[#S.navHits + 1] = { x1 = x, x2 = x + #label - 1, id = b.id }
        S.navPos[b.id] = x
        x = x + #label
    end
    return x
end

local function navWidth(list, key)
    local n = 0
    for _, b in ipairs(list) do n = n + #(b[key] or b.full) + 2 end
    return n
end

---------------------------------------------------------------- files screen

local NAV = {
    { id = "file", full = "File", short = "File" },
    { id = "save", full = "Save", short = "Save" },
    { id = "import", full = "Import", short = "Import" },
    { id = "export", full = "Export", short = "Export" },
    { id = "send", full = "Send", short = "Send" },
    { id = "claude", full = "Claude", short = "Claude" },
    { id = "options", full = "Options", short = "Opt" },
}

local function drawNav()
    fill(1, 1, W, 1, C.navy)
    S.navHits, S.navPos = {}, {}
    local avail = W - 3
    local list, key = NAV, "full"
    if navWidth(NAV, "full") > avail then key = "short" end
    if navWidth(NAV, "short") > avail then list, key = { { id = "menu", full = "Menu" } }, "full" end
    drawButtonsRow(list, key, 1)
    put(W - 2, 1, " \215 ", C.paper, S.active == "quit" and C.navyHi or C.navy)
    S.navHits[#S.navHits + 1] = { x1 = W - 2, x2 = W, id = "quit" }
end

local function drawSidebar()
    local sw = L.sideW
    put(1, 2, fit(" FILES", sw - 1), C.navy, C.creamDk)
    put(sw, 2, "\17", C.navy, C.creamDk)
    fill(1, 3, sw, H - 3, C.cream)
    for row = 1, L.listH do
        local i = S.treeScroll + row
        local n = S.tree[i]
        if not n then break end
        local y = L.listY + row - 1
        local selected = i == S.sel
        local isOpen = S.doc and S.doc.path == n.path
        local bg, fg = C.cream, C.ink
        if selected then
            if S.focus == "tree" then bg, fg = C.navy, C.paper else bg, fg = C.sky, C.ink end
        end
        local icon = n.dir and (S.expanded[n.path] and "\31" or "\16") or "\20"
        local iconFg = selected and fg or ((n.dir or isOpen) and C.navy or C.muted)
        local indent = (" "):rep(n.depth + 1)
        fill(1, y, sw, 1, bg)
        put(#indent + 1, y, icon, iconFg, bg)
        local name = n.name .. (n.dir and "/" or "") .. ((isOpen and S.doc.dirty) and "*" or "")
        put(#indent + 3, y, fit(name, sw - #indent - 2), fg, bg)
    end
    local free = fs.getFreeSpace(ROOT)
    local info = type(free) == "number" and (" " .. formatSize(free) .. " free") or " unlimited space"
    put(1, H - 1, fit(info, sw), C.muted, C.creamDk)
    fill(sw + 1, 2, 1, H - 2, C.sky)
end

local function editorGeom()
    local gw = math.max(3, #tostring(#S.doc.lines) + 1)
    return { gw = gw, tx = L.edX + gw, tw = math.max(1, L.edW - gw), ty = 3, th = math.max(1, H - 3) }
end

-- Every screen row of the document when wrapping: { ln, s, e, last }.
local function visualRows(d, w)
    local rows = {}
    for ln, line in ipairs(d.lines) do
        local starts = segments(line, w)
        for i, s in ipairs(starts) do
            local nextS = starts[i + 1]
            rows[#rows + 1] = { ln = ln, s = s, e = nextS and nextS - 1 or #line, last = nextS == nil }
        end
    end
    return rows
end

local function cursorRow(d, rows)
    for r, row in ipairs(rows) do
        if row.ln == d.cy and d.cx >= row.s and (row.last or d.cx <= row.e) then return r end
    end
    return 1
end

local function ensureCursorVisible()
    local d, g = S.doc, editorGeom()
    if settings.wrap then
        local r = cursorRow(d, visualRows(d, g.tw))
        if r - 1 < d.scrollY then d.scrollY = r - 1 end
        if r > d.scrollY + g.th then d.scrollY = r - g.th end
        d.scrollX = 0
        return
    end
    if d.cy - 1 < d.scrollY then d.scrollY = d.cy - 1 end
    if d.cy > d.scrollY + g.th then d.scrollY = d.cy - g.th end
    if d.cx - 1 < d.scrollX then d.scrollX = d.cx - 1 end
    if d.cx > d.scrollX + g.tw then d.scrollX = d.cx - g.tw end
end

local WELCOME = {
    { "Folio " .. VERSION, "navy" },
    { "" },
    { "Pick a file on the left, or use", "ink" },
    { "File > New to start one.", "ink" },
    { "" },
    { "Ctrl+S save     Ctrl+N new", "muted" },
    { "Ctrl+I import   Ctrl+E export", "muted" },
    { "Ctrl+P send     Ctrl+O options", "muted" },
    { "Ctrl+W wrap     Ctrl+L Claude", "muted" },
    { "F2 rename       Del delete", "muted" },
    { "Ctrl+B sidebar  Ctrl+Tab pane", "muted" },
    { "Right-click a file for more", "muted" },
}

local function drawEditor()
    local x, w, d = L.edX, L.edW, S.doc
    fill(x, 2, w, 1, C.creamLt)
    -- With the sidebar hidden, a handle at the start of the title bar brings it back.
    local hx = settings.sidebar and 0 or 1
    if hx == 1 then put(1, 2, "\16", C.navy, C.creamDk) end
    if not d then
        put(x + hx, 2, " No file open", C.muted, C.creamLt)
        fill(x, 3, w, H - 3, C.paper)
        for i, l in ipairs(WELCOME) do
            if 3 + i > H - 1 then break end
            put(x + 2, 3 + i, trim(l[1], w - 3), C[l[2] or "ink"], C.paper)
        end
        return
    end
    local pos = ("Ln %d, Col %d%s "):format(d.cy, d.cx, settings.wrap and " wrap" or "")
    local title = trim(" " .. d.name, w - #pos - 3 - hx)
    put(x + hx, 2, title, C.navy, C.creamLt)
    if d.dirty then put(x + hx + #title, 2, " *", C.danger, C.creamLt) end
    put(x + w - #pos, 2, pos, C.muted, C.creamLt)

    local g = editorGeom()
    local function gutter(y, ln, show)
        local num = show and tostring(ln) or ""
        put(x, y, (" "):rep(g.gw - 1 - #num) .. num .. " ", ln == d.cy and C.navy or C.rule, C.creamLt)
    end
    if settings.wrap then
        local rows = visualRows(d, g.tw)
        for i = 0, g.th - 1 do
            local row, y = rows[d.scrollY + i + 1], g.ty + i
            if row then
                gutter(y, row.ln, row.s == 1)
                local s = d.lines[row.ln]:sub(row.s, row.e):gsub("\t", " ")
                put(g.tx, y, s .. (" "):rep(g.tw - #s), C.ink, C.paper)
            else
                fill(x, y, g.gw, 1, C.creamLt)
                fill(g.tx, y, g.tw, 1, C.paper)
            end
        end
        return
    end
    for row = 0, g.th - 1 do
        local ln = d.scrollY + row + 1
        local y = g.ty + row
        if ln <= #d.lines then
            gutter(y, ln, true)
            local s = d.lines[ln]:sub(d.scrollX + 1, d.scrollX + g.tw):gsub("\t", " ")
            put(g.tx, y, s .. (" "):rep(g.tw - #s), C.ink, C.paper)
        else
            fill(x, y, g.gw, 1, C.creamLt)
            fill(g.tx, y, g.tw, 1, C.paper)
        end
    end
end

-- Screen position of the editor cursor, or nil when it is scrolled away.
local function editorCursor()
    local d, g = S.doc, editorGeom()
    local cx, cy
    if settings.wrap then
        local rows = visualRows(d, g.tw)
        local r = cursorRow(d, rows)
        cx, cy = g.tx + d.cx - rows[r].s, g.ty + r - 1 - d.scrollY
    else
        cx, cy = g.tx + d.cx - 1 - d.scrollX, g.ty + d.cy - 1 - d.scrollY
    end
    if cx >= g.tx and cx < g.tx + g.tw and cy >= g.ty and cy < g.ty + g.th then return cx, cy end
end

---------------------------------------------------------------- Claude screen

local CNAV = {
    { id = "c_chat", full = "Chat" },
    { id = "c_new", full = "New" },
    { id = "c_save", full = "Save" },
    { id = "c_load", full = "Load" },
    { id = "c_attach", full = "Attach" },
    { id = "c_keep", full = "Keep" },
    { id = "c_opt", full = "Opt" },
}

local VIA_NAME = { auto = "auto", claudecraft = "ClaudeCraft", api = "API key", code = "Claude Code" }

local function hasClaudeCraft()
    return type(claude) == "table" and type(claude.sendMessage) == "function"
end

local function viaLabel()
    local v = AI.via or settings.claudeVia
    local model
    if v == "claudecraft" and hasClaudeCraft() then
        local ok, m = pcall(claude.getModel)
        model = ok and m or nil
    elseif settings.claudeModel ~= "default" then
        model = settings.claudeModel
    end
    if model then model = model:gsub("^claude%-", "") end
    return (VIA_NAME[v] or v) .. (model and (" " .. model) or "")
end

local function drawClaudeNav()
    fill(1, 1, W, 1, C.navy)
    S.navHits, S.navPos = {}, {}
    local back = " Files "
    if navWidth(CNAV, "full") + #back + 1 > W then
        drawButtonsRow({ { id = "c_menu", full = "Menu" } }, "full", 1)
    else
        drawButtonsRow(CNAV, "full", 1)
    end
    put(W - #back + 1, 1, back, C.ink, S.active == "c_files" and C.navyHi or C.sky)
    S.navHits[#S.navHits + 1] = { x1 = W - #back + 1, x2 = W, id = "c_files" }
end

local function chatGeom()
    local attachRow = #AI.attach > 0
    local top, bottom = 3, H - 2 - (attachRow and 1 or 0)
    return { top = top, rows = math.max(1, bottom - top + 1), width = W - 2,
        attachY = attachRow and (H - 2) or nil, inputY = H - 1 }
end

-- Attached files show as one line instead of their full text.
local function collapseFiles(text)
    return (text:gsub('<file name="([^"]*)">\n(.-)\n</file>\n?', function(name, body)
        local n = select(2, body:gsub("\n", "")) + 1
        return "\1" .. name .. " (" .. n .. " line" .. (n == 1 and "" or "s") .. ")\n"
    end))
end

local function chatLines(width)
    local out = {}
    for _, m in ipairs(AI.msgs) do
        if m.role == "note" then
            for _, l in ipairs(wrap(m.text, width - 2)) do out[#out + 1] = { text = "! " .. l, fg = C.danger } end
            out[#out + 1] = { text = "" }
        else
            local user = m.role == "user"
            out[#out + 1] = { head = true, user = user }
            local body = user and collapseFiles(m.text) or m.text
            if m.partial and body == "" then
                out[#out + 1] = { text = "(thinking...)", fg = C.muted }
            else
                if m.partial then body = body .. "_" end
                for line in (body .. "\n"):gmatch("(.-)\n") do
                    if line:sub(1, 1) == "\1" then
                        out[#out + 1] = { text = "[+] " .. line:sub(2), fg = C.navy }
                    else
                        local starts = segments(line, width)
                        for i, s in ipairs(starts) do
                            out[#out + 1] = { text = line:sub(s, (starts[i + 1] or #line + 1) - 1) }
                        end
                    end
                end
            end
            out[#out + 1] = { text = "" }
        end
    end
    return out
end

local CHAT_HELP = {
    { "Chat with Claude", "navy" },
    { "" },
    { "Type below and press Enter.", "ink" },
    { "Attach  send a file along with your message", "muted" },
    { "Keep    save Claude's last reply as a file", "muted" },
    { "Save    store the chat in 'Claude chats'", "muted" },
    { "Load    continue a saved chat, or attach it", "muted" },
    { "Chat    rename, undo, open the transcript", "muted" },
    { "" },
    { "Ctrl+L back to Files   Ctrl+X stop a reply", "muted" },
}

local function drawClaude()
    drawClaudeNav()
    local g = chatGeom()
    local via = viaLabel() .. " "
    local title = " " .. (AI.title or "New chat")
    fill(1, 2, W, 1, C.creamLt)
    put(1, 2, trim(title, W - #via - 3), C.navy, C.creamLt)
    if AI.dirty and #AI.msgs > 0 then put(math.min(#title, W - #via - 3) + 1, 2, " *", C.danger, C.creamLt) end
    put(W - #via + 1, 2, via, C.muted, C.creamLt)

    fill(1, g.top, W, g.rows, C.paper)
    if #AI.msgs == 0 then
        for i, l in ipairs(CHAT_HELP) do
            if i > g.rows then break end
            put(3, g.top + i, trim(l[1], W - 4), C[l[2] or "ink"], C.paper)
        end
    else
        local lines = chatLines(g.width)
        local maxScroll = math.max(0, #lines - g.rows)
        AI.scroll = math.max(0, math.min(AI.scroll, maxScroll))
        local first = math.max(0, #lines - g.rows - AI.scroll)
        for i = 1, g.rows do
            local l, y = lines[first + i], g.top + i - 1
            if l and l.head then
                put(1, y, fit(l.user and " You" or " Claude", W), l.user and C.navy or C.navyHi, C.creamLt)
            elseif l then
                put(2, y, trim(l.text, W - 2), l.fg or C.ink, C.paper)
            end
        end
        if first > 0 then put(W, g.top, "\30", C.navy, C.paper) end
        if AI.scroll > 0 then put(W, g.top + g.rows - 1, "\31", C.navy, C.paper) end
    end

    if g.attachY then
        local names = {}
        for _, a in ipairs(AI.attach) do names[#names + 1] = a.name end
        put(1, g.attachY, fit(" + " .. table.concat(names, ", "), W), C.navy, C.creamDk)
    end

    local y = g.inputY
    AI.stopHit, AI.inputPos = nil, nil
    if AI.busy then
        put(1, y, fit(" Claude is replying...", W), C.muted, C.cream)
        put(W - 6, y, " Stop ", C.paper, C.danger)
        AI.stopHit = { x1 = W - 6, x2 = W - 1, y = y, id = "stop" }
    else
        local f, fx, fw = AI.input, 4, W - 4
        put(1, y, " > ", C.navy, C.cream)
        if f.cur - f.off > fw then f.off = f.cur - fw end
        if f.cur - f.off < 1 then f.off = f.cur - 1 end
        if f.text == "" then
            put(fx, y, fit("Message Claude...", fw + 1), C.rule, C.paper)
        else
            put(fx, y, fit(f.text:sub(f.off + 1, f.off + fw), fw + 1), C.ink, C.paper)
        end
        AI.inputPos = { fx + f.cur - 1 - f.off, y, fx, fw }
    end
end

---------------------------------------------------------------- frame

local function drawStatus()
    local bg, fg = C.sky, C.ink
    if S.statusKind == "err" then bg, fg = C.danger, C.paper
    elseif S.statusKind == "ok" then bg, fg = C.navy, C.paper end
    local right = " Folio "
    put(1, H, fit(" " .. S.status, W - #right), fg, bg)
    put(W - #right + 1, H, right, fg, bg)
end

local function drawAll()
    buf.setVisible(false)
    buf.setCursorBlink(false)
    if S.mode == "claude" then
        drawClaude()
    else
        drawNav()
        if settings.sidebar then drawSidebar() end
        drawEditor()
    end
    drawStatus()
end

local function present(cx, cy)
    if cx then
        buf.setCursorPos(cx, cy)
        buf.setTextColour(C.navy)
        buf.setCursorBlink(true)
    end
    buf.setVisible(true)
end

local function render()
    drawAll()
    if S.mode == "claude" then
        if AI.inputPos then return present(AI.inputPos[1], AI.inputPos[2]) end
    elseif S.focus == "editor" and S.doc then
        local cx, cy = editorCursor()
        if cx then return present(cx, cy) end
    end
    present()
end

-- S.ctrl is true only for a real Ctrl chord: AltGr arrives as Ctrl+RightAlt
-- on Windows and must keep typing characters like @ { } and the euro sign.
-- Claude stream events are handed to aiEvent wherever they arrive, so a reply
-- keeps streaming while a dialog is open.
local ctrlDown, altGrDown = false, false
local function nextEvent()
    local ev = { os.pullEvent() }
    local k = ev[2]
    if ev[1] == "key" or ev[1] == "key_up" then
        local down = ev[1] == "key"
        if k == keys.leftCtrl or k == keys.rightCtrl then ctrlDown = down
        elseif k == keys.rightAlt then altGrDown = down end
        S.ctrl = ctrlDown and not altGrDown
    elseif ev[1] == "term_resize" then
        layout()
    end
    aiEvent(ev)
    return ev
end

---------------------------------------------------------------- splash

-- 4x5 block letters; each pixel is two cells wide.
local BIG = {
    F = { "1111", "1000", "1110", "1000", "1000" },
    O = { "0110", "1001", "1001", "1001", "0110" },
    L = { "1000", "1000", "1000", "1000", "1111" },
    I = { "1110", "0100", "0100", "0100", "1110" },
}

local function drawBig(word, x, y, colour)
    for i = 1, #word do
        for r, bits in ipairs(BIG[word:sub(i, i)]) do
            for c = 1, #bits do
                if bits:sub(c, c) == "1" then fill(x + (i - 1) * 10 + (c - 1) * 2, y + r - 1, 2, 1, colour) end
            end
        end
    end
end

local function centre(y, s, fg, bg)
    put(math.max(1, math.floor((W - #s) / 2) + 1), y, s, fg, bg)
end

local JINGLE = { { 0.05, 18 }, { 0.25, 18 }, { 0.50, 11 } }   -- beep, beep, boop (seconds, pitch)

local function splash(steps)
    local top = math.max(1, math.floor((H - 17) / 2) + 1)
    local barW = math.min(31, W - 8)
    local barX = math.floor((W - barW) / 2) + 1
    local p, t, step, note, label = 0, 0, 1, 1, steps[1][2]
    local timer = os.startTimer(0.05)
    while true do
        buf.setVisible(false)
        buf.setCursorBlink(false)
        fill(1, 1, W, H, C.creamLt)
        drawBig("FOLIO", 3, top + 2, C.creamDk)
        drawBig("FOLIO", 2, top + 1, C.navy)
        centre(top + 7, "Writing Tomorrow", C.navyHi, C.creamLt)
        centre(top + 8, "version " .. VERSION, C.muted, C.creamLt)
        fill(barX, top + 10, barW, 1, C.creamDk)
        fill(barX, top + 10, math.floor(barW * p + 0.5), 1, C.navy)
        centre(top + 11, label, C.muted, C.creamLt)
        centre(top + 14, "Chat powered by Claude, made by Anthropic", C.ink, C.creamLt)
        centre(top + 15, "Built with Claude Code", C.muted, C.creamLt)
        buf.setVisible(true)
        if p >= 1 then break end

        local ev = nextEvent()
        if ev[1] == "timer" and ev[2] == timer then
            t = t + 0.05
            while JINGLE[note] and JINGLE[note][1] <= t do
                if settings.sound then playNotes({ { "bit", JINGLE[note][2] } }, 1) end
                note = note + 1
            end
            -- A short stall past halfway makes the fake bar feel like work.
            p = math.min(1, p + ((p > 0.55 and p < 0.68) and 0.006 or 0.024))
            while steps[step + 1] and p >= steps[step + 1][1] do
                step = step + 1
                label = steps[step][3] and steps[step][3]() or steps[step][2]
            end
            timer = os.startTimer(0.05)
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            p, label = 1, "Ready!"
        end
    end
    local hold = os.startTimer(0.3)
    repeat local ev = nextEvent() until ev[1] == "timer" and ev[2] == hold
end

---------------------------------------------------------------- dialogs

local BTN = {
    primary = { C.paper, C.navy },
    plain = { C.ink, C.creamDk },
    danger = { C.paper, C.danger },
}

local function box(w, h, title)
    w, h = math.min(w, W - 2), math.min(h, H - 2)
    local x = math.floor((W - w) / 2) + 1
    local y = math.floor((H - h) / 2) + 1
    fill(x + 1, y + 1, w, h, C.rule)
    fill(x, y, w, h, C.creamLt)
    put(x, y, fit(" " .. title, w), C.paper, C.navy)
    return x, y, w, h
end

local function drawButtons(buttons, xRight, y, focused)
    local labels, total = {}, 0
    for i, b in ipairs(buttons) do
        labels[i] = (i == focused) and ("[" .. b[1] .. "]") or (" " .. b[1] .. " ")
        total = total + #labels[i] + (i > 1 and 1 or 0)
    end
    local x = xRight - total + 1
    local hits = {}
    for i, b in ipairs(buttons) do
        local style = BTN[b[2] or "plain"]
        put(x, y, labels[i], style[1], style[2])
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

-- Message box. Returns the index of the chosen button.
local function ask(title, message, buttons, default)
    buttons = buttons or { { "OK", "primary" } }
    local w = math.min(W - 4, 42)
    local lines = wrap(message, w - 4)
    while #lines > H - 8 do table.remove(lines) end
    local h = #lines + 5
    local focus = default or 1
    while true do
        drawAll()
        local x, y, bw, bh = box(w, h, title)
        for i, l in ipairs(lines) do put(x + 2, y + 1 + i, l, C.ink, C.creamLt) end
        local hits = drawButtons(buttons, x + bw - 3, y + bh - 2, focus)
        present()
        local ev = nextEvent()
        if ev[1] == "mouse_click" then
            local i = hitTest(hits, ev[3], ev[4])
            if i then return i end
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter or k == keys.space then return focus
            elseif k == keys.left then focus = math.max(1, focus - 1)
            elseif k == keys.right or k == keys.tab then focus = focus % #buttons + 1 end
        end
    end
end

local function fail(title, msg)
    setStatus(msg, "err")
    ask(title, msg)
end

local function fieldKey(f, k)
    if k == keys.backspace then
        if f.cur > 1 then f.text = f.text:sub(1, f.cur - 2) .. f.text:sub(f.cur); f.cur = f.cur - 1 end
    elseif k == keys.delete then f.text = f.text:sub(1, f.cur - 1) .. f.text:sub(f.cur + 1)
    elseif k == keys.left then f.cur = math.max(1, f.cur - 1)
    elseif k == keys.right then f.cur = math.min(#f.text + 1, f.cur + 1)
    elseif k == keys.home then f.cur = 1
    elseif k == keys["end"] then f.cur = #f.text + 1 end
end

local function fieldInsert(f, s)
    s = s:gsub("[\r\n]", "")
    f.text = f.text:sub(1, f.cur - 1) .. s .. f.text:sub(f.cur)
    f.cur = f.cur + #s
end

local function cycle(f, dir)
    local idx = 1
    for i, c in ipairs(f.choices) do if c == f.text then idx = i end end
    f.text = f.choices[(idx - 1 + dir) % #f.choices + 1]
end

-- Multi-field form. Returns (buttonIndex, { [key] = text }).
-- Tab/Up/Down move between fields and buttons; Enter on a field = first button.
local function form(title, fields, buttons, opts)
    opts = opts or {}
    local w = math.min(W - 2, opts.width or 46)
    local labelW = 0
    for _, f in ipairs(fields) do labelW = math.max(labelW, #(f.label or "")) end
    if labelW > 0 then labelW = labelW + 1 end
    local msg = opts.message and wrap(opts.message, w - 4) or {}
    local hint = opts.hint and wrap(opts.hint, w - 4) or {}
    for _, f in ipairs(fields) do
        f.text = f.value or ""
        f.cur, f.off = #f.text + 1, 0
    end
    local h = 5 + #fields + #msg + (#msg > 0 and 1 or 0) + #hint + (#hint > 0 and 1 or 0)
    local total = #fields + #buttons
    local focus = 1

    local function finish(b)
        local out = {}
        for i, f in ipairs(fields) do out[f.key or i] = f.text end
        return b, out
    end

    while true do
        drawAll()
        local x, y, bw, bh = box(w, h, title)
        local row = y + 2
        for _, l in ipairs(msg) do put(x + 2, row, l, C.ink, C.creamLt); row = row + 1 end
        if #msg > 0 then row = row + 1 end
        local fx, fw = x + 2 + labelW, bw - 4 - labelW
        local rows, cursor = {}, nil
        for i, f in ipairs(fields) do
            local focused = i == focus
            local bg = focused and C.paper or C.cream
            if labelW > 0 then put(x + 2, row, f.label, focused and C.navy or C.muted, C.creamLt) end
            if f.kind == "toggle" then
                put(fx, row, fit("\17 " .. f.text .. " \16", fw), C.navy, bg)
            else
                if f.cur - f.off > fw then f.off = f.cur - fw end
                if f.cur - f.off < 1 then f.off = f.cur - 1 end
                if f.text == "" and not focused and f.placeholder then
                    put(fx, row, fit(f.placeholder, fw), C.muted, bg)
                else
                    local shown = f.mask and ("*"):rep(#f.text) or f.text
                    put(fx, row, fit(shown:sub(f.off + 1, f.off + fw), fw), C.ink, bg)
                end
                if focused then cursor = { fx + f.cur - 1 - f.off, row } end
            end
            rows[i] = row
            row = row + 1
        end
        row = row + 1
        for _, l in ipairs(hint) do put(x + 2, row, l, C.muted, C.creamLt); row = row + 1 end
        local hits = drawButtons(buttons, x + bw - 3, y + bh - 2, focus - #fields)
        if cursor then present(cursor[1], cursor[2]) else present() end

        local ev = nextEvent()
        local e, f = ev[1], fields[focus]
        if e == "mouse_click" then
            local b = hitTest(hits, ev[3], ev[4])
            if b then return finish(b) end
            for i, r in pairs(rows) do
                if ev[4] == r and ev[3] >= fx and ev[3] < fx + fw then
                    focus = i
                    local fi = fields[i]
                    if fi.kind == "toggle" then cycle(fi, 1)
                    else fi.cur = math.min(#fi.text + 1, fi.off + ev[3] - fx + 1) end
                end
            end
        elseif e == "key" then
            local k = ev[2]
            if k == keys.tab or k == keys.down then focus = focus % total + 1
            elseif k == keys.up then focus = (focus - 2) % total + 1
            elseif k == keys.enter or k == keys.numPadEnter then
                return finish(focus > #fields and focus - #fields or 1)
            elseif focus > #fields then
                if k == keys.left then focus = math.max(#fields + 1, focus - 1)
                elseif k == keys.right then focus = math.min(total, focus + 1) end
            elseif f.kind == "toggle" then
                if k == keys.left then cycle(f, -1)
                elseif k == keys.right or k == keys.space then cycle(f, 1) end
            else
                fieldKey(f, k)
            end
        elseif (e == "paste" or (e == "char" and not S.ctrl)) and f and f.kind ~= "toggle" then
            fieldInsert(f, ev[2])
        end
    end
end

local function prompt(title, message, value)
    local b, vals = form(title, { { key = "v", value = value } },
        { { "OK", "primary" }, { "Cancel" } }, { message = message, width = 40 })
    if b == 1 then return trimSpaces(vals.v) end
end

-- Scrollable list. Items are strings or { label = , fg = }. Returns index or nil.
-- Backspace cancels.
local function pick(title, items, opts)
    opts = opts or {}
    local w = math.min(W - 2, opts.width or 40)
    local listH = math.max(3, math.min(#items, H - 7))
    local h = listH + 5
    local cur, scroll = 1, 0
    while true do
        if cur <= scroll then scroll = cur - 1 elseif cur > scroll + listH then scroll = cur - listH end
        drawAll()
        local x, y, bw, bh = box(w, h, title)
        if opts.subtitle then put(x + 2, y + 1, tail(opts.subtitle, bw - 4), C.muted, C.creamLt) end
        local lx, lw = x + 2, bw - 4
        for row = 1, listH do
            local i = scroll + row
            local it = items[i]
            if it then
                local label = type(it) == "table" and it.label or it
                local itemFg = type(it) == "table" and it.fg or C.ink
                local sel = i == cur
                put(lx, y + 1 + row, fit(" " .. label, lw), sel and C.paper or itemFg, sel and C.navy or C.paper)
            else
                fill(lx, y + 1 + row, lw, 1, C.paper)
            end
        end
        if scroll > 0 then put(x + bw - 2, y + 2, "\30", C.navy, C.creamLt) end
        if scroll + listH < #items then put(x + bw - 2, y + 1 + listH, "\31", C.navy, C.creamLt) end
        local hits = drawButtons({ { "Cancel" } }, x + bw - 3, y + bh - 2)
        present()

        local ev = nextEvent()
        local e = ev[1]
        if e == "mouse_click" then
            if hitTest(hits, ev[3], ev[4]) then return nil end
            local row = ev[4] - (y + 1)
            if row >= 1 and row <= listH and ev[3] >= lx and ev[3] < lx + lw and items[scroll + row] then
                return scroll + row
            end
        elseif e == "mouse_scroll" then
            scroll = math.max(0, math.min(#items - listH, scroll + ev[2]))
            cur = math.max(scroll + 1, math.min(scroll + listH, cur))
        elseif e == "key" then
            local k = ev[2]
            if k == keys.up then cur = math.max(1, cur - 1)
            elseif k == keys.down then cur = math.min(#items, cur + 1)
            elseif k == keys.pageUp then cur = math.max(1, cur - listH)
            elseif k == keys.pageDown then cur = math.min(#items, cur + listH)
            elseif k == keys.home then cur = 1
            elseif k == keys["end"] then cur = #items
            elseif (k == keys.enter or k == keys.numPadEnter) and items[cur] then return cur
            elseif k == keys.backspace then return nil end
        end
    end
end

-- Menu hanging from a navbar button. Items are { label, hint }. Returns index or nil.
local function dropdown(x, items)
    local w = 0
    for _, it in ipairs(items) do w = math.max(w, #it[1] + (it[2] and #it[2] + 3 or 0)) end
    w = w + 2
    x = math.max(1, math.min(x, W - w + 1))
    local y, cur = 2, 1
    while true do
        drawAll()
        fill(x + 1, y + 1, w, #items, C.rule)
        for i, it in ipairs(items) do
            local sel = i == cur
            local fg, bg = sel and C.paper or C.ink, sel and C.navy or C.creamLt
            local hint = it[2] or ""
            put(x, y + i - 1, fit(" " .. it[1], w - #hint - 1) .. hint .. " ", fg, bg)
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
            elseif k == keys.backspace then return nil end
        end
    end
end

---------------------------------------------------------------- documents

local function openDoc(path)
    local data, err = readFile(path)
    if not data then return fail("Open", tostring(err)) end
    local lines, eol = splitLines(data)
    S.doc = {
        path = path, name = fs.getName(path), lines = lines, eol = eol,
        cx = 1, cy = 1, wantX = 1, scrollX = 0, scrollY = 0, dirty = false,
    }
    S.focus = "editor"
    setStatus("Opened " .. S.doc.name .. " (" .. formatSize(#data) .. ")")
end

local function saveDoc()
    local d = S.doc
    if not d then setStatus("No file open", "err") return false end
    local data = docText(d)
    local ok, err = writeFile(d.path, data)
    if not ok then fail("Save failed", tostring(err)) return false end
    d.dirty = false
    refreshTree()
    setStatus("Saved " .. d.name .. " (" .. formatSize(#data) .. ")", "ok")
    return true
end

-- True when it's fine to replace/close the open document.
local function ensureSaved()
    if not (S.doc and S.doc.dirty) then return true end
    local r = ask("Unsaved changes", S.doc.name .. " has unsaved changes.",
        { { "Save", "primary" }, { "Discard", "danger" }, { "Cancel" } })
    if r == 1 then return saveDoc() end
    return r == 2
end

local function insertText(s)
    local d = S.doc
    local line = d.lines[d.cy]
    d.lines[d.cy] = line:sub(1, d.cx - 1) .. s .. line:sub(d.cx)
    d.cx = d.cx + #s
    d.wantX, d.wantV = d.cx, nil
    d.dirty = true
    ensureCursorVisible()
end

-- Up/down/page moves by screen rows when wrapping.
local function moveVertical(d, step)
    if not settings.wrap then
        d.cy = math.max(1, math.min(#d.lines, d.cy + step))
        d.cx = math.min(d.wantX, #d.lines[d.cy] + 1)
        return
    end
    local rows = visualRows(d, editorGeom().tw)
    local r = cursorRow(d, rows)
    local vcol = d.wantV or (d.cx - rows[r].s)
    local row = rows[math.max(1, math.min(#rows, r + step))]
    d.cy = row.ln
    local maxCx = row.last and #d.lines[row.ln] + 1 or row.e
    d.cx = math.min(row.s + vcol, maxCx)
    d.wantV = vcol
end

local function editorKey(k)
    local d = S.doc
    local line = d.lines[d.cy]
    local vertical = k == keys.up or k == keys.down or k == keys.pageUp or k == keys.pageDown
    if not vertical then d.wantV = nil end
    if k == keys.left then
        if d.cx > 1 then d.cx = d.cx - 1
        elseif d.cy > 1 then d.cy = d.cy - 1; d.cx = #d.lines[d.cy] + 1 end
        d.wantX = d.cx
    elseif k == keys.right then
        if d.cx <= #line then d.cx = d.cx + 1
        elseif d.cy < #d.lines then d.cy = d.cy + 1; d.cx = 1 end
        d.wantX = d.cx
    elseif vertical then
        local page = editorGeom().th
        local step = (k == keys.up and -1) or (k == keys.down and 1) or (k == keys.pageUp and -page) or page
        moveVertical(d, step)
    elseif k == keys.home then d.cx = 1; d.wantX = 1
    elseif k == keys["end"] then d.cx = #line + 1; d.wantX = d.cx
    elseif k == keys.enter or k == keys.numPadEnter then
        local indent = line:sub(1, d.cx - 1):match("^[ \t]*")
        d.lines[d.cy] = line:sub(1, d.cx - 1)
        table.insert(d.lines, d.cy + 1, indent .. line:sub(d.cx))
        d.cy, d.cx = d.cy + 1, #indent + 1
        d.wantX, d.dirty = d.cx, true
    elseif k == keys.backspace then
        if d.cx > 1 then
            d.lines[d.cy] = line:sub(1, d.cx - 2) .. line:sub(d.cx)
            d.cx, d.dirty = d.cx - 1, true
        elseif d.cy > 1 then
            local prev = d.lines[d.cy - 1]
            d.lines[d.cy - 1] = prev .. line
            table.remove(d.lines, d.cy)
            d.cy, d.cx, d.dirty = d.cy - 1, #prev + 1, true
        end
        d.wantX = d.cx
    elseif k == keys.delete then
        if d.cx <= #line then
            d.lines[d.cy] = line:sub(1, d.cx - 1) .. line:sub(d.cx + 1)
            d.dirty = true
        elseif d.cy < #d.lines then
            d.lines[d.cy] = line .. d.lines[d.cy + 1]
            table.remove(d.lines, d.cy + 1)
            d.dirty = true
        end
    elseif k == keys.tab then
        return insertText("  ")
    else
        return
    end
    ensureCursorVisible()
end

local function placeCursor(x, y)
    local d = S.doc
    if not d then return end
    local g = editorGeom()
    if y < g.ty or y >= g.ty + g.th then return end
    d.wantV = nil
    if settings.wrap then
        local rows = visualRows(d, g.tw)
        local row = rows[d.scrollY + y - g.ty + 1] or rows[#rows]
        d.cy = row.ln
        local maxCx = row.last and #d.lines[row.ln] + 1 or row.e
        d.cx = math.max(row.s, math.min(maxCx, row.s + x - g.tx))
    else
        d.cy = math.max(1, math.min(#d.lines, d.scrollY + y - g.ty + 1))
        d.cx = math.max(1, math.min(#d.lines[d.cy] + 1, d.scrollX + x - g.tx + 1))
    end
    d.wantX = d.cx
end

---------------------------------------------------------------- HTTP

local function friendly(err)
    err = tostring(err or "unknown error")
    if err:find("not permitted", 1, true) then
        return err .. ". CC:Tweaked blocks this address: add an allow rule for 127.0.0.0/8 above the $private rule in computercraft-server.toml."
    elseif err:find("connect", 1, true) or err:find("Timed out", 1, true) then
        return err .. ". Is folio_bridge.py (or your app) running on the PC?"
    end
    return err
end

local function clientHeaders(headers, token)
    headers = headers or {}
    headers["X-Folio-Client"] = "folio/" .. VERSION
    token = token or settings.token
    if token ~= "" then headers["X-Folio-Token"] = token end
    return headers
end

-- Blocking request: it consumes every other event while it waits, so it must
-- never run while a Claude reply is streaming (see NETWORK in run()).
local function request(method, url, body, headers, token)
    if not http then return nil, "The http API is disabled in computercraft-server.toml." end
    local opts = { url = url, method = method, headers = clientHeaders(headers, token), timeout = 15 }
    local resp, err, failed
    if body then
        opts.body = body
        resp, err, failed = http.post(opts)
    else
        resp, err, failed = http.get(opts)
    end
    local r = resp or failed
    if not r then return nil, friendly(err) end
    local out = { code = r.getResponseCode(), body = r.readAll() or "" }
    r.close()
    return out
end

local function bridgeURL(route, params, base)
    base = (base or settings.bridge):gsub("/+$", "")
    local parts = {}
    for k, v in pairs(params or {}) do parts[#parts + 1] = k .. "=" .. textutils.urlEncode(tostring(v)) end
    table.sort(parts)
    return base .. route .. (#parts > 0 and ("?" .. table.concat(parts, "&")) or "")
end

local function busy(msg)
    setStatus(msg)
    render()
end

local function jsonError(body, code)
    local data = textutils.unserializeJSON(body)
    if type(data) == "table" and data.error then return (toCC(tostring(data.error))) end
    return "HTTP " .. code
end

-- Returns (data, err, httpCode). Strings inside data are still UTF-8.
local function bridgeJSON(method, route, params, body, base, token)
    local headers = body and { ["Content-Type"] = "application/json" } or nil
    local r, err = request(method, bridgeURL(route, params, base), body, headers, token)
    if not r then return nil, err end
    if r.code >= 400 then return nil, jsonError(r.body, r.code), r.code end
    local data = textutils.unserializeJSON(r.body)
    if type(data) ~= "table" then
        return nil, "The bridge sent an unexpected reply. Is the Bridge URL right?"
    end
    return data, nil, r.code
end

local function bridgeFile(path)
    local r, err = request("GET", bridgeURL("/file", { path = path }))
    if not r then return nil, err end
    if r.code >= 400 then return nil, jsonError(r.body, r.code) end
    return r.body
end

---------------------------------------------------------------- file actions

actions.save = function() saveDoc() end

actions.new = function()
    local folder = selectedFolder()
    local i = pick("New in /" .. displayPath(folder), { "\20 Text file", "\16 Folder" }, { width = 34 })
    if not i then return end
    local isDir = i == 2
    local name = prompt(isDir and "New folder" or "New file", "Name:",
        uniqueName(folder, isDir and "New folder" or "untitled.txt"))
    if not name then return end
    local ok, why = validName(name)
    if not ok then return fail("New", why) end
    local path = fs.combine(folder, name)
    if fs.exists(path) then return fail("New", name .. " already exists here.") end
    if isDir then
        fs.makeDir(path)
    else
        local wok, err = writeFile(path, "")
        if not wok then return fail("New", tostring(err)) end
    end
    expandFolder(folder)
    refreshTree(path)
    scrollTreeToSel()
    setStatus("Created " .. name, "ok")
    if not isDir and ensureSaved() then openDoc(path) end
end

actions.rename = function()
    local node = S.tree[S.sel]
    if not node then return setStatus("Select a file or folder to rename", "err") end
    local name = prompt("Rename", "New name for " .. node.name .. (node.dir and "/" or ""), node.name)
    if not name or name == node.name then return end
    local ok, why = validName(name)
    if not ok then return fail("Rename", why) end
    local dest = fs.combine(fs.getDir(node.path), name)
    if dest:lower() == node.path:lower() then
        -- Case-only rename: the PC's filesystem may be case-insensitive.
        local tmp = node.path .. ".~rename"
        fs.move(node.path, tmp)
        fs.move(tmp, dest)
    elseif fs.exists(dest) then
        return fail("Rename", name .. " already exists here.")
    else
        fs.move(node.path, dest)
    end
    local function remap(p)
        if isInside(p, node.path) then return dest .. p:sub(#node.path + 1) end
        return p
    end
    local expanded = {}
    for p, v in pairs(S.expanded) do expanded[remap(p)] = v end
    S.expanded = expanded
    if S.doc then
        S.doc.path = remap(S.doc.path)
        S.doc.name = fs.getName(S.doc.path)
    end
    if AI.path then AI.path = remap(AI.path) end
    refreshTree(dest)
    scrollTreeToSel()
    setStatus("Renamed to " .. name, "ok")
end

actions.delete = function()
    local node = S.tree[S.sel]
    if not node then return setStatus("Select a file or folder to delete", "err") end
    local msg = node.dir and ("Delete the folder " .. node.name .. "/ and everything in it?")
        or ("Delete " .. node.name .. "?")
    if ask("Delete", msg .. " This can't be undone.", { { "Delete", "danger" }, { "Cancel" } }, 2) ~= 1 then return end
    fs.delete(node.path)
    if S.doc and isInside(S.doc.path, node.path) then
        S.doc = nil
        S.focus = "tree"
    end
    if AI.path and isInside(AI.path, node.path) then AI.path = nil end
    for p in pairs(S.expanded) do
        if isInside(p, node.path) then S.expanded[p] = nil end
    end
    local keep = S.sel
    refreshTree()
    S.sel = math.min(keep, #S.tree)
    scrollTreeToSel()
    setStatus("Deleted " .. node.name, "ok")
end

actions.wrap = function()
    settings.wrap = not settings.wrap
    saveSettings()
    if S.doc then
        S.doc.scrollX, S.doc.scrollY, S.doc.wantV = 0, 0, nil
        ensureCursorVisible()
    end
    setStatus("Line wrap " .. (settings.wrap and "on" or "off"), "ok")
end

actions.sidebar = function()
    settings.sidebar = not settings.sidebar
    saveSettings()
    layout()
    if not settings.sidebar and S.doc then S.focus = "editor" end
    if S.doc then S.doc.scrollX = 0; ensureCursorVisible() end
    scrollTreeToSel()
    setStatus(settings.sidebar and "Sidebar shown" or "Sidebar hidden - Ctrl+B or the \16 button brings it back")
end

actions.file = function()
    local ids = { "new", "save", "rename", "delete", "wrap", "sidebar" }
    local items = {
        { "New file or folder", "Ctrl+N" },
        { "Save", "Ctrl+S" },
        { "Rename", "F2" },
        { "Delete", "Del" },
        { "Line wrap: " .. (settings.wrap and "on" or "off"), "Ctrl+W" },
        { "Sidebar: " .. (settings.sidebar and "shown" or "hidden"), "Ctrl+B" },
    }
    local i = dropdown(S.navPos.file or 1, items)
    if i then run(ids[i]) end
end

local function importFiles(files, target)
    local existing = 0
    for _, f in ipairs(files) do
        if fs.exists(fs.combine(target, f.ccName)) then existing = existing + 1 end
    end
    local overwrite = true
    if existing > 0 then
        local msg = (#files == 1) and (files[1].ccName .. " already exists in /" .. displayPath(target) .. ".")
            or (existing .. " of " .. #files .. " files already exist in /" .. displayPath(target) .. ".")
        local r = ask("Import", msg, { { "Replace", "danger" }, { "Skip existing" }, { "Cancel" } }, 2)
        if r == 3 then return end
        overwrite = r == 1
    end
    local done, lostTotal, last = 0, 0, nil
    for n, f in ipairs(files) do
        local dest = fs.combine(target, f.ccName)
        if overwrite or not fs.exists(dest) then
            busy(("Importing %d/%d: %s"):format(n, #files, f.ccName))
            local data, err = bridgeFile(f.path)
            if not data then return fail("Import", f.ccName .. ": " .. err) end
            local text, lost = toCC(data)
            lostTotal = lostTotal + lost
            local ok, werr = writeFile(dest, text)
            if not ok then return fail("Import", f.ccName .. ": " .. tostring(werr)) end
            done, last = done + 1, dest
            if S.doc and S.doc.path == dest then
                S.doc = nil
                openDoc(dest)
            end
        end
    end
    expandFolder(target)
    refreshTree(last)
    scrollTreeToSel()
    if #files == 1 and last and not (S.doc and S.doc.path == last) and ensureSaved() then
        openDoc(last)
    end
    local msg = ("Imported %d file%s into /%s"):format(done, done == 1 and "" or "s", displayPath(target))
    if lostTotal > 0 then
        msg = msg .. (" - %d character%s can't be shown here and became ?"):format(lostTotal, lostTotal == 1 and "" or "s")
    end
    setStatus(msg, lostTotal > 0 and "err" or "ok")
end

actions.import = function()
    local target = selectedFolder()
    -- dir holds a PC path in UTF-8, exactly as the bridge reported it.
    local dir = settings.importDir ~= "" and toPC(settings.importDir) or nil
    while true do
        busy("Listing PC folder...")
        local data, err = bridgeJSON("GET", "/list", { dir = dir, use = "import" })
        if not data then return fail("Import", err) end
        local folders, files = data.folders or {}, data.files or {}
        for _, f in ipairs(files) do f.ccName = (toCC(f.name)) end
        local items, map = {}, {}
        local function add(label, entry, fg)
            items[#items + 1] = { label = label, fg = fg }
            map[#items] = entry
        end
        if #files > 1 then add("\25 Import all " .. #files .. " files", { all = true }, C.navy) end
        if data.parent then add("\24 ..", { dir = data.parent }, C.muted) end
        for _, f in ipairs(folders) do add("\16 " .. toCC(f.name) .. "/", { dir = f.path }, C.navy) end
        for _, f in ipairs(files) do add("\20 " .. f.ccName .. "  " .. formatSize(f.size or 0), { file = f }) end
        if #items == 0 then add("(no text files here)", { none = true }, C.muted) end
        setStatus("Importing into /" .. displayPath(target))
        local i = pick("Import into /" .. displayPath(target), items, { subtitle = (toCC(data.dir or "")), width = 46 })
        if not i then return setStatus("Import cancelled") end
        local e = map[i]
        if e.dir then dir = e.dir
        elseif e.all then return importFiles(files, target)
        elseif e.file then return importFiles({ e.file }, target) end
    end
end

actions.export = function()
    local node = S.tree[S.sel]
    local choices = {}
    if S.doc then choices[#choices + 1] = { label = "This file: " .. S.doc.name, kind = "doc" } end
    if node and not node.dir and not (S.doc and S.doc.path == node.path) then
        choices[#choices + 1] = { label = "Selected file: " .. node.name, kind = "file", path = node.path }
    end
    if node and node.dir then
        choices[#choices + 1] = { label = "Folder: " .. node.name .. "/", kind = "folder", path = node.path }
    end
    choices[#choices + 1] = { label = "Everything", kind = "all" }
    local exportDir = settings.exportDir ~= "" and toPC(settings.exportDir) or nil
    local i = pick("Export to PC", choices, { subtitle = settings.exportDir ~= "" and settings.exportDir or "(the bridge's export folder)", width = 42 })
    if not i then return end
    local c = choices[i]

    local jobs = {}
    if c.kind == "doc" then jobs = { { name = S.doc.name, path = S.doc.path } }
    elseif c.kind == "file" then jobs = { { name = fs.getName(c.path), path = c.path } }
    elseif c.kind == "folder" then collect(c.path, fs.getName(c.path), jobs)
    else collect(ROOT, "", jobs) end
    if #jobs == 0 then return setStatus("Nothing to export", "err") end

    local function upload(job, overwrite)
        -- The open document is exported as shown, even if unsaved.
        local data = (S.doc and S.doc.path == job.path) and docText(S.doc) or readFile(job.path)
        if not data then return nil, "could not read " .. job.path end
        return bridgeJSON("PUT", "/file",
            { dir = exportDir, use = "export", name = toPC(job.name), overwrite = overwrite and "1" or nil }, toPC(data))
    end

    local sent, conflicts, where = 0, {}, nil
    for n, job in ipairs(jobs) do
        busy(("Exporting %d/%d: %s"):format(n, #jobs, job.name))
        local res, err, code = upload(job, false)
        if res then sent, where = sent + 1, res.dir
        elseif code == 409 then conflicts[#conflicts + 1] = job
        else return fail("Export", job.name .. ": " .. err) end
    end
    if #conflicts > 0 then
        local msg = (#conflicts == 1 and (conflicts[1].name .. " already exists") or (#conflicts .. " files already exist"))
            .. " in the PC's export folder."
        if ask("Export", msg, { { "Replace", "danger" }, { "Keep PC copies" } }, 2) == 1 then
            for _, job in ipairs(conflicts) do
                busy("Replacing " .. job.name)
                local res, err = upload(job, true)
                if not res then return fail("Export", job.name .. ": " .. err) end
                sent, where = sent + 1, res.dir
            end
        end
    end
    setStatus(("Exported %d file%s%s"):format(sent, sent == 1 and "" or "s",
        where and (" to " .. tail((toCC(where)), 24)) or ""), "ok")
end

actions.send = function()
    local path, data
    if S.doc then
        path, data = S.doc.path, docText(S.doc)
    else
        local node = S.tree[S.sel]
        if node and not node.dir then path, data = node.path, readFile(node.path) end
    end
    if not data then return setStatus("Open or select a file to send", "err") end
    local name, shown = fs.getName(path), "/" .. displayPath(path)
    local headers = {
        ["X-Folio-Name"] = textutils.urlEncode(toPC(name)),
        ["X-Folio-Path"] = textutils.urlEncode(toPC(shown)),
        ["X-Folio-Computer"] = tostring(os.getComputerID()),
    }
    local body
    if settings.sendFormat == "json" then
        headers["Content-Type"] = "application/json"
        body = toJSON({
            name = toPC(name), path = toPC(shown), content = toPC(data),
            computerId = os.getComputerID(), computerLabel = os.getComputerLabel(),
            sentAt = os.epoch("utc"),
        })
    else
        headers["Content-Type"] = "text/plain; charset=utf-8"
        body = toPC(data)
    end
    busy("Sending " .. name .. "...")
    local r, err = request("POST", settings.sendUrl, body, headers)
    if not r then return fail("Send failed", err) end
    local reply = textutils.unserializeJSON(r.body)
    local detail
    if type(reply) == "table" and reply.saved then
        detail = "Saved on the PC as " .. shortPath((toCC(reply.saved)))
    else
        detail = (toCC(r.body)):gsub("%s+", " "):sub(1, 160)
    end
    local good = r.code < 400
    setStatus(("Sent %s: HTTP %d"):format(name, r.code), good and "ok" or "err")
    ask(good and "Sent" or "Send failed", ("%s -> %s\nHTTP %d%s"):format(name, settings.sendUrl, r.code,
        detail ~= "" and ("\n\n" .. detail) or ""))
end

local function testBridge(base, token)
    busy("Testing bridge...")
    local data, err = bridgeJSON("GET", "/ping", nil, nil, base, token)
    if not data then return fail("Bridge test", err) end
    local roots = {}
    for i, r in ipairs(data.roots or {}) do roots[i] = shortPath((toCC(r))) end
    local lines = {
        "Connected to Folio Bridge " .. tostring(data.version) .. ".",
        data.auth == false and "Token REJECTED - check the Token field." or "Token OK.",
        "",
        "Import: " .. shortPath((toCC(data.import_dir or "?"))),
        "Export: " .. shortPath((toCC(data.export_dir or "?"))),
        "Allowed: " .. table.concat(roots, " ; "),
    }
    setStatus("Bridge OK", "ok")
    ask("Bridge test", table.concat(lines, "\n"))
end

actions.options = function()
    local fields = {
        { key = "bridge", label = "Bridge URL", value = settings.bridge },
        { key = "importDir", label = "Import from", value = settings.importDir, placeholder = "(bridge default)" },
        { key = "exportDir", label = "Export to", value = settings.exportDir, placeholder = "(bridge default)" },
        { key = "sendUrl", label = "Send to URL", value = settings.sendUrl },
        { key = "sendFormat", label = "Send as", value = settings.sendFormat, kind = "toggle", choices = { "text", "json" } },
        { key = "token", label = "Token", value = settings.token, placeholder = "(none)" },
        { key = "wrap", label = "Line wrap", value = settings.wrap and "on" or "off", kind = "toggle", choices = { "off", "on" } },
        { key = "sound", label = "Sounds", value = settings.sound and "on" or "off", kind = "toggle", choices = { "on", "off" } },
    }
    while true do
        local b, vals = form("Options", fields, { { "Save", "primary" }, { "Test" }, { "Cancel" } }, {
            width = 49,
            hint = "Folders are paths on your PC, e.g. C:\\...\\config\\folio\\import. Blank = the bridge's own folders.",
        })
        if b == 1 then
            for k in pairs(DEFAULTS) do
                if k == "wrap" or k == "sound" then settings[k] = vals[k] == "on"
                elseif vals[k] ~= nil then settings[k] = trimSpaces(vals[k]) end
            end
            if settings.sound then findSpeakers() end
            saveSettings()
            if S.doc then S.doc.scrollX, S.doc.scrollY = 0, 0; ensureCursorVisible() end
            return setStatus("Options saved", "ok")
        elseif b == 2 then
            for _, f in ipairs(fields) do f.value = vals[f.key] end
            testBridge(trimSpaces(vals.bridge), trimSpaces(vals.token))
        else
            return
        end
    end
end

actions.menu = function()
    local labels = {}
    for i, b in ipairs(NAV) do labels[i] = b.full end
    local i = pick("Menu", labels, { width = 24 })
    if i then run(NAV[i].id) end
end

---------------------------------------------------------------- Claude chat

local function systemPrompt()
    local s = "You are Claude, chatting with a Minecraft player through Folio, a text-file app on a "
        .. "ComputerCraft computer. The screen shows 51 columns of plain text, so never use Markdown "
        .. "formatting such as headings, bold, italics or tables; short '-' lists are fine, and put code "
        .. "in ``` fences so the player can keep it as a file. Use only straight ASCII punctuation "
        .. "(' \" - ...). Accented Latin letters, as in Portuguese, display fine, but emoji and other "
        .. "symbols cannot be shown. Files the player attaches arrive inside <file name=\"...\"> tags. "
        .. "Reply in the player's language and keep answers concise unless asked for detail."
    if settings.claudeNotes ~= "" then s = s .. "\n\nPlayer's standing instructions: " .. settings.claudeNotes end
    return s
end

local function chatHistory()
    local list = {}
    for _, m in ipairs(AI.msgs) do
        if (m.role == "user" or m.role == "assistant") and not m.partial and m.text ~= "" then
            list[#list + 1] = { role = m.role, content = m.text }
        end
    end
    if list[1] and list[1].role ~= "user" then
        table.insert(list, 1, { role = "user", content = "(Continuing an earlier conversation.)" })
    end
    return list
end

local function claudeCraftReady()
    if not hasClaudeCraft() then return false end
    local ok, r = pcall(claude.isApiKeyConfigured)
    return ok and r == true
end

local function resolveVia()
    local v = settings.claudeVia
    if v == "claudecraft" then
        if not hasClaudeCraft() then return nil, "The ClaudeCraft mod isn't installed." end
        if not claudeCraftReady() then return nil, "ClaudeCraft has no API key yet. In Minecraft chat run: /claudecraft setkey <your key>" end
        return v
    elseif v == "api" or v == "code" then
        return v
    end
    if claudeCraftReady() then return "claudecraft" end
    local st, err = bridgeJSON("GET", "/claude/status")
    if not st then return nil, "No Claude backend: ClaudeCraft isn't set up and the bridge didn't answer. " .. err end
    if st.api and st.api.ready then return "api" end
    if st.code and st.code.ready then return "code" end
    return nil, "You're not signed in to Claude yet. Sign in with your Claude plan (through Claude Code) or an API key."
end

local function note(text)
    AI.msgs[#AI.msgs + 1] = { role = "note", text = text }
end

local function appendReply(text)
    local m = AI.msgs[#AI.msgs]
    if m and m.partial then m.text = m.text .. text end
    if AI.busy and not AI.busy.heard and text ~= "" then
        AI.busy.heard = true
        sound("receive")
    end
end

local function finishReply(err, stop, info)
    AI.busy = nil
    local m = AI.msgs[#AI.msgs]
    if m and m.partial then
        m.partial = nil
        if m.text == "" then table.remove(AI.msgs) end
    end
    AI.dirty = true
    if err then
        note(err)
        setStatus("Claude: " .. err, "err")
        sound("error")
    elseif stop == "stopped" then
        setStatus("Stopped.")
    elseif stop == "max_tokens" then
        setStatus("The reply hit the length limit and was cut off.", "err")
        sound("done")
    else
        setStatus("Claude replied" .. (info and (" - " .. info) or ""), "ok")
        sound("done")
    end
end

local function pollNext()
    local b = AI.busy
    b.url = bridgeURL("/claude/poll", { job = b.job, since = b.since })
    http.request({ url = b.url, headers = clientHeaders(), timeout = 60 })
end

aiEvent = function(ev)
    local b = AI.busy
    if not b then return end
    local e = ev[1]
    if b.kind == "cc" then
        if ev[2] ~= b.id then return end
        if e == "claude_delta" then
            appendReply(ev[3] or "")
        elseif e == "claude_done" then
            finishReply(nil, ev[3], ("%s in, %s out"):format(tostring(ev[4] or "?"), tostring(ev[5] or "?")))
        elseif e == "claude_error" then
            finishReply(tostring(ev[3]))
        end
    elseif e == "http_success" and ev[2] == b.url then
        local h = ev[3]
        local body = h.readAll() or ""
        h.close()
        local data = textutils.unserializeJSON(body)
        if type(data) ~= "table" then return finishReply("The bridge sent an unexpected reply.") end
        if data.text and data.text ~= "" then appendReply((toCC(data.text))) end
        b.since = data.next or b.since
        if data.session then AI.session = data.session end
        if data.done then
            finishReply(data.error and (toCC(data.error)) or nil, data.stop_reason, data.info and (toCC(data.info)) or nil)
        else
            pollNext()
        end
    elseif e == "http_failure" and ev[2] == b.url then
        local msg, h = ev[3], ev[4]
        if h then
            msg = jsonError(h.readAll() or "", h.getResponseCode())
            h.close()
        end
        finishReply(friendly(msg))
    end
end

local function startReply(via)
    local history = chatHistory()
    if via == "claudecraft" then
        local ok, id = pcall(claude.sendMessage, history, nil, systemPrompt())
        if not ok then return nil, tostring(id) end
        AI.busy = { kind = "cc", id = id }
        return true
    end
    for _, m in ipairs(history) do m.content = toPC(m.content) end
    local body = toJSON({
        via = via, model = settings.claudeModel, effort = settings.claudeEffort,
        system = toPC(systemPrompt()), messages = history,
        session = via == "code" and AI.session or nil,
    })
    local data, err = bridgeJSON("POST", "/claude/chat", nil, body)
    if not data then return nil, err end
    AI.busy = { kind = "bridge", job = data.job, since = 0 }
    pollNext()
    return true
end

local function sendChat()
    if AI.busy then return end
    local text = trimSpaces(AI.input.text)
    if text == "" and #AI.attach == 0 then return end
    busy("Contacting Claude...")
    local via, err = resolveVia()
    if not via then
        sound("error")
        setStatus(err, "err")
        if ask("Claude", err, { { "Sign in", "primary" }, { "Close" } }) == 1 then actions.c_login() end
        return
    end

    local parts = {}
    for _, a in ipairs(AI.attach) do
        parts[#parts + 1] = '<file name="' .. a.name .. '">\n' .. a.text .. "\n</file>"
    end
    if text ~= "" then parts[#parts + 1] = text end
    local userMsg = { role = "user", text = table.concat(parts, "\n") }
    AI.msgs[#AI.msgs + 1] = userMsg
    AI.msgs[#AI.msgs + 1] = { role = "assistant", text = "", partial = true }
    local sentAttach = AI.attach
    AI.attach, AI.scroll, AI.via = {}, 0, via
    AI.input = { text = "", cur = 1, off = 0 }

    local ok, serr = startReply(via)
    if not ok then
        table.remove(AI.msgs)
        table.remove(AI.msgs)
        AI.attach = sentAttach
        AI.input = { text = text, cur = #text + 1, off = 0 }
        sound("error")
        return fail("Claude", serr)
    end
    if not AI.title then
        local t = trimSpaces((text ~= "" and text or ("About " .. sentAttach[1].name)):gsub("%s+", " "))
        AI.title = #t <= 30 and t or (t:sub(1, 31):match("^(.*%S)%s") or t:sub(1, 30))
    end
    AI.dirty = true
    sound("send")
    setStatus("Claude is replying... (Ctrl+X to stop)")
end

local function stopReply()
    local b = AI.busy
    if not b then return end
    finishReply(nil, "stopped")
    if b.kind == "cc" then
        pcall(claude.cancelRequest, b.id)
    else
        request("POST", bridgeURL("/claude/cancel", { job = b.job }), "")
    end
end

-- Readable transcript that parseChat can read back.
local function chatToText()
    local out = { "Folio chat: " .. (AI.title or "Untitled"), "Saved: " .. os.date("%Y-%m-%d %H:%M"), "" }
    for _, m in ipairs(AI.msgs) do
        if (m.role == "user" or m.role == "assistant") and not m.partial then
            out[#out + 1] = m.role == "user" and "=== You ===" or "=== Claude ==="
            for line in (m.text .. "\n"):gmatch("(.-)\n") do
                if line:sub(1, 3) == "===" or line:sub(1, 1) == "\\" then line = "\\" .. line end
                out[#out + 1] = line
            end
            out[#out + 1] = ""
        end
    end
    return table.concat(out, "\n")
end

local function parseChat(text)
    local msgs, title, cur = {}, nil, nil
    for line in (text .. "\n"):gmatch("(.-)\n") do
        line = line:gsub("\r$", "")
        if line == "=== You ===" or line == "=== Claude ===" then
            cur = { role = line == "=== You ===" and "user" or "assistant", lines = {} }
            msgs[#msgs + 1] = cur
        elseif cur then
            if line:sub(1, 1) == "\\" then line = line:sub(2) end
            cur.lines[#cur.lines + 1] = line
        elseif not title then
            title = line:match("^Folio chat: (.*)$")
        end
    end
    for _, m in ipairs(msgs) do
        while #m.lines > 0 and m.lines[#m.lines] == "" do table.remove(m.lines) end
        m.text = table.concat(m.lines, "\n")
        m.lines = nil
    end
    return msgs, title
end

local function saveChat(askName)
    if #AI.msgs == 0 then setStatus("Nothing to save yet", "err") return false end
    local path = AI.path
    if not path or askName then
        local base = trimSpaces(((AI.title or "chat"):gsub('[/\\:*?"<>|]', "")):sub(1, 30)):gsub("[%s%.,;:!]+$", "")
        if base == "" then base = "chat" end
        local name = prompt("Save chat", "Name (saved in /" .. displayPath(CHATS) .. "):", uniqueName(CHATS, base .. ".txt"))
        if not name then return false end
        local ok, why = validName(name)
        if not ok then fail("Save chat", why) return false end
        path = fs.combine(CHATS, name)
        if fs.exists(path) and path ~= AI.path
            and ask("Save chat", name .. " already exists.", { { "Replace", "danger" }, { "Cancel" } }, 2) ~= 1 then
            return false
        end
    end
    local ok, err = writeFile(path, chatToText())
    if not ok then fail("Save chat", tostring(err)) return false end
    AI.path, AI.dirty = path, false
    refreshTree()
    setStatus("Chat saved to /" .. displayPath(path), "ok")
    return true
end

-- True when it's fine to replace the current conversation.
local function ensureChatSaved()
    if not AI.dirty or #AI.msgs == 0 then return true end
    local r = ask("Unsaved chat", "Save this chat first?",
        { { "Save", "primary" }, { "Discard", "danger" }, { "Cancel" } })
    if r == 1 then return saveChat() end
    return r == 2
end

local function resetChat()
    AI.msgs, AI.attach, AI.title, AI.path, AI.dirty = {}, {}, nil, nil, false
    AI.session, AI.scroll, AI.via = nil, 0, nil
    AI.input = { text = "", cur = 1, off = 0 }
end

local function pickDocFile(title, subtitle)
    local all = {}
    collect(ROOT, "", all)
    if #all == 0 then setStatus("There are no files in /folio/docs yet", "err") return end
    local items = {}
    for i, f in ipairs(all) do items[i] = "\20 " .. f.name end
    local i = pick(title, items, { width = 46, subtitle = subtitle })
    if i then return all[i].path, all[i].name end
end

local function attach(name, text)
    text = text:gsub("\r\n", "\n"):gsub("\n$", "")
    if #text > 200000 and ask("Attach", name .. " is " .. formatSize(#text) .. ". Large files use many tokens.",
            { { "Attach anyway", "primary" }, { "Cancel" } }, 2) ~= 1 then
        return
    end
    AI.attach[#AI.attach + 1] = { name = name, text = text }
    setStatus("Attached " .. name .. " (" .. formatSize(#text) .. "). It goes with your next message.", "ok")
end

local function toFiles()
    if AI.busy then setStatus("Claude is still replying - stop it first (Ctrl+X).", "err") return false end
    S.mode = "files"
    return true
end

local function openInEditor(path)
    if not toFiles() then return end
    if S.doc and S.doc.path == path then S.focus = "editor" return end
    if not ensureSaved() then return end
    expandFolder(fs.getDir(path))
    refreshTree(path)
    scrollTreeToSel()
    openDoc(path)
end

actions.claude = function()
    S.mode = "claude"
    if #AI.msgs == 0 then setStatus("Claude via " .. viaLabel() .. ". Type a message and press Enter.") end
end

actions.c_files = function() toFiles() end
actions.c_stop = stopReply

actions.c_new = function()
    if AI.busy then return setStatus("Claude is still replying - stop it first (Ctrl+X).", "err") end
    if not ensureChatSaved() then return end
    resetChat()
    setStatus("New chat")
end

actions.c_save = function() saveChat() end

actions.c_chat = function()
    local items, ids = {}, {}
    local function add(label, id, hint) items[#items + 1] = { label, hint }; ids[#items] = id end
    if AI.busy then add("Stop the reply", "stop", "Ctrl+X") end
    if not AI.busy then add("Sign in to Claude...", "login") end
    add("Rename this chat", "rename")
    add("Save as a new file", "saveas")
    add("Open the transcript in the editor", "open")
    add("Undo the last exchange", "undo")
    if #AI.attach > 0 then add("Remove attachments", "clear") end
    local i = dropdown(S.navPos.c_chat or 1, items)
    if not i then return end
    local id = ids[i]
    if id == "stop" then
        stopReply()
    elseif id == "login" then
        actions.c_login()
    elseif id == "rename" then
        local t = prompt("Rename chat", "Title:", AI.title or "")
        if t and t ~= "" then AI.title, AI.dirty = t, true end
    elseif id == "saveas" then
        saveChat(true)
    elseif id == "open" then
        if #AI.msgs == 0 then return setStatus("Nothing to show yet", "err") end
        if (AI.dirty or not AI.path) and not saveChat() then return end
        openInEditor(AI.path)
    elseif id == "undo" then
        if AI.busy then return setStatus("Stop the reply first", "err") end
        while #AI.msgs > 0 and AI.msgs[#AI.msgs].role ~= "user" do table.remove(AI.msgs) end
        if #AI.msgs == 0 then return setStatus("Nothing to undo", "err") end
        table.remove(AI.msgs)
        AI.session, AI.dirty = nil, true
        setStatus("Removed the last exchange", "ok")
    elseif id == "clear" then
        AI.attach = {}
        setStatus("Attachments removed")
    end
end

actions.c_load = function()
    local files = {}
    if fs.isDir(CHATS) then
        local _, names = sortedChildren(CHATS)
        for _, n in ipairs(names) do files[#files + 1] = fs.combine(CHATS, n) end
    end
    local items = {}
    for i, p in ipairs(files) do items[i] = "\20 " .. fs.getName(p) end
    items[#items + 1] = { label = "\16 Another file in /folio/docs...", fg = C.navy }
    local i = pick("Load a chat", items, { subtitle = "/" .. displayPath(CHATS), width = 44 })
    if not i then return end
    local path = files[i] or pickDocFile("Load which file?")
    if not path then return end
    local data = readFile(path) or ""
    local msgs, title = parseChat(data)
    local choices, ids = {}, {}
    if #msgs > 0 then choices[#choices + 1] = "Continue this chat (" .. #msgs .. " messages)"; ids[#choices] = "continue" end
    choices[#choices + 1] = "Attach it to the current chat"; ids[#choices] = "attach"
    choices[#choices + 1] = "Open it in the editor"; ids[#choices] = "open"
    local c = pick(fs.getName(path), choices, { width = 42 })
    if not c then return end
    if ids[c] == "continue" then
        if AI.busy then return setStatus("Claude is still replying - stop it first (Ctrl+X).", "err") end
        if not ensureChatSaved() then return end
        resetChat()
        for _, m in ipairs(msgs) do AI.msgs[#AI.msgs + 1] = { role = m.role, text = m.text } end
        AI.title = title or fs.getName(path):gsub("%.txt$", "")
        AI.path = path
        setStatus("Loaded " .. #msgs .. " messages. Type to continue.", "ok")
    elseif ids[c] == "attach" then
        attach(fs.getName(path), data)
    else
        openInEditor(path)
    end
end

actions.c_attach = function()
    local items, paths = {}, {}
    if S.doc then
        items[1] = { label = "\7 Open file: " .. S.doc.name, fg = C.navy }
        paths[1] = "@doc"
    end
    local all = {}
    collect(ROOT, "", all)
    for _, f in ipairs(all) do
        items[#items + 1] = "\20 " .. f.name
        paths[#items] = f
    end
    if #items == 0 then return setStatus("There are no files in /folio/docs yet", "err") end
    local i = pick("Attach a file", items, { width = 46, subtitle = "Claude reads it with your next message" })
    if not i then return end
    if paths[i] == "@doc" then
        attach(S.doc.name, docText(S.doc))
    else
        local text = readFile(paths[i].path)
        if not text then return fail("Attach", "Couldn't read " .. paths[i].name) end
        attach(paths[i].name, text)
    end
end

actions.c_keep = function()
    local last
    for i = #AI.msgs, 1, -1 do
        local m = AI.msgs[i]
        if m.role == "assistant" and not m.partial and m.text ~= "" then last = m break end
    end
    if not last then return setStatus("There's no reply from Claude to keep yet", "err") end
    local text = last.text
    local blocks = {}
    for body in text:gmatch("```[^\n]*\n(.-)\n?```") do blocks[#blocks + 1] = body end
    if #blocks > 0 then
        local w = pick("Keep which part?", { "The whole reply",
            #blocks == 1 and "Only the code block" or ("Only the " .. #blocks .. " code blocks") }, { width = 34 })
        if not w then return end
        if w == 2 then text = table.concat(blocks, "\n\n") end
    end
    local items, ids = { "Save as a new file" }, { "new" }
    if S.doc then
        items[2], ids[2] = "Add to the end of " .. S.doc.name, "append"
        items[3], ids[3] = "Replace the text of " .. S.doc.name, "replace"
    end
    local i = pick("Keep the reply", items, { width = 42 })
    if not i then return end
    if ids[i] == "new" then
        local folder = selectedFolder()
        if isInside(folder, CHATS) then folder = ROOT end
        local name = prompt("Keep the reply", "File name (in /" .. displayPath(folder) .. "):", uniqueName(folder, "claude-reply.txt"))
        if not name then return end
        local ok, why = validName(name)
        if not ok then return fail("Keep", why) end
        local path = fs.combine(folder, name)
        if fs.exists(path) then return fail("Keep", name .. " already exists here.") end
        local wok, err = writeFile(path, text)
        if not wok then return fail("Keep", tostring(err)) end
        expandFolder(folder)
        refreshTree(path)
        setStatus("Saved the reply to /" .. displayPath(path), "ok")
    else
        local d = S.doc
        local lines = splitLines(text)
        if ids[i] == "replace" then
            if ask("Keep", "Replace all the text in " .. d.name .. "?", { { "Replace", "danger" }, { "Cancel" } }, 2) ~= 1 then return end
            d.lines = lines
        else
            if d.lines[#d.lines] ~= "" then d.lines[#d.lines + 1] = "" end
            for _, l in ipairs(lines) do d.lines[#d.lines + 1] = l end
        end
        d.cy, d.cx, d.scrollX, d.scrollY, d.wantV = 1, 1, 0, 0, nil
        d.dirty = true
        setStatus("Updated " .. d.name .. " - it's not saved yet (Files > Save).", "ok")
    end
end

-- One-line states for the three ways to reach Claude. st is /claude/status or nil.
local function accountStates(st)
    local cc = claudeCraftReady() and "ready" or (hasClaudeCraft() and "installed, no key" or "not installed")
    if not st then return "bridge offline", "bridge offline", cc end
    local api, code = st.api or {}, st.code or {}
    local apiText = api.key and ("key " .. tostring(api.masked or api.key)) or "no key yet"
    if api.key and not api.sdk then apiText = apiText .. " (needs pip install anthropic)" end
    local codeText
    if not code.installed then codeText = "Claude Code not installed"
    elseif code.signed_in then codeText = "signed in" .. (code.detail and (" (" .. code.detail .. ")") or "")
    else codeText = "not signed in" end
    return (toCC(apiText)), (toCC(codeText)), cc
end

local function claudeCheck(via)
    busy("Checking the bridge...")
    local st, err = bridgeJSON("GET", "/claude/status", { fresh = "1" })
    local apiText, codeText, ccText = accountStates(st)
    local lines = {
        "Claude Pro/Max: " .. codeText,
        "API key: " .. apiText,
        "ClaudeCraft: " .. ccText,
    }
    if not st then lines[#lines + 1] = "Bridge: " .. err end
    lines[#lines + 1] = ""
    lines[#lines + 1] = "Selected: " .. (VIA_NAME[via] or via)
    ask("Claude backends", table.concat(lines, "\n"))
end

local function useBackend(via, question)
    if settings.claudeVia == via then return end
    if ask("Sign in", question, { { "Yes", "primary" }, { "No" } }) == 1 then
        settings.claudeVia = via
        saveSettings()
        AI.via, AI.session = nil, nil
    end
end

-- Credentials never pass through or stay on this computer except an API key on
-- its way to the bridge, which stores it on the PC outside the game's folders.
-- Pro/Max sign-in is Claude Code's own flow; Folio only asks the bridge to open it.
actions.c_login = function()
    local fresh, checkingCode = true, false
    while true do
        busy("Checking your Claude sign-in...")
        local st, err = bridgeJSON("GET", "/claude/status", fresh and { fresh = "1" } or nil)
        fresh = false
        if checkingCode and st then
            checkingCode = false
            if st.code.signed_in then
                useBackend("code", "You're signed in. Use your Claude plan for Folio's chats?")
            else
                setStatus("Not signed in yet - finish in the window on your PC, then choose Claude Pro/Max again.", "err")
            end
        end
        local apiText, codeText, ccText = accountStates(st)
        local items, ids = {}, {}
        local function add(label, id, fg) items[#items + 1] = { label = label, fg = fg }; ids[#items] = id end
        add("Claude Pro/Max: " .. codeText, "code")
        add("API key: " .. apiText, "api")
        add("ClaudeCraft mod: " .. ccText, "cc")
        if st and st.api.saved then add("Forget the saved API key", "apiout", C.danger) end
        if st and st.code.signed_in then add("Sign out of Claude Code", "codeout", C.danger) end
        local i = pick("Sign in to Claude", items, { width = 49, subtitle = "Passwords and keys stay on your PC" })
        if not i then return end
        local id = ids[i]
        if not st and id ~= "cc" then return fail("Sign in", "The bridge isn't answering. " .. err) end

        if id == "code" then
            if not st.code.installed then
                ask("Claude Pro/Max", "Your plan works through Claude Code. Install Claude Code on this PC, "
                    .. "restart the bridge, then choose this again.")
            elseif st.code.signed_in then
                useBackend("code", "You're already signed in. Use your Claude plan for Folio's chats?")
            else
                local data, lerr = bridgeJSON("POST", "/claude/code-login", nil, "{}")
                if not data then
                    fail("Claude Pro/Max", lerr)
                elseif ask("Claude Pro/Max", toCC(data.message) .. "\n\nWhen you've finished, press Check.",
                        { { "Check", "primary" }, { "Later" } }) == 1 then
                    fresh, checkingCode = true, true
                end
            end
        elseif id == "api" then
            local b, vals = form("API key", { { key = "key", label = "Key", mask = true } },
                { { "Save", "primary" }, { "Cancel" } }, {
                    width = 49,
                    message = "Paste your key with Ctrl+V. Create one in the Claude Console "
                        .. "(platform.claude.com). The bridge checks it and stores it on your PC, never on this computer.",
                    hint = "API keys are pay-per-use: Anthropic bills you for what you send.",
                })
            local key = b == 1 and trimSpaces(vals.key) or ""
            vals = nil
            if key ~= "" then
                busy("Checking the key with Anthropic...")
                local data, kerr = bridgeJSON("POST", "/claude/key", nil, toJSON({ key = key }))
                key = nil
                if not data then
                    fail("API key", kerr)
                else
                    local msg = "Saved " .. tostring(data.masked) .. "."
                    if data.warning then msg = msg .. " " .. toCC(data.warning) end
                    setStatus(msg, data.warning and "err" or "ok")
                    ask("API key", msg)
                    if settings.claudeVia ~= "auto" then useBackend("api", "Use this API key for Folio's chats?") end
                end
            end
        elseif id == "cc" then
            ask("ClaudeCraft mod", "ClaudeCraft keeps its own API key on the Minecraft server. In Minecraft chat, "
                .. "as an operator, run:\n\n/claudecraft setkey <your key>\n\nThen set Opt > Claude via to "
                .. "claudecraft, or leave it on auto.")
        elseif id == "apiout" then
            if ask("Forget API key", "Delete the API key saved on your PC?", { { "Forget", "danger" }, { "Cancel" } }, 2) == 1 then
                local data, oerr = bridgeJSON("POST", "/claude/key", nil, toJSON({ key = "" }))
                if data then setStatus("The saved API key was deleted", "ok") else fail("Forget API key", oerr) end
            end
        elseif id == "codeout" then
            if ask("Sign out", "Sign out of Claude Code on your PC? This also signs out any other Claude Code use there.",
                    { { "Sign out", "danger" }, { "Cancel" } }, 2) == 1 then
                local data, oerr = bridgeJSON("POST", "/claude/code-logout", nil, "{}")
                if data then setStatus("Signed out of Claude Code", "ok") else fail("Sign out", oerr) end
                fresh = true
            end
        end
    end
end

actions.c_opt = function()
    local fields = {
        { key = "claudeVia", label = "Claude via", value = settings.claudeVia, kind = "toggle",
            choices = { "auto", "claudecraft", "api", "code" } },
        { key = "claudeModel", label = "Model", value = settings.claudeModel, kind = "toggle",
            choices = { "default", "claude-opus-5", "claude-sonnet-5", "claude-haiku-4-5" } },
        { key = "claudeEffort", label = "Effort", value = settings.claudeEffort, kind = "toggle",
            choices = { "low", "medium", "high" } },
        { key = "claudeNotes", label = "Your rules", value = settings.claudeNotes, placeholder = "(none)" },
    }
    while true do
        local b, vals = form("Claude options", fields, { { "Save", "primary" }, { "Check" }, { "Sign in" }, { "Cancel" } }, {
            width = 49,
            hint = "auto: ClaudeCraft if installed, else the bridge's API key, else Claude Code (your Pro/Max login). "
                .. "api = pay-per-use key. ClaudeCraft uses its own model setting.",
        })
        if b == 1 then
            for _, f in ipairs(fields) do settings[f.key] = trimSpaces(vals[f.key]) end
            saveSettings()
            AI.via, AI.session = nil, nil
            return setStatus("Claude options saved", "ok")
        elseif b == 2 then
            for _, f in ipairs(fields) do f.value = vals[f.key] end
            claudeCheck(vals.claudeVia)
        elseif b == 3 then
            for _, f in ipairs(fields) do f.value = vals[f.key] end
            actions.c_login()
            fields[1].value = settings.claudeVia
        else
            return
        end
    end
end

actions.c_menu = function()
    local labels = {}
    for i, b in ipairs(CNAV) do labels[i] = b.full end
    local i = pick("Claude", labels, { width = 24 })
    if i then run(CNAV[i].id) end
end

actions.quit = function()
    if AI.busy then stopReply() end
    if not ensureChatSaved() then return end
    if ensureSaved() then S.running = false end
end

-- Actions that make blocking HTTP requests; they would swallow a streaming reply.
local NETWORK = { import = true, export = true, send = true, options = true, c_opt = true, c_login = true }

run = function(id)
    local fn = actions[id]
    if not fn then return end
    if AI.busy and NETWORK[id] then
        return setStatus("Claude is still replying - wait, or stop it (Ctrl+X).", "err")
    end
    S.active = id
    local ok, err = pcall(fn)
    -- A Ctrl key_up may have been consumed while an HTTP request was waiting.
    S.active, S.ctrl, ctrlDown = nil, false, false
    if not ok then
        if err == "Terminated" then error(err, 0) end
        fail("Something went wrong", tostring(err))
    end
end

---------------------------------------------------------------- input

local function activateNode(n)
    if not n then return end
    if n.dir then
        S.expanded[n.path] = not S.expanded[n.path] or nil
        refreshTree(n.path)
    elseif S.doc and S.doc.path == n.path then
        S.focus = "editor"
    elseif ensureSaved() then
        openDoc(n.path)
    end
end

local function contextMenu(n)
    local items, ids
    if n.dir then
        items, ids = { "New file or folder here", "Rename", "Delete", "Export" }, { "new", "rename", "delete", "export" }
    else
        items = { "Open", "Rename", "Delete", "Export", "Send", "Attach to Claude chat" }
        ids = { "open", "rename", "delete", "export", "send", "attach" }
    end
    local i = pick(n.name, items, { width = 30 })
    if not i then return end
    if ids[i] == "open" then
        activateNode(n)
    elseif ids[i] == "attach" then
        local text = readFile(n.path)
        if text then
            attach(displayPath(n.path), text)
            S.mode = "claude"
        end
    else
        run(ids[i])
    end
end

local function treeKey(k)
    if not settings.sidebar then actions.sidebar() end
    local n = S.tree[S.sel]
    if k == keys.up then S.sel = math.max(math.min(1, #S.tree), S.sel - 1)
    elseif k == keys.down then S.sel = math.min(#S.tree, S.sel + 1)
    elseif k == keys.home then S.sel = math.min(1, #S.tree)
    elseif k == keys["end"] then S.sel = #S.tree
    elseif k == keys.enter or k == keys.numPadEnter or k == keys.space then activateNode(n)
    elseif k == keys.right then
        if n and n.dir and not S.expanded[n.path] then S.expanded[n.path] = true; refreshTree(n.path) end
    elseif k == keys.left then
        if n and n.dir and S.expanded[n.path] then
            S.expanded[n.path] = nil
            refreshTree(n.path)
        elseif n and fs.getDir(n.path) ~= ROOT then
            refreshTree(fs.getDir(n.path))
        end
    elseif k == keys.delete then run("delete")
    elseif k == keys.f2 then run("rename")
    elseif k == keys.tab and S.doc then S.focus = "editor"
    end
    scrollTreeToSel()
end

local function onClick(btn, x, y)
    if y == 1 then
        local id = hitTest(S.navHits, x, y)
        if id then run(id) end
        return
    end
    if y == H then return end
    if S.mode == "claude" then
        if AI.stopHit and hitTest({ AI.stopHit }, x, y) then return stopReply() end
        local p = AI.inputPos
        if p and y == p[2] and x >= p[3] then
            AI.input.cur = math.min(#AI.input.text + 1, AI.input.off + x - p[3] + 1)
        end
        return
    end
    local sideToggle = (settings.sidebar and ((y == 2 and x == L.sideW) or x == L.sideW + 1))
        or (not settings.sidebar and y == 2 and x == 1)
    if sideToggle then return run("sidebar") end
    if x <= L.sideW then
        S.focus = "tree"
        if y >= L.listY and y < L.listY + L.listH then
            local i = S.treeScroll + (y - L.listY) + 1
            local n = S.tree[i]
            if not n then S.sel = 0 return end
            S.sel = i
            if btn == 2 then contextMenu(n) else activateNode(n) end
        end
    elseif x >= L.edX and S.doc then
        S.focus = "editor"
        placeCursor(x, y)
    end
end

local function onScroll(dir, x)
    if S.mode == "claude" then
        AI.scroll = math.max(0, AI.scroll - dir * 3)
    elseif x <= L.sideW then
        S.treeScroll = S.treeScroll + dir * 2
        clampTreeScroll()
    elseif S.doc then
        local d, g = S.doc, editorGeom()
        local total = settings.wrap and #visualRows(d, g.tw) or #d.lines
        d.scrollY = math.max(0, math.min(math.max(0, total - g.th), d.scrollY + dir * 3))
    end
end

local function claudeKey(k)
    local rows = chatGeom().rows
    if k == keys.enter or k == keys.numPadEnter then sendChat()
    elseif k == keys.up then AI.scroll = AI.scroll + 1
    elseif k == keys.down then AI.scroll = math.max(0, AI.scroll - 1)
    elseif k == keys.pageUp then AI.scroll = AI.scroll + rows - 1
    elseif k == keys.pageDown then AI.scroll = math.max(0, AI.scroll - (rows - 1))
    elseif not AI.busy then fieldKey(AI.input, k) end
end

local SHORTCUTS = {
    [keys.s] = "save", [keys.n] = "new", [keys.i] = "import", [keys.e] = "export",
    [keys.p] = "send", [keys.o] = "options", [keys.q] = "quit", [keys.w] = "wrap",
    [keys.l] = "claude", [keys.b] = "sidebar",
}
local CLAUDE_SHORTCUTS = {
    [keys.n] = "c_new", [keys.s] = "c_save", [keys.o] = "c_load", [keys.a] = "c_attach",
    [keys.k] = "c_keep", [keys.x] = "c_stop", [keys.l] = "c_files", [keys.q] = "quit",
}

local function main()
    loadSettings()
    if not fs.exists(ROOT) then fs.makeDir(ROOT) end
    for c, rgb in pairs(PALETTE) do
        native.setPaletteColour(c, rgb)
        buf.setPaletteColour(c, rgb)
    end
    layout()
    local speakers = findSpeakers()
    splash({
        { 0.00, "Opening your files...", function() refreshTree() return "Opening your files..." end },
        { 0.30, "", function()
            if speakers == 0 then return "No speaker found - staying quiet" end
            return ("Found %d speaker%s"):format(speakers, speakers == 1 and "" or "s")
        end },
        { 0.58, "Waking up Claude...", function()
            return hasClaudeCraft() and "Waking up Claude (ClaudeCraft found)..." or "Waking up Claude..."
        end },
        { 0.85, "Tidying the pages..." },
        { 1.00, "Ready!" },
    })
    refreshTree()
    setStatus("Welcome! File > New to start, Claude to chat.")
    while S.running do
        render()
        local ev = nextEvent()
        local e, a, b, c = ev[1], ev[2], ev[3], ev[4]
        local claudeMode = S.mode == "claude"
        if e == "key" then
            if a == keys.leftCtrl or a == keys.rightCtrl or a == keys.rightAlt then
                -- tracked in nextEvent
            elseif S.ctrl and claudeMode and CLAUDE_SHORTCUTS[a] then
                run(CLAUDE_SHORTCUTS[a])
            elseif S.ctrl and not claudeMode and SHORTCUTS[a] then
                run(SHORTCUTS[a])
            elseif S.ctrl and a == keys.tab and not claudeMode then
                S.focus = (S.focus == "tree" and S.doc) and "editor" or "tree"
            elseif claudeMode then
                claudeKey(a)
            elseif S.focus == "editor" and S.doc then
                editorKey(a)
            else
                treeKey(a)
            end
        elseif e == "paste" or (e == "char" and not S.ctrl) then
            if claudeMode then
                if not AI.busy then fieldInsert(AI.input, a) end
            elseif S.focus == "editor" and S.doc then
                insertText((a:gsub("\r?\n", " ")))
            end
        elseif e == "mouse_click" then
            onClick(a, b, c)
        elseif e == "mouse_drag" and S.focus == "editor" and not claudeMode then
            placeCursor(b, c)
        elseif e == "mouse_scroll" then
            onScroll(a, b)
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
if not ok and err ~= "Terminated" then printError("Folio crashed: " .. tostring(err)) end
