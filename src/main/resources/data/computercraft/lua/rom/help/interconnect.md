# Radio Telephone Interconnect
Joins Radio Telephones to the wired phones, as a real radiotelephone interconnect joins a mobile radio system to the telephone exchange. Cabled to this computer it becomes a `cio_comms_relay` peripheral (needs the ComputerCraft CEE Addon).

## Wiring
* Top: TX connector (left) to TX antennas, data connector (middle) to this computer, RX connector (right) to RX antennas - Peripheral Cables, as on a Radio Telephone.
* Bottom: supply - and + (12-240 V), and the tap (middle) on the wired phones' tap wire.

## How calls go
* A radio phone dials a wired phone's number: when an interconnect hears it (the phone's paging channel inside the interconnect's band, a radio path both ways) and its tap reaches that phone, the call goes through.
* A wired phone dials a radio phone's number: the same, the other way.
* A wired phone dials a wired phone on another interconnect's tap: when the two interconnects hear each other (a radio path both ways, a channel both bands share), the call goes over that trunk.
* Every call takes its own channel of the band (the highest one free at both ends). A full band answers busy.
* Area code: only wired phones with it are served (none set: every area).

## Station ID, ping and lock
* Station ID: 1-9999, set on the screen's link plate or with `setId`. Other interconnects ping and lock to it.
* PING: asks the interconnect with the target ID whether the two would trunk now. The answer shows on the small screen after about a second: link ok, no reply (out of reach), no band (no shared channel), far end off, locked/refused (a lock in the way), not found (no loaded interconnect has that ID).
* LOCK: trunks only with the interconnect bearing the target ID. Radio phones are still served. Unlocked, it trunks with any interconnect it hears.
* LINK lamp: lit while a trunk partner is in reach (the locked one, when locked).

## Methods
* `getLabel()` `setLabel(text)` - at most 16 characters
* `getBand()` - low, high, width; `setBand(low, high)` - 0-6000, at most 32 channels
* `getLevel()` `setLevel(0-32)` `getMaxLevel()` - TX level, as the Radio Modem's
* `getAreaCode()` - the area served, or nil for every area; `setAreaCode(n)`, `setAreaCode()` for every area
* `isEnabled()` `setEnabled(bool)` - the on/off switch (off drops every call)
* `isPowered()`, `getAntennas()` - tx, rx, reach in blocks
* `getId()` `setId(n)` - the station ID (nil: none); `setId()` clears it
* `getLock()` `lock(n)` `unlock()` - the station ID it alone trunks with (nil: unlocked)
* `ping(n)` - ping station ID n; the answer comes as an event; `getPing()` - id, result, margin
* `getCalls()` - {channel=, radio=, wired=, state=} per radio call, {channel=, trunk=true, wired=, far=, partnerId=, state=} per trunk call; `getChannelsInUse()` - calls, width
* `hangUp(channel)` - ends the call on that channel
* `listRadioPhones()` `listWiredPhones()` - {number=, label=, busy=} each
* `getStatus()` - everything at once

## Events
* `comms_relay_call(name, channel, radioNumber, wiredNumber)` - a radio call took a channel
* `comms_relay_trunk(name, channel, wiredNumber, farNumber, partnerId)` - a trunk call took a channel
* `comms_relay_end(name, channel)` - the channel is free again
* `comms_relay_ping(name, id, result, margin)` - a ping's answer: "ok", "no_reply", "no_band", "partner_off", "locked", "refused", "not_found", "self", "no_id", "no_antenna", "off"
* `comms_relay_pinged(name, fromId)` - another interconnect pinged this one
