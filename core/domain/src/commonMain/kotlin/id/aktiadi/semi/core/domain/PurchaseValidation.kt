package id.aktiadi.semi.core.domain

import id.aktiadi.semi.core.model.PhotoId

object PurchaseValidation {
    const val MAX_STORE_NAME_BYTES = 120
    const val MAX_STORE_ADDRESS_BYTES = 300
    const val MAX_LINE_ITEMS = 200
    const val MAX_PACK_COUNT = 20
    const val MAX_RECEIPT_PHOTOS = 5
    const val MAX_ATOMIC_BATCH_OPS = 450

    fun normalizeName(raw: String): String =
        raw.trim().split(Regex("\\s+")).joinToString(" ").lowercase()

    fun validateStoreName(
        name: String,
        existingNames: Set<String> = emptySet(),
    ): AppError.Validation? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return AppError.Validation("Store name is required.", field = "storeName")
        }
        if (trimmed.length > MAX_STORE_NAME_BYTES || trimmed.encodeToByteArray().size > MAX_STORE_NAME_BYTES) {
            return AppError.Validation(
                "Store name is too long (max $MAX_STORE_NAME_BYTES UTF-8 bytes).",
                field = "storeName",
            )
        }
        val normalized = normalizeName(trimmed)
        if (existingNames.any { normalizeName(it) == normalized }) {
            return AppError.Validation("\"$trimmed\" is already in your stores list.", field = "storeName")
        }
        return null
    }

    fun validateStoreAddress(address: String?): AppError.Validation? {
        val trimmed = address?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.length > MAX_STORE_ADDRESS_BYTES || trimmed.encodeToByteArray().size > MAX_STORE_ADDRESS_BYTES) {
            return AppError.Validation(
                "Store address is too long (max $MAX_STORE_ADDRESS_BYTES UTF-8 bytes).",
                field = "storeAddress",
            )
        }
        return null
    }

    fun validatePurchaseLines(lines: List<LogPurchaseLineInput>): AppError.Validation? {
        if (lines.isEmpty()) {
            return AppError.Validation("Add at least one item before saving.", field = "lineItems")
        }
        if (lines.size > MAX_LINE_ITEMS) {
            return AppError.Validation("Too many line items (max $MAX_LINE_ITEMS).", field = "lineItems")
        }
        for ((index, line) in lines.withIndex()) {
            val label = line.ingredientName.ifBlank { "Item ${index + 1}" }
            if (line.totalPriceMinor < 0L) {
                return AppError.Validation("Price for $label cannot be negative.", field = "totalPriceMinor")
            }
            if (!line.packQty.isFinite() || line.packQty <= 0.0) {
                return AppError.Validation("Quantity for $label must be greater than 0.", field = "packQty")
            }
            if (line.packCount !in 1..MAX_PACK_COUNT) {
                return AppError.Validation(
                    "Pack count for $label must be between 1 and $MAX_PACK_COUNT.",
                    field = "packCount",
                )
            }
            val totalQty = line.packQty * line.packCount
            if (!totalQty.isFinite() || totalQty <= 0.0) {
                return AppError.Validation("Total quantity for $label is invalid.", field = "packQty")
            }
            if (line.ingredientId.value.isBlank()) {
                return AppError.Validation("Select an ingredient for $label.", field = "ingredientId")
            }
        }
        val estimatedOps = 1 +
            lines.map { it.ingredientId }.distinct().size +
            lines.sumOf { line -> (if (line.splitBatches && line.packCount > 1) line.packCount else 1) + 2 }
        if (estimatedOps > MAX_ATOMIC_BATCH_OPS) {
            return AppError.Validation(
                "Too many batches in a single purchase. Disable separate batches or split into two trips.",
                field = "lineItems",
            )
        }
        return null
    }

    fun validateReceiptPhotos(photoIds: List<PhotoId>): AppError.Validation? {
        if (photoIds.size > MAX_RECEIPT_PHOTOS) {
            return AppError.Validation(
                "Attach at most $MAX_RECEIPT_PHOTOS receipt photos per purchase.",
                field = "receiptPhotoIds",
            )
        }
        return null
    }
}
