# Mitmachen

Schön, dass du helfen willst. Blechakte ist ein kleines Projekt in der Freizeit, eine Antwort kann ein paar Tage dauern.

## Fehler melden

Als [Issue](https://github.com/AL-193/Blechakte/issues/new/choose), das Formular fragt alles Nötige ab. In der App gibt es dafür **Zahnrad → Fehler melden → Kopieren**: Der Bericht enthält App-Version, Handy, Android-Version und den letzten Absturz, keine Fahrzeugdaten.

Du möchtest einfach mittesten? Hier steht, was es auszuprobieren gibt: [Blechakte testen](docs/TESTEN.md).

**Issues sind öffentlich.** Bitte keine echten Belege, Kennzeichen, Policen, Backups oder API-Schlüssel hochladen und Screenshots vorher schwärzen. Wird ein Beleg falsch gelesen, reicht der betroffene Text mit erfundenen Namen und Nummern.

## Ideen

Auch als Issue. Beschreibe zuerst, welches Problem du hast, und dann erst die Lösung. Was geplant ist und was bewusst nicht, steht in [Konzept](docs/KONZEPT.md) und [Entscheidungen](docs/ENTSCHEIDUNGEN.md).

## Code beitragen

1. Größere Änderungen bitte vorher in einem Issue absprechen.
2. Branch von `main` anlegen, Änderung mit Test schreiben.
3. Alles prüfen: `./gradlew testDebugUnitTest assembleDebug`
4. Pull Request öffnen und kurz beschreiben, was sich ändert und wie du es geprüft hast.

Darauf kommt es an:

- **Sprache:** Oberfläche, Kommentare und Doku auf Deutsch, Bezeichner im Code auf Englisch.
- **Daten sind heilig:** Eine Änderung am Datenbankschema braucht eine Migration mit Test. Alte Backups müssen sich weiter einspielen lassen ([Backup-Format](docs/BACKUP-FORMAT.md)).
- **Datensparsam:** Keine neuen Verbindungen ins Netz ohne Absprache. Jede steht in der README unter „Was die App ins Netz schickt“.
- **Wenig Abhängigkeiten:** Neue Bibliotheken nur, wenn es ohne deutlich schlechter geht.
- **Testdaten:** nur erfundene Namen, Kennzeichen und Nummern.

Tipp: Commits tragen deine E-Mail-Adresse öffentlich. GitHub bietet dafür unter **Settings → Emails** eine Noreply-Adresse an.

Mit einem Beitrag stimmst du zu, dass er unter der [MIT-Lizenz](LICENSE) steht.
