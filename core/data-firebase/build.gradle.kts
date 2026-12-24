plugins {
    alias(libs.plugins.semiKmpLibrary)
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.core.domain)
        api(projects.core.model)
        implementation(project.dependencies.platform(libs.koin.bom))
        implementation(libs.koin.core)
        implementation(libs.gitlive.firebase.app)
        implementation(libs.gitlive.firebase.auth)
        implementation(libs.gitlive.firebase.firestore)
        implementation(libs.gitlive.firebase.analytics)
        implementation(libs.gitlive.firebase.crashlytics)
    }
}
