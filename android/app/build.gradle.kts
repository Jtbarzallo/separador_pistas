// Separador de Pistas JAT — cómo se arma la APK
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// número de versión = número de compilación en GitHub (sube solo en cada versión)
val numero = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "ec.jat.separadorpistas"
    compileSdk = 35

    defaultConfig {
        applicationId = "ec.jat.separadorpistas"
        minSdk = 26
        targetSdk = 34
        versionCode = numero
        versionName = "1.0.$numero"
        // el separador trae su motor (ONNX Runtime): solo celulares de 64 bits (como el Redmi Note 11)
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // misma llave que el Reproductor JAT: las actualizaciones se instalan encima
    signingConfigs {
        create("jat") {
            storeFile = file("jat.keystore")
            storePassword = "jatdatos"
            keyAlias = "jat"
            keyPassword = "jatdatos"
            storeType = "PKCS12"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("jat")
        }
        getByName("debug") { signingConfig = signingConfigs.getByName("jat") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.work:work-runtime:2.9.1")       // 📶 voces con WiFi en segundo plano
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")   // motor de los modelos
}
