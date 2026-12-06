-- Wordshare - a cosy word processor for CC: Tweaked and C:EE computers.
--
--   wordshare            open the app
--   wordshare --server   open it as a Wordserver (what "Run at boot" and the
--                        `wordserver` launcher start)
--
-- Documents live in /wordshare/docs, one file each, with their owner. They are
-- written as paragraphs with styles (normal, heading, large, indent, first-line
-- indent, space before, page break) and laid out on CC: Tweaked printer pages
-- (25 x 21), or pageless.
--
-- Sharing: every computer running Wordshare says hello on every link it has -
-- C:EE data pins (cee.send over Peripheral Cable), a server rack's fabric, and
-- CC modems (rednet) - and is addressed by its computer ID and label. A
-- Wordserver holds documents for computers that are away and delivers them
-- when they come back; Wordservers that hear each other (or reach each other
-- through Radio Telephone Exchange data links) swap directories, so a document
-- can cross several servers, like a phone call across exchanges.
-- Library: a Wordserver's own documents are its library. Writers browse it on
-- the Docs tab (Library), preview and download. A document sent to a server
-- with the same name as one in its library waits in the server's Inbox for
-- review (compare Current / Received, then Overwrite, Rename or Discard), and
-- the sender is told the outcome.
-- Fax: with a CIO telephone cabled to the computer, documents go to telephone
-- numbers (cio_telephone.fax), and faxes that arrive become documents.
--
-- Built with Claude Code. Source: C:\JavaProjects\Wordshare.

local VERSION = "1.1"
local ARGS = { ... }
local TEST = rawget(_G, "WORDSHARE_TEST")
local ROOT = (TEST and TEST.root) or "/wordshare"

local U, F, D, LAY, E, N, T, SRV, FAX, G, V, A, LIB = {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}

---------------------------------------------------------------- utilities

function U.now() return os.epoch("utc") end

function U.fit(s, w)
    s = tostring(s or "")
    if w <= 0 then return "" end
    if #s > w then return s:sub(1, w) end
    return s .. (" "):rep(w - #s)
end

function U.clip(s, w)
    s = tostring(s or "")
    if #s <= w then return s end
    if w <= 2 then return s:sub(1, w) end
    return s:sub(1, w - 2) .. ".."
end

function U.strip(s) return (tostring(s or ""):gsub("^%s+", ""):gsub("%s+$", "")) end

function U.copy(t)
    if type(t) ~= "table" then return t end
    local o = {}
    for k, v in pairs(t) do o[k] = U.copy(v) end
    return o
end

function U.ser(t)
    local ok, s = pcall(textutils.serialize, t, { compact = true })
    if ok then return s end
    return textutils.serialize(t)
end

function U.unser(s)
    if type(s) ~= "string" then return nil end
    local ok, t = pcall(textutils.unserialize, s)
    if ok then return t end
end

function U.read(path)
    local h = fs.open(path, "rb")
    if not h then return nil end
    local data = h.readAll()
    h.close()
    return data
end

function U.write(path, data)
    local dir = fs.getDir(path)
    if dir ~= "" and not fs.exists(dir) then fs.makeDir(dir) end
    local h = fs.open(path, "wb")
    if not h then return false, "cannot write " .. path end
    local ok, err = pcall(h.write, data)
    pcall(h.close)
    if not ok then return false, "disk full?" end
    return true
end

function U.loadTable(path, default)
    local t = U.unser(U.read(path))
    if type(t) == "table" then return t end
    return default
end

-- "now", "5m", "3h", "2d", "6w", "1y"
function U.age(ms)
    if type(ms) ~= "number" then return "?" end
    local s = math.max(0, (U.now() - ms) / 1000)
    if s < 60 then return "now" end
    if s < 3600 then return math.floor(s / 60) .. "m" end
    if s < 86400 then return math.floor(s / 3600) .. "h" end
    if s < 86400 * 14 then return math.floor(s / 86400) .. "d" end
    if s < 86400 * 365 then return math.floor(s / 604800) .. "w" end
    return math.floor(s / 31536000) .. "y"
end

function U.clock(ms)
    local ok, s = pcall(os.date, "!%d %b %H:%M", math.floor((ms or 0) / 1000))
    return ok and s or "?"
end

local uidCount = 0
function U.uid()
    uidCount = uidCount + 1
    return string.format("%d-%x-%x%x", os.getComputerID(), U.now(), math.random(0, 0xffff), uidCount)
end

function U.words(doc)
    local n = 0
    for _, p in ipairs(doc.paras) do for _ in p.t:gmatch("%S+") do n = n + 1 end end
    return n
end

-- Accented Latin-1 letters folded to their base letter (for the large font).
local FOLD = {
    { 192, 197, "A" }, { 199, 199, "C" }, { 200, 203, "E" }, { 204, 207, "I" }, { 209, 209, "N" },
    { 210, 214, "O" }, { 216, 216, "O" }, { 217, 220, "U" }, { 221, 221, "Y" }, { 223, 223, "S" },
    { 224, 229, "A" }, { 231, 231, "C" }, { 232, 235, "E" }, { 236, 239, "I" }, { 241, 241, "N" },
    { 242, 246, "O" }, { 248, 248, "O" }, { 249, 252, "U" }, { 253, 253, "Y" }, { 255, 255, "Y" },
}
function U.fold(ch)
    local b = ch:byte()
    if not b or b < 128 then return ch:upper() end
    for _, r in ipairs(FOLD) do if b >= r[1] and b <= r[2] then return r[3] end end
    return "?"
end

---------------------------------------------------------------- settings

A.settingsPath = ROOT .. "/settings.lua"
A.DEFAULTS = {
    user = "", mode = "writer", sort = "age", sortDesc = true, pageless = false, view = "grid",
    sound = true, answerFax = true, rednet = true, trunks = {}, home = nil,
}
A.set = {}

function A.loadSettings()
    local t = U.loadTable(A.settingsPath, {})
    for k, v in pairs(A.DEFAULTS) do
        if t[k] ~= nil and type(t[k]) == type(v) then A.set[k] = t[k] else A.set[k] = U.copy(v) end
    end
    if type(t.home) == "number" then A.set.home = t.home end
    if A.set.user == "" then A.set.user = os.getComputerLabel() or ("Writer " .. os.getComputerID()) end
end

function A.saveSettings() U.write(A.settingsPath, U.ser(A.set)) end

function A.isServer() return A.set.mode == "server" end

-- This computer's name on the network: its label, else "Computer <id>".
function A.name() return os.getComputerLabel() or ("Computer " .. os.getComputerID()) end

---------------------------------------------------------------- large font

-- 3x5 glyphs drawn in a 2x2 block of CC's 2x3 "teletext" characters.
F.G = {
    A = { ".#.", "#.#", "###", "#.#", "#.#" }, B = { "##.", "#.#", "##.", "#.#", "##." },
    C = { ".##", "#..", "#..", "#..", ".##" }, D = { "##.", "#.#", "#.#", "#.#", "##." },
    E = { "###", "#..", "##.", "#..", "###" }, F = { "###", "#..", "##.", "#..", "#.." },
    G = { ".##", "#..", "#.#", "#.#", ".##" }, H = { "#.#", "#.#", "###", "#.#", "#.#" },
    I = { "###", ".#.", ".#.", ".#.", "###" }, J = { "..#", "..#", "..#", "#.#", ".#." },
    K = { "#.#", "#.#", "##.", "#.#", "#.#" }, L = { "#..", "#..", "#..", "#..", "###" },
    M = { "#.#", "###", "###", "#.#", "#.#" }, N = { "##.", "#.#", "#.#", "#.#", "#.#" },
    O = { ".#.", "#.#", "#.#", "#.#", ".#." }, P = { "##.", "#.#", "##.", "#..", "#.." },
    Q = { ".#.", "#.#", "#.#", "##.", ".##" }, R = { "##.", "#.#", "##.", "#.#", "#.#" },
    S = { ".##", "#..", ".#.", "..#", "##." }, T = { "###", ".#.", ".#.", ".#.", ".#." },
    U = { "#.#", "#.#", "#.#", "#.#", "###" }, V = { "#.#", "#.#", "#.#", "#.#", ".#." },
    W = { "#.#", "#.#", "###", "###", "#.#" }, X = { "#.#", "#.#", ".#.", "#.#", "#.#" },
    Y = { "#.#", "#.#", ".#.", ".#.", ".#." }, Z = { "###", "..#", ".#.", "#..", "###" },
    ["0"] = { "###", "#.#", "#.#", "#.#", "###" }, ["1"] = { ".#.", "##.", ".#.", ".#.", "###" },
    ["2"] = { "##.", "..#", ".#.", "#..", "###" }, ["3"] = { "##.", "..#", ".#.", "..#", "##." },
    ["4"] = { "#.#", "#.#", "###", "..#", "..#" }, ["5"] = { "###", "#..", "##.", "..#", "##." },
    ["6"] = { ".##", "#..", "###", "#.#", "###" }, ["7"] = { "###", "..#", ".#.", ".#.", ".#." },
    ["8"] = { "###", "#.#", "###", "#.#", "###" }, ["9"] = { "###", "#.#", "###", "..#", "##." },
    [" "] = { "...", "...", "...", "...", "..." }, ["."] = { "...", "...", "...", "...", ".#." },
    [","] = { "...", "...", "...", ".#.", "#.." }, ["!"] = { ".#.", ".#.", ".#.", "...", ".#." },
    ["?"] = { "##.", "..#", ".#.", "...", ".#." }, ["'"] = { ".#.", ".#.", "...", "...", "..." },
    ['"'] = { "#.#", "#.#", "...", "...", "..." }, ["-"] = { "...", "...", "###", "...", "..." },
    [":"] = { "...", ".#.", "...", ".#.", "..." }, [";"] = { "...", ".#.", "...", ".#.", "#.." },
    ["("] = { "..#", ".#.", ".#.", ".#.", "..#" }, [")"] = { "#..", ".#.", ".#.", ".#.", "#.." },
    ["/"] = { "..#", "..#", ".#.", "#..", "#.." }, ["+"] = { "...", ".#.", "###", ".#.", "..." },
    ["="] = { "...", "###", "...", "###", "..." }, ["&"] = { ".#.", "#.#", ".#.", "#.#", ".##" },
    ["%"] = { "#.#", "..#", ".#.", "#..", "#.#" }, ["#"] = { "#.#", "###", "#.#", "###", "#.#" },
    ["@"] = { ".#.", "#.#", "###", "#..", ".##" }, ["*"] = { "#.#", ".#.", "#.#", "...", "..." },
    ["_"] = { "...", "...", "...", "...", "###" }, ["<"] = { "..#", ".#.", "#..", ".#.", "..#" },
    [">"] = { "#..", ".#.", "..#", ".#.", "#.." }, ["["] = { "##.", "#..", "#..", "#..", "##." },
    ["]"] = { ".##", "..#", "..#", "..#", ".##" },
}
F.cache = {}

-- The glyph for one character: two rows of two { char, inverted } cells.
function F.cells(ch)
    local key = F.G[ch] and ch or U.fold(ch)
    if not F.G[key] then key = "?" end
    local hit = F.cache[key]
    if hit then return hit end
    local rows = F.G[key]
    local out = {}
    for rr = 0, 1 do
        local row = {}
        for cc = 0, 1 do
            local bits, k = 0, 1
            for py = 3 * rr, 3 * rr + 2 do
                for px = 2 * cc, 2 * cc + 1 do
                    local line = rows[py + 1]
                    if line and line:sub(px + 1, px + 1) == "#" then bits = bits + k end
                    k = k * 2
                end
            end
            if bits >= 32 then row[#row + 1] = { string.char(128 + (63 - bits)), true }
            else row[#row + 1] = { string.char(128 + bits), false } end
        end
        out[rr + 1] = row
    end
    F.cache[key] = out
    return out
end

-- Blit strings for `text` in the large font: { {t, f, b}, {t, f, b} }, 2 columns a character.
function F.blit(text, fg, bg)
    local fh, bh = colours.toBlit(fg), colours.toBlit(bg)
    local out = { { {}, {}, {} }, { {}, {}, {} } }
    for i = 1, #text do
        local g = F.cells(text:sub(i, i))
        for r = 1, 2 do
            for c = 1, 2 do
                local cell = g[r][c]
                local o = out[r]
                o[1][#o[1] + 1] = cell[1]
                o[2][#o[2] + 1] = cell[2] and bh or fh
                o[3][#o[3] + 1] = cell[2] and fh or bh
            end
        end
    end
    for r = 1, 2 do
        out[r] = { table.concat(out[r][1]), table.concat(out[r][2]), table.concat(out[r][3]) }
    end
    return out
end

---------------------------------------------------------------- documents

D.dir = ROOT .. "/docs"
D.index = {}      -- [id] = summary

local SIZES = { n = true, h = true, l = true }

function D.style(st)
    st = type(st) == "table" and st or {}
    local function int(v, lo, hi) v = math.floor(tonumber(v) or 0) return math.max(lo, math.min(hi, v)) end
    return {
        sz = SIZES[st.sz] and st.sz or "n",
        ind = int(st.ind, 0, 4),
        fi = st.fi == true,
        sb = int(st.sb, 0, 3),
        pb = st.pb == true,
    }
end

-- A document read from disk or the network, made safe to edit.
function D.clean(doc)
    if type(doc) ~= "table" then return nil end
    local out = {
        v = 1,
        id = type(doc.id) == "string" and doc.id or U.uid(),
        title = U.strip(type(doc.title) == "string" and doc.title or ""),
        owner = type(doc.owner) == "table" and { name = tostring(doc.owner.name or "?"), id = tonumber(doc.owner.id) } or { name = "?" },
        created = tonumber(doc.created) or U.now(),
        modified = tonumber(doc.modified) or U.now(),
        pageless = doc.pageless == true,
        rev = math.max(1, math.floor(tonumber(doc.rev) or 1)),
        paras = {},
    }
    if type(doc.from) == "table" then out.from = { name = tostring(doc.from.name or "?"), id = tonumber(doc.from.id), at = tonumber(doc.from.at), via = doc.from.via } end
    if type(doc.editedBy) == "table" then out.editedBy = { name = tostring(doc.editedBy.name or "?"), id = tonumber(doc.editedBy.id) } end
    if out.title == "" then out.title = "Untitled" end
    if type(doc.paras) == "table" then
        for _, p in ipairs(doc.paras) do
            if type(p) == "table" then
                out.paras[#out.paras + 1] = { t = tostring(p.t or ""):gsub("[\r\n]", " "), st = D.style(p.st) }
            end
        end
    end
    if #out.paras == 0 then out.paras[1] = { t = "", st = D.style() } end
    return out
end

function D.path(id) return D.dir .. "/" .. id .. ".wsd" end

function D.summary(doc)
    return {
        id = doc.id, title = doc.title, owner = doc.owner, from = doc.from,
        created = doc.created, modified = doc.modified, words = U.words(doc),
        pages = #LAY.pages(doc), pageless = doc.pageless, rev = doc.rev,
    }
end

-- The document here whose title matches `title` (case and spaces ignored), or nil.
function D.findTitle(title)
    local want = U.strip(title):lower()
    for _, s in pairs(D.index) do
        if U.strip(s.title):lower() == want then return s end
    end
end

-- Received documents waiting for review live apart from the library.
D.reviewDir = ROOT .. "/review"

function D.stage(doc, from)
    local copy = D.clean(doc)
    if not copy then return nil end
    copy.id = U.uid()
    copy.from = from
    U.write(D.reviewDir .. "/" .. copy.id .. ".wsd", U.ser(copy))
    return copy.id
end

function D.staged(id)
    if type(id) ~= "string" then return nil end
    return D.clean(U.unser(U.read(D.reviewDir .. "/" .. id .. ".wsd")))
end

function D.unstage(id)
    if type(id) == "string" then fs.delete(D.reviewDir .. "/" .. id .. ".wsd") end
end

-- What a Wordserver lists in its library: newest first, at most 300.
function D.catalogue()
    local list = {}
    for _, s in pairs(D.index) do list[#list + 1] = s end
    table.sort(list, function(a, b) return (a.modified or 0) > (b.modified or 0) end)
    local out = {}
    for i = 1, math.min(300, #list) do
        local s = list[i]
        out[i] = { id = s.id, title = s.title, owner = { name = s.owner and s.owner.name or "?" }, modified = s.modified,
            words = s.words, pages = s.pages, pageless = s.pageless, rev = s.rev }
    end
    return out
end

function D.scan()
    D.index = {}
    if not fs.exists(D.dir) then fs.makeDir(D.dir) end
    for _, name in ipairs(fs.list(D.dir)) do
        local id = name:match("^(.+)%.wsd$")
        if id then
            local doc = D.clean(U.unser(U.read(D.path(id))))
            if doc then
                doc.id = id
                D.index[id] = D.summary(doc)
            end
        end
    end
end

function D.load(id)
    local doc = D.clean(U.unser(U.read(D.path(id))))
    if doc then doc.id = id end
    return doc
end

function D.save(doc, touch)
    if touch ~= false then
        doc.modified = U.now()
        doc.editedBy = { name = A.set.user, id = os.getComputerID() }
    end
    local ok, err = U.write(D.path(doc.id), U.ser(doc))
    if ok then D.index[doc.id] = D.summary(doc) end
    return ok, err
end

function D.new(title)
    local now = U.now()
    local doc = D.clean({
        id = U.uid(), title = title, created = now, modified = now, pageless = A.set.pageless,
        owner = { name = A.set.user, id = os.getComputerID() },
        paras = { { t = "", st = { sz = "h" } }, { t = "" } },
    })
    doc.paras[1].t = doc.title
    D.save(doc, false)
    return doc
end

function D.delete(id)
    fs.delete(D.path(id))
    D.index[id] = nil
end

-- A copy kept under a new id; `from` marks where a shared copy came from.
function D.import(doc, from)
    local copy = D.clean(doc)
    if not copy then return nil end
    copy.id = U.uid()
    copy.from = from
    D.save(copy, false)
    return copy
end

-- The index as a sorted list (settings: sort "age" | "alpha", sortDesc).
function D.sorted()
    local list = {}
    for _, s in pairs(D.index) do list[#list + 1] = s end
    return D.sortList(list)
end

-- Sorts summaries in place by the Docs tab's order.
function D.sortList(list)
    local alpha = A.set.sort == "alpha"
    local desc = A.set.sortDesc
    table.sort(list, function(a, b)
        if alpha then
            local x, y = a.title:lower(), b.title:lower()
            if x == y then return a.id < b.id end
            if desc then return x > y end
            return x < y
        end
        if a.modified == b.modified then return a.id < b.id end
        if desc then return a.modified > b.modified end
        return a.modified < b.modified
    end)
    return list
end

---------------------------------------------------------------- layout

LAY.PAGE_W, LAY.PAGE_H = 25, 21   -- a CC: Tweaked printed page

-- Breaks `t` into lines: the first `w1` wide, the rest `w`. Each line is
-- { a, b }: character positions, a line keeping the space it broke at.
function LAY.wrap(t, w1, w)
    local n = #t
    if n == 0 then return { { 1, 0 } } end
    local out, pos, width = {}, 1, math.max(1, w1)
    while pos <= n do
        if n - pos + 1 <= width then
            out[#out + 1] = { pos, n }
            break
        end
        local cut
        for k = pos + width, pos + 1, -1 do
            if t:sub(k, k) == " " then cut = k break end
        end
        if cut then
            out[#out + 1] = { pos, cut }
            pos = cut + 1
        else
            out[#out + 1] = { pos, pos + width - 1 }
            pos = pos + width
        end
        width = math.max(1, w)
    end
    return out
end

-- Lines of `doc` laid out `width` columns wide. Paged: placed on pages of
-- PAGE_H rows (line.page, line.row). Pageless: one long page.
-- A line: { p, a, b, x, sz, rows, gap, page, row, last }.
function LAY.build(doc, width, paged)
    local lines = {}
    local page, row = 1, 0
    local H = paged and LAY.PAGE_H or math.huge
    local function place(line)
        if paged and row + line.rows > H then page, row = page + 1, 0 end
        if line.gap and row == 0 and paged then return end   -- no blank lines at the top of a page
        line.page, line.row = page, row + 1
        row = row + line.rows
        lines[#lines + 1] = line
    end
    for i, para in ipairs(doc.paras) do
        local st = para.st
        if st.pb and paged and row > 0 then page, row = page + 1, 0 end
        for _ = 1, st.sb do place({ p = i, gap = true, rows = 1, x = 0, a = 1, b = 0 }) end
        local scale = st.sz == "l" and 2 or 1
        local ind = st.ind * 2
        local avail = math.max(2, math.floor((width - ind) / scale))
        local fi = st.fi and math.max(1, math.floor(2 / scale)) or 0
        local spans = LAY.wrap(para.t, avail - fi, avail)
        for k, span in ipairs(spans) do
            place({
                p = i, a = span[1], b = span[2], sz = st.sz, rows = scale,
                x = ind + (k == 1 and fi * scale or 0), last = k == #spans,
            })
        end
    end
    return lines, page
end

-- The document on printer pages: a list of pages, each a list of PAGE_H strings.
-- Large text prints letter-spaced in capitals on its first row.
function LAY.pages(doc)
    local lines, count = LAY.build(doc, LAY.PAGE_W, true)
    local pages = {}
    for p = 1, count do
        pages[p] = {}
        for r = 1, LAY.PAGE_H do pages[p][r] = "" end
    end
    for _, line in ipairs(lines) do
        if not line.gap then
            local text = doc.paras[line.p].t:sub(line.a, line.b):gsub("%s+$", "")
            if line.sz == "l" then
                local spaced = {}
                for i = 1, #text do spaced[i] = U.fold(text:sub(i, i)) end
                text = table.concat(spaced, " ")
            end
            pages[line.page][line.row] = ((" "):rep(line.x) .. text):sub(1, LAY.PAGE_W)
        end
    end
    return pages
end

---------------------------------------------------------------- editor model

-- E.doc, E.p (paragraph), E.c (insert position 1..#t+1), E.goal (column for up/down).

function E.open(doc)
    E.doc, E.p, E.c, E.goal, E.scroll, E.dirty = doc, 1, 1, nil, 0, false
    E.relayout = true
    if #doc.paras >= 2 and doc.paras[1].st.sz == "h" then E.p, E.c = 2, #doc.paras[2].t + 1 end
end

function E.para() return E.doc.paras[E.p] end

function E.changed()
    E.dirty, E.relayout, E.goal = true, true, nil
end

function E.insert(s)
    s = s:gsub("[\r\n\t]", " ")
    if s == "" then return end
    local para = E.para()
    para.t = para.t:sub(1, E.c - 1) .. s .. para.t:sub(E.c)
    E.c = E.c + #s
    E.changed()
end

function E.backspace()
    local para = E.para()
    if E.c > 1 then
        para.t = para.t:sub(1, E.c - 2) .. para.t:sub(E.c)
        E.c = E.c - 1
    elseif E.p > 1 then
        local prev = E.doc.paras[E.p - 1]
        E.c = #prev.t + 1
        prev.t = prev.t .. para.t
        table.remove(E.doc.paras, E.p)
        E.p = E.p - 1
    else
        return
    end
    E.changed()
end

function E.delete()
    local para = E.para()
    if E.c <= #para.t then
        para.t = para.t:sub(1, E.c - 1) .. para.t:sub(E.c + 1)
    elseif E.p < #E.doc.paras then
        para.t = para.t .. E.doc.paras[E.p + 1].t
        table.remove(E.doc.paras, E.p + 1)
    else
        return
    end
    E.changed()
end

-- Enter: a new paragraph; after a heading or large line it starts as normal text.
function E.enter(pageBreak)
    local para = E.para()
    local st = U.copy(para.st)
    st.sb, st.pb = 0, pageBreak == true
    if para.st.sz ~= "n" and E.c > #para.t then st.sz, st.fi = "n", false end
    local rest = para.t:sub(E.c)
    para.t = para.t:sub(1, E.c - 1)
    table.insert(E.doc.paras, E.p + 1, { t = rest, st = st })
    E.p, E.c = E.p + 1, 1
    E.changed()
end

function E.setStyle(key, value)
    E.para().st[key] = value
    E.para().st = D.style(E.para().st)
    E.changed()
end

function E.bump(key, d, lo, hi)
    local v = (E.para().st[key] or 0) + d
    E.setStyle(key, math.max(lo, math.min(hi, v)))
end

function E.layout(width, paged)
    if E.relayout or E.lw ~= width or E.lpaged ~= paged then
        E.lines, E.pageCount = LAY.build(E.doc, width, paged)
        E.lw, E.lpaged, E.relayout = width, paged, false
    end
    return E.lines
end

-- The line holding the cursor, and its index.
function E.cursorLine()
    local best, bi
    for i, line in ipairs(E.lines) do
        if line.p == E.p and not line.gap then
            if E.c >= line.a and (E.c <= line.b or (line.last and E.c == line.b + 1)) then return line, i end
            if E.c > line.b then best, bi = line, i end
        end
    end
    return best, bi
end

function E.scale(line) return line.sz == "l" and 2 or 1 end

function E.colOf(line) return line.x + (E.c - line.a) * E.scale(line) end

-- Puts the cursor on `line` nearest to column `col`.
function E.toLine(line, col)
    local s = E.scale(line)
    local c = line.a + math.floor((col - line.x) / s + 0.5)
    local hi = line.last and line.b + 1 or math.max(line.a, line.b)
    E.p, E.c = line.p, math.max(line.a, math.min(hi, c))
end

function E.vertical(step)
    local line, i = E.cursorLine()
    if not line then return end
    E.goal = E.goal or E.colOf(line)
    local j = i
    repeat j = j + step until not E.lines[j] or not E.lines[j].gap
    if E.lines[j] then E.toLine(E.lines[j], E.goal) end
end

function E.key(k, ctrl, shift)
    local para = E.para()
    if k == keys.left then
        E.goal = nil
        if E.c > 1 then E.c = E.c - 1 elseif E.p > 1 then E.p = E.p - 1 E.c = #E.para().t + 1 end
    elseif k == keys.right then
        E.goal = nil
        if E.c <= #para.t then E.c = E.c + 1 elseif E.p < #E.doc.paras then E.p, E.c = E.p + 1, 1 end
    elseif k == keys.up then E.vertical(-1)
    elseif k == keys.down then E.vertical(1)
    elseif k == keys.pageUp then for _ = 1, 10 do E.vertical(-1) end
    elseif k == keys.pageDown then for _ = 1, 10 do E.vertical(1) end
    elseif k == keys.home then
        E.goal = nil
        if ctrl then E.p, E.c = 1, 1 else local l = E.cursorLine() if l then E.c = l.a end end
    elseif k == keys["end"] then
        E.goal = nil
        if ctrl then E.p = #E.doc.paras E.c = #E.para().t + 1
        else local l = E.cursorLine() if l then E.c = l.last and l.b + 1 or math.max(l.a, l.b) end end
    elseif k == keys.backspace then E.backspace()
    elseif k == keys.delete then E.delete()
    elseif k == keys.enter or k == keys.numPadEnter then E.enter(ctrl)
    elseif k == keys.tab then E.bump("ind", shift and -1 or 1, 0, 4)
    else return false end
    return true
end

---------------------------------------------------------------- network core

-- Frames: { ws = 1, t = kind, s = sender id, d = next-hop id (nil: everyone) }.
--   h  hello { name, role, home, ver }        c  chunk { x, n, of, v }
--   a  ack { x, n }
-- Envelopes (routed, sent as chunks): { mid, k, from, fromName, to, toName, ttl, body }.
--   doc   body { doc }                  rcpt  body { mid, title, status }
--   sdir  body { name, entries }        dirq / dir  body { entries }
--   libq  body {}  ->  lib  body { name, entries }      (a server's library list)
--   getq  body { id, why }  ->  docx  body { id, doc | err }   (one library document)
-- A doc sent to a server whose library already has that title waits there for
-- review; rcpt statuses: held, delivered, in review, updated to vN, kept as T, declined.

N.id = os.getComputerID()
N.CHUNK = 2000
N.WINDOW = 4
N.RESEND_MS = 3000
N.TRIES = 8
N.ONLINE_MS = 35000
N.HELLO_MS = 10000
N.SDIR_MS = 20000
N.DIR_TTL_MS = 90000

N.neigh = {}       -- [id] = { id, name, role, home, link, seen, first }
N.out = {}         -- [x] = hop transfer
N.inx = {}         -- ["src:x"] = reassembly
N.finished = {}    -- ["src:x"] = time completed (late chunks are acked, not reused)
N.hold = {}        -- envelopes waiting for a route
N.seen = {}        -- [mid] = time (duplicates dropped)
N.dir = {}         -- server: [id] = { name, srv, via, hops, seen }; client: from dir replies
N.sent = {}        -- documents this computer sent: { mid, title, to, toName, at, status }
N.inq = {}         -- frames from the receiver coroutine: { frame, link }
N.txq = {}         -- frames for the worker to send: { link (nil = everywhere), frame }
N.jobs = {}
N.xcount = 0
N.lastHello, N.lastSdir, N.lastDirq = -math.huge, -math.huge, -math.huge
N.stats = { framesIn = 0, framesOut = 0, bytesOut = 0 }

function N.role() return A.isServer() and "server" or "client" end

function N.emit(link, frame)
    frame.ws, frame.s = 1, N.id
    N.txq[#N.txq + 1] = { link, frame }
end

function N.online(id)
    local n = N.neigh[id]
    return n and (U.now() - n.seen) < N.ONLINE_MS and n or nil
end

function N.hello(link)
    N.emit(link, { t = "h", name = A.name(), role = N.role(), home = A.set.home, ver = VERSION })
end

-- Starts carrying `env` to neighbour `hop`. `done(ok)` follows the last ack.
function N.carry(env, hop, done)
    local nb = N.online(hop)
    if not nb then return false end
    local data = U.ser(env)
    local chunks = {}
    for i = 1, math.max(1, math.ceil(#data / N.CHUNK)) do
        chunks[i] = data:sub((i - 1) * N.CHUNK + 1, i * N.CHUNK)
    end
    N.xcount = N.xcount + 1
    local x = N.xcount .. "." .. (U.now() % 100000)
    N.out[x] = { x = x, to = hop, link = nb.link, chunks = chunks, acked = {}, sentAt = {}, tries = {}, left = #chunks, done = done, env = env }
    return true
end

function N.pumpTransfers(now)
    for x, tr in pairs(N.out) do
        local window = tr.link and tr.link.kind == "rte" and 2 or N.WINDOW
        local wait = tr.link and tr.link.kind == "rte" and N.RESEND_MS * 2 or N.RESEND_MS
        local inFlight = 0
        for i = 1, #tr.chunks do
            if not tr.acked[i] and tr.sentAt[i] and now - tr.sentAt[i] < wait then inFlight = inFlight + 1 end
        end
        for i = 1, #tr.chunks do
            if inFlight >= window then break end
            if not tr.acked[i] and (not tr.sentAt[i] or now - tr.sentAt[i] >= wait) then
                tr.tries[i] = (tr.tries[i] or 0) + 1
                if tr.tries[i] > N.TRIES then
                    N.out[x] = nil
                    if tr.done then tr.done(false) end
                    break
                end
                local nb = N.neigh[tr.to]
                if nb then tr.link = nb.link end
                tr.sentAt[i] = now
                N.emit(tr.link, { t = "c", d = tr.to, x = x, n = i, of = #tr.chunks, v = tr.chunks[i] })
                inFlight = inFlight + 1
            end
        end
    end
end

function N.onAck(f)
    local tr = N.out[f.x]
    if not tr or tr.to ~= f.s or tr.acked[f.n] then return end
    tr.acked[f.n] = true
    tr.left = tr.left - 1
    if tr.left <= 0 then
        N.out[f.x] = nil
        if tr.done then tr.done(true) end
    end
end

function N.onChunk(f, link)
    if type(f.v) ~= "string" or type(f.n) ~= "number" or type(f.of) ~= "number" then return end
    local key = f.s .. ":" .. tostring(f.x)
    N.emit(link, { t = "a", d = f.s, x = f.x, n = f.n })
    if N.finished[key] then return end
    local r = N.inx[key]
    if not r then
        r = { parts = {}, got = 0, of = f.of, at = U.now() }
        N.inx[key] = r
    end
    r.at = U.now()
    if not r.parts[f.n] then
        r.parts[f.n] = f.v
        r.got = r.got + 1
    end
    if r.got >= r.of then
        N.inx[key] = nil
        N.finished[key] = U.now()
        local env = U.unser(table.concat(r.parts, "", 1, r.of))
        if type(env) == "table" and type(env.mid) == "string" then N.route(env, f.s) end
    end
end

function N.onHello(f, link)
    local fresh = not N.online(f.s)
    local nb = N.neigh[f.s] or { id = f.s, first = U.now() }
    nb.name = tostring(f.name or ("Computer " .. f.s))
    nb.role = f.role == "server" and "server" or "client"
    nb.home = tonumber(f.home)
    nb.link, nb.seen = link, U.now()
    N.neigh[f.s] = nb
    if fresh then
        N.hello(link)   -- answer at once so discovery doesn't wait a whole period
        if A.isServer() then SRV.connected(nb) end
        if nb.role == "server" and not A.isServer() and not A.set.home then
            A.set.home = nb.id
            A.saveSettings()
        end
        N.flushSoon = true
    end
    if A.isServer() and nb.role == "client" then
        N.dir[nb.id] = { name = nb.name, srv = N.id, via = nb.id, hops = 0, seen = U.now() }
    end
end

-- A frame from any link.
function N.onFrame(f, link)
    if type(f) ~= "table" or f.ws ~= 1 or type(f.s) ~= "number" or f.s == N.id then return end
    if f.d ~= nil and f.d ~= N.id then return end
    N.stats.framesIn = N.stats.framesIn + 1
    if f.t == "h" then N.onHello(f, link)
    elseif f.t == "c" then
        local nb = N.neigh[f.s]
        if nb then nb.seen, nb.link = U.now(), link end
        N.onChunk(f, link)
    elseif f.t == "a" then N.onAck(f) end
end

function N.envelope(kind, to, body, toName)
    return { mid = U.uid(), k = kind, from = N.id, fromName = A.name(), to = to, toName = toName, ttl = 12, body = body }
end

-- The neighbour to hand `env` to, or nil.
function N.nextHop(env)
    if N.online(env.to) then return env.to end
    if A.isServer() then
        local e = N.dir[env.to]
        if e and e.via ~= N.id and N.online(e.via) then return e.via end
        return nil
    end
    if A.set.home and N.online(A.set.home) then return A.set.home end
    for id, nb in pairs(N.neigh) do
        if nb.role == "server" and N.online(id) then return id end
    end
end

-- Sends `env` on its way, or holds it until a route turns up.
function N.forward(env)
    env.ttl = (env.ttl or 12) - 1
    if env.ttl < 0 then
        if A.isServer() then SRV.log(env, "failed", "too many hops") end
        return
    end
    local hop = N.nextHop(env)
    if not hop then
        N.holdEnv(env)
        return
    end
    local started = N.carry(env, hop, function(ok)
        if not ok then
            env.ttl = env.ttl + 1
            N.holdEnv(env)
        elseif A.isServer() and env.k == "doc" then
            SRV.log(env, hop == env.to and "delivered" or "forwarded", N.neigh[hop] and N.neigh[hop].name)
        end
        if env.from == N.id and env.k == "doc" then N.markSent(env.mid, ok and "on its way" or "waiting") end
    end)
    if not started then
        env.ttl = env.ttl + 1
        N.holdEnv(env)
    end
end

function N.holdEnv(env)
    for _, h in ipairs(N.hold) do if h.mid == env.mid then return end end
    N.hold[#N.hold + 1] = env
    if A.isServer() then
        if env.k == "doc" and not env.heldNoted then
            env.heldNoted = true
            SRV.log(env, "held", "waiting for " .. tostring(env.toName or env.to))
            if env.from ~= N.id then N.receipt(env, "held") end
        end
        SRV.saveSpool()
    elseif env.from == N.id and env.k == "doc" then
        N.markSent(env.mid, "waiting")
    end
end

function N.flushHold()
    local pending = N.hold
    N.hold = {}
    local moved = false
    for _, env in ipairs(pending) do
        if N.nextHop(env) then
            env.ttl = env.ttl + 1   -- forward takes it off again
            N.forward(env)
            moved = true
        else
            N.hold[#N.hold + 1] = env
        end
    end
    if moved and A.isServer() then SRV.saveSpool() end
end

function N.receipt(env, status)
    N.notify(env.from, env.fromName, env.mid, env.body and env.body.title, status)
end

-- Tells the sender of document `mid` what became of it.
function N.notify(to, toName, mid, title, status)
    if type(to) ~= "number" or to == N.id then return end
    N.forward(N.envelope("rcpt", to, { mid = mid, title = title, status = status }, toName))
end

function N.markSent(mid, status)
    for _, s in ipairs(N.sent) do if s.mid == mid then s.status = status s.at2 = U.now() end end
    A.dirty = true
end

-- An envelope that came in (from neighbour `hop`).
function N.route(env, hop)
    if N.seen[env.mid] then return end
    N.seen[env.mid] = U.now()
    if env.to == N.id or (env.to == nil and env.k == "sdir") then
        N.deliver(env, hop)
    elseif A.isServer() then
        N.forward(env)
    end
end

function N.deliver(env, hop)
    local b = type(env.body) == "table" and env.body or {}
    if env.k == "doc" then
        local from = { name = env.fromName or "?", id = env.from, at = U.now(), via = hop ~= env.from and hop or nil }
        local incoming = A.isServer() and D.clean(b.doc)
        local match = incoming and D.findTitle(incoming.title)
        if match then
            -- same name as a library document: the server's keeper decides
            local staged = D.stage(incoming, from)
            if staged then
                A.inboxAdd({ kind = "update", docId = match.id, stagedId = staged, title = incoming.title,
                    from = env.from, fromName = env.fromName, mid = env.mid, at = U.now() })
                N.receipt(env, "in review")
                SRV.log(env, "in review", "same name as a library document")
            end
            return
        end
        local doc = D.import(b.doc, from)
        if doc then
            A.inboxAdd({ kind = "doc", docId = doc.id, title = doc.title, from = env.from, fromName = env.fromName, at = U.now() })
            N.receipt(env, "delivered")
            if A.isServer() then SRV.log(env, "delivered", "to this server") end
        end
    elseif env.k == "rcpt" then
        N.markSent(b.mid, (b.status == "held" or type(b.status) ~= "string") and "held at server" or b.status)
    elseif env.k == "sdir" and A.isServer() then
        SRV.merge(hop, b)
    elseif env.k == "dirq" and A.isServer() then
        local reply = N.envelope("dir", env.from, { entries = SRV.entries(nil) }, env.fromName)
        N.forward(reply)
    elseif env.k == "dir" then
        N.dir = {}
        for _, e in ipairs(b.entries or {}) do
            if type(e) == "table" and tonumber(e.id) then
                N.dir[tonumber(e.id)] = { name = tostring(e.name or "?"), srv = tonumber(e.srv), hops = tonumber(e.hops) or 0, seen = U.now() }
            end
        end
        A.dirty = true
    elseif env.k == "libq" and A.isServer() then
        N.forward(N.envelope("lib", env.from, { name = A.name(), entries = D.catalogue() }, env.fromName))
    elseif env.k == "getq" and A.isServer() then
        -- only ids in the index: never a path from the network
        local id = type(b.id) == "string" and D.index[b.id] and b.id
        local doc = id and D.load(id)
        N.forward(N.envelope("docx", env.from, { id = b.id, doc = doc, err = not doc and "gone" or nil }, env.fromName))
        if doc then
            SRV.log({ body = { title = doc.title }, from = N.id, fromName = A.name(), to = env.from, toName = env.fromName },
                b.why == "download" and "downloaded" or "previewed", "library")
        end
    elseif env.k == "lib" then
        LIB.onList(env.from, b)
    elseif env.k == "docx" then
        LIB.onDoc(env.from, b)
    end
end

-- Sends document `id` to computer `to`.
function N.sendDoc(id, to, toName)
    local doc = D.load(id)
    if not doc then return false, "no such document" end
    local env = N.envelope("doc", to, { doc = doc, title = doc.title }, toName)
    table.insert(N.sent, 1, { mid = env.mid, title = doc.title, to = to, toName = toName, at = U.now(), status = "sending" })
    while #N.sent > 30 do table.remove(N.sent) end
    N.seen[env.mid] = U.now()
    env.ttl = env.ttl + 1
    N.forward(env)
    return true
end

-- Everyone this computer can send to: neighbours first, then the directory.
function N.recipients()
    local list, have = {}, {}
    for id, nb in pairs(N.neigh) do
        if N.online(id) then
            list[#list + 1] = { id = id, name = nb.name, role = nb.role, where = nb.link and nb.link.kind or "?", online = true }
            have[id] = true
        end
    end
    for id, e in pairs(N.dir) do
        if not have[id] and id ~= N.id then
            list[#list + 1] = { id = id, name = e.name, role = "client", where = e.srv and ("server " .. e.srv) or "via server", online = false }
        end
    end
    table.sort(list, function(a, b)
        if a.online ~= b.online then return a.online end
        return a.name:lower() < b.name:lower()
    end)
    return list
end

-- Housekeeping, about ten times a second.
function N.tick(now)
    if now - N.lastHello >= N.HELLO_MS then
        N.lastHello = now
        N.hello(nil)
    end
    N.pumpTransfers(now)
    for key, r in pairs(N.inx) do if now - r.at > 60000 then N.inx[key] = nil end end
    for key, t in pairs(N.finished) do if now - t > 120000 then N.finished[key] = nil end end
    for mid, t in pairs(N.seen) do if now - t > 600000 then N.seen[mid] = nil end end
    if N.flushSoon or now - (N.lastFlush or 0) >= 2000 then
        N.flushSoon, N.lastFlush = false, now
        if #N.hold > 0 then N.flushHold() end
    end
    if A.isServer() then
        SRV.tick(now)
    elseif now - N.lastDirq >= 30000 then
        local hop = N.nextHop({ to = -1 })
        if hop then
            N.lastDirq = now
            N.forward(N.envelope("dirq", hop, {}))
        end
    end
end

---------------------------------------------------------------- Wordserver

SRV.history = {}     -- [id] = { id, name, role, first, last, visits }
SRV.transfers = {}   -- newest first: { at, title, from, fromName, to, toName, action, note }
SRV.logPath = ROOT .. "/server/log.lua"
SRV.spoolPath = ROOT .. "/server/spool.lua"

function SRV.load()
    local t = U.loadTable(SRV.logPath, {})
    SRV.history = type(t.history) == "table" and t.history or {}
    SRV.transfers = type(t.transfers) == "table" and t.transfers or {}
    for id, h in pairs(SRV.history) do
        if h.role == "client" and type(h.last) == "number" and not N.dir[id] then
            N.dir[id] = { name = tostring(h.name), srv = N.id, via = id, hops = 0, seen = h.last }
        end
    end
    local spool = U.loadTable(SRV.spoolPath, {})
    for _, env in ipairs(spool) do
        if type(env) == "table" and type(env.mid) == "string" then N.hold[#N.hold + 1] = env end
    end
end

function SRV.save()
    U.write(SRV.logPath, U.ser({ history = SRV.history, transfers = SRV.transfers }))
    SRV.dirty = false
end

function SRV.saveSpool() U.write(SRV.spoolPath, U.ser(N.hold)) end

function SRV.connected(nb)
    local h = SRV.history[nb.id] or { id = nb.id, first = U.now(), visits = 0 }
    h.name, h.role, h.last = nb.name, nb.role, U.now()
    h.visits = h.visits + 1
    h.via = nb.link and nb.link.kind
    SRV.history[nb.id] = h
    SRV.dirty = true
    A.dirty = true
end

function SRV.log(env, action, note)
    table.insert(SRV.transfers, 1, {
        at = U.now(), title = env.body and env.body.title or "?", from = env.from, fromName = env.fromName,
        to = env.to, toName = env.toName or (N.dir[env.to] and N.dir[env.to].name), action = action, note = note,
    })
    while #SRV.transfers > 200 do table.remove(SRV.transfers) end
    SRV.dirty = true
    A.dirty = true
end

-- Directory entries to advertise, leaving out those learned from `except` (split horizon).
function SRV.entries(except)
    local out = { { id = N.id, name = A.name(), srv = N.id, hops = 0 } }
    for id, e in pairs(N.dir) do
        if e.via ~= except and e.hops < 6 and id ~= N.id then
            out[#out + 1] = { id = id, name = e.name, srv = e.srv, hops = e.hops }
        end
    end
    return out
end

-- A neighbour server `from` advertised its directory.
function SRV.merge(from, body)
    local now = U.now()
    for _, e in ipairs(type(body.entries) == "table" and body.entries or {}) do
        local id, hops = tonumber(e.id), (tonumber(e.hops) or 0) + 1
        if id and id ~= N.id then
            local cur = N.dir[id]
            if not cur or cur.via == from or hops < cur.hops or SRV.stale(cur, now) then
                N.dir[id] = { name = tostring(e.name or "?"), srv = tonumber(e.srv) or from, via = from, hops = hops, seen = now }
            end
        end
    end
    N.flushSoon = true
    A.dirty = true
end

-- A directory entry that has gone quiet: a computer at home here is kept for a
-- week (documents for it wait here), one learned from another server 90 s.
function SRV.stale(e, now)
    return now - e.seen > (e.hops == 0 and 7 * 86400000 or N.DIR_TTL_MS)
end

function SRV.tick(now)
    for id, e in pairs(N.dir) do
        if e.hops == 0 and N.online(id) then e.seen = now end
        if SRV.stale(e, now) then N.dir[id] = nil end
    end
    if now - N.lastSdir >= N.SDIR_MS then
        N.lastSdir = now
        for id, nb in pairs(N.neigh) do
            if nb.role == "server" and N.online(id) then
                local env = N.envelope("sdir", nil, { name = A.name(), entries = SRV.entries(id) })
                N.seen[env.mid] = now
                N.carry(env, id)
            end
        end
    end
    if SRV.dirty and now - (SRV.savedAt or 0) > 10000 then
        SRV.savedAt = now
        SRV.save()
    end
end

-- Run at boot: a startup file that opens this program as a server.
SRV.BOOT = "/startup/wordserver.lua"

function SRV.bootOn() return fs.exists(SRV.BOOT) end

function SRV.setBoot(on)
    if on then
        local prog = shell and shell.getRunningProgram() or "wordshare"
        U.write(SRV.BOOT, "-- Written by Wordshare: starts the Wordserver at boot.\nshell.run(" .. string.format("%q", "/" .. prog) .. ", \"--server\")\n")
    elseif fs.exists(SRV.BOOT) then
        fs.delete(SRV.BOOT)
    end
end

---------------------------------------------------------------- transports (worker side)

-- Discovered links: C:EE data pins, the rack fabric, modems, Exchange data links.
T.pins, T.fabric, T.modems = {}, false, {}
T.relay, T.rte = nil, {}     -- rte: [linkId] = { link, partnerId, channel }
T.trunkTry = {}              -- [stationId] = last open attempt (ms)
T.lastScan = -math.huge
T.phone = nil

function T.hasCee() return type(cee) == "table" end

function T.scan()
    T.pins = {}
    if T.hasCee() then
        local ok, n = pcall(cee.getSignalCount)
        for pin = 1, (ok and tonumber(n)) or 0 do
            local okD, isData = pcall(cee.isDataPin, pin)
            if okD and isData then T.pins[#T.pins + 1] = pin end
        end
        T.fabric = pcall(cee.fabricPeers) and true or false
    end
    T.modems = {}
    if A.set.rednet and rednet then
        for _, side in ipairs(peripheral.getNames()) do
            if peripheral.getType(side) == "modem" then
                pcall(rednet.open, side)
                T.modems[#T.modems + 1] = side
            end
        end
    end
    T.relay = peripheral.find and peripheral.find("cio_comms_relay") or nil
    T.phone = peripheral.find and peripheral.find("cio_telephone") or nil
    T.lastScan = U.now()
end

function T.linkCount() return #T.pins + (T.fabric and 1 or 0) + #T.modems + (function() local n = 0 for _ in pairs(T.rte) do n = n + 1 end return n end)() end

-- Sends one frame; link nil = every link.
function T.send(link, frame)
    N.stats.framesOut = N.stats.framesOut + 1
    if link == nil then
        for _, pin in ipairs(T.pins) do pcall(cee.send, pin, frame) end
        if T.fabric then pcall(cee.fabricBroadcast, frame) end
        if #T.modems > 0 then pcall(rednet.broadcast, frame, "wordshare") end
        if T.relay then
            local text = U.ser(frame)
            for id in pairs(T.rte) do pcall(T.relay.sendData, id, text) end
        end
        return
    end
    if link.kind == "pin" then pcall(cee.send, link.pin, frame)
    elseif link.kind == "fabric" then
        if frame.d then pcall(cee.fabricSend, frame.d, frame) else pcall(cee.fabricBroadcast, frame) end
    elseif link.kind == "rednet" then
        if frame.d then pcall(rednet.send, frame.d, frame, "wordshare") else pcall(rednet.broadcast, frame, "wordshare") end
    elseif link.kind == "rte" and T.relay then pcall(T.relay.sendData, link.link, U.ser(frame)) end
end

-- Server: keeps a data link open to each trunk station ID.
function T.trunks(now)
    if not (A.isServer() and T.relay) then return end
    for _, sid in ipairs(A.set.trunks) do
        local up = false
        for _, l in pairs(T.rte) do if l.partnerId == sid then up = true end end
        if not up and now - (T.trunkTry[sid] or -math.huge) > 15000 then
            T.trunkTry[sid] = now
            local ok, id, ch = pcall(T.relay.openData, sid)
            if ok and id then
                T.rte[id] = { link = id, partnerId = sid, channel = ch, opener = true, since = now }
                N.hello({ kind = "rte", link = id })
            else
                T.trunkErr = T.trunkErr or {}
                T.trunkErr[sid] = ok and tostring(ch) or tostring(id)
            end
        end
    end
end

-- Exchange events from the receiver coroutine.
function T.relayEvent(ev)
    local e = ev[1]
    if e == "comms_relay_data_open" then
        T.rte[ev[3]] = { link = ev[3], partnerId = ev[4], channel = ev[5], opener = ev[6], since = U.now() }
        N.inq[#N.inq + 1] = { "hello-rte", ev[3] }
    elseif e == "comms_relay_data_close" then
        T.rte[ev[3]] = nil
    end
    A.dirty = true
end

---------------------------------------------------------------- fax

FAX.log = {}      -- newest first: { at, dir = "out"|"in", number, title, status }
FAX.busy = nil

function FAX.add(dir, number, title, status)
    table.insert(FAX.log, 1, { at = U.now(), dir = dir, number = tostring(number or "?"), title = title, status = status })
    while #FAX.log > 20 do table.remove(FAX.log) end
    A.dirty = true
end

-- Sends document `id` to telephone `number` (a job: runs on the worker).
function FAX.send(id, number)
    if not T.phone then return A.status("No CIO telephone is cabled to this computer.", "err") end
    local doc = D.load(id)
    if not doc then return end
    local ok, started, why = pcall(T.phone.fax, number, { title = doc.title, owner = doc.owner.name, pages = FAX.pages(doc) })
    if not ok then
        A.status("Fax failed: " .. tostring(started), "err")
    elseif started then
        FAX.busy = { number = number, title = doc.title }
        FAX.add("out", number, doc.title, "dialling")
        A.status("Faxing " .. doc.title .. " to " .. number .. "...", "ok")
    else
        A.status("Fax not sent: " .. tostring(why):gsub("_", " "), "err")
    end
end

function FAX.pages(doc)
    local out = {}
    for i, page in ipairs(LAY.pages(doc)) do
        local last = #page
        while last > 1 and page[last] == "" do last = last - 1 end
        out[i] = table.concat(page, "\n", 1, last)
    end
    return out
end

-- A fax that arrived becomes a document: each printed line a paragraph, pages kept apart.
function FAX.toDoc(fax, number, label)
    local paras = {}
    for i, page in ipairs(type(fax.pages) == "table" and fax.pages or {}) do
        local first = true
        for line in (tostring(page) .. "\n"):gmatch("([^\n]*)\n") do
            paras[#paras + 1] = { t = line, st = { pb = first and i > 1 } }
            first = false
        end
    end
    local title = (type(fax.title) == "string" and fax.title ~= "") and fax.title or ("Fax from " .. tostring(number))
    local owner = (type(fax.owner) == "string" and fax.owner ~= "") and fax.owner or tostring(label ~= "" and label or number)
    local doc = D.clean({ title = title, owner = { name = owner }, paras = paras })
    return D.import(doc, { name = (label and label ~= "") and label or tostring(number), at = U.now(), via = "fax " .. tostring(number) })
end

-- Telephone events from the receiver coroutine.
function FAX.event(ev)
    local e = ev[1]
    if e == "telephone_fax_ring" then
        if A.set.answerFax then
            N.jobs[#N.jobs + 1] = function() if T.phone then pcall(T.phone.answer) end end
            A.status("Receiving a fax from " .. tostring(ev[3]) .. "...", "ok")
        end
    elseif e == "telephone_fax_incoming" then
        FAX.add("in", ev[3], ev[5], "receiving")
    elseif e == "telephone_fax" then
        local doc = FAX.toDoc(type(ev[5]) == "table" and ev[5] or {}, ev[3], ev[4])
        if doc then
            A.inboxAdd({ kind = "fax", docId = doc.id, title = doc.title, fromName = "Fax " .. tostring(ev[3]), at = U.now() })
            FAX.add("in", ev[3], doc.title, "received")
            A.sound("receive")
        end
    elseif e == "telephone_fax_start" then
        if FAX.log[1] then FAX.log[1].status = "sending" end
    elseif e == "telephone_fax_sent" then
        FAX.busy = nil
        if FAX.log[1] then FAX.log[1].status = "sent" end
        A.status("Fax sent to " .. tostring(ev[3]) .. ".", "ok")
        A.sound("done")
    elseif e == "telephone_fax_failed" then
        FAX.busy = nil
        if FAX.log[1] then FAX.log[1].status = tostring(ev[4]):gsub("_", " ") end
        A.status("Fax to " .. tostring(ev[3]) .. " failed: " .. tostring(ev[4]):gsub("_", " "), "err")
    end
    A.dirty = true
end

---------------------------------------------------------------- library (a writer browsing a Wordserver)

LIB.srv = nil      -- the server picked to browse (nil: home, else the first one heard)
LIB.list = nil     -- { srv, name, entries, at }
LIB.docs = {}      -- ["srv:id"] = fetched document
LIB.want = nil     -- { srv, id, download, at }: a fetch waiting for its reply
LIB.askedAt, LIB.askedSrv = -math.huge, nil

-- Wordservers this computer can browse: the ones it hears, then any its home server knows.
function LIB.servers()
    local out, have = {}, {}
    for id, nb in pairs(N.neigh) do
        if nb.role == "server" and N.online(id) then
            out[#out + 1] = { id = id, name = nb.name, near = true }
            have[id] = true
        end
    end
    for id, e in pairs(N.dir) do
        if not have[id] and e.srv == id and id ~= N.id then out[#out + 1] = { id = id, name = e.name } have[id] = true end
    end
    table.sort(out, function(a, b)
        if (a.id == A.set.home) ~= (b.id == A.set.home) then return a.id == A.set.home end
        if (a.near or false) ~= (b.near or false) then return a.near or false end
        return a.name:lower() < b.name:lower()
    end)
    return out
end

function LIB.current()
    local list = LIB.servers()
    for _, s in ipairs(list) do if s.id == LIB.srv then return s end end
    return list[1]
end

-- Asks the current server for its library (at most every 15 s unless `force`).
function LIB.refresh(force)
    local s = LIB.current()
    if not s then return false end
    local now = U.now()
    if not force and LIB.askedSrv == s.id and now - LIB.askedAt < 15000 then return true end
    LIB.askedAt, LIB.askedSrv = now, s.id
    N.jobs[#N.jobs + 1] = function() N.forward(N.envelope("libq", s.id, {}, s.name)) end
    os.queueEvent("ws_job")
    return true
end

function LIB.onList(from, b)
    local entries = {}
    for _, e in ipairs(type(b.entries) == "table" and b.entries or {}) do
        if type(e) == "table" and type(e.id) == "string" then
            entries[#entries + 1] = {
                id = e.id, title = tostring(e.title or "?"),
                owner = { name = tostring(type(e.owner) == "table" and e.owner.name or "?") },
                modified = tonumber(e.modified) or 0, words = tonumber(e.words) or 0,
                pages = tonumber(e.pages) or 1, pageless = e.pageless == true, rev = tonumber(e.rev) or 1,
            }
        end
        if #entries >= 300 then break end
    end
    LIB.list = { srv = from, name = tostring(b.name or ("Wordserver " .. from)), entries = entries, at = U.now() }
    A.dirty = true
end

-- The current server's library, in the Docs tab's order ({} until it answers).
function LIB.sorted()
    local s = LIB.current()
    if not (s and LIB.list and LIB.list.srv == s.id) then return {} end
    local list = {}
    for i, e in ipairs(LIB.list.entries) do list[i] = e end
    return D.sortList(list)
end

function LIB.entry(id)
    for _, e in ipairs(LIB.list and LIB.list.entries or {}) do if e.id == id then return e end end
end

-- Previews (download false) or downloads library document `id`.
function LIB.open(id, download)
    local srv = LIB.list and LIB.list.srv
    local e = LIB.entry(id)
    if not (srv and e) then return end
    local cached = LIB.docs[srv .. ":" .. id]
    if cached and cached.modified == e.modified and cached.rev == e.rev then return LIB.got(srv, cached, download) end
    LIB.want = { srv = srv, id = id, download = download, at = U.now() }
    local name = LIB.list.name
    N.jobs[#N.jobs + 1] = function() N.forward(N.envelope("getq", srv, { id = id, why = download and "download" or "preview" }, name)) end
    os.queueEvent("ws_job")
    A.status((download and "Downloading " or "Fetching ") .. e.title .. " from " .. name .. "...", "info")
end

-- A library document is here: show it, or keep a copy.
function LIB.got(srv, doc, download)
    local name = (LIB.list and LIB.list.srv == srv and LIB.list.name) or ("Wordserver " .. srv)
    if download then
        local copy = D.import(doc, { name = name, id = srv, at = U.now(), via = "library" })
        if copy then
            A.status("Downloaded " .. copy.title .. " to your documents.", "ok")
            A.sound("done")
        end
        return copy
    end
    V.openViewer({ tab = "docs", kind = "library", doc = doc, srv = srv, srvName = name })
    A.status("Previewing " .. doc.title .. ". D downloads it.", "info")
end

function LIB.onDoc(from, b)
    if type(b.id) ~= "string" then return end
    local want = LIB.want
    local mine = want and want.srv == from and want.id == b.id
    local doc = type(b.doc) == "table" and D.clean(b.doc)
    if not doc then
        if mine then
            LIB.want = nil
            A.status("That document is no longer in the library.", "err")
            LIB.refresh(true)
        end
        return
    end
    doc.id = b.id
    local n = 0
    for _ in pairs(LIB.docs) do n = n + 1 end
    if n >= 12 then LIB.docs = {} end
    LIB.docs[from .. ":" .. b.id] = doc
    if mine then
        LIB.want = nil
        LIB.got(from, doc, want.download)
    end
    A.dirty = true
end

---------------------------------------------------------------- inbox + status + sound

A.inboxPath = ROOT .. "/inbox.lua"
A.inbox = {}

function A.inboxAdd(item)
    item.unread = true
    table.insert(A.inbox, 1, item)
    while #A.inbox > 100 do table.remove(A.inbox) end
    U.write(A.inboxPath, U.ser(A.inbox))
    A.status("New in your inbox: " .. tostring(item.title) .. " from " .. tostring(item.fromName), "ok")
    A.sound("receive")
    A.dirty = true
end

function A.saveInbox() U.write(A.inboxPath, U.ser(A.inbox)) end

function A.unread()
    local n = 0
    for _, i in ipairs(A.inbox) do if i.unread then n = n + 1 end end
    return n
end

A.msg, A.msgKind, A.msgAt = "", "info", 0
function A.status(msg, kind)
    A.msg, A.msgKind, A.msgAt = msg, kind or "info", U.now()
    A.dirty = true
end

-- Sounds play on the worker: speaker calls are C:EE main-thread calls.
A.SOUNDS = {
    key = { cee = "computercraft_cee_addon:keyboard_key", volume = 0.4, notes = { { "hat", 20 } } },
    send = { cee = "computercraft_cee_addon:keyboard_space", notes = { { "chime", 12 }, { "chime", 16 } } },
    receive = { cee = "computercraft_cee_addon:relay", notes = { { "chime", 19 }, { "bell", 14 } } },
    done = { notes = { { "chime", 19 } } },
    error = { notes = { { "bass", 6 }, { "bass", 1 } } },
    jingle = { notes = { { "chime", 12 } } },
}
A.speakers = nil

function A.findSpeakers()
    local list = {}
    if T.hasCee() and type(cee.getSpeaker) == "function" then
        local okN, n = pcall(cee.getSignalCount)
        for pin = 1, (okN and tonumber(n)) or 0 do
            local ok, sp = pcall(cee.getSpeaker, pin)
            if ok and type(sp) == "table" then list[#list + 1] = sp end
        end
    end
    for _, sp in ipairs({ peripheral.find("speaker") }) do list[#list + 1] = sp end
    A.speakers = list
end

function A.sound(name, pitch)
    if not A.set.sound then return end
    N.jobs[#N.jobs + 1] = function()
        if not A.speakers then A.findSpeakers() end
        local s = A.SOUNDS[name]
        if not s then return end
        for _, sp in ipairs(A.speakers) do
            if T.hasCee() and s.cee then
                pcall(sp.playSound, s.cee, s.volume or 1, 1)
            else
                for _, n in ipairs(s.notes) do pcall(sp.playNote, n[1], s.volume or 1, pitch or n[2]) end
            end
        end
    end
    os.queueEvent("ws_job")
end

---------------------------------------------------------------- screen

-- Cream and mint. Pure white is avoided so the C:EE mouse pointer stays visible.
local C = {
    paper = colours.white, cream = colours.orange, creamDk = colours.magenta, creamLt = colours.yellow,
    desk = colours.lightBlue, deskDk = colours.lime, brand = colours.green, heading = colours.cyan,
    ink = colours.grey, muted = colours.lightGrey, coral = colours.pink, danger = colours.red,
    rule = colours.brown, dark = colours.black, link = colours.blue, sel = colours.purple,
}
G.PALETTE = {
    [colours.white] = 0xFBF7EC, [colours.orange] = 0xF2E8D0, [colours.magenta] = 0xDCCDAA,
    [colours.yellow] = 0xF8F1E1, [colours.lightBlue] = 0xCDE9D9, [colours.lime] = 0x93CBAE,
    [colours.green] = 0x3D8A67, [colours.cyan] = 0x2D6A56, [colours.grey] = 0x3A3631,
    [colours.lightGrey] = 0x8E897C, [colours.pink] = 0xE39A84, [colours.red] = 0xBF5649,
    [colours.brown] = 0xC9BB98, [colours.black] = 0x25231F, [colours.blue] = 0x5B8CAA,
    [colours.purple] = 0xDCF0E4,
}

G.native = term.current()
G.W, G.H = G.native.getSize()
G.buf = window.create(G.native, 1, 1, G.W, G.H, false)

function G.palette(on)
    for c, hex in pairs(G.PALETTE) do
        if on then
            G.native.setPaletteColour(c, hex)
            G.buf.setPaletteColour(c, hex)
        else
            G.native.setPaletteColour(c, term.nativePaletteColour(c))
        end
    end
end

function G.resize()
    G.W, G.H = G.native.getSize()
    G.buf.reposition(1, 1, G.W, G.H)
    E.relayout = true
end

function G.fill(x, y, w, h, bg)
    if w <= 0 or h <= 0 then return end
    G.buf.setBackgroundColour(bg)
    local s = (" "):rep(w)
    for row = y, y + h - 1 do
        G.buf.setCursorPos(x, row)
        G.buf.write(s)
    end
end

function G.put(x, y, s, fg, bg)
    if bg then G.buf.setBackgroundColour(bg) end
    G.buf.setTextColour(fg)
    G.buf.setCursorPos(x, y)
    G.buf.write(s)
end

function G.centre(y, s, fg, bg)
    G.put(math.max(1, math.floor((G.W - #s) / 2) + 1), y, s, fg, bg)
end

-- Clickable zones for this frame: { x1, x2, y, id, arg }.
G.hits = {}
function G.hit(x1, x2, y, id, arg) G.hits[#G.hits + 1] = { x1 = x1, x2 = x2, y = y, id = id, arg = arg } end
function G.find(x, y)
    for i = #G.hits, 1, -1 do
        local h = G.hits[i]
        if y == h.y and x >= h.x1 and x <= h.x2 then return h end
    end
end

-- A button: returns the x after it.
function G.button(x, y, label, id, style, arg)
    local fg, bg = C.ink, C.creamDk
    if style == "primary" then fg, bg = C.paper, C.brand
    elseif style == "on" then fg, bg = C.paper, C.heading
    elseif style == "danger" then fg, bg = C.paper, C.danger
    elseif style == "soft" then fg, bg = C.heading, C.creamLt
    elseif style == "off" then fg, bg = C.muted, C.cream end
    local s = " " .. label .. " "
    G.put(x, y, s, fg, bg)
    G.hit(x, x + #s - 1, y, id, arg)
    return x + #s
end

---------------------------------------------------------------- views

V.TABS = {
    { id = "docs", label = "Docs", key = keys.f1 },
    { id = "write", label = "Write", key = keys.f2 },
    { id = "share", label = "Share", key = keys.f3 },
    { id = "inbox", label = "Inbox", key = keys.f4 },
    { id = "server", label = "Server", key = keys.f5, server = true },
    { id = "setup", label = "Setup", key = keys.f6 },
}
V.tab = "docs"
V.sel = { docs = 1, lib = 1, share = 1, inbox = 1, server = 1 }
V.scroll = { docs = 0, lib = 0, share = 0, inbox = 0, server = 0 }
V.serverTab = "online"
V.shareDoc = nil

function V.tabs()
    local out = {}
    for _, t in ipairs(V.TABS) do if not t.server or A.isServer() then out[#out + 1] = t end end
    return out
end

function V.tabLabel(t)
    if t.id == "inbox" and A.unread() > 0 then return t.label .. " " .. A.unread() end
    return t.label
end

function V.drawTop()
    G.fill(1, 1, G.W, 1, C.brand)
    local total = 0
    for _, t in ipairs(V.tabs()) do total = total + #V.tabLabel(t) + 2 end
    local x = 14
    if 13 + total <= G.W then
        G.put(2, 1, "\4 Wordshare", C.creamLt, C.brand)
    else
        G.put(2, 1, "\4", C.creamLt, C.brand)
        x = 4
    end
    for _, t in ipairs(V.tabs()) do
        local label = V.tabLabel(t)
        local s = " " .. label .. " "
        if x + #s > G.W + 1 then break end
        local active = V.tab == t.id
        G.put(x, 1, s, active and C.brand or C.paper, active and C.creamLt or C.brand)
        G.hit(x, x + #s - 1, 1, "tab", t.id)
        x = x + #s
    end
end

function V.drawStatus()
    local y = G.H
    G.fill(1, y, G.W, 1, C.cream)
    local right = A.name() .. " #" .. N.id
    if A.isServer() then right = "Wordserver " .. right end
    local links = T.linkCount()
    local dot = links > 0 and "\7" or "\7"
    local msg = A.msg
    if msg == "" or U.now() - A.msgAt > 15000 then msg = V.hint or "" end
    local fg = A.msgKind == "err" and C.danger or (A.msgKind == "ok" and C.heading or C.muted)
    if U.now() - A.msgAt > 15000 then fg = C.muted end
    local rw = #right + 3
    G.put(2, y, U.clip(msg, G.W - rw - 2), fg, C.cream)
    G.put(G.W - rw + 1, y, dot, links > 0 and C.brand or C.coral, C.cream)
    G.put(G.W - rw + 3, y, right, C.ink, C.cream)
end

-- A list area rows y1..y2 with selection and scroll; draws via row(i, y, selected).
function V.list(key, count, y1, y2, row)
    local h = y2 - y1 + 1
    V.sel[key] = math.max(1, math.min(count, V.sel[key] or 1))
    if V.sel[key] < V.scroll[key] + 1 then V.scroll[key] = V.sel[key] - 1 end
    if V.sel[key] > V.scroll[key] + h then V.scroll[key] = V.sel[key] - h end
    V.scroll[key] = math.max(0, math.min(math.max(0, count - h), V.scroll[key]))
    for r = 0, h - 1 do
        local i = V.scroll[key] + r + 1
        local y = y1 + r
        if i <= count then
            local selected = i == V.sel[key]
            G.fill(1, y, G.W, 1, selected and C.sel or (r % 2 == 0 and C.paper or C.creamLt))
            row(i, y, selected)
            G.hit(1, G.W, y, "row:" .. key, i)
        else
            G.fill(1, y, G.W, 1, C.creamLt)
        end
    end
    V.listArea = { key = key, y1 = y1, y2 = y2, count = count }
end

-- Documents ------------------------------------------------------------------

-- A grid of tiles, rows y1..y2, selection and scroll like V.list; draws via tile(i, x, y, selected).
V.TILE_W, V.TILE_H = 12, 5     -- 11 columns and a gap; the page icon is 5x3 cells (about square)
function V.grid(key, count, y1, y2, tile)
    local cols = math.max(1, math.floor((G.W - 1) / V.TILE_W))
    local rows = math.max(1, math.floor((y2 - y1 + 1) / V.TILE_H))
    local total = math.ceil(count / cols)
    V.sel[key] = math.max(1, math.min(count, V.sel[key] or 1))
    V.scroll[key] = V.scroll[key] or 0
    local srow = math.floor((V.sel[key] - 1) / cols)
    if srow < V.scroll[key] then V.scroll[key] = srow end
    if srow >= V.scroll[key] + rows then V.scroll[key] = srow - rows + 1 end
    V.scroll[key] = math.max(0, math.min(math.max(0, total - rows), V.scroll[key]))
    G.fill(1, y1, G.W, y2 - y1 + 1, C.creamLt)
    local x0 = math.floor((G.W - (cols * V.TILE_W - 1)) / 2) + 1
    for r = 0, rows - 1 do
        for c = 0, cols - 1 do
            local i = (V.scroll[key] + r) * cols + c + 1
            if i <= count then
                local x, y = x0 + c * V.TILE_W, y1 + r * V.TILE_H
                tile(i, x, y, i == V.sel[key])
                for yy = y, y + V.TILE_H - 1 do G.hit(x, x + V.TILE_W - 2, yy, "row:" .. key, i) end
            end
        end
    end
    if V.scroll[key] > 0 then G.put(G.W, y1, "\30", C.muted, C.creamLt) end
    if V.scroll[key] + rows < total then G.put(G.W, y2, "\31", C.muted, C.creamLt) end
    V.listArea = { key = key, y1 = y1, y2 = y2, count = count, cols = cols }
end

-- One document tile: a little sheet of paper, the title, then owner and age.
function V.docTile(s, x, y, selected, lib)
    local bg = selected and C.sel or C.creamLt
    G.fill(x, y, V.TILE_W - 1, V.TILE_H, bg)
    local P, B, L, H = colours.toBlit(C.paper), colours.toBlit(bg), colours.toBlit(C.rule), colours.toBlit(C.heading)
    local ix = x + 3
    G.buf.setCursorPos(ix, y)
    G.buf.blit(" \140\140\140\130", P .. H .. H .. H .. B, P .. P .. P .. P .. P)
    G.buf.setCursorPos(ix, y + 1)
    G.buf.blit(" \140\140\140 ", P .. L .. L .. L .. P, P .. P .. P .. P .. P)
    G.buf.setCursorPos(ix, y + 2)
    if s.pageless then
        G.buf.blit(" \140\140\140 ", P .. L .. L .. L .. P, P .. P .. P .. P .. P)
    else
        G.buf.blit(" \140\140  ", P .. L .. L .. P .. P, P .. P .. P .. P .. P)
    end
    if s.from and not lib then G.put(x + 1, y + 1, "\16", C.coral, bg) end
    if (s.rev or 1) > 1 then G.put(x + 8, y, U.clip("v" .. s.rev, 3), C.heading, bg) end
    G.put(x + 8, y + 2, U.clip(s.pageless and "~" or (tostring(s.pages or 1) .. "p"), 3), C.muted, bg)
    local w = V.TILE_W - 1
    local t = U.clip(s.title, w)
    G.put(x + math.floor((w - #t) / 2), y + 3, t, selected and C.dark or C.ink, bg)
    local age = U.age(s.modified)
    local meta = U.clip(s.owner and s.owner.name or "?", w - #age - 1) .. " " .. age
    G.put(x + math.floor((w - #meta) / 2), y + 4, meta, C.muted, bg)
end

V.docsSrc = "mine"     -- "mine" | "lib" (a writer browsing a Wordserver)

function V.libMode() return V.docsSrc == "lib" and not A.isServer() end

function V.drawDocs()
    if V.viewer and V.viewer.tab == "docs" then return V.drawViewer() end
    local lib = V.libMode()
    -- row 2: where from, how shown, which order
    if A.isServer() then
        G.put(2, 2, "Library", C.heading, C.creamLt)
        G.put(10, 2, "(writers browse these)", C.muted, C.creamLt)
    else
        local x = G.button(1, 2, "Mine", "docs_src", lib and "soft" or "on", "mine")
        G.button(x + 1, 2, "Library", "docs_src", lib and "on" or "soft", "lib")
    end
    local grid = A.set.view ~= "list"
    local arrow = A.set.sortDesc and "\31" or "\30"
    local sx = G.W - 25
    sx = G.button(sx, 2, "Grid", "view_grid", grid and "on" or "off")
    sx = G.button(sx, 2, "List", "view_list", grid and "off" or "on")
    sx = G.button(sx + 1, 2, "Age" .. (A.set.sort == "age" and arrow or " "), "sort_age", A.set.sort == "age" and "on" or "off")
    G.button(sx + 1, 2, "A-Z" .. (A.set.sort == "alpha" and arrow or " "), "sort_alpha", A.set.sort == "alpha" and "on" or "off")
    -- row 3: what you can do
    G.fill(1, 3, G.W, 1, C.cream)
    local cur = lib and LIB.current()
    if lib then
        local x = G.button(2, 3, "Preview", "lib_preview", "primary")
        x = G.button(x + 1, 3, "Download", "lib_get")
        x = G.button(x + 1, 3, "Refresh", "lib_refresh")
        if cur then G.button(x + 1, 3, U.clip(cur.name, G.W - x - 6) .. " \31", "lib_server", "soft") end
        if cur and (not LIB.list or LIB.list.srv ~= cur.id or U.now() - LIB.list.at > 60000) then LIB.refresh(false) end
    else
        local x = G.button(2, 3, "New", "doc_new", "primary")
        x = G.button(x + 1, 3, "Open", "doc_open")
        x = G.button(x + 1, 3, "Rename", "doc_rename")
        x = G.button(x + 1, 3, "Copy", "doc_copy")
        G.button(x + 1, 3, "Delete", "doc_delete", "danger")
    end

    local list = lib and LIB.sorted() or D.sorted()
    local key = lib and "lib" or "docs"
    V.docList, V.docKey = list, key
    V.hint = lib and "Enter preview  D download  R refresh  Tab mine  V view"
        or ("Enter open  N new  R rename  C copy  Del delete" .. (A.isServer() and "" or "  Tab library"))
    if #list == 0 then
        G.fill(1, 4, G.W, G.H - 4, C.creamLt)
        if not lib then
            G.centre(8, "No documents yet.", C.ink, C.creamLt)
            G.centre(10, "Press N or click New to start writing.", C.muted, C.creamLt)
        elseif not cur then
            G.centre(8, "No Wordserver in reach.", C.ink, C.creamLt)
            G.centre(10, "Connect to a computer running a Wordserver", C.muted, C.creamLt)
            G.centre(11, "to browse its library.", C.muted, C.creamLt)
        elseif LIB.list and LIB.list.srv == cur.id then
            G.centre(8, U.clip(cur.name, 30) .. "'s library is empty.", C.ink, C.creamLt)
            G.centre(10, "Send it a document from the Share tab.", C.muted, C.creamLt)
        else
            G.centre(8, "Asking " .. U.clip(cur.name, 30) .. " for its library...", C.muted, C.creamLt)
        end
        return
    end
    if grid then
        V.grid(key, #list, 4, G.H - 1, function(i, x, y, selected) V.docTile(list[i], x, y, selected, lib) end)
        return
    end
    local ownerW, ageW, pagesW = 12, 5, 4
    local titleW = G.W - ownerW - ageW - pagesW - 5
    G.fill(1, 4, G.W, 1, C.creamLt)
    G.put(3, 4, U.fit("Title", titleW), C.muted, C.creamLt)
    G.put(3 + titleW, 4, U.fit("Owner", ownerW), C.muted, C.creamLt)
    G.put(4 + titleW + ownerW, 4, U.fit("Pg", pagesW), C.muted, C.creamLt)
    G.put(4 + titleW + ownerW + pagesW, 4, U.fit("Age", ageW), C.muted, C.creamLt)
    V.list(key, #list, 5, G.H - 1, function(i, y, selected)
        local s = list[i]
        local bg = selected and C.sel or (((i - V.scroll[key]) % 2 == 1) and C.paper or C.creamLt)
        local mark = (s.from and not lib) and "\16 " or "  "
        G.put(1, y, mark, C.coral, bg)
        local title = (s.rev or 1) > 1 and (s.title .. " v" .. s.rev) or s.title
        G.put(3, y, U.fit(U.clip(title, titleW - 1), titleW - 1), C.ink, bg)
        local owner = s.owner and s.owner.name or "?"
        G.put(3 + titleW, y, U.fit(U.clip(owner, ownerW - 1), ownerW), C.heading, bg)
        G.put(4 + titleW + ownerW, y, U.fit(s.pageless and "-" or tostring(s.pages), pagesW), C.muted, bg)
        G.put(4 + titleW + ownerW + pagesW, y, U.fit(U.age(s.modified), ageW), C.muted, bg)
    end)
end

-- The selected document of your own (whatever the Docs tab shows now).
function V.selectedDoc()
    local list = (V.docKey == "docs" and V.docList) or D.sorted()
    local s = list[V.sel.docs or 1]
    return s and s.id
end

function V.selectedLib()
    local list = (V.docKey == "lib" and V.docList) or LIB.sorted()
    return list[V.sel.lib or 1]
end

-- Viewer: a read-only document (a library preview, or the two sides of a review) ----

-- v = { tab, kind = "library" | "review", doc | cur + new + side, ... }
function V.openViewer(v)
    v.scroll = 0
    if v.kind == "review" then V.compare(v) end
    V.viewer = v
    A.dirty = true
end

function V.viewerDoc(v)
    if v.kind == "review" then return v.side == "cur" and v.cur or v.new end
    return v.doc
end

-- Marks paragraphs that differ: on Received, the new or changed ones; on Current, those gone.
function V.compare(v)
    local function count(doc)
        local m = {}
        for _, p in ipairs(doc and doc.paras or {}) do local k = p.st.sz .. "|" .. p.t m[k] = (m[k] or 0) + 1 end
        return m
    end
    local function marks(doc, other, colour)
        local left, out, n = count(other), {}, 0
        for i, p in ipairs(doc and doc.paras or {}) do
            local k = p.st.sz .. "|" .. p.t
            if (left[k] or 0) > 0 then left[k] = left[k] - 1
            elseif p.t ~= "" then out[i] = { "\149", colour } n = n + 1 end
        end
        return out, n
    end
    v.marksNew, v.added = marks(v.new, v.cur, C.coral)
    v.marksCur, v.removed = marks(v.cur, v.new, C.danger)
    if v.cur then
        v.summary = "+" .. v.added .. " -" .. v.removed .. " paragraphs"
    else
        v.summary = "nothing to compare"
    end
end

function V.drawViewer()
    local v = V.viewer
    G.fill(1, 2, G.W, 2, C.cream)
    local x = G.button(1, 2, "\27 Back", "vw_back", "soft")
    if v.kind == "review" then
        x = G.button(x + 1, 2, "Current", "vw_side", v.side == "cur" and "on" or (v.cur and "soft" or "off"), "cur")
        x = G.button(x + 1, 2, "Received", "vw_side", v.side == "new" and "on" or "soft", "new")
        local s = U.clip(v.summary or "", G.W - x - 2)
        G.put(G.W - #s, 2, s, C.coral, C.cream)
    else
        G.put(x + 1, 2, U.clip("Library of " .. v.srvName, G.W - x - 1), C.heading, C.cream)
    end
    local doc = V.viewerDoc(v)
    local top, h = 4, G.H - 5
    if not doc then
        G.fill(1, top, G.W, h, C.desk)
        G.centre(7, "The library copy is gone.", C.ink, C.desk)
        G.centre(9, "Overwrite adds the received one.", C.muted, C.desk)
    else
        local who = v.kind == "review" and (v.side == "cur" and "in library" or ("from " .. tostring(v.item.fromName or "?")))
            or doc.owner.name
        local info = doc.title .. "  v" .. doc.rev .. "  " .. who .. "  " .. U.age(doc.modified) .. "  " .. U.words(doc) .. " words"
        G.put(2, 3, U.clip(info, G.W - 2), C.ink, C.cream)
        local gm = V.docGeom(doc.pageless, top, h)
        if v.laid ~= doc or v.laidW ~= gm.width then
            v.lines, v.pages = LAY.build(doc, gm.width, gm.paged)
            v.laid, v.laidW = doc, gm.width
        end
        v.scroll = math.max(0, math.min(v.scroll or 0, V.docRows(gm, v.lines, v.pages) - gm.h))
        local marks = v.kind == "review" and (v.side == "cur" and v.marksCur or v.marksNew) or nil
        V.paintDoc(doc, v.lines, v.pages, gm, v.scroll, marks)
    end
    G.fill(1, G.H - 1, G.W, 1, C.cream)
    if v.kind == "review" then
        local bx = G.button(2, G.H - 1, "Overwrite", "rv_over", "danger")
        bx = G.button(bx + 1, G.H - 1, "Rename", "rv_rename", "primary")
        G.button(bx + 1, G.H - 1, "Discard", "rv_drop")
        V.hint = "\27\26 compare  O overwrite  R rename  X discard"
    else
        G.button(2, G.H - 1, "Download", "lib_get", "primary")
        V.hint = "D download  Up/Down scroll  Backspace back"
    end
end

-- Write -------------------------------------------------------------------------

function V.writeGeom() return V.docGeom(E.doc.pageless, 3, G.H - 3) end

-- Where a document is drawn: rows top..top+h-1, centred sheets when paged.
function V.docGeom(pageless, top, h)
    local paged = not pageless
    if paged then
        local sheetW = LAY.PAGE_W + 4
        local x0 = math.max(1, math.floor((G.W - sheetW) / 2) + 1)
        return { paged = true, top = top, h = h, x0 = x0, sheetW = sheetW, tx = x0 + 2, width = LAY.PAGE_W }
    end
    local x0, sheetW = 2, G.W - 2
    return { paged = false, top = top, h = h, x0 = x0, sheetW = sheetW, tx = x0 + 2, width = math.max(10, sheetW - 4) }
end

-- Global row (from the top of the document view) of a line.
function V.lineRow(gm, line)
    if gm.paged then return (line.page - 1) * (LAY.PAGE_H + 3) + line.row end
    return line.row
end

function V.drawRibbon()
    local st = E.para().st
    local x = 1
    G.fill(1, 2, G.W, 1, C.cream)
    x = G.button(x, 2, "Aa", "sz_n", st.sz == "n" and "on" or "soft")
    x = G.button(x, 2, "H", "sz_h", st.sz == "h" and "on" or "soft")
    x = G.button(x, 2, "A+", "sz_l", st.sz == "l" and "on" or "soft")
    x = G.button(x, 2, "\27", "ind_dn", "soft")
    G.put(x, 2, tostring(st.ind), C.ink, C.cream)
    x = G.button(x + 1, 2, "\26", "ind_up", "soft")
    x = G.button(x, 2, "1st", "fi", st.fi and "on" or "soft")
    x = G.button(x, 2, "\24", "sb_dn", "soft")
    G.put(x, 2, tostring(st.sb), C.ink, C.cream)
    x = G.button(x + 1, 2, "\25", "sb_up", "soft")
    x = G.button(x, 2, "Brk", "pb", st.pb and "on" or "soft")
    x = G.button(x, 2, E.doc.pageless and "Pageless" or "Paged", "pageless", "soft")
    if x <= G.W - 5 then G.button(G.W - 5, 2, "Save", "save", E.dirty and "primary" or "off") end
end

function V.drawWrite()
    if not E.doc then
        G.fill(1, 2, G.W, G.H - 2, C.desk)
        G.centre(7, "Nothing open.", C.ink, C.desk)
        G.centre(9, "Pick a document on the Docs tab (F1),", C.muted, C.desk)
        G.centre(10, "or press N there to start a new one.", C.muted, C.desk)
        V.hint = "F1 Docs"
        return
    end
    V.drawRibbon()
    local gm = V.writeGeom()
    local lines = E.layout(gm.width, gm.paged)
    V.gm = gm
    -- keep the cursor in view
    local cl = E.cursorLine()
    if cl then
        local r = V.lineRow(gm, cl)
        if r - 1 < E.scroll then E.scroll = math.max(0, r - 2) end
        if r + cl.rows - 1 > E.scroll + gm.h - 1 then E.scroll = r + cl.rows - gm.h + 1 end
    end
    E.scroll = math.max(0, E.scroll)
    V.paintDoc(E.doc, lines, E.pageCount, gm, E.scroll)
    -- cursor
    V.cursor = nil
    if cl then
        local y = gm.top + V.lineRow(gm, cl) - E.scroll + (cl.sz == "l" and 1 or 0)
        local x = gm.tx + E.colOf(cl)
        if y >= gm.top and y < gm.top + gm.h then V.cursor = { math.min(x, gm.x0 + gm.sheetW - 1), y } end
    end
    local page = cl and cl.page or 1
    V.hint = (gm.paged and ("Page " .. page .. "/" .. E.pageCount .. "  ") or "Pageless  ")
        .. U.words(E.doc) .. " words" .. (E.dirty and "  *unsaved" or "") .. "  ^S save"
end

-- Rows the laid-out document takes on screen (for scrolling).
function V.docRows(gm, lines, pageCount)
    if gm.paged then return pageCount * (LAY.PAGE_H + 3) end
    local last = lines[#lines]
    return (last and last.row + last.rows or 1) + 2
end

-- Paints `lines` of `doc` on paper, `scroll` rows down. `marks[p]` = { char, colour }
-- draws a bar in the margin of paragraph p (the compare view's changes).
function V.paintDoc(doc, lines, pageCount, gm, scroll, marks)
    G.fill(1, gm.top, G.W, gm.h, C.desk)
    -- sheets
    local pages = gm.paged and pageCount or 1
    for p = 1, pages do
        local s0, s1
        if gm.paged then
            s0 = (p - 1) * (LAY.PAGE_H + 3)
            s1 = s0 + LAY.PAGE_H + 1
        else
            local last = lines[#lines]
            s0, s1 = 0, (last and last.row + last.rows or 1) + 1
        end
        for gr = s0, s1 do
            local y = gm.top + gr - scroll
            if y >= gm.top and y < gm.top + gm.h then
                G.fill(gm.x0, y, gm.sheetW, 1, C.paper)
                if gm.x0 + gm.sheetW <= G.W then G.put(gm.x0 + gm.sheetW, y, " ", C.ink, C.deskDk) end
            end
        end
        if gm.paged then
            local fy = gm.top + s1 - scroll
            if fy >= gm.top and fy < gm.top + gm.h then
                G.put(gm.x0 + gm.sheetW - 2 - #tostring(p), fy, tostring(p), C.muted, C.paper)
            end
            local gy = gm.top + s1 + 1 - scroll
            if gy >= gm.top and gy < gm.top + gm.h then G.fill(gm.x0 + 1, gy, gm.sheetW, 1, C.deskDk) end
        end
    end
    -- text
    for _, line in ipairs(lines) do
        local y = gm.top + V.lineRow(gm, line) - scroll
        if not line.gap and y + line.rows - 1 >= gm.top and y < gm.top + gm.h then
            local para = doc.paras[line.p]
            local text = para.t:sub(line.a, line.b)
            local x = gm.tx + line.x
            local maxW = gm.width - line.x
            if line.sz == "l" then
                text = text:sub(1, math.floor(maxW / 2))
                local rows = F.blit(text, C.heading, C.paper)
                for r = 1, 2 do
                    local yy = y + r - 1
                    if yy >= gm.top and yy < gm.top + gm.h and #rows[r][1] > 0 then
                        G.buf.setCursorPos(x, yy)
                        G.buf.blit(rows[r][1], rows[r][2], rows[r][3])
                    end
                end
            else
                G.put(x, y, text:sub(1, maxW + 1):gsub(" $", ""), line.sz == "h" and C.heading or C.ink, C.paper)
                if line.sz == "h" and line.last and #text > 0 then
                    -- a heading gets a soft underline mark in the margin
                    G.put(gm.x0 + 1, y, "\149", C.deskDk, C.paper)
                end
            end
        end
    end
    -- page-break marks in the margin
    for _, line in ipairs(lines) do
        if not line.gap and line.a == 1 and doc.paras[line.p].st.pb then
            local y = gm.top + V.lineRow(gm, line) - scroll
            if y >= gm.top and y < gm.top + gm.h then G.put(gm.x0, y, "\26", C.coral, C.paper) end
        end
    end
    -- changes, in the margin
    if marks then
        for _, line in ipairs(lines) do
            local m = marks[line.p]
            if m and not line.gap then
                local y = gm.top + V.lineRow(gm, line) - scroll
                for r = 0, line.rows - 1 do
                    if y + r >= gm.top and y + r < gm.top + gm.h then G.put(gm.x0, y + r, m[1], m[2], C.paper) end
                end
            end
        end
    end
end

-- Share -------------------------------------------------------------------------

function V.drawShare()
    G.fill(1, 2, G.W, G.H - 2, C.creamLt)
    local docId = V.shareDoc or (E.doc and E.doc.id) or V.selectedDoc()
    V.shareDoc = docId
    local s = docId and D.index[docId]
    local x = G.button(1, 2, "Send", "share_send", "primary")
    x = G.button(x + 1, 2, "Fax...", "share_fax", T.phone and "soft" or "off")
    x = G.button(x + 1, 2, "Document...", "share_pick")
    G.button(x + 1, 2, "Refresh", "share_refresh")
    G.fill(1, 3, G.W, 1, C.cream)
    G.put(2, 3, "Sending: ", C.muted, C.cream)
    G.put(11, 3, U.clip(s and s.title or "(pick a document)", G.W - 12), C.heading, C.cream)

    local list = N.recipients()
    V.shareList = list
    local outRows = math.min(5, #N.sent + #FAX.log)
    local y2 = G.H - 2 - (outRows > 0 and outRows + 1 or 0)
    if #list == 0 then
        G.centre(6, "Nobody to send to yet.", C.ink, C.creamLt)
        G.centre(8, "Cable computers together with Peripheral Cable", C.muted, C.creamLt)
        G.centre(9, "(data pins), share a server rack, or add modems,", C.muted, C.creamLt)
        G.centre(10, "and run Wordshare on both. A Wordserver holds", C.muted, C.creamLt)
        G.centre(11, "documents for computers that are away.", C.muted, C.creamLt)
    else
        V.list("share", #list, 4, y2, function(i, y, selected)
            local r = list[i]
            local bg = selected and C.sel or (((i - V.scroll.share) % 2 == 1) and C.paper or C.creamLt)
            G.put(2, y, "\7", r.online and C.brand or C.rule, bg)
            G.put(4, y, U.fit(U.clip(r.name, 20), 21), C.ink, bg)
            G.put(25, y, U.fit("#" .. r.id, 6), C.muted, bg)
            G.put(31, y, U.clip((r.role == "server" and "Wordserver, " or "") .. r.where, G.W - 31), C.muted, bg)
        end)
    end
    if outRows > 0 then
        local y = G.H - 1 - outRows
        G.fill(1, y, G.W, 1, C.cream)
        G.put(2, y, "Sent", C.muted, C.cream)
        local items = {}
        for _, e in ipairs(N.sent) do items[#items + 1] = { e.at, "\26 " .. (e.toName or ("#" .. e.to)) .. ": " .. e.title, e.status } end
        for _, e in ipairs(FAX.log) do items[#items + 1] = { e.at, (e.dir == "out" and "\26 fax " or "\27 fax ") .. e.number .. ": " .. (e.title or ""), e.status } end
        table.sort(items, function(a, b) return a[1] > b[1] end)
        for i = 1, outRows do
            local it = items[i]
            local yy = y + i
            G.fill(1, yy, G.W, 1, C.paper)
            G.put(2, yy, U.clip(it[2], G.W - 18), C.ink, C.paper)
            G.put(G.W - 15, yy, U.fit(U.clip(it[3], 15), 15), (it[3] == "delivered" or it[3] == "sent") and C.brand or C.heading, C.paper)
        end
    end
    V.hint = "Enter send  F fax  D document  " .. T.linkCount() .. " link(s)"
end

-- Inbox -------------------------------------------------------------------------

function V.drawInbox()
    if V.viewer and V.viewer.tab == "inbox" then return V.drawViewer() end
    G.fill(1, 2, G.W, G.H - 2, C.creamLt)
    local sel = A.inbox[V.sel.inbox or 1]
    local review = sel and sel.kind == "update" and not sel.done
    local x = G.button(1, 2, review and "Review" or "Open", "inbox_open", "primary")
    x = G.button(x + 1, 2, "Mark read", "inbox_read")
    G.button(x + 1, 2, "Remove", "inbox_remove", "danger")
    if #A.inbox == 0 then
        G.centre(7, "Your inbox is empty.", C.ink, C.creamLt)
        G.centre(9, "Documents and faxes sent to you land here.", C.muted, C.creamLt)
        V.hint = ""
        return
    end
    V.list("inbox", #A.inbox, 3, G.H - 1, function(i, y, selected)
        local it = A.inbox[i]
        local bg = selected and C.sel or (((i - V.scroll.inbox) % 2 == 1) and C.paper or C.creamLt)
        G.put(1, y, it.unread and " \7" or "  ", C.coral, bg)
        local tag, tc = "DOC", C.heading
        if it.kind == "fax" then tag, tc = "FAX", C.coral
        elseif it.kind == "update" then tag, tc = "UPD", it.done and C.muted or C.danger end
        G.put(4, y, tag, tc, bg)
        G.put(8, y, U.fit(U.clip(it.title or "?", 22), 23), it.unread and C.dark or C.ink, bg)
        local who = it.fromName or "?"
        if it.kind == "update" then who = it.done or ("same name, from " .. who) end
        G.put(31, y, U.fit(U.clip(who, G.W - 37), G.W - 36), C.muted, bg)
        G.put(G.W - 4, y, U.fit(U.age(it.at), 4), C.muted, bg)
    end)
    V.hint = (review and "Enter review" or "Enter open") .. "  M mark read  Del remove"
end

-- Server ------------------------------------------------------------------------

V.SERVER_TABS = { { "online", "Online" }, { "history", "Seen" }, { "transfers", "Files" }, { "trunks", "Trunks" }, { "spool", "Held" } }

function V.serverRows()
    local rows = {}
    local t = V.serverTab
    if t == "online" then
        for id, nb in pairs(N.neigh) do
            if N.online(id) then
                rows[#rows + 1] = { nb.name, "#" .. id, nb.role == "server" and "Wordserver" or "Writer", nb.link and nb.link.kind or "?", U.age(nb.first) }
            end
        end
        table.sort(rows, function(a, b) return a[1]:lower() < b[1]:lower() end)
        V.serverHead = { "Name", "ID", "Kind", "Link", "Since" }
    elseif t == "history" then
        local list = {}
        for _, h in pairs(SRV.history) do list[#list + 1] = h end
        table.sort(list, function(a, b) return (a.last or 0) > (b.last or 0) end)
        for _, h in ipairs(list) do
            rows[#rows + 1] = { tostring(h.name), "#" .. h.id, (N.online(h.id) and "online" or "away"), tostring(h.visits or 1) .. "x", U.age(h.last) }
        end
        V.serverHead = { "Name", "ID", "Now", "Visits", "Last" }
    elseif t == "transfers" then
        for _, tr in ipairs(SRV.transfers) do
            rows[#rows + 1] = { tostring(tr.title), tostring(tr.fromName or tr.from), tostring(tr.toName or tr.to), tostring(tr.action), U.age(tr.at) }
        end
        V.serverHead = { "Document", "From", "To", "What", "When" }
    elseif t == "trunks" then
        for id, nb in pairs(N.neigh) do
            if nb.role == "server" and N.online(id) then
                rows[#rows + 1] = { nb.name, "#" .. id, nb.link and nb.link.kind == "rte" and "radio" or "cable", "up", U.age(nb.first) }
            end
        end
        for _, sid in ipairs(A.set.trunks) do
            local state, ch = "opening", ""
            for _, l in pairs(T.rte) do if l.partnerId == sid then state, ch = "linked", "ch " .. tostring(l.channel) end end
            if state ~= "linked" and T.trunkErr and T.trunkErr[sid] then state = T.trunkErr[sid]:gsub("_", " ") end
            if not T.relay then state = "no exchange" end
            rows[#rows + 1] = { "Exchange " .. sid, "RTE", ch, state, "" , trunk = sid }
        end
        for id, e in pairs(N.dir) do
            if e.hops > 0 then rows[#rows + 1] = { e.name, "#" .. id, "via #" .. tostring(e.via), e.hops .. " hop" .. (e.hops > 1 and "s" or ""), U.age(e.seen) } end
        end
        V.serverHead = { "Name", "ID", "Path", "State", "Seen" }
    else
        for _, env in ipairs(N.hold) do
            rows[#rows + 1] = { tostring(env.body and env.body.title or env.k), tostring(env.fromName or env.from), tostring(env.toName or env.to), env.k, "" }
        end
        V.serverHead = { "Document", "From", "For", "Kind", "" }
    end
    return rows
end

function V.drawServer()
    G.fill(1, 2, G.W, G.H - 2, C.creamLt)
    local x = 1
    for _, st in ipairs(V.SERVER_TABS) do
        x = G.button(x, 2, st[2], "srv_tab", V.serverTab == st[1] and "on" or "soft", st[1])
    end
    local boot = SRV.bootOn()
    G.button(G.W - 11, 2, (boot and "[x]" or "[ ]") .. " Boot", "srv_boot", boot and "primary" or "off")
    local rows = V.serverRows()
    V.serverList = rows
    local cols = { 2, 18, 25, 37, 46 }
    G.fill(1, 3, G.W, 1, C.cream)
    local headEnd = V.serverTab == "trunks" and G.W - 19 or G.W
    for i, h in ipairs(V.serverHead) do if cols[i] + #h <= headEnd then G.put(cols[i], 3, h, C.muted, C.cream) end end
    if V.serverTab == "trunks" then
        local bx = G.button(G.W - 18, 3, "Add", "trunk_add", "soft")
        G.button(bx + 1, 3, "Remove", "trunk_remove", "soft")
    end
    if #rows == 0 then
        local empty = { online = "Nobody is connected right now.", history = "No visitors yet.", transfers = "No documents have passed through yet.",
            trunks = "No other Wordservers. Add an Exchange station ID to trunk by radio.", spool = "Nothing is waiting." }
        G.centre(7, empty[V.serverTab] or "", C.muted, C.creamLt)
    else
        V.list("server", #rows, 4, G.H - 1, function(i, y, selected)
            local r = rows[i]
            local bg = selected and C.sel or (((i - V.scroll.server) % 2 == 1) and C.paper or C.creamLt)
            for c = 1, 5 do
                local w = (cols[c + 1] or (G.W + 1)) - cols[c] - 1
                G.put(cols[c], y, U.fit(U.clip(r[c] or "", w), w), c == 1 and C.ink or C.muted, bg)
            end
        end)
    end
    V.hint = "Online " .. (function() local n = 0 for id in pairs(N.neigh) do if N.online(id) then n = n + 1 end end return n end)()
        .. "  held " .. #N.hold .. "  " .. (T.relay and "exchange ok" or "no exchange") .. "  B boot"
end

-- Setup ------------------------------------------------------------------------

V.SETUP = {
    { key = "user", label = "Your name (owner)" },
    { key = "label", label = "Computer name" },
    { key = "mode", label = "Mode" },
    { key = "pageless", label = "New documents" },
    { key = "sound", label = "Sounds" },
    { key = "answerFax", label = "Answer faxes" },
    { key = "rednet", label = "Use modems" },
}

function V.setupValue(key)
    if key == "user" then return A.set.user end
    if key == "label" then return os.getComputerLabel() or "(none)" end
    if key == "mode" then return A.isServer() and "Wordserver" or "Writer" end
    if key == "pageless" then return A.set.pageless and "Pageless" or "Paged" end
    return A.set[key] and "On" or "Off"
end

function V.drawSetup()
    G.fill(1, 2, G.W, G.H - 2, C.creamLt)
    G.put(2, 3, "Setup", C.heading, C.creamLt)
    for i, row in ipairs(V.SETUP) do
        local y = 4 + i
        local selected = (V.sel.setup or 1) == i
        G.fill(2, y, G.W - 2, 1, selected and C.sel or C.creamLt)
        G.put(3, y, U.fit(row.label, 19), C.muted, selected and C.sel or C.creamLt)
        G.put(23, y, " " .. U.clip(V.setupValue(row.key), G.W - 27) .. " ", C.ink, C.paper)
        G.hit(2, G.W - 1, y, "setup", i)
    end
    local y = 6 + #V.SETUP
    G.put(3, y, "Address: " .. A.name() .. " #" .. N.id, C.ink, C.creamLt)
    G.put(3, y + 1, "Links: " .. #T.pins .. " data pin(s), " .. (T.fabric and "rack fabric, " or "") .. #T.modems .. " modem(s)"
        .. (T.phone and ", phone" or "") .. (T.relay and ", exchange" or ""), C.muted, C.creamLt)
    G.put(3, y + 2, U.clip("Fonts: CC has one fixed font (no Letterino fonts).", G.W - 4), C.muted, C.creamLt)
    G.put(3, G.H - 3, "Wordshare " .. VERSION .. " \7 " .. G.SLOGAN, C.heading, C.creamLt)
    G.put(3, G.H - 2, "Built with Claude Code, by Anthropic", C.muted, C.creamLt)
    V.hint = "Enter change  Up/Down move"
end

function V.draw(keepHidden)
    G.hits = {}
    G.buf.setVisible(false)
    G.buf.setCursorBlink(false)
    G.fill(1, 1, G.W, G.H, C.creamLt)
    V.drawTop()
    V.cursor = nil
    V.listArea = nil
    if V.tab == "docs" then V.drawDocs()
    elseif V.tab == "write" then V.drawWrite()
    elseif V.tab == "share" then V.drawShare()
    elseif V.tab == "inbox" then V.drawInbox()
    elseif V.tab == "server" then V.drawServer()
    else V.drawSetup() end
    V.drawStatus()
    if V.cursor then
        G.buf.setCursorPos(V.cursor[1], V.cursor[2])
        G.buf.setTextColour(C.heading)
        G.buf.setCursorBlink(true)
    end
    if not keepHidden then G.buf.setVisible(true) end
    A.dirty = false
end

---------------------------------------------------------------- dialogs

G.ctrl, G.shift, G.altGr = false, false, false
local ctrlDown = false

-- The one event pump for the UI: modifier keys, resizes, worker redraws.
function G.next()
    local ev = { os.pullEvent() }
    local e, k = ev[1], ev[2]
    if e == "key" or e == "key_up" then
        local down = e == "key"
        if k == keys.leftCtrl or k == keys.rightCtrl then ctrlDown = down
        elseif k == keys.rightAlt then G.altGr = down
        elseif k == keys.leftShift or k == keys.rightShift then G.shift = down end
        G.ctrl = ctrlDown and not G.altGr
    elseif e == "term_resize" then
        G.resize()
    end
    return ev
end

function G.box(w, h, title)
    w, h = math.min(w, G.W - 2), math.min(h, G.H - 2)
    local x = math.floor((G.W - w) / 2) + 1
    local y = math.floor((G.H - h) / 2) + 1
    G.fill(x + 1, y + 1, w, h, C.deskDk)
    G.fill(x, y, w, h, C.paper)
    G.put(x, y, U.fit(" " .. title, w), C.creamLt, C.brand)
    return x, y, w, h
end

-- Asks for one line of text. Returns it, or nil when cancelled.
function G.prompt(title, message, value)
    local text = value or ""
    local cur = #text + 1
    while true do
        V.draw(true)
        G.buf.setCursorBlink(false)
        local x, y, w = G.box(40, 7, title)
        G.put(x + 2, y + 2, U.clip(message, w - 4), C.ink, C.paper)
        local fw = w - 4
        local off = math.max(0, cur - fw)
        G.put(x + 2, y + 3, U.fit(text:sub(off + 1, off + fw), fw), C.ink, C.creamLt)
        G.hits = {}
        local bx = G.button(x + w - 18, y + 5, "OK", "ok", "primary")
        G.button(bx + 1, y + 5, "Cancel", "cancel")
        G.buf.setCursorPos(x + 2 + cur - 1 - off, y + 3)
        G.buf.setTextColour(C.heading)
        G.buf.setCursorBlink(true)
        G.buf.setVisible(true)
        local ev = G.next()
        if ev[1] == "char" and not G.ctrl or ev[1] == "paste" then
            local s = ev[2]:gsub("[\r\n]", "")
            text = text:sub(1, cur - 1) .. s .. text:sub(cur)
            cur = cur + #s
        elseif ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter then return text
            elseif k == keys.backspace and cur > 1 then text = text:sub(1, cur - 2) .. text:sub(cur) cur = cur - 1
            elseif k == keys.delete then text = text:sub(1, cur - 1) .. text:sub(cur + 1)
            elseif k == keys.left then cur = math.max(1, cur - 1)
            elseif k == keys.right then cur = math.min(#text + 1, cur + 1)
            elseif k == keys.home then cur = 1
            elseif k == keys["end"] then cur = #text + 1
            elseif k == keys.tab then return nil end
        elseif ev[1] == "mouse_click" then
            local h = G.find(ev[3], ev[4])
            if h and h.id == "ok" then return text end
            if h and h.id == "cancel" then return nil end
        end
    end
end

-- Yes / no. Returns true for the first button.
function G.confirm(title, message, yes, danger)
    local focus = 1
    while true do
        V.draw(true)
        G.buf.setCursorBlink(false)
        local x, y, w = G.box(40, 7, title)
        G.put(x + 2, y + 2, U.clip(message, w - 4), C.ink, C.paper)
        G.hits = {}
        local bx = G.button(x + w - 20, y + 5, (focus == 1 and ">" or "") .. (yes or "Yes"), "yes", danger and "danger" or "primary")
        G.button(bx + 1, y + 5, (focus == 2 and ">" or "") .. "Cancel", "no")
        G.buf.setVisible(true)
        local ev = G.next()
        if ev[1] == "key" then
            local k = ev[2]
            if k == keys.enter or k == keys.numPadEnter or k == keys.space then return focus == 1 end
            if k == keys.left or k == keys.right or k == keys.tab then focus = 3 - focus end
            if k == keys.backspace then return false end
            if k == keys.y then return true end
            if k == keys.n then return false end
        elseif ev[1] == "mouse_click" then
            local h = G.find(ev[3], ev[4])
            if h then return h.id == "yes" end
        end
    end
end

-- Picks one of `items` (strings). Returns the index or nil.
function G.pick(title, items)
    local sel, top = 1, 0
    while true do
        V.draw(true)
        G.buf.setCursorBlink(false)
        local h = math.min(#items, G.H - 8) + 4
        local x, y, w = G.box(40, h, title)
        local rows = h - 4
        if sel < top + 1 then top = sel - 1 end
        if sel > top + rows then top = sel - rows end
        G.hits = {}
        for r = 1, rows do
            local i = top + r
            if items[i] then
                local s = i == sel
                G.put(x + 1, y + 1 + r, U.fit(" " .. U.clip(items[i], w - 4), w - 2), C.ink, s and C.sel or C.paper)
                G.hit(x + 1, x + w - 2, y + 1 + r, "item", i)
            end
        end
        G.button(x + w - 10, y + h - 1, "Cancel", "cancel")
        G.buf.setVisible(true)
        local ev = G.next()
        if ev[1] == "key" then
            local k = ev[2]
            if k == keys.up then sel = math.max(1, sel - 1)
            elseif k == keys.down then sel = math.min(#items, sel + 1)
            elseif k == keys.enter or k == keys.numPadEnter then return sel
            elseif k == keys.backspace or k == keys.tab then return nil end
        elseif ev[1] == "mouse_click" then
            local hh = G.find(ev[3], ev[4])
            if hh and hh.id == "item" then return hh.arg end
            if hh and hh.id == "cancel" then return nil end
        elseif ev[1] == "mouse_scroll" then
            sel = math.max(1, math.min(#items, sel + ev[2]))
        end
    end
end

---------------------------------------------------------------- splash

-- "WORDSHARE" in the large font's 3x5 pixels, one character cell a pixel.
function G.bigWord(word, x, y, colour)
    for i = 1, #word do
        local g = F.G[word:sub(i, i)]
        for r = 1, 5 do
            for c = 1, 3 do
                if g[r]:sub(c, c) == "#" then G.fill(x + (i - 1) * 4 + c - 1, y + r - 1, 1, 1, colour) end
            end
        end
    end
end

G.SLOGAN = "Write together, page by page."
G.STEPS = {
    { 0.00, "Warming the teapot..." },
    { 0.25, "Finding your documents..." },
    { 0.50, "Fluffing the cushions..." },
    { 0.70, "Saying hello to the network..." },
    { 0.92, "Ready when you are." },
}

function G.splash(quick)
    local top = math.max(1, math.floor((G.H - 16) / 2) + 1)
    local barW = math.min(31, G.W - 8)
    local barX = math.floor((G.W - barW) / 2) + 1
    local p, label = 0, G.STEPS[1][2]
    local timer = os.startTimer(0.05)
    local started = os.clock()
    A.sound("jingle", 12)
    local rang = 1
    while true do
        G.buf.setVisible(false)
        G.buf.setCursorBlink(false)
        G.fill(1, 1, G.W, G.H, C.creamLt)
        local wx = math.floor((G.W - 35) / 2) + 1
        G.bigWord("WORDSHARE", wx + 1, top + 1, C.desk)
        G.bigWord("WORDSHARE", wx, top, C.brand)
        G.centre(top + 6, G.SLOGAN, C.heading, C.creamLt)
        G.centre(top + 7, "version " .. VERSION, C.muted, C.creamLt)
        G.fill(barX, top + 9, barW, 1, C.cream)
        G.fill(barX, top + 9, math.floor(barW * p + 0.5), 1, C.deskDk)
        G.centre(top + 10, label, C.muted, C.creamLt)
        G.centre(top + 13, "Built with Claude Code", C.ink, C.creamLt)
        G.centre(top + 14, "by Anthropic", C.muted, C.creamLt)
        G.buf.setVisible(true)
        if p >= 1 then break end
        local ev = G.next()
        if ev[1] == "timer" and ev[2] == timer then
            p = math.min(1, p + (quick and 0.08 or 0.022))
            for _, s in ipairs(G.STEPS) do if p >= s[1] then label = s[2] end end
            if rang < 3 and p > rang * 0.2 then
                rang = rang + 1
                A.sound("jingle", rang == 2 and 16 or 19)
            end
            if os.clock() - started > 6 then p = 1 end
            timer = os.startTimer(0.05)
        elseif ev[1] == "key" or ev[1] == "mouse_click" then
            p, label = 1, "Ready when you are."
        end
    end
    local hold = os.startTimer(0.3)
    repeat local ev = G.next() until ev[1] == "timer" and ev[2] == hold
end

---------------------------------------------------------------- actions

function A.openDoc(id)
    if E.doc and E.dirty then D.save(E.doc) end
    local doc = D.load(id)
    if not doc then return A.status("That document can't be read.", "err") end
    E.open(doc)
    V.tab = "write"
    A.status("Opened " .. doc.title .. " (owner " .. doc.owner.name .. ")", "info")
end

function A.saveDoc()
    if not E.doc then return end
    local ok, err = D.save(E.doc)
    if ok then
        E.dirty = false
        A.status("Saved " .. E.doc.title .. ".", "ok")
    else
        A.status("Not saved: " .. tostring(err), "err")
    end
end

function A.action(id, arg)
    if id == "tab" then
        if V.tab == "write" and E.doc and E.dirty then A.saveDoc() end
        V.tab = arg
        if arg == "share" then V.shareDoc = (E.doc and E.doc.id) or V.selectedDoc() end
    elseif id == "doc_new" then
        local title = G.prompt("New document", "Title:", "")
        if title and U.strip(title) ~= "" then
            local doc = D.new(U.strip(title))
            A.openDoc(doc.id)
        end
    elseif id == "doc_open" then
        local sid = V.selectedDoc()
        if sid then A.openDoc(sid) end
    elseif id == "doc_rename" then
        local sid = V.selectedDoc()
        local doc = sid and D.load(sid)
        if doc then
            local title = G.prompt("Rename", "New title:", doc.title)
            if title and U.strip(title) ~= "" then
                doc.title = U.strip(title)
                D.save(doc)
                if E.doc and E.doc.id == sid then E.doc.title = doc.title end
            end
        end
    elseif id == "doc_copy" then
        local sid = V.selectedDoc()
        local doc = sid and D.load(sid)
        if doc then
            doc.id = U.uid()
            doc.title = doc.title .. " (copy)"
            doc.owner = { name = A.set.user, id = os.getComputerID() }
            doc.created = U.now()
            doc.from = nil
            D.save(doc)
            A.status("Copied as " .. doc.title .. ".", "ok")
        end
    elseif id == "doc_delete" then
        local sid = V.selectedDoc()
        local s = sid and D.index[sid]
        if s and G.confirm("Delete", "Delete \"" .. U.clip(s.title, 24) .. "\"?", "Delete", true) then
            D.delete(sid)
            if E.doc and E.doc.id == sid then E.doc = nil end
            A.status("Deleted " .. s.title .. ".", "info")
        end
    elseif id == "sort_age" or id == "sort_alpha" then
        local want = id == "sort_age" and "age" or "alpha"
        if A.set.sort == want then A.set.sortDesc = not A.set.sortDesc
        else A.set.sort, A.set.sortDesc = want, want == "age" end
        A.saveSettings()
    elseif id == "row:docs" or id == "row:lib" then
        local key = id:sub(5)
        local again = V.sel[key] == arg and V.lastClick and U.now() - V.lastClick < 500
        V.sel[key] = arg
        if again then A.action(key == "lib" and "lib_preview" or "doc_open") end
    elseif id == "row:inbox" then
        local again = V.sel.inbox == arg and V.lastClick and U.now() - V.lastClick < 500
        V.sel.inbox = arg
        if again then A.action("inbox_open") end
    elseif id:sub(1, 4) == "row:" then
        V.sel[id:sub(5)] = arg
    -- write
    elseif id == "sz_n" or id == "sz_h" or id == "sz_l" then E.setStyle("sz", id:sub(4))
    elseif id == "ind_dn" then E.bump("ind", -1, 0, 4)
    elseif id == "ind_up" then E.bump("ind", 1, 0, 4)
    elseif id == "fi" then E.setStyle("fi", not E.para().st.fi)
    elseif id == "sb_dn" then E.bump("sb", -1, 0, 3)
    elseif id == "sb_up" then E.bump("sb", 1, 0, 3)
    elseif id == "pb" then E.setStyle("pb", not E.para().st.pb)
    elseif id == "pageless" then
        E.doc.pageless = not E.doc.pageless
        E.changed()
        E.scroll = 0
    elseif id == "save" then A.saveDoc()
    -- share
    elseif id == "share_pick" then
        local list = D.sorted()
        local names = {}
        for i, s in ipairs(list) do names[i] = s.title .. "  (" .. (s.owner and s.owner.name or "?") .. ")" end
        if #names > 0 then
            local i = G.pick("Document to send", names)
            if i then V.shareDoc = list[i].id end
        end
    elseif id == "share_send" then
        local r = V.shareList and V.shareList[V.sel.share or 1]
        if not V.shareDoc then return A.status("Pick a document first.", "err") end
        if not r then return A.status("Nobody to send to yet.", "err") end
        if E.doc and E.doc.id == V.shareDoc and E.dirty then A.saveDoc() end
        local docId, to, name = V.shareDoc, r.id, r.name
        N.jobs[#N.jobs + 1] = function()
            local ok, err = N.sendDoc(docId, to, name)
            if not ok then A.status(err, "err") end
        end
        A.status("Sending to " .. name .. "...", "ok")
        A.sound("send")
    elseif id == "share_fax" then
        if not T.phone then return A.status("Cable a CIO telephone to this computer to fax.", "err") end
        if not V.shareDoc then return A.status("Pick a document first.", "err") end
        local number = G.prompt("Fax", "Telephone number (AAA-NNNN or local):", A.lastFax or "")
        if number and U.strip(number) ~= "" then
            A.lastFax = U.strip(number)
            local docId = V.shareDoc
            N.jobs[#N.jobs + 1] = function() FAX.send(docId, A.lastFax) end
        end
    elseif id == "share_refresh" then
        N.lastHello, N.lastDirq = -math.huge, -math.huge
        N.jobs[#N.jobs + 1] = function() T.scan() end
        A.status("Looking for computers...", "info")
    -- docs: where from, how shown
    elseif id == "docs_src" then
        V.docsSrc = arg
        if arg == "lib" then LIB.refresh(false) end
    elseif id == "view_grid" or id == "view_list" then
        A.set.view = id == "view_grid" and "grid" or "list"
        A.saveSettings()
    -- library
    elseif id == "lib_preview" or id == "lib_get" then
        local v = V.viewer
        if id == "lib_get" and v and v.kind == "library" and v.tab == V.tab then return LIB.got(v.srv, v.doc, true) end
        local e = V.selectedLib()
        if e then LIB.open(e.id, id == "lib_get") end
    elseif id == "lib_refresh" then
        if LIB.refresh(true) then A.status("Asking for the library...", "info")
        else A.status("No Wordserver in reach.", "err") end
    elseif id == "lib_server" then
        local list = LIB.servers()
        local names = {}
        for i, s in ipairs(list) do names[i] = s.name .. "  #" .. s.id .. (s.near and "" or "  (far)") end
        local i = #names > 0 and G.pick("Browse which Wordserver?", names)
        if i then
            LIB.srv = list[i].id
            V.sel.lib, V.scroll.lib = 1, 0
            LIB.refresh(true)
        end
    -- viewer + review
    elseif id == "vw_back" then V.viewer = nil
    elseif id == "vw_side" then
        if V.viewer and (arg ~= "cur" or V.viewer.cur) then V.viewer.side = arg V.viewer.scroll = 0 end
    elseif id == "rv_over" then A.review("overwrite")
    elseif id == "rv_rename" then A.review("rename")
    elseif id == "rv_drop" then A.review("discard")
    -- inbox
    elseif id == "inbox_open" then
        local it = A.inbox[V.sel.inbox or 1]
        if it then
            it.unread = false
            A.saveInbox()
            if it.kind == "update" and not it.done then A.openReview(it)
            elseif it.docId and D.index[it.docId] then A.openDoc(it.docId)
            else A.status("That document was deleted.", "err") end
        end
    elseif id == "inbox_read" then
        local it = A.inbox[V.sel.inbox or 1]
        if it then it.unread = false A.saveInbox() end
    elseif id == "inbox_remove" then
        local it = A.inbox[V.sel.inbox or 1]
        if it and it.kind == "update" and not it.done then
            if G.confirm("Remove", "Discard the received copy unseen?", "Discard", true) then
                A.resolve(it, nil, "declined")
                for i, x in ipairs(A.inbox) do if x == it then table.remove(A.inbox, i) break end end
                A.saveInbox()
            end
        elseif it then
            table.remove(A.inbox, V.sel.inbox or 1)
            A.saveInbox()
        end
    -- server
    elseif id == "srv_tab" then V.serverTab = arg V.sel.server = 1
    elseif id == "srv_boot" then
        SRV.setBoot(not SRV.bootOn())
        A.status(SRV.bootOn() and "This computer starts the Wordserver at boot." or "No longer starts at boot.", "ok")
    elseif id == "trunk_add" then
        local sid = tonumber(G.prompt("Trunk by radio", "Exchange station ID to link with (1-9999):", ""))
        if sid and sid >= 1 and sid <= 9999 then
            for _, s in ipairs(A.set.trunks) do if s == sid then return end end
            A.set.trunks[#A.set.trunks + 1] = math.floor(sid)
            A.saveSettings()
        end
    elseif id == "trunk_remove" then
        local row = V.serverList and V.serverList[V.sel.server or 1]
        if row and row.trunk then
            for i, s in ipairs(A.set.trunks) do if s == row.trunk then table.remove(A.set.trunks, i) end end
            A.saveSettings()
            for lid, l in pairs(T.rte) do
                if l.partnerId == row.trunk then
                    N.jobs[#N.jobs + 1] = function() if T.relay then pcall(T.relay.closeData, lid) end end
                end
            end
        else
            A.status("Pick an Exchange row to remove.", "err")
        end
    -- setup
    elseif id == "setup" then
        V.sel.setup = arg
        A.setupChange(V.SETUP[arg].key)
    end
end

-- Review --------------------------------------------------------------------------
-- A received document with the same name as a library one: compare, then decide.

function A.openReview(it)
    local new = D.staged(it.stagedId)
    if not new then
        it.done = "lost"
        A.saveInbox()
        return A.status("The received copy is missing.", "err")
    end
    local cur = it.docId and D.index[it.docId] and D.load(it.docId)
    if not cur then
        local m = D.findTitle(new.title)
        cur = m and D.load(m.id)
        it.docId = m and m.id
    end
    V.openViewer({ tab = "inbox", kind = "review", item = it, cur = cur or nil, new = new, side = "new" })
end

-- With its dialogs: asks before overwriting or discarding, and for the new name.
function A.review(action)
    local v = V.viewer
    if not (v and v.kind == "review") then return end
    local title = v.new.title
    if action == "overwrite" then
        if not G.confirm("Overwrite", "Replace \"" .. U.clip(title, 20) .. "\" with the received copy?", "Overwrite", true) then return end
        return A.reviewApply(v, "overwrite")
    elseif action == "rename" then
        local name = title .. " (" .. U.clip(v.item.fromName or "copy", 16) .. ")"
        local message = "Keep both: a name for the received copy:"
        while true do
            name = G.prompt("Rename", message, name)
            if not name or U.strip(name) == "" then return end
            name = U.strip(name)
            if not D.findTitle(name) then break end
            message = "That name is taken too. Another:"
        end
        return A.reviewApply(v, "rename", name)
    elseif action == "discard" then
        if not G.confirm("Discard", "Throw away the received copy?", "Discard", true) then return end
        return A.reviewApply(v, "discard")
    end
end

-- Without dialogs (tests call this): does what was decided and tells the sender.
function A.reviewApply(v, action, newTitle)
    local it = v.item
    if action == "overwrite" then
        local doc = U.copy(v.new)
        local cur = it.docId and D.index[it.docId] and D.load(it.docId)
        if cur then
            doc.id, doc.created, doc.rev = cur.id, cur.created, (cur.rev or 1) + 1
        else
            doc.id, doc.rev = U.uid(), 1
        end
        D.save(doc, false)
        if E.doc and E.doc.id == doc.id then E.open(D.load(doc.id)) end
        A.resolve(it, doc.id, "updated to v" .. doc.rev)
        A.status(doc.title .. " is now version " .. doc.rev .. ".", "ok")
    elseif action == "rename" then
        local doc = U.copy(v.new)
        local old = doc.title
        doc.id, doc.title, doc.rev = U.uid(), newTitle, 1
        if doc.paras[1] and doc.paras[1].st.sz == "h" and doc.paras[1].t == old then doc.paras[1].t = newTitle end
        D.save(doc, false)
        A.resolve(it, doc.id, "kept as " .. newTitle)
        A.status("Kept both: the received copy is " .. newTitle .. ".", "ok")
    else
        A.resolve(it, nil, "declined")
        A.status("Discarded the received copy.", "info")
    end
    V.viewer = nil
end

-- Closes review item `it`: `docId` is what it became (nil: nothing).
function A.resolve(it, docId, status)
    D.unstage(it.stagedId)
    it.stagedId, it.docId, it.done, it.unread = nil, docId, status, false
    A.saveInbox()
    local from, fromName, mid, title = it.from, it.fromName, it.mid, it.title
    N.jobs[#N.jobs + 1] = function() N.notify(from, fromName, mid, title, status) end
    os.queueEvent("ws_job")
    if A.isServer() then
        SRV.log({ body = { title = title }, from = from, fromName = fromName, to = N.id, toName = A.name() }, status, "review")
    end
    A.dirty = true
end

function A.setupChange(key)
    if key == "user" then
        local name = G.prompt("Your name", "Owner name written on your documents:", A.set.user)
        if name and U.strip(name) ~= "" then A.set.user = U.strip(name) end
    elseif key == "label" then
        local name = G.prompt("Computer name", "This computer's name on the network:", os.getComputerLabel() or "")
        if name and U.strip(name) ~= "" then
            os.setComputerLabel(U.strip(name):sub(1, 32))
            N.lastHello = -math.huge
        end
    elseif key == "mode" then
        A.set.mode = A.isServer() and "writer" or "server"
        if A.isServer() then SRV.load() else SRV.setBoot(false) end
        N.lastHello = -math.huge
    elseif key == "pageless" then A.set.pageless = not A.set.pageless
    else A.set[key] = not A.set[key] end
    A.saveSettings()
end

function A.keyPress(k)
    for _, t in ipairs(V.tabs()) do
        if k == t.key then return A.action("tab", t.id) end
    end
    if V.tab == "write" and E.doc then
        if G.ctrl then
            if k == keys.s then return A.saveDoc() end
            if k == keys.one then return E.setStyle("sz", "n") end
            if k == keys.two then return E.setStyle("sz", "h") end
            if k == keys.three then return E.setStyle("sz", "l") end
            if k == keys.rightBracket then return E.bump("ind", 1, 0, 4) end
            if k == keys.leftBracket then return E.bump("ind", -1, 0, 4) end
            if k == keys.l then return E.bump("sb", 1, 0, 3) end
            if k == keys.p then return A.action("pageless") end
            if k == keys.i then return E.setStyle("fi", not E.para().st.fi) end
        end
        E.key(k, G.ctrl, G.shift)
        return
    end
    if V.viewer and V.viewer.tab == V.tab then return A.viewerKey(k) end
    -- lists (and the grid: up/down move a row of tiles, left/right one tile)
    local area = V.tab
    if area == "docs" or area == "share" or area == "inbox" or area == "server" then
        local key = area == "docs" and (V.libMode() and "lib" or "docs") or area
        local cols = (area == "docs" and A.set.view ~= "list" and V.listArea and V.listArea.cols) or 1
        local sel = V.sel[key] or 1
        if k == keys.up then V.sel[key] = math.max(1, sel - cols) return end
        if k == keys.down then V.sel[key] = sel + cols return end
        if k == keys.pageUp then V.sel[key] = math.max(1, sel - 10) return end
        if k == keys.pageDown then V.sel[key] = sel + 10 return end
        if cols > 1 and k == keys.left then V.sel[key] = math.max(1, sel - 1) return end
        if cols > 1 and k == keys.right then V.sel[key] = sel + 1 return end
    end
    if area == "docs" then
        if k == keys.v then A.action(A.set.view == "list" and "view_grid" or "view_list")
        elseif k == keys.s then A.action(A.set.sort == "age" and "sort_alpha" or "sort_age")
        elseif k == keys.tab and not A.isServer() then A.action("docs_src", V.libMode() and "mine" or "lib")
        elseif V.libMode() then
            if k == keys.enter or k == keys.numPadEnter or k == keys.p then A.action("lib_preview")
            elseif k == keys.d then A.action("lib_get")
            elseif k == keys.r then A.action("lib_refresh") end
        elseif k == keys.enter or k == keys.numPadEnter then A.action("doc_open")
        elseif k == keys.n then A.action("doc_new")
        elseif k == keys.r then A.action("doc_rename")
        elseif k == keys.c then A.action("doc_copy")
        elseif k == keys.delete then A.action("doc_delete") end
    elseif area == "share" then
        if k == keys.enter or k == keys.numPadEnter then A.action("share_send")
        elseif k == keys.f then A.action("share_fax")
        elseif k == keys.d then A.action("share_pick") end
    elseif area == "inbox" then
        if k == keys.enter or k == keys.numPadEnter then A.action("inbox_open")
        elseif k == keys.m then A.action("inbox_read")
        elseif k == keys.delete then A.action("inbox_remove") end
    elseif area == "server" then
        if k == keys.b then A.action("srv_boot")
        elseif k == keys.left or k == keys.right then
            for i, st in ipairs(V.SERVER_TABS) do
                if st[1] == V.serverTab then
                    local j = (i - 1 + (k == keys.right and 1 or -1)) % #V.SERVER_TABS + 1
                    V.serverTab = V.SERVER_TABS[j][1]
                    break
                end
            end
        end
    elseif area == "setup" then
        if k == keys.up then V.sel.setup = math.max(1, (V.sel.setup or 1) - 1)
        elseif k == keys.down then V.sel.setup = math.min(#V.SETUP, (V.sel.setup or 1) + 1)
        elseif k == keys.enter or k == keys.numPadEnter then A.setupChange(V.SETUP[V.sel.setup or 1].key) end
    end
end

-- Keys while a document is shown read-only (library preview or review).
function A.viewerKey(k)
    local v = V.viewer
    local page = math.max(1, G.H - 7)
    if k == keys.up then v.scroll = v.scroll - 1
    elseif k == keys.down then v.scroll = v.scroll + 1
    elseif k == keys.pageUp then v.scroll = v.scroll - page
    elseif k == keys.pageDown or k == keys.space then v.scroll = v.scroll + page
    elseif k == keys.home then v.scroll = 0
    elseif k == keys["end"] then v.scroll = math.huge
    elseif k == keys.backspace then V.viewer = nil return
    elseif v.kind == "review" then
        if k == keys.left or k == keys.right or k == keys.tab then
            A.action("vw_side", v.side == "new" and "cur" or "new")
        elseif k == keys.o then A.review("overwrite")
        elseif k == keys.r then A.review("rename")
        elseif k == keys.x then A.review("discard") end
    elseif k == keys.d or k == keys.enter or k == keys.numPadEnter then
        A.action("lib_get")
    end
    v.scroll = math.max(0, v.scroll)
end

function A.click(btn, x, y)
    local h = G.find(x, y)
    if h then
        A.action(h.id, h.arg)
        if h.id:sub(1, 4) == "row:" then V.lastClick = U.now() end
        return
    end
    -- click in the page puts the cursor there
    if V.tab == "write" and E.doc and V.gm and y >= V.gm.top and y < V.gm.top + V.gm.h then
        local gr = y - V.gm.top + E.scroll
        local best
        for _, line in ipairs(E.lines) do
            if not line.gap then
                local r = V.lineRow(V.gm, line)
                if gr >= r and gr < r + line.rows then best = line break end
                if r <= gr then best = line end
            end
        end
        if best then
            E.toLine(best, x - V.gm.tx)
            E.goal = nil
        end
    end
end

---------------------------------------------------------------- coroutines

-- The UI: makes no C:EE calls (they would drop its events).
local function ui()
    G.splash(TEST == nil and A.quick)
    A.dirty = true
    local BACKGROUND = { timer = true, ws_job = true, ws_rx = true, cee_message = true, cee_fabric_message = true,
        rednet_message = true, comms_relay_data = true, comms_relay_data_sent = true, task_complete = true }
    local redraw, drawnAt = true, 0
    while true do
        if redraw or A.dirty or U.now() - drawnAt > 5000 then
            V.draw()
            drawnAt = U.now()
        end
        local ev = G.next()
        local e = ev[1]
        redraw = not BACKGROUND[e]
        if e == "char" and not G.ctrl then
            if V.tab == "write" and E.doc then E.insert(ev[2]) end
        elseif e == "paste" then
            if V.tab == "write" and E.doc then E.insert(ev[2]) end
        elseif e == "key" then
            if V.tab ~= "write" or not E.doc or G.ctrl or ev[2] >= keys.f1 and ev[2] <= keys.f12
                or keys.getName(ev[2]) and #keys.getName(ev[2]) > 1 then
                A.keyPress(ev[2])
            end
        elseif e == "mouse_click" then
            A.click(ev[2], ev[3], ev[4])
        elseif e == "mouse_scroll" then
            if V.tab == "write" and E.doc then
                E.scroll = math.max(0, E.scroll + ev[2] * 3)
                -- move the cursor along so drawing doesn't snap back
                local gm = V.gm
                if gm then
                    local cl = E.cursorLine()
                    if cl then
                        local r = V.lineRow(gm, cl)
                        if r - 1 < E.scroll or r > E.scroll + gm.h - 2 then
                            for _, line in ipairs(E.lines) do
                                if not line.gap and V.lineRow(gm, line) >= E.scroll + 1 then
                                    E.toLine(line, 0)
                                    if ev[2] > 0 then break end
                                    if V.lineRow(gm, line) >= E.scroll + gm.h - 2 then break end
                                end
                            end
                        end
                    end
                end
            elseif V.viewer and V.viewer.tab == V.tab then
                V.viewer.scroll = math.max(0, V.viewer.scroll + ev[2] * 3)
            elseif V.listArea then
                local key = V.listArea.key
                V.sel[key] = math.max(1, (V.sel[key] or 1) + ev[2] * (V.listArea.cols or 1))
            end
        end
    end
end

-- The receiver: only listens, so it never misses a message.
local function rx()
    while true do
        local ev = { os.pullEvent() }
        local e = ev[1]
        if e == "cee_message" then
            if type(ev[4]) == "table" and ev[4].ws == 1 then
                N.inq[#N.inq + 1] = { ev[4], { kind = "pin", pin = ev[2] } }
                os.queueEvent("ws_rx")
            end
        elseif e == "cee_fabric_message" then
            if type(ev[3]) == "table" and ev[3].ws == 1 then
                N.inq[#N.inq + 1] = { ev[3], { kind = "fabric" } }
                os.queueEvent("ws_rx")
            end
        elseif e == "rednet_message" then
            if ev[4] == "wordshare" and type(ev[3]) == "table" and ev[3].ws == 1 then
                N.inq[#N.inq + 1] = { ev[3], { kind = "rednet" } }
                os.queueEvent("ws_rx")
            end
        elseif e == "comms_relay_data" then
            local frame = U.unser(ev[5])
            if type(frame) == "table" and frame.ws == 1 then
                N.inq[#N.inq + 1] = { frame, { kind = "rte", link = ev[3] } }
                os.queueEvent("ws_rx")
            end
        elseif e == "comms_relay_data_open" or e == "comms_relay_data_close" then
            T.relayEvent(ev)
            os.queueEvent("ws_rx")
        elseif type(e) == "string" and e:sub(1, 13) == "telephone_fax" then
            FAX.event(ev)
            os.queueEvent("ws_rx")
        elseif e == "peripheral" or e == "peripheral_detach" then
            T.rescan = true
        end
    end
end

-- The worker: every C:EE and peripheral call happens here.
local function worker()
    T.scan()
    while true do
        while #N.jobs > 0 do
            local job = table.remove(N.jobs, 1)
            local ok, err = pcall(job)
            if not ok then A.status("Error: " .. tostring(err), "err") end
        end
        while #N.inq > 0 do
            local item = table.remove(N.inq, 1)
            if item[1] == "hello-rte" then
                N.hello({ kind = "rte", link = item[2] })
            else
                local ok, err = pcall(N.onFrame, item[1], item[2])
                if not ok then A.status("Network error: " .. tostring(err), "err") end
            end
        end
        local now = U.now()
        if T.rescan or now - T.lastScan > 10000 then
            T.rescan = false
            T.scan()
        end
        T.trunks(now)
        local ok, err = pcall(N.tick, now)
        if not ok then A.status("Network error: " .. tostring(err), "err") end
        while #N.txq > 0 do
            local item = table.remove(N.txq, 1)
            T.send(item[1], item[2])
        end
        if A.dirty then os.queueEvent("ws_redraw") end
        local t = os.startTimer(0.1)
        while true do
            local e, p = os.pullEvent()
            if (e == "timer" and p == t) or e == "ws_job" or e == "ws_rx" then break end
        end
    end
end

---------------------------------------------------------------- main

local function main()
    for _, a in ipairs(ARGS) do if a == "--server" then A.forceServer, A.quick = true, true end end
    if not fs.exists(ROOT) then fs.makeDir(ROOT) end
    A.loadSettings()
    if A.forceServer and not A.isServer() then A.set.mode = "server" A.saveSettings() end
    D.scan()
    A.inbox = U.loadTable(A.inboxPath, {})
    if A.isServer() then SRV.load() V.tab = "server" end
    G.palette(true)
    G.resize()
    local ok, err = pcall(parallel.waitForAny, ui, rx, worker)
    if E.doc and E.dirty then pcall(D.save, E.doc) end
    if A.isServer() then pcall(SRV.save) pcall(SRV.saveSpool) end
    G.palette(false)
    G.native.setBackgroundColour(colours.black)
    G.native.setTextColour(colours.white)
    G.native.clear()
    G.native.setCursorPos(1, 1)
    if not ok and err ~= "Terminated" then printError(err) end
end

if TEST then
    return { U = U, F = F, D = D, LAY = LAY, E = E, N = N, T = T, SRV = SRV, FAX = FAX, G = G, V = V, A = A, LIB = LIB,
        main = main, ui = ui, rx = rx, worker = worker }
end
main()
