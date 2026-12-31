package com.pennywiseai.parser.core.bank

import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import java.math.BigDecimal

/**
 * Parser for National Bank of Kuwait - Egypt (NBK Egypt) SMS.
 *
 * Supported formats:
 * - Instant transfer sent: "تم تنفيذ تحويل لحظى من حسابكم رقم <acct>****** بمبلغ <amt> جـم يوم <date> الساعة <time> رقم التحويل <ref>"
 * - Instant transfer received: "تم استلام تحويل لحظى لحسابكم رقم <acct>****** يوم <date> الساعة <time> من <name> بمبلغ <amt> جم رقم التحويل <ref>"
 * - Instant transfer returned: "تم رد التحويل اللحظى إلى حسابكم رقم <acct>****** بمبلغ <amt> جم إلى <name> يوم ... الرصيد الحالى <bal>"
 * - Debit card purchase: "تم خصم مبلغ <amt> EGP من بطاقة الخصم المباشر المنتهية ب <last4> عند <merchant> فى <date> . <time> الرصيد المتاح <bal>"
 * - Fees: "تم خصم <amt> EGP رسوم مصاريف <kind> الخاصة بحسابكم رقم <account> في <date>"; the bank also sends
 *   these with the amount and the account number swapped.
 * - Account entries: "Your Saving Accounts has been credited by <amt> EGP on <date>"
 * - Currency exchange: "... has been debited by <amt> USD , and your Saving Accounts has been credited by <amt> EGP on <date>"
 *
 * The masked account reads right to left: "61234******" is an account ending in 1234.
 *
 * Sender: "NBK-Egypt".
 */
class NBKEgyptParser : BankParser() {

    override fun getBankName() = "NBK Egypt"

    override fun getCurrency() = "EGP"

    override fun canHandle(sender: String): Boolean =
        sender.uppercase().replace(SENDER_SEPARATOR, "").contains("NBKEGYPT")

    override fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
        val body = smsBody.replace(IGNORED_MARKS, "")

        fun transaction(
            amount: String,
            type: TransactionType,
            merchant: String,
            account: String? = null,
            currency: String = getCurrency(),
            reference: String? = null,
            balance: String? = null,
            isFromCard: Boolean = false
        ): ParsedTransaction? = money(amount)?.let { ParsedTransaction(
            amount = it,
            type = type,
            merchant = merchant.trim(),
            reference = reference,
            accountLast4 = account?.filter { it.isDigit() }?.takeLast(4)?.ifEmpty { null },
            balance = balance?.let(::money),
            smsBody = smsBody,
            sender = sender,
            timestamp = timestamp,
            bankName = getBankName(),
            isFromCard = isFromCard,
            currency = currency
        ) }

        SENT.find(body)?.destructured?.let { (account, amount, reference) ->
            return transaction(amount, TransactionType.EXPENSE, "InstaPay Transfer", account, reference = reference)
        }
        RECEIVED.find(body)?.destructured?.let { (account, name, amount, reference) ->
            return transaction(amount, TransactionType.INCOME, name, account, reference = reference)
        }
        RETURNED.find(body)?.destructured?.let { (account, amount, reference, balance) ->
            return transaction(amount, TransactionType.INCOME, "InstaPay Refund", account, reference = reference, balance = balance)
        }
        CARD.find(body)?.destructured?.let { (amount, currency, card, merchant, balance) ->
            return transaction(amount, TransactionType.EXPENSE, merchant, card, currency, balance = balance, isFromCard = true)
        }
        FEE.find(body)?.destructured?.let { (amount, currency, account) ->
            return transaction(amount, TransactionType.EXPENSE, FEE_LABEL, account, currency)
        }
        FEE_SWAPPED.find(body)?.destructured?.let { (account, amount, currency) ->
            return transaction(amount, TransactionType.EXPENSE, FEE_LABEL, account, currency)
        }
        // Before the plain entries: this message holds one of each.
        EXCHANGE.find(body)?.destructured?.let { (amount, currency) ->
            return transaction(amount, TransactionType.TRANSFER, "Currency Exchange", currency = currency)
        }
        ENTRY.find(body)?.destructured?.let { (direction, amount, currency) ->
            return if (direction.equals("credited", ignoreCase = true)) {
                transaction(amount, TransactionType.INCOME, "Account Credit", currency = currency)
            } else {
                transaction(amount, TransactionType.EXPENSE, "Account Debit", currency = currency)
            }
        }
        return null
    }

    private fun money(raw: String): BigDecimal? = raw.replace(",", "").toBigDecimalOrNull()

    private companion object {
        val SENDER_SEPARATOR = Regex("""[\s\-_]""")

        /** Direction marks, and the tatweel the bank stretches "جـم" and "بــ" with. */
        val IGNORED_MARKS = Regex("[\u0640\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]")

        const val FEE_LABEL = "Bank Fees"
        const val AMT = """([\d,]+(?:\.\d+)?)"""
        const val EGP = """\s*(?:جم|جنيه|EGP)"""

        /** "تم" as a word of its own, so "لم يتم" ("was not") never matches. */
        const val DONE = """(?<![ء-ي])تم"""
        const val ACCOUNT = """حسابكم\s+رقم\s+([\d*]+)"""

        val SENT = Regex("""$DONE\s+تنفيذ\s+تحويل\s+لحظ[ىي]\s+من\s+$ACCOUNT\s+بمبلغ\s+$AMT$EGP.*?رقم\s+التحويل\s+(\w+)""")
        val RECEIVED = Regex("""$DONE\s+استلام\s+تحويل\s+لحظ[ىي]\s+ل$ACCOUNT\s+يوم\s+\S+\s+الساعة\s+\S+\s+من\s+(.+?)\s+بمبلغ\s+$AMT$EGP\s+رقم\s+التحويل\s+(\w+)""")
        val RETURNED = Regex("""$DONE\s+رد\s+التحويل\s+اللحظ[ىي]\s+[إا]لى\s+$ACCOUNT\s+بمبلغ\s+$AMT$EGP.*?رقم\s+التحويل\s+(\w+)\s+الرصيد\s+الحال[ىي]\s+$AMT""")
        val CARD = Regex("""$DONE\s+خصم\s+مبلغ\s+$AMT\s*([A-Z]{3})\s+من\s+بطاقة\s+الخصم\s+المباشر\s+المنتهية\s+ب\s*([\d*]+)\s+عند\s+(.+?)\s+ف[ىي]\s+\d.*?الرصيد\s+المتاح\s+$AMT""")
        val FEE = Regex("""$DONE\s+خصم\s+$AMT\s*([A-Z]{3})\s+رسوم\s+.*?حسابكم\s+رقم\s+(\d{6,})""")
        val FEE_SWAPPED = Regex("""$DONE\s+خصم\s+(\d{6,})\s+رسوم\s+.*?حسابكم\s+رقم\s+$AMT\s*([A-Z]{3})""")
        const val YOUR_ACCOUNT = """\byour\s+[A-Za-z ]*?accounts?\s+has\s+been"""
        val EXCHANGE = Regex(
            """$YOUR_ACCOUNT\s+debited\s+by\s+$AMT\s*([A-Z]{3})\s*,\s*and\s+$YOUR_ACCOUNT\s+credited\s+by""",
            RegexOption.IGNORE_CASE
        )
        val ENTRY = Regex("""$YOUR_ACCOUNT\s+(credited|debited)\s+by\s+$AMT\s*([A-Z]{3})\s+on\b""", RegexOption.IGNORE_CASE)
    }
}
