@file:OptIn(ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    id("module.publication")
}

kotlin {
    explicitApi()

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    applyDefaultHierarchyTemplate()

    android {
        namespace = "com.mohamedrejeb.richeditor.compose"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        withHostTestBuilder {}.configure { isIncludeAndroidResources = true }

        optimization {
            consumerKeepRules.apply {
                publish = true
                file("proguard-rules.pro")
            }
        }

        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    js {
        browser {
            testTask {
                enabled = false
            }
        }
        binaries.executable()
    }

    wasmJs {
        browser {
            testTask {
                enabled = true
            }
        }
        binaries.executable()
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets.commonMain.dependencies {
        implementation(libs.compose.runtime)
        implementation(libs.compose.foundation)
        implementation(libs.compose.material)
        implementation(libs.compose.material3)

        // RichTextStreamState takes a Flow
        api(libs.kotlinx.coroutines.core)

        // HTML parsing library
        implementation(libs.ksoup.html)
        implementation(libs.ksoup.entities)

        // Markdown parsing library
        implementation(libs.jetbrains.markdown)
    }

    sourceSets.commonTest.dependencies {
        implementation(kotlin("test"))
        implementation(libs.compose.ui.test)
    }

    sourceSets.named("desktopTest").dependencies {
        implementation(libs.compose.ui.test.junit4)
        implementation(compose.desktop.currentOs)
        // Prototype only: formula and diagram libraries of others, in the slots of the viewer.
        implementation("io.github.huarangmeng:latex-renderer:1.9.1")
        implementation("io.github.huarangmeng:latex-fonts-katex:1.9.1")
        implementation("io.github.huarangmeng:diagram-render:1.1.0")
    }
}

kotlin.sourceSets.named("androidHostTest") { dependencies {
    implementation("junit:junit:4.13.2")
    implementation("org.robolectric:robolectric:4.18.1")
    implementation("androidx.activity:activity-compose:1.13.0")
} }
tasks.withType<Test>().configureEach { if ("Host" in name) {
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2"); maxHeapSize = "3g"
    testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    listOf("https.proxyHost","https.proxyPort","http.nonProxyHosts","javax.net.ssl.trustStore","javax.net.ssl.trustStoreType").forEach { k -> System.getProperty(k)?.let { v -> systemProperty(k, v) } } } }
