package dev.achmad.finbox.extension.bni

import dev.achmad.finbox.extension.Email
import dev.achmad.finbox.extension.EmailSource
import dev.achmad.finbox.extension.EmailQuery
import dev.achmad.finbox.extension.ParsedTransaction
import dev.achmad.finbox.extension.Extension
import dev.achmad.finbox.extension.TransactionDirection
import dev.achmad.finbox.extension.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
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
 */
@Extension
class Bni : EmailSource {

    override fun methods() = listOf(QRIS, TOP_UP, TRANSFER, TRANSFER_IN, OTHER)

    // One address for everything; the subject names the method.
    override fun emailQuery() = EmailQuery.from("wondr@bni.co.id")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("bni.co.id" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)

        // A receipt states a reference id and a total; promotions and OTPs
        // state neither.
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
                // Absent on a top up, which names the topped-up card instead;
                // an unnamed transfer leaves a trailing dash in the cell.
                merchant = receipt.field(*MERCHANT)?.trim(' ', '-')?.ifBlank { null },
                // BNI's mail knows no note field, and the subject is the same
                // on every method, so description stays null.
                description = null,
                reference = reference,
            ),
        )
    }

    /**
     * "Jenis transaksi" names only QRIS; a top up and a transfer are named by
     * the subject alone. Anything unrecognised lands in [OTHER] — wondr adds
     * methods without warning.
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
