# CIO Power Kits
A Tier 2 (Domestic), Tier 3 (Commercial) or Tier 4 (Industrial) Power Kit of either grid, cabled to this computer, becomes a `cio_power_kit` peripheral. It needs the ComputerCraft CEE Addon. The Tier 1 (Improvised) kit has no signal nub.

## Connecting
* Run a Peripheral Cable from the kit's signal nub (the 1 px nub under its body) to this computer's signal pin.
* Type `peripherals`: the kit is listed as `cio_power_kit`. Give it a second.
* In Lua: `k = peripheral.find("cio_power_kit")`
* `cio_power_kit` is a peripheral type, not a program.

## Try it
* Type `lua`, then:
  `k = peripheral.find("cio_power_kit")`
  `k.getStatus()`   `k.isOn()`   `k.setOn(false)`
* Type `exit()` to leave the lua prompt.

## Names
* Rails: "12v" (the 12 V pool) and "120v" (the 120 V pool); "lv" and "mv" work too.
* Tier 4 levers: "main", "line", "120v", "12v". Each at a step from 0 (full power) to 5 (off), 20 % less per step. ("hv" still works for "line".)
* Line Outlet: the top pins of Tier 3 and 4 that are not 120 V or 12 V. A regulated outlet with its own voltage, whatever the intake tap: fixed 240 V on Tier 3; 120 V, 240 V or 1 kV on Tier 4. Its power is billed through the kit.

## Identity and switch
* `getTier()` - 2, 3 or 4
* `getGrid()` - "cpg" or "cee"
* `getName()`
* `isOn()` `setOn(on)` - the slide switch, E-Stop or main lever
* `isPowered()` - intake or a rail is live

## Intake
* `getIntakeVoltage()`
* `getIntakeTap()` - index, label, volts
* `getIntakeTaps()` - {label=, volts=} each
* `setIntakeTap(index)` - from 1

## Readouts
* `getUsage()` - total watts
* `getRail(name)` - {watts=, voltage=, softCap=, hardCap=, load=, live=, faulted=, appliances=}
* `getRails()` - both rails
* `getLineOutletWatts()` - 0 on Tier 2 (`getHvFeedWatts()` is the old name)
* `getTemperature()` `getOverheatTemperature()` - degrees C
* `getFaultProgress()` - 0 to 1 toward detonation
* `getStatus()` - everything above in one table, in one tick

## Line Outlet (Tier 3 and 4)
* `getLineOutlet()` - index, label, volts
* `getLineOutletVoltages()` - {label=, volts=} each
* `setLineOutletVoltage(index)` - from 1; Tier 4 only (Tier 3 is fixed at 240 V)

## Tier 4 levers
* `hasLevers()`
* `getLevers()` - {main=, line=, ["120v"]=, ["12v"]=}
* `setLever(name, step)` - 0 full ... 5 off

## Overvoltage (every tier)
* `getOvervoltage()` - {ratio=, band=, stress=, voltage=, tapVoltage=}
  band: "normal" (to 110% of the tap), "warn" (to 130%, runs hot), "unregulated" (to 200%, outlets rise, stress 0..1 climbs to failure), "flashover" (past 200%, explodes)

## Tier 4 protection and meter
* `getProtection()` - {tripped=, cause=, tripValue=, lineBreakerOpen=, shedLine=, shed120v=, tapMismatch=, ov=, uv=, oc=, ot=, auto_tap=, shed=, derate=}
* `setProtection(name, on)` - "ov", "uv", "oc", "ot", "auto_tap", "shed", "derate"
* `resetRelay()` - true, or false and why ("blocked_overvoltage", ...)
* `getMeter()` - kWh {intake=, ["120v"]=, ["12v"]=, line=}, peak= kW, seconds=
* `resetMeter()`
* `getTripLog()` - {event=, value=, secondsAgo=} each, newest first
A redstone signal on a Tier 4 kit holds it tripped (remote trip); a comparator reads its busiest rail's load.

## Events
* `power_kit_state` (name, on, powered) - switched, intake gained or lost, or a rail faulted or recovered
* `power_kit_trip` (name, cause) - Tier 4 relay tripped ("overvoltage", "undervoltage", "overload", "overheat", "remote") or "reset"

## Example
  local k = peripheral.find("cio_power_kit")
  local s = k.getStatus()
  print(s.usage .. " W, " .. s.temperature .. " C")
  if s.temperature > 0.9 * s.overheatTemperature then
    k.setOn(false)
  end

Every call that reads the kit takes one game tick, so prefer `getStatus()`.

See also: `help telephone`, `help cio`. Ready-made app: KitControl.
