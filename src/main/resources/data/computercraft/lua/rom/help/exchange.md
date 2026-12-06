# Radio Telephone Exchange
Joins Radio Telephones to the wired phones, as a real radiotelephone exchange joins a mobile radio system to the public telephone network. Cabled to this computer it becomes a `cio_comms_relay` peripheral (needs the ComputerCraft CEE Addon).

## Wiring
* Top: TX connector (left) to TX antennas, data connector (middle) to this computer, RX connector (right) to RX antennas - Peripheral Cables, as on a Radio Telephone.
* Bottom: supply - and + (12-240 V), and the tap (middle) on the wired phones' tap wire.

## How calls go
* A radio phone dials a wired phone's number: when an exchange hears it (the phone's paging channel inside the exchange's band, a radio path both ways) and its tap reaches that phone, the call goes through.
* A wired phone dials a radio phone's number: the same, the other way.
* A wired phone dials a wired phone on another exchange's tap: when the two exchanges hear each other (a radio path both ways, a channel both bands share), the call goes over that trunk.
* Every call takes its own channel of the band (the highest one free at both ends). A full band answers busy.
* Area code: only wired phones with it are served (none set: every area).

## Station ID, ping and lock
* Station ID: 1-9999, set on the screen's link plate or with `setId`. Other exchanges ping and lock to it.
* PING: asks the exchange with the target ID whether the two would trunk now. The answer shows on the small screen after about a second: link ok, no reply (out of reach), no band (no shared channel), far end off, locked/refused (a lock in the way), not found (no loaded exchange has that ID).
* LOCK: trunks only with the exchange bearing the target ID. Radio phones are still served. Unlocked, it trunks with any exchange it hears.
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

## Data links
Text between computers cabled to two exchanges, on a channel of their shared band (it counts as a call), 6,000 characters a second each way.
* `openData(id)` - link number and channel, or nil and "no_id", "self", "not_found", "off", "no_reply", "no_channel"
* `sendData(link, text)` - true, or false and "no_link", "too_long" (64 KiB), "full"
* `closeData(link)` `getDataLinks()` `getDataRate()`
* A link closes after 60 s with nothing sent, or when the two can no longer trunk

## Events
* `comms_relay_call(name, channel, radioNumber, wiredNumber)` - a radio call took a channel
* `comms_relay_trunk(name, channel, wiredNumber, farNumber, partnerId)` - a trunk call took a channel
* `comms_relay_end(name, channel)` - the channel is free again
* `comms_relay_ping(name, id, result, margin)` - a ping's answer: "ok", "no_reply", "no_band", "partner_off", "locked", "refused", "not_found", "self", "no_id", "no_antenna", "off"
* `comms_relay_pinged(name, fromId)` - another exchange pinged this one
* `comms_relay_data_open(name, link, partnerId, channel, opener)` - a data link opened (both ends)
* `comms_relay_data(name, link, fromId, text)` - a whole message arrived
* `comms_relay_data_sent(name, link, queued)` - a message is across
* `comms_relay_data_close(name, link, reason)` - "closed", "lost", "idle", "off", "gone"
