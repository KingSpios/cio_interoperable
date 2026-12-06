-- Wordserver - starts Wordshare as a Wordserver on this computer.
--
-- A Wordserver holds documents for writers who are away, routes them between
-- computers and other Wordservers (cable, rack, modem, or Radio Telephone
-- Exchange data links), and keeps a library writers can browse, preview and
-- download from. Same-name uploads wait in its Inbox for review.
--
-- This is the same program as `wordshare`, opened in server mode: both share
-- one network core, so they always speak the same protocol.
--
-- Built with Claude Code. Source: C:\JavaProjects\Wordshare.

local prog = shell.resolveProgram("wordshare")
if not prog then
    printError("Wordserver needs the wordshare program on this computer.")
    return
end
if shell.execute then
    shell.execute(prog, "--server", ...)
else
    shell.run(prog, "--server", ...)
end
