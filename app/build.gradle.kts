import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Product IDs come from gradle.properties / CI so release builds never ship test SKUs.
val billingProps = Properties().apply {
    val f = rootProject.file("billing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun prop(key: String, fallback: String): String =
    (billingProps.getProperty(key) ?: providers.gradleProperty(key).orNull ?: fallback)

// Optionally redirect build output (e.g. to a local disk when the checkout
// lives on a slow network filesystem). CI and normal checkouts use the default.
System.getenv("TIDELINE_BUILD_DIR")?.let { layout.buildDirectory.set(file(it)) }

android {
    namespace = "app.tideline.cleaner"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.tideline.cleaner"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        resourceConfigurations += listOf("en")

        buildConfigField("String", "SKU_MONTHLY", "\"${prop("sku.monthly", "tideline_premium_monthly")}\"")
        buildConfigField("String", "SKU_YEARLY", "\"${prop("sku.yearly", "tideline_premium_yearly")}\"")
        buildConfigField("String", "SKU_LIFETIME", "\"${prop("sku.lifetime", "tideline_premium_lifetime")}\"")
        buildConfigField("long", "OFFLINE_GRACE_MS", "604800000L") // 7 days
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
            // Debug lets a tester exercise gated UI without a live Play account.
            buildConfigField("boolean", "ALLOW_DEBUG_ENTITLEMENT_TOGGLE", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "ALLOW_DEBUG_ENTITLEMENT_TOGGLE", "false")
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isMinifyEnabled = false
            buildConfigField("boolean", "ALLOW_DEBUG_ENTITLEMENT_TOGGLE", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE.md", "META-INF/LICENSE-notice.md")
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // The build box has 2 GB of RAM: keep the test JVM small and
                // fork per class so Robolectric sandboxes never accumulate.
                it.maxHeapSize = "520m"
                it.forkEvery = 3
                it.jvmArgs("-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1")
                // Optional: point Robolectric at a pre-downloaded android-all jar
                // (useful on offline or network-filesystem builds). CI leaves this
                // unset and lets Robolectric fetch what it needs.
                System.getenv("TIDELINE_ROBO_DIR")?.let { roboDir ->
                    it.systemProperty("robolectric.offline", "true")
                    it.systemProperty("robolectric.dependency.dir", roboDir)
                }
            }
        }
    }
    // Room schema exports enable migration tests.
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    lint {
        warningsAsErrors = false
        abortOnError = true
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.security:security-crypto:1.0.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    implementation("com.android.billingclient:billing-ktx:7.0.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.room:room-testing:2.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.work:work-testing:2.9.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.work:work-testing:2.9.1")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
}
