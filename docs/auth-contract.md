# Identitäts- und Berechtigungsvertrag

Entwurf für Issue #6 zur gemeinsamen Prüfung.

## Lokale Dienstadressen

| Dienst | Adresse | Verwendung |
| --- | --- | --- |
| Angular | `http://localhost:4200» | Einstieg in die Webanwendung |
| Spring Boot | `http://localhost:8080» | REST-API |
| Supabase-Gateway | `http://localhost:8000» | Supabase Auth und Studio |
| Supabase PostgreSQL | `jdbc:postgresql://127.0.0.1:5434/postgres?currentSchema=arbeitszeiterfassung» | JDBC-Verbindung des lokal gestarteten Backends |

Für den Serverbetrieb sieht das Pflichtenheft (AT-W-03-2, S. 61) die Bereitstellung mit Docker Compose vor. Der Browser erreicht Frontend, API und die öffentlichen Supabase-Auth-Endpunkte über den HTTPS-Reverse-Proxy. PostgreSQL ist für den Zugriff aus dem internen Netz vorgesehen (Architekturentwurf, Abschnitt 9.2).

## Lokale JWT-Konfiguration

| Einstellung | Wert |
| --- | --- |
| Issuer | `http://localhost:8000/auth/v1» |
| JWKS | `http://localhost:8000/auth/v1/.well-known/jwks.json» |
| Signaturalgorithmus | `ES256» |
| Audience | `authenticated» |

Spring Security prüft Signatur, Issuer, Audience und Gültigkeit. Ein Zugriffstoken benötigt eine Ablaufzeit, UUIDs für `sub» und `session_id», die Sitzungsrolle `authenticated» und den Wert `false» für `is_anonymous».

## Anmeldung

Angular bietet das gemeinsame Feld **E-Mail-Adresse oder Kennung** an. Eine Eingabe mit `@» verwendet die direkte Passwortanmeldung bei Supabase Auth. Eine Kennung verwendet `POST /api/v1/auth/login» mit `kennung» und `passwort».

Beim Login mit Kennung ermittelt Spring Boot intern das Anwendungskonto. Supabase prüft das Passwort. Das Backend prüft anschließend, dass das Zugriffstoken zur Supabase-ID des Kontos gehört. Bei Erfolg liefert der Endpunkt `accessToken» und `refreshToken». Angular übernimmt damit die Supabase-Sitzung und verwendet das Zugriffstoken bei geschützten API-Aufrufen als Bearer-Token.

Die Passwortänderung erfolgt in Angular über Supabase Auth. Der lokale Rücksprung für die Passwortwiederherstellung ist `http://localhost:4200/passwort-zuruecksetzen».

## Abmeldung

**Abmelden** beendet die lokale Supabase-Sitzung. Angular kehrt zur Anmeldeseite zurück.

**Abnahmekriterium (AT-B-01-4).** Wird `/dashboard» nach der Abmeldung erneut aufgerufen, fordert die Anwendung eine neue Anmeldung an.

## Identität des angemeldeten Benutzers

`GET /api/v1/auth/me» liefert `subject» aus dem geprüften `sub» und `username» aus der gespeicherten Benutzerkennung. Ein fehlendes oder ungültiges Token führt zu `401». Ein gültiges Token ohne aktives Anwendungskonto führt zu `403».

## Zuordnung von Identität, Benutzerkonto und Mitarbeiter

| Kennung | Zuständigkeit | Verwendung |
| --- | --- | --- |
| `sub» | Supabase Auth | UUID der Supabase-Identität. Das Backend sucht das Konto über `benutzer.supabase_user_id». |
| `benutzer_id» | Modul A – Benutzer und Rollen | Interne UUID des Anwendungskontos für Kontostatus, Rollen und Audit. |
| `mitarbeiter_id» | Modul B – Personal und Abteilungen | UUID des zugeordneten Mitarbeiters. Modul A speichert den Verweis in `benutzer.mitarbeiter_id». |

Jedes Anwendungskonto gehört zu genau einem Mitarbeiter. Ein Mitarbeiter kann bereits vor der Kontoanlage existieren und höchstens einem Anwendungskonto zugeordnet sein. Grundlage sind das Datenmodell und die Integritätsbedingungen in Kapitel 7 des Architekturentwurfs.

## Fachliche Anwendungsrollen

Modul A verwaltet die Rollenzuordnungen in PostgreSQL. Für die vier vordefinierten Rollen verwenden Backend und API die Bezeichner aus der Tabelle. Angular kann die fachlichen Namen als Beschriftung anzeigen.

| Fachlicher Name | Technischer Bezeichner | Zuständigkeit gemäß Architekturentwurf |
| --- | --- | --- |
| Mitarbeiter | `MITARBEITER` | Zugriff auf die für den Mitarbeiter freigegebenen eigenen Daten und Funktionen. |
| Vorgesetzter | `VORGESETZTER` | Zusätzliche Befugnisse für die zugeordneten Abteilungen. |
| Personalverwaltung | `PERSONALVERWALTUNG` | Zugriff auf die für die Personalverwaltung freigegebenen Personal- und Verwaltungsfunktionen. |
| Administration | `ADMINISTRATION` | Verwaltung von Benutzern und Rollen sowie exklusiver Lesezugriff auf Audit-Protokolle. |

Ein Benutzer kann mehrere Rollen besitzen. Die Berechtigungen ergeben sich aus den aktuell zugewiesenen Rollen. Der zuständige Fachdienst prüft zusätzlich, ob der Zugriff auf den konkreten Mitarbeiter oder die konkrete Abteilung zulässig ist.

### Technische Berechtigungsbezeichner

Die folgenden Bezeichner bilden die Muss-Funktionen aus den Rollendiagrammen im Architekturentwurf (Anhang A) ab. Die Berechtigungen beschreiben erlaubte Aktionen. Für jede Aktion prüft der zuständige Fachdienst zusätzlich den Zugriff auf das konkrete Objekt.

| Zugewiesene Rolle | Berechtigungen |
| --- | --- |
| `MITARBEITER` | `stammdaten.eigene.lesen`, `urlaub.eigen.beantragen`, `urlaub.eigen.lesen`, `urlaub.eigen.stornieren`, `arbeitszeit.eigene.erfassen`, `pause.eigene.erfassen`, `arbeitszeit.eigene.lesen`, `krankmeldung.eigene.erfassen`, `dienstplan.eigen.veroeffentlicht.lesen`, `kennzahlen.eigene.lesen`, `benachrichtigung.eigene.lesen` |
| `VORGESETZTER` | `urlaub.abteilung.entscheiden`, `stammdaten.abteilung.lesen`, `abwesenheit.abteilung.lesen`, `schicht.abteilung.zuweisen`, `dienstplan.abteilung.bearbeiten`, `dienstplan.abteilung.veroeffentlichen`, `kennzahlen.abteilung.lesen`, `arbeitszeit.abteilung.korrigieren` |
| `PERSONALVERWALTUNG` | `stammdaten.verwalten`, `abteilung.verwalten`, `arbeitszeitregel.verwalten`, `urlaubsanspruch.verwalten`, `feiertag.verwalten`, `abwesenheit.personal.verwalten`, `arbeitszeit.personal.korrigieren`, `schichtvorlage.verwalten`, `schicht.personal.zuweisen`, `dienstplan.personal.bearbeiten`, `dienstplan.personal.veroeffentlichen`, `urlaub.personal.entscheiden`, `kennzahlen.personal.lesen` |
| `ADMINISTRATION` | `benutzer.verwalten`, `rollen.zuweisen_entziehen`, `audit.lesen` |

Spring Security prüft für `/api/v1/benutzer` und dessen Unterpfade bei jedem Aufruf die Berechtigung `benutzer.verwalten` anhand der aktuellen Rollenzuordnungen in PostgreSQL. Nur aktive Konten erhalten Berechtigungen. Jede zugewiesene Rolle trägt ihre eigenen Rechte zur Gesamtmenge bei. Unbekannte Rollen tragen keine Rechte bei.

## Eigene Berechtigungen und Kontostatus

Angular ruft `GET /api/v1/me/permissions` mit einem Bearer-Zugriffstoken auf. Der Endpunkt nimmt keine Benutzer-ID entgegen. Nach der Tokenprüfung ordnet Modul A das Subject dem Anwendungskonto zu und liest dessen aktuellen Status und Berechtigungen aus PostgreSQL. Jedes aktive Anwendungskonto darf die eigenen Berechtigungen abrufen.

| JSON-Feld bei HTTP 200 | Typ | Bedeutung |
| --- | --- | --- |
| `aktiv` | Boolean | Aktueller Kontostatus. Bei erfolgreichem Abruf ist der Wert `true`. |
| `berechtigungen` | Array von Strings | Effektive Berechtigungen aus allen zugewiesenen Rollen. Jeder Berechtigungsbezeichner kommt höchstens einmal vor. Die Reihenfolge spielt keine Rolle. |

Angular verwendet die Berechtigungen für die Sichtbarkeit von Funktionen. Das Backend prüft bei jedem fachlichen Aufruf die erforderliche Berechtigung und den Zugriff auf das konkrete Objekt erneut.

| Fall | Antwort |
| --- | --- |
| Das Zugriffstoken fehlt, ist ungültig oder abgelaufen. | `401 Unauthorized` |
| Das Token ist gültig, aber zu seinem Subject existiert kein Anwendungskonto. | `403 Forbidden` |
| Das Token ist gültig, aber das Anwendungskonto ist deaktiviert. | `403 Forbidden` |
| Ein aktiver Benutzer hat die Berechtigung für eine bestimmte Fachfunktion nicht. | Der Abruf der eigenen Berechtigungen liefert `200 OK`. Der Aufruf der geschützten Fachfunktion liefert `403 Forbidden`. |

Ein fachlicher Zustandskonflikt bei einer Änderung führt zu `409 Conflict`, etwa wenn ein bereits entschiedener Urlaubsantrag erneut genehmigt werden soll. Der lesende Berechtigungsabruf hat keinen solchen Konfliktfall.

Innerhalb des Backends stellt Modul A die Fachschnittstelle `BenutzerBerechtigungsAuskunft` bereit. Sie bietet gemäß Architekturentwurf, Abschnitt 6.1.1, die Operationen `istAktiv(benutzerId: UUID): Boolean` und `ermittleBerechtigungen(benutzerId: UUID): Set<String>`. Beide verwenden die interne Benutzer-ID. Andere Fachmodule beziehen die Auskunft über diese Schnittstelle.
