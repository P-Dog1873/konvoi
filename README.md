# Konvoi

**Live-Standort für OsmAnd**

Konvoi ist eine kleine Android-App, die sich als Erweiterung an OsmAnd hängt. Damit seht ihr euch unterwegs gegenseitig live auf der Karte, übers Internet oder ohne Netz per LoRa-Funk.

> **Testversion.** Der Quellcode wird gerade vorbereitet und folgt in Kürze.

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
- Optional für den Funk: pro Person ein Heltec-Board mit MeshCore-Firmware, verbunden über Bluetooth

## Gut zu wissen

- **Bisher nur für zwei Personen.**
- **Der Funk ist noch nicht ausreichend getestet.** Die Boards müssen sich direkt erreichen. Welches Funkband erlaubt ist, hängt vom Land ab.
- **SOS ersetzt keinen Notruf.** Es braucht eine laufende Fahrt und eine Verbindung zum anderen. Im Notfall immer die örtliche Notrufnummer wählen, in der EU die 112.
- **Datenschutz:** Übers Internet laufen die Positionen verschlüsselt über öffentliche MQTT-Server. Lesen kann sie nur, wer euer gemeinsames Kennwort hat. Nehmt deshalb ein langes, das ihr sonst nirgends benutzt.

## Lizenz

Alle Rechte vorbehalten, private Nutzung zum Testen erlaubt. Details stehen in der Datei [LICENSE](LICENSE).

Konvoi ist kein offizielles OsmAnd-Projekt und steht in keiner Verbindung zu OsmAnd.
