# Installation, Update und Umzug

## Welche Datei?

Auf der Seite [Releases](https://github.com/AL-193/Blechakte/releases) liegen ab Version 0.8 diese Dateien:

| Datei | App | Für wen |
|---|---|---|
| `blechakte-v….apk` | Blechakte (`de.blechakte`) | **für alle** |
| `blechakte-v…-debug.apk` | Testversion (`de.blechakte.debug`) | für die Fehlersuche und für alle, die noch nicht umgezogen sind |
| `blechakte-v…-mapping.txt.gz` | keine | ab 0.9, nur zum Auswerten von Fehlerberichten |

Die beiden APKs sind getrennte Apps mit getrennten Daten und lassen sich nebeneinander installieren.

## Installieren

1. `blechakte-v….apk` auf dem Handy herunterladen und öffnen.
2. Android fragt, ob der Browser oder Dateimanager Apps installieren darf. Erlauben und zurückgehen.
3. Falls Google Play Protect nachfragt: Die App kommt nicht aus dem Play Store und ist dort unbekannt. Wer sichergehen will, prüft vorher die [Echtheit](#echtheit-prüfen).

Benötigt Android 10 oder neuer.

## Update

Neue APK herunterladen und darüber installieren, die Daten bleiben erhalten. Vorher ein Backup anzulegen schadet nie.

Die App meldet neue Versionen auf der Startseite. Eine Beta meldet auch neue Betas, eine stabile Version nur stabile.

Lehnt Android das Update ab („App nicht installiert“, „Paket steht in Konflikt“), hat die neue APK einen anderen Signaturschlüssel. Bei der signierten App darf das nicht passieren: Dann nicht installieren und die [Echtheit](#echtheit-prüfen) prüfen.

## Umzug von der Testversion

Bis Version 0.7 gab es nur die Testversion. Android kann sie nicht auf die signierte App aktualisieren, deshalb wechseln die Daten einmal per Backup. Deine alte App bleibt dabei unverändert, bis du sie selbst löschst.

1. **Backup anlegen:** in der Testversion **Export und Backup** öffnen, unter „Backup erstellen“ ein Passwort eingeben und **Backup speichern**. Ohne Passwort geht es auch, dann ist die Datei unverschlüsselt.
2. **Signierte App installieren:** `blechakte-v….apk`, ohne `debug` im Namen.
3. **Backup einspielen:** in der neuen App **Export und Backup → Backup auswählen**, die Datei wählen, Passwort eingeben und bestätigen. Die App startet danach neu.
4. **Prüfen:** Fahrzeuge, Einträge, Belege und Termine in beiden Apps vergleichen.
5. **Neu einrichten,** was nicht im Backup steckt: Tankerkönig-Schlüssel, Erlaubnis für Standort und Benachrichtigungen, das Widget auf dem Startbildschirm.
6. **Erst dann** die Testversion deinstallieren. Sonst erinnert sie weiter an Termine.

Backups aus allen älteren Versionen lassen sich einspielen. Das Backup enthält alle Belege und kann entsprechend groß sein. Das Passwort lässt sich nicht zurücksetzen.

## Echtheit prüfen

Jede signierte APK trägt dasselbe Zertifikat. Sein SHA-256-Fingerabdruck steht in [signatur-sha256.txt](signatur-sha256.txt):

`C9:BB:B1:86:82:18:3F:61:3D:B5:AF:81:17:25:06:47:FB:83:47:FC:FB:B9:15:BF:97:35:D6:99:E0:C8:8E:63`

Am Rechner mit dem Android SDK:

```bash
apksigner verify --print-certs blechakte-v….apk
```

Die Zeile „certificate SHA-256 digest“ muss dieselben Zeichen enthalten. `apksigner` schreibt sie klein und ohne Doppelpunkte.
