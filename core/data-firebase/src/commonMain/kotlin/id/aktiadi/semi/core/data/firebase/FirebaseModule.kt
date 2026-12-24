package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.firestore.firestore
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.domain.SessionManager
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
    single<SessionManager> { FirebaseSessionManager(get(), get()) }
    single<AuthRepository> { FirestoreAuthRepository(get(), get()) }
    single<HouseholdRepository> { FirestoreHouseholdRepository(get(), get()) }
    single<PhotoStorage> { FirestorePhotoStorage(get(), get()) }
}
