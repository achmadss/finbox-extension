package dev.achmad.finbox.parser.bni

import dev.achmad.finbox.parser.Email
import dev.achmad.finbox.parser.EmailParser
import dev.achmad.finbox.parser.EmailQuery
import dev.achmad.finbox.parser.ParsedTransaction
import dev.achmad.finbox.parser.Parser
import dev.achmad.finbox.parser.TransactionDirection
import dev.achmad.finbox.parser.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
 * Parser for wondr by BNI receipts.
 *
 * They are html tables grouped under section headings, which flatten to a label
 * and its value on one line:
 * ```
 * Penerima
 * QRIS INDOMARET
 * Tanggal & waktu transaksi
 * Tanggal 11 Agu 2026
 * Waktu 20:43:33 WIB
 * Detail pembayaran
 * Nominal Rp23.500
 * Total Rp23.500
 * Jenis transaksi QRIS
 * Reference ID 202608110843260325
 * ```
 * The headings are why the amount is read as Total and the date by shape: a
 * section titled "Nominal transaksi" or "Tanggal & waktu transaksi" is what a
 * lookup of "Nominal" or "Tanggal" hits first. Total is the honest figure
 * anyway — nominal plus admin fee, so what actually left the account.
 */
@Parser
class BniParser : EmailParser {

    override fun methods() = listOf(QRIS, TOP_UP, TRANSFER, TRANSFER_IN, OTHER)

    // One address for everything; the subject names the method
    // ("Transfer berhasil!", "Top-up berhasil!").
    override fun emailQuery() = EmailQuery.from("wondr@bni.co.id")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("bni.co.id" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)

        // A receipt states a reference id and a total. A promotion or an OTP
        // from the same address states neither.
        val reference = receipt.field(*REFERENCE) ?: return emptyList()
        val amount = receipt.amount(*TOTAL) ?: return emptyList()

        val stated = receipt.field(*TYPE).orEmpty()

        return listOf(
            ParsedTransaction(
                amount = amount,
                currency = "IDR",
                // Stated as two rows, a day and a clock, hence splitDate.
                date = receipt.splitDate() ?: email.date,
                method = methodOf(stated, email.subject),
                // Absent on a top up, which names the topped-up card instead.
                // A transfer puts the recipient's alias in the same cell, so an
                // unnamed one leaves a dash hanging off the end of the name.
                merchant = receipt.field(*MERCHANT)?.trim(' ', '-')?.ifBlank { null },
                // No note field is known in BNI's mail. The kind of transaction
                // is already the method and the subject is the same on every one
                // of them, so neither is a description of anything. Left null
                // until a receipt turns up that actually carries one.
                description = null,
                reference = reference,
            ),
        )
    }

    /**
     * Which method a receipt is, from "Jenis transaksi" and the subject.
     *
     * Only QRIS states itself in the body; a top up and a transfer are named by
     * the subject alone, which is why both are passed in. Anything unrecognised
     * lands in [OTHER] — wondr adds methods without warning.
     */
    private fun methodOf(vararg text: String): TransactionMethod {
        val joined = text.joinToString(" ").lowercase()
        return when {
            INCOMING_WORDS.containsMatchIn(joined) -> TRANSFER_IN
            "qris" in joined -> QRIS
            "top-up" in joined || "top up" in joined -> TOP_UP
            "transfer" in joined -> TRANSFER
            else -> OTHER
        }
    }

    private companion object {
        val QRIS = TransactionMethod("QRIS", "QRIS Payment", TransactionDirection.OUTGOING)
        val TOP_UP = TransactionMethod("TOP_UP", "Top Up", TransactionDirection.OUTGOING)
        val TRANSFER = TransactionMethod("TRANSFER", "Transfer", TransactionDirection.OUTGOING)
        val TRANSFER_IN = TransactionMethod("TRANSFER_IN", "Incoming Transfer", TransactionDirection.INCOMING)
        val OTHER = TransactionMethod("OTHER", "Other", TransactionDirection.OUTGOING)

        // Word start only, or "Termasuk" reads as money arriving.
        val INCOMING_WORDS = Regex("\\b(masuk|diterima|kredit|refund)", RegexOption.IGNORE_CASE)

        val TOTAL = arrayOf("Total")
        val REFERENCE = arrayOf("Reference ID", "Ref ID")
        val TYPE = arrayOf("Jenis transaksi")
        val MERCHANT = arrayOf("Penerima")
    }
}
