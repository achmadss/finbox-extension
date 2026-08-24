package dev.achmad.finbox.parser.bri

import dev.achmad.finbox.parser.Email
import dev.achmad.finbox.parser.EmailParser
import dev.achmad.finbox.parser.EmailQuery
import dev.achmad.finbox.parser.ParsedTransaction
import dev.achmad.finbox.parser.Parser
import dev.achmad.finbox.parser.TransactionDirection
import dev.achmad.finbox.parser.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
 * Parser for BRImo transaction receipts.
 *
 * They arrive as html tables, which flatten to one line per row:
 * ```
 * Nomor Referensi 192779074268
 * Tanggal Transaksi 11 Aug 2026, 10:30:27 WIB
 * Jenis Transaksi QRIS Bayar
 * Nama Merchant Warkop Maharani
 * Nominal Rp13.000
 * Biaya Admin Rp0
 * ```
 * Every field is read by its label: QRIS, transfer and BRIZZI receipts share no
 * common template, and BRI adds methods without warning.
 */
@Parser
class BriParser : EmailParser {

    override fun methods() = listOf(QRIS, BIFAST, TRANSFER, BRIZZI, TRANSFER_IN, OTHER)

    // One address for every notification; the method is in the subject and body.
    override fun emailQuery() = EmailQuery.from("BankBRI@bri.co.id")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("bri.co.id" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)

        // A receipt states a reference number and what was charged. Statements,
        // OTPs and promotions from the same address state neither.
        val reference = receipt.field(*REFERENCE) ?: return emptyList()

        // Nominal is what was spent, Total is that plus the admin fee — the
        // ledger wants what actually left the account.
        val nominal = receipt.amount(*AMOUNT)
        val fee = receipt.amount(*FEE) ?: 0L
        val amount = nominal?.plus(fee) ?: receipt.amount(*TOTAL) ?: return emptyList()

        val stated = receipt.field(*TYPE).orEmpty()

        return listOf(
            ParsedTransaction(
                amount = amount,
                currency = "IDR",
                // The body's timestamp is when BRI booked it; the mail's own
                // arrival is close but not the same, so it is only the fallback.
                date = receipt.date(*DATE) ?: email.date,
                method = methodOf(stated, email.subject),
                merchant = receipt.field(*MERCHANT),
                description = receipt.note(),
                reference = reference,
            ),
        )
    }

    /**
     * Which method a receipt is, from what BRI called it.
     *
     * Order is the whole trick: "Transfer BI-FAST" contains "transfer", so the
     * narrower wording is tested first, and BRIZZI before either since a top up
     * is worded as a purchase. Anything unrecognised lands in [OTHER] — a
     * visible, switchable row beats one booked as a transfer it wasn't.
     */
    private fun methodOf(vararg text: String): TransactionMethod {
        val joined = text.joinToString(" ").lowercase()
        return when {
            INCOMING_WORDS.containsMatchIn(joined) -> TRANSFER_IN
            "brizzi" in joined -> BRIZZI
            "qris" in joined -> QRIS
            "bi-fast" in joined || "bifast" in joined -> BIFAST
            "transfer" in joined || "pemindahan" in joined -> TRANSFER
            else -> OTHER
        }
    }

    /**
     * What the sender typed on the transfer, when they typed anything.
     *
     * Not the transaction kind and not the subject: both of those are the same
     * on every receipt of a method, so neither describes anything. This is the
     * one line here that differs transaction to transaction.
     *
     * BRImo leaves the label in with the value empty, so the receipt reader
     * hands back the line after it — usually the next label. One of this
     * receipt's own labels is not a note, and "-" is BRImo saying the box was
     * left blank.
     */
    private fun Receipt.note(): String? = field(*NOTE)?.trim()?.takeIf { value ->
        value != "-" && value.isNotEmpty() &&
            LABELS.none { value.startsWith(it, ignoreCase = true) }
    }

    private companion object {
        val QRIS = TransactionMethod("QRIS", "QRIS Payment", TransactionDirection.OUTGOING)
        val BIFAST = TransactionMethod("TRANSFER_BI_FAST", "BI-Fast Transfer", TransactionDirection.OUTGOING)
        val TRANSFER = TransactionMethod("TRANSFER", "Transfer", TransactionDirection.OUTGOING)
        val BRIZZI = TransactionMethod("BRIZZI", "BRIZZI Top Up", TransactionDirection.OUTGOING)
        val TRANSFER_IN = TransactionMethod("TRANSFER_IN", "Incoming Transfer", TransactionDirection.INCOMING)
        val OTHER = TransactionMethod("OTHER", "Other", TransactionDirection.OUTGOING)

        // Word start only, or "Biaya Termasuk PPN" reads as money arriving. No
        // trailing boundary, so "dikreditkan" still counts.
        val INCOMING_WORDS = Regex("\\b(masuk|diterima|kredit|refund)", RegexOption.IGNORE_CASE)

        val AMOUNT = arrayOf("Nominal")
        val FEE = arrayOf("Biaya Admin")
        val TOTAL = arrayOf("Total Transaksi", "Total")
        val REFERENCE = arrayOf("Nomor Referensi", "No. Ref", "No Ref")
        val DATE = arrayOf("Tanggal Transaksi", "Tanggal")
        val TYPE = arrayOf("Jenis Transaksi")
        val MERCHANT = arrayOf("Nama Merchant", "Nama Tujuan")
        val NOTE = arrayOf("Catatan", "Berita")

        /** Everything this parser reads, so a note can be told from a label. */
        val LABELS = AMOUNT + FEE + TOTAL + REFERENCE + DATE + TYPE + MERCHANT + NOTE +
            arrayOf("Sumber Dana", "Rekening Sumber Dana", "Nama Sumber Dana", "Bank Tujuan",
                "Nomor Tujuan", "Alias Penerima", "Lokasi Merchant", "Nomor Kartu")
    }
}
