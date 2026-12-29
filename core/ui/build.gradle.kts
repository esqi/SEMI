plugins {
    alias(libs.plugins.semiKmpCompose)
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.core.model)
        api(projects.core.domain)
    }
    sourceSets.androidMain.dependencies {
        implementation(libs.androidx.core.ktx)
        implementation(libs.androidx.exifinterface)
        implementation(libs.androidx.activity.compose)
        implementation(libs.androidx.credentials)
        implementation(libs.androidx.credentials.play.services.auth)
        implementation(libs.androidx.biometric)
        implementation(libs.googleid)
    }
}
