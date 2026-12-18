plugins { id("com.android.library") }
android {
    namespace = "dev.hificontrol.n6launcher"
    compileSdk = 36
    defaultConfig {
        minSdk = 31
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies { implementation("androidx.media:media:1.0.0") }
