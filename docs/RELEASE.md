# Release veröffentlichen

Ein Release besteht aus einem annotierten Tag wie `v0.9.0-beta` und einem GitHub-Release mit der APK. Es gibt zwei Wege.

## Vorbereiten (beide Wege)

1. In `app/build.gradle.kts` `versionCode` um 1 erhöhen und `versionName` setzen, zum Beispiel `0.9.0-beta` oder `1.0.0`. Der Tag ist genau `v` + `versionName`, samt Zusatz. Tags mit Bindestrich werden Vorabversionen. Am Zusatz erkennt auch die App, dass sie eine Vorabversion ist.
2. Die Notizen in `docs/releases/<Tag>.md` schreiben: erste Zeile Titel („Beta 0.9“), dann eine Leerzeile und die Notizen in Markdown.
3. Beides über einen Pull Request nach `main` bringen.

Der Update-Hinweis der App liest die Releases auf GitHub: Er wertet nur veröffentlichte Releases (keine Entwürfe) aus, deren Tag eine Versionsnummer ist (`v1.2.3` oder `v1.2.3-alpha`), und nutzt den Release-Titel als Namen. Die Testversion meldet auch Vorabversionen, die Release-Version nur, solange sie selbst eine Vorabversion ist. Eine stabile Version meldet nur Releases ohne Bindestrich im Tag.

## Weg 1: lokal bauen (ohne GitHub Actions)

Voraussetzungen: JDK 17 oder neuer, Android SDK (`ANDROID_HOME` oder `sdk.dir` in `local.properties`), die GitHub-CLI `gh` (angemeldet mit `gh auth login`) und als `git config user.email` die Noreply-Adresse von GitHub, weil sie öffentlich im Tag steht.

```bash
git switch main && git pull
DRY_RUN=1 scripts/release-lokal.sh v0.9.0-beta
scripts/release-lokal.sh v0.9.0-beta
```

Der Testlauf baut und prüft alles, legt aber weder Tag noch Release an. Der echte Lauf führt die Tests aus, baut die Debug-APK, legt den Tag an, pusht ihn und erstellt das Release. Liegt `keystore.properties` im Projektordner ([SIGNATUR.md](SIGNATUR.md)), baut er zusätzlich die signierte Release-APK und fragt dabei nach dem Passwort des Schlüssels. Diese Läufe startet deshalb der Schlüsselinhaber selbst in seinem Terminal, ohne die Ausgabe umzuleiten. Der Fingerabdruck muss zu `docs/signatur-sha256.txt` passen, sonst bricht das Skript vor dem Tag ab.

Das Skript bricht ab, wenn GitHub Actions eingeschaltet sind: Der Release-Workflow würde nach dem Tag-Push die hochgeladene APK durch seine eigene ersetzen.

Die Debug-APK ist mit dem Debug-Schlüssel des eigenen Rechners signiert (`~/.android/debug.keystore`). Spätere lokale Builds vom selben Rechner lassen sich darüber installieren; über eine Version von GitHub Actions oder einem anderen Rechner nicht. Dann helfen Backup, Deinstallieren, Installieren und Wiederherstellen.

## Weg 2: GitHub Actions

Voraussetzung: Actions sind unter Settings → Actions → General erlaubt.

```bash
git tag -a v0.9.0-beta --cleanup=verbatim -F docs/releases/v0.9.0-beta.md
git push origin v0.9.0-beta
```

Der Workflow `.github/workflows/release.yml` prüft Tag und `versionName`, führt die Tests aus, baut die Debug-APK und legt das Release an. Eine signierte Release-APK entsteht so nicht, weil der Schlüssel nicht bei GitHub liegt; dafür ist Weg 1 da. Tags einzeln pushen: Bei mehr als drei Tags in einem Push startet GitHub keinen Workflow.

## Fehlerberichte auswerten

Klassen und Funktionen in einem Bericht sind direkt lesbar. Die Zeilennummern der Release-Version verschiebt die Optimierung; `retrace` aus dem Android SDK rechnet sie mit der Zuordnungsdatei **derselben Version** zurück:

```bash
gh release download v0.9.0-beta -p '*-mapping.txt.gz' && gunzip blechakte-v0.9.0-beta-mapping.txt.gz
~/Android/Sdk/cmdline-tools/latest/bin/retrace blechakte-v0.9.0-beta-mapping.txt bericht.txt
```

`bericht.txt` ist der kopierte Text aus der App. Berichte der Testversion brauchen das nicht.
