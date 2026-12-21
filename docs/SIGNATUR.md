# Release-Signatur einrichten

Diese Anleitung beschreibt, wie der Signaturschlüssel für die Release-Version von Blechakte (`de.blechakte`) entsteht, wo er sicher aufbewahrt wird und wie damit auf dem eigenen Rechner die Release-APK entsteht. Sie ist für Kubuntu geschrieben; auf anderen Linux-Systemen gelten dieselben Befehle.

> **Kurz gesagt:** Einen Schlüssel einmal auf dem eigenen PC erzeugen, sofort dreifach sichern und nur zum Signieren benutzen. Er bleibt auf dem eigenen Rechner und wird nicht bei GitHub hinterlegt. Schlüssel und Passwort bekommt niemand, auch kein Mitwirkender und kein KI-Assistent.

## Warum das wichtig ist

Android installiert ein Update nur, wenn es mit demselben Schlüssel signiert ist wie die installierte App. Daraus folgen die beiden Regeln, um die sich alles Weitere dreht:

- **Nie verlieren.** Ist der Schlüssel weg, lässt sich keine installierte Release-Version mehr aktualisieren. Alle Nutzer müssten auf eine neue App umziehen (neue App-ID, Daten per Backup).
- **Nie weitergeben.** Wer den Schlüssel hat, kann eine APK bauen, die Android als echtes Update von Blechakte akzeptiert. Sie hätte Zugriff auf alle Daten der App: Fahrzeuge, Belegfotos, Kennzeichen, Standort.

App-ID (`de.blechakte`) und Schlüssel gehören ab dem ersten veröffentlichten Release für immer zusammen.

## Vorab entschieden (Empfehlung)

| Punkt | Empfehlung | Warum |
|---|---|---|
| Format | PKCS12 (`.jks`-Endung ist in Ordnung) | Standard seit Java 9; Keystore- und Schlüsselpasswort sind dabei gleich |
| Algorithmus | RSA, 4096 Bit | breit unterstützt, langfristig sicher |
| Gültigkeit | 30000 Tage (rund 82 Jahre) | ein abgelaufenes Zertifikat lässt sich nicht verlängern |
| Alias | `blechakte` | ein Schlüssel nur für diese App |
| Name im Zertifikat | `CN=Blechakte` | das Zertifikat ist in jeder APK öffentlich lesbar: kein Name, keine Adresse, keine E-Mail |
| Passwort | zufällig, 32 Zeichen, nur Buchstaben und Ziffern, aus dem Passwortmanager | lässt sich im Notfall auch vom Papier abtippen |
| Ort der Erzeugung | der eigene PC | nicht auf fremden Rechnern, Cloud-VMs oder Online-Generatoren |
| Ort der Signatur | derselbe PC, mit `scripts/release-lokal.sh` | der Schlüssel verlässt den Rechner nie, und das Passwort steht in keiner Datei |

## Schritt 1: Schlüssel erzeugen

Alle Befehle mit Passwortabfrage selbst in einem eigenen Terminal (Konsole) ausführen, nicht über einen KI-Assistenten. Die Eingabe bleibt unsichtbar. Die Ausgabe dieser Befehle nicht mit `|` oder `>` umleiten, sonst kann das Passwort beim Einfügen sichtbar werden.

1. Im Passwortmanager einen neuen Eintrag „Blechakte Signaturschlüssel“ anlegen und ein zufälliges Passwort mit 32 Zeichen erzeugen lassen (Buchstaben und Ziffern, keine Sonderzeichen). Der Eintrag ist vom Typ „Zugangsdaten“. Ein SSH-Schlüssel, wie ihn manche Passwortmanager anlegen können, eignet sich nicht: Ihm fehlt das Zertifikat, und mit Ed25519 lassen sich keine APKs signieren.
2. Einen Ordner **außerhalb** des Projektordners anlegen, auf den nur du Zugriff hast:

   ```bash
   mkdir -m 700 ~/Blechakte-Signatur
   ```

3. Den Schlüssel erzeugen (`keytool` gehört zum JDK):

   ```bash
   keytool -genkeypair -storetype PKCS12 -keystore ~/Blechakte-Signatur/blechakte-release.jks -alias blechakte -keyalg RSA -keysize 4096 -validity 30000 -dname "CN=Blechakte"
   ```

   `keytool` fragt zweimal nach dem Passwort. Es aus dem Passwortmanager einfügen (in Konsole mit Strg + Umschalt + V). Es steht bewusst nicht im Befehl, damit es nicht im Verlauf der Shell landet. Nach der zweiten Eingabe rechnet `keytool` ein paar Sekunden: warten und nicht noch einmal einfügen, sonst steht das Passwort sichtbar im Terminal.
4. Die Datei nur für dich lesbar machen:

   ```bash
   chmod 600 ~/Blechakte-Signatur/blechakte-release.jks
   ```

## Schritt 2: Fingerabdruck eintragen

Der SHA-256-Fingerabdruck des Zertifikats ist öffentlich und kein Geheimnis. Damit kann jeder prüfen, ob eine APK wirklich von dir stammt, und das Release-Skript bricht ab, wenn versehentlich mit einem anderen Schlüssel signiert wurde.

1. Das öffentliche Zertifikat ausgeben (fragt nach dem Passwort):

   ```bash
   keytool -exportcert -rfc -keystore ~/Blechakte-Signatur/blechakte-release.jks -alias blechakte -file ~/Blechakte-Signatur/blechakte-zertifikat.pem
   ```

2. Daraus im Projektordner den Fingerabdruck schreiben (ohne Passwort):

   ```bash
   openssl x509 -in ~/Blechakte-Signatur/blechakte-zertifikat.pem -noout -fingerprint -sha256 | cut -d= -f2 > docs/signatur-sha256.txt
   ```

3. `docs/signatur-sha256.txt` über einen Pull Request nach `main` bringen. Der Fingerabdruck kommt außerdem in den Eintrag im Passwortmanager und mit dem ersten signierten Release in die README; in die Release-Beschreibung schreibt ihn das Skript.

## Schritt 3: Sichern, bevor irgendetwas anderes passiert

Regel: drei Kopien, auf zwei verschiedenen Medien, eine davon außer Haus. Der Weg über die Kopie außer Haus muss auch dann funktionieren, wenn PC und Passwortmanager gleichzeitig weg sind.

| Ort | Schlüsseldatei | Passwort |
|---|---|---|
| Eigener PC | ja | nein |
| Passwortmanager, zum Beispiel Vaultwarden oder Bitwarden | ja, als Anhang | ja |
| USB-Stick außer Haus | ja | nein |
| Papier im verschlossenen Umschlag, außer Haus und nicht beim Stick | nein | ja |

Stick und Umschlag nützen einzeln niemandem etwas. Ein Schließfach reicht als gemeinsamer Ort für beide.

1. **Passwortmanager:** `blechakte-release.jks` als Anhang an den Eintrag aus Schritt 1 hängen, dazu Alias und Fingerabdruck in die Notizen. Der Zugang braucht ein starkes Hauptpasswort und Zwei-Faktor-Anmeldung. Den Eintrag nicht in einer geteilten Sammlung ablegen. Danach den Anhang wieder herunterladen, mit `cmp` gegen das Original vergleichen und den Download löschen.
2. **Selbst betriebener Server:** Bei Vaultwarden liegen Anhänge nicht in der Datenbank, sondern im Ordner `attachments/`. Das Server-Backup muss beides enthalten und darf nicht nur auf demselben Server liegen.
3. **USB-Stick und Papier:** Die Datei auf den Stick kopieren, ihn auswerfen und wieder einstecken. Dann mit dem Pfad zur Datei auf dem Stick prüfen und das Passwort dabei vom Papier abtippen:

   ```bash
   keytool -list -alias blechakte -keystore /pfad/zum/stick/blechakte-release.jks
   ```

   Das Passwort muss passen und der Fingerabdruck mit `docs/signatur-sha256.txt` übereinstimmen.

Zum Schluss den Verlauf der Zwischenablage leeren, denn darin kann das Passwort stehen bleiben. Einmal im Jahr Stick und Papier erneut prüfen.

Nicht als Sicherung geeignet: E-Mail, Messenger, unverschlüsselte Cloud-Ordner, das Git-Repository (auch nicht privat), Screenshots, Chats mit KI-Assistenten.

## Schritt 4: Dem Release-Skript den Schlüssel zeigen

Nach einem frischen Klon fehlen `local.properties` (Pfad zum Android SDK) und `keystore.properties`, beide sind nicht in Git. Im Projektordner eine Datei `keystore.properties` anlegen. Sie enthält nur den Pfad, **kein Passwort**, und steht in `.gitignore`:

```bash
printf 'storeFile=%s\nkeyAlias=blechakte\n' "$HOME/Blechakte-Signatur/blechakte-release.jks" > keystore.properties
```

Gradle baut damit eine unsignierte Release-APK. Erst `apksigner` signiert sie und fragt dabei nach dem Passwort. Das Passwort steht so in keiner Datei, keiner Umgebungsvariable und nicht im Gradle-Prozess. Steht doch eines in `keystore.properties`, bricht das Skript ab.

## Schritt 5: Erstes signiertes Release

1. Version und Notizen vorbereiten wie in [RELEASE.md](RELEASE.md) beschrieben.
2. Im eigenen Terminal den Testlauf starten, zum Beispiel für `v0.8.0-beta`, und das Passwort eingeben:

   ```bash
   DRY_RUN=1 scripts/release-lokal.sh v0.8.0-beta
   ```

   Die fertigen APKs liegen danach in `app/build/testlauf/`. Es müssen zwei sein: `blechakte-<Tag>.apk` (Release) und `blechakte-<Tag>-debug.apk`, dazu die Zuordnungsdatei `blechakte-<Tag>-mapping.txt.gz` für Fehlerberichte.
3. Die Release-APK auf einem Handy installieren und einmal durchklicken. Sie installiert sich **neben** der Debug-App, weil sie eine andere App-ID hat.
4. Den echten Lauf ohne `DRY_RUN=1` starten. Er baut und signiert neu, vergleicht den Fingerabdruck und legt erst danach Tag und Release an.
5. Auf der Release-Seite prüfen, ob unter „Installation“ der richtige Fingerabdruck steht.

Meldet das Skript „Signieren fehlgeschlagen“, ist das Passwort oder der Alias falsch. Es wurde dann noch nichts veröffentlicht, einfach neu starten. Nach jedem signierten Lauf den Verlauf der Zwischenablage leeren.

## Schritt 6: Von der Testversion umziehen

Debug-App (`de.blechakte.debug`) und Release-App (`de.blechakte`) sind zwei getrennte Apps. Daten wechseln so:

1. In der Debug-App: **Export und Backup → Backup speichern** (mit Passwort empfohlen).
2. Release-App installieren und öffnen: **Export und Backup → Backup auswählen**, das Backup wiederherstellen.
3. Prüfen: Fahrzeuge, Einträge, Belege, Termine.
4. Was nicht im Backup ist und neu eingerichtet werden muss: Tankerkönig-Schlüssel (Einstellungen), Standort- und Benachrichtigungserlaubnis, das Widget auf dem Startbildschirm.
5. Erst danach die Debug-App deinstallieren.

## Signieren mit GitHub Actions (nicht eingerichtet)

Der Workflow `.github/workflows/release.yml` könnte die Release-APK ebenfalls signieren. Dafür müssten Schlüssel und Passwort als Secrets bei GitHub liegen (`BLECHAKTE_KEYSTORE_BASE64`, `BLECHAKTE_KEYSTORE_PASSWORD`, `BLECHAKTE_KEY_ALIAS`, `BLECHAKTE_KEY_PASSWORD`). Wer Schreibrechte am Repository oder Zugriff auf das GitHub-Konto bekommt, könnte sie dann auslesen. Deshalb wird lokal signiert. Ohne diese Secrets baut der Workflow nur die Debug-APK.

## Notfälle

**Passwort vergessen oder Datei verloren, keine Sicherung:** Bestehende Release-Installationen lassen sich nicht mehr aktualisieren. Es bleibt nur eine neue App-ID mit neuem Schlüssel; alle Nutzer ziehen per Backup um (wie Schritt 6). Genau dafür ist Schritt 3 da.

**Verdacht, dass der Schlüssel in fremde Hände geraten ist** (Datei versehentlich veröffentlicht, PC kompromittiert):

1. Keine weiteren Releases mit diesem Schlüssel veröffentlichen.
2. Den Rechner und den GitHub-Zugang absichern (Passwörter ändern, Sitzungen und Tokens prüfen).
3. Einen neuen Schlüssel erzeugen (Schritte 1 bis 3) und mit `apksigner rotate` eine Schlüsselfolge („Lineage“) vom alten zum neuen Schlüssel anlegen. Updates mit dem neuen Schlüssel werden dann von bestehenden Installationen angenommen. Das setzt voraus, dass der alte Schlüssel noch vorhanden ist, und ist der Grund, warum die App mit Signaturschema v3 signiert wird.
4. In der nächsten Release-Beschreibung offen darauf hinweisen und den neuen Fingerabdruck nennen.

## Checkliste

- [ ] Passwort im Passwortmanager erzeugt
- [ ] Schlüssel außerhalb des Projektordners erzeugt (`CN=Blechakte`, RSA 4096, 30000 Tage)
- [ ] SHA-256-Fingerabdruck in `docs/signatur-sha256.txt` und im Passwortmanager
- [ ] Anhang im Passwortmanager und Stick mit dem Passwort vom Papier geprüft
- [ ] Stick und Umschlag außer Haus, getrennt oder im Schließfach
- [ ] `keystore.properties` angelegt, nur mit Pfad und Alias
- [ ] Zwei-Faktor-Anmeldung bei GitHub und im Passwortmanager aktiv
- [ ] Erstes signiertes Release gebaut, Fingerabdruck verglichen
- [ ] Fingerabdruck in README und INSTALLATION.md übernommen
