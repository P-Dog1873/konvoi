<p align="center"><img src="docs/banner.png" alt="Konvoi: Keiner geht verloren. Alle auf der OsmAnd-Karte, auch ohne Netz."></p>

<p align="center">
  <img src="https://img.shields.io/badge/Status-Testversion-c2185b" alt="Status: Testversion">
  <img src="https://img.shields.io/badge/Android-8%2B-3ddc84?logo=android&amp;logoColor=white" alt="Android 8 oder neuer">
  <a href="https://osmand.net"><img src="https://img.shields.io/badge/f%C3%BCr-OsmAnd-ff8800?logo=openstreetmap&amp;logoColor=white" alt="für OsmAnd"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/Lizenz-GPLv3%2B-2b6cb0" alt="Lizenz: GPL 3 oder neuer"></a>
</p>

<p align="center">
  <a href="#so-gehts-los">So geht's los</a> · <a href="#was-es-kann">Bilder</a> · <a href="#gut-zu-wissen">Gut zu wissen</a> · <a href="#mitmachen">Mitmachen</a> · <a href="README.md">English</a>
</p>

Konvoi ist eine kleine Android-App, die sich als Erweiterung an [OsmAnd](https://osmand.net) hängt. Damit seht ihr euch unterwegs gegenseitig live auf der Karte, übers Internet oder ohne Netz per LoRa-Funk mit [Heltec](https://heltec.org)-Boards und [MeshCore](https://github.com/meshcore-dev/MeshCore).

> **Testversion.** Die fertige App (APK) gibt es unter [Releases](https://github.com/P-Dog1873/konvoi/releases). [Mitmachen ist erwünscht.](CONTRIBUTING.md)

## Warum es Konvoi gibt

Mein Vater und ich waren auf einer Offroad-Motorradtour, ganz ohne Netz. Irgendwann sind wir verschiedene Wege gefahren, weil einer anspruchsvoller war als der andere. Natürlich hatte ich genau auf dem schwierigen eine Panne und konnte ihm nicht Bescheid geben. Er ist weitergefahren, weil er dachte, ich wäre auch schon wieder unterwegs.

Damit so etwas nicht noch mal passiert, gibt es Konvoi: Du siehst, wo der andere ist, merkst, wenn er stehen bleibt, und kannst auch ohne Handynetz um Hilfe rufen.

## Was es kann

- Position des anderen live auf der OsmAnd-Karte, auf Wunsch mit seiner Spur der letzten Minuten
- Zu zweit oder als Gruppe bis fünf Leute, auch ganz ohne Netz
- Eigenes Symbol (auch dein Anfangsbuchstabe) und eigene Farbe: So, wie du es einstellst, sieht dich der andere auf seiner Karte
- Verbindung übers Internet, per Funk oder beides gleichzeitig
- OsmAnd-Widgets, zum Beispiel für Tempo und Akkustand des anderen. Die zwei wichtigsten heißen „Was ist los?“ und „Wo sind die anderen?“
- „Was ist los?“ zeigt immer das Wichtigste, also SOS, fehlenden Kontakt oder eine neue Nachricht. Sonst steht dort zu zweit „da“, solange der Kontakt steht, und in einer Gruppe, wer am weitesten weg ist. Antippen öffnet den SOS-Knopf und große Knöpfe für Nachrichten, zu zweit auch welche, die dich zum anderen führen oder ihn auf der Karte zeigen. In einer Gruppe stehen dort alle Mitfahrer mit Entfernung
- „Wo sind die anderen?“ zeigt zu zweit Entfernung und Richtung, Antippen zeigt den anderen auf der Karte. In einer Gruppe siehst du alle auf einmal, zum Beispiel „↑MT ↓E“: Max und Tom vor dir, Eva hinter dir. Antippen zeigt sie dann einzeln mit Entfernung
- Kurze Nachrichten: Pause, Tanken, Warte auf mich, Weiter geht's, Alles klar. Dazu bis zu vier eigene, die du vor der Fahrt anlegst. Du siehst, ob sie angekommen sind
- Fahrt speichern (ab Werk aus): schreibt deine Nachrichten mit Ort und Uhrzeit und auf Wunsch deine Strecke in einen Ordner auf deinem Handy, pro Tag eine GPX-Datei. Geht ohne Netz. Von den anderen wird nichts gespeichert
- Warnung, wenn ihr zu weit auseinander seid
- Hinweis, wenn der Kontakt abreißt: ein rotes Warndreieck im OsmAnd-Widget für die letzte Meldung und eine Benachrichtigung mit einem Knopf zur letzten bekannten Position
- SOS mit Alarm beim anderen. Du siehst, ob es angekommen ist
- Navigiert ihr mit OsmAnd zum selben Ziel, siehst du, wer ungefähr wie viele Minuten früher da ist
- Kilometer oder Meilen, so wie es in OsmAnd eingestellt ist
- Hilfe in der App: „So funktioniert Konvoi“ erklärt alle Felder und Knöpfe mit Beispielen, auch ohne Netz
- Ab Android 16 steht die laufende Fahrt oben in der Statusleiste
- Auf Wunsch ein eigener MQTT-Server statt der öffentlichen (MQTT 3.1.1 über TLS mit gültigem Zertifikat)

| Karte mit der Gruppe | Alle Mitfahrer und Nachrichten |
|:---:|:---:|
| <img src="docs/karte.png" width="300" alt="OsmAnd-Karte mit Max, Tom und Eva, ihren Spuren und den Konvoi-Widgets"> | <img src="docs/uebersicht.png" width="300" alt="Fenster mit dem SOS-Knopf ganz oben, allen Mitfahrern und großen Knöpfen für Nachrichten"> |
| **Kein Kontakt** | **SOS** |
| <img src="docs/kein-kontakt.png" width="300" alt="OsmAnd-Karte mit rotem Warndreieck: seit 3 Minuten kein Kontakt zu Eva"> | <img src="docs/sos.png" width="300" alt="SOS-Fenster mit großem roten Knopf zum Halten"> |
| **Einrichten** | **Gruppe, Symbol und Farbe** |
| <img src="docs/start.png" width="300" alt="Startseite von Konvoi mit Name, Verbindung und Kennwort"> | <img src="docs/gruppe.png" width="300" alt="Einstellungen für die Gruppe, das eigene Symbol und die eigene Farbe"> |

Die Bilder zeigen Testfahrer aus der Simulation an einem erfundenen Ort. Kartendaten © [OpenStreetMap](https://www.openstreetmap.org/copyright)-Mitwirkende, Oberfläche und Icons von OsmAnd © OsmAnd BV ([CC BY-NC-ND 4.0](https://creativecommons.org/licenses/by-nc-nd/4.0/)).

## Was du brauchst

- Android 8 oder neuer, auf Deutsch oder Englisch
- OsmAnd oder OsmAnd+
- Optional für den Funk: pro Person ein Heltec-Board mit MeshCore-Firmware (Companion), verbunden über Bluetooth. Ausprobiert mit dem Heltec V3 und V4.

## So geht's los

Auf jedem Handy:

1. Die APK der [aktuellen Version](https://github.com/P-Dog1873/konvoi/releases/latest) herunterladen und installieren. Android fragt dabei, ob du Apps aus dieser Quelle erlauben willst. Betas mit neuen Funktionen stehen unter [Releases](https://github.com/P-Dog1873/konvoi/releases).
2. Eigenen Namen eintragen, Verbindung wählen und dasselbe Kennwort eingeben, weiter unten bei „OsmAnd“ Symbol und Farbe aussuchen. Die vier Ziffern, die danach erscheinen, müssen auf allen Handys gleich sein.
3. Weiter unten auf „Fahrt starten“ tippen.
4. Nur beim ersten Mal: Konvoi in OsmAnd unter Menü → Erweiterungen einschalten. Der Eintrag ist nur da, solange eine Fahrt läuft. Ab OsmAnd 5.5 gibt es dort einzelne [Freigaben](#freigaben).
5. Wenn du magst, in OsmAnd unter „Anzeige konfigurieren“ die Konvoi-Widgets hinzufügen, ebenfalls während der Fahrt. Was sie zeigen, steht in Konvoi unter „Hilfe“ bei „So funktioniert Konvoi“.

Mit der Verbindung „Simulation“ kannst du alles alleine mit bis zu vier erfundenen Mitfahrern ausprobieren.

### Freigaben

Ab Version 5.5 fragt OsmAnd einzeln ab, was Konvoi darf. Nötig sind drei Freigaben, die letzten beiden musst du selbst einschalten:

| Freigabe in OsmAnd | Wofür Konvoi sie braucht |
|---|---|
| Karte | Zeigt den anderen, die Widgets und auf Wunsch seine Spur. Ohne sie geht nichts. |
| Meine Position | Liest Ziel und Restzeit deiner Route, damit ihr seht, wer zuerst ankommt. |
| Einstellungen | Liest Kartenausrichtung, Profil und Einheiten, damit zum Beispiel der Pfeil zum anderen richtig zeigt. Konvoi ändert dort nichts. |

Alles andere, auch Navigation und System, kann aus bleiben. Zum anderen navigieren geht trotzdem.

Android selbst fragt nach diesen Berechtigungen:

| Berechtigung in Android | Wofür Konvoi sie braucht |
|---|---|
| Genauer Standort | Schickt dem anderen deine Position. Muss sein, „Während der Nutzung der App“ reicht. |
| Benachrichtigungen (ab Android 13) | SOS-Alarm, Nachrichten und Warnungen. Konvoi läuft auch ohne, die bleiben dann aber stumm. |
| Geräte in der Nähe (ab Android 12) | Verbindung zum Heltec. Wird nur gefragt, wenn du damit funkst. |

Auf Kontakte, Fotos, Mikrofon und Kamera greift Konvoi nicht zu.

### Als Gruppe

Dafür brauchen alle mindestens Version 0.10 und dasselbe Kennwort.

1. Alle wählen bei „Wer fährt mit?“ die Gruppe und tippen auf „Raum für die Gruppe“.
2. Einer öffnet den Raum, die anderen treten bei. Das geht übers Internet oder, wenn alle ein Heltec haben, auch per Funk.
3. Stehen alle in der Liste, schließt der Erste den Raum. Sobald alle einen Haken haben, könnt ihr losfahren.

Über Funk sendet jeder reihum, damit ihr euch nicht gegenseitig stört. Wie oft, stellt ein, wer den Raum öffnet: alle 30, 20 oder 10 Sekunden. Für 10 Sekunden braucht das Board eine andere Funkeinstellung. Konvoi stellt es dafür um und nach der Fahrt wieder zurück.

## Gut zu wissen

- **Gruppen sind ganz neu.** Die Gruppe über Funk haben wir erst mit zwei Boards im selben Raum ausprobiert, zu mehreren unterwegs noch nicht.
- **Der Funk läuft, ist aber noch nicht ausführlich getestet.** Mit einem Heltec V3 und einem V4 hat es bei uns soweit funktioniert, aber nur nah beieinander. Kilometerweit auseinander waren wir damit noch nicht, und wir haben uns darüber auch noch nicht zueinander navigieren lassen. Die Boards müssen sich direkt erreichen, und Berge, Wald und Häuser verkürzen die Reichweite stark. Welches Funkband erlaubt ist, hängt vom Land ab.
- **SOS ersetzt keinen Notruf.** Es braucht eine laufende Fahrt und eine Verbindung zum anderen. Im Notfall immer die örtliche Notrufnummer wählen, in der EU die 112.
- **Datenschutz:** Übers Internet laufen eure Positionen verschlüsselt. Lesen kann sie nur, wer euer gemeinsames Kennwort hat. Nehmt deshalb ein langes, das ihr sonst nirgends benutzt. Wer den Server betreibt, sieht trotzdem eure IP-Adresse und wann ihr sendet.
- **Die öffentlichen Server sind nur zum Testen gedacht.** Ab Werk nutzt Konvoi `broker.emqx.io` und `broker.hivemq.com`. Beide sind kostenlos, können jederzeit ausfallen, und die Betreiber raten von privaten oder sensiblen Daten ab. Für mehr als zum Ausprobieren tragt unter „Erweitert“ einen eigenen Server ein.

### Wenn etwas nicht klappt

Schalte in Konvoi unter „Hilfe“ das Protokoll ein und fahr noch mal, zum Ausprobieren reicht die Simulation. Danach kannst du es mit „Protokoll senden“ verschicken oder an ein [Issue](https://github.com/P-Dog1873/konvoi/issues) hängen. Drin steht nur Technisches, zum Beispiel Verbindungsabbrüche, GPS-Empfang, Akkustand, Handymodell und Uhrzeiten. Standort, Namen, Kennwort und der Inhalt von Nachrichten stehen nicht drin.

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

Bei etwas Größerem mach bitte vorher ein Issue auf, damit niemand umsonst arbeitet. Ideen, Fehlerberichte und Testfahrten helfen genauso wie Code. Fragen und Erfahrungen passen gut in die [Discussions](https://github.com/P-Dog1873/konvoi/discussions). In [CONTRIBUTING.md](CONTRIBUTING.md) stehen gute erste Aufgaben (auf Englisch, schreiben kannst du gern auf Deutsch).

Lieber bauen wir zusammen ein gutes Konvoi als zehn halbfertige Kopien.

## Lizenz

Copyright (C) 2026 P-Dog1873 und Mitwirkende

Konvoi ist freie Software unter der [GNU General Public License](LICENSE), Version 3 oder nach deiner Wahl jeder späteren Version. Es gibt keinerlei Garantie. Wer eine geänderte Version weitergibt, muss deren Quellcode unter derselben Lizenz offenlegen.

Der Ordner `osmand-api` ist eine unveränderte Kopie der AIDL-Schnittstelle von [OsmAnd](https://github.com/osmandapp/OsmAnd) (Zweig r5.4), Copyright (C) OsmAnd BV, unter der [GPL Version 3](https://github.com/osmandapp/OsmAnd/blob/r5.4/LICENSE).

Was auf den Bildern in `docs` von OsmAnd und der Karte zu sehen ist, gehört den jeweiligen Rechteinhabern und fällt nicht unter die Lizenz von Konvoi.

Konvoi ist kein offizielles Projekt von OsmAnd, MeshCore oder Heltec und steht in keiner Verbindung zu ihnen. Der Code wurde mit Claude Code geschrieben.
