# Administrative Benutzerverwaltung

Vertragsentwurf für die gemeinsame Abstimmung von Backend (#17) und Angular (#21). Alle Aufrufe erfordern ein gültiges Zugriffstoken, ein aktives Anwendungskonto und die PostgreSQL-Berechtigung `benutzer.verwalten`. Die Pfadvariable `{id}` bezeichnet die interne UUID des Anwendungskontos.

| Methode und Pfad | JSON-Anfrage | Erfolg |
| --- | --- | --- |
| `GET /api/v1/benutzer` | – | `200 OK` mit einem Array. Jeder Eintrag enthält `id`, `kennung`, `email`, `aktiv`, `mitarbeiterId` und `rollen` als Array von Rollenbezeichnern. Ein leeres Ergebnis ist `[]`. |
| `POST /api/v1/benutzer` | `kennung`, `email` und `mitarbeiterId` (UUID), alle erforderlich | `201 Created` mit `{"id":"<UUID>"}`. Das neue Konto erhält die Rolle `MITARBEITER`. |
| `PATCH /api/v1/benutzer/{id}` | `{"email":"neu@example.test"}` | `204 No Content` |
| `PATCH /api/v1/benutzer/{id}/status` | `{"aktiv":false}` oder `{"aktiv":true}` | `204 No Content` |

Die Benutzeranlage verwendet vor der Integration von Modul B ausschließlich vereinbarte Entwicklungsmitarbeiter. Persönliche Zugangsdaten werden über Keycloak eingerichtet.

| HTTP-Status | Fall |
| --- | --- |
| 400 | Ein Pflichtfeld fehlt oder ein Feldwert ist ungültig. |
| 401 | Das Zugriffstoken fehlt, ist ungültig oder abgelaufen. |
| 403 | Das Anwendungskonto fehlt, ist deaktiviert oder besitzt die Verwaltungsberechtigung nicht. |
| 404 | Beim Bearbeiten oder Ändern des Status existiert die angegebene Benutzer-ID nicht. |
| 409 | Die Benutzerkennung oder Mitarbeiterzuordnung ist bereits vergeben, oder die beantragte Deaktivierung betrifft ein Administratorkonto. Die Sperre für Administratorkonten gilt bis zur Umsetzung von US-03. |

Bei HTTP 401 lautet der Code `ANMELDUNG_ERFORDERLICH`, bei HTTP 403 `ZUGRIFF_VERWEIGERT`. Fehlerantworten enthalten `code` (maschinenlesbare Kennung), `message` (Meldung für die Oberfläche) und `status` (numerischer HTTP-Status). Vor der Frontend-Anbindung sind die konkreten Fehlercodes sowie die Feldnamen `rollen` und `id` in der Anlageantwort mit dem Frontend abzustimmen.

## Benutzeranlage lokal prüfen

Für den lokalen Backend-Start im Verzeichnis `backend` den Befehl `./gradlew startLocal` ausführen. Infrastruktur, Identity-Client und Testkonten werden dabei automatisch eingerichtet. Die freien Testmitarbeiter für die Anlage sind `6ed50520-94db-418c-b26e-6a6323025095` und `ffc537c6-4571-4760-b68c-04ea459278e4`. Die Standardkonfiguration gibt keine Mitarbeiter-IDs frei. Die Rechte des aufrufenden Administrators stammen aus PostgreSQL.

Beispiel für den JSON-Body von `POST /api/v1/benutzer`:

```json
{
  "kennung": "beispiel",
  "email": "beispiel@example.test",
  "mitarbeiterId": "6ed50520-94db-418c-b26e-6a6323025095"
}
```

Mit der ID aus der Antwort `201 Created` lässt sich das neue aktive Konto in der Benutzerliste wiederfinden. Es hat die Anfangsrolle `MITARBEITER`. Das persönliche Passwort wird anschließend in Keycloak eingerichtet.

| Fehler bei der Anlage | HTTP | Code |
| --- | --- | --- |
| Fehlerhafter JSON-Body, ungültige UUID oder ungültige Eingabefelder | 400 | `EINGABE_UNGUELTIG` |
| Mitarbeiter-ID ist für die Entwicklung nicht freigegeben | 400 | `MITARBEITER_UNBEKANNT` |
| Kennung, E-Mail oder Mitarbeiterzuordnung bereits belegt | 409 | `KENNUNG_VERGEBEN`, `EMAIL_VERGEBEN` oder `MITARBEITER_ZUGEORDNET` |
| Keycloak meldet einen nicht näher bestimmten Konflikt | 409 | `IDENTITAETSKONFLIKT` |
| Keycloak bestätigt die Anlage nicht | 502 | `IDENTITAETSANBIETER_FEHLER` |
| Datenbankoperation fehlgeschlagen | 500 | `DATENBANKFEHLER` |
| Unklarer Datenbank-Commit oder fehlgeschlagene Kompensation | 500 | `ABGLEICH_ERFORDERLICH` |

### Abgleich nach einem Teilfehler

Die Datenbank erzwingt eindeutige Kennungen und Mitarbeiterzuordnungen auch bei gleichzeitigen Anfragen. Scheitert die Speicherung an einer Integritätsbedingung, löscht der Service die gerade von Keycloak zurückgegebene Identität. Bei unklarem Commit-Ergebnis erhält er die Identität für den Abgleich. Das Backend protokolliert dann die interne Benutzer-ID und die Keycloak-ID. Vor einem erneuten Versuch beide IDs in PostgreSQL und Keycloak vergleichen. Bei übereinstimmender Zuordnung das vorhandene Konto prüfen. Eine verwaiste Identität erst nach bestätigtem Fehlen der Zuordnung bereinigen.

Bei einem Timeout während der Identitätsanlage kann Keycloak den Benutzer bereits angelegt haben. Der Service wiederholt den Aufruf nicht. Vor einem neuen Versuch die angefragte Kennung in Keycloak prüfen und eine vorhandene Keycloak-ID mit PostgreSQL abgleichen.

Im lokalen Integrationstest mit isoliertem Keycloak 26.8.2 und PostgreSQL 16 lieferte die Anlage `201`. Die gespeicherte Keycloak-ID stimmte mit der neu angelegten Identität überein. Die Benutzerliste enthielt das aktive Konto mit der angeforderten Mitarbeiter-ID und ausschließlich der Rolle `MITARBEITER`. Der wiederholte POST lieferte `409 KENNUNG_VERGEBEN`.

## E-Mail-Adresse ändern

Ein aktiver Administrator sendet `PATCH /api/v1/benutzer/{id}` mit der internen Benutzer-ID und zum Beispiel `{"email":"neu@example.test"}`. Auch die Adresse eines deaktivierten Zielkontos lässt sich bearbeiten. Eine erfolgreiche Antwort ist `204 No Content`. Die neue Adresse ist danach in der Benutzerliste und in Keycloak sichtbar. Die IDs, Benutzerkennung, Rollen und der Kontostatus bleiben erhalten.

| Fall | HTTP | Code |
| --- | --- | --- |
| Ungültige ID oder E-Mail, fehlender oder ungültiger Body | 400 | `EINGABE_UNGUELTIG` |
| Unbekannte interne Benutzer-ID | 404 | `BENUTZER_NICHT_GEFUNDEN` |
| Die E-Mail ist laut Keycloak bereits vergeben | 409 | `EMAIL_VERGEBEN` |
| Keycloak bestätigt die Änderung nicht | 502 | `IDENTITAETSANBIETER_FEHLER` |
| Nach der Bestätigung aus Keycloak schlägt der PostgreSQL-Commit fehl | 500 | `ABGLEICH_ERFORDERLICH` |

PostgreSQL sperrt die betroffene Kontozeile während der Änderung. Nach einer Ablehnung durch Keycloak wird die lokale Transaktion zurückgerollt. Bei einem Timeout kann die Adresse in Keycloak bereits geändert sein. Bei einem fehlgeschlagenen Commit kann der Datenbankstand unklar sein. In beiden Fällen anhand der protokollierten internen ID und Keycloak-ID zuerst die aktuellen Adressen in beiden Systemen vergleichen. Nach Klärung der gewünschten Adresse diese bei Bedarf per PATCH erneut setzen und beide Systeme prüfen.

Der lokale Integrationstest mit Keycloak und PostgreSQL bestätigte die neue E-Mail-Adresse in beiden Systemen nach `204`. Ein gezielt ausgelöster Fehler beim PostgreSQL-Commit lieferte `500 ABGLEICH_ERFORDERLICH`. Nach Prüfung der abweichenden Adressen führte ein erneuter PATCH beide Systeme auf die gewünschte Adresse zusammen.

## Kontostatus ändern

Ein aktiver Administrator setzt den gewünschten Zustand über `PATCH /api/v1/benutzer/{id}/status`. Das Feld `aktiv` ist erforderlich und akzeptiert die JSON-Werte `true` und `false`. Bei `204 No Content` haben PostgreSQL und Keycloak die Änderung bestätigt. Das Konto bleibt mit seinen Rollen und seiner Mitarbeiterzuordnung in der Benutzerliste sichtbar.

Ein ungültiger Wert liefert `400 EINGABE_UNGUELTIG`, eine unbekannte interne ID `404 BENUTZER_NICHT_GEFUNDEN`. Der Versuch, ein Konto mit der Rolle `ADMINISTRATION` zu deaktivieren, liefert vorläufig `409 ADMIN_DEAKTIVIERUNG_GESPERRT`. Das gilt auch für Konten mit mehreren Rollen.

Gleichzeitige Statuswechsel desselben Kontos werden über die PostgreSQL-Kontozeile serialisiert. Bestätigt Keycloak die Deaktivierung nicht, antwortet die API mit `502 IDENTITAETSANBIETER_FEHLER` und übernimmt die lokale Sperre. Ein zuvor ausgestelltes JWT erhält beim nächsten geschützten Aufruf `403`. Schlägt die Aktivierung eines gesperrten Kontos fehl, bleibt es lokal gesperrt. Scheitert die Datenbanktransaktion nach dem Aufruf von Keycloak, fordert `500 ABGLEICH_ERFORDERLICH` einen Abgleich an.

Für den Abgleich den lokalen Status und den Keycloak-Status anhand der protokollierten IDs vergleichen. Danach den fachlich gewünschten Status per PATCH erneut setzen. Auch bei bereits passendem lokalem Status synchronisiert der Endpunkt Keycloak erneut. Eine fehlgeschlagene Deaktivierung wird mit `aktiv: false` nachgeholt.

Im lokalen Test mit Keycloak und PostgreSQL lieferte die Deaktivierung eines Mitarbeiters `204`. Sein vorhandenes JWT erhielt danach `403`, eine neue Anmeldung wurde abgewiesen. Die Reaktivierung lieferte `204`, danach funktionierten sowohl der API-Zugriff als auch eine neue Anmeldung. Der Deaktivierungsversuch beim Administrator lieferte `409`.


## Spätere Audit-Anbindung

Modul G übernimmt die dauerhafte Audit-Protokollierung in Ticket #25. Vorgesehen sind die erfolgreiche Anlage, die E-Mail-Änderung und die Änderung des Kontostatus. Der BenutzerService ist der gemeinsame Integrationspunkt für diese Operationen. Eine Erfolgsmeldung für das Audit setzt sowohl die Bestätigung durch Keycloak als auch den erfolgreichen PostgreSQL-Commit voraus. Technische Abgleichfehler sind im Abschnitt zur jeweiligen Operation beschrieben. Die Anbindung an die Audit-Schreibschnittstelle ist offen.
