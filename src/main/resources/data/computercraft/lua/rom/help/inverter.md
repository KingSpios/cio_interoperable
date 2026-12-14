# Inverters
The CIO Inverter (15 kW) and the CEE Inverter (20 kW, in a synchroscope's case) turn Electro Energetics DC into real three-phase AC (a true sine wave, as CEE's own three-phase alternator makes). Cabled to this computer either becomes a `cio_inverter` peripheral (needs the ComputerCraft CEE Addon).
CEE's server config `microTicks` sets how fine the wave is: at 32 (the most) it runs up to 100 Hz; at the default 1 only a few Hz.

## Wiring, CIO Inverter
* Top: L1 (left), L2 (middle), L3 (right), seen from the front. Right side: the neutral (the star point; ground it with a Ground Rod if you want it at ground).
* Underneath: DC- (left), DC+ (right), 10-4000 V, and the thick data pin in the middle (a Peripheral Cable to this computer).

## Wiring, CEE Inverter
* Top rail: L1, L2, L3 in the same spots as a Synchroscope's, so the rails wire straight across (seen from the front that is L3, L2, L1, left to right). Bottom rail: DC-, ground (the star point), DC+.
* The data pin is on its right side, seen from the front.
* The two sides share no wire: the AC output is isolated from the DC input.
* Each phase gives the DC input's voltage to the neutral (120 V DC: 120 V per phase, 208 V between phases), or less when regulated.

## Sharing a grid
When switched on it first listens for 1-2 seconds with its output open.
* Nothing on its phase pins: it starts its own grid (frequency, sequence and voltage from its settings).
* A live three-phase grid (an alternator, another inverter): it syncs to it and feeds it. It follows the grid's frequency and sequence, puts its current exactly in phase with the grid's voltage and tops the grid up to its voltage setting (or, with no setting, to the grid's voltage when it joined), up to its rating. It never fights the grid's own source.
* It won't join a grid above its DC input or outside 1-100 Hz; it says why (`getStatus().grid.note`).
* If the grid goes away it notices within a second, stops, waits 3 seconds and listens again.
* If it is running its own grid and another source fights it out of step, it stops and syncs to that one.
* While it follows a grid its frequency and sequence are the grid's: the panel locks them and the frequency knob on the box won't turn.
* The override (a switch under a hinged cover on the panel, or `setOverride(true)`) makes it run its own grid on its settings and ignore everything else. Out of step with a live grid it will fight it. Closing the cover turns it off.

## Methods
* `isEnabled()` `setEnabled(bool)` - the on/off push button; switching on resets a trip
* `getFrequency()` `setFrequency(hz)` - 1-100 Hz; multiples of 10 Hz read steadiest on CEE's meters
* `getVoltage()` `setVoltage(volts)` - volts per phase the regulator holds; 0 follows the DC input
* `getSequence()` `setSequence("ABC" or "ACB")` - ACB swaps L2 and L3 (a motor turns the other way)
* `getOverride()` `setOverride(bool)` - run its own grid whatever is on the output
* `getPhases()` - {name=, volts= (to neutral), lineVolts= (to the next phase: L1-L2, L2-L3, L3-L1), amps=, watts=, angle=} for L1-L3
* `getStatus()` - everything at once: state, dcVolts, dcAmps, frequency, runningFrequency, sequence, voltage, tap, watts, maxWatts (15000 or 20000), phases, grid = {following, override, volts, frequency, sequence, target, note}

## States
* `off`, `no_dc` (under 10 V), `reversed` (swap DC+ and DC-), `overvoltage` (over 4000 V)
* `starting` (the DC is healthy again: it starts after a one-second check)
* `running`, `limit` (in current limit: 150% of the rated amps for a minute, then rated; the voltage sags, it never trips on this)
* `tripped` (a short faster than the current limit: switch it on again)
* `syncing` (listening for a grid, or waiting after losing one), `grid` (following another source's grid), `grid_fault` (a grid is there it can't join)

## Grid notes (`getStatus().grid.note`)
* `none`; `standby` (the grid is at its target already: feeding nothing); `holding` (at full power, grid still under target)
* `dc_too_low` (the grid's phase voltage is above the DC input), `bad_frequency`, `not_ac` (DC, one phase or noise on the phase pins)
* `lost` (the grid went away), `foreign` (another source fought its own grid out of step), `backfeed` (another source pushes power back into its own grid)
* `override` (the override is on)

## Events
* `inverter_state(name, state)` - the state changed
* `inverter_grid(name, note)` - the grid note changed
* `inverter_trip(name)` - a short tripped it
