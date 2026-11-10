# Entscheidungen

Festgelegte Punkte mit Begründung, neueste zuerst. Das Gesamtbild steht im [Konzept](KONZEPT.md).

| Datum | Entscheidung | Begründung |
| --- | --- | --- |
| 2026-11-10 | Releases als Debug-APK, erstes Release „Alpha 0.1“ (`v0.1.0-alpha`) | Noch kein Release-Signaturschlüssel eingerichtet. Ein Tag `v*` baut per GitHub Actions die APK und legt das Release an; Tags mit Bindestrich sind Vorabversionen. Vor einer Play-Store-Version auf signierte Release-Builds umstellen. |
| 2026-11-10 | Adresse per Standort in M1 vorgezogen, Preisabruf bleibt M4 | Nur auf Knopfdruck, keine gespeicherten Koordinaten. Fused Location (Google-Dienste) mit Rückfall auf den Android-Standortdienst; Adresse über den Android-Geocoder, ohne API-Schlüssel. |
| 2026-11-10 | App-Backups müssen auf dem Server (M5) importierbar sein | Umstieg von „nur lokal“ auf „mit Server“ ohne Datenverlust. Das Backup-Format ist deshalb eine versionierte Schnittstelle ([BACKUP-FORMAT.md](BACKUP-FORMAT.md)); der Server übernimmt UUIDs, Zeitstempel und Löschmarken unverändert. |
| 2026-11-10 | Tankkarte per Auswahlliste (UTA, DKV, Firmenkreditkarte, Sonstiges) und vorbelegt | Weniger Tippen: zuletzt genutzte Karte des Fahrzeugs samt Ausschluss-Einstellung wird übernommen; eigene Karten erscheinen künftig in der Liste. |
| 2026-11-10 | Kein DI-Framework (Hilt), sondern ein `AppContainer` | Wenige Abhängigkeiten, kein zusätzlicher Annotation-Prozessor, schnellerer Build. Lässt sich später nachrüsten. |
| 2026-11-10 | Suche in M1 ohne FTS-Index | Bei privaten Datenmengen (einige tausend Einträge) reicht die Suche über die geladene Liste. Ein FTS-Index lohnt sich mit dem OCR-Text der Belege in M3. |
| 2026-11-10 | Laden in kWh schon in M1 | Plug-in- und E-Fahrzeuge brauchen es für einen korrekten Verbrauch; Verbrauch je Einheit (l, kWh) getrennt. |
| 2026-11-10 | Geld als Cent, Preise je Einheit als Tausendstel Euro (ganze Zahlen) | Keine Rundungsfehler in Summen; 1,789 €/l bleibt exakt. |
| 2026-11-10 | Backup-Verschlüsselung blockweise (AES-256-GCM, 1 MiB, PBKDF2) | Große Backups mit vielen Fotos passen nicht in den Speicher; jeder Block ist einzeln geprüft, abgeschnittene Dateien fallen auf. |
| 2026-11-10 | Texte vorerst direkt auf Deutsch im Code | Nur Deutschland als Zielmarkt; bei einer Übersetzung werden sie in `strings.xml` verschoben. |
| 2026-11-10 | Paketname `de.blechakte` | Platzhalter; vor einer Play-Store-Veröffentlichung auf eine eigene Domain umstellen. |
| 2026-11-10 | Android Gradle Plugin 8.13 statt 9.x | Bewährte Kombination mit Kotlin 2.2 und KSP; das Upgrade auf AGP 9 ist ein eigener Schritt. |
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
