package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.auth.GoogleAuthProvider
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.AuthRepository
import id.aktiadi.semi.core.domain.HouseholdValidation
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.UserId
import id.aktiadi.semi.core.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FirestoreAuthRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : AuthRepository {

    override val currentUserId: Flow<UserId?> = auth.authStateChanged.map { user ->
        user?.uid?.let(::UserId)
    }

    override suspend fun currentUserProfile(): AppResult<UserProfile?> = runFirebaseCall {
        val user = auth.currentUser ?: return@runFirebaseCall null
        val snap = firestore.collection("users").document(user.uid).get()
        if (!snap.exists) {
            UserProfile(
                id = UserId(user.uid),
                displayName = user.displayName,
                email = user.email,
                defaultHouseholdId = null,
            )
        } else {
            val defaultId = snap.getOrNull<String>("defaultHouseholdId")
            UserProfile(
                id = UserId(user.uid),
                displayName = snap.getOrNull<String>("displayName") ?: user.displayName,
                email = snap.getOrNull<String>("email") ?: user.email,
                defaultHouseholdId = defaultId?.takeIf { it.isNotBlank() }?.let(::HouseholdId),
            )
        }
    }

    override suspend fun signInWithEmail(email: String, password: String): AppResult<UserId> {
        HouseholdValidation.validateEmail(email)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validatePassword(password)?.let { return AppResult.Failure(it) }
        return runFirebaseCall {
            val result = auth.signInWithEmailAndPassword(email.trim(), password)
            val user = result.user ?: throw IllegalStateException("Sign-in succeeded without a user.")
            bestEffortEnsureUserProfile(user.uid, user.displayName, user.email, isNewUser = false)
            UserId(user.uid)
        }
    }

    override suspend fun signUpWithEmail(
        email: String,
        password: String,
        displayName: String,
    ): AppResult<UserId> {
        HouseholdValidation.validateDisplayName(displayName)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateEmail(email)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validatePassword(password)?.let { return AppResult.Failure(it) }
        val cleanName = displayName.trim()
        val cleanEmail = email.trim()
        return runFirebaseCall {
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password)
            val user = result.user ?: throw IllegalStateException("Sign-up succeeded without a user.")
            try {
                user.updateProfile(displayName = cleanName)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal: Auth account exists; profile doc still captures displayName below.
            }
            bestEffortEnsureUserProfile(user.uid, cleanName, user.email ?: cleanEmail, isNewUser = true)
            UserId(user.uid)
        }
    }

    override suspend fun signInWithGoogleIdToken(
        idToken: String,
        rawNonce: String?,
    ): AppResult<UserId> {
        if (idToken.isBlank()) {
            return AppResult.Failure(AppError.Validation("Google ID token is missing."))
        }
        return runFirebaseCall {
            val credential = GoogleAuthProvider.credential(idToken = idToken, accessToken = null)
            val result = auth.signInWithCredential(credential)
            val user = result.user ?: throw IllegalStateException("Google sign-in succeeded without a user.")
            bestEffortEnsureUserProfile(user.uid, user.displayName, user.email, isNewUser = false)
            UserId(user.uid)
        }
    }

    override suspend fun signOut(): AppResult<Unit> = runFirebaseCall {
        auth.signOut()
    }

    private suspend fun bestEffortEnsureUserProfile(
        uid: String,
        displayName: String?,
        email: String?,
        isNewUser: Boolean,
    ) {
        try {
            val docRef = firestore.collection("users").document(uid)
            val exists = if (isNewUser) false else docRef.get().exists
            val data = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp,
            )
            displayName?.trim()?.takeIf { it.isNotEmpty() && it.length <= 100 }?.let {
                data["displayName"] = it
            }
            email?.trim()?.takeIf { it.isNotEmpty() && it.length <= 254 }?.let {
                data["email"] = it
            }
            if (!exists) {
                data["createdAt"] = FieldValue.serverTimestamp
            }
            docRef.set(data, merge = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Defer profile sync if transiently offline so Auth success still matches FirebaseAuth state.
        }
    }
}

internal inline fun <reified T> dev.gitlive.firebase.firestore.DocumentSnapshot.getOrNull(field: String): T? =
    try {
        get<T?>(field)
    } catch (_: Exception) {
        null
    }
