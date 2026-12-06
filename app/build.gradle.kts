import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: environment variables (used by the GitHub release workflow) or a local,
// git-ignored keystore.properties file. See README → Releases.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)

// Screenshot tests (README images) only run with -Pscreenshots; they need Robolectric.
val screenshots = providers.gradleProperty("screenshots").isPresent

// The changelog and license are shown inside the app (About → What's new / License), and so are the
// Google Sheets setup guide and the script (Settings → Google Sheets setup → Copy / Share script).
abstract class BundleDocs : DefaultTask() {
    @get:InputFiles abstract val docs: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction fun copy() {
        val dir = output.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        docs.forEach { it.copyTo(dir.resolve(it.name), overwrite = true) }
    }
}

val bundleDocs = tasks.register<BundleDocs>("bundleDocs") {
    docs.from(
        rootProject.file("CHANGELOG.md"),
        rootProject.file("LICENSE"),
        rootProject.file("docs/google-sheets-setup.md"),
        rootProject.file("apps-script/Code.gs"),
    )
}

androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(bundleDocs, BundleDocs::output) }
}

val releaseKeystore = signingValue("CALLSYNC_KEYSTORE", "storeFile")
val releaseStorePassword = signingValue("CALLSYNC_KEYSTORE_PASSWORD", "storePassword")

android {
    namespace = "com.callsync.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.callsync.app"
        minSdk = 26
        targetSdk = 35
        // Release builds get these from the release version (1.2.3 -> code 10203).
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "dev"
    }

    signingConfigs {
        if (releaseKeystore != null && releaseStorePassword != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = releaseStorePassword
                keyAlias = signingValue("CALLSYNC_KEY_ALIAS", "keyAlias") ?: "callsync"
                keyPassword = signingValue("CALLSYNC_KEY_PASSWORD", "keyPassword") ?: releaseStorePassword
            }
        }
    }

    buildTypes {
        debug {
            // Test builds install next to the released app instead of replacing it.
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Call Sync (dev)")
        }
        release {
            isMinifyEnabled = false
            resValue("string", "app_name", "Call Sync")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    if (screenshots) {
        sourceSets["test"].java.srcDir("src/screenshotTest/java")
        testOptions.unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        resValues = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

if (screenshots) {
    dependencies {
        testImplementation("org.robolectric:robolectric:4.14.1")
        testImplementation("io.github.takahirom.roborazzi:roborazzi:1.39.0")
        testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.39.0")
        testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
        testImplementation("androidx.compose.ui:ui-test-junit4")
        debugImplementation("androidx.compose.ui:ui-test-manifest")
    }
    tasks.withType<Test>().configureEach {
        systemProperty("roborazzi.test.record", "true")
        systemProperty("screenshots.dir", rootProject.file("docs/screenshots").absolutePath)
    }
}
