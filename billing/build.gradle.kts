import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { id("org.jetbrains.kotlin.jvm") }

// Only what a bill and the user's own meter photos can feed. prepaid and rights need payment
// messages and power cut records, which the app does not read, so they are not built in.
val modules = listOf("tariff", "xray", "usage", "savings", "complaint")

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
