package com.pennywiseai.tracker.data.manager

import com.pennywiseai.tracker.data.database.dao.TransactionDao
import com.pennywiseai.tracker.data.database.dao.TransactionSplitDao
import com.pennywiseai.tracker.data.database.entity.TransactionEntity
import com.pennywiseai.tracker.data.database.entity.TransactionType
import com.pennywiseai.tracker.data.repository.TransactionRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Marks an InstaPay transfer (Egypt's instant payment network) between two of the user's own
 * accounts as one transfer, without asking. Both banks text within moments, and the app only
 * reads the user's own messages, so the same amount out of one account and into another is the
 * same money.
 *
 * It only pairs when it's sure, as a wrong pair hides real spending: both messages name the
 * network, neither is a refund, and each is the other's only match. The rest keep the
 * "Mark as transfer" chip.
 */
@Singleton
class OwnTransferMatcher @Inject constructor(
    private val transactionDao: TransactionDao,
    private val splitDao: TransactionSplitDao,
    private val transactionRepository: TransactionRepository
) {
    private val lock = Mutex()

    /** Pairs the transfers since [since] (null for all) and returns how many pairs it made. Safe to run again. */
    suspend fun match(since: LocalDateTime? = null): Int = lock.withLock {
        val rows = transactionDao.getInstantPayments(since ?: LocalDate.ofEpochDay(0).atStartOfDay())
        findOwnTransfers(rows).count { (sent, received) ->
            !splitDao.hasSplits(sent.id) && !splitDao.hasSplits(received.id) &&
                transactionRepository.markAsTransferPair(sent, received)
        }
    }

    /** [match] for a message that just came in. */
    suspend fun matchRecent(): Int = match(since = LocalDateTime.now().minusDays(1))
}

private val MAX_GAP: Duration = Duration.ofMinutes(3)

private val INSTANT = Regex("""instapay|\bipn\b|لحظ[يى]""", RegexOption.IGNORE_CASE)

private val GIVEN_BACK = Regex("""refund|revers|return|تم\s+رد|استرداد""", RegexOption.IGNORE_CASE)

/** The (sent, received) rows in [rows] that can only be each other's side of one transfer. */
internal fun findOwnTransfers(rows: List<TransactionEntity>): List<Pair<TransactionEntity, TransactionEntity>> {
    val instant = rows.filter {
        val body = it.smsBody.orEmpty()
        !it.isDeleted && it.paysCard == null && it.accountNumber != null &&
            INSTANT.containsMatchIn(body) && !GIVEN_BACK.containsMatchIn(body)
    }
    val received = instant.filter { it.transactionType == TransactionType.INCOME }
        .groupBy { it.currency to it.amount.stripTrailingZeros() }
    val candidates = instant.filter { it.transactionType == TransactionType.EXPENSE }.flatMap { sent ->
        received[sent.currency to sent.amount.stripTrailingZeros()].orEmpty()
            .filter { it.isOtherAccountThan(sent) && Duration.between(sent.dateTime, it.dateTime).abs() <= MAX_GAP }
            .map { sent to it }
    }
    val sentCount = candidates.groupingBy { it.first.id }.eachCount()
    val receivedCount = candidates.groupingBy { it.second.id }.eachCount()
    return candidates.filter { (sent, got) ->
        sentCount[sent.id] == 1 && receivedCount[got.id] == 1 && sent.isAsRead() && got.isAsRead()
    }
}

private fun TransactionEntity.isOtherAccountThan(other: TransactionEntity): Boolean =
    bankName != other.bankName || accountNumber != other.accountNumber

/**
 * Whether the row is still what its message said. An edit stamps updatedAt, and so does "Not a
 * transfer", so a pair the user took apart is never put back.
 */
private fun TransactionEntity.isAsRead(): Boolean =
    Duration.between(createdAt, updatedAt).abs() < Duration.ofSeconds(1) &&
        loanId == null && lentSharesTotal == null && reimbursementStatus == null && !excludedFromAnalytics
