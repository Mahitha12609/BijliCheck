import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { id("org.jetbrains.kotlin.jvm") }

// All modules are built in. Prepaid and rights are fed by pasted SMS text and user-entered
// cut records; the app never reads messages or contacts itself.
val modules = listOf("tariff", "xray", "usage", "savings", "complaint", "prepaid", "rights")

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
    sourceSets {
        main { kotlin.setSrcDirs(modules.map { "$it/src/main/kotlin" }) }
        // The PDF writer needs a desktop browser, so it is only compiled for its test.
        test { kotlin.setSrcDirs(modules.map { "$it/src/test/kotlin" } + "complaint/src/jvm/kotlin" + "src/test/kotlin") }
    }
}

dependencies { testImplementation(libs.junit) }
