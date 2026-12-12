# CEE-wired Traffic Lights
The CEE-wired Traffic Light is a three-lamp signal head, two blocks tall. Cabled to this computer it becomes a `cio_traffic_signal` peripheral (needs the ComputerCraft CEE Addon).

## Wiring
* The pins are on the junction box behind the lower block. Seen from the front: Supply + on the left side, Supply - on the right side. The data pin is set into the box's back, just showing (a Peripheral Cable to this computer).
* Supply: 120-330 V AC or DC, full brightness. From 89 V up to 120 V the lamps brown out (lit but dim); under 87 V they go dark, and over 330 V the controller switches them off. It draws 3 W plus 15 W per lit lamp at 120 V.
* Hung on a Utility Pole (back to the pole) whose BASE's streetlighting pins are live, it runs on that feed like a Streetlight; its own supply pins are then not needed.

## Who drives the lamps
In this order: a computer (after its first lamp command), then an auxiliary's controller, then the signal's own phase timer, then redstone.
* Redstone: the strongest signal into either block sets the lamp: 0-5 green, 6-10 yellow, 11-15 red.
* Phases: open the signal with an empty hand. Up to 10 phases, each with every lamp off, on or blinking and a time in seconds; with the timer on they loop.
* Links: signals whose data pins share a wire (any wire or Peripheral Cable, through connectors) are linked. Tick "Auxiliary" on a signal and it stops timing itself: whenever its linked controller changes phase, it moves to the phase with the same number in its own list. Linked signals can be edited from any of them.
* A wrench turns the head 45 degrees towards the side you hit, once each way.

## Methods
* `setLamp(lamp, state)` - lamp `"red"`, `"yellow"` or `"green"`; state `true`, `false`, `"on"`, `"off"` or `"blink"` (1 Hz, all blinking lamps in step). Takes control.
* `setLamps(red, yellow, green)` - all three at once, same states
* `clear()` - all lamps off, still under computer control
* `getLamps()` - what the computer has set: {red=, yellow=, green=} as "on", "off" or "blink"
* `getLit()` - which lamps are lit right now (they need power): {red=, yellow=, green=} true/false
* `getControl()` - `"computer"`, `"auxiliary"`, `"timer"` or `"redstone"`
* `setControl("computer", "timer" or "redstone")` - take the lamps, run the phases, or go back to redstone
* `getPhase()` - {index= (from 1), count=, secondsLeft=, timer=, auxiliary=}
* `setPhase(n)` - jump to phase n and restart its time; linked auxiliaries follow
* `getPhases()` - the program: {red=, yellow=, green=, seconds=} per phase
* `getRedstone()` - the redstone signal into the signal, 0-15
* `getStatus()` - everything at once: control, powered, brownout, poleFed, volts, watts, redstone, redstoneAspect, lamps, lit, phase, links

Computer control lasts while a computer is mounted on the signal. With none mounted, it ends 5 seconds after the last call.

## Events
* `traffic_signal_power(name, powered)` - the supply came or went

## Example
```
local s = peripheral.find("cio_traffic_signal")
while true do
  s.setLamps(false, false, true) sleep(8)
  s.setLamps(false, true, false) sleep(2)
  s.setLamps(true, false, false) sleep(8)
  s.setLamps(true, true, false) sleep(1)
end
```

Ready-made app: Greenlight (`greenlight`).
