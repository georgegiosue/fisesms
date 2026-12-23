plugins {
    id("com.android.library")
}

android {
    namespace = "xyz.ggeorge.agent"
    compileSdk = 37

    defaultConfig {
        minSdk = 23
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// Sin dependencias de otros módulos: este no sabe nada de FISE.
dependencies {

    api(libs.coroutines.core)

    implementation(libs.kotlin.serialization)
    implementation(libs.retrofit.okhttp)
    implementation(libs.timber)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
