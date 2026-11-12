# Tankstelle und Preis mit Tankerkönig

Mit einem eigenen, kostenlosen Schlüssel von Tankerkönig schlägt Blechakte beim Tanken die nächste Tankstelle und den aktuellen Preis vor. Die Funktion ist **freiwillig**: Ohne Schlüssel fragt die App nichts bei Tankerkönig ab, und im Tankformular gibt es keinen Suchknopf. Den Namen tippt man dann selbst; die App schlägt dabei Tankstellen aus früheren Tankungen vor und übernimmt Name und Adresse. Die Adresse lässt sich außerdem über den Standort-Knopf im Adressfeld eintragen.

Die Preise stammen von der Markttransparenzstelle für Kraftstoffe (MTS-K) und werden von Tankerkönig unter der Lizenz CC BY 4.0 bereitgestellt.

## 1. Schlüssel anfordern

1. Die Projektseite https://creativecommons.tankerkoenig.de öffnen. In der App führt **Einstellungen → Schlüssel kostenlos anfordern** dorthin.
2. Dem Link zur Registrierung folgen (`onboarding.tankerkoenig.de`) und das Formular ausfüllen. Der Schlüssel kommt per E-Mail.
3. Der Schlüssel sieht so aus: `xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx`.

Hinweise von Tankerkönig:

- Ab und zu ist die Registrierung wegen Wartung geschlossen (Stand November 2026: „Wegen Wartungsarbeiten sind momentan keine Registrierungen möglich“). Dann später noch einmal versuchen.
- Schlüssel vergessen: Auf der Projektseite gibt es „API-Key vergessen“; der Schlüssel kommt dann erneut per E-Mail.
- **Keinen zweiten Schlüssel beantragen**, ohne vorher Tankerkönig zu fragen.
- Der Schlüssel ist persönlich: nicht in Foren, auf GitHub, in Issues oder Screenshots veröffentlichen.

## 2. Schlüssel eintragen

| 1. Zahnrad oben rechts auf der Startseite | 2. Schlüssel einfügen, „Speichern und prüfen“ | 3. Mit Schlüssel beim Tanken: „Tankstelle und Preis suchen“ |
| --- | --- | --- |
| ![Startseite](screenshots/20_tk_startseite.png) | ![Einstellungen](screenshots/21_tk_einstellungen.png) | ![Tankformular](screenshots/22_tk_tankformular.png) |

1. Auf der Startseite oben rechts das **Zahnrad** antippen.
2. Unter **Tankstellensuche (optional)** den Schlüssel in das Feld **API-Schlüssel** einfügen (am besten aus der E-Mail kopieren, nicht abtippen).
3. **Speichern und prüfen** antippen. Die App fragt einmal Tankstellen in einem festen Testgebiet ab (Berlin-Mitte, nicht dein Standort). Erscheint „Schlüssel funktioniert“, ist alles eingerichtet.

Zum Entfernen das Feld leeren und erneut **Speichern und prüfen** antippen.

Der Schlüssel liegt nur in den Einstellungen dieses Geräts. Er ist **nicht Teil von Backups**; nach einer Wiederherstellung oder auf einem neuen Handy wird er neu eingetragen.

## 3. Beim Tanken

- In einer neuen Tankung **Tankstelle und Preis suchen** antippen. Beim ersten Mal fragt Android nach der Standortfreigabe; „Nur während der Nutzung der App“ genügt.
- Liegt genau eine Tankstelle näher als 150 m, wird sie mit Name, Adresse und Preis eingetragen. Sonst erscheint eine Liste der Tankstellen im Umkreis von 1 km.
- Bei Benzinern lässt sich zwischen Super E5 und Super E10 wechseln; die App merkt sich die Wahl je Fahrzeug. Diesel-Fahrzeuge bekommen den Dieselpreis.
- Sind Schlüssel und Standortfreigabe vorhanden, sucht die App beim Öffnen einer neuen Tankung von selbst einmal. Das lässt sich in den Einstellungen mit **Beim Öffnen einer Tankung automatisch suchen** abschalten; dann sucht die App nur noch, wenn du den Knopf antippst.
- Der Preis bleibt änderbar. Unter dem Feld steht, von wann er ist („Preise: Tankerkönig / MTS-K (CC BY 4.0), Stand HH:mm“).

## Was dabei übertragen wird

An Tankerkönig gehen bei jeder Suche nur der aktuelle Standort (auf etwa 1 m gerundet), der Suchradius und dein Schlüssel. Fahrzeuge, Einträge und Belege bleiben auf dem Gerät. Gleiche Abfragen werden 5 Minuten zwischengespeichert. Abgefragt wird nie im Hintergrund.

## Wenn es nicht klappt

| Meldung | Bedeutung und Abhilfe |
| --- | --- |
| Für aktuelle Preise einen Tankerkönig-Schlüssel in den Einstellungen hinterlegen | Noch kein Schlüssel eingetragen, siehe Schritt 2. |
| Tankerkönig hat die Anfrage abgelehnt (Key existiert nicht oder ist deaktiviert) | Schlüssel falsch kopiert (Leerzeichen, fehlende Zeichen) oder von Tankerkönig gesperrt. Neu aus der E-Mail kopieren; hilft das nicht, Tankerkönig kontaktieren. |
| Keine Verbindung zu Tankerkönig | Kein Internet, oder Tankerkönig ist gerade nicht erreichbar. Später erneut versuchen. |
| Antwort von Tankerkönig nicht lesbar | Tankerkönig hat etwas Unerwartetes geschickt. Bitte als Fehler im Repository melden (ohne Schlüssel). |
| Ohne Standortfreigabe kann keine Tankstelle gesucht werden | Standortfreigabe wurde abgelehnt. In den Android-Einstellungen unter **Apps → Blechakte → Berechtigungen → Standort** erlauben. |
| Standort ist am Gerät ausgeschaltet | Standort in den Schnelleinstellungen einschalten. |
| Kein Standort gefunden – bitte erneut versuchen | Kein GPS- oder Netzwerkstandort, etwa in einer Tiefgarage. Draußen erneut versuchen oder von Hand eintragen. |
| Keine Tankstelle im Umkreis von 1 km gefunden | Keine meldepflichtige Tankstelle in der Nähe, oder der Standort ist ungenau. Von Hand eintragen. |

## Regeln von Tankerkönig, die die App einhält

- Abfragen nur auf Veranlassung des Nutzers, keine regelmäßigen Abfragen im Hintergrund.
- Suchradius höchstens 25 km (die App nutzt 1 km).
- Die kostenlose Schnittstelle ist auf etwa eine Abfrage pro Minute ausgelegt; der 5-Minuten-Zwischenspeicher verhindert doppelte Abfragen.
- Namensnennung: In der App steht bei jedem abgerufenen Preis „Tankerkönig / MTS-K (CC BY 4.0)“.

Die aktuellen Bedingungen stehen auf https://creativecommons.tankerkoenig.de.
