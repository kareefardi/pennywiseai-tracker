package com.pennywiseai.tracker.data.manager

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.pennywiseai.tracker.data.database.PennyWiseDatabase
import com.pennywiseai.tracker.data.database.entity.TransactionEntity
import com.pennywiseai.tracker.data.database.entity.TransactionType
import com.pennywiseai.tracker.data.database.entity.TransactionType.EXPENSE
import com.pennywiseai.tracker.data.database.entity.TransactionType.INCOME
import com.pennywiseai.tracker.data.database.entity.TransactionType.TRANSFER
import com.pennywiseai.tracker.data.repository.GoalRepository
import com.pennywiseai.tracker.data.repository.TransactionRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime

/** Which InstaPay rows are paired as one transfer without asking, on a real Room database. */
class OwnTransferMatcherTest {
    private val db = Room.inMemoryDatabaseBuilder(
        mockk<Context>(relaxed = true).also { every { it.applicationContext } returns it },
        PennyWiseDatabase::class.java
    ).setDriver(BundledSQLiteDriver()).build()
    private val dao = db.transactionDao()
    private val repository = TransactionRepository(
        dao, mockk(relaxed = true), mockk(relaxed = true), db.categoryDao(), GoalRepository(db.goalDao(), dao, db), db.refundLinkDao()
    )
    private val matcher = OwnTransferMatcher(dao, db.transactionSplitDao(), repository)
    private val at = LocalDateTime.of(2026, 3, 5, 12, 0)

    @After
    fun close() = db.close()

    private var next = 0
    private fun row(
        type: TransactionType, bank: String, account: String, time: LocalDateTime = at, amount: String = "500",
        body: String = "تم تنفيذ تحويل لحظي", edit: TransactionEntity.() -> TransactionEntity = { this }
    ): Long = runBlocking {
        dao.insertTransaction(
            TransactionEntity(
                amount = BigDecimal(amount), merchantName = "InstaPay Transfer", category = "Others", transactionType = type,
                dateTime = time, transactionHash = "h${next++}", bankName = bank, accountNumber = account, currency = "EGP",
                smsBody = body, createdAt = at, updatedAt = at
            ).edit()
        )
    }

    private fun sent(time: LocalDateTime = at, amount: String = "500", edit: TransactionEntity.() -> TransactionEntity = { this }) =
        row(EXPENSE, "CIB Egypt", "1111", time, amount, edit = edit)

    private fun received(time: LocalDateTime = at.plusMinutes(1), body: String = "credited for an IPN transfer", account: String = "2222") =
        row(INCOME, "NBK Egypt", account, time, "500.00", body)

    private fun match() = runBlocking { matcher.match() }
    private fun get(id: Long) = runBlocking { dao.getTransactionById(id)!! }

    @Test
    fun `money out of one account and into another is one transfer`() {
        val out = sent()
        val into = received()
        assertEquals(1, match())
        assertEquals(listOf(TRANSFER, TRANSFER), listOf(get(out), get(into)).map { it.transactionType })
        assertNotNull(get(out).transferPairId)
        assertEquals(get(out).transferPairId, get(into).transferPairId)
        assertEquals("1111" to "2222", get(into).fromAccount to get(into).toAccount)
        assertEquals("a second run finds nothing", 0, match())
    }

    @Test
    fun `a pair the user took apart stays apart`() {
        val out = sent()
        received()
        match()
        assertTrue(runBlocking { repository.unmarkTransferPair(out) })
        assertEquals(0, match())
        assertEquals(EXPENSE, get(out).transactionType)
    }

    @Test
    fun `two possible matches are left to the user`() {
        sent()
        received()
        received(at.plusMinutes(2), account = "3333")
        assertEquals(0, match())
    }

    @Test
    fun `two transfers out for one in are left to the user`() {
        sent()
        sent(at.plusMinutes(1))
        received()
        assertEquals(0, match())
    }

    @Test
    fun `a late, refunded or ordinary deposit isn't the other side`() {
        sent()
        received(at.plusMinutes(4))
        received(body = "تم رد التحويل اللحظى")
        received(body = "Cash deposit")
        assertEquals(0, match())
    }

    @Test
    fun `money back into the same account isn't a transfer`() {
        sent()
        row(INCOME, "CIB Egypt", "1111")
        assertEquals(0, match())
    }

    @Test
    fun `a row that was edited, pays a card or is left out of totals isn't touched`() {
        val edits = listOf<TransactionEntity.() -> TransactionEntity>(
            { copy(updatedAt = at.plusHours(1)) }, { copy(paysCard = "CIB Egypt_9999") }, { copy(excludedFromAnalytics = true) }
        )
        edits.forEachIndexed { day, edit ->
            sent(at.plusDays(day.toLong()), edit = edit)
            received(at.plusDays(day.toLong()))
        }
        assertEquals(0, match())
    }
}
