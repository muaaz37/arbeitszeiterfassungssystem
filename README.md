# Personal-, Urlaubs- und Arbeitszeitmanagementsystem

Webanwendung zur Verwaltung von Personal, Urlaub und Arbeitszeiten mit Angular, Kotlin und Spring Boot. Keycloak übernimmt die Anmeldung, PostgreSQL speichert Konten und Rollen.

Anmeldung, Abmeldung, persönliche Passwortänderung, serverseitige Berechtigungsprüfung und administrative Benutzerverwaltung sind vorhanden. Die weiteren Fachmodule werden schrittweise ergänzt.

## Schnellstart

Voraussetzungen sind **Java 21**, **Docker mit Docker Compose** und **Node.js 24 mit npm 11**. Docker Desktop muss laufen. Die Ports 4200, 8080, 8081 und 5433 müssen verfügbar sein. Der Gradle Wrapper lädt Gradle automatisch herunter.

### 1. Projekt klonen

```bash
git clone https://github.com/muaaz37/arbeitszeiterfassungssystem.git
cd arbeitszeiterfassungssystem
```

### 2. Backend und Infrastruktur starten

Starte das Backend im ersten Terminal.

```bash
cd backend
./gradlew startLocal
```

Unter Windows den Wrapper mit `gradlew.bat startLocal` aufrufen.

Gradle legt die lokale `.env` bei Bedarf aus der Vorlage an, startet PostgreSQL und Keycloak und wartet auf den Realm-Import. Es richtet den technischen Identity-Client mit den erforderlichen Rechten ein und übergibt die Zugangsdaten an Spring Boot. Flyway aktualisiert das Schema. Die beiden Testkonten werden mit den tatsächlichen Keycloak-IDs verknüpft.

Wenn **„Lokale Testkonten sind bereit“** erscheint, ist der Start abgeschlossen. Das Terminal bleibt geöffnet und zeigt die Backend-Logs.

### 3. Frontend starten

Öffne für das Frontend ein zweites Terminal im Projektverzeichnis.

```bash
cd frontend
npm start
```

Der Befehl installiert die im Lockfile festgelegten Abhängigkeiten automatisch und startet Angular. Öffne **[http://localhost:4200](http://localhost:4200)**.

### 4. Anmelden

| Benutzername | Initiales Passwort | Rolle |
| --- | --- | --- |
| `test-app-admin` | `admin123` | Administration |
| `test-user` | `test123` | Mitarbeiter |

Die Konten sind ausschließlich für die lokale Entwicklung und Vorführung vorgesehen. Geänderte Passwörter, Rollen und Kontostatus bleiben bei Neustarts erhalten.

Mit `test-app-admin` kannst du im Dashboard die Benutzerverwaltung öffnen und Konten anlegen, bearbeiten, deaktivieren und reaktivieren. Für die Anlage stehen zwei Entwicklungsmitarbeiter zur Auswahl. Neue Konten erhalten die Rolle `MITARBEITER`. Die Einrichtung ihres persönlichen Passworts erfolgt über Keycloak gemäß dem [API-Vertrag](docs/benutzerverwaltung-api.md).

## Starten, stoppen und Logs

| Aufgabe | Befehl oder Adresse |
| --- | --- |
| Infrastruktur und Backend starten | Im Ordner `backend` mit `./gradlew startLocal` |
| Frontend starten | Im Ordner `frontend` mit `npm start` |
| Backend oder Frontend beenden | `Strg+C` im jeweiligen Startterminal |
| Container stoppen und Daten erhalten | Im Ordner `backend` mit `./gradlew stopLocal` |
| Keycloak- und Datenbanklogs verfolgen | Im Ordner `backend` mit `./gradlew logsLocal` |
| Frontend öffnen | [localhost:4200](http://localhost:4200/) |
| Backend prüfen | [localhost:8080/actuator/health](http://localhost:8080/actuator/health) |
| Keycloak-Admin-Konsole | [localhost:8081/admin](http://localhost:8081/admin/) |

Die Datenbanken bleiben beim Stoppen in Docker-Volumes erhalten. Ein erneuter Start verwendet diese Daten weiter.

## Lokale Konfiguration

Der Schnellstart funktioniert mit den Entwicklungswerten aus [.env.example](.env.example). `startLocal` erstellt die ignorierte `.env` beim ersten Aufruf und liest eine vorhandene Datei ein. Variablen im Startterminal haben Vorrang. Gradle übernimmt das Laden der Konfiguration und die Client-Einrichtung.

| Variable | Verwendung |
| --- | --- |
| `POSTGRES_PASSWORD` | Passwort der Anwendungsdatenbank |
| `APP_DB_NAME`, `APP_DB_USER` | Datenbankname und Benutzer |
| `KC_DB_USERNAME`, `KC_DB_PASSWORD`, `KEYCLOAK_DB_NAME` | Keycloak-Datenbank |
| `KC_BOOTSTRAP_ADMIN_USERNAME`, `KC_BOOTSTRAP_ADMIN_PASSWORD` | Technischer Keycloak-Administrator |
| `KEYCLOAK_IDENTITY_CLIENT_SECRET` | Initiales Secret des technischen Clients |

Die Vorlage enthält bewusst öffentliche lokale Entwicklungswerte. Echte Zugangsdaten gehören ausschließlich in die ignorierte `.env`. PostgreSQL und Keycloak werden durch Docker auf der Loopback-Adresse veröffentlicht. Für einen produktiven Betrieb sind eigene Geheimnisse, TLS und eine entsprechende Betriebskonfiguration erforderlich.

Der technische Client `arbeitszeiterfassung-identity` verwendet den Client Credentials Flow. Er erhält im Projektrealm `Users/manage`, `Users/view` und den Default Client Scope `kc-admin-api`. Der Angular-Public-Client `arbeitszeiterfassung` verwendet den Authorization Code Flow mit PKCE.

Ein vorhandener Identity-Client behält sein Secret. Gradle liest den aktuellen Wert aus Keycloak und übergibt ihn direkt an den Backend-Prozess. Nach einem Neuaufbau der Keycloak-Datenbank stellt `startLocal` den Client wieder her.

## Tests und Build

Für die PostgreSQL-Integrationstests muss Docker laufen. Die Prüfungen werden im Backend-Verzeichnis gestartet.

```bash
cd backend
./gradlew clean build
```

Die Tests starten eigene PostgreSQL-Container. Die lokale Compose-Datenbank und die interaktiven Keycloak-Testkonten werden dafür nicht benötigt.

Die Frontend-Prüfungen werden im Frontend-Verzeichnis gestartet.

```bash
cd frontend
npm ci
npm run build
npm test -- --watch=false
```

Die Paketstände sind in `frontend/package-lock.json` versioniert. Das Backend verwendet die Java-Toolchain 21. Das Frontend unterstützt Node.js 24.x und npm 11.x.

## Architektur und Projektstruktur

Das Backend ist ein modularer Monolith. Fachliche Repository-Schnittstellen sind von JPA-Adaptern getrennt. Fachmodule kommunizieren über ihre Fachschnittstellen. Kontostatus und Anwendungsrollen stammen aus PostgreSQL, die Identität aus dem validierten Keycloak-Token.

| Verzeichnis | Inhalt |
| --- | --- |
| `backend/` | Kotlin, Spring Boot, Security, Flyway und Backend-Tests |
| `frontend/` | Angular, API-Dienste und Frontend-Tests |
| `keycloak/` | Dockerfile und lokaler Realm-Import |
| `docs/` | API- und Fachverträge |
| `scripts/` | Zusätzliche manuelle Entwicklungswerkzeuge |
| `.github/` | Issue- und Pull-Request-Vorlagen |

Die Fachmodule sind Benutzer/Rollen, Personal/Abteilungen, Urlaub, Zeit/Pausen, Abwesenheiten, Dienstplanung, Audit, Auswertungen und Benachrichtigungen.

### Daten und Migrationen

Flyway führt beim Backend-Start ausstehende Dateien unter `backend/src/main/resources/db/migration/` aus. Hibernate prüft das Schema mit `ddl-auto=validate`.

| Migration | Änderung |
| --- | --- |
| V1 | Benutzerkonten |
| V2 | Rollen und Rollenzuordnungen |
| V3 | Vier vordefinierte Anwendungsrollen |

Die Mitarbeiterzuordnung verwendet bis zur Bereitstellung von Modul B die dokumentierten Entwicklungsmitarbeiter. Nach der Bereitstellung ergänzt eine neue Migration den Fremdschlüssel auf die Mitarbeitertabelle. Bestehende Zuordnungen werden vorher abgeglichen.

### Weiterführende Dokumentation

- [Authentifizierung und Berechtigungen](docs/auth-contract.md)
- [Administrative Benutzerverwaltung](docs/benutzerverwaltung-api.md)
- [Zusammenarbeit, Commits und Reviews](CONTRIBUTING.md)

## Fehlerbehebung

### Docker ist nicht erreichbar

Docker Desktop starten und warten, bis die Engine bereit ist. Danach `./gradlew startLocal` erneut ausführen.

### Ein Port ist bereits belegt

Den vorherigen Backend- oder Frontend-Prozess mit `Strg+C` beenden. Das Backend verwendet Port 8080, Angular 4200. Docker veröffentlicht Keycloak auf 8081 und PostgreSQL auf 5433.

### Keycloak startet noch

Beim ersten Start werden Images geladen und Datenbanken eingerichtet. Gradle wartet bis zu drei Minuten auf den Realm. `./gradlew logsLocal` zeigt in einem zusätzlichen Terminal die Containerlogs.

### PostgreSQL lehnt das Passwort ab

PostgreSQL übernimmt sein initiales Passwort beim Anlegen des Volumes. Wurde das Passwort in einer bestehenden `.env` geändert, den bisherigen Wert wiederherstellen und erneut starten. Die Daten bleiben beim Start erhalten.

### Eine Benutzeranlage meldet einen Keycloak-Fehler

Das Backend mit `Strg+C` beenden und `./gradlew startLocal` erneut ausführen. Der Befehl prüft den technischen Client und dessen Zugriff. Die konkrete API-Fehlermeldung erscheint in der Benutzerverwaltung.

### Ein Testkonto kann sich nicht mehr anmelden

Ein selbst geändertes Passwort bleibt gespeichert. Ein deaktiviertes Anwendungskonto bleibt ebenfalls deaktiviert. Ein aktiver Administrator kann den Status in der Benutzerverwaltung ändern. Die Keycloak-Kontoverwaltung bietet die Passwortänderung für angemeldete Benutzer an.

## Lizenz

Dieses Repository enthält eine [MIT-Lizenz](LICENSE).
