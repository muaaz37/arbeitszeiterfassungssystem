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
val localServices = listOf("db", "auth", "rest", "meta", "studio", "api-gw", "mailpit")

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

fun starteLokalenProzess(
    name: String,
    befehl: List<String>,
    verzeichnis: File,
    umgebung: Map<String, String> = emptyMap()
): Process {
    val prozess = try {
        ProcessBuilder(befehl)
            .directory(verzeichnis)
            .redirectErrorStream(true)
            .apply { environment().putAll(umgebung) }
            .start()
    } catch (fehler: java.io.IOException) {
        throw GradleException("$name konnte nicht gestartet werden.", fehler)
    }

    prozess.outputStream.close()
    kotlin.concurrent.thread(name = "$name-Ausgabe", isDaemon = true) {
        prozess.inputStream.bufferedReader().useLines { zeilen ->
            zeilen.forEach { logger.lifecycle("[$name] $it") }
        }
    }

    return prozess
}

fun stoppeLokalenProzess(prozess: Process) {
    val kinder = prozess.descendants().use { it.toList() }
    kinder.asReversed().forEach { it.destroy() }
    prozess.destroy()
}

tasks.register("prepareLocal") {
    group = "application"
    description = "Startet Supabase und Mailpit."

    doLast {
        val supabaseDbPasswort = lokaleVariable("SUPABASE_APP_DB_PASSWORD")
            ?: throw GradleException("SUPABASE_APP_DB_PASSWORD fehlt in der lokalen Konfiguration.")
        dockerCompose(listOf("up", "-d", "--wait", "--wait-timeout", "180") + localServices)

        val ausgabe = dockerCompose(listOf("config", "--format", "json"), ausgabeErfassen = true)
        val compose = try {
            jsonObjekt(JsonSlurper().parseText(ausgabe))
        } catch (_: groovy.json.JsonException) {
            throw GradleException("Die aufgelöste Compose-Konfiguration konnte nicht gelesen werden.")
        }

        val dienste = jsonObjekt(compose["services"])
        val gateway = jsonObjekt(jsonObjekt(dienste["api-gw"])["environment"])
        val auth = jsonObjekt(jsonObjekt(dienste["auth"])["environment"])

        val supabaseUrl = konfigurationswert(gateway, "SUPABASE_PUBLIC_URL").trimEnd('/')
        val jwksUrl = "$supabaseUrl/auth/v1/.well-known/jwks.json"
        warteAufSupabase(jwksUrl)

        val adminId = lokaleVariable("LOKALER_ADMIN_SUPABASE_ID")
        val mitarbeiterId = lokaleVariable("LOKALER_MITARBEITER_SUPABASE_ID")

        localStartupEnvironment.clear()
        localStartupEnvironment.putAll(mapOf(
            "SPRING_PROFILES_ACTIVE" to "lokal,supabase-db",
            "SUPABASE_APP_DB_PASSWORD" to supabaseDbPasswort,
            "SUPABASE_PUBLIC_URL" to supabaseUrl,
            "SUPABASE_PUBLISHABLE_KEY" to konfigurationswert(gateway, "SUPABASE_PUBLISHABLE_KEY"),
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

tasks.register("startLocal") {
    group = "application"
    description = "Startet Supabase, Mailpit, das Backend und das Frontend."
    dependsOn("classes", "prepareLocal")

    val java = project.extensions.getByType<JavaToolchainService>().launcherFor {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    val runtimeClasspath =
        project.extensions.getByType<SourceSetContainer>()["main"].runtimeClasspath

    doLast {
        val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val npmStart = if (windows) {
            listOf("cmd.exe", "/d", "/c", "npm.cmd", "start")
        } else {
            listOf("npm", "start")
        }

        val backend = starteLokalenProzess(
            "Backend",
            listOf(
                java.get().executablePath.asFile.absolutePath,
                "-cp",
                runtimeClasspath.asPath,
                "de.arbeitszeiterfassung.backend.BackendApplicationKt"
            ),
            projectDir,
            localStartupEnvironment
        )

        try {
            val frontend = starteLokalenProzess(
                "Frontend",
                npmStart,
                repositoryDirectory.resolve("frontend"),
                mapOf("NG_CLI_ANALYTICS" to "false")
            )

            try {
                while (backend.isAlive && frontend.isAlive) {
                    Thread.sleep(500)
                }

                val (name, beendeterProzess) =
                    if (backend.isAlive) "Frontend" to frontend else "Backend" to backend
                val exitCode = beendeterProzess.exitValue()

                throw GradleException("$name wurde beendet (Exit-Code $exitCode).")
            } finally {
                stoppeLokalenProzess(frontend)
            }
        } finally {
            stoppeLokalenProzess(backend)
        }
    }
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
