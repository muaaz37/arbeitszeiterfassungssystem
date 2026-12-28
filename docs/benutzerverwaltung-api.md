# Administrative Benutzerverwaltung

Vertragsentwurf für die gemeinsame Abstimmung von Backend (#17) und Angular (#21). Alle Aufrufe erfordern ein gültiges Zugriffstoken, ein aktives Anwendungskonto und die PostgreSQL-Berechtigung `benutzer.verwalten`. Die Pfadvariable `{id}` bezeichnet die interne UUID des Anwendungskontos.

| Methode und Pfad | JSON-Anfrage | Erfolg |
| --- | --- | --- |
| `GET /api/v1/benutzer` | – | `200 OK` mit einem Array. Jeder Eintrag enthält `id`, `kennung`, `email`, `aktiv`, `mitarbeiterId` und `rollen` als Array von Rollenbezeichnern. Ein leeres Ergebnis ist `[]`. |
| `POST /api/v1/benutzer` | `kennung`, `email` und `mitarbeiterId` (UUID), alle erforderlich | `201 Created` mit `id` und `einladungVersendet`. Das neue Konto erhält die Rolle `MITARBEITER`. |
| `POST /api/v1/benutzer/{id}/einladung` | – | `204 No Content` bei erfolgreichem Versand |
| `PATCH /api/v1/benutzer/{id}` | `{"email":"neu@example.test"}` | `204 No Content` |
| `PATCH /api/v1/benutzer/{id}/status` | `{"aktiv":false}` oder `{"aktiv":true}` | `204 No Content` |

Die Benutzeranlage verwendet vor der Integration von Modul B ausschließlich vereinbarte Entwicklungsmitarbeiter. Die Kennung darf kein `@` enthalten. Neue Benutzer setzen ihr erstes Passwort in Angular über den Supabase-Einladungslink.

| HTTP-Status | Fall |
| --- | --- |
| 400 | Ein Pflichtfeld fehlt oder ein Feldwert ist ungültig. |
| 401 | Das Zugriffstoken fehlt, ist ungültig oder abgelaufen. |
| 403 | Das Anwendungskonto fehlt, ist deaktiviert oder besitzt die Verwaltungsberechtigung nicht. |
| 404 | Beim Bearbeiten, Ändern des Status oder erneuten Einladen existiert die angegebene Benutzer-ID nicht. |
| 409 | Die Benutzerkennung oder Mitarbeiterzuordnung ist bereits vergeben, oder die beantragte Deaktivierung betrifft ein Administratorkonto. Die Sperre für Administratorkonten gilt bis zur Umsetzung von US-03. |

Bei HTTP 401 lautet der Code `ANMELDUNG_ERFORDERLICH`, bei HTTP 403 `ZUGRIFF_VERWEIGERT`. Fehlerantworten enthalten `code` (maschinenlesbare Kennung), `message` (Meldung für die Oberfläche) und `status` (numerischer HTTP-Status).

## Benutzeranlage lokal prüfen

Richte die lokalen Testkonten einmal wie in der [README](../README.md#lokale-konfiguration) beschrieben ein. Starte die Anwendung im Ordner `backend` mit `./gradlew startLocal`. Die lokal freigegebenen Entwicklungsmitarbeiter stehen in `application-lokal.properties`. Die Rechte des aufrufenden Administrators stammen aus PostgreSQL.

Beispiel für den JSON-Body von `POST /api/v1/benutzer`:

```json
{
  "kennung": "beispiel",
  "email": "beispiel@example.test",
  "mitarbeiterId": "6ed50520-94db-418c-b26e-6a6323025095"
}
```

Mit der ID aus der Antwort `201 Created` lässt sich das neue aktive Konto in der Benutzerliste wiederfinden. Es hat die Anfangsrolle `MITARBEITER`. Bei `einladungVersendet: false` wurde das Konto angelegt und der Versand blieb unbestätigt. Der Administrator kann die Einladung über `POST /api/v1/benutzer/{id}/einladung` erneut senden.

| Fehler bei der Anlage | HTTP | Code |
| --- | --- | --- |
| Fehlerhafter JSON-Body, ungültige UUID oder ungültige Eingabefelder | 400 | `EINGABE_UNGUELTIG` |
| Mitarbeiter-ID ist für die Entwicklung nicht freigegeben | 400 | `MITARBEITER_UNBEKANNT` |
| Kennung, E-Mail oder Mitarbeiterzuordnung bereits belegt | 409 | `KENNUNG_VERGEBEN`, `EMAIL_VERGEBEN` oder `MITARBEITER_ZUGEORDNET` |
| Supabase meldet einen nicht näher bestimmten Konflikt | 409 | `IDENTITAETSKONFLIKT` |
| Supabase bestätigt die Anlage nicht | 502 | `IDENTITAETSANBIETER_FEHLER` |
| Datenbankoperation fehlgeschlagen | 500 | `DATENBANKFEHLER` |
| Unklarer Datenbank-Commit oder fehlgeschlagene Kompensation | 500 | `ABGLEICH_ERFORDERLICH` |

### Einladung und erstes Passwort

Der Einladungslink öffnet `/konto/erstes-passwort`. Lokal kannst du die Nachricht in Mailpit öffnen. Bei einem deaktivierten oder anderweitig nicht einladbaren Konto liefert der erneute Versand `409 EINLADUNG_NICHT_MOEGLICH`. Ein Mailversandfehler liefert `502 EINLADUNGSVERSAND_FEHLGESCHLAGEN`.

### Abgleich nach einem Teilfehler

Die Datenbank erzwingt eindeutige Kennungen und Mitarbeiterzuordnungen auch bei gleichzeitigen Anfragen. Scheitert die Speicherung an einer Integritätsbedingung, löscht der Service die gerade von Supabase zurückgegebene Identität. Bei unklarem Commit-Ergebnis erhält er die Identität für den Abgleich. Das Backend protokolliert dann die interne Benutzer-ID und die Supabase-ID. Vergleiche vor einem erneuten Versuch die `supabase_user_id` des Anwendungskontos mit der Identität in Supabase Auth. Bei übereinstimmender Zuordnung das vorhandene Konto prüfen. Eine verwaiste Identität erst nach bestätigtem Fehlen der Zuordnung bereinigen.

Bei einem Timeout während der Identitätsanlage kann Supabase den Benutzer bereits angelegt haben. Der Service wiederholt den Aufruf nicht. Prüfe vor einem neuen Versuch die E-Mail-Adresse in Supabase Auth und gleiche eine vorhandene Supabase-ID mit der Anwendungsdatenbank ab.

## E-Mail-Adresse ändern

Ein aktiver Administrator sendet `PATCH /api/v1/benutzer/{id}` mit der internen Benutzer-ID und zum Beispiel `{"email":"neu@example.test"}`. Auch die Adresse eines deaktivierten Zielkontos lässt sich bearbeiten. Eine erfolgreiche Antwort ist `204 No Content`. Die neue Adresse ist danach in der Benutzerliste und in Supabase sichtbar. Die IDs, Benutzerkennung, Rollen und der Kontostatus bleiben erhalten.

| Fall | HTTP | Code |
| --- | --- | --- |
| Ungültige ID oder E-Mail, fehlender oder ungültiger Body | 400 | `EINGABE_UNGUELTIG` |
| Unbekannte interne Benutzer-ID | 404 | `BENUTZER_NICHT_GEFUNDEN` |
| Die E-Mail ist laut Supabase bereits vergeben | 409 | `EMAIL_VERGEBEN` |
| Supabase bestätigt die Änderung nicht | 502 | `IDENTITAETSANBIETER_FEHLER` |
| Nach der Bestätigung aus Supabase schlägt der PostgreSQL-Commit fehl | 500 | `ABGLEICH_ERFORDERLICH` |

PostgreSQL sperrt die betroffene Kontozeile während der Änderung. Nach einer Ablehnung durch Supabase wird die lokale Transaktion zurückgerollt. Bei einem Timeout kann die Adresse in Supabase bereits geändert sein. Bei einem fehlgeschlagenen Commit kann der Datenbankstand unklar sein. In beiden Fällen anhand der protokollierten internen ID und Supabase-ID zuerst die aktuellen Adressen in beiden Systemen vergleichen. Nach Klärung der gewünschten Adresse diese bei Bedarf per PATCH erneut setzen und beide Systeme prüfen.

## Kontostatus ändern

Ein aktiver Administrator setzt den gewünschten Zustand über `PATCH /api/v1/benutzer/{id}/status`. Das Feld `aktiv` ist erforderlich und akzeptiert die JSON-Werte `true` und `false`. Bei `204 No Content` haben PostgreSQL und Supabase die Änderung bestätigt. Das Konto bleibt mit seinen Rollen und seiner Mitarbeiterzuordnung in der Benutzerliste sichtbar.

Ein ungültiger Wert liefert `400 EINGABE_UNGUELTIG`, eine unbekannte interne ID `404 BENUTZER_NICHT_GEFUNDEN`. Der Versuch, ein Konto mit der Rolle `ADMINISTRATION` zu deaktivieren, liefert vorläufig `409 ADMIN_DEAKTIVIERUNG_GESPERRT`. Das gilt auch für Konten mit mehreren Rollen.

Gleichzeitige Statuswechsel desselben Kontos werden über die PostgreSQL-Kontozeile serialisiert. Wenn Supabase die Deaktivierung nicht bestätigt, speichert das Backend die lokale Sperre und meldet anschließend den Fehler. Nach erfolgreichem Commit der lokalen Sperre führt ein zuvor ausgestelltes JWT beim nächsten geschützten Aufruf zu `403`. Schlägt die Aktivierung eines gesperrten Kontos fehl, bleibt es lokal gesperrt. Scheitert die Datenbanktransaktion nach dem Aufruf von Supabase, fordert `500 ABGLEICH_ERFORDERLICH` einen Abgleich an.

Für den Abgleich den lokalen Status und den Supabase-Status anhand der protokollierten IDs vergleichen. Danach den fachlich gewünschten Status per PATCH erneut setzen. Auch bei bereits passendem lokalem Status synchronisiert der Endpunkt Supabase erneut. Eine fehlgeschlagene Deaktivierung wird mit `aktiv: false` nachgeholt.

## Audit-Anbindung

Benutzeranlage, E-Mail-Änderung und Statusänderung verwenden die Audit-Schreibschnittstelle von Modul G. Die lokale fachliche Änderung und ihr Audit-Eintrag werden in derselben PostgreSQL-Transaktion gespeichert. Ein Auditfehler verhindert den Commit. Für einen fehlgeschlagenen Deaktivierungsabgleich wird ein eigenes Fehlerereignis gespeichert. Der Vertrag, die Aktionscodes und die Behandlung systemübergreifender Teilfehler stehen in [audit-vertrag.md](audit-vertrag.md).
