import java.util.zip.ZipFile

plugins {
    base
}

group = "org.tavall"
extra["versionTagPrefix"] = "function-catalog"
apply(from = "gradle/git-version.gradle.kts")
version = extra["gitVersion"] as String

val assertj = libs.assertj
val classgraph = libs.classgraph
val commonsLang = libs.commons.lang3
val googleGenai = libs.google.genai
val jackson = libs.jackson
val junit = libs.junit
val junitLauncher = libs.junit.launcher
val mcpCore = libs.mcp.core
val mcpJackson = libs.mcp.jackson
val mcpJackson2 = libs.mcp.jackson2
val mockitoCore = libs.mockito.core
val mockitoJunit = libs.mockito.junit
val slf4j = libs.slf4j
val tomcatEmbedCore = libs.tomcat.embed.core

subprojects {
    group = rootProject.group
    version = rootProject.version
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(25)
        withSourcesJar()
        withJavadocJar()
    }
    repositories { mavenCentral() }
    dependencyLocking { lockAllConfigurations() }
    tasks.withType<JavaCompile>().configureEach { options.compilerArgs.add("-parameters") }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        maxHeapSize = "256m"
        jvmArgs("-XX:MaxMetaspaceSize=256m")
    }
    tasks.withType<Jar>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
    val verifyJarContents = tasks.register("verifyJarContents") {
        dependsOn(tasks.named("jar"))
        val archive = tasks.named<Jar>("jar").flatMap { it.archiveFile }
        inputs.file(archive)
        doLast {
            val forbidden = listOf("com/fasterxml/", "com/google/genai/", "io/modelcontextprotocol/", "org/slf4j/")
            ZipFile(archive.get().asFile).use { jar ->
                val embedded = jar.entries().asSequence().map { it.name }
                    .firstOrNull { entry -> forbidden.any(entry::startsWith) }
                check(embedded == null) { "Third-party class embedded in first-party JAR: $embedded" }
            }
        }
    }
    tasks.named("check") { dependsOn(verifyJarContents) }
    extensions.configure<PublishingExtension> {
        publications {
            create<MavenPublication>("mavenJava") {
                from(components["java"])
                artifactId = project.name
            }
        }
        repositories {
            val token = providers.environmentVariable("GITHUB_TOKEN")
            if (token.isPresent) {
                maven {
                    name = "GitHubPackages"
                    url = uri("https://maven.pkg.github.com/TavallStudios/function-catalog")
                    credentials {
                        username = providers.environmentVariable("GITHUB_ACTOR").orNull
                        password = token.get()
                    }
                }
            }
        }
    }
}

project(":ai-core") {
    dependencies {
        "api"(jackson)
        "api"(slf4j)
        "api"(classgraph)
        "testImplementation"(junit)
        "testImplementation"(assertj)
        "testRuntimeOnly"(junitLauncher)
    }
}

for (module in listOf(":repository-staging", ":repository-review")) {
    project(module) {
        dependencies {
            "api"(project(":ai-core"))
            "api"(jackson)
            "api"(slf4j)
            "testImplementation"(junit)
            "testImplementation"(assertj)
            "testRuntimeOnly"(junitLauncher)
        }
    }
}

project(":agent-runtime") {
    val sources = extensions.getByType<SourceSetContainer>()
    val toolchain = extensions.getByType<JavaPluginExtension>().toolchain
    tasks.register<JavaExec>("forgeInterop") {
        group = "verification"
        description = "Exercise Python and TypeScript Forge workers on both transports (Python 3 and Node 24)"
        classpath = sources["test"].runtimeClasspath
        mainClass.set("org.tavall.ai.agent.forge.ForgeInterop")
        maxHeapSize = "512m"
        javaLauncher.set(project.extensions.getByType<JavaToolchainService>().launcherFor(toolchain))
    }
    tasks.register<JavaExec>("forgeDemo") {
        group = "verification"
        description = "Discover a real library and synthesize a bounded MiniAPI from examples"
        classpath = sources["test"].runtimeClasspath
        mainClass.set("org.tavall.ai.agent.forge.ForgeDemo")
        javaLauncher.set(project.extensions.getByType<JavaToolchainService>().launcherFor(toolchain))
    }
    dependencies {
        "testImplementation"(commonsLang)
        "api"(project(":ai-core"))
        "api"(jackson)
        "api"(slf4j)
        "testImplementation"(junit)
        "testImplementation"(assertj)
        "testRuntimeOnly"(junitLauncher)
    }
}

project(":codex-agent-provider") {
    dependencies {
        "api"(project(":agent-runtime"))
        "api"(jackson)
        "api"(slf4j)
        "testImplementation"(junit)
        "testImplementation"(assertj)
        "testRuntimeOnly"(junitLauncher)
    }
}

project(":strands-agent-provider") {
    dependencies {
        "api"(project(":agent-runtime"))
        "api"(jackson)
        "api"(slf4j)
        "implementation"(project(":tavall-function-catalog-mcp-runtime"))
        "implementation"(mcpCore)
        "implementation"(mcpJackson2)
        "testImplementation"(junit)
        "testImplementation"(assertj)
        "testRuntimeOnly"(junitLauncher)
    }
}

for (module in listOf(":openai-sdk", ":claude-sdk")) {
    project(module) {
        dependencies {
            "api"(project(":ai-core"))
            "api"(jackson)
            "api"(slf4j)
            "testImplementation"(junit)
            "testRuntimeOnly"(junitLauncher)
        }
    }
}

project(":gemini-sdk") {
    dependencies {
        "api"(googleGenai)
        "testImplementation"(junit)
        "testImplementation"(assertj)
        "testImplementation"(mockitoCore)
        "testImplementation"(mockitoJunit)
        "testRuntimeOnly"(junitLauncher)
    }
}

project(":tavall-function-catalog-mcp-runtime") {
    apply(plugin = "application")
    tasks.named<Zip>("distZip") {
        archiveBaseName.set("tavall-function-catalog-mcp-runtime")
    }
    extensions.configure<JavaApplication> {
        mainClass = "org.tavall.ai.mcp.server.AIFunctionMcpServerLauncher"
    }
    dependencies {
        "api"(project(":ai-core"))
        "runtimeOnly"(project(":repository-staging"))
        "runtimeOnly"(project(":repository-review"))
        "testImplementation"(project(":repository-staging"))
        "testImplementation"(project(":repository-review"))
        "api"(jackson)
        "api"(slf4j)
        "api"(mcpCore)
        "api"(mcpJackson)
        "implementation"(tomcatEmbedCore)
        "testImplementation"(junit)
        "testImplementation"(assertj)
        "testRuntimeOnly"(junitLauncher)
    }
    tasks.named<Test>("test") {
        useJUnitPlatform { excludeTags("integration") }
    }
    val testSourceSet = extensions.getByType<SourceSetContainer>().named("test")
    tasks.register<Test>("integrationTest") {
        description = "Runs MCP tests that require an authenticated Codex executable."
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        testClassesDirs = testSourceSet.get().output.classesDirs
        classpath = testSourceSet.get().runtimeClasspath
        useJUnitPlatform { includeTags("integration") }
        shouldRunAfter(tasks.named("test"))
    }
}

val stageRuntime = tasks.register<Sync>("stageRuntime") {
    dependsOn(":tavall-function-catalog-mcp-runtime:jar")
    into(layout.projectDirectory.dir("distribution"))
    from(project(":tavall-function-catalog-mcp-runtime").tasks.named<Jar>("jar").flatMap { it.archiveFile }) {
        rename { "application.jar" }
    }
    into("libs") {
        from(project(":tavall-function-catalog-mcp-runtime").configurations.named("runtimeClasspath"))
    }
}

tasks.named("assemble") { dependsOn(stageRuntime) }