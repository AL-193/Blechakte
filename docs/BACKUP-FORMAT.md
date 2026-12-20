# Backup-Format

Das Backup der App ist eine feste, versionierte Schnittstelle. Die App liest es bei der Wiederherstellung, der selbst gehostete Server (M5) muss es ebenfalls importieren können: So lässt sich jederzeit von „nur lokal“ auf „mit Server“ umsteigen, ohne Daten zu verlieren.

Stand: Format 1, Datenbankversion 4 (seit App-Version 0.6.0; 0.5 schrieb Datenbankversion 3, 0.2 bis 0.4 Datenbankversion 2, Version 0.1 Datenbankversion 1). Umgesetzt in `app/src/main/java/de/blechakte/data/export/ExportService.kt` und `app/src/main/java/de/blechakte/domain/BackupCrypto.kt`.

## Datei

| Variante | Dateiname (Vorschlag der App) | Inhalt |
| --- | --- | --- |
| Ohne Passwort | `blechakte-backup-JJJJ-MM-TT.zip` | ZIP-Archiv (siehe unten) |
| Mit Passwort | `blechakte-backup-JJJJ-MM-TT.blechakte` | Dasselbe ZIP-Archiv, verschlüsselt (siehe „Verschlüsselung“) |

Ob eine Datei verschlüsselt ist, erkennt man an den ersten 16 Bytes: ASCII `BLECHAKTE-BACKUP`. Ein unverschlüsseltes Backup beginnt wie jedes ZIP mit `PK`.

## Inhalt des ZIP-Archivs

| Eintrag | Inhalt |
| --- | --- |
| `manifest.json` | Format- und Versionsangaben, siehe unten |
| `database/blechakte.db` | Vollständige SQLite-Datenbank der App (WAL vorher eingearbeitet) |
| `attachments/<Dateiname>` | Eine Datei je Beleg; der Dateiname steht in `attachment.fileName` (`<Beleg-UUID>.<Endung>`) |

Weitere Einträge werden beim Import ignoriert. Einträge unter `attachments/` dürfen keine Unterordner, `..` oder führende Punkte enthalten; solche Archive werden abgelehnt.

### manifest.json

```json
{
  "format": 1,
  "databaseVersion": 4,
  "createdAt": "2026-11-11T20:58:12.345Z",
  "appVersion": "0.2.0"
}
```

| Feld | Bedeutung |
| --- | --- |
| `format` | Version des Containers (dieses Dokument). Steigt nur bei inkompatiblen Änderungen am Aufbau des Archivs oder der Verschlüsselung. |
| `databaseVersion` | Room-Schemaversion der enthaltenen Datenbank. Das Schema jeder Version liegt unter `app/schemas/de.blechakte.data.db.BlechakteDatabase/<Version>.json`. |
| `createdAt` | Zeitpunkt der Sicherung, ISO 8601 in UTC |
| `appVersion` | App-Version, die das Backup geschrieben hat (nur zur Information) |

## Datenbank

SQLite, erzeugt von Room. Die Room-interne Tabelle `room_master_table` wird beim Import ignoriert.

| Datenbankversion | App-Version | Tabellen |
| --- | --- | --- |
| 1 | 0.1 | `vehicle`, `fuel_entry`, `cost_entry`, `cost_line_item`, `attachment` |
| 2 | 0.2 | zusätzlich `insurance`, `vehicle_tax`, `accident`, `reminder`; neue Spalte `cost_entry.accidentId` (UUID des zugeordneten Unfalls oder NULL) |
| 3 | 0.5 | neue Spalte `attachment.ocrAttempts` (INTEGER, Standard 0): gescheiterte Leseversuche der Texterkennung |
| 4 | 0.6 | neue Spalten `fuel_entry.trailer` (TEXT, Standard `NONE`; `NONE`, `PARTLY` oder `MOSTLY`: Strecke seit der vorigen Tankung ohne, teilweise oder überwiegend mit Anhänger) und `vehicle.towsTrailer` (INTEGER 0/1, Standard 0: Tankformular fragt nach dem Anhänger) |

Hinweise zu Version 2:

- `insurance.premiumCents` und `vehicle_tax.amountCents` gelten für den gesamten Zeitraum `periodStart` bis `periodEnd`; die Verteilung auf Monate geschieht erst in der Auswertung.
- Eine Erstattung steht am Unfall (`accident.reimbursedCents`, `reimbursedOn`) und ist kein eigener Datensatz.
- `attachment.ownerType` kennt zusätzlich `INSURANCE`, `TAX` und `ACCIDENT`.
- `reminder.doneAt` (Zeitstempel) markiert erledigte Termine; `reminder.sourceId` verweist auf den Eintrag, aus dem ein Termin automatisch entstand (Kündigungsfrist einer Versicherung).
- `attachment.ocrText` enthält seit App-Version 0.3 den per Texterkennung gelesenen Text des Belegs (Zeilen mit `\n` getrennt). NULL = noch nicht gelesen, leer = nichts erkannt. Das Schema ist dafür unverändert.
- Seit Version 3: `attachment.ocrAttempts` zählt gescheiterte Leseversuche. `ocrText` NULL mit `ocrAttempts` ≥ 2 heißt „Texterkennung endgültig gescheitert“; die App zeigt dann einen Hinweis. Blendet der Nutzer ihn aus, wird `ocrText` leer gesetzt. Ein Server-Import kann den Wert übernehmen; für den Sync ist er ohne Bedeutung.
- `reminder.notifiedStage` merkt sich nur, ob dieses Gerät schon benachrichtigt hat. Ein Server-Import kann den Wert übernehmen oder auf 0 setzen; für den Sync ist er ohne Bedeutung.

| Datentyp | Speicherung |
| --- | --- |
| Schlüssel | UUID als Text (`id`), app-weit eindeutig |
| Datum (`date`, `firstRegistration`, `purchaseDate`) | `INTEGER`, Tage seit 1970-01-01 (Epoch Day) |
| Zeitstempel (`createdAt`, `updatedAt`, `deletedAt`) | `INTEGER`, Millisekunden seit 1970-01-01 UTC |
| Geldbeträge (`…Cents`) | `INTEGER`, Cent |
| Preis je Einheit (`unitPriceMilli`) | `INTEGER`, Tausendstel Euro (1,789 €/l = 1789) |
| Aufzählungen (`fuelType`, `unit`, `category`, `paymentMethod`, `execution`, `ownerType`) | `TEXT`, Name des Kotlin-Enums, z. B. `DIESEL`, `FUEL_CARD` |
| Wahrheitswerte | `INTEGER` 0/1 |

Gelöschte Datensätze bleiben mit gesetztem `deletedAt` erhalten (weiches Löschen). Ein Import muss sie übernehmen, damit Löschungen auch auf dem Server und auf anderen Geräten ankommen. Rechnungspositionen (`cost_line_item`) gehören fest zu ihrem Kosteneintrag und haben keine eigenen Zeitstempel.

## Verschlüsselung (nur mit Passwort)

Das ZIP-Archiv wird blockweise mit AES-256-GCM verschlüsselt, damit auch große Backups nicht komplett in den Speicher müssen.

Kopf (alle Zahlen Big Endian):

| Bytes | Inhalt |
| --- | --- |
| 16 | ASCII `BLECHAKTE-BACKUP` |
| 1 | Version der Verschlüsselung, derzeit `1` |
| 16 | Salt |
| 8 | Nonce-Präfix (zufällig) |
| 4 | PBKDF2-Runden (derzeit 210 000) |

Schlüssel: PBKDF2 mit HMAC-SHA-256 über das Passwort (UTF-8), Salt und Runden aus dem Kopf, 256 Bit.

Danach folgen Blöcke, jeder mit höchstens 1 MiB Klartext:

| Bytes | Inhalt |
| --- | --- |
| 1 | `1` = letzter Block, sonst `0` |
| 4 | Länge n des folgenden Chiffrats inklusive 16-Byte-Tag |
| n | AES-256-GCM-Chiffrat |

- Nonce (12 Byte) = Nonce-Präfix (8 Byte) + Blocknummer als 4-Byte-Zahl, beginnend bei 0
- Zusätzliche authentifizierte Daten = Blocknummer (4 Byte) + Letzter-Block-Merker (1 Byte)
- Der letzte Block ist immer vorhanden (notfalls leer). Fehlt er, ist die Datei unvollständig.

Ein falsches Passwort zeigt sich daran, dass schon der erste Block die GCM-Prüfung nicht besteht.

## Versionierung

- Die App liest Backups mit `format` = 1 und einer `databaseVersion` bis zu ihrer eigenen; neuere lehnt sie mit einem Hinweis auf ein App-Update ab. Ältere Datenbanken werden beim ersten Öffnen nach der Wiederherstellung migriert (`MigrationTest` prüft das für Version 1 und 2).
- Ändert sich das Datenbankschema, steigt `databaseVersion`, und es gibt eine Room-Migration. Das Format des Containers bleibt dabei gleich.
- `format` steigt nur bei einer inkompatiblen Änderung des Containers. Alte Formate müssen weiterhin gelesen werden können.

## Anforderungen an den Server-Import (M5)

1. Jede `format`- und `databaseVersion` bis zur eigenen lesen. Für jede Version liegt ein Beispiel-Backup als Testdatei im Repository; ein automatischer Test importiert alle.
2. Verschlüsselte Backups mit Passwort entschlüsseln (Passwort nur für den Import, nicht speichern).
3. Datensätze per UUID übernehmen, Zeitstempel und `deletedAt` unverändert. Existiert eine UUID schon, gewinnt der Datensatz mit dem jüngeren `updatedAt` (gleiche Regel wie beim Sync).
4. Belegdateien per SHA-256 prüfen (`attachment.sha256`) und nicht doppelt speichern, wenn dieselbe Datei schon vorhanden ist.
5. Import über die Weboberfläche und per Befehl im Container, mit einer Zusammenfassung (übernommen, aktualisiert, übersprungen).
6. Ein Import darf mehrfach laufen, ohne Daten zu verdoppeln.
