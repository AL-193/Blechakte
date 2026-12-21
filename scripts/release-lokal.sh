#!/usr/bin/env bash
# Baut ein Release von Blechakte auf dem eigenen Rechner und lädt es zu GitHub hoch, ohne GitHub Actions.
#
# Aufruf in einem aktuellen Klon, auf main:   scripts/release-lokal.sh v0.6.0-alpha
# Testlauf (baut, legt aber nichts an):        DRY_RUN=1 scripts/release-lokal.sh v0.6.0-alpha
#
# Voraussetzungen: JDK 17 oder neuer, Android SDK (ANDROID_HOME oder sdk.dir in local.properties),
# git mit Noreply-Adresse als user.email, GitHub-CLI "gh" (gh auth login).
# Titel und Notizen stehen in docs/releases/<Tag>.md: erste Zeile Titel, danach die Notizen.
# Liegt keystore.properties im Projektordner (docs/SIGNATUR.md), entsteht zusätzlich die signierte Release-APK.
# Darin steht nur der Pfad zum Schlüssel; nach dem Passwort fragt apksigner beim Signieren. Der Fingerabdruck
# des Schlüssels muss zu docs/signatur-sha256.txt passen, damit nie eine APK mit falschem Schlüssel erscheint.
# Mehr dazu in docs/RELEASE.md.
set -euo pipefail

TAG=${1:?"Tag fehlt, zum Beispiel: scripts/release-lokal.sh v0.6.0-alpha"}
DRY_RUN=${DRY_RUN:-0}
# Erster Commit nach der Bereinigung der Historie; fehlt er, ist das ein alter Klon.
CLEAN_BASE=bb64c392e431dbcd62d5b560d179a7ccaa976462

schritt() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }
ok()      { printf '    \033[32mOK\033[0m  %s\n' "$*"; }
warn()    { printf '    \033[33mHINWEIS\033[0m  %s\n' "$*"; }
fehler()  { printf '    \033[31mFEHLER\033[0m  %s\n' "$*" >&2; exit 1; }
nur_test_weiter() { if [ "$DRY_RUN" = 1 ]; then warn "$* (Testlauf: weiter)"; else fehler "$*"; fi; }

TOP=$(git rev-parse --show-toplevel 2>/dev/null) || fehler "Kein Git-Klon. Das Skript im Ordner eines Klons von Blechakte starten: git clone https://github.com/AL-193/Blechakte.git && cd Blechakte && scripts/release-lokal.sh $TAG"
cd "$TOP"
NOTES_SRC="docs/releases/$TAG.md"

schritt "Voraussetzungen"
command -v gh >/dev/null || fehler "gh fehlt (https://cli.github.com)"
gh auth status >/dev/null 2>&1 || nur_test_weiter "gh ist nicht angemeldet: gh auth login"
REPO=$(git remote get-url origin | sed -E 's#(\.git)?$##; s#^.*github\.com[:/]##')
[ -f "$NOTES_SRC" ] || fehler "$NOTES_SRC fehlt"
JAVA_MAJOR=$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)
[ "${JAVA_MAJOR:-0}" -ge 17 ] || fehler "JDK 17 oder neuer nötig (gefunden: ${JAVA_MAJOR:-keins})"
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)}}
[ -n "$SDK" ] && [ -d "$SDK" ] || fehler "Android SDK nicht gefunden: ANDROID_HOME setzen oder sdk.dir in local.properties"
ok "Repository $REPO, JDK $JAVA_MAJOR, SDK $SDK"

schritt "Stand prüfen"
git merge-base --is-ancestor "$CLEAN_BASE" HEAD 2>/dev/null || fehler "Alter Klon mit der Historie vor der Bereinigung. Bitte neu klonen."
[ "$(git branch --show-current)" = main ] || nur_test_weiter "Nicht auf main"
[ -z "$(git status --porcelain)" ] || nur_test_weiter "Es gibt nicht eingecheckte Änderungen"
git fetch -q origin main --tags
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || nur_test_weiter "main ist nicht auf dem Stand von origin/main (git pull)"
git rev-parse -q --verify "refs/tags/$TAG" >/dev/null && fehler "Tag $TAG gibt es schon"
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
# Genau gleich, auch der Zusatz: Eine Beta mit versionName ohne „-beta“ bekäme keinen Hinweis auf die nächste Version.
[ "${TAG#v}" = "$VERSION" ] || fehler "Tag $TAG passt nicht zu versionName $VERSION"
ok "main aktuell, versionName $VERSION passt zu $TAG"

EMAIL=$(git config user.email || true)
case "$EMAIL" in
  *@users.noreply.github.com) ok "Tag wird angelegt als $(git config user.name) <$EMAIL>" ;;
  *) nur_test_weiter "git user.email ist keine Noreply-Adresse ('$EMAIL'). Sie stünde öffentlich im Tag." ;;
esac

ACTIONS=$(gh api "repos/$REPO/actions/permissions" --jq .enabled 2>/dev/null || echo unbekannt)
case "$ACTIONS" in
  false) ok "GitHub Actions sind aus, das Release kommt nur von hier" ;;
  true) nur_test_weiter "GitHub Actions sind an: Der Release-Workflow würde nach dem Tag-Push die APK durch seine eigene ersetzen. Entweder nur den Tag pushen und den Workflow bauen lassen, oder Actions vorher ausschalten." ;;
  *) nur_test_weiter "Konnte nicht prüfen, ob GitHub Actions an sind" ;;
esac

SIGN=0
FINGERPRINT_FILE=docs/signatur-sha256.txt
EXPECTED=
[ -f "$FINGERPRINT_FILE" ] && EXPECTED=$(tr -d ':[:space:]' < "$FINGERPRINT_FILE" | tr 'A-F' 'a-f')
if [ -f keystore.properties ]; then
  git check-ignore -q keystore.properties || fehler "keystore.properties wird von Git nicht ignoriert"
  if grep -qiE '^[[:space:]]*(store|key)Password' keystore.properties; then
    fehler "In keystore.properties steht ein Passwort. Die Zeile löschen; das Passwort wird beim Signieren abgefragt."
  fi
  KEYSTORE=$(sed -n 's/^storeFile=//p' keystore.properties | head -1)
  KEY_ALIAS=$(sed -n 's/^keyAlias=//p' keystore.properties | head -1)
  [ -n "$KEYSTORE" ] && [ -f "$KEYSTORE" ] || fehler "Schlüsseldatei nicht gefunden: '${KEYSTORE:-storeFile fehlt in keystore.properties}'"
  case "$(realpath "$KEYSTORE")" in "$(realpath "$TOP")"/*) fehler "Die Schlüsseldatei liegt im Projektordner. Bitte außerhalb ablegen." ;; esac
  [ "$(stat -c %a "$KEYSTORE")" = 600 ] || warn "Die Schlüsseldatei ist für andere lesbar: chmod 600 '$KEYSTORE'"
  [ -n "$EXPECTED" ] || nur_test_weiter "$FINGERPRINT_FILE fehlt: Fingerabdruck des Schlüssels dort eintragen und einchecken"
  # Ohne Terminal an der Ausgabe könnte Java die Passworteingabe nicht verbergen.
  if [ -t 0 ] && [ ! -t 1 ]; then fehler "Bitte die Ausgabe nicht umleiten, sonst wäre das Passwort bei der Eingabe sichtbar."; fi
  SIGN=1; ok "Schlüssel gefunden: signierte Release-APK wird mitgebaut, das Passwort wird später abgefragt"
elif [ -n "$EXPECTED" ]; then
  nur_test_weiter "keystore.properties fehlt, das Release bekäme keine signierte APK"
else
  warn "Keine keystore.properties: nur die Debug-APK"
fi

schritt "Tests und APKs bauen"
TASKS="testDebugUnitTest assembleDebug"
[ "$SIGN" = 1 ] && TASKS="$TASKS assembleRelease"
# Ohne die Signatur-Variablen: Gradle baut die Release-APK unsigniert, signiert wird unten mit apksigner.
env -u BLECHAKTE_KEYSTORE_FILE -u BLECHAKTE_KEYSTORE_PASSWORD -u BLECHAKTE_KEY_ALIAS -u BLECHAKTE_KEY_PASSWORD \
  ./gradlew $TASKS --console=plain < /dev/null

OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
cp app/build/outputs/apk/debug/app-debug.apk "$OUT/blechakte-$TAG-debug.apk"
FILES=("$OUT/blechakte-$TAG-debug.apk")
APKSIGNER="$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)apksigner"
if [ "$SIGN" = 1 ]; then
  schritt "Release-APK signieren"
  # Das Passwort liest apksigner selbst ein; es steht in keiner Datei, Variable oder Befehlszeile.
  "$APKSIGNER" sign --ks "$KEYSTORE" --ks-key-alias "${KEY_ALIAS:-blechakte}" --v3-signing-enabled true --v4-signing-enabled false \
    --out "$OUT/blechakte-$TAG.apk" app/build/outputs/apk/release/app-release-unsigned.apk \
    || fehler "Signieren fehlgeschlagen (falsches Passwort oder falscher Alias?). Es wurde nichts veröffentlicht."
  "$APKSIGNER" verify --print-certs "$OUT/blechakte-$TAG.apk" > "$OUT/signer.txt"
  FINGERPRINT=$(sed -n 's/.*certificate SHA-256 digest: //p' "$OUT/signer.txt" | head -1)
  [ -n "$FINGERPRINT" ] || fehler "Release-APK ist nicht signiert"
  if [ "$FINGERPRINT" = "$EXPECTED" ]; then
    ok "Signiert, Fingerabdruck stimmt mit $FINGERPRINT_FILE überein"
  else
    nur_test_weiter "Fingerabdruck $FINGERPRINT passt nicht zu $FINGERPRINT_FILE (${EXPECTED:-fehlt})"
  fi
  # Damit rechnet retrace die Zeilennummern in Fehlerberichten dieser Version zurück.
  MAPPING=app/build/outputs/mapping/release/mapping.txt
  [ -s "$MAPPING" ] || fehler "Zuordnungsdatei $MAPPING fehlt"
  gzip -9nc "$MAPPING" > "$OUT/blechakte-$TAG-mapping.txt.gz"
  FILES=("$OUT/blechakte-$TAG.apk" "${FILES[@]}" "$OUT/blechakte-$TAG-mapping.txt.gz")
fi
ok "Gebaut: $(for f in "${FILES[@]}"; do basename "$f"; done | paste -sd ' ')"

TITLE=$(head -1 "$NOTES_SRC")
{
  tail -n +2 "$NOTES_SRC" | sed '/./,$!d'
  echo
  echo "## Installation"
  echo
  if [ "$SIGN" = 1 ]; then
    echo "\`blechakte-$TAG.apk\` aufs Handy laden und installieren (Installation aus unbekannten Quellen erlauben). Benötigt Android 10 oder neuer; die Google Play-Dienste werden für den Dokumentenscanner empfohlen."
    echo
    echo "Signaturzertifikat (SHA-256): \`$FINGERPRINT\`"
    echo
    echo "\`blechakte-$TAG-debug.apk\` ist die Testversion (\`de.blechakte.debug\`). Sie ist eine eigene App; Daten wechseln über Backup und Wiederherstellung. \`blechakte-$TAG-mapping.txt.gz\` wird nicht installiert; sie dient nur zum Auswerten von Fehlerberichten."
  else
    echo "\`blechakte-$TAG-debug.apk\` aufs Handy laden und installieren (Installation aus unbekannten Quellen erlauben). Benötigt Android 10 oder neuer; die Google Play-Dienste werden für den Dokumentenscanner empfohlen."
    echo
    echo "Es ist eine Debug-Version (\`de.blechakte.debug\`), solange keine Release-Signatur eingerichtet ist. Android installiert ein Update nur über eine Version mit demselben Signaturschlüssel. Meldet das Handy beim Installieren einen Konflikt, vorher ein Backup anlegen, die alte App deinstallieren, die neue installieren und das Backup wiederherstellen."
  fi
} > "$OUT/notes.md"

if [ "$DRY_RUN" = 1 ]; then
  schritt "Testlauf beendet: kein Tag, kein Release"
  if [ "$SIGN" = 1 ]; then
    mkdir -p app/build/testlauf && cp "${FILES[@]}" app/build/testlauf/
    echo "    APKs zum Ausprobieren: app/build/testlauf/"
  fi
  echo "    Titel: $TITLE"
  echo "    Notizen: $(wc -l < "$OUT/notes.md") Zeilen"
  exit 0
fi

schritt "Tag anlegen und pushen"
git tag -a "$TAG" --cleanup=verbatim -F "$NOTES_SRC"
git push -q origin "$TAG"
ok "Tag $TAG gepusht"

schritt "Release anlegen"
PRE=(); case "$TAG" in *-*) PRE=(--prerelease);; esac
gh release create "$TAG" "${FILES[@]}" -R "$REPO" --verify-tag --title "$TITLE" --notes-file "$OUT/notes.md" "${PRE[@]}"
ok "Fertig: https://github.com/$REPO/releases/tag/$TAG"
