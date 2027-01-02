plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidKmpLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
    alias(libs.plugins.kover)
    alias(libs.plugins.detekt) apply false
}

subprojects {
    if (subprojects.isEmpty()) {
        apply(plugin = "dev.detekt")
        extensions.configure<dev.detekt.gradle.extensions.DetektExtension>("detekt") {
            buildUponDefaultConfig.set(true)
            config.setFrom(rootProject.file("config/detekt.yml"))
            ignoreFailures.set(false)
            if (name == "androidApp" || name == "wearApp") {
                source.setFrom("src/main/kotlin")
            } else {
                source.setFrom(
                    "src/commonMain/kotlin",
                    "src/androidMain/kotlin",
                    "src/iosMain/kotlin",
                )
            }
        }
    }
}

dependencies {
    kover(projects.core.model)
    kover(projects.core.domain)
    kover(projects.core.dataFirebase)
    kover(projects.core.ui)
    kover(projects.feature.household)
    kover(projects.feature.inventory)
    kover(projects.feature.recipes)
    kover(projects.feature.shopping)
    kover(projects.composeApp)
}

kover {
    reports {
        filters {
            excludes {
                // Exclude Compose UI and preview functions so coverage tracks business logic & ViewModels.
                annotatedBy(
                    "androidx.compose.runtime.Composable",
                    "androidx.compose.ui.tooling.preview.Preview",
                )
                // Exclude Compose/Kotlin generated classes, synthetic Compose UI *ScreenKt lambda hosts, and resources.
                classes(
                    "*ComposableSingletons*",
                    "*BuildConfig*",
                    "*.Res",
                    "*.Res\$*",
                    "*\$\$serializer",
                    "id.aktiadi.semi.feature.*.*ScreenKt",
                    "id.aktiadi.semi.feature.*.*ScreenKt\$*",
                    "id.aktiadi.semi.feature.*.*SheetsKt",
                    "id.aktiadi.semi.feature.*.*SheetsKt\$*",
                    "id.aktiadi.semi.AppKt",
                    "id.aktiadi.semi.AppKt\$*",
                    "id.aktiadi.semi.core.ui.components.CommonComponentsKt",
                    "id.aktiadi.semi.core.ui.components.CommonComponentsKt\$*",
                    "id.aktiadi.semi.core.ui.components.DatePickerFieldKt",
                    "id.aktiadi.semi.core.ui.components.DatePickerFieldKt\$*",
                    "id.aktiadi.semi.core.ui.components.IngredientFormComponentsKt",
                    "id.aktiadi.semi.core.ui.components.IngredientFormComponentsKt\$*",
                    "id.aktiadi.semi.core.ui.components.CoachMarkHostKt",
                    "id.aktiadi.semi.core.ui.components.CoachMarkHostKt\$*",
                    "id.aktiadi.semi.core.ui.components.AppLockOverlayKt",
                    "id.aktiadi.semi.core.ui.components.AppLockOverlayKt\$*",
                    "id.aktiadi.semi.feature.household.FtueChecklistCardKt",
                    "id.aktiadi.semi.feature.household.FtueChecklistCardKt\$*",
                    "id.aktiadi.semi.feature.household.DeleteAccountDialogKt",
                    "id.aktiadi.semi.feature.household.DeleteAccountDialogKt\$*",
                    "id.aktiadi.semi.feature.household.FeedbackSheetKt",
                    "id.aktiadi.semi.feature.household.FeedbackSheetKt\$*",
                )
                // Exclude Firebase SDK wrappers (require live Firebase/emulator), generated resources, and platform UI bridges/theme tokens.
                packages(
                    "id.aktiadi.semi.core.data.firebase",
                    "id.aktiadi.semi.core.ui.platform",
                    "id.aktiadi.semi.core.ui.theme",
                    "semi.*.generated.resources",
                )
            }
        }
        verify {
            rule("Minimum line coverage baseline") {
                minBound(86)
            }
        }
    }
}
