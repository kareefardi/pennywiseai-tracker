package com.pennywiseai.parser.core.bank

import com.pennywiseai.parser.core.ParsedAvailableCredit
import com.pennywiseai.parser.core.ParsedTransaction
import com.pennywiseai.parser.core.TransactionType
import java.math.BigDecimal

/**
 * Parser for Abu Dhabi Islamic Bank - Egypt (ADIB Egypt) SMS.
 *
 * Supported formats:
 * - Covered (credit) card purchase (CREDIT): "Your Covered Card *<last4> was charged for EGP<amt> at <merchant>, EGYPT
 *   on <date> at <time>. Your available card limit is EGP<limit>"
 * - Account debit: "تم خصم <amt> EGP من حسابك <account> فى <date> <time> علما بأن رصيدكم الحالي <bal>"
 * - Instant transfer received: "Your account ending in <last4> has been credited the amount of <amt> for an IPN transfer
 *   from <name> on <date> <time> Txn Ref: <ref>"
 *
 * Not read: "تم إضافة <amt> EGP الى حسابك". The bank sends it seconds after the IPN message for the same
 * money, so reading both would book it twice, and nothing in it says which kind of credit it was.
 *
 * ADIB in the UAE may share the "ADIB" sender, so a card message counts only when its limit is in EGP.
 *
 * Senders: "ADIB", "ADIB EGYPT", "ADIB-Egypt".
 */
class ADIBEgyptParser : BankParser() {

    override fun getBankName() = "ADIB Egypt"

    override fun getCurrency() = "EGP"

    override fun canHandle(sender: String): Boolean =
        sender.uppercase().replace(SENDER_SEPARATOR, "") in SENDERS

    override fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
        val body = smsBody.replace(DIRECTION_MARKS, "")

        CARD.find(body)?.destructured?.let { (card, currency, amount, merchant, limit) ->
            val available = money(limit)
            return ParsedTransaction(
                amount = money(amount) ?: return null,
                type = TransactionType.CREDIT,
                merchant = merchant.replace(COUNTRY_SUFFIX, "").trim(),
                reference = null,
                accountLast4 = card,
                balance = null,
                creditLimit = available,
                smsBody = smsBody,
                sender = sender,
                timestamp = timestamp,
                bankName = getBankName(),
                isFromCard = true,
                currency = currency,
                accountCurrency = if (currency != getCurrency()) getCurrency() else null,
                reportedAvailableCredit = available?.let { ParsedAvailableCredit(it, getCurrency()) }
            )
        }

        DEBIT.find(body)?.destructured?.let { (amount, account, balance) ->
            return ParsedTransaction(
                amount = money(amount) ?: return null,
                type = TransactionType.EXPENSE,
                merchant = "Account Debit",
                reference = null,
                accountLast4 = account.takeLast(4),
                balance = money(balance),
                smsBody = smsBody,
                sender = sender,
                timestamp = timestamp,
                bankName = getBankName(),
                currency = getCurrency()
            )
        }

        IPN_IN.find(body)?.destructured?.let { (account, amount, name, reference) ->
            return ParsedTransaction(
                amount = money(amount) ?: return null,
                type = TransactionType.INCOME,
                merchant = name.trim(),
                reference = reference,
                accountLast4 = account,
                balance = null,
                smsBody = smsBody,
                sender = sender,
                timestamp = timestamp,
                bankName = getBankName(),
                currency = getCurrency()
            )
        }
        return null
    }

    private fun money(raw: String): BigDecimal? = raw.replace(",", "").toBigDecimalOrNull()

    private companion object {
        val SENDERS = setOf("ADIB", "ADIBEGYPT")
        val SENDER_SEPARATOR = Regex("""[\s\-_]""")
        val DIRECTION_MARKS = Regex("[\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]")
        val COUNTRY_SUFFIX = Regex(""",\s*[A-Z ]+$""")
        const val AMT = """([\d,]+(?:\.\d+)?)"""

        val CARD = Regex("""Your\s+Covered\s+Card\s+\*(\d{4})\s+was\s+charged\s+for\s+([A-Z]{3})\s*$AMT\s+at\s+(.+?)\s+on\s+\d.*?available\s+card\s+limit\s+is\s+EGP\s*$AMT""")
        val DEBIT = Regex("""(?<![ء-ي])تم\s+خصم\s+$AMT\s*EGP\s+من\s+حسابك\s+(\d{4,})\s+ف[ىي]\s+.*?رصيدكم\s+الحال[ىي]\s+(-?[\d,]+(?:\.\d+)?)""")
        val IPN_IN = Regex("""account\s+ending\s+in\s+(\d{4})\s+has\s+been\s+credited\s+the\s+amount\s+of\s+$AMT\s+for\s+an\s+IPN\s+transfer\s+from\s+(.+?)\s+on\s+\d.*?Txn\s+Ref:\s*(\w+)""")
    }
}
