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
        val abi = (project.findProperty("abi") as String?) ?: "arm64-v8a"      // x86_64 solo para el Android simulado de las pruebas
        ndk { abiFilters += abi }
        buildConfigField("boolean", "PRUEBA", (abi != "arm64-v8a").toString())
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
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("jat")
        }
        getByName("debug") { signingConfig = signingConfigs.getByName("jat") }
    }

    buildFeatures { buildConfig = true }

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
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")   // motor de los modelos
}
