# Blechakte

Digitale Fahrzeugakte für Android. Blechakte sammelt je Fahrzeug alles, was Geld oder Papier kostet: Tankungen, Werkstatt- und Teilerechnungen, Versicherung, Kfz-Steuer, Unfälle und Termine, jeweils mit Belegfoto oder PDF. Daraus berechnet die App Verbrauch, Kosten je Kilometer und Kosten je Monat.

**Status:** Meilenstein 1 und 2 sind umgesetzt: Fahrzeuge, Tankungen (auch Laden in kWh), Kosten mit Positionen, Versicherung, Kfz-Steuer, Unfälle mit zugeordneten Rechnungen und Erstattung, Termine mit Benachrichtigung, Belege, Statistik, Suche, CSV-/ZIP-Export und Backup. Als Nächstes folgt M3 (Texterkennung für Belege).

## App ausprobieren

**Fertige Version:** Unter **Releases** liegt je Version eine installierbare APK (`blechakte-v…-debug.apk`), zuerst **Alpha 0.1** (`v0.1.0-alpha`). Neue Releases entstehen automatisch aus einem Tag, siehe `.github/workflows/release.yml`.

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

## Screenshots

Automatisch aus dem Oberflächentest erzeugt (`AppFlowTest`):

| Zeitleiste | Termine | Statistik |
| --- | --- | --- |
| ![Zeitleiste](docs/screenshots/06_zeitleiste.png) | ![Termine](docs/screenshots/13_termine.png) | ![Statistik](docs/screenshots/07_statistik.png) |

| Tankung (Standort-Knopf, Tankkarte) | Unfall (Rechnungen, Erstattung, Eigenanteil) | Export |
| --- | --- | --- |
| ![Tankung](docs/screenshots/04_tankung_tankkarte.png) | ![Unfall](docs/screenshots/12_unfall.png) | ![Export](docs/screenshots/10_export.png) |

## Kernideen

- **Lokal zuerst:** Alle Daten liegen in einer SQLite-Datenbank auf dem Handy. Ein selbst gehosteter Server (Docker) kommt später als optionaler Sync-Partner dazu (M5).
- **Belege bleiben erhalten:** Jedes Foto und jedes PDF hängt am Eintrag, ist nur in der App sichtbar und lässt sich als ZIP exportieren.
- **Ehrliche Kosten:** Versicherung und Kfz-Steuer werden in der Statistik anteilig auf die Monate verteilt; bei Unfällen zählt der Eigenanteil (Rechnungen minus Erstattung).
- **Nichts verpassen:** Termine nach Datum oder km-Stand (HU, Service, Reifen, Kündigungsfrist der Versicherung) mit Benachrichtigung, auch wenn die App nicht offen ist.
- **Excel-tauglich:** Kosten als CSV, das deutsches Excel per Doppelklick richtig öffnet.
- **Wenig tippen:** Gesamtbetrag aus Menge × Preis, km-Stand oder gefahrene km, Vorschläge für Werkstatt und Tankkarte. Später Tankstelle und Literpreis per Standort (Tankerkönig) und Texterkennung für Belege (ML Kit).

## Technik

| Bereich | Wahl |
| --- | --- |
| Plattform | Android 10 (API 29) oder neuer, vorerst nur Deutschland |
| Sprache / UI | Kotlin 2.2, Jetpack Compose, Material 3 (dynamische Farben ab Android 12) |
| Build | Gradle 8.14, Android Gradle Plugin 8.13, compileSdk 36 |
| Architektur | UI → ViewModel → Repository → Room/Dateien; Abhängigkeiten über einen schlanken `AppContainer` statt DI-Framework |
| Lokale Daten | Room (SQLite, Schema-Version 2 mit Migration), Belege als Dateien im App-Speicher |
| Hintergrund | WorkManager prüft zweimal täglich auf fällige Termine |
| Tests | JUnit für Fachlogik, Robolectric + Compose-Test für den Durchklick-Test |
| Texterkennung (M3) | ML Kit Text Recognition v2 + Document Scanner, auf dem Gerät |
| Kraftstoffpreise (M4) | Tankerkönig-API (eigener API-Key je Nutzer) |
| Server (M5) | offen: Ktor oder FastAPI, PostgreSQL, Docker Compose |

## Projektaufbau

```
app/src/main/java/de/blechakte/
├── domain/      Fachlogik ohne Android: Statistik, Monatsverteilung, Termin-Logik, Suche, CSV, Belegarchiv, Backup-Verschlüsselung
├── data/        Room-Datenbank, Belegablage, Repository, Export/Backup, Standort, Termin-Benachrichtigungen
└── ui/          Compose-Oberfläche: Fahrzeuge, Formulare, Belege, Termine, Statistik, Suche, Export
app/src/test/    Unit-Tests der Fachlogik und Oberflächentest
app/schemas/     Exportierte Datenbankschemata (Grundlage für Migrationen)
```

## Meilensteine

1. **M1 – Grundgerüst und Kernfunktionen (fertig):** Fahrzeuge, Tankungen/Ladungen und Kosten manuell, Belege, Auswertung, Suche/Filter, CSV-Export, Belege als ZIP, Backup, Adresse der Tankstelle per Standort.
2. **M2 – Vollständige Akte (fertig):** Versicherung, Kfz-Steuer, Unfälle als Vorgang, Termine mit Benachrichtigung.
3. **M3 – OCR:** Tankbelege, Rechnungen, Policen und Steuerbescheide auslesen.
4. **M4 – Komfort:** Tankstelle und aktueller Preis per Standort (Tankerkönig), Widget.
5. **M5 – Server:** Docker-Compose-Server, Sync und Import von App-Backups.

## Dokumentation

- [Konzept](docs/KONZEPT.md): Umfang, Architektur, Datenmodell, Funktionen im Detail
- [Entscheidungen](docs/ENTSCHEIDUNGEN.md): was festgelegt ist und warum
- [Backup-Format](docs/BACKUP-FORMAT.md): Aufbau und Verschlüsselung des Backups, Anforderungen an den Server-Import
