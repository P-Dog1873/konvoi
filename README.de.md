# Konvoi

**Live-Standort für OsmAnd** · [English](README.md)

Konvoi ist eine kleine Android-App, die sich als Erweiterung an OsmAnd hängt. Damit seht ihr euch unterwegs gegenseitig live auf der Karte, übers Internet oder ohne Netz per LoRa-Funk.

Entstanden ist es als Hobbyprojekt für eine Motorradtour von Vater und Sohn.

> **Testversion.** Eine fertige App zum Herunterladen gibt es noch nicht, du musst sie selbst bauen. [Mitmachen ist erwünscht.](CONTRIBUTING.md)

## Was es kann

- Position des anderen live auf der OsmAnd-Karte
- Verbindung übers Internet, per Funk oder beides gleichzeitig
- OsmAnd-Widgets, zum Beispiel für Entfernung und Richtung, Tempo und Akkustand des anderen
- Kurze Nachrichten: Pause, Tanken, Warte auf mich, Weiter geht's, Alles klar
- Abstandswarnung
- SOS mit Alarm beim anderen

## Was du brauchst

- Android 8 oder neuer
- OsmAnd oder OsmAnd+
- Optional für den Funk: pro Person ein Heltec-Board mit MeshCore-Firmware (Companion), verbunden über Bluetooth

## So geht's los

Auf beiden Handys:

1. Eigenen Namen eintragen, Verbindung wählen und dasselbe Kennwort eingeben. Die vier Ziffern, die danach erscheinen, müssen auf beiden Handys gleich sein.
2. Ganz unten auf „Fahrt starten“ tippen.
3. Nur beim ersten Mal: Konvoi in OsmAnd unter Menü → Erweiterungen einschalten. Der Eintrag ist nur da, solange eine Fahrt läuft.
4. Wenn du magst, in OsmAnd unter „Anzeige konfigurieren“ die Konvoi-Widgets hinzufügen, ebenfalls während der Fahrt.

Mit der Verbindung „Simulation“ kannst du alles alleine mit einem erfundenen Mitfahrer ausprobieren.

## Gut zu wissen

- **Bisher nur für zwei Personen.**
- **Der Funk ist noch nicht ausreichend getestet.** Die Boards müssen sich direkt erreichen. Welches Funkband erlaubt ist, hängt vom Land ab.
- **SOS ersetzt keinen Notruf.** Es braucht eine laufende Fahrt und eine Verbindung zum anderen. Im Notfall immer die örtliche Notrufnummer wählen, in der EU die 112.
- **Datenschutz:** Übers Internet laufen die Positionen verschlüsselt über öffentliche MQTT-Server. Lesen kann sie nur, wer euer gemeinsames Kennwort hat. Nehmt deshalb ein langes, das ihr sonst nirgends benutzt.

## Selbst bauen

Du brauchst JDK 17 und das Android SDK (Plattform 36).

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Die App liegt danach in `app/build/outputs/apk/debug`.

## Mitmachen

**Pull Requests sind sehr willkommen!** Du hast eine Funktion gebaut, einen Fehler behoben oder etwas übersetzt? Schick es zurück, dann haben alle etwas davon:

1. Repo forken und die Änderung in einem eigenen Branch machen.
2. Pull Request öffnen und kurz schreiben, was er macht und wie du es ausprobiert hast.
3. Ich schaue es mir an. Passt es, wird es Teil von Konvoi, mit deinem Namen am Commit.

Bei etwas Größerem mach bitte vorher ein Issue auf, damit niemand umsonst arbeitet. Ideen, Fehlerberichte und Testfahrten helfen genauso wie Code. In [CONTRIBUTING.md](CONTRIBUTING.md) stehen gute erste Aufgaben (auf Englisch, schreiben kannst du gern auf Deutsch).

Lieber bauen wir zusammen ein gutes Konvoi als zehn halbfertige Kopien.

## Lizenz

Copyright (C) 2026 P-Dog1873 und Mitwirkende

Konvoi ist freie Software unter der [GNU General Public License](LICENSE), Version 3 oder nach deiner Wahl jeder späteren Version. Es gibt keinerlei Garantie. Wer eine geänderte Version weitergibt, muss deren Quellcode unter derselben Lizenz offenlegen.

Der Ordner `osmand-api` ist eine unveränderte Kopie der AIDL-Schnittstelle von [OsmAnd](https://github.com/osmandapp/OsmAnd) (Zweig r5.4), Copyright (C) OsmAnd BV.

Konvoi ist kein offizielles OsmAnd-Projekt und steht in keiner Verbindung zu OsmAnd. Der Code wurde mit Claude Code geschrieben.
