plugins { id("com.android.library") }
android {
    namespace = "dev.hificontrol.n6launcher"
    compileSdk = 36
    lint { lintConfig = file("lint.xml") }
    defaultConfig {
        minSdk = 31
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Pinned with the Launcher3/Android 12 media-session integration. Upgrade and
    // test local/remote media sessions separately, not to silence an availability hint.
    //noinspection GradleDependency
    implementation("androidx.media:media:1.0.0")
}
