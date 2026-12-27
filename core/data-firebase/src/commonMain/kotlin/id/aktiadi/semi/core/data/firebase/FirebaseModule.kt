package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.analytics.analytics
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.crashlytics.crashlytics
import dev.gitlive.firebase.firestore.firestore
import id.aktiadi.semi.core.domain.AnalyticsTracker
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.ErrorReporter
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.InventoryRepository
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.PreparedMealRepository
import id.aktiadi.semi.core.domain.PurchaseRepository
import id.aktiadi.semi.core.domain.RecipeRepository
import id.aktiadi.semi.core.domain.SessionManager
import id.aktiadi.semi.core.domain.ShoppingListRepository
import org.koin.dsl.module

val firebaseModule = module {
    single {
        val auth = Firebase.auth
        val firestore = Firebase.firestore
        FirebaseInitializer.configureIfNeeded(auth, firestore)
        auth
    }
    single {
        val firestore = Firebase.firestore
        FirebaseInitializer.configureIfNeeded(Firebase.auth, firestore)
        firestore
    }
    single {
        FirebaseInitializer.configureIfNeeded(get(), get())
        Firebase.analytics
    }
    single {
        FirebaseInitializer.configureIfNeeded(get(), get())
        Firebase.crashlytics
    }
    single<AnalyticsTracker> { FirebaseAnalyticsTracker(get()) }
    single<ErrorReporter> { FirebaseErrorReporter(get()) }
    single<SessionManager> { FirebaseSessionManager(get(), get(), get(), get()) }
    single<AuthRepository> { FirestoreAuthRepository(get(), get()) }
    single<HouseholdRepository> { FirestoreHouseholdRepository(get(), get()) }
    single<PhotoStorage> { FirestorePhotoStorage(get(), get()) }
    single<CanonicalIngredientRepository> { FirestoreCanonicalIngredientRepository(get(), get()) }
    single<InventoryRepository> { FirestoreInventoryRepository(get(), get(), get(), get()) }
    single<PurchaseRepository> { FirestorePurchaseRepository(get(), get(), get()) }
    single<RecipeRepository> { FirestoreRecipeRepository(get(), get()) }
    single<PreparedMealRepository> { FirestorePreparedMealRepository(get(), get()) }
    single<ShoppingListRepository> { FirestoreShoppingListRepository(get(), get()) }
}
