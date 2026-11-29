import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.time.Duration
import org.gradle.api.tasks.SourceSetContainer

val repositoryDirectory = projectDir.parentFile
val localEnvironmentFile = repositoryDirectory.resolve(".env")
val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
val localStartupEnvironment = mutableMapOf<String, String>()

fun environmentValues(file: File): Map<String, String> = file.readLines()
    .map(String::trim)
    .filter { it.isNotEmpty() && !it.startsWith("#") }
    .associate { line ->
        val parts = line.removePrefix("export ").split("=", limit = 2)
        require(parts.size == 2) { "Ungültiger Eintrag in ${file.name}" }
        parts[0].trim() to parts[1].trim().removeSurrounding("\"").removeSurrounding("'")
    }

fun localEnvironment(): Map<String, String> {
    val defaults = environmentValues(repositoryDirectory.resolve(".env.example"))
    val configured = if (localEnvironmentFile.exists()) environmentValues(localEnvironmentFile).filterValues { it.isNotBlank() } else emptyMap()
    val supplied = System.getenv().filterKeys { it in defaults }.filterValues { it.isNotBlank() }
    return defaults + configured + supplied
}

fun docker(arguments: List<String>, environment: Map<String, String>, capture: Boolean = false): String {
    val builder = ProcessBuilder(listOf("docker", "compose") + arguments).directory(repositoryDirectory)
    builder.environment().putAll(environment)
    builder.redirectErrorStream(true)
    val process = try {
        builder.start()
    } catch (error: java.io.IOException) {
        throw GradleException("Docker mit Compose muss installiert und gestartet sein.", error)
    }
    val output = process.inputStream.bufferedReader().use { reader ->
        if (capture) reader.readText()
        else {
            reader.forEachLine { logger.lifecycle(it) }
            ""
        }
    }
    if (process.waitFor() != 0) {
        throw GradleException("Docker Compose ist fehlgeschlagen. Prüfe Docker Desktop und ./gradlew logsLocal. $output")
    }
    return output.trim()
}

fun keycloakRequest(path: String, method: String = "GET", data: Any? = null, token: String? = null, form: Boolean = false): Any? {
    val builder = HttpRequest.newBuilder(URI("http://localhost:8081$path")).timeout(Duration.ofSeconds(15))
    token?.let { builder.header("Authorization", "Bearer $it") }
    val body = if (data == null) "" else if (form) {
        @Suppress("UNCHECKED_CAST")
        (data as Map<String, String>).entries.joinToString("&") {
            URLEncoder.encode(it.key, Charsets.UTF_8) + "=" + URLEncoder.encode(it.value, Charsets.UTF_8)
        }
    } else JsonOutput.toJson(data)
    if (data != null) builder.header("Content-Type", if (form) "application/x-www-form-urlencoded" else "application/json")
    builder.method(method, if (data == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body))
    val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    if (response.statusCode() !in 200..299) {
        throw GradleException("Keycloak-Einrichtung fehlgeschlagen, HTTP ${response.statusCode()} bei $path. Prüfe ./gradlew logsLocal.")
    }
    return if (response.body().isBlank()) null else JsonSlurper().parseText(response.body())
}

@Suppress("UNCHECKED_CAST")
fun jsonObject(value: Any?): Map<String, Any?> = value as Map<String, Any?>

@Suppress("UNCHECKED_CAST")
fun jsonList(value: Any?): List<Map<String, Any?>> = value as List<Map<String, Any?>>

fun prepareIdentity(environment: Map<String, String>): Map<String, String> {
    val token = jsonObject(keycloakRequest("/realms/master/protocol/openid-connect/token", "POST", mapOf(
        "client_id" to "admin-cli", "grant_type" to "password",
        "username" to environment.getValue("KC_BOOTSTRAP_ADMIN_USERNAME"),
        "password" to environment.getValue("KC_BOOTSTRAP_ADMIN_PASSWORD")
    ), form = true)).getValue("access_token").toString()
    fun api(path: String, method: String = "GET", data: Any? = null): Any? =
        keycloakRequest("/admin/realms/arbeitszeiterfassung$path", method, data, token)

    api("", "PUT", mapOf("adminPermissionsEnabled" to true))
    val name = "arbeitszeiterfassung-identity"
    if (jsonList(api("/clients?clientId=$name")).isEmpty()) {
        api("/clients", "POST", mapOf(
            "clientId" to name, "protocol" to "openid-connect", "publicClient" to false,
            "standardFlowEnabled" to false, "serviceAccountsEnabled" to true,
            "secret" to environment.getValue("KEYCLOAK_IDENTITY_CLIENT_SECRET")
        ))
    }
    val clientId = jsonList(api("/clients?clientId=$name")).single().getValue("id")
    val secret = jsonObject(api("/clients/$clientId/client-secret")).getValue("value").toString()
    val scopeId = jsonList(api("/client-scopes")).single { it["name"] == "kc-admin-api" }.getValue("id")
    api("/clients/$clientId/default-client-scopes/$scopeId", "PUT")
    val userId = jsonObject(api("/clients/$clientId/service-account-user")).getValue("id")
    val permissionId = jsonList(api("/clients?clientId=admin-permissions")).single().getValue("id")
    val auth = "/clients/$permissionId/authz/resource-server"
    if (jsonList(api("$auth/policy?name=Identity-Servicekonto")).isEmpty()) {
        api("$auth/policy/user", "POST", mapOf("name" to "Identity-Servicekonto", "type" to "user", "users" to listOf(userId)))
    }
    val policyId = jsonList(api("$auth/policy?name=Identity-Servicekonto")).single().getValue("id")
    val scopes = jsonList(api("$auth/scope?max=100")).associate { it["name"] to it["id"] }
    if (jsonList(api("$auth/policy?name=Identity-Benutzerverwaltung")).isEmpty()) {
        api("$auth/permission/scope", "POST", mapOf(
            "name" to "Identity-Benutzerverwaltung", "type" to "scope", "resourceType" to "Users",
            "scopes" to listOf(scopes.getValue("manage"), scopes.getValue("view")), "policies" to listOf(policyId)
        ))
    }
    val serviceToken = jsonObject(keycloakRequest("/realms/arbeitszeiterfassung/protocol/openid-connect/token", "POST",
        mapOf("client_id" to name, "client_secret" to secret, "grant_type" to "client_credentials"), form = true))
        .getValue("access_token").toString()
    keycloakRequest("/admin/realms/arbeitszeiterfassung/users?max=1", token = serviceToken)

    fun user(name: String): String = jsonList(api("/users?username=$name&exact=true")).singleOrNull()?.getValue("id")?.toString()
        ?: throw GradleException("Lokales Testkonto $name fehlt im Projektrealm. Prüfe den Realm-Import.")
    return mapOf(
        "KEYCLOAK_IDENTITY_CLIENT_SECRET" to secret,
        "LOKALER_ADMIN_KEYCLOAK_ID" to user("test-app-admin"),
        "LOKALER_MITARBEITER_KEYCLOAK_ID" to user("test-user")
    )
}

tasks.register("prepareLocal") {
    group = "application"
    description = "Startet die lokale Infrastruktur und richtet Keycloak für das Backend ein."
    doLast {
        if (!localEnvironmentFile.exists()) {
            Files.writeString(localEnvironmentFile.toPath(), repositoryDirectory.resolve(".env.example").readText(),
                StandardOpenOption.CREATE_NEW)
            logger.lifecycle("Lokale .env mit Entwicklungswerten angelegt.")
        }
        val environment = localEnvironment()
        docker(listOf("up", "-d", "--build", "--wait", "--wait-timeout", "180", "keycloak", "app-db"), environment)
        logger.lifecycle("Warte auf den Keycloak-Realm …")
        val deadline = System.nanoTime() + Duration.ofMinutes(3).toNanos()
        var ready = false
        while (!ready && System.nanoTime() < deadline) {
            ready = try {
                keycloakRequest("/realms/arbeitszeiterfassung/.well-known/openid-configuration") != null
            } catch (_: Exception) { false }
            if (!ready) Thread.sleep(1000)
        }
        if (!ready) throw GradleException("Keycloak ist noch nicht bereit. Prüfe ./gradlew logsLocal.")
        // TCP-Anmeldung prüft auch die Zugangsdaten eines bereits vorhandenen PostgreSQL-Volumes.
        docker(listOf("exec", "-T", "app-db", "sh", "-c",
            "PGPASSWORD=\"\$POSTGRES_PASSWORD\" psql -h 127.0.0.1 -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -Atc 'select 1'"),
            environment, capture = true)
        localStartupEnvironment.putAll(environment)
        localStartupEnvironment.putAll(prepareIdentity(environment))
        localStartupEnvironment["SPRING_PROFILES_ACTIVE"] = "lokal"
        localStartupEnvironment["LOKALE_TESTKONTEN_ENABLED"] = "true"
        logger.lifecycle("Lokale Infrastruktur und Identity-Client sind bereit.")
    }
}

tasks.register<JavaExec>("startLocal") {
    group = "application"
    description = "Startet Infrastruktur und Backend mit lokalen Testkonten."
    dependsOn("classes", "prepareLocal")
    classpath = project.extensions.getByType<SourceSetContainer>()["main"].runtimeClasspath
    mainClass.set("de.arbeitszeiterfassung.backend.BackendApplicationKt")
    javaLauncher.set(project.extensions.getByType<JavaToolchainService>().launcherFor {
        languageVersion.set(JavaLanguageVersion.of(21))
    })
    standardInput = System.`in`
    doFirst { environment(localStartupEnvironment) }
}

tasks.register("logsLocal") {
    group = "application"
    description = "Zeigt die laufenden Keycloak- und Datenbanklogs."
    doLast { docker(listOf("logs", "--tail=100", "-f", "keycloak", "app-db"), localEnvironment()) }
}

tasks.register("stopLocal") {
    group = "application"
    description = "Stoppt die lokale Infrastruktur und erhält die Daten."
    doLast { docker(listOf("stop"), localEnvironment()) }
}
