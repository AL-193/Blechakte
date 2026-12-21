# Blechakte – Konzept

Stand: 2026-12-22 (Meilensteine 1 bis 4 umgesetzt, Version 0.9)

Blechakte ist eine digitale Fahrzeugakte als native Android-App (Kotlin, Jetpack Compose), die je Fahrzeug Tankungen, Kosten, Versicherung, Steuer und Unfälle samt Belegen sammelt und auswertet. Daten liegen zuerst lokal auf dem Gerät; ein selbst gehosteter Server (Docker) kommt später als optionaler Sync dazu.

## Umfang

Der erste nutzbare Stand (MVP) umfasst Fahrzeuge, Tankungen, Kosten mit Belegfoto und die Grundauswertung. OCR, Standortpreise und Server folgen in eigenen Meilensteinen. Die App ist vorerst nur für Deutschland ausgelegt (Euro, deutsche Zahlen- und Datumsformate, Tankerkönig als Preisquelle); das Datenmodell schließt andere Länder später nicht aus.

| Feature | Priorität | Meilenstein |
| --- | --- | --- |
| Mehrere Fahrzeuge (Kennzeichen, FIN, Baujahr, Erstzulassung, Kraftstoff, Spitzname) | Muss | M1 |
| Tankung manuell erfassen (Liter, Preis/l, Gesamt, km-Stand oder Strecke, Tankkarte, aus Kosten ausschließen) | Muss | M1 |
| Kosten erfassen (Service, Teile, Dienstleistung, DIY/Werkstatt) | Muss | M1 |
| Beleg als Foto oder PDF an jeden Eintrag hängen (nur in der App sichtbar) | Muss | M1 |
| Auswertung: €/km, l/100 km, €/100 km Sprit, Kosten je Monat | Muss | M1 |
| Suche und Filter über alle Einträge | Muss | M1 |
| CSV-Export aller Kosten und Tankungen (Excel-tauglich) | Muss | M1 |
| Belege als ZIP-Archiv exportieren | Muss | M1 |
| Backup und Wiederherstellung als Datei (Datenbank + Belege) | Muss | M1 |
| Versicherung und Kfz-Steuer erfassen | Muss | M2 |
| Unfälle mit Fotos, Gutachten, Rechnungen | Muss | M2 |
| Termine und Erinnerungen (HU, Service, Reifenwechsel, Versicherungsablauf) | Soll | M2 |
| Tankbeleg per OCR auslesen | Soll | M3 |
| Rechnung/Police/Steuerbescheid per OCR auslesen | Soll | M3 |
| Adresse der Tankstelle per Standort (GPS) | Soll | M1 |
| Tankstelle per Standort + aktueller Preis | Soll | M4 |
| Laden (Strom, Plug-in): kWh, €/kWh, Ladeort | Soll | M1 |
| Ladepreis je Ladepunkt merken und vorschlagen | Kann | M4 |
| Widget „Schnell tanken“ | Kann | M4 |
| Gelesene Belegwerte einzeln abhaken | Soll | 0.6 |
| Fahrt mit Anhänger je Tankung, Verbrauch mit Anhänger | Kann | 0.6 |
| Gefahrene km je Tankung, Ø km je Tankfüllung auf der Startseite | Soll | 0.6 |
| Sync mit eigenem Server (Docker) | Kann | M5 |

## Architektur

Die App folgt der üblichen Android-Schichtung (UI → ViewModel → Repository → Datenquellen) ohne DI-Framework (ein schlanker `AppContainer` reicht). Alle Zugriffe laufen über die Repository-Schicht, damit später der Sync dazukommt, ohne Oberfläche oder Logik anzufassen.

```mermaid
flowchart TD
    UI["Oberfläche (Jetpack Compose)<br/>Fahrzeuge · Zeitleiste · Tanken · Kosten ·<br/>Versicherung/Steuer/Unfall · Statistik · Suche"]
    VM["ViewModels und Use Cases<br/>Verbrauch, €/km, Monatskosten · Beleg-Parser ·<br/>Tankstelle wählen · Erinnerungen planen"]
    SVC["Geräte- und Webdienste<br/>ML Kit OCR (auf dem Gerät) · Standort ·<br/>Tankerkönig-API (Preise)"]
    REPO["Repository-Schicht<br/>eine Schnittstelle, lokal wie mit Sync"]
    DB[("Room / SQLite<br/>alle Einträge + Volltextindex")]
    FILES["Belegspeicher<br/>Fotos und PDFs im App-Speicher"]
    SYNC["Sync-Worker<br/>Warteschlange der Änderungen (M5)"]
    SRV["Eigener Server (M5)<br/>Docker: REST-API, PostgreSQL, Beleg-Volume"]

    UI --> VM
    VM --> SVC
    VM --> REPO
    REPO --> DB
    REPO --> FILES
    REPO --> SYNC
    SYNC -.-> SRV
```

Gestrichelt = kommt erst mit M5. Die Texterkennung läuft auf dem Gerät; Belegbilder und erkannter Text verlassen es nicht. Ins Netz gehen die Tankerkönig-Abfrage, die Abfrage der GitHub-Releases für den Update-Hinweis (abschaltbar), später der Sync, sowie Daten, die Google-Bibliotheken selbst senden: ML Kit überträgt Nutzungs- und Leistungsdaten (Gerätemodell, App-Version, Laufzeiten, Bildformat, eine Kennung je Installation) an Google, ohne Abschaltmöglichkeit; Dokumentenscanner und Standort laufen über die Google Play-Dienste. Die vollständige Liste steht in der README unter „Was die App ins Netz schickt“.

## Datenmodell

Jeder Eintrag gehört zu genau einem Fahrzeug und kann beliebig viele Belege tragen. Alle Tabellen bekommen eine UUID als Schlüssel sowie `createdAt`, `updatedAt` und `deletedAt` (weiches Löschen), damit der spätere Server-Sync ohne Umbau möglich ist.

| Tabelle | Wichtige Felder |
| --- | --- |
| Vehicle | Spitzname, Kennzeichen, FIN, Hersteller, Modell, Baujahr, Erstzulassung, Kraftstoff (Benzin, Diesel, Strom, Plug-in-Hybrid, Hybrid), Tankvolumen l, Akku kWh, fährt mit Anhänger ja/nein, km-Stand bei Kauf, Kaufdatum, Kaufpreis €, Foto |
| FuelEntry | Datum/Uhrzeit, km-Stand, Strecke km, Kraftstoffart, Menge (l oder kWh), Preis je Einheit €, Gesamt €, voll getankt ja/nein, Tankstelle (Name, Adresse, Koordinaten, Tankerkönig-ID), Zahlart (Bar, EC, Kreditkarte, Tankkarte), Tankkarte (z. B. UTA, DKV), aus Kostenrechnung ausschließen ja/nein, mit Anhänger (ohne, teilweise, überwiegend), Notiz |
| CostEntry | Datum, km-Stand, Kategorie (Service, Reparatur, Teile, Reifen, Pflege, Parken, Maut, Zubehör, Sonstiges), Anbieter/Werkstatt, Ausführung (DIY oder Werkstatt), Gesamt €, MwSt., zugeordneter Unfall, Notiz |
| CostLineItem | Artikel/Leistung, Teilenummer, Menge, Einzelpreis €, Summe € |
| Insurance | Versicherer, Vertragsnummer, Deckung (Haftpflicht, Teilkasko, Vollkasko), SF-Klasse Haftpflicht, SF-Klasse Vollkasko, Selbstbeteiligung Teil-/Vollkasko €, Zeitraum von/bis, Zahlweise, Beitrag für den Zeitraum €, Notiz |
| VehicleTax | Zeitraum von/bis, Betrag für den Zeitraum €, Bescheid-Datum, Kassenzeichen, Notiz |
| Accident | Datum, km-Stand, Ort, Hergang, Schuld (ungeklärt, eigene, fremde, Teilschuld), Gegner (Name, Kennzeichen, Versicherung), Polizei-Aktenzeichen, Schadennummer, Schadenshöhe €, erstattet € und Datum, Status, Notiz |
| Reminder | Art (HU/AU, Service, Reifen, Versicherung, Steuer, eigener Termin), Titel, fällig am, fällig bei km, Wiederholung in Monaten und/oder km, Vorwarnzeit in Tagen, erledigt am, Verweis auf den auslösenden Eintrag, Notiz |
| Attachment | Eintragstyp + Eintrags-ID, Dateityp (JPEG, PDF), Dateipfad, Größe, SHA-256, OCR-Rohtext |

Kosten, Versicherung, Steuer und Unfallkosten fließen über eine gemeinsame Sicht (`LedgerView`) in die Auswertung. So bleiben die Tabellen fachlich getrennt, die Statistik rechnet aber auf einer Liste.

## Tanken per Standort

Im Tankformular ermittelt die App auf Knopfdruck die nächste Tankstelle und trägt den aktuellen Preis für den Kraftstoff des Fahrzeugs ein. Offen bleiben nur Liter und km-Stand; Gesamtbetrag und Strecke rechnet die App.

**Seit M1:** Ein Standort-Knopf im Adressfeld ermittelt einmalig den aktuellen Standort und trägt die Adresse ein („Hauptstraße 5, 10115 Berlin“). Die Standortfreigabe wird erst beim ersten Tippen erfragt; Koordinaten werden nicht gespeichert. Ohne Google-Dienste nutzt die App den Android-eigenen Standortdienst.

**Seit M4:** Im Abschnitt „Tankstelle“ steht der Knopf „Tankstelle und Preis suchen“ (Schritte 1 bis 4), aber nur mit hinterlegtem Schlüssel; ohne Schlüssel fragt die App nichts ab (seit 0.5). Bei einer neuen Tankung startet die Suche von selbst, wenn ein Schlüssel hinterlegt, die Standortfreigabe schon erteilt und der Schalter „Beim Öffnen einer Tankung automatisch suchen“ an ist (Standard: an). Unabhängig davon schlägt das Namensfeld Tankstellen aus früheren Tankungen vor; Antippen übernimmt Name und Adresse, nicht den Preis. Gleiche Namen an verschiedenen Orten erscheinen mit Ort („Aral, Leipzig“).

1. Standort einmalig abfragen (Fused Location Provider, Genauigkeit „balanced“, Berechtigung nur während der Nutzung).
2. Tankstellen im Umkreis von 1 km bei der Tankerkönig-API abfragen (`list.php`, Parameter `lat`, `lng`, `rad`, `type`, `sort=dist`). Name, Adresse und aktueller Preis werden eingetragen.
3. Liegt genau eine Tankstelle höchstens 150 m entfernt, wird sie vorausgewählt; sonst zeigt die App eine Liste (höchstens 6, nach Entfernung) zum Antippen.
4. Preisfeld je Kraftstoff: Diesel-Fahrzeuge bekommen den Dieselpreis; bei Benzin, Hybrid und Plug-in-Hybrid wählt man im Formular Super E5 oder Super E10, die App merkt sich die Wahl je Fahrzeug (keine Einstellung am Fahrzeug). Der Preis bleibt änderbar. Der Abrufzeitpunkt wird nicht am Eintrag gespeichert, um dafür keine Datenbank-Umstellung zu brauchen; angezeigt wird nur „Preise: Tankerkönig / MTS-K (CC BY 4.0), Stand HH:mm“.
5. Nutzer gibt Liter und km-Stand ein. Gesamt = Liter × Preis/l, Strecke = km-Stand − letzter km-Stand.

**Tankkarte:** Ist als Zahlart „Tankkarte“ gewählt, wird die Karte aus einer Liste gewählt: UTA, DKV, Firmenkreditkarte oder „Sonstiges“ mit freiem Namen. Selbst eingetragene Karten stehen beim nächsten Mal mit in der Liste. Dazu gibt es den Schalter „Aus Kostenrechnung ausschließen“ (z. B. wenn der Arbeitgeber über UTA bezahlt). Bei einer neuen Tankung sind Zahlart, zuletzt genutzte Karte des Fahrzeugs und die Ausschluss-Einstellung dieser Karte schon vorbelegt.

**Einstellungen:** Eine eigene Seite (Zahnrad auf der Startseite) nimmt im Abschnitt „Tankstellensuche (optional)“ den persönlichen, kostenlosen Tankerkönig-API-Schlüssel auf; „Speichern und prüfen“ testet ihn. Darunter schaltet „Beim Öffnen einer Tankung automatisch suchen“ die selbsttätige Suche ab. Der Schlüssel liegt in den App-Einstellungen des Geräts, nicht in der Datenbank, und ist deshalb nicht Teil von Backups.

**Backup-Erinnerung (ab 0.9):** Die Startseite zeigt eine Karte, wenn Änderungen seit 30 Tagen in keinem Backup stehen, ohne bekanntes Backup nach 7 Tagen. „Später“ blendet sie eine Woche aus, in den Einstellungen lässt sie sich abschalten.

**Fehlerbericht (ab 0.9):** Nach einem Absturz bietet die Startseite einen Bericht zum Ansehen und Kopieren an, jederzeit auch unter „Fehler melden“ in den Einstellungen. Er enthält App-Version, Handy, Android-Version und Programmstellen, aber keine Fehlermeldungen und keine Fahrzeugdaten. Gesendet wird nichts.

**Update-Hinweis (ab 0.7):** Ohne App-Store erfährt man von neuen Versionen sonst nichts. Die App fragt deshalb höchstens einmal am Tag beim Start die öffentlichen Releases auf GitHub ab (`/repos/AL-193/Blechakte/releases`, ohne Anmeldung) und vergleicht die Tags nach Semantic Versioning mit der eigenen Version; `v0.7.0-alpha` gilt dabei als älter als `0.7.0`. Die Testversion meldet auch Vorabversionen, die Release-Version nur stabile. Ist eine neuere da, zeigt die Startseite eine Karte mit „Zur Release-Seite“ und „Ausblenden“; ausgeblendet bleibt sie bis zur nächsten Version. Die App lädt nichts selbst herunter. Unter „Über“ in den Einstellungen gibt es den Schalter „Auf neue Versionen hinweisen“ (Standard an) und den Knopf „Jetzt nach Updates suchen“. Fehler bleiben still; auch eine gescheiterte Abfrage zählt für die Tagesgrenze. Der Stand liegt in den App-Einstellungen, nicht in der Datenbank.

Rahmenbedingungen der Tankerkönig-API (im November 2026 auf der Projektseite geprüft; das Antwortformat von `list.php` ist gegen die echte Schnittstelle abgeglichen und wird tolerant gelesen, Preise dürfen fehlen; Anleitung für Nutzer in [TANKERKOENIG.md](TANKERKOENIG.md)):

- Kostenloser API-Key nach Registrierung; jeder Nutzer trägt seinen eigenen Key in den Einstellungen ein, damit die App keinen gemeinsamen Key verteilt.
- Daten stammen von der Markttransparenzstelle für Kraftstoffe (MTS-K) und stehen unter CC BY 4.0. Die App zeigt deshalb „Preise: Tankerkönig / MTS-K (CC BY 4.0), Stand HH:mm“ an.
- Kostenlose Schnittstelle: etwa eine Abfrage pro Minute, Suchradius höchstens 25 km, Abfragen sollen vom Nutzer ausgelöst werden.
- Abfragen nur auf Knopfdruck bzw. beim Öffnen einer neuen Tankung, nie im Hintergrund; Ergebnisse 5 Minuten zwischengespeichert. Dafür hat die App die Berechtigung „Internet“; an Tankerkönig gehen nur Standort und Schlüssel, Belege und Daten bleiben auf dem Gerät.
- Nur Deutschland. Im Ausland oder ohne Key/Netz/Standort fällt die App auf manuelle Eingabe zurück.

**Laden (kWh):** Für Strom und Plug-in-Hybride gibt es keine vergleichbare freie Preisquelle. Die App merkt sich je Ladepunkt (Name und Adresse) den zuletzt bezahlten Preis je kWh, schlägt bekannte Ladepunkte beim Tippen des Namens vor und trägt Adresse und Preis mit ein.

## Belege und OCR

Alle Belege werden komplett auf dem Gerät ausgewertet: Texterkennung mit ML Kit Text Recognition (on-device, lateinische Schrift inkl. Umlaute), danach erkennt eigener Kotlin-Code die Felder. Die App zeigt die erkannten Werte vorausgefüllt an; der Nutzer bestätigt oder korrigiert sie. Original-Bild bzw. PDF und OCR-Rohtext bleiben am Eintrag gespeichert und sind durchsuchbar.

Ablauf:

1. Aufnahme über den ML Kit Document Scanner (Kantenerkennung, Zuschnitt, Kontrast; ohne Google-Dienste ersatzweise die Kamera) oder Import eines Bilds/PDFs über den System-Dateiauswahldialog. Der Belegabschnitt steht in den Formularen oben.
2. PDFs werden Seite für Seite mit `PdfRenderer` gerendert (höchstens 6 Seiten) und wie ein Bild gelesen, egal ob sie eine Textebene haben.
3. Die erkannten Textstücke werden anhand ihrer Lage zu Belegzeilen zusammengesetzt (schiefe Fotos werden dabei zurückgedreht) und an den Parser der Belegart gegeben; die Belegart ergibt sich aus dem Formular.
4. Der Parser liefert die Felder und merkt an, welche unsicher sind. Das Formular zeigt eine Karte „Aus dem Beleg gelesen“ mit einem Haken je Wert; zu Beginn sind alle angehakt, unsichere Werte sind rot markiert. Übernommen werden erst auf Knopfdruck und nur die angehakten Werte („5 von 7 übernehmen“); abgehakte Felder im Formular bleiben, wie sie waren. Danach nennt die Karte die übernommenen unsicheren Werte als „Bitte prüfen“. Zusammengehörige Angaben gehen nur gemeinsam (Zeitraum von/bis, Zahlart mit Tankkarte).
5. Der gelesene Text bleibt am Beleg, ist in der Beleganzeige einsehbar und wird von der Suche durchsucht. Belege aus älteren Versionen liest die App einmalig im Hintergrund nach.
6. Scheitert die Texterkennung (technischer Fehler, nicht „kein Text gefunden“), versucht die App es beim nächsten Start im Hintergrund noch einmal. Scheitert auch das, bekommt der Eintrag in der Zeitleiste und der Beleg im Formular ein Warnsymbol. In der Beleganzeige stehen dann „Erneut lesen“ und „Hinweis ausblenden“; ausblenden gilt dauerhaft für diesen Beleg. Gezählt wird in `attachment.ocrAttempts` (Datenbankversion 3).

| Belegart | Ausgelesene Felder | Erkennung |
| --- | --- | --- |
| Tankbeleg | Tankstelle/Marke, Adresse, Datum, Kraftstoff, Liter, Preis/l, Gesamt, Zahlart, Tankkarte (UTA, DKV, Shell Card, Aral Card …) | Schlüsselwörter („Diesel“, „Super E10“, „Liter“, „EUR/l“, „Summe“), Zahlenmuster, Plausibilitätsprüfung Liter × Preis/l ≈ Gesamt |
| Werkstatt-/Teilerechnung | Anbieter, Rechnungsnr., Datum, Positionen (Artikel, Menge, Einzelpreis, Summe), Netto, MwSt., Brutto | Tabellenzeilen anhand der Spaltenposition, Summenprüfung der Positionen gegen Brutto |
| Versicherungspolice/-rechnung | Versicherer, Vertragsnr., Haftpflicht/Teilkasko/Vollkasko, SF-Klassen, Selbstbeteiligung, Zeitraum, Betrag | Liste bekannter Versicherer, Muster „SF \d+“, Datumsbereiche |
| Kfz-Steuerbescheid | Zeitraum, Jahresbetrag, Kassenzeichen, Kennzeichen | Muster des Hauptzollamts-Bescheids, Kennzeichen-Regex |

DIY oder Werkstatt wird nicht geraten: Ist der Aussteller eine Werkstatt, schlägt die App „Werkstatt“ vor, bei Teilehändlern „DIY“; der Nutzer kann umschalten.

Grenze: Belege sehen je Kette unterschiedlich aus. Der Parser wird deshalb regelbasiert und erweiterbar gebaut, mit einer Sammlung anonymisierter Testbelege als Prüfgrundlage. Eine lokale KI-Auswertung (on-device LLM) wäre eine spätere Option, ist aber nicht nötig für den Start.

## Kosten, Versicherung, Steuer, Unfälle

Jeder dieser Einträge hat ein eigenes Formular, eine Belegleiste (Fotos, PDFs) und erscheint in der gemeinsamen Zeitleiste des Fahrzeugs.

- **Kosten:** Kopf (Datum, km-Stand, Kategorie, Anbieter, DIY/Werkstatt, Gesamt) plus optionale Positionsliste. Positionen aus der OCR werden übernommen und lassen sich einzeln bearbeiten. Weicht die Summe der Positionen vom Gesamtbetrag ab, zeigt die App einen Hinweis.
- **Versicherung:** ein Vertrag pro Zeitraum mit Versicherer, Vertragsnummer, Deckung, SF-Klassen, Selbstbeteiligung, Zahlweise und dem Beitrag für den gesamten Zeitraum. Die Statistik verteilt den Beitrag anteilig auf die Monate des Zeitraums (volle Monate gleich, angebrochene nach Tagen) und zählt ihn bei offenem Zeitraum nur bis heute. Auf Wunsch legt die App einen Termin zur Kündigungsfrist an: ein Monat vor Vertragsende (bei Laufzeit bis 31.12. der 30.11.), Benachrichtigung 14 Tage vorher. Ein neuer Eintrag übernimmt die Vertragsdaten des Vorjahrs.
- **Kfz-Steuer:** Jahresbetrag und Zeitraum, ebenfalls monatlich verteilt.
- **Unfall:** eigener Vorgang mit Ort (auch per Standort), Hergang, Schuld, Unfallgegner, Schadennummer, Aktenzeichen und Status (offen, in Regulierung, abgeschlossen). Daran hängen Fotos vom Schaden, Gutachten und Schriftverkehr. Reparaturrechnungen sind normale Kosten-Einträge, die dem Unfall zugeordnet werden (aus dem Unfall heraus oder im Kostenformular). Die Erstattung der Versicherung zählt als Gutschrift; der Unfall zeigt Summe der Rechnungen, Erstattung und Eigenanteil. In der Statistik bilden diese Beträge die eigene Gruppe „Unfall“, die sich ausblenden lässt. Wird ein Unfall gelöscht, bleiben seine Rechnungen als normale Kosten erhalten.
- **Termine:** eigener Tab je Fahrzeug. Arten: HU/AU, Service, Reifenwechsel, Versicherung, Kfz-Steuer, eigener Termin. Fällig nach Datum und/oder km-Stand (es gilt, was zuerst eintritt), optional wiederkehrend; beim Abhaken entsteht der Folgetermin (HU ab dem alten Fälligkeitsdatum, alles andere ab dem Tag der Erledigung). „Bald fällig“ ab der eingestellten Vorwarnzeit bzw. 1.000 km vorher. Benachrichtigt wird je Termin einmal bei „bald fällig“ und einmal bei „überfällig“; geprüft wird beim App-Start und zweimal täglich im Hintergrund (WorkManager). Ab Android 13 fragt die App im Termine-Tab nach der Erlaubnis.

## Auswertungen, Suche und Filter

Die Statistik zeigt pro Fahrzeug (oder alle Fahrzeuge zusammen) fünf Kennzahlen und einen Monatsverlauf. Zeitraum und Kostenarten sind frei filterbar, z. B. „nur Sprit“ oder „Sprit + Wartung“.

| Kennzahl | Berechnung |
| --- | --- |
| Verbrauch l/100 km (bzw. kWh/100 km) | Summe der Menge zwischen zwei Volltankungen ÷ gefahrene km dazwischen × 100 |
| Spritkosten €/100 km | Summe Tankkosten ÷ gefahrene km × 100 |
| Gesamtkosten €/km | alle Kosten im Zeitraum (inkl. anteiliger Versicherung/Steuer) ÷ gefahrene km |
| Kosten je Monat | Summe je Kalendermonat, als gestapelte Balken nach Kostengruppe (Kraftstoff/Strom, Wartung & Reparatur, Versicherung & Steuer, Unfall, Sonstiges) |
| Teuerster Monat | Monat mit der höchsten Summe unter dem aktiven Filter |
| Verbrauch mit Anhänger | wie der Verbrauch, nur über die Intervalle mit Anhänger („teilweise“ und „überwiegend“ zusammen); dazu die Strecke und der Mehrverbrauch gegenüber den Intervallen ohne Anhänger. Erscheint nur, wenn im Zeitraum mit Anhänger gefahren wurde. |

Die Anhänger-Stufe einer Tankung gilt für die Strecke seit der vorigen Tankung. Fasst der Verbrauch mehrere Tankungen zusammen (Teiltankungen bis zur nächsten Volltankung), zählt die höchste Stufe; so verfälscht eine Anhänger-Fahrt nie den Wert „ohne Anhänger“. Die Auswahl erscheint im Tankformular nur bei Fahrzeugen mit „Fährt mit Anhänger“ und steht bei neuen Tankungen immer auf „ohne“.

Wie weit eine Füllung reicht, zeigt die Zeitleiste bei jeder Tankung („612 km gefahren“, gezählt ab der vorigen Tankung oder Ladung, ohne Angabe bei „Vorherige Tankung nicht erfasst“). Die Startseite zeigt neben dem km-Stand den Durchschnitt der letzten fünf Strecken von Volltankung zu Volltankung in der Einheit der jüngsten Tankung.

Teiltankungen gehen in die Kosten ein, zählen beim Verbrauch aber erst mit der nächsten Volltankung. Fehlt eine Tankung (Lücke im km-Stand), wird das Intervall aus dem Verbrauch ausgeschlossen und markiert. Optional lässt sich der Wertverlust (Kaufpreis − geschätzter Restwert) in €/km einrechnen.

Tankungen mit dem Schalter „Aus Kostenrechnung ausschließen“ zählen weiter für Verbrauch und km-Stand, aber nicht für €/km, €/100 km und Monatskosten. Ein Filter „ausgeschlossene Tankkarten-Kosten einbeziehen“ zeigt bei Bedarf die vollen Kosten des Fahrzeugs.

Suche und Filter:

- Volltextsuche über Notizen, Anbieter, Positionen, Belegnamen und den per Texterkennung gelesenen Belegtext.
- Filter nach Fahrzeug, Zeitraum, Kategorie, Betrag von/bis, DIY/Werkstatt, Zahlart/Tankkarte, „mit Beleg“.
- Treffer öffnen direkt den Eintrag mit Belegvorschau.

## Speicherung: lokal oder eigener Server

Die lokale Datenbank ist immer die Arbeitskopie; der Server ist ein optionaler Sync-Partner. So funktioniert die App offline genauso wie mit Server, und der Wechsel zwischen beiden Modi braucht keinen Datenumzug.

- **Lokal (Standard):** Room/SQLite für Daten, Belege als Dateien im app-eigenen Speicher, nur in der App sichtbar (nicht in Galerie oder Dateimanager). Backup als verschlüsselte ZIP-Datei (Datenbank + Belege) über den Speicherzugriffsdialog, z. B. auf USB, Nextcloud-Ordner oder SD-Karte.
- **Server (später, M5):** Docker-Compose mit REST-API und PostgreSQL, Belege in einem Volume. Anmeldung per Server-URL + Token. Die App schreibt jede Änderung zusätzlich in eine lokale Ausgangs-Warteschlange; ein WorkManager-Job schickt sie bei Netz an den Server und holt Änderungen seit dem letzten Stand (`updatedAt > lastSync`).
- **Konflikte:** je Datensatz gewinnt die jüngste Änderung (`updatedAt`); Löschungen werden als `deletedAt` übertragen, damit sie nicht wieder auftauchen. Belege sind unveränderlich und werden per SHA-256 nur einmal hochgeladen.
- **Vorbereitung schon in M1:** UUID-Schlüssel, Zeitstempel, weiches Löschen und eine Repository-Schicht, hinter der später der Sync hängt. Das ist der einzige Server-Aufwand vor M5.

Weil der Server später kommt, ist seine Technik (Ktor oder FastAPI) noch offen; die REST-Schnittstelle wird vorher als OpenAPI-Datei festgelegt.

**Umstieg von lokal auf Server:** Ein Backup aus der App lässt sich auf dem Server (Docker) importieren, ohne dass Daten verloren gehen oder doppelt angelegt werden. Damit das in M5 sicher klappt, gilt schon ab jetzt:

- Das Backup-Format ist eine feste, versionierte Schnittstelle, beschrieben in [BACKUP-FORMAT.md](BACKUP-FORMAT.md): `manifest.json` mit Format- und Datenbankversion, die SQLite-Datenbank und die Belegdateien, optional verschlüsselt.
- Der Server liest die SQLite-Datenbank aus dem Backup und übernimmt UUIDs, Zeitstempel und Löschmarken unverändert nach PostgreSQL. So erkennt der spätere Sync die Datensätze wieder.
- Belege werden über ihre SHA-256-Prüfsumme erkannt; schon vorhandene Dateien werden nicht erneut gespeichert.
- Import über die Weboberfläche oder per Befehl im Container, bei verschlüsselten Backups mit Passwort.
- Der Server liest jede Backup- und Datenbankversion bis zu seiner eigenen. Ein automatischer Test importiert Beispiel-Backups jeder Version.
- Alternativ lädt die App beim ersten Sync alles selbst hoch. Der Import ist für den Fall gedacht, dass nur noch die Backup-Datei da ist oder das Handy gewechselt wurde.

## Export

Kosten lassen sich als CSV für Excel exportieren, Belege als ZIP-Archiv. Beide Exporte übernehmen den aktiven Filter (Fahrzeug, Zeitraum, Kategorie) und werden über den System-Speicherdialog abgelegt, ohne Speicherberechtigung.

- **CSV für Excel:** Semikolon als Trenner, Dezimalkomma, Datum als TT.MM.JJJJ, UTF-8 mit BOM, damit deutsches Excel Umlaute und Beträge per Doppelklick richtig öffnet. Eine Zeile je Eintrag mit Datum, Fahrzeug, Kennzeichen, Art (Tankung, Kosten, Versicherung, Steuer, Unfall), Kategorie, Anbieter/Tankstelle, km-Stand, Menge, Einheit, Preis je Einheit, Betrag €, Zahlart, Tankkarte, ausgeschlossen ja/nein, DIY/Werkstatt, Notiz, Beleg-Dateinamen, Zeitraum bis, Anhänger. Rechnungspositionen kommen optional in eine zweite Datei.
- **Belege als ZIP:** Ordner je Fahrzeug und Jahr, sprechende Dateinamen (z. B. `2026-11-10_Tankung_Aral_64,50EUR.jpg`) und dieselbe CSV als `index.csv`, damit jeder Beleg seinem Eintrag zugeordnet werden kann.
- **Backup:** getrennt davon die vollständige Sicherung (Datenbank + Belege), die nur Blechakte selbst wieder einlesen kann.

## Meilensteine

Jeder Meilenstein endet mit einer installierbaren APK, die im Alltag genutzt werden kann.

1. **M1 – Grundgerüst und Kernfunktionen:** Projekt, Datenbank, Fahrzeuge, Tankungen und Kosten manuell, Belegfoto/-PDF anhängen, Auswertung, Suche/Filter, CSV-Export der Kosten, Belege als ZIP, Backup und Wiederherstellung, Adresse der Tankstelle per Standort.
2. **M2 – Vollständige Akte (fertig):** Versicherung, Steuer, Unfälle als Vorgang, Termine mit Benachrichtigung, Zeitleiste je Fahrzeug.
3. **M3 – OCR (fertig, auf dem Gerät geprüft):** Document Scanner, PDF lesen, Parser für Tankbeleg, Rechnung, Police, Steuerbescheid, Suche im Belegtext. Seit 0.4 gibt es erste Testfälle aus echten, anonymisierten Handyfotos (`OcrPhotoTest`); die Sammlung wächst mit jedem gefundenen Fehler.
4. **M4 – Komfort (fertig):** Tankstelle und aktueller Preis per Standort (Tankerkönig), Einstellungsseite für den Schlüssel, Ladepreis je Ladepunkt, Widget „Schnell tanken“ (2×1; ein Tipp öffnet das Tankformular des zuletzt getankten Fahrzeugs, ohne Tankung des ersten, ohne Fahrzeug die App). Auf dem Gerät geprüft (Widget, Standortfreigabe, Ladepunkt, Antwortformat gegen die echte Schnittstelle); offen ist nur die Suche mit eigenem Schlüssel im Alltag.
5. **Version 1.0:** signierte Release-Version, Umzug von der Testversion, Tests auf neueren Android-Versionen, Hinweise bei gescheiterter Texterkennung und bei neuen Versionen, überarbeitete Dokumentation für ein öffentliches Repository. Stand in der README unter „Weg zu 1.0“.
6. **M5 – Server:** OpenAPI-Schnittstelle, Docker-Compose (API + PostgreSQL + Beleg-Volume), Sync-Worker in der App, Einrichtung per URL + Token, Import von App-Backups (auch verschlüsselt) auf dem Server.

## Entscheidungen

Alle offenen Fragen sind geklärt; Details und Begründungen in [ENTSCHEIDUNGEN.md](ENTSCHEIDUNGEN.md).

| Frage | Entscheidung |
| --- | --- |
| Code-Ablage | Öffentliches Repository AL-193/Blechakte unter MIT-Lizenz |
| Mindest-Android-Version | Android 10 (API 29): nur noch Scoped Storage, Exporte ohne Speicherberechtigung, TLS 1.3 als Standard, weniger Sonderfälle im Code |
| Länder | Vorerst nur Deutschland (Euro, deutsche Formate); Erweiterung später nicht ausgeschlossen |
| Tankkarte | Schalter „Aus Kostenrechnung ausschließen“ je Tankung, Vorschlag je Karte gemerkt |
| App-Sperre | Keine; Schutz über die Bildschirmsperre des Handys |
| Belege | Nur in der App sichtbar, Export als ZIP-Archiv |
| CSV-Export | Kosten und Tankungen als Excel-taugliche CSV, schon in M1 |

## Quellen

Die Angaben zu Tankerkönig und ML Kit sind im November 2026 auf diesen Seiten geprüft:

- [Tankerkönig API](https://creativecommons.tankerkoenig.de/)
- [ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2)
- [ML Kit Document Scanner](https://developers.google.com/ml-kit/vision/doc-scanner)
- [ML Kit Nutzungsbedingungen](https://developers.google.com/ml-kit/terms) und [Datenoffenlegung für Android](https://developers.google.com/ml-kit/android-data-disclosure)
