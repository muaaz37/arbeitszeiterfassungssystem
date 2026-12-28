# Personal-, Urlaubs- und Arbeitszeitmanagementsystem

Webanwendung zur Verwaltung von Personal, Urlaub und Arbeitszeiten mit Angular, Kotlin und Spring Boot. Selbst gehostetes Supabase Auth übernimmt die Anmeldung. Supabase PostgreSQL speichert die Anwendungskonten und Rollen.

Anmeldung, Abmeldung, persönliche Passwortänderung, serverseitige Berechtigungsprüfung und administrative Benutzerverwaltung sind vorhanden. Die weiteren Fachmodule werden schrittweise ergänzt.

## Schnellstart

Voraussetzungen sind **Java 21**, **Docker mit Docker Compose** und **Node.js 24 mit npm 11**. Docker Desktop muss laufen. Die Ports 4200, 8080, 8000, 5434, 1025 und 8025 müssen verfügbar sein. Der Gradle Wrapper lädt Gradle automatisch herunter.

### 1. Projekt klonen

```bash
git clone https://github.com/muaaz37/arbeitszeiterfassungssystem.git
cd arbeitszeiterfassungssystem
```

### 2. Frontend vorbereiten

Installiere bei der Ersteinrichtung die im Lockfile festgelegten Abhängigkeiten:

```bash
cd frontend
npm ci
```

Wiederhole diesen Schritt, wenn sich die Frontend-Abhängigkeiten geändert haben.

### 3. Backend, Frontend und Infrastruktur starten

Richte bei einer neuen Installation zuerst die [lokale Konfiguration](#lokale-konfiguration) ein. Führe dann aus dem Projektordner aus:

```bash
cd backend
./gradlew startLocal
```

Unter Windows den Wrapper mit `.\gradlew.bat startLocal` aufrufen.

Gradle startet Supabase, Mailpit, Spring Boot und Angular. Flyway aktualisiert das Anwendungsschema. Das Backend verknüpft die konfigurierten Testkonten mit ihren Supabase-Identitäten. Das Terminal bleibt geöffnet und zeigt die Ausgaben von Backend und Frontend.

### 4. Anmelden

Öffne **[http://localhost:4200](http://localhost:4200)**. Gib im Feld **E-Mail-Adresse oder Kennung** entweder die E-Mail-Adresse oder die Benutzerkennung ein.

| Benutzername | E-mail | Initiales Passwort | Rolle |
| --- | --- | --- | --- |
| `test-app-admin` | admin@example.de | `admin123` | Administration |
| `test-user` | user@example.de | `test123` | Mitarbeiter |

Die Konten sind ausschließlich für die lokale Entwicklung und Vorführung vorgesehen. Geänderte Passwörter, Rollen und Kontostatus bleiben bei Neustarts erhalten.

Mit `test-app-admin` kannst du im Dashboard die Benutzerverwaltung öffnen und Konten anlegen, bearbeiten, deaktivieren und reaktivieren. Für die Anlage stehen drei Entwicklungsmitarbeiter zur Auswahl. Neue Konten erhalten die Rolle `MITARBEITER`. Ihr persönliches Passwort richten sie über den Einladungslink in der Anwendung ein.

## Starten, stoppen und Logs

| Aufgabe | Befehl oder Adresse |
| --- | --- |
| Gesamte Anwendung starten | Im Ordner `backend` mit `./gradlew startLocal` |
| Backend und Frontend beenden | `Strg+C` im Startterminal |
| Container stoppen und Daten erhalten | Im Ordner `backend` mit `./gradlew stopLocal` |
| Supabase- und Mailpit-Logs verfolgen | Im Ordner `backend` mit `./gradlew logsLocal` |
| Frontend öffnen | [localhost:4200](http://localhost:4200/) |
| Backend prüfen | [localhost:8080/actuator/health](http://localhost:8080/actuator/health) |
| Supabase Studio öffnen | [localhost:8000](http://localhost:8000/) |
| Lokale E-Mails ansehen | [localhost:8025](http://localhost:8025/) |

Die Datenbanken bleiben beim Stoppen in Docker-Volumes erhalten. Ein erneuter Start verwendet diese Daten weiter.

## Lokale Konfiguration

Lege für eine neue Installation `.env` im Projektordner und `supabase/.env` aus den jeweiligen `.env.example`-Vorlagen an. Führe im Ordner `supabase` mit Bash zuerst `sh utils/generate-keys.sh` und dann `sh utils/add-new-auth-keys.sh` aus. Speichere die generierten Werte in `supabase/.env`. Die Vorlage enthält bereits die lokalen Mailpit-Einstellungen und die Rücksprungadresse für die Passwortwiederherstellung.

Führe im Projektordner `bash scripts/supabase-anwendungsschema.sh` aus. Öffne anschließend mit `docker compose exec db psql -X -U supabase_admin -d postgres` die PostgreSQL-Konsole, setze mit `\password aze_lokal` das Passwort für die Anwendungsrolle und beende die Konsole mit `\q`.

Führe nach der Datenbank-Einrichtung einmal im Projektordner aus:

```bash
bash scripts/supabase-testkonten.sh
```

Unter Windows führst du den Befehl in Git Bash aus. Das Skript legt die
 Konten `test-app-admin` und `test-user` mit den oben dokumentierten
Testzugängen an.

| Einstellung in der Projekt-`.env` | Verwendung |
| --- | --- |
| `SUPABASE_APP_DB_PASSWORD` | Trage das Passwort der Rolle `aze_lokal` ein. |
| `LOKALER_ADMIN_SUPABASE_ID` | Das Skript trägt die UUID des Admin-Kontos ein. |
| `LOKALER_MITARBEITER_SUPABASE_ID` | Das Skript trägt die UUID des Mitarbeiterkontos ein. |

Beim nächsten `startLocal` richtet das Backend die Anwendungskonten und ihre
Rollen ein. Für weitere Starts genügt `startLocal`.

## Tests und Build

Für die PostgreSQL-Integrationstests muss Docker laufen. Die Prüfungen werden im Backend-Verzeichnis gestartet.

```bash
cd backend
./gradlew clean build
```

Die Tests starten eigene PostgreSQL-Container. Die lokale Supabase-Instanz und die interaktiven Testkonten werden dafür nicht benötigt.

Die Frontend-Prüfungen werden im Frontend-Verzeichnis gestartet.

```bash
cd frontend
npm ci
npm run build
npm test -- --watch=false
```

Die Paketstände sind in `frontend/package-lock.json` versioniert. Das Backend verwendet die Java-Toolchain 21. Das Frontend unterstützt Node.js 24.x und npm 11.x.

## Architektur und Projektstruktur

Das Backend ist ein modularer Monolith. Fachliche Repository-Schnittstellen sind von JPA-Adaptern getrennt. Fachmodule kommunizieren über ihre Fachschnittstellen. Kontostatus und Anwendungsrollen stammen aus PostgreSQL, die Identität aus dem validierten Supabase-Zugriffstoken.

| Verzeichnis | Inhalt |
| --- | --- |
| `backend/` | Kotlin, Spring Boot, Security, Flyway und Backend-Tests |
| `frontend/` | Angular, API-Dienste und Frontend-Tests |
| `supabase/` | Docker-Konfiguration für selbst gehostetes Supabase |
| `docs/` | API- und Fachverträge |
| `scripts/` | Zusätzliche manuelle Entwicklungswerkzeuge |
| `.github/` | Issue- und Pull-Request-Vorlagen |

Die Fachmodule sind Benutzer/Rollen, Personal/Abteilungen, Urlaub, Zeit/Pausen, Abwesenheiten, Dienstplanung, Audit, Auswertungen und Benachrichtigungen.

### Daten und Migrationen

Flyway führt beim Backend-Start ausstehende Dateien unter `backend/src/main/resources/db/migration/` im Schema `arbeitszeiterfassung` aus. Hibernate prüft das Schema mit `ddl-auto=validate`.

| Migration | Änderung |
| --- | --- |
| V1 | Benutzerkonten |
| V2 | Rollen und Rollenzuordnungen |
| V3 | Vier vordefinierte Anwendungsrollen |
| V4 | Audit-Protokolleinträge |
| V5 | Supabase-ID für Benutzerkonten |
| V6 | Alte Identitätsspalte optional machen |
| V7 | Alte Identitätsspalte entfernen |

Die Mitarbeiterzuordnung verwendet bis zur Bereitstellung von Modul B die dokumentierten Entwicklungsmitarbeiter. Nach der Bereitstellung ergänzt eine neue Migration den Fremdschlüssel auf die Mitarbeitertabelle. Bestehende Zuordnungen werden vorher abgeglichen.

### Weiterführende Dokumentation

- [Authentifizierung und Berechtigungen](docs/auth-contract.md)
- [Administrative Benutzerverwaltung](docs/benutzerverwaltung-api.md)
- [Zusammenarbeit, Commits und Reviews](CONTRIBUTING.md)

## Fehlerbehebung

### Docker ist nicht erreichbar

Docker Desktop starten und warten, bis die Engine bereit ist. Danach `./gradlew startLocal` erneut ausführen.

### Ein Port ist bereits belegt

Den vorherigen Anwendungsstart mit `Strg+C` beenden. Das Backend verwendet Port 8080, Angular 4200. Das Supabase-Gateway verwendet Port 8000, PostgreSQL 5434 und Mailpit die Ports 1025 und 8025.

### Supabase startet noch

Beim ersten Start werden Images geladen und die Datenbank eingerichtet. `./gradlew logsLocal` zeigt in einem zusätzlichen Terminal die Containerlogs.

### PostgreSQL lehnt das Passwort ab

Prüfe, ob `SUPABASE_APP_DB_PASSWORD` in der Projekt-`.env` mit dem Passwort der Rolle `aze_lokal` übereinstimmt. Starte die Anwendung nach einer Korrektur neu.

### Eine Benutzeranlage meldet einen Supabase-Fehler

Die konkrete API-Fehlermeldung erscheint in der Benutzerverwaltung. Prüfe bei einem Fehler beim technischen Zugriff zusätzlich die Backend-Ausgabe im Startterminal und die Supabase-Konfiguration in `supabase/.env`.

### Ein Testkonto kann sich nicht mehr anmelden

Ein selbst geändertes Passwort bleibt gespeichert. Ein deaktiviertes Anwendungskonto bleibt ebenfalls deaktiviert. Ein aktiver Administrator kann den Status in der Benutzerverwaltung ändern. Über **Passwort vergessen?** lässt sich ein Reset anfordern. Bei der lokalen Konfiguration kommt die Nachricht in Mailpit an.

## Lizenz

Dieses Repository enthält eine [MIT-Lizenz](LICENSE).
