# CIO computer apps
Create: Interoperable installs these apps on every computer. Type the name to run one.

* `folio` - text file manager, PC import/export and Claude chat (PC side needs `folio_bridge.py`)
* `radiotronic` - C:EE radio modems: stations, wiring, console, links, relay, automation, phones
* `redsignal` - program the computer's six redstone faces
* `publister` - browse text files and print them on a printer
* `telecontrol` - CIO telephones: dial, speakerphone, radio line, exchange
* `kitcontrol` - CIO Power Kits: rails, levers, overheat guard
* `microcast` - broadcast a CIO Microphone over C:EE radio, or listen to one
* `greenlight` - CEE-wired signals: traffic light lamps and phases, train signal aspects, all stop
* `frostfire` - CIO Thermostats: room temperature, target, presets, room leaks, history, daily program
* `wordshare` - a cosy word processor: paged or pageless documents in a grid or list, sharing between computers, browsing and downloading from a Wordserver's library, fax to phone numbers
* `wordserver` - opens Wordshare as a Wordserver: holds and routes documents, keeps a library, and puts same-name uploads up for review in its Inbox

Each app keeps its settings in a folder of the same name on this computer. Apps that offer "Run at boot" write a file in `startup/`.

The apps live in `rom/programs`, so they are read-only and update with the mod. A copy saved on the computer itself runs instead of the built-in one.
