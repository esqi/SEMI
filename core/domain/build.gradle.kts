plugins {
    alias(libs.plugins.semiKmpLibrary)
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.core.model)
        implementation(project.dependencies.platform(libs.koin.bom))
        implementation(libs.koin.core)
    }
}
