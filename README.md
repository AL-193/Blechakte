# Blechakte

Digitale Fahrzeugakte für Android. Blechakte sammelt je Fahrzeug alles, was Geld oder Papier kostet: Tankungen, Werkstatt- und Teilerechnungen, Versicherung, Kfz-Steuer, Unfälle und Termine, jeweils mit Belegfoto oder PDF. Daraus berechnet die App Verbrauch, Kosten je Kilometer und Kosten je Monat.

**Status:** Konzeptphase. Es gibt noch keinen App-Code; als Nächstes kommt Meilenstein M1.

## Kernideen

- **Lokal zuerst:** Alle Daten liegen in einer SQLite-Datenbank auf dem Handy. Ein selbst gehosteter Server (Docker) kommt später als optionaler Sync-Partner dazu (M5).
- **Belege bleiben erhalten:** Jedes Foto und jedes PDF hängt am Eintrag und ist später durchsuchbar.
- **Excel-tauglich:** Kosten als CSV exportieren, Belege als ZIP-Archiv.
- **Wenig tippen:** Tankstelle und Literpreis per Standort (Tankerkönig-API), Kassenzettel und Rechnungen per Texterkennung direkt auf dem Gerät (ML Kit).

## Technik

| Bereich | Wahl |
| --- | --- |
| Plattform | Android 10 (API 29) oder neuer, vorerst nur Deutschland |
| Sprache / UI | Kotlin, Jetpack Compose, Material 3 |
| Architektur | UI → ViewModel → Repository → Datenquellen, Hilt |
| Lokale Daten | Room (SQLite) mit FTS-Volltextindex, Belege als Dateien im App-Speicher |
| Hintergrundjobs | WorkManager (Erinnerungen, später Sync) |
| Texterkennung | ML Kit Text Recognition v2 + Document Scanner, auf dem Gerät |
| PDF | PdfBox-Android (Textebene), `PdfRenderer` + OCR (Scans) |
| Kraftstoffpreise | Tankerkönig-API (eigener API-Key je Nutzer) |
| Server (M5) | offen: Ktor oder FastAPI, PostgreSQL, Docker Compose |

## Meilensteine

1. **M1 – Grundgerüst und Kernfunktionen:** Fahrzeuge, Tankungen und Kosten manuell, Belege anhängen, Auswertung, Suche/Filter, CSV-Export, Belege als ZIP, Backup.
2. **M2 – Vollständige Akte:** Versicherung, Steuer, Unfälle, Termine mit Benachrichtigung, Zeitleiste je Fahrzeug.
3. **M3 – OCR:** Tankbelege, Rechnungen, Policen und Steuerbescheide auslesen.
4. **M4 – Komfort:** Tankstelle per Standort mit Preis, Laden für E-Autos, Widget.
5. **M5 – Server:** Docker-Compose-Server und Sync.

## Dokumentation

- [Konzept](docs/KONZEPT.md): Umfang, Architektur, Datenmodell, Funktionen im Detail
- [Entscheidungen](docs/ENTSCHEIDUNGEN.md): was festgelegt ist und warum
