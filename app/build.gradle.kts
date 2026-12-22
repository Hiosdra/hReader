import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties
import java.security.MessageDigest
import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class DownloadEmbeddingModelTask : DefaultTask() {
    @get:Input
    abstract val files: MapProperty<String, String>

    @get:Input
    abstract val baseUrl: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun download() {
        val directory = outputDir.get().asFile.resolve("embedding").apply { mkdirs() }
        val token = System.getenv("HF_TOKEN")?.takeIf { it.isNotBlank() }
        files.get().forEach { (name, expectedSha256) ->
            val target = directory.resolve(name)
            if (target.isFile && target.sha256() == expectedSha256) return@forEach
            val partial = directory.resolve("$name.part")
            val connection = URI("${baseUrl.get()}/$name").toURL().openConnection() as HttpURLConnection
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            connection.instanceFollowRedirects = true
            val status = connection.responseCode
            if (status != 200) {
                logger.warn(
                    "EmbeddingGemma $name could not be downloaded (HTTP $status). " +
                        "Set HF_TOKEN for an account that accepted the Gemma terms; the app will build without story grouping."
                )
                directory.listFiles()?.forEach { it.delete() }
                return
            }
            connection.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(partial.sha256() == expectedSha256) { "Unexpected checksum for EmbeddingGemma $name" }
            check(partial.renameTo(target)) { "Could not move EmbeddingGemma $name into place" }
        }
    }

    private fun java.io.File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }
}

abstract class VerifyLocalArtifactTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val artifact: RegularFileProperty

    @get:Input
    abstract val expectedSha256: Property<String>

    @TaskAction
    fun verifyArtifact() {
        val file = artifact.get().asFile
        check(file.isFile && file.sha256() == expectedSha256.get()) {
            "Unexpected ${file.name}; update the pinned checksum only with an intentional dependency review"
        }
    }

    private fun java.io.File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.sentry.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.androidx.baselineprofile)
}


// Signing credentials come from keystore/keystore.properties locally and from
// environment variables on CI. Release builds stay unsigned when neither is
// present, so a plain checkout still builds.
val keystorePropertiesFile = rootProject.file("keystore/keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

fun signingValue(key: String): String? =
    (System.getenv(key) ?: keystoreProperties.getProperty(key))?.takeIf { it.isNotBlank() }

// Providers keep environment-backed values visible to Gradle's configuration cache. In
// particular, a cached debug configuration must not reuse an APK's old or empty DSN.
val sentryDsn = providers.environmentVariable("SENTRY_DSN")
    .orElse(providers.gradleProperty("sentryDsn"))
    .orElse("")
val sentryAuthToken = providers.environmentVariable("SENTRY_AUTH_TOKEN").orElse("")
val sentryOrg = providers.environmentVariable("SENTRY_ORG").orElse("")
val sentryProject = providers.environmentVariable("SENTRY_PROJECT").orElse("")
val sentryUploadEnabled = sentryAuthToken
    .zip(sentryOrg) { authToken, org ->
        authToken.isNotBlank() && org.isNotBlank()
    }
    .zip(sentryProject) { credentialsPresent, project ->
        credentialsPresent && project.isNotBlank()
    }

val releaseStoreFile = rootProject.file(
    signingValue("RELEASE_KEYSTORE_PATH") ?: "keystore/release.jks"
)
val releaseStorePassword = signingValue("RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("RELEASE_KEY_ALIAS")
val releaseKeyPassword = signingValue("RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFile.exists() &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

// The debug keystore is not a secret — Google fixes its password and alias — but
// it has to be the same everywhere, otherwise a CI build cannot update an app
// installed from a different build. CI decodes it from a secret; without the file
// AGP falls back to the local ~/.android/debug.keystore.
val debugStoreFile = rootProject.file(
    signingValue("DEBUG_KEYSTORE_PATH") ?: "keystore/debug.keystore"
)
val sherpaOnnxAar = layout.projectDirectory.file("libs/sherpa-onnx-1.13.4-arm64.aar")
val sherpaOnnxAarSha256 = "eaf71494b5246b5338091683868cfeed00b3a6325a893380f9c72f01224e6748"

android {
    namespace = "com.hiosdra.hreader"
    // core-ktx 1.19 and the other AndroidX bumps require API 37.
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.hiosdra.hreader"
        minSdk = 29
        targetSdk = 37
        versionCode = 2
        versionName = "1.1"
        resValue("string", "sentry_dsn", sentryDsn.get())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    }

    signingConfigs {
        if (debugStoreFile.exists()) {
            getByName("debug") {
                storeFile = debugStoreFile
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8 on: an unshrunk Compose build ships every unused library class and skips the
            // optimisation passes the runtime benefits most from.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.security=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
                    "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"
                )
            }
        }
    }
    androidResources {
        noCompress += listOf("tflite", "model")
    }
    packaging {
        jniLibs {
            excludes += setOf(
                "**/libgecko_embedding_model_jni.so",
                "**/libsqlite_vector_store_jni.so",
                "**/libtext_chunker_jni.so"
            )
            keepDebugSymbols += setOf(
                "**/libandroidx.graphics.path.so",
                "**/libonnxruntime.so",
                "**/libsherpa-onnx-c-api.so",
                "**/libsherpa-onnx-cxx-api.so",
                "**/libsherpa-onnx-jni.so",
                "**/liblitertlm_jni.so"
            )
        }
    }
    room {
        schemaDirectory("$projectDir/schemas")
        generateKotlin = true
    }
}

composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_metrics")
}

// Configure KSP to export Room schemas
ksp {
    arg("room.incremental", "true")
}

val downloadEmbeddingModel = tasks.register<DownloadEmbeddingModelTask>("downloadEmbeddingModel") {
    baseUrl.set(
        "https://huggingface.co/litert-community/embeddinggemma-300m/resolve/459f1d37fec9635eb1730ebdbc219bfc3226c8e7"
    )
    files.put(
        "embeddinggemma-300M_seq256_mixed-precision.tflite",
        "37115ef7bff76cd37dd86abe503ff511b1032bf85fc624a85c49c84899e92bc5"
    )
    files.put("sentencepiece.model", "d6daa52d93d7aad10e8388bd526c4e501d914b47177398d1d9621f1fe48438c7")
    outputs.cacheIf { false }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(downloadEmbeddingModel, DownloadEmbeddingModelTask::outputDir)
    }
}

val verifyLocalArtifacts = tasks.register<VerifyLocalArtifactTask>("verifyLocalArtifacts") {
    artifact.set(sherpaOnnxAar)
    expectedSha256.set(sherpaOnnxAarSha256)
}

tasks.named("preBuild") {
    dependsOn(verifyLocalArtifacts)
}

sentry {
    debug.set(false)
    org.set(sentryOrg)
    projectName.set(sentryProject)
    authToken.set(sentryAuthToken)
    includeProguardMapping.set(true)
    autoUploadProguardMapping.set(sentryUploadEnabled)
    uploadNativeSymbols.set(sentryUploadEnabled)
    autoUploadNativeSymbols.set(sentryUploadEnabled)
    includeNativeSources.set(false)
    includeSourceContext.set(false)
    tracingInstrumentation {
        enabled.set(false)
        logcat {
            enabled.set(false)
        }
    }
    autoInstallation {
        enabled.set(false)
    }
    includeDependenciesReport.set(false)
    telemetry.set(false)
}

dependencies {
    // AndroidX Core & Lifecycle
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)

    // Paging: the article list is read a page at a time rather than as one list in memory.
    implementation(libs.androidx.paging.runtime.ktx)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.room.paging)

    // Installs the shipped ART profile on first run; without it the baseline profile is inert.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // Compose BOM and related libraries
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)

    // Room Database
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    // Networking
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit.converter.moshi)
    implementation(libs.retrofit)

    // JSON Processing
    implementation(libs.moshi.kotlin)
    ksp(libs.moshi.kotlin.codegen)

    // Error reporting with native crash support, without the optional session-replay module.
    implementation(libs.sentry.android.core)
    implementation(libs.sentry.android.ndk)

    // Dependency Injection (Koin)
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose.navigation)
    implementation(libs.koin.androidx.workmanager)

    // Image Loading (Coil 3)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Coroutines
    implementation(libs.coroutines.android)

    // HTML Parsing
    implementation(libs.jsoup)
    implementation(libs.commons.compress)

    // On-device speech synthesis
    implementation(files(sherpaOnnxAar))

    // On-device Gemma inference
    implementation(libs.litert.lm.android)
    implementation(libs.localagents.rag) {
        exclude(group = "org.json", module = "json")
        exclude(group = "com.google.mediapipe", module = "tasks-genai")
    }
    implementation(libs.protobuf.javalite)

    // Testing - JUnit
    testImplementation(libs.junit)

    // Testing - Android
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)

    // Testing - Compose
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Testing - Architecture
    testImplementation(libs.archunit)
    testImplementation(libs.archunit.junit4)

    // MockK for mocking in unit tests
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)

    // Debug Tools
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

val releaseRuntimeDependencyReport = layout.buildDirectory.file(
    "reports/release-runtime-dependencies.txt"
)

tasks.register("writeReleaseRuntimeDependencyReport") {
    val report = releaseRuntimeDependencyReport
    val runtimeClasspath = configurations.named("releaseRuntimeClasspath")
    outputs.file(report)
    outputs.upToDateWhen { false }

    doLast {
        val dependencies = runtimeClasspath.get().incoming.resolutionResult.allComponents
            .mapNotNull { component -> component.id as? ModuleComponentIdentifier }
            .map { component -> "${component.group}:${component.module}:${component.version}" }
            .toSortedSet()
        report.get().asFile.apply {
            parentFile.mkdirs()
            writeText(dependencies.joinToString(separator = "\n", postfix = "\n"))
        }
    }
}
