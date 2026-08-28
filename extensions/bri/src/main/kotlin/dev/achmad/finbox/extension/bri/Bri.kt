package dev.achmad.finbox.extension.bri

import dev.achmad.finbox.extension.Email
import dev.achmad.finbox.extension.EmailSource
import dev.achmad.finbox.extension.EmailQuery
import dev.achmad.finbox.extension.ParsedTransaction
import dev.achmad.finbox.extension.Extension
import dev.achmad.finbox.extension.TransactionDirection
import dev.achmad.finbox.extension.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
 * They arrive as html tables, which flatten to one line per row:
 * ```
 * Nomor Referensi 192779074268
 * Tanggal Transaksi 11 Aug 2026, 10:30:27 WIB
 * Jenis Transaksi QRIS Bayar
 * Nama Merchant Warkop Maharani
 * Nominal Rp13.000
 * Biaya Admin Rp0
 * ```
 */
@Extension
class Bri : EmailSource {

    override fun methods() = listOf(QRIS, BIFAST, TRANSFER, BRIZZI, TRANSFER_IN, OTHER)

    // One address for every notification; the method is in the subject and body.
    override fun emailQuery() = EmailQuery.from("BankBRI@bri.co.id")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("bri.co.id" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)

        // A receipt states a reference number and what was charged; OTPs and
        // promotions state neither.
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
                // The receipt's timestamp is when BRI booked it; the mail's
                // arrival is only a fallback.
                date = receipt.date(*DATE) ?: email.date,
                method = methodOf(stated, email.subject),
                merchant = receipt.field(*MERCHANT),
                description = receipt.note(),
                reference = reference,
            ),
        )
    }

    /**
     * Order matters: "Transfer BI-FAST" contains "transfer", and a top up is
     * worded as a purchase, so the narrower wording is tested first. Anything
     * unrecognised lands in [OTHER].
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
     * BRImo leaves an empty value in place, so the reader hands back the next
     * line — usually another label. Both a known label and "-" (BRImo for an
     * empty box) are dropped. The kind and subject are the same on every
     * receipt, so this note is the only text that differs.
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

        /** Everything this extension reads, so a note can be told from a label. */
        val LABELS = AMOUNT + FEE + TOTAL + REFERENCE + DATE + TYPE + MERCHANT + NOTE +
            arrayOf("Sumber Dana", "Rekening Sumber Dana", "Nama Sumber Dana", "Bank Tujuan",
                "Nomor Tujuan", "Alias Penerima", "Lokasi Merchant", "Nomor Kartu")
    }
}
