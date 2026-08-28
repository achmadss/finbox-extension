package dev.achmad.finbox.gradle

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

/** Must match GENERATED_PACKAGE/GENERATED_CLASS in ExtensionProcessor. */
private const val GENERATED_CLASS = "dev.achmad.finbox.extension.generated.GeneratedExtension"

/**
 * Builds a finbox extension APK:
 * - Android application module, no launcher activity
 * - Manifest declares the `dev.achmad.finbox.extension` feature, the
 *   `finbox.extension.lib` metadata and a fixed `finbox.extension.class`
 * - Icon comes from the module's own `src/main/res/mipmap-<density>`; the app
 *   reads it straight out of the APK
 * - `compileOnly` against the published extension API, which the app provides at
 *   runtime (pinned per API version by finbox.apiRef.<version> in gradle.properties)
 * - Copies the release APK to `repo/apk/finbox-<module>-<version>.apk`
 */
class FinboxExtensionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            // AGP 9 has built-in Kotlin support; no kotlin.android plugin needed.
            pluginManager.apply("com.android.application")
            pluginManager.apply("com.google.devtools.ksp")

            val finbox = extensions.create<FinboxExtension>("finbox")
            // Read lazily: finbox { } has not been evaluated when the plugin
            // applies, so the extension's own libVersion is not known yet.
            val libVersionOf = { finbox.libVersion }
            val apiRefOf = { version: String ->
                providers.gradleProperty("finbox.apiRef.$version").orNull
                    ?: throw GradleException(
                        "No pin for extension API $version. Add finbox.apiRef.$version to gradle.properties.",
                    )
            }

            configure<ApplicationExtension> {
                namespace = "dev.achmad.finbox.extension"
                compileSdk = 36
                defaultConfig {
                    minSdk = 26
                    applicationId = "dev.achmad.finbox.extension.${project.name}"
                }
                testOptions {
                    unitTests.isReturnDefaultValues = true
                }
                buildTypes {
                    release {
                        isMinifyEnabled = false
                        signingConfig = signingConfigs.getByName("debug")
                    }
                }
                sourceSets.getByName("main").manifest.srcFile(
                    layout.buildDirectory.file("generated/manifest/AndroidManifest.xml"),
                )
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_11
                    targetCompatibility = JavaVersion.VERSION_11
                }
            }

            // defaultConfig is read eagerly, before finbox {} is evaluated. The
            // variant API is lazy, so the APK carries the real version.
            configure<ApplicationAndroidComponentsExtension> {
                onVariants { variant ->
                    variant.outputs.forEach { output ->
                        output.versionCode.set(providers.provider { finbox.versionCode })
                        output.versionName.set(providers.provider { finbox.versionName(finbox.libVersion) })
                    }
                }
            }

            extensions.findByType(KotlinAndroidProjectExtension::class.java)?.compilerOptions {
                jvmTarget.set(JvmTarget.JVM_11)
            }

            val generateManifest = tasks.register("generateFinboxManifest") {
                inputs.property("libVersion", providers.provider { finbox.libVersion })
                val manifestFile = layout.buildDirectory.file("generated/manifest/AndroidManifest.xml")
                inputs.property("name", providers.provider { finbox.name })
                inputs.property("country", providers.provider { finbox.country })
                outputs.file(manifestFile)
                doLast {
                    val file = manifestFile.get().asFile
                    file.parentFile.mkdirs()
                    file.writeText(manifest(finbox, finbox.libVersion))
                }
            }
            tasks.named("preBuild").configure { dependsOn(generateManifest) }

            val copyApk = tasks.register("copyReleaseApk") {
                val apkFile = layout.buildDirectory.file("outputs/apk/release/${project.name}-release.apk")
                val outFile = rootProject.layout.projectDirectory
                    .dir("repo/apk")
                    // The module directory names the APK. It was `provider`, a
                    // third identifier that only ever repeated this string.
                    .file(providers.provider { "finbox-${project.name}-${finbox.versionName(finbox.libVersion)}.apk" })
                inputs.file(apkFile)
                outputs.file(outFile)
                doLast {
                    outFile.get().asFile.parentFile.mkdirs()
                    apkFile.get().asFile.copyTo(outFile.get().asFile, overwrite = true)
                }
            }
            afterEvaluate {
                if (finbox.name.isBlank()) throw GradleException("finbox { name } must be set")
                if (finbox.country.isBlank()) throw GradleException("finbox { country } must be set")
                if (finbox.libVersion !in FinboxExtension.VALID_LIB_VERSIONS) {
                    throw GradleException(
                        "finbox { libVersion } is '${finbox.libVersion}'; valid: " +
                            FinboxExtension.VALID_LIB_VERSIONS.joinToString(),
                    )
                }
                if (finbox.versionCode < 1) throw GradleException("finbox { versionCode } must be >= 1")
                tasks.named("assembleRelease").configure { finalizedBy(copyApk) }
            }

            val deps = dependencies
            // afterEvaluate, because which API this resolves against is the
            // extension's own libVersion and finbox { } has not run yet.
            afterEvaluate {
                val api = "com.github.achmadss:finbox-android:${apiRefOf(libVersionOf())}"
                deps.add("compileOnly", api)
                // Tests run on the JVM with no app, so compileOnly won't do here.
                deps.add("testImplementation", api)
            }
            // Everything here is compileOnly: the app ships these at runtime. The
            // stdlib is explicit because a published AAR brings none along.
            deps.add("compileOnly", "org.jetbrains.kotlin:kotlin-stdlib:2.4.10")
            deps.add("ksp", project(":compiler"))
            // Unit tests hold no @Extension class, so running KSP there only fails.
            tasks.matching { it.name.startsWith("ksp") && it.name.contains("UnitTest") }
                .configureEach { enabled = false }
            deps.add("compileOnly", "com.squareup.okhttp3:okhttp:5.1.0")
            deps.add("compileOnly", "org.jsoup:jsoup:1.18.3")
            deps.add("compileOnly", "org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            deps.add("compileOnly", "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")

            deps.add("testImplementation", "org.jetbrains.kotlin:kotlin-stdlib:2.4.10")
            deps.add("testImplementation", "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            deps.add("testImplementation", "org.jsoup:jsoup:1.18.3")
            deps.add("testImplementation", "junit:junit:4.13.2")
        }
    }

    private fun manifest(finbox: FinboxExtension, libVersion: String): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
            <uses-feature
                android:name="dev.achmad.finbox.extension"
                android:required="true" />
            <application android:icon="@mipmap/ic_launcher">
                <meta-data
                    android:name="finbox.extension.lib"
                    android:value="$libVersion" />
                <meta-data
                    android:name="finbox.extension.class"
                    android:value="$GENERATED_CLASS" />
                <meta-data
                    android:name="finbox.extension.name"
                    android:value="${finbox.name}" />
                <meta-data
                    android:name="finbox.extension.country"
                    android:value="${finbox.country}" />
            </application>
        </manifest>
    """.trimIndent()
}
