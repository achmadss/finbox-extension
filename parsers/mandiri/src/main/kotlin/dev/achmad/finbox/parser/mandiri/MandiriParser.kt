package dev.achmad.finbox.parser.mandiri

import dev.achmad.finbox.parser.Email
import dev.achmad.finbox.parser.EmailParser
import dev.achmad.finbox.parser.EmailQuery
import dev.achmad.finbox.parser.ParsedTransaction
import dev.achmad.finbox.parser.Parser
import dev.achmad.finbox.parser.TransactionDirection
import dev.achmad.finbox.parser.TransactionType
import dev.achmad.finbox.lib.Receipt

/**
 * Parser for Livin' by Mandiri receipts.
 *
 * A label and its value share one flattened row, and the day and the clock are
 * two rows of their own:
 * ```
 * Penerima
 * APOTEK KAWI JAYA BSD
 * Tanggal 27 Jul 2026
 * Jam 15:22:45 WIB
 * Nominal Transaksi Rp 41.000,00
 * No. Referensi 2607271121582462322
 * ```
 * Livin' renames the amount per transaction — "Nominal Transaksi", "Nominal
 * Top-up", "Nominal Investasi" — so it is read by the word all three begin
 * with; what follows is never digits, and the figure is found regardless.
 *
 * No fee is ever stated of its own: the amount shown is what left the account.
 */
@Parser
class MandiriParser : EmailParser {

    override fun types() = listOf(PAYMENT, TOP_UP, SBN, TRANSFER, INCOMING, OTHER)

    override fun emailQuery() = EmailQuery.from("noreply.livin@bankmandiri.co.id")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("bankmandiri.co.id" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)

        // A labelled nominal separates a receipt from a promotion, which states
        // its "Rp50.000" in prose. Not the reference number: an SBN order is a
        // real payment and carries none.
        val amount = receipt.amount(*AMOUNT) ?: return emptyList()

        return listOf(
            ParsedTransaction(
                amount = amount,
                currency = "IDR",
                // Stated as two rows, a day and a clock, hence splitDate.
                date = receipt.splitDate() ?: email.date,
                // The subject always names it: "Pembayaran Berhasil!".
                type = typeOf(email.subject),
                merchant = receipt.field(*MERCHANT),
                description = email.subject.trim().ifBlank { null },
                reference = receipt.field(*REFERENCE),
            ),
        )
    }

    /**
     * Which type a receipt is, from the subject — the body never names it.
     *
     * No QRIS type is declared: a QRIS payment arrives under the same
     * "Pembayaran Berhasil!" as any other, and a switch that cannot be honoured
     * is worse than no switch.
     */
    private fun typeOf(vararg text: String): TransactionType {
        val joined = text.joinToString(" ").lowercase()
        return when {
            INCOMING_WORDS.containsMatchIn(joined) -> INCOMING
            "sbn" in joined || "investasi" in joined -> SBN
            "top-up" in joined || "top up" in joined -> TOP_UP
            "transfer" in joined || "pemindahan" in joined -> TRANSFER
            "pembayaran" in joined -> PAYMENT
            else -> OTHER
        }
    }

    private companion object {
        val PAYMENT = TransactionType("PAYMENT", "Payment", TransactionDirection.OUTGOING)
        val TOP_UP = TransactionType("TOP_UP", "E-Money Top Up", TransactionDirection.OUTGOING)
        val SBN = TransactionType("SBN", "Government Bond Order", TransactionDirection.OUTGOING)
        val TRANSFER = TransactionType("TRANSFER", "Transfer", TransactionDirection.OUTGOING)
        val INCOMING = TransactionType("INCOMING", "Incoming Transfer", TransactionDirection.INCOMING)
        val OTHER = TransactionType("OTHER", "Other", TransactionDirection.OUTGOING)

        // Word start only, or "Termasuk" reads as money arriving.
        val INCOMING_WORDS = Regex("\\b(masuk|diterima|kredit|refund)", RegexOption.IGNORE_CASE)

        val AMOUNT = arrayOf("Nominal")
        val REFERENCE = arrayOf("No. Referensi", "Nomor Referensi")

        // "Penerima" for a QR payment, the provider's name for a top up.
        val MERCHANT = arrayOf("Penerima", "Penyedia Jasa")
    }
}
