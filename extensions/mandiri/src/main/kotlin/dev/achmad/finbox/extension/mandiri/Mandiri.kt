package dev.achmad.finbox.extension.mandiri

import dev.achmad.finbox.extension.Email
import dev.achmad.finbox.extension.EmailSource
import dev.achmad.finbox.extension.EmailQuery
import dev.achmad.finbox.extension.ParsedTransaction
import dev.achmad.finbox.extension.Extension
import dev.achmad.finbox.extension.TransactionDirection
import dev.achmad.finbox.extension.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
 * A label and its value share one flattened row; the day and the clock are two
 * rows of their own:
 * ```
 * Penerima
 * APOTEK KAWI JAYA BSD
 * Tanggal 27 Jul 2026
 * Jam 15:22:45 WIB
 * Nominal Transaksi Rp 41.000,00
 * No. Referensi 2607271121582462322
 * ```
 */
@Extension
class Mandiri : EmailSource {

    override fun methods() = listOf(PAYMENT, TOP_UP, SBN, TRANSFER, TRANSFER_IN, OTHER)

    override fun emailQuery() = EmailQuery.from("noreply.livin@bankmandiri.co.id")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("bankmandiri.co.id" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)

        // A labelled amount separates a receipt from a promotion, and an SBN
        // order carries no reference number, so amount is the criterion.
        val amount = receipt.amount(*AMOUNT) ?: return emptyList()

        return listOf(
            ParsedTransaction(
                amount = amount,
                currency = "IDR",
                // Stated as two rows, a day and a clock, hence splitDate.
                date = receipt.splitDate() ?: email.date,
                method = methodOf(email.subject),
                merchant = receipt.field(*MERCHANT),
                // The subject is the same on every receipt of a kind, and
                // Mandiri's mail knows no note field, so description is null.
                description = null,
                reference = receipt.field(*REFERENCE),
            ),
        )
    }

    /**
     * No QRIS method is declared: a QRIS payment arrives under the same
     * "Pembayaran Berhasil!" as any other, and a switch that cannot be honoured
     * is worse than no switch.
     */
    private fun methodOf(vararg text: String): TransactionMethod {
        val joined = text.joinToString(" ").lowercase()
        return when {
            INCOMING_WORDS.containsMatchIn(joined) -> TRANSFER_IN
            "sbn" in joined || "investasi" in joined -> SBN
            "top-up" in joined || "top up" in joined -> TOP_UP
            "transfer" in joined || "pemindahan" in joined -> TRANSFER
            "pembayaran" in joined -> PAYMENT
            else -> OTHER
        }
    }

    private companion object {
        val PAYMENT = TransactionMethod("PAYMENT", "Payment", TransactionDirection.OUTGOING)
        val TOP_UP = TransactionMethod("TOP_UP", "E-Money Top Up", TransactionDirection.OUTGOING)
        val SBN = TransactionMethod("SBN", "Government Bond Order", TransactionDirection.OUTGOING)
        val TRANSFER = TransactionMethod("TRANSFER", "Transfer", TransactionDirection.OUTGOING)
        val TRANSFER_IN = TransactionMethod("TRANSFER_IN", "Incoming Transfer", TransactionDirection.INCOMING)
        val OTHER = TransactionMethod("OTHER", "Other", TransactionDirection.OUTGOING)

        // Word start only, or "Termasuk" reads as money arriving.
        val INCOMING_WORDS = Regex("\\b(masuk|diterima|kredit|refund)", RegexOption.IGNORE_CASE)

        val AMOUNT = arrayOf("Nominal")
        val REFERENCE = arrayOf("No. Referensi", "Nomor Referensi")

        // "Penerima" for a QR payment, the provider's name for a top up.
        val MERCHANT = arrayOf("Penerima", "Penyedia Jasa")
    }
}
