# Create: Interoperable
CIO's telephones, Radio Telephone Interconnects, Microphones, Power Kits and Inverters can be run from this computer through the ComputerCraft CEE Addon's Peripheral Cable.

## Topics
* `help telephone` - CIO Telephones (`cio_telephone`)
* `help power kit` - Power Kits, Tier 2 to 4 (`cio_power_kit`)
* `help interconnect` - Radio Telephone Interconnects (`cio_comms_relay`)
* `help microphone` - Microphones (`cio_microphone`)
* `help inverter` - CIO and CEE Inverters (`cio_inverter`)
* `help traffic` - CEE-wired Traffic Lights (`cio_traffic_signal`)
* `help train` - CEE-wired Train, Searchlight and Indicator Signals and Crossing Lights (`cio_train_signal`)
* `help apps` - CIO's ready-made apps (Folio, Radiotronic, Redsignal, Publister, Telecontrol, KitControl, Microcast, Greenlight, Frostfire), when the server has them turned on

## Quick start
* Cable the phone's tap, the interconnect's, microphone's or inverter's data pin, or the kit's signal nub, to this computer's signal pin.
* Type `peripherals` to see what is connected.
* Type `lua`, then `peripheral.find("cio_telephone")`, `peripheral.find("cio_microphone")` or `peripheral.find("cio_power_kit")`.
