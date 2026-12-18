plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "cz.radimixx.trojka"
    compileSdk = 36

    defaultConfig {
        applicationId = "cz.radimixx.trojka"
        minSdk = 26
        targetSdk = 36
        // Každý build v GitHub Actions má vyšší číslo -> Google Play vždy přijme novou verzi.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
        versionName = "1.0"
    }

    buildTypes {
        debug {
            // Testovací APK (QR kód) se nainstaluje vedle verze z Google Play.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-test"
            resValue("string", "app_name", "Trojka TEST")
            buildConfigField("boolean", "TEST_HOOKS", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Release AAB se z CI bere nepodepsaný a podepisuje se upload klíčem mimo GitHub.
            resValue("string", "app_name", "Trojka")
            buildConfigField("boolean", "TEST_HOOKS", "false")
        }
        // Stejný (zmenšený R8) kód jako release, podepsaný debug klíčem -> smoke test v emulátoru.
        create("qa") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".qa"
            matchingFallbacks += listOf("release")
            resValue("string", "app_name", "Trojka QA")
            buildConfigField("boolean", "TEST_HOOKS", "true")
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

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // Google Play Billing (mikrotransakce)
    implementation("com.android.billingclient:billing:8.0.0")

    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
