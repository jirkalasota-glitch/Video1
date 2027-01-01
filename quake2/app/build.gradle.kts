plugins {
    id("com.android.application")
}

val cisloSestaveni = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "cz.jirka.quake2"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "cz.jirka.quake2"
        minSdk = 26
        targetSdk = 35
        versionCode = cisloSestaveni
        versionName = "1.0.$cisloSestaveni"
        // arm64 a arm jsou telefony, x86_64 emulátor a Chromebooky
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release")
                targets += listOf("SDL3-shared", "main", "game", "ref_gles3")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Java část SDL se bere přímo ze stažených zdrojů, aby vždy seděla k nativní knihovně.
    sourceSets["main"].java.srcDir("../zdroje/SDL/android-project/app/src/main/java")

    signingConfigs {
        create("vlastni") {
            storeFile = file("podpis.keystore")
            storePassword = "android"
            keyAlias = "quake2"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("vlastni")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    lint { abortOnError = false; checkReleaseBuilds = false }
}
