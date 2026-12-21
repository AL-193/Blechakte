# Blechakte

Digitale Fahrzeugakte für Android. Blechakte sammelt je Fahrzeug alles, was Geld oder Papier kostet: Tankungen, Werkstatt- und Teilerechnungen, Versicherung, Kfz-Steuer, Unfälle und Termine, jeweils mit Belegfoto oder PDF. Daraus berechnet die App Verbrauch, Kosten je Kilometer und Kosten je Monat.

**Status:** Meilenstein 1 bis 4 sind umgesetzt: Fahrzeuge, Tankungen (auch Laden in kWh), Kosten mit Positionen, Versicherung, Kfz-Steuer, Unfälle mit zugeordneten Rechnungen und Erstattung, Termine mit Benachrichtigung, Belege mit Texterkennung (Werte aus Tankbeleg, Rechnung, Police und Steuerbescheid werden vorgeschlagen), Statistik, Suche auch im Belegtext, CSV-/ZIP-Export und Backup, dazu Tankstelle und aktueller Preis per Standort (Tankerkönig), Ladepreise je Ladepunkt und das Widget „Schnell tanken“. Neu in Version 0.6: gelesene Belegwerte einzeln abhaken, Fahrten mit Anhänger je Tankung samt Mehrverbrauch in der Statistik, gefahrene km je Tankung in der Zeitleiste und Ø km je Tankfüllung auf der Startseite. Neu in Version 0.7: ein Hinweis auf der Startseite, wenn auf GitHub eine neuere Version liegt. Version 0.4 ist auf einem Galaxy S9 (Android 10) geprüft, die Texterkennung mit echten Handyfotos von Belegen, das Antwortformat von Tankerkönig gegen die echte Schnittstelle. Noch offen sind die Tankerkönig-Suche mit eigenem Schlüssel im Alltag und Tests auf neueren Android-Versionen. Als Nächstes folgt Version 1.0 (siehe [Weg zu 1.0](#weg-zu-10)), danach M5 (Server).

## App ausprobieren

**Fertige Version:** Unter **Releases** liegt je Version eine installierbare APK (`blechakte-v…-debug.apk`), zuletzt **Alpha 0.7** (`v0.7.0-alpha`). Ab Version 0.7 weist die App selbst auf neuere Versionen hin (abschaltbar unter **Zahnrad → Über**). Neue Releases entstehen aus einem Tag, per GitHub Actions oder lokal gebaut, siehe [Release veröffentlichen](docs/RELEASE.md).

**Neuester Stand ohne Android Studio:** Bei jedem Push baut GitHub Actions eine Test-App.
1. Im Repository auf **Actions** → neuesten Lauf von **Build** öffnen.
2. Unten unter **Artifacts** `blechakte-debug-apk` herunterladen und entpacken.
3. `app-debug.apk` aufs Handy kopieren und installieren (Installation aus unbekannten Quellen erlauben).

Die Debug-App heißt intern `de.blechakte.debug` und kann neben einer späteren Release-Version installiert sein.

**Mit Android Studio:** Repository öffnen, warten bis Gradle synchronisiert hat, dann **Run**. Benötigt JDK 17 oder neuer.

**Auf der Kommandozeile:**

```bash
./gradlew testDebugUnitTest assembleDebug
```

Die APK liegt danach unter `app/build/outputs/apk/debug/`. Der Oberflächentest `AppFlowTest` klickt sich mit Robolectric durch die App und legt Screenshots unter `app/build/screenshots/` ab.

## Voraussetzungen

- Android 10 oder neuer. Geprüft ist bisher Android 10 (Galaxy S9).
- **Google Play-Dienste empfohlen.** Mit ihnen gibt es den Dokumentenscanner (Zuschnitt, Kontrast) und eine schnellere Standortbestimmung. Ohne sie nimmt die App die Kamera statt des Scanners und den Android-Standortdienst; die Texterkennung bringt ihr Modell selbst mit. Der Betrieb ohne Play-Dienste ist bisher nicht getestet.
- Für Tankstelle und Preis: ein eigener, kostenloser Schlüssel von Tankerkönig.

## Tankerkönig-Schlüssel einrichten

Die Suche nach Tankstelle und Preis ist freiwillig; ohne Schlüssel fragt die App nichts ab und schlägt beim Tippen Tankstellen aus früheren Tankungen vor. Mit Schlüssel: auf https://creativecommons.tankerkoenig.de anfordern, in der App **Zahnrad → API-Schlüssel** einfügen, **Speichern und prüfen**. Die automatische Suche beim Öffnen einer Tankung lässt sich dort abschalten. Die ausführliche Anleitung mit Screenshots, Datenübertragung und Fehlermeldungen steht in [docs/TANKERKOENIG.md](docs/TANKERKOENIG.md).

Der Schlüssel liegt in den App-Einstellungen des Geräts, nicht in der Datenbank, und ist deshalb nicht Teil von Backups. Ohne Schlüssel, Netz oder Standort bleibt die Eingabe von Hand.

## Was die App ins Netz schickt

Blechakte hat kein eigenes Konto und keinen eigenen Server; alle Daten liegen auf dem Handy. Verbindungen ins Internet gibt es trotzdem, und zwar diese:

| Wohin | Was | Wann |
| --- | --- | --- |
| Tankerkönig | Standort (auf etwa 1 m gerundet), Suchradius, dein Schlüssel | Beim Suchen einer Tankstelle und beim Prüfen des Schlüssels |
| GitHub | Nur die Abfrage der veröffentlichten Releases von Blechakte; GitHub sieht dabei die IP-Adresse und die Kennung „Blechakte-Android“. Keine Gerätekennung, keine App-Daten | Höchstens einmal am Tag beim Start und beim Knopf „Jetzt nach Updates suchen“. Abschaltbar unter **Zahnrad → Über → Auf neue Versionen hinweisen** |
| Google (ML Kit) | Nutzungs- und Leistungsdaten der Texterkennung: Gerätemodell, Android-Version, App-Paket und -Version, Laufzeiten, Bildformat und -auflösung, eine Kennung je Installation | Von ML Kit selbst, gelegentlich im Hintergrund; laut Google verschlüsselt und ohne Weitergabe an Dritte. Belegbilder und erkannter Text verlassen das Gerät nicht. Ein Abschalten sieht Google nicht vor. |
| Google (Play-Dienste) | Dokumentenscanner und Standortbestimmung laufen in den Google Play-Diensten; was diese senden, richtet sich nach den Google-Einstellungen des Geräts (z. B. Standortgenauigkeit) | Beim Scannen bzw. beim Ermitteln des Standorts |

Belege, Fahrzeugdaten, Einträge und Backups überträgt Blechakte nirgendwohin. Quellen: [ML Kit Nutzungsbedingungen](https://developers.google.com/ml-kit/terms), [ML Kit Datenoffenlegung](https://developers.google.com/ml-kit/android-data-disclosure).

## Screenshots

Automatisch aus dem Oberflächentest erzeugt (`AppFlowTest`):

| Zeitleiste | Termine | Statistik |
| --- | --- | --- |
| ![Zeitleiste](docs/screenshots/06_zeitleiste.png) | ![Termine](docs/screenshots/13_termine.png) | ![Statistik](docs/screenshots/07_statistik.png) |

| Beleg gelesen (Vorschlag zum Übernehmen) | Unfall (Rechnungen, Erstattung, Eigenanteil) | Export |
| --- | --- | --- |
| ![Beleg gelesen](docs/screenshots/03a_beleg_gelesen.png) | ![Unfall](docs/screenshots/12_unfall.png) | ![Export](docs/screenshots/10_export.png) |

## Kernideen

- **Lokal zuerst:** Alle Daten liegen in einer SQLite-Datenbank auf dem Handy. Ein selbst gehosteter Server (Docker) kommt später als optionaler Sync-Partner dazu (M5).
- **Belege bleiben erhalten:** Jedes Foto und jedes PDF hängt am Eintrag, ist nur in der App sichtbar und lässt sich als ZIP exportieren.
- **Reichweite im Blick:** Jede Tankung zeigt, wie weit die vorige Füllung gereicht hat; die Startseite zeigt den Durchschnitt der letzten fünf Füllungen neben dem km-Stand. Fahrten mit Anhänger lassen sich je Tankung markieren (ohne, teilweise, überwiegend), die Statistik zeigt den Verbrauch mit Anhänger und den Mehrverbrauch.
- **Ehrliche Kosten:** Versicherung und Kfz-Steuer werden in der Statistik anteilig auf die Monate verteilt; bei Unfällen zählt der Eigenanteil (Rechnungen minus Erstattung).
- **Nichts verpassen:** Termine nach Datum oder km-Stand (HU, Service, Reifen, Kündigungsfrist der Versicherung) mit Benachrichtigung, auch wenn die App nicht offen ist. Liegt auf GitHub eine neuere Version von Blechakte, zeigt die Startseite eine Karte mit Link zur Release-Seite.
- **Excel-tauglich:** Kosten als CSV, das deutsches Excel per Doppelklick richtig öffnet.
- **Wenig tippen:** Beleg scannen oder PDF wählen, die App liest die Werte auf dem Gerät und schlägt sie zum Übernehmen vor; jeder Wert lässt sich vorher einzeln abhaken. Dazu Gesamtbetrag aus Menge × Preis, km-Stand oder gefahrene km, Vorschläge für Werkstatt und Tankkarte. Tankstelle und Literpreis per Standort (Tankerkönig), beim Laden der zuletzt bezahlte Preis je Ladepunkt, und ein Widget „Schnell tanken“ auf dem Startbildschirm.

## Technik

| Bereich | Wahl |
| --- | --- |
| Plattform | Android 10 (API 29) oder neuer, vorerst nur Deutschland |
| Sprache / UI | Kotlin 2.2, Jetpack Compose, Material 3 (dynamische Farben ab Android 12) |
| Build | Gradle 8.14, Android Gradle Plugin 8.13, compileSdk 36 |
| Architektur | UI → ViewModel → Repository → Room/Dateien; Abhängigkeiten über einen schlanken `AppContainer` statt DI-Framework |
| Lokale Daten | Room (SQLite, Schema-Version 4 mit Migrationen), Belege als Dateien im App-Speicher |
| Hintergrund | WorkManager prüft zweimal täglich auf fällige Termine |
| Tests | JUnit für Fachlogik, Robolectric + Compose-Test für den Durchklick-Test |
| Texterkennung | ML Kit Text Recognition (Modell in der App) und Document Scanner, auf dem Gerät; PDFs werden gerendert und gelesen; eigene Regeln je Belegart |
| Kraftstoffpreise | Tankerkönig-API (eigener API-Key je Nutzer, in den App-Einstellungen), Abruf mit `HttpURLConnection` ohne zusätzliche Bibliothek, nur auf Knopfdruck, 5 Minuten zwischengespeichert |
| Widget | klassisch mit `AppWidgetProvider` und `RemoteViews`, ohne zusätzliche Bibliothek |
| Update-Hinweis | GitHub-Releases-API ohne Anmeldung, `HttpURLConnection`, höchstens einmal am Tag beim Start; Vergleich nach Semantic Versioning |
| Server (M5) | offen: Ktor oder FastAPI, PostgreSQL, Docker Compose |

## Projektaufbau

```
app/src/main/java/de/blechakte/
├── domain/      Fachlogik ohne Android: Statistik, Monatsverteilung, Termin-Logik, Suche, CSV, Belegarchiv, Backup-Verschlüsselung, Tankstellenwahl,
│                Beleg-Auswertung (domain/ocr: Tankbeleg, Rechnung, Police, Steuerbescheid)
├── data/        Room-Datenbank, Belegablage, Repository, Export/Backup, Standort, Termin-Benachrichtigungen, Texterkennung,
│                Preisabruf (Tankerkönig), Update-Prüfung (GitHub-Releases), Einstellungen (API-Schlüssel, Update-Hinweis)
├── ui/          Compose-Oberfläche: Fahrzeuge, Formulare, Belege, Termine, Statistik, Suche, Export, Einstellungen
└── widget/      Startbildschirm-Widget „Schnell tanken“
app/src/test/    Unit-Tests der Fachlogik und Oberflächentest
app/schemas/     Exportierte Datenbankschemata (Grundlage für Migrationen)
```

## Meilensteine

1. **M1 – Grundgerüst und Kernfunktionen (fertig):** Fahrzeuge, Tankungen/Ladungen und Kosten manuell, Belege, Auswertung, Suche/Filter, CSV-Export, Belege als ZIP, Backup, Adresse der Tankstelle per Standort.
2. **M2 – Vollständige Akte (fertig):** Versicherung, Kfz-Steuer, Unfälle als Vorgang, Termine mit Benachrichtigung.
3. **M3 – Texterkennung (fertig, auf dem Gerät geprüft):** Dokumentenscanner, Tankbelege, Rechnungen, Policen und Steuerbescheide auslesen, Suche im Belegtext.
4. **M4 – Komfort (fertig, auf dem Gerät geprüft bis auf die Suche mit eigenem Schlüssel):** Tankstelle und aktueller Preis per Standort (Tankerkönig), Ladepreis je Ladepunkt, Widget „Schnell tanken“.
5. **Version 1.0:** siehe unten.
6. **M5 – Server:** Docker-Compose-Server, Sync und Import von App-Backups.

## Weg zu 1.0

1.0 erscheint ohne Server-Sync, sobald diese Punkte erledigt sind:

- [ ] Signierte Release-Version (`de.blechakte`) über GitHub-Releases, Anleitung in [docs/SIGNATUR.md](docs/SIGNATUR.md). Der Schlüssel ist eingerichtet, sein Fingerabdruck steht in [docs/signatur-sha256.txt](docs/signatur-sha256.txt); es fehlt das erste signierte Release. Der Release-Build mit R8 ist auf dem Gerät geprüft (Version 0.4).
- [ ] Umzug von der Testversion per Backup und Wiederherstellung beschrieben und geprüft.
- [ ] Test auf neueren Android-Versionen und mit weiteren Testern.
- [ ] Tankerkönig-Suche mit eigenem Schlüssel im Alltag geprüft.
- [x] Hinweis in der App, wenn die Texterkennung eines Belegs scheitert (Version 0.5).
- [x] Hinweis in der App, wenn auf GitHub eine neuere Version liegt (Version 0.7).
- [ ] Überarbeitete Dokumentation für ein öffentliches Repository: Was ist Blechakte, für wen, Screenshots, Installation, Mitmachen, Lizenz.

Ab 1.0 gilt: Jede Änderung am Datenbankschema bekommt eine Migration mit Test, und das Backup-Format bleibt abwärtskompatibel.

## Dokumentation

- [Konzept](docs/KONZEPT.md): Umfang, Architektur, Datenmodell, Funktionen im Detail
- [Entscheidungen](docs/ENTSCHEIDUNGEN.md): was festgelegt ist und warum
- [Backup-Format](docs/BACKUP-FORMAT.md): Aufbau und Verschlüsselung des Backups, Anforderungen an den Server-Import
- [Tankerkönig](docs/TANKERKOENIG.md): Schlüssel anfordern und eintragen, Datenübertragung, Fehlermeldungen
- [Release-Signatur](docs/SIGNATUR.md): Signaturschlüssel erzeugen, sichern und lokal damit signieren
- [Release veröffentlichen](docs/RELEASE.md): Version anheben, Notizen schreiben, lokal oder per GitHub Actions bauen

## Lizenz

Blechakte steht unter der [MIT-Lizenz](LICENSE).
