plugins {
    `kotlin-dsl`
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.compose.compilerGradlePlugin)
    compileOnly(libs.kover.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("semiKmpLibrary") {
            id = "semi.kmp.library"
            implementationClass = "SemiKmpLibraryConventionPlugin"
        }
        register("semiKmpCompose") {
            id = "semi.kmp.compose"
            implementationClass = "SemiKmpComposeConventionPlugin"
        }
        register("semiKmpFeature") {
            id = "semi.kmp.feature"
            implementationClass = "SemiFeatureConventionPlugin"
        }
    }
}
