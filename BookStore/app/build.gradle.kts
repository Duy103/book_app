plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.kapt)
}

android {
    namespace = "com.pro.book"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pro.book"
        minSdk = 23
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("int", "ZP_APP_ID", "553")
        buildConfigField("String", "ZP_CREATE_ORDER_URL", "\"https://sb-openapi.zalopay.vn/v2/create\"")
        buildConfigField("String", "ZP_APP_KEY", "\"9phuAOYhan4urywHTh0ndEXiV3pKHr5Q\"")
        // Gemini API key (read from env GOOGLE_GEMINI_API_KEY or gradle.properties GEMINI_API_KEY)
        val geminiKey = System.getenv("GOOGLE_GEMINI_API_KEY")
            ?: (project.findProperty("GEMINI_API_KEY") as String? ?: "")
        buildConfigField("String", "GEMINI_API_KEY", "\"${geminiKey}\"")

    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    packaging {
        resources {
            excludes += "/META-INF/*"
        }
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.database)
    implementation(libs.firebase.auth)
    implementation(libs.glide)
    implementation(libs.material.dialogs)
    implementation(libs.circleimageview)
    implementation(libs.circleindicator)
    implementation(libs.gson)
    implementation(libs.room)
    implementation(libs.core.ktx)
    kapt(libs.room.compiler)
    implementation(libs.eventbus)

    // ZaloPay libs (local)
    implementation(fileTree(mapOf(
        "dir" to "C:\\Users\\ADMIN\\Desktop\\ZaloPayLibs",
        "include" to listOf("*.aar", "*.jar")
    )))

    implementation("pl.droidsonroids.gif:android-gif-drawable:1.2.29")


    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)}
