import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Developer-owned OAuth client ids for AniList / MyAnimeList (public identifiers, never client secrets).
// Resolution order: -PANILIST_CLIENT_ID=… on the command line, gradle.properties (project or ~/.gradle),
// local.properties (git-ignored), then an environment variable. Left empty, the app builds fine and the
// Accounts page simply says sign-in isn't configured in this build.
val localProps = Properties().apply {
    val f = rootProject.layout.projectDirectory.file("local.properties").asFile
    if (f.exists()) f.inputStream().use { load(it) }
}

fun oauthId(name: String): String =
    listOf(providers.gradleProperty(name).orNull, localProps.getProperty(name), providers.environmentVariable(name).orNull)
        .firstOrNull { !it.isNullOrBlank() }.orEmpty()
        .trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }

android {
    namespace = "com.raman.coverflix"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kirin.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 9
        versionName = "0.1.8"

        buildConfigField("String", "ANILIST_CLIENT_ID", "\"${oauthId("ANILIST_CLIENT_ID")}\"")
        buildConfigField("String", "MAL_CLIENT_ID", "\"${oauthId("MAL_CLIENT_ID")}\"")
        buildConfigField("String", "OPENSUBTITLES_API_KEY", "\"${oauthId("OPENSUBTITLES_API_KEY")}\"")
    }

    buildTypes {
        release {
            // Code shrinking stays off: plugins look up the app's classes by name.
            optimization {
                enable = false
            }
            // Signed with the same key as the debug builds, so the APK installs the way they did.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // Lint's extra release check must not stop the APK from being built.
    lint {
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // CloudStream's library and its dependencies ship overlapping META-INF entries.
    packaging {
        resources {
            excludes += listOf(
                "META-INF/*.kotlin_module", "META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties",
                "META-INF/*.version", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            )
        }
    }
}

// CloudStream .cs3 plugins built against the current CloudStream API call kotlinx.coroutines 1.11 entry points.
configurations.configureEach {
    resolutionStrategy {
        force("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation("androidx.webkit:webkit:1.14.0")
    implementation(libs.androidx.lifecycle.runtime.ktx)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.exoplayer.rtsp)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)

    implementation("io.coil-kt:coil-compose:2.7.0")
    // Background checks for release / trending / new-episode notifications
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("com.google.zxing:core:3.5.3")
    // progressive backdrop blur for the top / bottom bars (falls back to a plain scrim below Android 12)
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    // okhttp 5.3.2 is what CloudStream's NiceHttp resolves to anyway; declare it so nothing is ambiguous.
    implementation("com.squareup.okhttp3:okhttp:5.3.2")

    // ── CloudStream plugin runtime: .cs3 files are DexClassLoaded against this library (GPL-3.0, see README) ──
    implementation("com.github.recloudstream.cloudstream:library:v4.8.0")
    compileOnly("com.fasterxml.jackson.module:jackson-module-kotlin:2.13.1") // DataStore shim (runtime copy comes with the library)
    compileOnly("com.github.Blatzar:NiceHttp:0.4.17")                        // `app` global; runtime copy comes with the library
    implementation("com.squareup.okhttp3:okhttp-brotli:5.3.2")
    implementation("com.squareup.okhttp3:okhttp-zstd:5.3.2")
    runtimeOnly("io.ktor:ktor-http:3.2.3") // used by extractors inside plugins

    // ── Torrent streaming for Stremio addons that return infoHash results (Torrentio etc.) ──
    implementation("org.libtorrent4j:libtorrent4j:2.1.0-31")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:2.1.0-31")
    implementation("org.libtorrent4j:libtorrent4j-android-arm:2.1.0-31")
    implementation("org.nanohttpd:nanohttpd:2.3.1")

    // ── Nuvio plugin scrapers (JavaScript) run in QuickJS ──
    implementation("io.github.dokar3:quickjs-kt:1.1.3")

    // ── Aniyomi extension runtime: the source API Reikai vendors (eu.kanade.tachiyomi.*) needs these, and the extensions
    //    (compiled against them) resolve them from the app ──
    implementation("com.github.mihonapp:injekt:91edab2317")
    implementation("io.reactivex:rxjava:1.3.8")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-okio:1.13.0")
    // Manga (Mihon) extensions: protobuf extension-store indexes and Mihon backup import
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.13.0")
}

tasks.configureEach {
    if (name.contains("AarMetadata")) {
        enabled = false
    }
}
