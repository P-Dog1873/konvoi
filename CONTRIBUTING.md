# Contributing to Konvoi

Thanks for having a look! This is a small hobby project, so answers may take a few days. You can write in English or German.

## How to help

- **Found a bug?** Open an issue with your phone, Android version, OsmAnd version, the connection you used and what happened. Screenshots help. Please hide your real location, your password and the four check digits.
- **Have a question or tried it out?** Write in the [discussions](https://github.com/P-Dog1873/konvoi/discussions).
- **Have an idea?** Open an issue and describe the situation on the road in which you missed it.
- **Want to write code?** For something small just send a pull request. For anything bigger please open an issue first, so nobody works for nothing.

## Good first tasks

- **Translation:** the app speaks English and German. For another language copy `app/src/main/res/values/strings.xml` to its own folder, for example `values-fr`, and translate it. Set `language` in the file to the language code.
- **Radio tests:** which boards, settings and distances work? A report without any code is already a great help. With one or two boards and a Windows PC, `tools/radio-test` rides without any phone.
- **Radio rules outside Europe:** `LoraSettings` knows the European limits only and treats everything else with a careful 1 %.
- **Accessibility:** go through the app with a screen reader such as TalkBack and report or fix what is hard to use.

## Bigger plans

- **Passing on by radio.** In a group everybody sends only their own position, in fixed turns. Riders who are out of each other's reach need somebody in between who passes it on.
- **An iPhone version.** It would be an app of its own rather than a port, because Konvoi draws in OsmAnd through an Android interface (AIDL). What can be shared is the packet format in `ReportCodec` and the MQTT and MeshCore links, so that Android and iPhone riders see each other. Please open an issue before you start.

## Where to find what

All code is in `app/src/main/java/io/github/p_dog1873/konvoi`.

| File | Task |
|---|---|
| `CompanionService` | keeps the ride running and brings everything together |
| `Rider`, `Riders` | what is known about each other rider, and about all of them |
| `Scene`, `Convoy` | what map and windows show of one rider, and of all of them |
| `InternetLink`, `InternetServers`, `HeltecLink`, `HeltecBoard`, `RadioBackup`, `CombinedLink`, `SimulatedLink` | ways to the other phone |
| `Report`, `ReportCodec`, `Message`, `QuickMessage` | what is sent and how it is packed and encrypted |
| `Room`, `RoomTalk`, `RoomCodec` | how a group gathers before the ride |
| `Packets`, `GroupCodec` | what riders of a group send |
| `SendPlan`, `LoraSettings`, `Turns`, `RoomPace` | when something may be sent |
| `OsmAndMap`, `CompanionWidget`, `PinImages` | everything shown in OsmAnd |
| `DistanceGuard`, `ContactGuard` | when to warn about distance and lost contact |
| `Recorder`, `GpxFile` | saving your own ride as GPX (from 0.11-beta1 on) |
| `RideLog`, `LogFile` | the log for finding problems |
| `Preferences` | all settings |
| `Look`, `PinPainter`, `LookPicker` | symbol and color of a rider |
| `Texts`, `Units`, `res/values*/strings.xml` | words, languages and units |
| `MainActivity`, `RoomActivity`, `SosActivity`, `MessageActivity`, `OverviewActivity`, `NextRiderActivity` | the screens |

`osmand-api` is a copy from OsmAnd. Please do not change it.

## Releases

Every published app gets a tag with its version, for example `v0.7`, so everyone can find its exact source code.

## Pull requests

- Run `./gradlew :app:testDebugUnitTest :app:lintDebug` first. GitHub runs both again for every pull request. New logic needs a test.
- One topic per pull request.
- Code and comments are in English and follow the style around them.
- A new source file starts with the same two license lines as the others.
- Riders with different versions must still understand each other. If you change the packet format, say so and add a test for the old one.
- Never add keys, passwords or real positions.
- AI tools are fine. Please say so and make sure you understand and have tested the change.

By contributing you agree that your work is published under the license of this project, GPL version 3 or later.
