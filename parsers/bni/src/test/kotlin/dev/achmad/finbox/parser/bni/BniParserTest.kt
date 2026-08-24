package dev.achmad.finbox.parser.bni

import dev.achmad.finbox.parser.Email
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fixtures are real wondr by BNI notifications, flattened by the app's
 * html-to-text (one line per table row) and with names and account numbers
 * redacted.
 */
class BniParserTest {

    private val parser = BniParser()

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/bni/$name.txt")) { "missing fixture $name" }
            .bufferedReader()
            .readText()

    private fun email(
        body: String,
        subject: String = "Transaksi berhasil!",
        from: String = "wondr by BNI <wondr@bni.co.id>",
        date: Long = 0L,
    ) = Email(
        messageId = "<test@bni.co.id>",
        threadId = "t1",
        subject = subject,
        from = from,
        date = date,
        body = body,
    )

    /** A parser claims an email by returning something for it. */
    private fun claims(email: Email): Boolean =
        runBlocking { parser.parse(email) }.isNotEmpty()

    // The receipts state WIB, so the instant is fixed wherever the test runs.
    private fun wib(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int,
    ): Long = ZonedDateTime.of(year, month, day, hour, minute, second, 0, ZoneOffset.ofHours(7))
        .toInstant()
        .toEpochMilli()

    @Test
    fun `a transfer books the total, fee included, and its date is hyphenated`() {
        val parsed = runBlocking {
            parser.parse(email(fixture("transfer"), subject = "Transfer berhasil!"))
        }.single()

        // Rp20.000.000 sent, Rp2.500 admin: the total is what left the account.
        assertEquals(20_002_500L, parsed.amount)
        assertEquals("IDR", parsed.currency)
        assertEquals("TRANSFER", parsed.method?.key)
        assertEquals("NAMA PENERIMA", parsed.merchant)
        assertEquals(wib(2026, 8, 3, 6, 23, 30), parsed.date)
        assertEquals("20260803062319859497", parsed.reference)
    }

    @Test
    fun `a QRIS payment names the merchant and the method`() {
        val parsed = runBlocking { parser.parse(email(fixture("qris"))) }.single()

        assertEquals(23_500L, parsed.amount)
        assertEquals("QRIS", parsed.method?.key)
        assertEquals("QRIS INDOMARET", parsed.merchant)
        // "Jenis transaksi" says QRIS, which is already the method. Repeating it
        // as a description would claim the receipt says something about this
        // transaction when it says the same thing about every QRIS payment.
        assertNull(parsed.description)
        assertEquals(wib(2026, 8, 11, 20, 43, 33), parsed.date)
        assertEquals("202608110843260325", parsed.reference)
    }

    @Test
    fun `a top up has a free fee and no recipient, and shortens the reference label`() {
        val parsed = runBlocking {
            parser.parse(email(fixture("topup"), subject = "Top-up berhasil!"))
        }.single()

        assertEquals(500_000L, parsed.amount)
        assertEquals("TOP_UP", parsed.method?.key)
        // The card being topped up is not a payee.
        assertNull(parsed.merchant)
        assertEquals(wib(2026, 8, 5, 10, 53, 18), parsed.date)
        assertEquals("2026080510531086751", parsed.reference)
    }

    @Test
    fun `every notification is claimed, and nothing else from the same sender is`() {
        assertTrue(claims(email(fixture("transfer"))))
        assertTrue(claims(email(fixture("qris"))))
        assertTrue(claims(email(fixture("topup"))))

        // A promotion states an amount, but no total and no reference id.
        assertFalse(
            claims(
                email("Kejar cashback Rp50.000 pakai wondr by BNI bulan ini!"),
            ),
        )
        assertFalse(claims(email("Kode OTP wondr kamu adalah 123456.")))
        assertFalse(claims(email(fixture("qris"), from = "promo@tokopedia.com")))
    }

    @Test
    fun `every method a receipt parses to is one this parser declares`() {
        val declared = parser.methods().map { it.key }.toSet()
        val parsed = runBlocking {
            FIXTURES.flatMap { parser.parse(email(fixture(it.first), subject = it.second)) }
        }

        assertEquals(FIXTURES.size, parsed.size)
        parsed.forEach { assertTrue("undeclared method ${it.method?.key}", it.method?.key in declared) }
    }

    private companion object {
        /** Every fixture with the subject its mail actually carries. */
        val FIXTURES = listOf(
            "transfer" to "Transfer berhasil!",
            "qris" to "Transaksi berhasil!",
            "topup" to "Top-up berhasil!",
        )
    }
}
