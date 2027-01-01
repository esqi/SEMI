package id.aktiadi.semi.core.model

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

object ContainerSplitHelper {
    const val MAX_SPLIT_CONTAINERS = 20
    private const val ROUND_SCALE = 10_000.0
    private const val EPS = 1e-9
    private const val MIN_RESIDUAL = 1e-6
    private const val OVERSIZE_FACTOR = 1.05

    fun splitEqual(totalQty: Double, count: Int): List<Double> {
        require(totalQty.isFinite() && totalQty > EPS) { "Quantity must be positive." }
        require(count in 2..MAX_SPLIT_CONTAINERS) { "Split count must be between 2 and $MAX_SPLIT_CONTAINERS." }

        val rawPart = totalQty / count.toDouble()
        val roundedPart = round4(rawPart)
        if (roundedPart <= 0.0) {
            return List(count) { rawPart }
        }
        val firstSum = roundedPart * (count - 1)
        val rawRemainder = totalQty - firstSum
        val roundedRemainder = round4(rawRemainder)
        val lastPart = when {
            roundedRemainder > 0.0 -> roundedRemainder
            rawRemainder > 0.0 -> rawRemainder
            else -> return List(count) { rawPart }
        }
        return buildList(count) {
            repeat(count - 1) { add(roundedPart) }
            add(lastPart)
        }
    }

    fun splitByContainerSize(totalQty: Double, containerSize: Double): List<Double> {
        require(totalQty.isFinite() && totalQty > EPS) { "Quantity must be positive." }
        require(containerSize.isFinite() && containerSize > EPS) { "Container size must be positive." }
        require(totalQty > containerSize + MIN_RESIDUAL) {
            "Container size must be smaller than the total quantity."
        }

        val fullCount = floor(totalQty / containerSize).toInt()
        require(fullCount >= 1) { "Container size must be smaller than the total quantity." }

        val residual = totalQty - (fullCount * containerSize)
        val minMeaningfulResidual = maxOf(MIN_RESIDUAL, containerSize * 1e-4)
        val includeResidual = residual > minMeaningfulResidual
        val totalParts = if (includeResidual) fullCount + 1 else fullCount
        require(totalParts in 2..MAX_SPLIT_CONTAINERS) {
            "Split would create $totalParts containers (max $MAX_SPLIT_CONTAINERS)."
        }

        return if (includeResidual) {
            val partSize = round4(containerSize).takeIf { it > 0.0 } ?: containerSize
            val rawTail = totalQty - (partSize * fullCount)
            val tail = round4(rawTail).takeIf { it > 0.0 } ?: rawTail
            buildList(totalParts) {
                repeat(fullCount) { add(partSize) }
                add(tail)
            }
        } else {
            val roundedSize = round4(containerSize).takeIf { it > 0.0 } ?: containerSize
            val tailRaw = totalQty - roundedSize * (fullCount - 1)
            val tail = round4(tailRaw).takeIf { it > 0.0 } ?: tailRaw
            buildList(fullCount) {
                repeat(fullCount - 1) { add(roundedSize) }
                add(tail)
            }
        }
    }

    fun defaultSplitCount(batch: StockBatch, ingredient: Ingredient): Int {
        val packSize = defaultContainerSizeInBatchUnit(batch, ingredient) ?: return 2
        return ceil(batch.remainingQty / packSize).toInt().coerceIn(2, MAX_SPLIT_CONTAINERS)
    }

    fun defaultContainerSizeInBatchUnit(batch: StockBatch, ingredient: Ingredient): Double? {
        val packQty = ingredient.usualPackQty ?: return null
        val packUnit = ingredient.usualPackUnit ?: return null
        if (!packQty.isFinite() || packQty <= EPS) return null
        if (!UnitConverter.areCompatible(packUnit, batch.unit)) return null
        val converted = UnitConverter.convert(packQty, packUnit, batch.unit)
        return converted.takeIf { it.isFinite() && it > EPS && batch.remainingQty > it * OVERSIZE_FACTOR }
    }

    fun isOversizedContainer(batch: StockBatch, ingredient: Ingredient): Boolean {
        if (ingredient.trackingMode != TrackingMode.LEVEL) return false
        if (!batch.remainingQty.isFinite() || batch.remainingQty <= EPS) return false
        val packQty = ingredient.usualPackQty ?: return false
        val packUnit = ingredient.usualPackUnit ?: return false
        if (!packQty.isFinite() || packQty <= EPS) return false
        if (!UnitConverter.areCompatible(packUnit, batch.unit)) return false
        val batchBase = UnitConverter.toBase(Quantity(batch.remainingQty, batch.unit))
        val packBase = UnitConverter.toBase(Quantity(packQty, packUnit))
        return batchBase > packBase * OVERSIZE_FACTOR
    }

    fun isOversizedSingleContainer(ingredient: Ingredient): Boolean {
        if (ingredient.trackingMode != TrackingMode.LEVEL) return false
        if (ingredient.stapleLevel == StapleLevel.OUT) return false
        if (ingredient.activeBatchCount != 1) return false
        if (!ingredient.cachedTotalQty.isFinite() || ingredient.cachedTotalQty <= EPS) return false
        val packQty = ingredient.usualPackQty ?: return false
        val packUnit = ingredient.usualPackUnit ?: return false
        if (!packQty.isFinite() || packQty <= EPS) return false
        if (!UnitConverter.areCompatible(packUnit, ingredient.baseUnit)) return false
        val packBase = UnitConverter.toBase(Quantity(packQty, packUnit))
        return ingredient.cachedTotalQty > packBase * OVERSIZE_FACTOR
    }

    private fun round4(value: Double): Double = round(value * ROUND_SCALE) / ROUND_SCALE
}
