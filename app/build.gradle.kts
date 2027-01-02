plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// No GitHub Actions o número do build vira versionCode, para toda build nova instalar por cima.
val ciBuildNumber: Int? = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull()

// Assinatura: por padrão usa o keystore de debug versionado em keystore/ (ver keystore/README.md).
// Se as variáveis abaixo existirem (secrets no Actions), usa um keystore privado no lugar.
val privateKeystoreFile: String? = providers.environmentVariable("STIGLER_KEYSTORE_FILE").orNull?.takeIf { it.isNotBlank() }
val privateKeystorePassword: String? = providers.environmentVariable("STIGLER_KEYSTORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }

// Capturas de tela do kit do Stig (Roborazzi + Robolectric): opcionais, porque baixam o Android
// do Robolectric e são lentas. Só existem com -Pcapturas:
//   ./gradlew :app:testDebugUnitTest -Pcapturas --tests '*Capturas*'
// Os PNGs saem em app/build/capturas/. Sem a propriedade, nada disto entra no build.
val capturas: Boolean = providers.gradleProperty("capturas").isPresent

android {
    namespace = "app.stigler"
    // As bibliotecas Compose atuais exigem compilar contra a API 37.1 ou mais nova.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.stigler"
        minSdk = 26
        targetSdk = 37
        versionCode = ciBuildNumber ?: 1
        versionName = "0.1.0" + (ciBuildNumber?.let { "-b$it" } ?: "-local")
    }

    signingConfigs {
        getByName("debug") {
            if (privateKeystoreFile != null && privateKeystorePassword != null) {
                storeFile = file(privateKeystoreFile)
                storePassword = privateKeystorePassword
                keyAlias = "stigler"
                keyPassword = privateKeystorePassword
            } else {
                storeFile = rootProject.file("keystore/stigler-debug.p12")
                storePassword = "android"
                keyAlias = "stigler"
                keyPassword = "android"
            }
            storeType = "pkcs12"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // As capturas de tela (Robolectric) precisam dos recursos do app, como a fonte Archivo.
    testOptions {
        unitTests {
            isIncludeAndroidResources = capturas
        }
    }

    // O código das capturas mora fora das pastas padrão de teste para não entrar no build normal.
    if (capturas) {
        sourceSets.getByName("test").kotlin.directories.add("src/test/capturas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

if (capturas) {
    tasks.withType<Test>().configureEach {
        systemProperty("roborazzi.test.record", "true")
        maxHeapSize = "2g"
    }
}

// O esquema do banco é versionado: as migrações da Fase 2 partem dele.
room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.glance.appwidget)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.bundled)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    if (capturas) {
        testImplementation(libs.robolectric)
        testImplementation(libs.roborazzi)
        testImplementation(libs.roborazzi.compose)
        // O fluxo do app inteiro em teste: SQLite do Android (o Robolectric não carrega o SQLite embutido) e toque simulado.
        testImplementation(libs.androidx.sqlite.framework)
        testImplementation(libs.androidx.compose.ui.test.junit4)
        debugImplementation(libs.androidx.compose.ui.test.manifest)
    }
}
