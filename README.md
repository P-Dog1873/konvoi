<p align="center"><img src="docs/banner-en.png" alt="Konvoi: Nobody gets lost. Everyone on the OsmAnd map, even with no signal."></p>

<p align="center">
  <img src="https://img.shields.io/badge/status-test_version-c2185b" alt="Status: test version">
  <img src="https://img.shields.io/badge/Android-8%2B-3ddc84?logo=android&amp;logoColor=white" alt="Android 8 or newer">
  <a href="https://osmand.net"><img src="https://img.shields.io/badge/for-OsmAnd-ff8800?logo=openstreetmap&amp;logoColor=white" alt="for OsmAnd"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPLv3%2B-2b6cb0" alt="License: GPL 3 or later"></a>
</p>

<p align="center">
  <a href="#getting-started">Getting started</a> · <a href="#what-it-does">Screenshots</a> · <a href="#good-to-know">Good to know</a> · <a href="#contributing">Contributing</a> · <a href="README.de.md">Deutsch</a>
</p>

Konvoi is a small Android app that plugs into [OsmAnd](https://osmand.net). Riders see each other live on the map while they are on the road, either over the internet or, where there is no network, by LoRa radio with [Heltec](https://heltec.org) boards and [MeshCore](https://github.com/meshcore-dev/MeshCore).

> **Test version.** You can download the app (APK) under [Releases](https://github.com/P-Dog1873/konvoi/releases). [Help is welcome.](CONTRIBUTING.md)

## Why it exists

My father and I were on an off-road motorcycle tour with no mobile network at all. At one point we took different tracks, because one was harder than the other. Of course I broke down on the hard one and had no way to tell him. He rode on, thinking I was already on my way again too.

Konvoi is meant to keep that from happening again: you see where the other rider is, notice when they stop, and can call them for help even without a mobile network.

## What it does

- Shows the other rider live on the OsmAnd map, with their trail of the last minutes if you like
- Works for two riders or a group of up to five, even without any network
- Lets you choose your own symbol (your first letter, for example) and color, which is how the other rider sees you on their map
- Connects over the internet, by radio, or both at once
- Adds widgets to OsmAnd, for example for the other rider's speed and battery level. The two main ones are called “What’s going on?” and “Where are the others?”
- “What’s going on?” always shows what matters most, which is an SOS, lost contact or a new message. Otherwise it says “there” for two riders as long as there is contact, and in a group it shows who is farthest away. Tap it for the SOS button and big message buttons, and with two riders also for buttons that guide you to the other one or show them on the map. In a group it lists all riders with their distance
- “Where are the others?” shows distance and direction for two riders, and a tap shows the other one on the map. In a group you see everybody at once, for example “↑MT ↓E”: Max and Tom ahead of you, Eva behind you. A tap then shows them one by one with their distance
- Sends short messages: break, fuel, wait for me, let's go, all fine. You can add up to four of your own before the ride, and you see whether they arrived
- Saves the ride if you like (off by default): writes your messages with place and time, and your track if wanted, to a folder on your phone, one GPX file per day. Works without a network. Nothing of the others is saved
- Warns you when you get too far apart
- Tells you when contact is lost: a red warning sign in the OsmAnd widget for the last report, and a notification with a button that takes you to the last known position
- Sends an SOS that sets off an alarm on the other phone, and you see whether it arrived
- Shows who gets there first and by roughly how many minutes, if you both navigate to the same place with OsmAnd
- Uses kilometers or miles, as set in OsmAnd
- Explains itself: “How Konvoi works” in the app shows all fields and buttons with examples, even without a network
- Shows the current ride in the status bar on Android 16 and newer
- Works with your own MQTT server instead of the public ones, if you like (MQTT 3.1.1 over TLS with a valid certificate)

| Map with the group | All riders and messages |
|:---:|:---:|
| <img src="docs/karte-en.png" width="300" alt="OsmAnd map with Max, Tom and Eva, their trails and the Konvoi widgets"> | <img src="docs/uebersicht-en.png" width="300" alt="Window with the SOS button at the top, all riders and big message buttons"> |
| **Contact lost** | **SOS** |
| <img src="docs/kein-kontakt-en.png" width="300" alt="OsmAnd map with a red warning sign: no contact with Eva for 3 minutes"> | <img src="docs/sos-en.png" width="300" alt="SOS window with a big red button to hold for 3 seconds"> |
| **Setup** | **Group, symbol and color** |
| <img src="docs/start-en.png" width="300" alt="Start page of Konvoi with name, connection and password"> | <img src="docs/gruppe-en.png" width="300" alt="Settings for the group, your own symbol and color"> |

The screenshots show simulated riders at a made-up location. Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, OsmAnd interface and icons © OsmAnd BV ([CC BY-NC-ND 4.0](https://creativecommons.org/licenses/by-nc-nd/4.0/)).

## What you need

- Android 8 or newer, in English or German
- OsmAnd or OsmAnd+
- Optional, for radio: one Heltec board per rider with the MeshCore companion firmware, connected over Bluetooth. Tried with the Heltec V3 and V4.

## Getting started

On every phone:

1. Download the APK of the [current version](https://github.com/P-Dog1873/konvoi/releases/latest) and install it. Android asks whether you want to allow apps from this source. Betas with new features are under [Releases](https://github.com/P-Dog1873/konvoi/releases).
2. Enter your name, choose the connection and type the same password, then pick a symbol and a color further down under “OsmAnd”. The four digits shown afterwards must match on all phones.
3. Tap "Start ride" further down.
4. The first time only: turn on Konvoi in OsmAnd under Menu → Plugins. The entry is only there while a ride is running. OsmAnd 5.5 and newer list separate [permissions](#permissions) there.
5. If you like, add the Konvoi widgets in OsmAnd under "Configure screen", also while a ride is running. What they show is explained in Konvoi under “Help” at “How Konvoi works”.

With the connection "Simulation" you can try everything on your own with up to four simulated riders.

### Permissions

From version 5.5 on, OsmAnd asks separately for each thing Konvoi may do. It needs three permissions, and you have to turn on the last two yourself:

| Permission in OsmAnd | What Konvoi needs it for |
|---|---|
| Map | Shows the other rider, the widgets and, if you want it, their trail. Nothing works without it. |
| My Position | Reads the destination and remaining time of your route, so you can see who gets there first. |
| Settings | Reads map orientation, profile and units, for example to point the arrow to the other rider the right way. Konvoi does not change anything there. |

Everything else, including Navigation and System, can stay off. You can still navigate to the other rider.

Android itself asks for these permissions:

| Permission in Android | What Konvoi needs it for |
|---|---|
| Precise location | Sends your position to the other rider. Required, "While using the app" is enough. |
| Notifications (Android 13 and newer) | SOS alarm, messages and warnings. Konvoi runs without it, but these stay silent then. |
| Nearby devices (Android 12 and newer) | Connects to the Heltec. Only asked for if you use the radio. |

Konvoi does not access contacts, photos, microphone or camera.

### As a group

Everybody needs at least version 0.10 and the same password.

1. Everybody chooses the group under “Who rides along?” and taps “Room for the group”.
2. One of you opens the room, the others join. That works over the internet or, if everybody has a Heltec, by radio too.
3. Once everybody is on the list, the first one closes the room. As soon as everybody has a check mark, you can set off.

By radio you send in turns, so that you do not disturb each other. Whoever opens the room chooses how often: every 30, 20 or 10 seconds. For 10 seconds the board needs other radio settings. Konvoi changes them for the ride and changes them back afterwards.

## Good to know

- **Groups are brand new.** We have only tried a group by radio with two boards in the same room, not yet with several riders on the road.
- **Radio works, but has not been tested thoroughly yet.** It worked for us with a Heltec V3 and a V4, but only close together. We have not yet tried it kilometers apart or used it to navigate to each other. The boards must reach each other directly, and mountains, forests and buildings shorten the range a lot. Which radio band is allowed depends on the country.
- **SOS does not replace an emergency call.** It needs a running ride and a connection to the other phone. In an emergency, always call the local emergency number, 112 in the EU.
- **Privacy:** Over the internet, your positions travel encrypted. Only someone with your shared password can read them, so choose a long one that you use nowhere else. Whoever runs the server still sees your IP address and when you send.
- **The public servers are only meant for testing.** By default Konvoi uses `broker.emqx.io` and `broker.hivemq.com`. Both are free, may be down at any time, and their operators advise against sending private or sensitive data. For anything beyond trying it out, use your own server under "Advanced".

### If something does not work

Turn on the log under “Help” in Konvoi and ride again, the simulation is enough for a try. Then share it with “Send log” or attach it to an [issue](https://github.com/P-Dog1873/konvoi/issues). It holds technical notes only, for example lost connections, GPS reception, battery level, phone model and times. Your location, names, password and the content of messages are not in it.

## Building

You need JDK 17 and the Android SDK (platform 36).

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The app is then in `app/build/outputs/apk/debug`.

## Contributing

**Pull requests are very welcome!** Did you build a feature, fix a bug or translate something? Send it back, so everyone benefits:

1. Fork this repository and make your change in its own branch.
2. Open a pull request and say in a few words what it does and how you tried it.
3. I will have a look. If it fits, it becomes part of Konvoi, with your name on the commit.

For anything bigger, please open an issue first, so nobody works for nothing. Ideas, bug reports and test rides help just as much as code. For questions and stories from the road there are the [discussions](https://github.com/P-Dog1873/konvoi/discussions). [CONTRIBUTING.md](CONTRIBUTING.md) lists good first tasks.

I would rather build one good Konvoi together than ten half-finished copies.

## License

Copyright (C) 2026 P-Dog1873 and contributors

Konvoi is free software under the [GNU General Public License](LICENSE), version 3 or, at your option, any later version. It comes without any warranty. If you pass on a changed version, you have to provide its source code under the same license.

The folder `osmand-api` is an unchanged copy of the AIDL interface of [OsmAnd](https://github.com/osmandapp/OsmAnd) (branch r5.4), Copyright (C) OsmAnd BV, under the [GPL version 3](https://github.com/osmandapp/OsmAnd/blob/r5.4/LICENSE).

The parts of OsmAnd and the map shown in the screenshots in `docs` belong to their owners and are not covered by Konvoi's license.

Konvoi is not an official project of OsmAnd, MeshCore or Heltec and is not affiliated with them. The code was written with Claude Code.
