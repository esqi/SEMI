package id.aktiadi.semi.core.data.firebase

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.Direction
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import id.aktiadi.semi.core.domain.AppError
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.CanonicalIngredientRepository
import id.aktiadi.semi.core.domain.CanonicalIngredientValidation
import id.aktiadi.semi.core.domain.CreateCanonicalIngredientInput
import id.aktiadi.semi.core.domain.InventoryValidation
import id.aktiadi.semi.core.model.CanonicalIngredient
import id.aktiadi.semi.core.model.CanonicalIngredientCatalog
import id.aktiadi.semi.core.model.CanonicalIngredientId
import id.aktiadi.semi.core.model.IngredientCategory
import id.aktiadi.semi.core.model.IngredientForm
import id.aktiadi.semi.core.model.StorageZone
import id.aktiadi.semi.core.model.UnitType
import id.aktiadi.semi.core.model.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FirestoreCanonicalIngredientRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : CanonicalIngredientRepository {

    private val cacheMutex = Mutex()
    private val fetchMutex = Mutex()
    private val remoteOverlay = mutableMapOf<CanonicalIngredientId, CanonicalIngredient>()
    private var initialFetchDoneForUid: String? = null
    private val catalogFlow = MutableStateFlow(CanonicalIngredientCatalog.BUILT_IN_INGREDIENTS)

    override fun observeCatalog(): Flow<List<CanonicalIngredient>> = catalogFlow.onStart {
        refreshOverlayIfNeeded()
    }

    override suspend fun searchRemote(query: String, limit: Int): AppResult<List<CanonicalIngredient>> {
        auth.currentUser?.uid ?: return AppResult.Success(emptyList())
        val token = CanonicalIngredientCatalog.tokenize(query).firstOrNull()
            ?: return AppResult.Success(emptyList())
        val capped = limit.coerceIn(1, 50)
        return runFirebaseCall {
            val docs = collectionRef()
                .where { "searchTokens" contains token }
                .limit(capped)
                .get()
                .documents
                .mapNotNull { it.toCanonicalIngredientOrNull() }
            if (docs.isNotEmpty()) {
                cacheMutex.withLock {
                    docs.forEach { remoteOverlay[it.id] = it }
                    emitMergedLocked()
                }
            }
            docs
        }
    }

    override suspend fun createOrReuse(input: CreateCanonicalIngredientInput): AppResult<CanonicalIngredient> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))

        val cleanName = input.canonicalName.trim()
        val concept = CanonicalIngredientCatalog.slugifyConcept(input.baseConcept.ifBlank { cleanName })
        val baseUnit = input.baseUnit.baseUnit
        val cleanAliases = (listOf(cleanName) + input.aliases)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { CanonicalIngredientCatalog.normalizeText(it) }
            .take(CanonicalIngredientCatalog.MAX_ALIASES)
        val tokens = CanonicalIngredientCatalog.tokenize(*cleanAliases.toTypedArray())

        CanonicalIngredientValidation.validateCanonicalName(cleanName)?.let { return AppResult.Failure(it) }
        CanonicalIngredientValidation.validateBaseConcept(concept)?.let { return AppResult.Failure(it) }
        CanonicalIngredientValidation.validateAliases(cleanAliases)?.let { return AppResult.Failure(it) }
        CanonicalIngredientValidation.validateSearchTokens(tokens)?.let { return AppResult.Failure(it) }
        InventoryValidation.validateNutrition(input.nutritionPer100Unit)?.let { return AppResult.Failure(it) }

        val slug = CanonicalIngredientCatalog.buildCanonicalSlug(concept, input.form)
        val existingBuiltIn = CanonicalIngredientCatalog.findById(slug)

        return runFirebaseCall {
            val docRef = collectionRef().document(slug.value)
            val result = firestore.runTransaction {
                val existingRemote = get(docRef).toCanonicalIngredientOrNull()
                if (existingRemote != null) {
                    val isAuthor = existingRemote.createdBy?.value == uid
                    val mergedRaw = mergeUniqueAliases(existingRemote.aliases, cleanAliases)
                    // firestore.rules limits non-author alias appends to at most +1 per transaction.
                    val mergedAliases = if (isAuthor || mergedRaw.size <= existingRemote.aliases.size + 1) {
                        mergedRaw
                    } else {
                        existingRemote.aliases + mergedRaw.drop(existingRemote.aliases.size).take(1)
                    }
                    if (mergedAliases.size > existingRemote.aliases.size) {
                        val mergedTokens = mergeUniqueTokens(existingRemote.searchTokens, mergedAliases)
                        update(
                            docRef,
                            mapOf(
                                "aliases" to mergedAliases,
                                "searchTokens" to mergedTokens,
                                "updatedAt" to FieldValue.serverTimestamp,
                            ),
                        )
                        existingRemote.copy(aliases = mergedAliases, searchTokens = mergedTokens)
                    } else {
                        existingRemote
                    }
                } else {
                    val seedAliases = if (existingBuiltIn != null) {
                        mergeUniqueAliases(existingBuiltIn.aliases, cleanAliases)
                    } else {
                        cleanAliases
                    }
                    val seedTokens = if (existingBuiltIn != null) {
                        mergeUniqueTokens(existingBuiltIn.searchTokens, seedAliases)
                    } else {
                        tokens
                    }
                    val created = CanonicalIngredient(
                        id = slug,
                        canonicalName = existingBuiltIn?.canonicalName ?: cleanName,
                        baseConcept = existingBuiltIn?.baseConcept ?: concept,
                        form = existingBuiltIn?.form ?: input.form,
                        category = existingBuiltIn?.category ?: input.category,
                        defaultZone = existingBuiltIn?.defaultZone ?: input.defaultZone,
                        baseUnit = existingBuiltIn?.baseUnit ?: baseUnit,
                        aliases = seedAliases,
                        searchTokens = seedTokens,
                        nutritionPer100Unit = input.nutritionPer100Unit?.takeIf { it.hasAnyMetric }
                            ?: existingBuiltIn?.nutritionPer100Unit,
                        isBuiltIn = existingBuiltIn != null,
                        createdBy = UserId(uid),
                    )
                    val data = mutableMapOf<String, Any>(
                        "canonicalName" to created.canonicalName,
                        "baseConcept" to created.baseConcept,
                        "form" to created.form.name,
                        "category" to created.category.name,
                        "defaultZone" to created.defaultZone.name,
                        "baseUnit" to created.baseUnit.name,
                        "unitFamily" to created.baseUnit.family.name,
                        "aliases" to created.aliases,
                        "searchTokens" to created.searchTokens,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    )
                    created.nutritionPer100Unit?.toFirestoreMap()?.let { data["nutritionPer100Unit"] = it }
                    set(docRef, data)
                    created
                }
            }
            updateCache(result)
            result
        }
    }

    override suspend fun appendAlias(canonicalId: CanonicalIngredientId, alias: String): AppResult<Unit> {
        val uid = auth.currentUser?.uid
            ?: return AppResult.Failure(AppError.PermissionDenied("Sign in required."))
        val trimmed = alias.trim()
        CanonicalIngredientValidation.validateAlias(trimmed)?.let { return AppResult.Failure(it) }
        val normalizedNew = CanonicalIngredientCatalog.normalizeText(trimmed)

        return runFirebaseCall {
            val docRef = collectionRef().document(canonicalId.value)
            val updated = firestore.runTransaction {
                val existingRemote = get(docRef).toCanonicalIngredientOrNull()
                if (existingRemote != null) {
                    if (existingRemote.aliases.any { CanonicalIngredientCatalog.normalizeText(it) == normalizedNew }) {
                        return@runTransaction null
                    }
                    val mergedAliases = mergeUniqueAliases(existingRemote.aliases, listOf(trimmed))
                    if (mergedAliases.size == existingRemote.aliases.size) return@runTransaction null
                    val mergedTokens = mergeUniqueTokens(existingRemote.searchTokens, mergedAliases)
                    update(
                        docRef,
                        mapOf(
                            "aliases" to mergedAliases,
                            "searchTokens" to mergedTokens,
                            "updatedAt" to FieldValue.serverTimestamp,
                        ),
                    )
                    existingRemote.copy(aliases = mergedAliases, searchTokens = mergedTokens)
                } else {
                    val builtIn = CanonicalIngredientCatalog.findById(canonicalId) ?: return@runTransaction null
                    if (builtIn.aliases.any { CanonicalIngredientCatalog.normalizeText(it) == normalizedNew }) {
                        return@runTransaction null
                    }
                    val mergedAliases = mergeUniqueAliases(builtIn.aliases, listOf(trimmed))
                    if (mergedAliases.size == builtIn.aliases.size) return@runTransaction null
                    val mergedTokens = mergeUniqueTokens(builtIn.searchTokens, mergedAliases)
                    val data = mutableMapOf<String, Any>(
                        "canonicalName" to builtIn.canonicalName,
                        "baseConcept" to builtIn.baseConcept,
                        "form" to builtIn.form.name,
                        "category" to builtIn.category.name,
                        "defaultZone" to builtIn.defaultZone.name,
                        "baseUnit" to builtIn.baseUnit.name,
                        "unitFamily" to builtIn.baseUnit.family.name,
                        "aliases" to mergedAliases,
                        "searchTokens" to mergedTokens,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp,
                        "updatedAt" to FieldValue.serverTimestamp,
                    )
                    builtIn.nutritionPer100Unit?.toFirestoreMap()?.let { data["nutritionPer100Unit"] = it }
                    set(docRef, data)
                    builtIn.copy(aliases = mergedAliases, searchTokens = mergedTokens, createdBy = UserId(uid))
                }
            }
            if (updated != null) {
                updateCache(updated)
            }
        }
    }

    private suspend fun refreshOverlayIfNeeded() {
        val uid = auth.currentUser?.uid ?: return
        fetchMutex.withLock {
            val alreadyDone = cacheMutex.withLock { initialFetchDoneForUid == uid }
            if (alreadyDone) return
            try {
                val docs = collectionRef()
                    .orderBy("updatedAt", Direction.DESCENDING)
                    .limit(INITIAL_OVERLAY_LIMIT)
                    .get()
                    .documents
                    .mapNotNull { it.toCanonicalIngredientOrNull() }
                cacheMutex.withLock {
                    initialFetchDoneForUid = uid
                    docs.forEach { remoteOverlay[it.id] = it }
                    emitMergedLocked()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep bundled catalog available offline or before rules deploy.
            }
        }
    }

    private suspend fun updateCache(item: CanonicalIngredient) {
        cacheMutex.withLock {
            remoteOverlay[item.id] = item
            emitMergedLocked()
        }
    }

    private fun emitMergedLocked() {
        catalogFlow.value = CanonicalIngredientCatalog.mergeCatalog(remoteOverlay.values.toList())
    }

    private fun mergeUniqueAliases(existing: List<String>, additions: List<String>): List<String> {
        val seen = existing.map { CanonicalIngredientCatalog.normalizeText(it) }.toMutableSet()
        val result = existing.toMutableList()
        for (raw in additions) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || result.size >= CanonicalIngredientCatalog.MAX_ALIASES) continue
            val norm = CanonicalIngredientCatalog.normalizeText(trimmed)
            if (seen.add(norm)) result.add(trimmed)
        }
        return result
    }

    private fun mergeUniqueTokens(existing: List<String>, aliases: List<String>): List<String> {
        val result = LinkedHashSet<String>(existing)
        for (tok in CanonicalIngredientCatalog.tokenize(*aliases.toTypedArray())) {
            if (result.size >= CanonicalIngredientCatalog.MAX_SEARCH_TOKENS) break
            result.add(tok)
        }
        return result.toList()
    }

    private fun collectionRef() = firestore.collection("globalIngredients")

    private fun DocumentSnapshot.toCanonicalIngredientOrNull(): CanonicalIngredient? {
        if (!exists) return null
        val name = getOrNull<String>("canonicalName")?.takeIf { it.isNotBlank() } ?: return null
        val concept = getOrNull<String>("baseConcept")?.takeIf { it.isNotBlank() } ?: return null
        val form = getOrNull<String>("form")
            ?.let { raw -> IngredientForm.entries.firstOrNull { it.name == raw } }
            ?: IngredientForm.OTHER
        val category = getOrNull<String>("category")
            ?.let { raw -> IngredientCategory.entries.firstOrNull { it.name == raw } }
            ?: IngredientCategory.OTHER
        val zone = getOrNull<String>("defaultZone")
            ?.let { raw -> StorageZone.entries.firstOrNull { it.name == raw } }
            ?: StorageZone.PANTRY
        val baseUnit = getOrNull<String>("baseUnit")
            ?.let { raw -> UnitType.entries.firstOrNull { it.name == raw || it.label.equals(raw, ignoreCase = true) } }
            ?: UnitType.GRAM
        val aliases = try {
            getOrNull<List<String>>("aliases").orEmpty().filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        val tokens = try {
            getOrNull<List<String>>("searchTokens").orEmpty().filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        val nutrition = try {
            getOrNull<FirestoreNutritionMetrics>("nutritionPer100Unit")?.toModel()
        } catch (_: Exception) {
            null
        }
        val createdBy = getOrNull<String>("createdBy")?.takeIf { it.isNotBlank() }?.let(::UserId)
        return CanonicalIngredient(
            id = CanonicalIngredientId(id),
            canonicalName = name,
            baseConcept = concept,
            form = form,
            category = category,
            defaultZone = zone,
            baseUnit = baseUnit.baseUnit,
            aliases = aliases,
            searchTokens = tokens,
            nutritionPer100Unit = nutrition,
            isBuiltIn = false,
            createdBy = createdBy,
        )
    }

    private companion object {
        const val INITIAL_OVERLAY_LIMIT = 200
    }
}
