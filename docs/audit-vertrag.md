# Audit-Schreibvertrag für Modul A

## Architektur und Daten

Modul G bietet `audit.domain.AuditSchreibschnittstelle.protokolliere(AuditEreignis): Unit` an. Grundlage sind die Abschnitte 5, 6.1.1, 7 und 8.2.3 des Architekturentwurfs vom Doku-Repository, insbesondere die Entität `Protokolleintrag` und die Tabelle `protokolleintrag`.

Ein Ereignis enthält die interne `benutzerId` des Akteurs, `aktion`, `objekttyp`, `objektId` und optionale Alt-/Neuwerte als `Map<String, String>`. Modul G erzeugt die UUID und den Zeitpunkt über `Zeitquelle.jetzt()`. Die Zeitquelle aus dem Architekturentwurf ist unter `zeit.domain` definiert. In der Anwendung liefert `Systemzeit` die Systemzeit als `Instant`.

Migration V4 legt `protokolleintrag` mit `protokolleintrag_id`, `zeitpunkt` als TIMESTAMPTZ, Fremdschlüssel `benutzer_id`, `aktion`, `objekttyp`, `objekt_id` und JSONB-Spalten `altwerte`/`neuwerte` an. Die reguläre Schnittstelle bietet ausschließlich das Anlegen. Ein PostgreSQL-Trigger verweigert UPDATE und DELETE, Hibernate behandelt die Entität als unveränderlich.

## Aktionscodes und Werte

Für Modul A bezeichnet `objekttyp=BENUTZER` mit `objektId` die UUID des betroffenen Kontos.

| Aktion | Fachliche Werte |
| --- | --- |
| BENUTZER_ANGELEGT | Neue Kennung, E-Mail, Status, Mitarbeiter-ID und Anfangsrolle |
| BENUTZER_EMAIL_GEAENDERT | Alte und neue E-Mail |
| BENUTZER_AKTIVIERT | Alter und neuer Aktivstatus |
| BENUTZER_DEAKTIVIERT | Alter und neuer Aktivstatus |
| ROLLE_ZUGEWIESEN | Alte und neue Rollenbezeichner |
| ROLLE_ENTZOGEN | Alte und neue Rollenbezeichner |
| IDENTITAETSSTATUS_ABGLEICH_FEHLGESCHLAGEN | Alter lokaler Aktivstatus sowie neuer lokaler und gewünschter Status |
| KEYCLOAK_STATUS_ABGLEICH_FEHLGESCHLAGEN | Historischer Aktionscode für vorhandene Audit-Einträge |

Die Rollenoperationen verwenden die festgelegten Codes bei ihrer Implementierung in #26. Das Schema kann später durch weitere Fachmodule ergänzt werden. Für die aktuellen Codes erzwingt der Ereigniskonstruktor die angegebenen Feldnamen. Passwörter, Tokens und Client-Secrets gehören nicht in Audit-Ereignisse. E-Mail-Adressen und Kennungen sind die fachlichen Änderungsdaten.

## Akteur und Transaktionen

Modul A bestimmt den Akteur anhand des JWT-Subjects aus dem Spring-Security-Kontext und des aktiven PostgreSQL-Kontos. Eine vom Client übermittelte Akteur-ID wird nicht verwendet. Controller geben weiterhin ausschließlich die bisherigen REST-DTOs aus.

Die Schreibschnittstelle verlangt eine bestehende Transaktion (`MANDATORY`). Benutzeranlage, E-Mail-Änderung und bestätigte Statusänderungen speichern die fachliche Änderung und das Audit-Ereignis gemeinsam in der PostgreSQL-Transaktion. Der Audit-Adapter erzwingt das Schreiben vor dem Commit, sodass ein Auditfehler die gesamte lokale Änderung zurückrollt. Kontoänderungen sperren zunächst die betroffene Benutzerzeile. Dadurch stammen die Altwerte aus dem vor dieser Änderung gültigen Stand.

Aufrufe an Supabase Auth laufen außerhalb der lokalen PostgreSQL-Transaktion. Der Kompensations- und Abgleichablauf aus #17 bleibt erforderlich. Bei fehlgeschlagener E-Mail-Änderung oder Aktivierung entsteht kein Erfolgseintrag. Die Warn- und Fehlerlogs enthalten die interne Benutzer-ID und die Supabase-ID für den Abgleich. Bestätigt Supabase eine Deaktivierung nicht, speichert das Backend die lokale Sperre zusammen mit `IDENTITAETSSTATUS_ABGLEICH_FEHLGESCHLAGEN`. Die API meldet anschließend den Fehler. Ein Auditfehler rollt die lokale Änderung zurück. Das Backend fordert bei Bedarf einen Abgleich an.

## Prüfung

Die PostgreSQL-Integrationstests prüfen vollständige Speicherung mit fester Zeitquelle, Alt-/Neuwerte, Fremdschlüssel, gemeinsamen Commit und Rollback sowie die Verweigerung von Änderungen und Löschungen. Die Verwaltungs-API-Tests prüfen den Akteur aus dem Token, Erfolgseinträge und das Ausbleiben von Erfolgseinträgen bei Fehlern von Supabase Auth. Die Tests laufen mit `cd backend && ./gradlew clean build`.
