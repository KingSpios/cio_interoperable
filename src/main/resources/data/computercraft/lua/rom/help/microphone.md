# Microphone
Hears what is around it the way a CIO phone on a call does, for this computer: voices (Simple Voice Chat) and every other sound (blocks, mobs, machines, jukebox songs). Cabled to this computer it becomes a `cio_microphone` peripheral (needs the ComputerCraft CEE Addon).

## Wiring
* All three pins stick out of the back of the base (its north side when the grille faces south): data in the middle (a Peripheral Cable to this computer), and the supply, 12-240 V, 2 W: seen from the front, - on the left and + on the right.
* Its switch is the indicator light on the front of the base (a Create value box: OFF / ON). ON only takes while it is powered, and it drops back to OFF after a second without power. The light glows while it is on.
* It listens only while it is on and something listens: a computer (mounted on one, or read in the last 5 seconds) or a wired speaker.
* Speakers wired to the data pin play what it hears directly, with no program. Each needs its own power; up to 8.
* Range: voices as far as a phone picks them up (5 blocks by default, half when whispering), other sounds 16 blocks.

## Methods
* `getLabel()` `setLabel(text)` - at most 16 characters
* `isEnabled()` `setEnabled(bool)` - the on/off switch; `setEnabled(true)` returns false (and it stays off) without power
* `isPowered()`, `getVoltage()`, `isLive()` - hearing right now
* `getRange()` - voice blocks, sound blocks; `getStatus()` - everything at once
* `hasAudio()` - true when voice can be heard (Simple Voice Chat installed)
* `readAudio([max])` - voices since the last read: 48 kHz samples, -128 to 127 (a speaker's `playAudio` takes them), or nil
* `readDfpwm([max])` - the same as DFPWM bytes (`cc.audio.dfpwm` decodes them; TeleLink radio audio carries them), or nil
* `getAudioWaiting()` - samples waiting
* `readSounds()` - other sounds since the last read: {op=, sound=, category=, volume=, pitch=} each, oldest first
* `getSoundsWaiting()` - sounds waiting

## Sounds
* op `play` - a one-off sound: `speaker.playSound(s.sound, s.volume, s.pitch)`
* op `start` / `update` / `stop` - a machine's loop, or a song (`song` = true); `id` names it, a start may carry `elapsed` ticks
* `volume` is how loud it is at the microphone, 0-1

## Events
* `microphone_audio(name)` - voice arrived
* `microphone_sound(name)` - sounds arrived

## Broadcasting
Run `microcast` (C:\JavaProjects\Microcast): Broadcast sends the microphone over a Radio Modem; Listen plays a broadcast on Electric Speakers. CIO radio receivers on the channel play the voice too.
