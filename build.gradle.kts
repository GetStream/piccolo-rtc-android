import javax.inject.Inject

plugins {
    id("com.vanniktech.maven.publish") version "0.37.0"
    id("signing")
}

repositories {
    gradlePluginPortal()
    google()
    mavenCentral()
}

val mavenGroupId = "io.getstream.piccolo"
val mavenArtifactId = "piccolo-rtc-android"
val kotlinStdlibVersion = providers.gradleProperty("piccoloKotlinStdlibVersion").get()

private val isSnapshot = project.findProperty("SNAPSHOT")?.toString()?.toBoolean() == true

// The AAR is downloaded from the upstream GetStream/PiccoloRTC release at publish time and is
// never committed. CI passes its path; the default is where the workflow puts it.
private val baseVersion = project.version.toString()
val aarFile = file(
    providers.gradleProperty("piccoloAar").getOrElse("artifacts/piccolo-$baseVersion.aar")
)

// Where to publish: "streamRepo", "central", or both, comma-separated. CI always passes it.
// streamRepo stages a Maven-2 tree under build/staged-repo for a separate upload job.
private val publishTargets = providers.gradleProperty("streamPublishTargets")
    .getOrElse("streamRepo")
    .split(",")
    .map(String::trim)
    .filter(String::isNotEmpty)
    .toSet()

require(publishTargets.isNotEmpty() && (publishTargets - setOf("central", "streamRepo")).isEmpty()) {
    "'streamPublishTargets' must be a comma-separated subset of central, streamRepo but was '$publishTargets'"
}

if (isSnapshot) {
    version = "$baseVersion-SNAPSHOT"
}

tasks.register("verifyAar") {
    doLast {
        if (!aarFile.exists()) {
            throw GradleException("${aarFile.path} not found.")
        }
        println("AAR file verified: ${aarFile.absolutePath}")
        println("   Size: ${aarFile.length()} bytes")
    }
}

// This project only contains a pre-built AAR, no source code, so both jars are empty.
val androidSourcesJar = tasks.register<Jar>("androidSourcesJar") {
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    archiveBaseName.set(mavenArtifactId)
    archiveClassifier.set("sources")
}

val javadocJar = tasks.register<Jar>("javadocJar") {
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    archiveBaseName.set(mavenArtifactId)
    archiveClassifier.set("javadoc")
}

private fun Provider<Jar>.archivePath() = flatMap(Jar::getArchiveFile).get().asFile.absolutePath

// A component for the pre-built AAR with the same dependency as the upstream publication, so the
// POM has kotlin-stdlib in compile scope and the Gradle module metadata has it in both variants.
abstract class ComponentFactory @Inject constructor(val factory: SoftwareComponentFactory)

val piccoloDependencies = configurations.create("piccoloDependencies") {
    isCanBeConsumed = false
    isCanBeResolved = false
}
dependencies {
    piccoloDependencies("org.jetbrains.kotlin:kotlin-stdlib:$kotlinStdlibVersion")
}

val prebuiltAarComponent = objects.newInstance<ComponentFactory>().factory.adhoc("prebuiltAar").also { component ->
    fun prebuiltAarElements(name: String, usage: String) = configurations.create(name) {
        isCanBeConsumed = true
        isCanBeResolved = false
        extendsFrom(piccoloDependencies)
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(usage))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named("aar"))
        }
        outgoing {
            artifact(aarFile) {
                type = "aar"
                extension = "aar"
            }
        }
    }
    component.addVariantsFromConfiguration(prebuiltAarElements("apiElements", Usage.JAVA_API)) {
        mapToMavenScope("compile")
    }
    component.addVariantsFromConfiguration(prebuiltAarElements("runtimeElements", Usage.JAVA_RUNTIME)) {
        mapToMavenScope("runtime")
    }
}

tasks.register("printAllArtifacts") {
    dependsOn(androidSourcesJar, javadocJar)

    doLast {
        println("Artifacts that will be published:")
        println("   Group ID: $mavenGroupId")
        println("   Artifact ID: $mavenArtifactId")
        println("   Version: ${project.version}")
        println("   Dependency: org.jetbrains.kotlin:kotlin-stdlib:$kotlinStdlibVersion")
        println("")
        println("   Main AAR: ${aarFile.absolutePath} (${aarFile.length()} bytes)")
        println("   Sources JAR: ${androidSourcesJar.archivePath()}")
        println("   Javadoc JAR: ${javadocJar.archivePath()}")
        println("")
        println("   Repositories: ${publishTargets.joinToString()}")
        println("   Signing: ${if (isSnapshot) "Disabled (SNAPSHOT)" else "Required"}")
    }
}

mavenPublishing {
    if ("central" in publishTargets) {
        publishToMavenCentral(automaticRelease = !isSnapshot)
    }

    coordinates(
        groupId = mavenGroupId,
        artifactId = mavenArtifactId,
        version = project.version.toString()
    )

    pom {
        name.set("PiccoloRTC")
        description.set(
            "PiccoloRTC client for Android: QUIC / TLS-TCP / WSS signaling and media with plain libopus"
        )
        url.set("https://github.com/GetStream/PiccoloRTC")

        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }

        developers {
            developer {
                id.set("getstream")
                name.set("Stream")
                email.set("support@getstream.io")
            }
        }

        scm {
            connection.set("scm:git:git://github.com/GetStream/piccolo-rtc-android.git")
            developerConnection.set("scm:git:ssh://github.com:GetStream/piccolo-rtc-android.git")
            url.set("https://github.com/GetStream/piccolo-rtc-android")
        }
    }
}

if ("streamRepo" in publishTargets) {
    publishing {
        repositories {
            maven {
                name = "streamRepoStaging"
                url = layout.buildDirectory.dir("staged-repo").get().asFile.toURI()
            }
        }
    }
}

// Create the publication by hand: the pre-built AAR is not configurable through the
// maven.publish plugin.
afterEvaluate {
    publishing {
        publications.create<MavenPublication>("piccolo") {
            from(prebuiltAarComponent)
            pom.packaging = "aar"
            artifact(androidSourcesJar)
            artifact(javadocJar)
        }
    }

    if (!isSnapshot) {
        signing {
            sign(publishing.publications)
        }
    }
}

tasks.named("publish") {
    dependsOn("verifyAar")
}
