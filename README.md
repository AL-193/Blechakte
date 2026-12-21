# Blechakte

Digitale Fahrzeugakte für Android. Blechakte sammelt je Fahrzeug alles, was Geld oder Papier kostet: Tankungen, Werkstatt- und Teilerechnungen, Versicherung, Kfz-Steuer, Unfälle und Termine, jeweils mit Belegfoto oder PDF. Daraus berechnet die App Verbrauch, Kosten je Kilometer und Kosten je Monat.

Kein Konto, keine Werbung, kein Server: Alle Daten liegen auf deinem Handy.

| Zeitleiste | Statistik | Beleg gelesen |
| --- | --- | --- |
| ![Zeitleiste](docs/screenshots/06_zeitleiste.png) | ![Statistik](docs/screenshots/07_statistik.png) | ![Beleg gelesen](docs/screenshots/03a_beleg_gelesen.png) |

| Termine | Unfall | Export |
| --- | --- | --- |
| ![Termine](docs/screenshots/13_termine.png) | ![Unfall](docs/screenshots/12_unfall.png) | ![Export](docs/screenshots/10_export.png) |

## Für wen

Für alle, die wissen wollen, was ihr Auto oder Motorrad wirklich kostet, und die Belege nicht im Handschuhfach sammeln möchten. Mehrere Fahrzeuge sind möglich, Verbrenner genauso wie Elektroautos (Laden in kWh).

Blechakte ist vorerst für **Deutschland** gemacht: Oberfläche auf Deutsch, Beträge in Euro, dazu HU, Kfz-Steuer und Kraftstoffpreise, wie man sie hier kennt.

**Stand:** Beta. Die Funktionen für 1.0 sind da. Leg trotzdem ab und zu ein Backup an. Was noch fehlt, steht unter [Weg zu 1.0](#weg-zu-10).

## Installieren

1. Auf der Seite [Releases](https://github.com/AL-193/Blechakte/releases) das neueste Release öffnen und `blechakte-v….apk` herunterladen, **ohne** `debug` im Namen.
2. Die Datei auf dem Handy öffnen und die Installation aus dieser Quelle erlauben.

Benötigt **Android 10 oder neuer**. Geprüft auf einem Galaxy S9 (Android 10) und einem Galaxy Z Fold 6 mit aktuellem Android. Die **Google Play-Dienste** sind empfohlen, aber nicht Pflicht: Ohne sie nimmt die App die Kamera statt des Dokumentenscanners und den Standortdienst von Android. Dieser Betrieb ist bisher nicht getestet.

Einen App-Store-Eintrag gibt es nicht. Die App meldet neue Versionen auf der Startseite, abschaltbar unter **Zahnrad → Über**. Updates installierst du einfach darüber.

- **Bisher die Testversion (Alpha, `…-debug.apk`) benutzt?** Ab 0.8 gibt es die signierte App. Deine Daten nimmst du per Backup mit: [Umzug von der Testversion](docs/INSTALLATION.md#umzug-von-der-testversion).
- **Echtheit prüfen:** Jede signierte APK trägt dieses Zertifikat (SHA-256), Anleitung in [docs/INSTALLATION.md](docs/INSTALLATION.md#echtheit-prüfen):

  `C9:BB:B1:86:82:18:3F:61:3D:B5:AF:81:17:25:06:47:FB:83:47:FC:FB:B9:15:BF:97:35:D6:99:E0:C8:8E:63`

## Was die App kann

- **Lokal zuerst:** Alle Daten liegen in einer SQLite-Datenbank auf dem Handy. Ein selbst gehosteter Server (Docker) kommt später als optionaler Sync-Partner dazu (M5).
- **Belege bleiben erhalten:** Jedes Foto und jedes PDF hängt am Eintrag, ist nur in der App sichtbar und lässt sich als ZIP exportieren.
- **Reichweite im Blick:** Jede Tankung zeigt, wie weit die vorige Füllung gereicht hat; die Startseite zeigt den Durchschnitt der letzten fünf Füllungen neben dem km-Stand. Fahrten mit Anhänger lassen sich je Tankung markieren (ohne, teilweise, überwiegend), die Statistik zeigt den Verbrauch mit Anhänger und den Mehrverbrauch.
- **Ehrliche Kosten:** Versicherung und Kfz-Steuer werden in der Statistik anteilig auf die Monate verteilt; bei Unfällen zählt der Eigenanteil (Rechnungen minus Erstattung).
- **Nichts verpassen:** Termine nach Datum oder km-Stand (HU, Service, Reifen, Kündigungsfrist der Versicherung) mit Benachrichtigung, auch wenn die App nicht offen ist. Liegt auf GitHub eine neuere Version von Blechakte, zeigt die Startseite eine Karte mit Link zur Release-Seite.
- **An Backups erinnert:** Stehen Änderungen 30 Tage lang in keinem Backup, weist die Startseite darauf hin (abschaltbar). Gesichert wird nur, wenn du es auslöst.
- **Excel-tauglich:** Kosten als CSV, das deutsches Excel per Doppelklick richtig öffnet.
- **Wenig tippen:** Beleg scannen oder PDF wählen, die App liest die Werte auf dem Gerät und schlägt sie zum Übernehmen vor; jeder Wert lässt sich vorher einzeln abhaken. Dazu Gesamtbetrag aus Menge × Preis, km-Stand oder gefahrene km, Vorschläge für Werkstatt und Tankkarte. Tankstelle und Literpreis per Standort (Tankerkönig), beim Laden der zuletzt bezahlte Preis je Ladepunkt, und ein Widget „Schnell tanken“ auf dem Startbildschirm.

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

Belege, Fahrzeugdaten, Einträge und Backups überträgt Blechakte nirgendwohin. Stürzt die App ab, hält sie den letzten Fehler auf dem Handy fest; weitergeben kannst nur du ihn (**Zahnrad → Fehler melden**). Quellen: [ML Kit Nutzungsbedingungen](https://developers.google.com/ml-kit/terms), [ML Kit Datenoffenlegung](https://developers.google.com/ml-kit/android-data-disclosure).

## Weg zu 1.0

1.0 erscheint ohne Server-Sync, sobald diese Punkte erledigt sind:

- [x] Signierte Release-Version (`de.blechakte`) über GitHub-Releases (ab Version 0.8).
- [x] Umzug von der Testversion per Backup beschrieben und geprüft (Version 0.8).
- [x] Test auf einer neueren Android-Version (Galaxy Z Fold 6).
- [x] Hinweis in der App, wenn die Texterkennung eines Belegs scheitert (Version 0.5).
- [x] Hinweis in der App, wenn auf GitHub eine neuere Version liegt (Version 0.7).
- [x] Überarbeitete Dokumentation für ein öffentliches Repository (Version 0.8).
- [ ] Test mit weiteren Testern.
- [ ] Tankerkönig-Suche mit eigenem Schlüssel im Alltag geprüft.

Ab 1.0 gilt: Jede Änderung am Datenbankschema bekommt eine Migration mit Test, und das Backup-Format bleibt abwärtskompatibel.

### Meilensteine

1. **M1 – Grundgerüst und Kernfunktionen (fertig):** Fahrzeuge, Tankungen/Ladungen und Kosten manuell, Belege, Auswertung, Suche/Filter, CSV-Export, Belege als ZIP, Backup, Adresse der Tankstelle per Standort.
2. **M2 – Vollständige Akte (fertig):** Versicherung, Kfz-Steuer, Unfälle als Vorgang, Termine mit Benachrichtigung.
3. **M3 – Texterkennung (fertig, auf dem Gerät geprüft):** Dokumentenscanner, Tankbelege, Rechnungen, Policen und Steuerbescheide auslesen, Suche im Belegtext.
4. **M4 – Komfort (fertig, auf dem Gerät geprüft bis auf die Suche mit eigenem Schlüssel):** Tankstelle und aktueller Preis per Standort (Tankerkönig), Ladepreis je Ladepunkt, Widget „Schnell tanken“.
5. **Version 1.0:** siehe unten.
6. **M5 – Server:** Docker-Compose-Server, Sync und Import von App-Backups.

## Mitmachen

**Tester gesucht:** Was es auszuprobieren gibt und wie du etwas meldest, steht in [Blechakte testen](docs/TESTEN.md). Fehler und Ideen kommen als [Issue](https://github.com/AL-193/Blechakte/issues/new/choose), Code-Beiträge beschreibt [CONTRIBUTING.md](CONTRIBUTING.md).

**Bitte keine echten Belege, Kennzeichen, Backups oder API-Schlüssel in Issues hochladen,** sie sind öffentlich.

## Für Entwickler

Benötigt JDK 17 oder neuer und das Android SDK (Platform 36). Mit Android Studio: Repository öffnen, auf Gradle warten, **Run**. Auf der Kommandozeile:

```bash
./gradlew testDebugUnitTest assembleDebug
```

Die APK liegt danach unter `app/build/outputs/apk/debug/`. Sie heißt intern `de.blechakte.debug` und lässt sich neben der Release-Version installieren. Der Oberflächentest `AppFlowTest` klickt sich mit Robolectric durch die App und legt Screenshots unter `app/build/screenshots/` ab; daraus stammen auch die Bilder oben.

### Technik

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

### Projektaufbau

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

## Dokumentation

- [Installation, Update und Umzug](docs/INSTALLATION.md)
- [Tankerkönig](docs/TANKERKOENIG.md): Schlüssel anfordern und eintragen, Datenübertragung, Fehlermeldungen
- [Blechakte testen](docs/TESTEN.md) und [Mitmachen](CONTRIBUTING.md)
- [Konzept](docs/KONZEPT.md): Umfang, Architektur, Datenmodell, Funktionen im Detail
- [Entscheidungen](docs/ENTSCHEIDUNGEN.md): was festgelegt ist und warum
- [Backup-Format](docs/BACKUP-FORMAT.md): Aufbau und Verschlüsselung des Backups, Anforderungen an den Server-Import
- [Release veröffentlichen](docs/RELEASE.md): Version anheben, Notizen schreiben, bauen
- [Release-Signatur](docs/SIGNATUR.md): Signaturschlüssel erzeugen, sichern und lokal damit signieren

## Lizenz

Blechakte steht unter der [MIT-Lizenz](LICENSE).
