package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import id.aktiadi.semi.core.domain.AccountDeletionPlan
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.HouseholdRepository
import id.aktiadi.semi.core.domain.HouseholdValidation
import id.aktiadi.semi.core.domain.classifyHouseholdsForAccountDeletion
import id.aktiadi.semi.core.model.Household
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.HouseholdInvite
import id.aktiadi.semi.core.model.HouseholdMember
import id.aktiadi.semi.core.model.InviteCodeGenerator
import id.aktiadi.semi.core.model.MemberRole
import id.aktiadi.semi.core.model.PlanTier
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class FirestoreHouseholdRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : HouseholdRepository {

    override fun observeHouseholds(userId: UserId): Flow<List<Household>> =
        firestore.collection("households")
            .where { "memberIds" contains userId.value }
            .snapshots
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc -> doc.toHouseholdOrNull() }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observeHouseholdsResult(userId: UserId): Flow<AppResult<List<Household>>> =
        firestore.collection("households")
            .where { "memberIds" contains userId.value }
            .snapshots
            .map<_, AppResult<List<Household>>> { querySnapshot ->
                AppResult.Success(querySnapshot.documents.mapNotNull { doc -> doc.toHouseholdOrNull() })
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(AppResult.Failure(e.toAppError()))
            }

    override fun observeMembers(householdId: HouseholdId): Flow<List<HouseholdMember>> =
        firestore.collection("households")
            .document(householdId.value)
            .collection("members")
            .snapshots
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc -> doc.toMemberOrNull() }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override fun observeInvites(householdId: HouseholdId): Flow<List<HouseholdInvite>> =
        firestore.collection("households")
            .document(householdId.value)
            .collection("invites")
            .snapshots
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc -> doc.toInviteOrNull(householdId) }
            }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }

    override suspend fun createHousehold(
        name: String,
        currencyCode: String,
        budgetCycleStartDay: Int,
        monthlyGroceryBudgetMinor: Long?,
    ): AppResult<Household> {
        val user = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required to create a home."))
        HouseholdValidation.validateHouseholdName(name)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateCurrencyCode(currencyCode)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateBudgetCycleStartDay(budgetCycleStartDay)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateMonthlyBudget(monthlyGroceryBudgetMinor)?.let { return AppResult.Failure(it) }

        val cleanName = name.trim()
        val cleanCurrency = currencyCode.trim().uppercase()

        return runFirebaseCall {
            val householdRef = firestore.collection("households").document
            val householdId = householdRef.id
            val memberRef = householdRef.collection("members").document(user.uid)
            val userRef = firestore.collection("users").document(user.uid)
            val refDoc = userRef.collection("householdRefs").document(householdId)

            val householdData = mutableMapOf<String, Any>(
                "name" to cleanName,
                "currencyCode" to cleanCurrency,
                "budgetCycleStartDay" to budgetCycleStartDay,
                "plan" to PlanTier.FREE.name,
                "memberIds" to listOf(user.uid),
                "createdAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (monthlyGroceryBudgetMinor != null) {
                householdData["monthlyGroceryBudgetMinor"] = monthlyGroceryBudgetMinor
            }

            val memberData = mutableMapOf<String, Any>(
                "role" to MemberRole.OWNER.name,
                "joinedAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            user.displayName?.trim()?.takeIf { it.isNotEmpty() && it.encodeToByteArray().size <= 100 }?.let {
                memberData["displayName"] = it
            }

            val refData = mapOf<String, Any>(
                "householdId" to householdId,
                "name" to cleanName,
                "role" to MemberRole.OWNER.name,
                "currencyCode" to cleanCurrency,
                "joinedAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )

            val batch = firestore.batch()
            batch.set(householdRef, householdData)
            batch.set(memberRef, memberData)
            batch.set(refDoc, refData)
            batch.set(
                userRef,
                mapOf<String, Any>(
                    "defaultHouseholdId" to householdId,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
                merge = true,
            )
            batch.commit()

            Household(
                id = HouseholdId(householdId),
                name = cleanName,
                currencyCode = cleanCurrency,
                monthlyGroceryBudgetMinor = monthlyGroceryBudgetMinor,
                budgetCycleStartDay = budgetCycleStartDay,
                plan = PlanTier.FREE,
                memberIds = listOf(user.uid),
            )
        }
    }

    override suspend fun updateHouseholdSettings(
        householdId: HouseholdId,
        name: String,
        currencyCode: String,
        budgetCycleStartDay: Int,
        monthlyGroceryBudgetMinor: Long?,
    ): AppResult<Unit> {
        val user = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        HouseholdValidation.validateHouseholdName(name)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateCurrencyCode(currencyCode)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateBudgetCycleStartDay(budgetCycleStartDay)?.let { return AppResult.Failure(it) }
        HouseholdValidation.validateMonthlyBudget(monthlyGroceryBudgetMinor)?.let { return AppResult.Failure(it) }

        val cleanName = name.trim()
        val cleanCurrency = currencyCode.trim().uppercase()

        return runFirebaseCall {
            val householdRef = firestore.collection("households").document(householdId.value)
            val refDoc = firestore.collection("users")
                .document(user.uid)
                .collection("householdRefs")
                .document(householdId.value)

            val updates = mutableMapOf<String, Any?>(
                "name" to cleanName,
                "currencyCode" to cleanCurrency,
                "budgetCycleStartDay" to budgetCycleStartDay,
                "monthlyGroceryBudgetMinor" to (monthlyGroceryBudgetMinor ?: FieldValue.delete),
                "updatedAt" to FieldValue.serverTimestamp,
            )

            val batch = firestore.batch()
            batch.update(householdRef, updates)
            batch.set(
                refDoc,
                mapOf<String, Any>(
                    "householdId" to householdId.value,
                    "name" to cleanName,
                    "role" to MemberRole.OWNER.name,
                    "currencyCode" to cleanCurrency,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
                merge = true,
            )
            batch.commit()
        }
    }

    override suspend fun createInvite(
        householdId: HouseholdId,
        role: MemberRole,
    ): AppResult<HouseholdInvite> {
        val user = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (role == MemberRole.OWNER) {
            return AppResult.Failure(AppError.Validation("Invites can only grant MEMBER or VIEWER roles."))
        }

        // Pre-check inviteLookup so collisions retry cleanly without retrying real PermissionDenied.
        repeat(MAX_INVITE_CODE_ATTEMPTS) {
            val code = InviteCodeGenerator.generate()
            val lookupRef = firestore.collection("inviteLookup").document(code)
            val existsResult = runFirebaseCall { lookupRef.get().exists }
            when (existsResult) {
                is AppResult.Failure -> return existsResult
                is AppResult.Success -> if (existsResult.data) return@repeat
            }

            val deepLinkUrl = InviteCodeGenerator.buildInviteUrl(code)
            val now = Timestamp.now()
            val expiresSeconds = now.seconds + InviteCodeGenerator.INVITE_TTL_DAYS * 86_400L
            val expiresAt = Timestamp(expiresSeconds, now.nanoseconds)
            val expiresMillis = expiresSeconds * 1_000L + (now.nanoseconds / 1_000_000L)

            return runFirebaseCall {
                val inviteRef = firestore.collection("households")
                    .document(householdId.value)
                    .collection("invites")
                    .document(code)

                val inviteData = mapOf<String, Any>(
                    "code" to code,
                    "deepLinkUrl" to deepLinkUrl,
                    "role" to role.name,
                    "expiresAt" to expiresAt,
                    "createdBy" to user.uid,
                    "createdAt" to FieldValue.serverTimestamp,
                )

                val lookupData = mapOf<String, Any>(
                    "code" to code,
                    "householdId" to householdId.value,
                    "expiresAt" to expiresAt,
                    "createdBy" to user.uid,
                    "createdAt" to FieldValue.serverTimestamp,
                )

                val batch = firestore.batch()
                batch.set(inviteRef, inviteData)
                batch.set(lookupRef, lookupData)
                batch.commit()

                HouseholdInvite(
                    code = code,
                    householdId = householdId,
                    role = role,
                    deepLinkUrl = deepLinkUrl,
                    expiresAtEpochMillis = expiresMillis,
                    createdBy = UserId(user.uid),
                )
            }
        }
        return AppResult.Failure(AppError.Unknown("Could not generate a unique invite code. Please try again."))
    }

    override suspend fun revokeInvite(
        householdId: HouseholdId,
        inviteCode: String,
    ): AppResult<Unit> {
        val code = when (val result = HouseholdValidation.normalizeAndValidateInviteCode(inviteCode)) {
            is AppResult.Success -> result.data
            is AppResult.Failure -> return result
        }
        return runFirebaseCall {
            val inviteRef = firestore.collection("households")
                .document(householdId.value)
                .collection("invites")
                .document(code)
            val lookupRef = firestore.collection("inviteLookup").document(code)
            val lookupExists = lookupRef.get().exists
            val batch = firestore.batch()
            batch.delete(inviteRef)
            if (lookupExists) {
                batch.delete(lookupRef)
            }
            batch.commit()
        }
    }

    override suspend fun redeemInviteByCode(inviteCode: String): AppResult<HouseholdId> {
        val user = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required to join a home."))
        val code = when (val result = HouseholdValidation.normalizeAndValidateInviteCode(inviteCode)) {
            is AppResult.Success -> result.data
            is AppResult.Failure -> return result
        }

        val lookupResult = runFirebaseCall {
            firestore.collection("inviteLookup").document(code).get()
        }
        val lookupSnap = when (lookupResult) {
            is AppResult.Success -> lookupResult.data
            is AppResult.Failure -> return lookupResult
        }
        if (!lookupSnap.exists) {
            return AppResult.Failure(AppError.NotFound("Invite code '$code' was not found."))
        }
        val householdIdStr = lookupSnap.getOrNull<String>("householdId")
            ?: return AppResult.Failure(AppError.NotFound("Invite code '$code' is invalid."))

        val householdRef = firestore.collection("households").document(householdIdStr)
        val memberRef = householdRef.collection("members").document(user.uid)

        // Already-member check: only treat PermissionDenied as "not a member" so offline errors propagate.
        val alreadyMember = try {
            memberRef.get().exists
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.toAppError() is AppError.PermissionDenied) {
                false
            } else {
                return AppResult.Failure(e.toAppError())
            }
        }
        if (alreadyMember) {
            return AppResult.Failure(AppError.Validation("You are already a member of this home."))
        }

        val inviteResult = runFirebaseCall {
            householdRef.collection("invites").document(code).get()
        }
        val inviteSnap = when (inviteResult) {
            is AppResult.Success -> inviteResult.data
            is AppResult.Failure -> return inviteResult
        }
        if (!inviteSnap.exists) {
            return AppResult.Failure(AppError.NotFound("Invite code '$code' is no longer active."))
        }
        val expiresAt = inviteSnap.getOrNull<Timestamp>("expiresAt")
            ?: return AppResult.Failure(AppError.Validation("Invite code '$code' has no valid expiry."))
        val now = Timestamp.now()
        val isExpired = expiresAt.seconds < now.seconds ||
            (expiresAt.seconds == now.seconds && expiresAt.nanoseconds <= now.nanoseconds)
        if (isExpired) {
            return AppResult.Failure(AppError.Validation("Invite code '$code' has expired."))
        }
        val roleStr = inviteSnap.getOrNull<String>("role") ?: MemberRole.MEMBER.name
        val role = runCatching { MemberRole.valueOf(roleStr) }.getOrDefault(MemberRole.MEMBER)
        if (role == MemberRole.OWNER) {
            return AppResult.Failure(AppError.Validation("Invalid invite role."))
        }

        val joinResult = runFirebaseCall {
            val memberData = mutableMapOf<String, Any>(
                "role" to role.name,
                "inviteCode" to code,
                "joinedAt" to FieldValue.serverTimestamp,
                "updatedAt" to FieldValue.serverTimestamp,
            )
            user.displayName?.trim()?.takeIf { it.isNotEmpty() && it.encodeToByteArray().size <= 100 }?.let {
                memberData["displayName"] = it
            }

            // Do NOT read households/{id} before joining (members-only read rule).
            val batch = firestore.batch()
            batch.set(memberRef, memberData)
            batch.update(
                householdRef,
                mapOf<String, Any>(
                    "memberIds" to FieldValue.arrayUnion(user.uid),
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            batch.commit()
        }
        if (joinResult is AppResult.Failure) return joinResult

        // Best-effort post-join cache update now that caller is a member.
        try {
            val householdSnap = householdRef.get()
            val householdName = householdSnap.getOrNull<String>("name") ?: "Home"
            val currencyCode = householdSnap.getOrNull<String>("currencyCode") ?: "IDR"
            val userRef = firestore.collection("users").document(user.uid)
            val refDoc = userRef.collection("householdRefs").document(householdIdStr)

            val postBatch = firestore.batch()
            postBatch.set(
                refDoc,
                mapOf<String, Any>(
                    "householdId" to householdIdStr,
                    "name" to householdName,
                    "role" to role.name,
                    "currencyCode" to currencyCode,
                    "joinedAt" to FieldValue.serverTimestamp,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            postBatch.set(
                userRef,
                mapOf<String, Any>(
                    "defaultHouseholdId" to householdIdStr,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
                merge = true,
            )
            postBatch.commit()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Join succeeded; households snapshot listener remains authoritative.
        }

        return AppResult.Success(HouseholdId(householdIdStr))
    }

    override suspend fun removeMember(
        householdId: HouseholdId,
        memberUserId: UserId,
    ): AppResult<Unit> {
        val currentUser = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (currentUser.uid == memberUserId.value) {
            return AppResult.Failure(AppError.Validation("Use Leave Home to remove yourself."))
        }
        return runFirebaseCall {
            val householdRef = firestore.collection("households").document(householdId.value)
            val memberRef = householdRef.collection("members").document(memberUserId.value)
            val batch = firestore.batch()
            batch.delete(memberRef)
            batch.update(
                householdRef,
                mapOf<String, Any>(
                    "memberIds" to FieldValue.arrayRemove(memberUserId.value),
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            batch.commit()
        }
    }

    override suspend fun leaveHousehold(householdId: HouseholdId): AppResult<Unit> {
        val currentUser = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val uid = UserId(currentUser.uid)
        val householdRef = firestore.collection("households").document(householdId.value)

        val membersResult = runFirebaseCall {
            householdRef.collection("members").get().documents.mapNotNull { it.toMemberOrNull() }
        }
        val members = when (membersResult) {
            is AppResult.Success -> membersResult.data
            is AppResult.Failure -> return membersResult
        }
        HouseholdValidation.canLeaveHousehold(uid, members)?.let { error ->
            return AppResult.Failure(error)
        }

        return runFirebaseCall {
            val memberRef = householdRef.collection("members").document(currentUser.uid)
            val refDoc = firestore.collection("users")
                .document(currentUser.uid)
                .collection("householdRefs")
                .document(householdId.value)

            val isSelfOwner = members.firstOrNull { it.userId == uid }?.role == MemberRole.OWNER
            val otherOwner = if (isSelfOwner) {
                members.firstOrNull { it.role == MemberRole.OWNER && it.userId != uid }
            } else {
                null
            }
            val householdUpdate = mutableMapOf<String, Any>(
                "memberIds" to FieldValue.arrayRemove(currentUser.uid),
                "updatedAt" to FieldValue.serverTimestamp,
            )
            if (otherOwner != null) {
                householdUpdate["coOwnerWitnessId"] = otherOwner.userId.value
            }

            val batch = firestore.batch()
            batch.delete(memberRef)
            batch.update(householdRef, householdUpdate)
            batch.delete(refDoc)
            batch.commit()
        }
    }

    override suspend fun transferOwnership(
        householdId: HouseholdId,
        newOwnerId: UserId,
    ): AppResult<Unit> {
        val currentUser = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        if (currentUser.uid == newOwnerId.value) {
            return AppResult.Failure(AppError.Validation("You are already the owner of this home."))
        }
        return runFirebaseCall {
            val householdRef = firestore.collection("households").document(householdId.value)
            val householdSnap = householdRef.get()
            val householdName = householdSnap.getOrNull<String>("name") ?: "Home"
            val currencyCode = householdSnap.getOrNull<String>("currencyCode") ?: "IDR"

            val newOwnerRef = householdRef.collection("members").document(newOwnerId.value)
            val oldOwnerRef = householdRef.collection("members").document(currentUser.uid)
            val ownRefDoc = firestore.collection("users")
                .document(currentUser.uid)
                .collection("householdRefs")
                .document(householdId.value)

            val batch = firestore.batch()
            batch.update(
                newOwnerRef,
                mapOf<String, Any>(
                    "role" to MemberRole.OWNER.name,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            batch.update(
                oldOwnerRef,
                mapOf<String, Any>(
                    "role" to MemberRole.MEMBER.name,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
            )
            batch.set(
                ownRefDoc,
                mapOf<String, Any>(
                    "householdId" to householdId.value,
                    "name" to householdName,
                    "role" to MemberRole.MEMBER.name,
                    "currencyCode" to currencyCode,
                    "updatedAt" to FieldValue.serverTimestamp,
                ),
                merge = true,
            )
            batch.commit()
        }
    }

    override suspend fun deleteHousehold(householdId: HouseholdId): AppResult<Unit> {
        val currentUser = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        return runFirebaseCall {
            val householdRef = firestore.collection("households").document(householdId.value)
            val refDoc = firestore.collection("users")
                .document(currentUser.uid)
                .collection("householdRefs")
                .document(householdId.value)

            // Clean up invites + existing inviteLookup docs in chunks <= 200 (400 writes max per batch).
            val inviteDocs = householdRef.collection("invites").get().documents
            for (chunk in inviteDocs.chunked(200)) {
                val inviteBatch = firestore.batch()
                for (inviteDoc in chunk) {
                    inviteBatch.delete(inviteDoc.reference)
                    val lookupRef = firestore.collection("inviteLookup").document(inviteDoc.id)
                    if (lookupRef.get().exists) {
                        inviteBatch.delete(lookupRef)
                    }
                }
                inviteBatch.commit()
            }

            // Purge deletable household subcollections in <= 450-op batches before removing the parent doc.
            // stockEvents are deleted atomically in finalBatch below when total ops fit within 490 writes.
            val deletableSubcollections = listOf(
                "ingredients",
                "stockBatches",
                "stores",
                "purchases",
                "photoBlobs",
                "priceHistory",
                "recipes",
                "preparedMeals",
                "shoppingListConfig",
                "shoppingListItems",
                "financeTransactions",
                "budgets",
                "recurringItems",
            )
            for (sub in deletableSubcollections) {
                val subDocs = householdRef.collection(sub).get().documents
                for (chunk in subDocs.chunked(450)) {
                    val subBatch = firestore.batch()
                    chunk.forEach { subBatch.delete(it.reference) }
                    subBatch.commit()
                }
            }

            // Delete all member docs (max 50), stockEvents (when total ops fit in Firestore's 500-op
            // atomic batch limit — required by firestore.rules !existsAfter(householdDocPath)),
            // household doc, and caller's householdRef atomically.
            val memberDocs = householdRef.collection("members").get().documents
            val maxEvents = (490 - memberDocs.size - 2).coerceAtLeast(0)
            val stockEventDocs = householdRef.collection("stockEvents")
                .limit(maxEvents + 1)
                .get()
                .documents
            val canDeleteEventsAtomically = stockEventDocs.size <= maxEvents
            val finalBatch = firestore.batch()
            if (canDeleteEventsAtomically) {
                stockEventDocs.forEach { eventDoc -> finalBatch.delete(eventDoc.reference) }
            }
            memberDocs.forEach { memberDoc -> finalBatch.delete(memberDoc.reference) }
            finalBatch.delete(householdRef)
            finalBatch.delete(refDoc)
            finalBatch.commit()
        }
    }

    override suspend fun inspectAccountDeletionPlan(): AppResult<AccountDeletionPlan> {
        val currentUser = auth.currentUser
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val uid = UserId(currentUser.uid)
        return runFirebaseCall {
            val householdDocs = firestore.collection("households")
                .where { "memberIds" contains currentUser.uid }
                .get()
                .documents
            val pairs = householdDocs.mapNotNull { doc ->
                val household = doc.toHouseholdOrNull() ?: return@mapNotNull null
                val members = doc.reference.collection("members").get().documents.mapNotNull { it.toMemberOrNull() }
                household to members
            }
            classifyHouseholdsForAccountDeletion(uid, pairs)
        }
    }

    private fun DocumentSnapshot.toHouseholdOrNull(): Household? {
        val name = getOrNull<String>("name") ?: return null
        val currencyCode = getOrNull<String>("currencyCode") ?: "IDR"
        val budgetCycleStartDay = (getOrNull<Long>("budgetCycleStartDay") ?: 1L).toInt()
        val monthlyBudget = getOrNull<Long>("monthlyGroceryBudgetMinor")
        val plan = getOrNull<String>("plan")
            ?.let { runCatching { PlanTier.valueOf(it) }.getOrNull() }
            ?: PlanTier.FREE
        val memberIds = getOrNull<List<String>>("memberIds").orEmpty()
        return Household(
            id = HouseholdId(id),
            name = name,
            currencyCode = currencyCode,
            monthlyGroceryBudgetMinor = monthlyBudget,
            budgetCycleStartDay = budgetCycleStartDay,
            plan = plan,
            memberIds = memberIds,
        )
    }

    private fun DocumentSnapshot.toMemberOrNull(): HouseholdMember? {
        val roleStr = getOrNull<String>("role") ?: return null
        val role = runCatching { MemberRole.valueOf(roleStr) }.getOrNull() ?: return null
        val displayName = getOrNull<String>("displayName")
        val joinedAt = getOrNull<Timestamp>("joinedAt")
        val joinedMillis = joinedAt?.let { it.seconds * 1_000L + (it.nanoseconds / 1_000_000L) }
        return HouseholdMember(
            userId = UserId(id),
            displayName = displayName,
            role = role,
            joinedAtEpochMillis = joinedMillis,
        )
    }

    private fun DocumentSnapshot.toInviteOrNull(householdId: HouseholdId): HouseholdInvite? {
        val code = getOrNull<String>("code") ?: id
        val roleStr = getOrNull<String>("role") ?: MemberRole.MEMBER.name
        val role = runCatching { MemberRole.valueOf(roleStr) }.getOrDefault(MemberRole.MEMBER)
        val deepLinkUrl = getOrNull<String>("deepLinkUrl") ?: InviteCodeGenerator.buildInviteUrl(code)
        val expiresAt = getOrNull<Timestamp>("expiresAt")
        val expiresMillis = expiresAt?.let { it.seconds * 1_000L + (it.nanoseconds / 1_000_000L) } ?: 0L
        val createdBy = getOrNull<String>("createdBy").orEmpty()
        return HouseholdInvite(
            code = code,
            householdId = householdId,
            role = role,
            deepLinkUrl = deepLinkUrl,
            expiresAtEpochMillis = expiresMillis,
            createdBy = UserId(createdBy),
        )
    }

    private companion object {
        const val MAX_INVITE_CODE_ATTEMPTS = 3
    }
}
