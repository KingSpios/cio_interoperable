# CIO Telephones
A CIO Telephone (CPG, CEE, Interoperable or Radio) cabled to this computer becomes a `cio_telephone` peripheral. It needs the ComputerCraft CEE Addon. Iden's Decor phones are not covered.

## Connecting
* Run a Peripheral Cable from the phone's tap (the Radio Telephone's data pin) to this computer's signal pin.
* Type `peripherals`: the phone is listed as `cio_telephone`. Give it a second.
* In Lua: `p = peripheral.find("cio_telephone")`
* `cio_telephone` is a peripheral type, not a program.

## Try it
* Type `lua`, then:
  `p = peripheral.find("cio_telephone")`
  `p.getNumber()`   `p.getState()`
  `p.dial(1234)`    `p.answer()`   `p.hangUp()`
* Type `exit()` to leave the lua prompt.

## Numbers
Numbers look like `AAA-NNNNNN`: area code 0-999, then up to 6 of 0-9, # and *. A bare number means this phone's own area code. Pass a string or a whole number: `dial(1234)` is `dial("1234")`. Quote anything with a dash, a leading zero, # or *: `dial("042-0123")`.

## Settings
* `getKind()` - "cpg", "cee", "interoperable" or "radio"
* `getNumber()` `getAreaCode()` `getLocalNumber()`
* `setNumber(area, number)` `setAreaCode(area)` `setLocalNumber(number)` - false, "taken" if in use
* `getLabel()` `setLabel(text)`
* `isPowered()` `isOverheating()`
* `isAutoAnswer()` `setAutoAnswer(on)`
* `isPulse()` `setPulse(on)` - Pulse (3s) on calls placed from here
* `getDialTarget()` `setDialTarget(number)` - what the handset calls

## Calls
* `getState()` - "idle", "calling", "ringing" or "in_call"
* `getPartner()` - number, label of the other end
* `dial([number])` - true, or false and why: in_call, unpowered, no_number, own_number, not_found, busy, channel_busy
* `answer()` `hangUp()`
* `listReachable()` - {number=, label=, busy=} for each phone it can reach

## Radio Telephone
Calls other Radio Telephones on the same channel over C:EE radio. Cable its TX pin to TX antennas and its RX pin to RX antennas; both phones need both, in reach of each other.
* `isRadio()` - true for a Radio Telephone (the rest throw on other phones)
* `getBand()` `setBand(start [, width])` - a band of 1-32 channels in 0-6000 (the Radio Modem's). Idle phones listen on its first channel (paging); a call moves to a free channel in it
* `getCallChannel()` - the call's channel, nil when idle
* `getFrequency()` `setFrequency(channel)` - the band's start
* `getFrequencyRange()` - 0, 6000
* `getTxLevel()` `setTxLevel(level)` `getMaxTxLevel()` - 0 to 32, 40 blocks each (dish 190)
* `getRadioStatus()` - {frequency=, bandWidth=, activeChannel=, txLevel=, txAntennas=, rxAntennas=, range=, transmitting=, available=, signal= (0-3), margin=, interference=, breakingUp=, lastError=}
* A channel is shared air: if another transmitter (a phone on a call, or a modem that sent in the last 2 s) reaches either phone on it, `dial` gives false, "channel_busy". One that out-shouts a call in progress breaks it up; after 3 s the call drops.

## Radio phones and TeleLink
A Radio Telephone is a TeleLink station of its own (the protocol Telecontrol and Radiotronic speak): a computer on a Radio Modem on its channel that it reaches can call it and be called. Its station id is `getRadioStatus().stationId` (negative), the `from` of its `cee_radio_message`s. A number no radio phone in reach has goes on the air as a TeleLink `dial` for a computer (an exchange) to carry: to the number's own station, else its area's exchange (`AAA-*` in the directory), else the village exchange (`*`). Telecontrol 1.2's Exchange mode is such an exchange (with one village modem pair per band channel, each call through it gets its own channel, named in TeleLink's `ch`): it serves one area code, relays calls in its village and sends other areas' calls over a trunk modem pair (dishes, the addon's repeaters) to their exchanges. TeleLink 2 adds `v = 2` and `ep` (the phone's place) to dial, ring and answer: pass `ep` on, and two radio phones' voices are joined directly instead of travelling as audio messages.

## Call audio
Needs Simple Voice Chat. Samples are 48 kHz, -128 to 127, as a speaker's `playAudio` takes.
* `hasAudio()`
* `readAudio([max])` `getAudioWaiting()` - what the earpiece hears
* `readMic([max])` `getMicWaiting()` - what the mouthpiece hears
* `sendAudio(samples)` `getAudioQueued()` - play at the far phone
* `playAudio(samples)` `getPlayQueued()` - play at this phone
* Results: true, or false and "not_in_call", "no_audio" or "full" (wait, retry)

## External calls
The computer itself is the far end (radio links):
* `setExternalRouting(on)` - repeat every 1-2 s to hold it
* `isExternalRouting()` `isExternalCall()`
* `ringExternal(number [, label])` `connectExternal()` `setExternalLabel(text)`

## Fax
Pages cross an answered call at 6,000 characters a second, after 2 s of handshake.
* `fax(number, doc)` - dial, wait up to 30 s for an answer, send, hang up
* `fax(doc)` - send over the call already answered
* doc: a string (one page) or {title=, owner=, pages={"...", ...}}; a printed page is 25x21
* Results: true, or false and "fax_busy", "no_call", "external", or a dial result
* `getFaxStatus()` - {state=, number=, title=, pages=, sent=, total=, seconds=} or nil
* `cancelFax()` `getFaxRate()`
* Answer `telephone_fax_ring` calls with `answer()`, or let a fax machine pick up

## Events
* `telephone_ring` (name, number, label)
* `telephone_answer` (name, number, label)
* `telephone_hangup` (name)
* `telephone_dial` (name, number) - external call placed
* `telephone_audio` (name), `telephone_mic` (name) - audio waiting
* `telephone_fax_ring` (name, number, label) - the ringing call is a fax
* `telephone_fax_incoming` (name, number, label, title, bytes)
* `telephone_fax` (name, number, label, fax) - a whole fax arrived
* `telephone_fax_start` (name, number, bytes), `telephone_fax_sent` (name, number, pages, receivers)
* `telephone_fax_failed` (name, number, reason) - "rejected", "no_answer", "line_dropped", "cancelled"

## Example
  local p = peripheral.find("cio_telephone")
  while true do
    local ev = os.pullEvent()
    if ev == "telephone_ring" then p.answer() end
  end

See also: `help power kit`, `help cio`. Ready-made apps: Telecontrol, Wordshare (fax).
