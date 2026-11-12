# Release-Signatur einrichten

Diese Anleitung beschreibt, wie der Signaturschlüssel für die Release-Version von Blechakte (`de.blechakte`) entsteht, wo er sicher aufbewahrt wird und wie GitHub damit die Release-APK baut. Sie ist für Windows mit PowerShell geschrieben; unter macOS und Linux gelten dieselben Schritte mit den dort üblichen Befehlen.

> **Kurz gesagt:** Einen Schlüssel einmal auf dem eigenen PC erzeugen, sofort dreifach sichern, als GitHub-Secret hinterlegen und danach nie wieder anfassen. Schlüssel und Passwort bekommt niemand, auch kein Mitwirkender und kein KI-Assistent.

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
| Passwort | zufällig, mindestens 24 Zeichen, aus dem Passwortmanager | wird nie getippt, nur kopiert |
| Ort der Erzeugung | der eigene PC | nicht auf fremden Rechnern, Cloud-VMs oder Online-Generatoren |

## Schritt 1: Schlüssel erzeugen

1. Im Passwortmanager einen neuen Eintrag „Blechakte Signaturschlüssel“ anlegen und ein zufälliges Passwort mit mindestens 24 Zeichen erzeugen lassen. Noch nichts anderes eintragen.
2. Einen Ordner **außerhalb** des Projektordners anlegen, zum Beispiel `C:\Users\<Name>\Blechakte-Signatur`.
3. `keytool` kommt mit jedem JDK. Mit Android Studio liegt es unter `C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe`. PowerShell öffnen und ausführen:

   ```powershell
   $keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
   $ordner  = "$HOME\Blechakte-Signatur"
   New-Item -ItemType Directory -Force $ordner | Out-Null
   & $keytool -genkeypair -v -storetype PKCS12 -keystore "$ordner\blechakte-release.jks" `
       -alias blechakte -keyalg RSA -keysize 4096 -validity 30000 -dname "CN=Blechakte"
   ```

4. `keytool` fragt zweimal nach dem Passwort. Es aus dem Passwortmanager einfügen. Das Passwort steht bewusst nicht im Befehl, damit es nicht im PowerShell-Verlauf landet.

## Schritt 2: Fingerabdruck notieren

```powershell
& $keytool -list -v -keystore "$ordner\blechakte-release.jks" -alias blechakte
```

Die Zeile `SHA256:` ist der Fingerabdruck des Zertifikats. Er ist öffentlich und kein Geheimnis: Er kommt in den Passwortmanager-Eintrag, in die README und in jede Release-Beschreibung (das erledigt der Release-Workflow). Damit kann jeder prüfen, ob eine APK wirklich von dir stammt.

## Schritt 3: Sichern, bevor irgendetwas anderes passiert

Regel: drei Kopien, auf zwei verschiedenen Medien, eine davon außer Haus.

1. **Passwortmanager:** die Datei `blechakte-release.jks` als Anhang an den Eintrag aus Schritt 1, dazu Alias `blechakte` und den SHA-256-Fingerabdruck. Der Passwortmanager braucht ein starkes Hauptpasswort und Zwei-Faktor-Anmeldung.
2. **Verschlüsselter USB-Stick** zu Hause, zum Beispiel mit BitLocker To Go: nur die Datei, das Passwort **nicht** auf denselben Stick.
3. **Außer Haus:** ein zweiter verschlüsselter Stick bei einer Vertrauensperson oder im Schließfach, oder ein zweiter, getrennter Tresor im Passwortmanager.

Die Sicherung einmal ausprobieren: die Datei aus der Sicherung in einen leeren Ordner kopieren und Schritt 2 damit ausführen. Das Passwort muss passen und der Fingerabdruck übereinstimmen. Danach die Testkopie löschen.

Nicht als Sicherung geeignet: E-Mail, Messenger, unverschlüsselte Cloud-Ordner, das Git-Repository (auch nicht privat), Screenshots, Chats mit KI-Assistenten.

## Schritt 4: Secrets bei GitHub hinterlegen

Der Release-Workflow (`.github/workflows/release.yml`) baut die signierte APK nur, wenn diese vier Secrets existieren. Ohne sie entsteht wie bisher nur die Debug-APK.

1. Die Schlüsseldatei als Base64 direkt in die Zwischenablage kopieren (es entsteht keine Datei):

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$ordner\blechakte-release.jks")) | Set-Clipboard
   ```

2. Auf GitHub: Repository **Settings → Secrets and variables → Actions → New repository secret**. Vier Secrets anlegen:

   | Name | Wert |
   |---|---|
   | `BLECHAKTE_KEYSTORE_BASE64` | Inhalt der Zwischenablage aus Schritt 1 |
   | `BLECHAKTE_KEYSTORE_PASSWORD` | das Passwort aus dem Passwortmanager |
   | `BLECHAKTE_KEY_ALIAS` | `blechakte` |
   | `BLECHAKTE_KEY_PASSWORD` | dasselbe Passwort (bei PKCS12 identisch) |

3. Die Zwischenablage leeren: `Set-Clipboard -Value $null`. Falls der Windows-Zwischenablageverlauf an ist (Win + V), den Eintrag dort ebenfalls löschen.

Was dabei zu beachten ist:

- Secrets sind nach dem Speichern nicht mehr lesbar, auch nicht für dich. Die Sicherung aus Schritt 3 bleibt die einzige Quelle.
- Workflows aus Forks bekommen keine Secrets. Wer aber **Schreibrechte** am Repository hat, kann einen Workflow ändern und die Secrets auslesen. Schreibrechte deshalb nur an Personen geben, denen du den Schlüssel auch persönlich geben würdest, und Änderungen an `.github/workflows/` in Pull Requests genau ansehen.
- Das GitHub-Konto braucht Zwei-Faktor-Anmeldung.
- Später, wenn weitere Personen mitarbeiten: die Secrets in eine GitHub-Umgebung („Environment“) `release` verschieben, die nur für Tags `v*` freigegeben ist.

## Schritt 5: Erstes signiertes Release

1. `versionName` (und `versionCode`) in `app/build.gradle.kts` erhöhen, committen, pushen.
2. Wie gewohnt ein annotiertes Tag anlegen und pushen (siehe Kopf von `release.yml`).
3. Im fertigen Release prüfen:
   - Es gibt zwei APKs: `blechakte-vX.Y.Z.apk` (Release) und `blechakte-vX.Y.Z-debug.apk`.
   - Unter „Installation“ steht der Fingerabdruck, und er stimmt mit dem aus Schritt 2 überein.
4. Die Release-APK auf einem Handy installieren und einmal durchklicken. Sie installiert sich **neben** der Debug-App, weil sie eine andere App-ID hat.

Schlägt der Schritt „Signatur der Release-APK prüfen“ fehl, ist meist ein Secret falsch (Passwort, Alias oder Base64 mit Zeilenumbrüchen). Secret neu anlegen, Tag löschen und neu pushen.

## Schritt 6: Von der Testversion umziehen

Debug-App (`de.blechakte.debug`) und Release-App (`de.blechakte`) sind zwei getrennte Apps. Daten wechseln so:

1. In der Debug-App: **Export und Backup → Backup speichern** (mit Passwort empfohlen).
2. Release-App installieren und öffnen: **Export und Backup → Backup auswählen**, das Backup wiederherstellen.
3. Prüfen: Fahrzeuge, Einträge, Belege, Termine.
4. Was nicht im Backup ist und neu eingerichtet werden muss: Tankerkönig-Schlüssel (Einstellungen), Standort- und Benachrichtigungserlaubnis, das Widget auf dem Startbildschirm.
5. Erst danach die Debug-App deinstallieren.

## Lokal signieren (nur bei Bedarf)

Normalerweise baut GitHub die Release-APK. Wer lokal signieren will, legt im Projektordner eine Datei `keystore.properties` an. Sie steht in `.gitignore` und wird nie eingecheckt:

```properties
storeFile=C:/Users/<Name>/Blechakte-Signatur/blechakte-release.jks
storePassword=<Passwort>
keyAlias=blechakte
keyPassword=<Passwort>
```

Vorher prüfen, dass Git sie ignoriert: `git check-ignore -v keystore.properties` muss eine Zeile ausgeben. Dann `./gradlew assembleRelease`. Die Datei nach Gebrauch löschen.

## Notfälle

**Passwort vergessen oder Datei verloren, keine Sicherung:** Bestehende Release-Installationen lassen sich nicht mehr aktualisieren. Es bleibt nur eine neue App-ID mit neuem Schlüssel; alle Nutzer ziehen per Backup um (wie Schritt 6). Genau dafür ist Schritt 3 da.

**Verdacht, dass der Schlüssel in fremde Hände geraten ist** (Secret versehentlich veröffentlicht, PC kompromittiert):

1. Sofort die vier Secrets bei GitHub löschen.
2. Den GitHub-Zugang absichern (Passwort ändern, Sitzungen und Tokens prüfen).
3. Einen neuen Schlüssel erzeugen (Schritte 1 bis 3) und mit `apksigner rotate` eine Schlüsselfolge („Lineage“) vom alten zum neuen Schlüssel anlegen. Updates mit dem neuen Schlüssel werden dann von bestehenden Installationen angenommen. Das setzt voraus, dass der alte Schlüssel noch vorhanden ist, und ist der Grund, warum die App mit Signaturschema v3 signiert wird.
4. In der nächsten Release-Beschreibung offen darauf hinweisen und den neuen Fingerabdruck nennen.

## Checkliste

- [ ] Passwort im Passwortmanager erzeugt
- [ ] Schlüssel außerhalb des Projektordners erzeugt (`CN=Blechakte`, RSA 4096, 30000 Tage)
- [ ] SHA-256-Fingerabdruck notiert
- [ ] Drei Sicherungen angelegt, eine außer Haus, Wiederherstellung einmal geprüft
- [ ] Vier Secrets bei GitHub angelegt, Zwischenablage geleert
- [ ] Zwei-Faktor-Anmeldung bei GitHub und im Passwortmanager aktiv
- [ ] Erstes signiertes Release gebaut, Fingerabdruck verglichen
- [ ] Fingerabdruck in die README übernommen
