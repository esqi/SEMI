import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.ReturnValueCheckerMode

class SemiKmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.android.kotlin.multiplatform.library")
        pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
        pluginManager.apply("org.jetbrains.kotlinx.kover")

        val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
        val derivedNamespace = "id.aktiadi.semi" + path
            .split(":")
            .filter { it.isNotBlank() }
            .joinToString(prefix = ".", separator = ".") { it.replace("-", "") }

        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(25)
            returnValueCheckerMode.set(ReturnValueCheckerMode.Full)
            compilerOptions {
                freeCompilerArgs.add("-Xexpect-actual-classes")
            }

            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryExtension>("androidLibrary") {
                namespace = derivedNamespace
                compileSdk {
                    version = release(libs.findVersion("android-compileSdk").get().requiredVersion.toInt()) {
                        minorApiLevel = libs.findVersion("android-compileSdkMinor").get().requiredVersion.toInt()
                    }
                }
                minSdk = libs.findVersion("android-minSdk").get().requiredVersion.toInt()

                withHostTestBuilder {
                    sourceSetTreeName = "test"
                }
            }

            iosArm64()
            iosSimulatorArm64()

            sourceSets.commonMain.dependencies {
                implementation(libs.findLibrary("kotlinx-coroutines-core").get())
                implementation(libs.findLibrary("kotlinx-serialization-json").get())
                implementation(libs.findLibrary("kotlinx-datetime").get())
            }

            sourceSets.commonTest.dependencies {
                implementation(libs.findLibrary("kotlin-test").get())
                implementation(libs.findLibrary("kotlinx-coroutines-test").get())
            }
        }
    }
}
