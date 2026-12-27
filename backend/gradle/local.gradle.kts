import groovy.json.JsonSlurper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import org.gradle.api.tasks.SourceSetContainer

val repositoryDirectory = projectDir.parentFile
val localEnvironmentFile = repositoryDirectory.resolve(".env")
val localStartupEnvironment = mutableMapOf<String, String>()
val localServices = listOf("app-db", "db", "auth", "rest", "meta", "studio", "api-gw", "mailpit")

fun lokaleVariable(name: String): String? {
    System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

    return localEnvironmentFile.takeIf { it.isFile }?.readLines()
        ?.map(String::trim)
        ?.filter { it.startsWith("$name=") }
        ?.lastOrNull()
        ?.substringAfter('=')
        ?.trim()
        ?.removeSurrounding("\"")
        ?.removeSurrounding("'")
        ?.takeIf { it.isNotEmpty() }
}

fun dockerCompose(argumente: List<String>, ausgabeErfassen: Boolean = false): String {
    val builder = ProcessBuilder(listOf("docker", "compose", "--profile", "mail") + argumente)
        .directory(repositoryDirectory)

    if (ausgabeErfassen) {
        builder.redirectError(ProcessBuilder.Redirect.DISCARD)
    } else {
        builder.inheritIO()
    }

    val prozess = try {
        builder.start()
    } catch (fehler: java.io.IOException) {
        throw GradleException("Docker mit Compose muss installiert und gestartet sein.", fehler)
    }

    val ausgabe = if (ausgabeErfassen) {
        prozess.inputStream.bufferedReader().use { it.readText() }
    } else {
        ""
    }

    if (prozess.waitFor() != 0) {
        throw GradleException("Docker Compose ist fehlgeschlagen. Prüfe Docker Desktop und die Compose-Konfiguration.")
    }

    return ausgabe
}

fun jsonObjekt(wert: Any?): Map<*, *> =
    wert as? Map<*, *> ?: throw GradleException("Die Compose-Konfiguration hat ein ungültiges Format.")

fun konfigurationswert(werte: Map<*, *>, name: String): String =
    werte[name]?.toString()?.takeIf { it.isNotBlank() }
        ?: throw GradleException("Die Compose-Konfiguration enthält keinen Wert für $name.")

fun warteAufSupabase(jwksUrl: String) {
    val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
    val anfrage = HttpRequest.newBuilder(URI(jwksUrl))
        .timeout(Duration.ofSeconds(3))
        .GET()
        .build()

    val ende = System.nanoTime() + Duration.ofSeconds(45).toNanos()
    while (System.nanoTime() < ende) {
        val erreichbar = try {
            val antwort = client.send(anfrage, HttpResponse.BodyHandlers.ofString())
            if (antwort.statusCode() != 200) {
                false
            } else {
                val jwks = jsonObjekt(JsonSlurper().parseText(antwort.body()))
                (jwks["keys"] as? List<*>)?.isNotEmpty() == true
            }
        } catch (_: java.io.IOException) {
            false
        } catch (_: groovy.json.JsonException) {
            false
        }

        if (erreichbar) return
        Thread.sleep(1000)
    }

    throw GradleException("Supabase Auth liefert noch keinen öffentlichen Signierschlüssel.")
}

tasks.register("prepareLocal") {
    group = "application"
    description = "Startet Supabase, Mailpit und die lokale Anwendungsdatenbank."

    doLast {
        dockerCompose(listOf("up", "-d", "--wait", "--wait-timeout", "180") + localServices)

        val ausgabe = dockerCompose(listOf("config", "--format", "json"), ausgabeErfassen = true)
        val compose = try {
            jsonObjekt(JsonSlurper().parseText(ausgabe))
        } catch (_: groovy.json.JsonException) {
            throw GradleException("Die aufgelöste Compose-Konfiguration konnte nicht gelesen werden.")
        }

        val dienste = jsonObjekt(compose["services"])
        val appDb = jsonObjekt(dienste["app-db"])
        val datenbank = jsonObjekt(appDb["environment"])
        val gateway = jsonObjekt(jsonObjekt(dienste["api-gw"])["environment"])
        val auth = jsonObjekt(jsonObjekt(dienste["auth"])["environment"])

        val datenbankPort = (appDb["ports"] as? List<*>)
            ?.map(::jsonObjekt)
            ?.firstOrNull { it["target"]?.toString() == "5432" }
            ?.get("published")?.toString()
            ?: throw GradleException("app-db veröffentlicht keinen PostgreSQL-Port.")

        val supabaseUrl = konfigurationswert(gateway, "SUPABASE_PUBLIC_URL").trimEnd('/')
        val jwksUrl = "$supabaseUrl/auth/v1/.well-known/jwks.json"
        warteAufSupabase(jwksUrl)

        val adminId = lokaleVariable("LOKALER_ADMIN_SUPABASE_ID")
        val mitarbeiterId = lokaleVariable("LOKALER_MITARBEITER_SUPABASE_ID")

        localStartupEnvironment.clear()
        localStartupEnvironment.putAll(mapOf(
            "SPRING_PROFILES_ACTIVE" to "lokal",
            "APP_DB_HOST" to "localhost",
            "APP_DB_PORT" to datenbankPort,
            "APP_DB_NAME" to konfigurationswert(datenbank, "POSTGRES_DB"),
            "APP_DB_USER" to konfigurationswert(datenbank, "POSTGRES_USER"),
            "POSTGRES_PASSWORD" to konfigurationswert(datenbank, "POSTGRES_PASSWORD"),
            "SUPABASE_PUBLIC_URL" to supabaseUrl,
            "SUPABASE_SECRET_KEY" to konfigurationswert(gateway, "SUPABASE_SECRET_KEY"),
            "SUPABASE_ISSUER_URI" to konfigurationswert(auth, "GOTRUE_JWT_ISSUER"),
            "SUPABASE_JWKS_URI" to jwksUrl,
            "LOKALE_TESTKONTEN_ENABLED" to (adminId != null || mitarbeiterId != null).toString(),
        ))
        adminId?.let { localStartupEnvironment["LOKALER_ADMIN_SUPABASE_ID"] = it }
        mitarbeiterId?.let { localStartupEnvironment["LOKALER_MITARBEITER_SUPABASE_ID"] = it }

        logger.lifecycle("Supabase und die lokale Infrastruktur sind bereit.")
    }
}

tasks.register<JavaExec>("startLocal") {
    group = "application"
    description = "Startet die lokale Infrastruktur und das Spring-Boot-Backend."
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
    description = "Zeigt die Logs der lokalen Infrastruktur."
    doLast { dockerCompose(listOf("logs", "--tail=100", "-f") + localServices) }
}

tasks.register("stopLocal") {
    group = "application"
    description = "Stoppt die lokale Infrastruktur und erhält die Daten."
    doLast { dockerCompose(listOf("stop") + localServices) }
}
