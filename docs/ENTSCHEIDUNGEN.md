# Entscheidungen

Festgelegte Punkte mit Begründung, neueste zuerst. Das Gesamtbild steht im [Konzept](KONZEPT.md).

| Datum | Entscheidung | Begründung |
| --- | --- | --- |
| 2026-11-12 | Versionsnummer 0.4.0 für den Stand mit Meilenstein 4, ohne neues Datenbankschema | Alles Neue (Schlüssel, Sorte, Ladepreise) lässt sich ohne neue Spalten ablegen; Backups bleiben bei Datenbankversion 2. |
| 2026-11-12 | Sorte Super E5/E10 wird im Formular gewählt und je Fahrzeug gemerkt, nicht am Fahrzeug eingestellt | Die Wahl wechselt mal, und eine Fahrzeug-Einstellung bräuchte ein neues Feld; die zuletzt gewählte Sorte reicht als Vorschlag. Diesel-Fahrzeuge brauchen keine Wahl. |
| 2026-11-12 | Tankerkönig-Schlüssel in den App-Einstellungen des Geräts statt in der Datenbank | Er ist ein persönlicher Zugang und gehört nicht in Datenbank oder Backup-Dateien, die man weitergibt oder auf einen Server importiert. Folge: Nach einer Wiederherstellung wird er neu eingetragen. |
| 2026-11-12 | Abrufzeitpunkt des Preises wird nicht am Eintrag gespeichert | Spart eine Datenbank-Umstellung; der Preis bleibt änderbar und zählt als Eingabe. Die Anzeige „Stand HH:mm“ gilt nur für den Abruf auf dem Bildschirm. |
| 2026-11-12 | Preisabruf mit `HttpURLConnection`, ohne zusätzliche Netzwerk-Bibliothek | Es gibt nur eine einfache Abfrage auf Knopfdruck; eine Bibliothek brächte Größe und Abhängigkeiten ohne Nutzen. Die Antwort wird tolerant gelesen (Preise können fehlen). |
| 2026-11-12 | Widget „Schnell tanken“ ohne Fahrzeugauswahl (zuletzt getanktes Fahrzeug) und ohne Glance, klassisch mit `AppWidgetProvider`/`RemoteViews` | Ein Tipp soll genügen, ohne Auswahldialog je Widget; ohne Tankung gilt das erste Fahrzeug. Glance wäre eine zusätzliche Bibliothek für ein einzelnes Widget mit einem Knopf. |
| 2026-11-12 | Ladepunkt-Preis aus den bisherigen Ladungen abgeleitet statt eigener Tabelle | Name, Adresse und Preis stehen schon an den Ladungen; der letzte Preis je Ladepunkt lässt sich daraus lesen, ohne Schema und ohne doppelte Pflege. |
| 2026-11-11 | Versionsnummer 0.3.0 für den Stand mit Meilenstein 3 | Kein neues Datenbankschema (das Feld für den Belegtext gab es schon); Backups bleiben bei Datenbankversion 2. |
| 2026-11-11 | Suche im Belegtext weiter ohne FTS-Index | Der Text hängt am Beleg und wird mit der ohnehin geladenen Liste durchsucht; bei privaten Datenmengen reicht das. Ein Index wäre eine Schemaänderung ohne spürbaren Gewinn. |
| 2026-11-11 | Erkannte Werte werden vorgeschlagen, nicht automatisch eingetragen | Die Karte zeigt, was gelesen wurde und was unsicher ist; so überschreibt die Erkennung nie unbemerkt eine Eingabe. |
| 2026-11-11 | Tankbeleg über die Rechenprobe Menge × Preis = Betrag | Passen drei Zahlen des Belegs zusammen, sind sie sicher, egal wie die Kette den Beleg aufbaut. Ohne Probe gelten die Werte als unsicher. |
| 2026-11-11 | Rechnungspositionen netto werden auf brutto umgerechnet | Werkstätten weisen Positionen meist netto aus; die App führt Bruttokosten. Die Umrechnung verteilt so, dass die Summe genau den Bruttobetrag ergibt. |
| 2026-11-11 | PDFs rendern und lesen statt Textebene auslesen (kein PdfBox) | Ein Weg für PDFs mit und ohne Textebene, mehrere MB weniger App-Größe. Gedruckter Text wird bei rund 200 dpi zuverlässig erkannt. |
| 2026-11-11 | Modell der Texterkennung steckt in der App | Funktioniert sofort und ohne Netz, auch an der Tankstelle direkt nach der Installation. Kostet rund 10 MB je Prozessorarchitektur; deshalb enthält die App nur noch ARM (arm64-v8a, armeabi-v7a), x86-Emulatoren brauchen eine angepasste Build-Datei. |
| 2026-11-11 | Versionsnummer 0.2.0 für den Stand mit Meilenstein 2 | Die Datenbank hat ein neues Schema; ein Release-Tag (z. B. `v0.2.0-alpha`) setzt weiterhin der Projektinhaber. |
| 2026-11-11 | Benachrichtigung je Termin höchstens zweimal (bald fällig, überfällig) | Keine tägliche Wiederholung, die man irgendwann abschaltet. Ohne Erlaubnis wird nichts als gemeldet vermerkt und später nachgeholt. |
| 2026-11-11 | Hintergrundprüfung der Termine mit WorkManager alle 12 Stunden | Termine sind tagesgenau; exakte Alarme (eigene Berechtigung, mehr Akkuverbrauch) sind dafür unnötig. Zusätzlich wird bei jedem App-Start geprüft. |
| 2026-11-11 | Folgetermin: HU ab altem Fälligkeitsdatum, sonst ab Erledigung | Die HU-Frist läuft unabhängig vom Prüftag weiter; Service und Reifen richten sich danach, wann sie wirklich gemacht wurden. Der Folgetermin lässt sich bearbeiten. |
| 2026-11-11 | Termin zur Kündigungsfrist statt zum Vertragsende der Versicherung | Kfz-Versicherungen verlängern sich automatisch; handeln muss man einen Monat vor Ablauf (bei Laufzeit bis 31.12. am 30.11.). |
| 2026-11-11 | Unfallkosten als eigene Statistik-Gruppe, Erstattung als Gutschrift | So zeigt die Auswertung den Eigenanteil, und die Frage „Was kostet das Auto ohne den Unfall?“ ist ein Filter. Rechnungen bleiben normale Kosten-Einträge mit Verweis auf den Unfall. |
| 2026-11-11 | Versicherung und Steuer: Zeitleiste zeigt den vollen Betrag am Beginn, Statistik verteilt | Die Zeitleiste ist die Belegsicht (was wurde wann fällig), die Statistik die Kostensicht je Monat. Verteilt wird nach Monatsanteilen, bei offenem Zeitraum nur bis heute; Kosten je km enthalten die Fixkosten für die Tage der gemessenen Strecke. |
| 2026-11-11 | Datenbankversion 2 per Room-Auto-Migration | Nur neue Tabellen und eine neue, optionale Spalte. Ein Test baut eine Version-1-Datenbank aus dem exportierten Schema und prüft Update und Wiederherstellung eines alten Backups. |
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
