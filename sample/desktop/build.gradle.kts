import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.composeMultiplatform)
}

kotlin {
    jvm()

    sourceSets.jvmMain.dependencies {
        implementation(projects.sample.common)
        implementation(compose.desktop.currentOs)
    }
}

compose.desktop {
    application {
        mainClass = "MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "compose-richeditor"
            packageVersion = "1.0.0"

            macOS {
                jvmArgs(
                    "-Dapple.awt.application.appearance=system"
                )
            }
        }
    }
}
tasks.register<JavaExec>("renderScreenshots") {
    group = "documentation"
    description = "Renders sample screens to PNG in light and dark theme."
    val main = kotlin.jvm().compilations.getByName("main")
    classpath = main.output.allOutputs + checkNotNull(main.runtimeDependencyFiles)
    mainClass.set("ScreenshotsKt")
    args(layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
}
