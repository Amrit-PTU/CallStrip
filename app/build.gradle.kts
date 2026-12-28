plugins {
    id("com.android.application")
}

android {
    namespace = "com.callstrip"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.callstrip.app"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // Personal app: the debug key lets this install over earlier builds.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
