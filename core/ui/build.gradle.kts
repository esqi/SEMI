plugins {
    alias(libs.plugins.semiKmpCompose)
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.core.model)
        api(projects.core.domain)
    }
    sourceSets.androidMain.dependencies {
        implementation(libs.androidx.activity.compose)
    }
}
