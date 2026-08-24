package dev.achmad.finbox.parser.bri

import dev.achmad.finbox.parser.Email
import dev.achmad.finbox.parser.EmailParser
import dev.achmad.finbox.parser.EmailQuery
import dev.achmad.finbox.parser.ParsedTransaction
import dev.achmad.finbox.parser.Parser
import dev.achmad.finbox.parser.TransactionDirection
import dev.achmad.finbox.parser.TransactionType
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
 * common template, and BRI adds types without warning.
 */
@Parser
class BriParser : EmailParser {

    override fun types() = listOf(QRIS, BIFAST, TRANSFER, BRIZZI, INCOMING, OTHER)

    // One address for every notification; the type is in the subject and body.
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
                type = typeOf(stated, email.subject),
                merchant = receipt.field(*MERCHANT),
                description = stated.ifBlank { email.subject.trim() }.ifBlank { null },
                reference = reference,
            ),
        )
    }

    /**
     * Which type a receipt is, from what BRI called it.
     *
     * Order is the whole trick: "Transfer BI-FAST" contains "transfer", so the
     * narrower wording is tested first, and BRIZZI before either since a top up
     * is worded as a purchase. Anything unrecognised lands in [OTHER] — a
     * visible, switchable row beats one booked as a transfer it wasn't.
     */
    private fun typeOf(vararg text: String): TransactionType {
        val joined = text.joinToString(" ").lowercase()
        return when {
            INCOMING_WORDS.containsMatchIn(joined) -> INCOMING
            "brizzi" in joined -> BRIZZI
            "qris" in joined -> QRIS
            "bi-fast" in joined || "bifast" in joined -> BIFAST
            "transfer" in joined || "pemindahan" in joined -> TRANSFER
            else -> OTHER
        }
    }

    private companion object {
        val QRIS = TransactionType("QRIS", "QRIS Payment", TransactionDirection.OUTGOING)
        val BIFAST = TransactionType("TRANSFER_BI_FAST", "BI-Fast Transfer", TransactionDirection.OUTGOING)
        val TRANSFER = TransactionType("TRANSFER", "Transfer", TransactionDirection.OUTGOING)
        val BRIZZI = TransactionType("BRIZZI", "BRIZZI Top Up", TransactionDirection.OUTGOING)
        val INCOMING = TransactionType("INCOMING", "Incoming Transfer", TransactionDirection.INCOMING)
        val OTHER = TransactionType("OTHER", "Other", TransactionDirection.OUTGOING)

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
    }
}
