# Entscheidungen

Festgelegte Punkte mit Begründung, neueste zuerst. Das Gesamtbild steht im [Konzept](KONZEPT.md).

| Datum | Entscheidung | Begründung |
| --- | --- | --- |
| 2026-11-10 | CSV-Export der Kosten und Tankungen schon in M1 | Auswertungen in Excel sollen von Anfang an möglich sein. Format für deutsches Excel: Semikolon, Dezimalkomma, TT.MM.JJJJ, UTF-8 mit BOM. |
| 2026-11-10 | Belege nur in der App sichtbar, Export als ZIP | Keine Belege in Galerie oder Dateimanager; ZIP enthält Ordner je Fahrzeug/Jahr und eine `index.csv` zur Zuordnung. |
| 2026-11-10 | Keine App-Sperre | Schutz übernimmt die Bildschirmsperre des Handys; spart Komplexität. |
| 2026-11-10 | Tankkarten-Tankungen per Schalter aus der Kostenrechnung ausschließbar | Etwa bei Bezahlung durch den Arbeitgeber (UTA). Verbrauch und km-Stand zählen weiter; ein Filter kann die vollen Kosten zeigen. Vorschlag wird je Karte gemerkt. |
| 2026-11-10 | Vorerst nur Deutschland | Euro, deutsche Formate, Tankerkönig. Datenmodell lässt spätere Erweiterung offen. |
| 2026-11-10 | Mindestversion Android 10 (API 29) | Nur Scoped Storage, Exporte über den Systemdialog ohne Speicherberechtigung, TLS 1.3 als Standard, weniger Sonderfälle im Code. |
| 2026-11-10 | Projektname **Blechakte** | Kurz, deutsch, mit Augenzwinkern; beschreibt die Akte fürs „Blech“. Markenrecht/Play Store vor Veröffentlichung prüfen. |
| 2026-11-10 | Server erst in M5, Technik (Ktor oder FastAPI) noch offen | Die App soll zuerst lokal nutzbar sein. Das Datenmodell ist von Anfang an sync-fähig (UUID, Zeitstempel, weiches Löschen), damit später kein Umbau nötig ist. |
| 2026-11-10 | Lokal zuerst: Room/SQLite ist immer die Arbeitskopie | App funktioniert offline; der Server ist nur Sync-Partner, Wechsel ohne Datenumzug. |
| 2026-11-10 | Native Android-App mit Kotlin und Jetpack Compose | Beste Integration von Kamera, ML Kit, Standort und WorkManager; iOS ist kein Ziel. |
| 2026-11-10 | Texterkennung auf dem Gerät (ML Kit), Felderkennung regelbasiert | Belege verlassen das Handy nicht; Parser ist nachvollziehbar und mit Testbelegen prüfbar. |
| 2026-11-10 | Kraftstoffpreise über Tankerkönig, eigener API-Key je Nutzer | Freie Quelle für Deutschland (MTS-K-Daten); kein gemeinsamer Key in der App. Bedingungen vor M4 prüfen. |
