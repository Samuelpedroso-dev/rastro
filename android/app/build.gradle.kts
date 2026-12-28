plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "dev.samuelpedroso.rastro"
    compileSdk = 35
    defaultConfig { applicationId = "dev.samuelpedroso.rastro"; minSdk = 29; targetSdk = 35; versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt(); versionName = "1.0.$versionCode" }
    signingConfigs { create("fixa") { storeFile = file("rastro.keystore"); storePassword = "android"; keyAlias = "rastro"; keyPassword = "android" } }
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("fixa") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
