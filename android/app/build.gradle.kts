import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: android/keystore.properties (gitignored) points at this project's own keystore; a
// machine without it (a fresh clone, a cloud session) falls back to the debug key in buildTypes.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

abstract class GenerateBuildInfo : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:InputFile
    abstract val projectLicense: RegularFileProperty

    @get:InputFile
    abstract val helpPage: RegularFileProperty

    @get:InputFile
    abstract val englishHelpPage: RegularFileProperty

    @TaskAction
    fun generate() {
        val directory = outputDir.get().asFile
        directory.mkdirs()
        directory.resolve("build-info.txt").writeText(System.currentTimeMillis().toString())
        projectLicense.get().asFile.copyTo(directory.resolve("LICENSE.txt"), overwrite = true)
        helpPage.get().asFile.copyTo(directory.resolve("help.html"), overwrite = true)
        englishHelpPage.get().asFile.copyTo(directory.resolve("help.en.html"), overwrite = true)
    }
}

android {
    namespace = "app.goultra.transfer"
    compileSdk = 36
    ndkVersion = "27.2.12479018"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "app.goultra.transfer"
        minSdk = 29 // WifiNetworkSpecifier, MediaStore without storage permission
        targetSdk = 35
        versionCode = 132
        versionName = "1.0.1"
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 drops the unused icons of material-icons-extended (otherwise +20 MB).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // The project's own key when android/keystore.properties is present, the debug key otherwise.
            signingConfig = if (keystoreProperties.isNotEmpty()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

androidComponents {
    onVariants { variant ->
        val task = tasks.register<GenerateBuildInfo>("generate${variant.name.replaceFirstChar { it.uppercase() }}BuildInfo") {
            outputDir.set(layout.buildDirectory.dir("generated/build-info/${variant.name}"))
            projectLicense.set(rootProject.layout.projectDirectory.file("../LICENSE"))
            helpPage.set(rootProject.layout.projectDirectory.file("../docs/help.html"))
            englishHelpPage.set(rootProject.layout.projectDirectory.file("../docs/help.en.html"))
            outputs.upToDateWhen { false }
        }
        variant.sources.assets?.addGeneratedSourceDirectory(task, GenerateBuildInfo::outputDir)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // In-app preview of files still on the camera (the system player cannot reach the camera's Wi-Fi).
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    // The preview's disk cache needs the standalone cache database (not pulled by exoplayer).
    implementation("androidx.media3:media3-database:1.11.1")
    // Colour over I-Log videos in the viewer: a LUT, brightness, saturation (GL effects in the player).
    implementation("androidx.media3:media3-effect:1.11.1")
    implementation("androidx.media3:media3-transformer:1.11.1")

    testImplementation("junit:junit:4.13.2")
    // Real org.json in JVM unit tests: the android.jar stub throws on every method.
    testImplementation("org.json:json:20240303")
}
