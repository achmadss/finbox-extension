package dev.achmad.finbox.parser.mandiri

import dev.achmad.finbox.parser.Email
import dev.achmad.finbox.parser.EmailParser
import dev.achmad.finbox.parser.EmailQuery
import dev.achmad.finbox.parser.ParsedTransaction
import dev.achmad.finbox.parser.Parser
import dev.achmad.finbox.parser.TransactionDirection
import dev.achmad.finbox.parser.TransactionMethod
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

    override fun methods() = listOf(PAYMENT, TOP_UP, SBN, TRANSFER, TRANSFER_IN, OTHER)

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
                method = methodOf(email.subject),
                merchant = receipt.field(*MERCHANT),
                // The subject is the same on every receipt of a kind, so it
                // describes nothing. No note field is known in Mandiri's mail;
                // left null until one turns up.
                description = null,
                reference = receipt.field(*REFERENCE),
            ),
        )
    }

    /**
     * Which method a receipt is, from the subject — the body never names it.
     *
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
