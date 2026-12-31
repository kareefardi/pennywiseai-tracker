package com.pennywiseai.tracker.presentation.analytics

import com.pennywiseai.tracker.data.database.entity.BuiltinCategoryNames
import com.pennywiseai.tracker.data.database.entity.TransactionWithSplits
import com.pennywiseai.tracker.data.database.entity.countedCategory
import com.pennywiseai.tracker.domain.spending.netOf
import com.pennywiseai.tracker.ui.components.cards.isUnsortedCategory
import java.math.BigDecimal
import java.math.RoundingMode

/** How much of what Analytics shows has a category: whole percents, rounded down so 100 means all of it. */
data class CategoryCoverage(
    val transactionCount: Int,
    val uncategorizedCount: Int,
    val amountPercent: Int
) {
    val countPercent: Int get() = (transactionCount - uncategorizedCount) * 100 / transactionCount
}

/**
 * Coverage of [rows], before refunds; null when they come to nothing. A split counts as
 * categorized, as on Home's "Needs a category", but its amounts go by each part's category.
 */
internal suspend fun categoryCoverageOf(
    rows: List<TransactionWithSplits>,
    convert: suspend (BigDecimal, String) -> BigDecimal?
): CategoryCoverage? {
    var count = 0
    var uncategorized = 0
    var total = BigDecimal.ZERO
    var covered = BigDecimal.ZERO
    for (row in rows) {
        val parts = row.getAmountByCategory().mapNotNull { (category, amount) ->
            convert(amount, row.transaction.currency)?.takeIf { it.signum() > 0 }?.let { category to it }
        }
        if (parts.isEmpty()) continue
        count++
        if (row.splits.isEmpty() && needsSorting(row.transaction.category)) uncategorized++
        parts.forEach { (category, amount) ->
            total += amount
            if (!needsSorting(category)) covered += amount
        }
    }
    if (count == 0) return null
    val percent = (covered * BigDecimal(100)).divide(total, 0, RoundingMode.DOWN).toInt()
    return CategoryCoverage(count, uncategorized, percent)
}

private fun needsSorting(category: String): Boolean =
    isUnsortedCategory(category) || category == BuiltinCategoryNames.current("Others")

/**
 * Totals category allocations from rows that already count. With a category filter, each row's
 * share uses the sum of the family's net allocations. The headline still counts whole transactions.
 */
internal suspend fun calculateCategoryBreakdown(
    rows: List<TransactionWithSplits>,
    categoryFilter: Set<String>?,
    parentOf: Map<String, String>,
    colors: Map<String, String>,
    refundsByCategory: Map<String, BigDecimal>,
    headline: BigDecimal,
    convert: suspend (BigDecimal, String) -> BigDecimal?
): List<CategoryData> {
    val categoryAmounts = mutableMapOf<String, BigDecimal>()
    val categoryTransactionCounts = mutableMapOf<String, Int>()
    val categoryMerchants = mutableMapOf<String, MutableMap<String, MerchantData>>()

    for (row in rows) {
        val tx = row.transaction
        row.getAmountByCategory().forEach { (category, amount) ->
            val rawCategory = countedCategory(category)
            if (categoryFilter != null && (rawCategory !in categoryFilter || amount.signum() == 0)) return@forEach
            val name = parentOf[rawCategory] ?: rawCategory
            val converted = convert(amount, tx.currency) ?: return@forEach
            categoryAmounts[name] = (categoryAmounts[name] ?: BigDecimal.ZERO) + converted
            categoryTransactionCounts[name] = (categoryTransactionCounts[name] ?: 0) + 1
            categoryMerchants.getOrPut(name) { mutableMapOf() }
                .merge(tx.merchantName, MerchantData(tx.merchantName, converted, 1, tx.isRecurring)) { a, b ->
                    MerchantData(a.name, a.amount + b.amount, a.transactionCount + 1, a.isSubscription || b.isSubscription)
                }
        }
    }

    refundsByCategory.forEach { (category, refund) ->
        val gross = categoryAmounts[category]
        if (categoryFilter == null || gross != null) {
            categoryAmounts[category] = netOf(gross ?: BigDecimal.ZERO, refund)
        }
    }
    val shareTotal = if (categoryFilter == null) headline else categoryAmounts.values.sumOf { it }
    return categoryAmounts.map { (name, total) ->
        CategoryData(
            name = name,
            amount = total,
            percentage = shareOf(total, shareTotal),
            transactionCount = categoryTransactionCounts[name] ?: 0,
            color = colors[name],
            topMerchants = categoryMerchants[name].orEmpty().values
                .sortedByDescending { it.amount }
                .take(CATEGORY_TOP_MERCHANTS)
        )
    }.sortedByDescending { it.amount }
}
