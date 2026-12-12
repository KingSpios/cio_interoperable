# CEE-wired Train Signals
Four heads show named aspects and share everything below. Cabled to this computer either becomes a `cio_train_signal` peripheral (needs the ComputerCraft CEE Addon).
* CEE-wired Train Signal (Flaresley, two blocks): four lenses, `top`, `upper`, `middle`, `lower`, each green, blue, orange, yellow, red or white per aspect (classically green, yellow, red, yellow).
* CEE-wired Searchlight Signal (Searchsley, one block): one lens, `lens`, green, white, yellow or red.
* CEE-wired Indicator Signal (Topsley, one block): one lens, `display`, with fifteen displays: `white`, `yellow`, `orange`, `red`, `o_green`, `x_red`, `forward`, `left`, `right`, `digit_1` to `digit_6` (the symbols light on a dark lens). On the screen its display is picked with a slider.
* CEE-wired Crossing Light (Crossingsley, two blocks): two lamps, `top` and `bottom`, each red, yellow or white.

## Wiring and power
* As the CEE-wired Traffic Light: Supply + on the left side, Supply - on the right side, the data pin set into the back. 120-330 V AC or DC; dim from 89 V. Hung on a Utility Pole it can run on the pole's streetlighting feed.

## Aspects
Open the signal with an empty hand. Each aspect has a name, a redstone range (two strengths 0-15) and what every lens does (off, on, blinking, and its colour where it has several). Aspects are checked top to bottom: the first whose range holds the strength is shown; none: dark.

## Modes
* `redstone` - the nearest redstone dust straight below, up to the scan depth (1-15 blocks); no dust: the redstone fed into the signal itself.
* `create` - the nearest Create train signal straight below, in the same depth, counted as strength: green 0, yellow 11, red 15.
* `manual` - the aspect picked on the screen.
* `computer` - the aspect a computer set.

## Methods
* `getAspectNames()` - the aspects' names in order
* `getHead()` - `"flaresley"`, `"searchsley"`, `"topsley"` or `"crossingsley"`
* `getLenses()` - the lenses, top to bottom: {name=, colours={...}}
* `getAspects()` - every aspect: {name=, min=, max=, lenses={<lens>={state=, colour=}}}
* `getAspect()` - the aspect shown: {index=, name=}, or nil when dark
* `setAspect(nameOrNumber)` - show an aspect (switches to computer mode); returns its name
* `getMode()` `setMode("redstone", "create", "manual" or "computer")`
* `getScanRange()` `setScanRange(1-15)`
* `getReading()` - {redstone=, dustDepth= (0: no dust), create= ("red", "yellow", "green", "invalid" or nil), createDepth=}
* `getStatus()` - everything at once

## Events
* `train_signal_aspect(name, aspectName, index)` - the shown aspect changed ("" and 0 when dark)
* `train_signal_power(name, powered)` - the supply came or went

## Example
```
local s = peripheral.find("cio_train_signal")
print(textutils.serialise(s.getAspectNames()))
s.setAspect("caution")
```

Ready-made app: Greenlight (`greenlight`).
