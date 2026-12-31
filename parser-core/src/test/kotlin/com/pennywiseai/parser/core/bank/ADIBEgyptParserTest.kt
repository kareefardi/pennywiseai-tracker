package com.pennywiseai.parser.core.bank

import com.pennywiseai.parser.core.ParsedAvailableCredit
import com.pennywiseai.parser.core.TransactionType
import com.pennywiseai.parser.core.test.ExpectedTransaction
import com.pennywiseai.parser.core.test.ParserTestCase
import com.pennywiseai.parser.core.test.ParserTestUtils
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.math.BigDecimal

class ADIBEgyptParserTest {
    @TestFactory
    fun `adib egypt parser handles each format`(): List<DynamicTest> {
        val cases = listOf(
            ParserTestCase(
                name = "Covered card purchase",
                message = "Your Covered Card *3333 was charged for EGP200.00 at TEST*SHOP NAME, EGYPT on 02/03/26 at 10:10. Your available card limit is EGP9000.50",
                sender = "ADIB",
                expected = ExpectedTransaction(
                    amount = BigDecimal("200.00"),
                    currency = "EGP",
                    type = TransactionType.CREDIT,
                    merchant = "TEST*SHOP NAME",
                    accountLast4 = "3333",
                    creditLimit = BigDecimal("9000.50"),
                    isFromCard = true,
                    reportedAvailableCredit = ParsedAvailableCredit(BigDecimal("9000.50"), "EGP")
                )
            ),
            ParserTestCase(
                name = "Covered card purchase in foreign currency",
                message = "Your Covered Card *3333 was charged for USD20.00 at TEST SHOP, IRELAND on 02/03/26 at 10:10. Your available card limit is EGP1000.00",
                sender = "ADIB",
                expected = ExpectedTransaction(
                    amount = BigDecimal("20.00"),
                    currency = "USD",
                    type = TransactionType.CREDIT,
                    merchant = "TEST SHOP",
                    accountLast4 = "3333",
                    creditLimit = BigDecimal("1000.00"),
                    isFromCard = true,
                    accountCurrency = "EGP",
                    reportedAvailableCredit = ParsedAvailableCredit(BigDecimal("1000.00"), "EGP")
                )
            ),
            ParserTestCase(
                name = "Account debit",
                message = "تم خصم 310.00 EGP من حسابك 100000004444 فى 02/03/2026 09:09:09 PM علما بأن رصيدكم الحالي 1000.40 برجاء الدخول على الرابط التالى",
                sender = "ADIB EGYPT",
                expected = ExpectedTransaction(
                    amount = BigDecimal("310.00"),
                    currency = "EGP",
                    type = TransactionType.EXPENSE,
                    merchant = "Account Debit",
                    accountLast4 = "4444",
                    balance = BigDecimal("1000.40")
                )
            ),
            ParserTestCase(
                name = "Account debit into overdraft",
                message = "تم خصم 100.00 EGP من حسابك 100000004444 فى 02/03/2026 10:10:10 PM علما بأن رصيدكم الحالي -50.60 برجاء الدخول",
                sender = "ADIB EGYPT",
                expected = ExpectedTransaction(
                    amount = BigDecimal("100.00"),
                    currency = "EGP",
                    type = TransactionType.EXPENSE,
                    merchant = "Account Debit",
                    accountLast4 = "4444",
                    balance = BigDecimal("-50.60")
                )
            ),
            ParserTestCase(
                name = "Instant transfer received",
                message = "Your account ending in 4444 has been credited the amount of 200.00 for an IPN transfer from TEST NAME on 2026-03-02 12:30 Txn Ref: ab12cd34 For further details please call 10000",
                sender = "ADIB EGYPT",
                expected = ExpectedTransaction(
                    amount = BigDecimal("200.00"),
                    currency = "EGP",
                    type = TransactionType.INCOME,
                    merchant = "TEST NAME",
                    accountLast4 = "4444",
                    reference = "ab12cd34"
                )
            ),
            ParserTestCase(
                name = "Second message for the same credit",
                message = "عميلنا العزيز, نوجه عناية سيادتكم أنه تم إضافة 200.00 EGP الى حسابك رقم 100000004444 فى 02/03/2026 12:30:18 PM علما بأن رصيدكم الحالى 1200.40 شكرا لاختيارك ADIB",
                sender = "ADIB EGYPT",
                shouldParse = false
            ),
            ParserTestCase(
                name = "Instalment reminder",
                message = "عميلنا العزيز نذكركم بميعاد استحقاق قسط 4-يناير-2027 بمبلغ 1000 جم . برجاء تجاهل الرسالة في حالة السداد",
                sender = "ADIB EGYPT",
                shouldParse = false
            ),
            ParserTestCase(
                name = "UAE card",
                message = "Your Covered Card *3333 was charged for AED200.00 at TEST SHOP, UAE on 02/03/26 at 10:10. Your available card limit is AED2000.00",
                sender = "ADIB",
                shouldParse = false
            )
        )
        val handleCases = listOf(
            "ADIB" to true,
            "ADIB EGYPT" to true,
            "ADIB-Egypt" to true,
            "ADCBAlert" to false,
            "CIB" to false
        )
        return ParserTestUtils.runTestSuite(ADIBEgyptParser(), cases, handleCases)
    }
}
