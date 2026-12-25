# Konvoi

**Live location for OsmAnd** · [Deutsch](README.de.md)

Konvoi is a small Android app that plugs into OsmAnd. Two riders see each other live on their OsmAnd maps while they are on the road, over the internet or without any network by LoRa radio.

> **Test version.** There is no finished app to download yet, you have to build it yourself. [Help is welcome.](CONTRIBUTING.md)

## Why it exists

My father and I were on an offroad motorcycle tour, without any mobile network. At one point we took different tracks, because one was harder than the other. Of course I broke down on the hard one, and I had no way to tell him. He rode on, because he thought I was already on my way too.

Konvoi is there so that this does not happen again: you see where the other one is, notice when they stop moving, and can call for help even without a mobile network.

## What it does

- Shows the other rider live on the OsmAnd map
- Connects over the internet, by radio or both at once
- OsmAnd widgets, for example distance and direction, speed and battery of the other phone
- Short messages: break, fuel, wait for me, let's go, all fine
- Own MQTT server instead of the public ones, if you like (MQTT 3.1.1 over TLS with a valid certificate)
- Distance warning
- Hint when the contact breaks off, with a button to ride to the last known position
- SOS with an alarm on the other phone

| Map with trail and widgets | Contact lost |
|:---:|:---:|
| <img src="docs/karte-en.png" width="300" alt="OsmAnd map with the other rider, their trail and the Konvoi widgets"> | <img src="docs/kein-kontakt-en.png" width="300" alt="OsmAnd map with a red warning sign: no contact for 3 minutes"> |
| **SOS** | **Setup** |
| <img src="docs/sos-en.png" width="300" alt="SOS window with a big red button to hold for 3 seconds"> | <img src="docs/start-en.png" width="300" alt="Start page of Konvoi with name, connection and password"> |

The pictures show the German version with the simulated rider at a made-up location. Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.

## What you need

- Android 8 or newer, in English or German
- OsmAnd or OsmAnd+
- Optional for radio: one Heltec board per rider with MeshCore companion firmware, connected by Bluetooth. Tried with the Heltec V3 and V4.

## Getting started

On both phones:

1. Enter your own name, choose the connection and type the same password. The four digits shown afterwards must be equal on both phones.
2. Tap "Start ride" at the bottom.
3. The first time only: turn on Konvoi in the plugins of OsmAnd. The entry is there only while a ride is running.
4. If you like, add the Konvoi widgets under "Configure screen" in OsmAnd, also during a ride.

The connection "Simulation" lets you try everything alone with an invented rider.

## Good to know

- **Two riders only, for now.**
- **Radio works, but is not tested thoroughly yet.** We tried it with a Heltec V3 and a V4 and it worked so far, but only close to each other. We have not yet been kilometers apart or navigated to each other that way. The boards must reach each other directly, and mountains, forest and houses shorten the range a lot. Which radio band is allowed depends on the country.
- **SOS does not replace an emergency call.** It needs a running ride and a connection to the other phone. In an emergency always call the local number, 112 in the EU.
- **Privacy:** Over the internet the positions travel encrypted through public MQTT servers, or through your own one. Only someone with your shared password can read them, so take a long one you use nowhere else.

## Building

You need JDK 17 and the Android SDK (platform 36).

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The app is then in `app/build/outputs/apk/debug`.

## Contributing

**Pull requests are very welcome!** Did you build a feature, fix a bug or translate something? Send it back, so everyone on the road gets it:

1. Fork this repository and make your change in a branch of its own.
2. Open a pull request and say in a few words what it does and how you tried it.
3. I have a look, and if it fits, it becomes part of Konvoi with your name on the commit.

For something big please open an issue first, so nobody works for nothing. Ideas, bug reports and test rides help just as much as code. [CONTRIBUTING.md](CONTRIBUTING.md) lists good first tasks.

I would rather build one good Konvoi together than ten half-finished copies.

## License

Copyright (C) 2026 P-Dog1873 and contributors

Konvoi is free software under the [GNU General Public License](LICENSE), version 3 or, at your option, any later version. It comes without any warranty. If you pass on a changed version, its source code has to be open under the same license.

The folder `osmand-api` is an unchanged copy of the AIDL interface of [OsmAnd](https://github.com/osmandapp/OsmAnd) (branch r5.4), Copyright (C) OsmAnd BV.

Konvoi is not an official OsmAnd project and is not affiliated with OsmAnd. The code was written with Claude Code.
