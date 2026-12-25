# Konvoi

**Live-Standort für OsmAnd** · [English](README.md)

Konvoi ist eine kleine Android-App, die sich als Erweiterung an OsmAnd hängt. Damit seht ihr euch unterwegs gegenseitig live auf der Karte, übers Internet oder ohne Netz per LoRa-Funk.

> **Testversion.** Eine fertige App zum Herunterladen gibt es noch nicht, du musst sie selbst bauen. [Mitmachen ist erwünscht.](CONTRIBUTING.md)

## Warum es Konvoi gibt

Mein Vater und ich waren auf einer Offroad-Motorradtour, ganz ohne Netz. Irgendwann sind wir verschiedene Wege gefahren, weil einer anspruchsvoller war als der andere. Natürlich hatte ich genau auf dem schwierigen eine Panne und konnte ihm nicht Bescheid geben. Er ist weitergefahren, weil er dachte, ich wäre auch schon wieder unterwegs.

Damit so etwas nicht noch mal passiert, gibt es Konvoi: Du siehst, wo der andere ist, merkst, wenn er stehen bleibt, und kannst auch ohne Handynetz um Hilfe rufen.

## Was es kann

- Position des anderen live auf der OsmAnd-Karte
- Verbindung übers Internet, per Funk oder beides gleichzeitig
- OsmAnd-Widgets, zum Beispiel für Entfernung und Richtung, Tempo und Akkustand des anderen
- Kurze Nachrichten: Pause, Tanken, Warte auf mich, Weiter geht's, Alles klar
- Auf Wunsch ein eigener MQTT-Server statt der öffentlichen (MQTT 3.1.1 über TLS mit gültigem Zertifikat)
- Abstandswarnung
- Hinweis, wenn der Kontakt abreißt, mit einem Knopf zur letzten bekannten Position
- SOS mit Alarm beim anderen

| Karte mit Spur und Widgets | Kein Kontakt |
|:---:|:---:|
| <img src="docs/karte.png" width="300" alt="OsmAnd-Karte mit dem anderen Fahrer, seiner Spur und den Konvoi-Widgets"> | <img src="docs/kein-kontakt.png" width="300" alt="OsmAnd-Karte mit rotem Warndreieck: seit 3 Minuten kein Kontakt"> |
| **SOS** | **Einrichten** |
| <img src="docs/sos.png" width="300" alt="SOS-Fenster mit großem roten Knopf zum Halten"> | <img src="docs/start.png" width="300" alt="Startseite von Konvoi mit Name, Verbindung und Kennwort"> |

Die Bilder zeigen den Testfahrer aus der Simulation an einem erfundenen Ort. Kartendaten © [OpenStreetMap](https://www.openstreetmap.org/copyright)-Mitwirkende.

## Was du brauchst

- Android 8 oder neuer, auf Deutsch oder Englisch
- OsmAnd oder OsmAnd+
- Optional für den Funk: pro Person ein Heltec-Board mit MeshCore-Firmware (Companion), verbunden über Bluetooth. Ausprobiert mit dem Heltec V3 und V4.

## So geht's los

Auf beiden Handys:

1. Eigenen Namen eintragen, Verbindung wählen und dasselbe Kennwort eingeben. Die vier Ziffern, die danach erscheinen, müssen auf beiden Handys gleich sein.
2. Ganz unten auf „Fahrt starten“ tippen.
3. Nur beim ersten Mal: Konvoi in OsmAnd unter Menü → Erweiterungen einschalten. Der Eintrag ist nur da, solange eine Fahrt läuft.
4. Wenn du magst, in OsmAnd unter „Anzeige konfigurieren“ die Konvoi-Widgets hinzufügen, ebenfalls während der Fahrt.

Mit der Verbindung „Simulation“ kannst du alles alleine mit einem erfundenen Mitfahrer ausprobieren.

## Gut zu wissen

- **Bisher nur für zwei Personen.**
- **Der Funk läuft, ist aber noch nicht ausführlich getestet.** Mit einem Heltec V3 und einem V4 hat es bei uns soweit funktioniert, aber nur nah beieinander. Kilometerweit auseinander waren wir damit noch nicht, und wir haben uns darüber auch noch nicht zueinander navigieren lassen. Die Boards müssen sich direkt erreichen, und Berge, Wald und Häuser verkürzen die Reichweite stark. Welches Funkband erlaubt ist, hängt vom Land ab.
- **SOS ersetzt keinen Notruf.** Es braucht eine laufende Fahrt und eine Verbindung zum anderen. Im Notfall immer die örtliche Notrufnummer wählen, in der EU die 112.
- **Datenschutz:** Übers Internet laufen die Positionen verschlüsselt über öffentliche MQTT-Server oder über euren eigenen. Lesen kann sie nur, wer euer gemeinsames Kennwort hat. Nehmt deshalb ein langes, das ihr sonst nirgends benutzt.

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
