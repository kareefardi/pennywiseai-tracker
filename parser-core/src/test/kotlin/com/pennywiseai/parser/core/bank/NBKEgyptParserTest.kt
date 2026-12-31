package com.pennywiseai.parser.core.bank

import com.pennywiseai.parser.core.TransactionType
import com.pennywiseai.parser.core.test.ExpectedTransaction
import com.pennywiseai.parser.core.test.ParserTestCase
import com.pennywiseai.parser.core.test.ParserTestUtils
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.math.BigDecimal

class NBKEgyptParserTest {
    @TestFactory
    fun `nbk egypt parser handles each format`(): List<DynamicTest> {
        val cases = listOf(
            ParserTestCase(
                name = "Debit card purchase",
                message = "تم خصم مبلغ 150.25 EGP من بطاقة الخصم المباشر المنتهية ب  2222 عند TEST SHOP CAIRO فى 05/03 . 10:40 الرصيد المتاح 1000.50",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("150.25"),
                    currency = "EGP",
                    type = TransactionType.EXPENSE,
                    merchant = "TEST SHOP CAIRO",
                    accountLast4 = "2222",
                    balance = BigDecimal("1000.50"),
                    isFromCard = true
                )
            ),
            ParserTestCase(
                name = "Instant transfer sent",
                message = "تم تنفيذ تحويل لحظى من حسابكم رقم 61234****** بمبلغ 1500 جـم يوم 2026-03-05 الساعة 10:10:10 رقم التحويل 111122223333 للمزيد اتصل بـ 10000",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("1500"),
                    currency = "EGP",
                    type = TransactionType.EXPENSE,
                    merchant = "InstaPay Transfer",
                    accountLast4 = "1234",
                    reference = "111122223333",
                    isFromCard = false
                )
            ),
            ParserTestCase(
                name = "Instant transfer received",
                message = "تم استلام تحويل لحظى لحسابكم رقم 61234****** يوم 2026-03-05 الساعة 10:20:10 من TEST SENDER NAME بمبلغ 1000 جم رقم التحويل 111122223333 للمزيد اتصل بــ10000",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("1000"),
                    currency = "EGP",
                    type = TransactionType.INCOME,
                    merchant = "TEST SENDER NAME",
                    accountLast4 = "1234",
                    reference = "111122223333"
                )
            ),
            ParserTestCase(
                name = "Instant transfer returned",
                message = "تم رد التحويل اللحظى إلى حسابكم رقم 61234****** بمبلغ 250 جم إلى TEST NAME يوم 2026-03-05 الساعة 10:30:10 رقم التحويل 111122223333 الرصيد الحالى 1250.00 للمزيد اتصل بـ10000",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("250"),
                    currency = "EGP",
                    type = TransactionType.INCOME,
                    merchant = "InstaPay Refund",
                    accountLast4 = "1234",
                    balance = BigDecimal("1250.00")
                )
            ),
            ParserTestCase(
                name = "Fee",
                message = "تم خصم 12.50 EGP رسوم مصاريف كشف حساب الخاصة بحسابكم رقم 4100000000001234 في 01/10 01:26",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("12.50"),
                    currency = "EGP",
                    type = TransactionType.EXPENSE,
                    merchant = "Bank Fees",
                    accountLast4 = "1234"
                )
            ),
            ParserTestCase(
                name = "Fee with amount and account swapped",
                message = "تم خصم 4100000000001234 رسوم مصاريف خدمة الخاصة بحسابكم رقم 17.89 USD في 01/10  02:11",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("17.89"),
                    currency = "USD",
                    type = TransactionType.EXPENSE,
                    merchant = "Bank Fees",
                    accountLast4 = "1234"
                )
            ),
            ParserTestCase(
                name = "Account credited",
                message = "Your Saving Accounts has been credited by 1,004.50 USD on 31/03 at 10:50",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("1004.50"),
                    currency = "USD",
                    type = TransactionType.INCOME,
                    merchant = "Account Credit"
                )
            ),
            ParserTestCase(
                name = "Account debited",
                message = "Your Saving Accounts has been debited by 210.00 EGP on 31/03 at 10:55",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("210.00"),
                    currency = "EGP",
                    type = TransactionType.EXPENSE,
                    merchant = "Account Debit"
                )
            ),
            ParserTestCase(
                name = "Currency exchange",
                message = "Your Saving Accounts has been debited by 100.00 USD , and your Saving Accounts has been credited by 5,000.00 EGP on 05/03 at 10:45",
                sender = "NBK-Egypt",
                expected = ExpectedTransaction(
                    amount = BigDecimal("100.00"),
                    currency = "USD",
                    type = TransactionType.TRANSFER,
                    merchant = "Currency Exchange"
                )
            ),
            ParserTestCase(
                name = "Transfer not executed",
                message = "لم يتم تنفيذ تحويل لحظى من حسابكم رقم 61234****** بمبلغ 1500 جـم يوم 2026-03-05 الساعة 10:10:10 رقم التحويل 111122223333",
                sender = "NBK-Egypt",
                shouldParse = false
            ),
            ParserTestCase(
                name = "Balance summary",
                message = "Dear valued customer, Your Account Balance as follows: Saving Accounts  5,000.00 EGP as of 2026/03/01 at 02:50",
                sender = "NBK-Egypt",
                shouldParse = false
            ),
            ParserTestCase(
                name = "OTP",
                message = "To keep your account secure, DO NOT SHARE THIS CODE with anyone else. Your OTP is 123456",
                sender = "NBK-Egypt",
                shouldParse = false
            )
        )
        val handleCases = listOf(
            "NBK-Egypt" to true,
            "NBK EGYPT" to true,
            "INDIANBK" to false,
            "DHANBK" to false,
            "NBK" to false
        )
        return ParserTestUtils.runTestSuite(NBKEgyptParser(), cases, handleCases)
    }
}
