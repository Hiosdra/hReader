import java.util.Properties
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class PrepareTtsRuntime : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val archives: ConfigurableFileCollection

    @get:Input
    abstract val checksums: MapProperty<String, String>

    @get:OutputFile
    abstract val runtime: RegularFileProperty

    @TaskAction
    fun assemble() {
        val inputs = archives.files.associateBy { it.name }
        check(inputs.keys == checksums.get().keys)
        inputs.forEach { (name, file) ->
            check(file.sha256() == checksums.get().getValue(name)) { "Unexpected checksum for $name" }
        }
        ZipOutputStream(runtime.get().asFile.outputStream().buffered()).use { output ->
            output.setLevel(0)
            fun include(artifact: String, vararg entries: String) {
                ZipFile(inputs.values.single { it.name.startsWith(artifact) }).use { archive ->
                    for (entry in entries) {
                        val path = if (entry.endsWith(".so")) "jni/arm64-v8a/$entry" else entry
                        val target = if (artifact == "onnxruntime-android-1." && path == "classes.jar") {
                            "libs/onnxruntime.jar"
                        } else path
                        output.putNextEntry(ZipEntry(target).apply { time = 0L })
                        archive.getInputStream(checkNotNull(archive.getEntry(path))).use { it.copyTo(output) }
                        output.closeEntry()
                    }
                }
            }
            include("sherpa-onnx-", "AndroidManifest.xml", "classes.jar", "R.txt", "libsherpa-onnx-jni.so")
            include("onnxruntime-android-1.", "classes.jar", "libonnxruntime.so", "libonnxruntime4j_jni.so")
            include("onnxruntime-android-qnn-", "libonnxruntime_providers_qnn.so")
            val htpDrivers = htpDrivers(inputs.values.single { it.name.startsWith("qnn-runtime-") })
            include(
                "qnn-runtime-", "libQnnHtp.so", "libQnnSystem.so", "libQnnHtpPrepare.so",
                *htpDrivers
            )
        }
    }

    private fun htpDrivers(runtime: java.io.File): Array<String> {
        val driver = Regex("""jni/arm64-v8a/libQnnHtpV(\d+)(Stub|Skel)\.so""")
        val versions = ZipFile(runtime).use { archive ->
            archive.entries().asSequence()
                .mapNotNull { driver.matchEntire(it.name)?.groupValues?.get(1) }
                .toSortedSet()
        }
        check(versions.isNotEmpty()) { "No arm64 QNN HTP drivers" }
        return versions.flatMap { listOf("libQnnHtpV${it}Stub.so", "libQnnHtpV${it}Skel.so") }.toTypedArray()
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
val sherpaOnnxAar = layout.projectDirectory.file("libs/sherpa-onnx-1.13.8-arm64.aar")
val speechLibraries = configurations.create("speechLibraries") {
    isCanBeConsumed = false
    isTransitive = false
}

val buildsAppBundle = gradle.startParameter.taskNames.any { it.substringAfterLast(':').startsWith("bundle") }
val runsTtsBenchmark = providers.gradleProperty("android.testInstrumentationRunnerArguments.class")
    .orNull.orEmpty().split(',').any {
        it.substringBefore('#') in setOf(
            "com.hiosdra.hreader.adapter.tts.TtsEngineBenchmarkTest",
            "com.hiosdra.hreader.adapter.tts.NpuTtsEngineTest"
        )
    }

android {
    namespace = "com.hiosdra.hreader"
    // core-ktx 1.19 and the other AndroidX bumps require API 37.
    compileSdk = 37
    compileSdkMinor = 2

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
        debug {
            if (runsTtsBenchmark) applicationIdSuffix = ".ttsbenchmark"
        }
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
        aidl = true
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
    splits {
        abi {
            isEnable = !buildsAppBundle
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += setOf(
                "**/libgecko_embedding_model_jni.so",
                "**/libsqlite_vector_store_jni.so",
                "**/libtext_chunker_jni.so"
            )
            keepDebugSymbols += setOf(
                "**/libandroidx.graphics.path.so",
                "**/libonnxruntime.so",
                "**/libonnxruntime4j_jni.so",
                "**/libonnxruntime_providers_qnn.so",
                "**/libQnn*.so",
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

val prepareTtsRuntime = tasks.register<PrepareTtsRuntime>("prepareTtsRuntime") {
    archives.from(sherpaOnnxAar, speechLibraries)
    checksums.put("sherpa-onnx-1.13.8-arm64.aar", "6929d1fe06fcfb9f26a278a3374965add29f75b9b7cd2c90c7bcde141332a857")
    checksums.put("onnxruntime-android-1.32.0.aar", "8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628")
    checksums.put("onnxruntime-android-qnn-2.9.0.aar", "a232f448629c0207532193d72d16640c6f46eb5712cc5cdcfb63681278b2133a")
    checksums.put("qnn-runtime-2.53.0.aar", "19145be81c2a0d9d067a8b9570dbda29686946757f482337cff25fd8126bccb7")
    runtime.set(layout.buildDirectory.file("generated/tts/speech.aar"))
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
    implementation(libs.google.play.auth)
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
    speechLibraries(libs.onnxruntime.android)
    speechLibraries(libs.qnn.provider)
    speechLibraries(libs.qnn.runtime)
    implementation(files(prepareTtsRuntime.flatMap { it.runtime }))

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
        val dependencies = listOf(runtimeClasspath.get(), speechLibraries)
            .flatMap { it.incoming.resolutionResult.allComponents }
            .mapNotNull { component -> component.id as? ModuleComponentIdentifier }
            .map { component -> "${component.group}:${component.module}:${component.version}" }
            .toSortedSet()
        report.get().asFile.apply {
            parentFile.mkdirs()
            writeText(dependencies.joinToString(separator = "\n", postfix = "\n"))
        }
    }
}
