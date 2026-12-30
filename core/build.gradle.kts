// Módulo Kotlin puro: domínio + solver. Não pode depender de nada do Android.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.ojalgo)
    // JSON de importação, exportação e backup. Kotlin puro, sem Android.
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

tasks.test {
    useJUnit()
    // Os testes leem os exemplos de docs/: mudou o exemplo, o teste roda de novo.
    inputs.files("../docs/exemplo-alimentos.json", "../docs/exemplo-ficha.json", "../docs/formatos.md")
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}
