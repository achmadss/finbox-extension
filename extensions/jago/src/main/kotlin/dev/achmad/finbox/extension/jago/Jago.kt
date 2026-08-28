package dev.achmad.finbox.extension.jago

import dev.achmad.finbox.extension.Email
import dev.achmad.finbox.extension.EmailSource
import dev.achmad.finbox.extension.EmailQuery
import dev.achmad.finbox.extension.ParsedTransaction
import dev.achmad.finbox.extension.Extension
import dev.achmad.finbox.extension.TransactionDirection
import dev.achmad.finbox.extension.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
 * Jago puts the label on its own line with the value on the next:
 * ```
 * Transaction Summary
 * To
 * BEl Shop
 * Amount
 * Rp 2.000
 * Transaction Date
 * 05 August 2026, 13:23 WIB
 * ```
 */
@Extension
class Jago : EmailSource {

    override fun methods() = listOf(PAYMENT, TRANSFER, PARTNER, DEBIT_CARD, TRANSFER_IN, OTHER)

    override fun emailQuery() = EmailQuery.from("noreply@jago.com")

    override suspend fun parse(email: Email): List<ParsedTransaction> {
        if ("jago.com" !in email.from.lowercase()) return emptyList()
        val receipt = Receipt.of(email)
        val amount = receipt.transactionAmount() ?: return emptyList()
        val summarised = receipt.hasSummary()

        return listOf(
            ParsedTransaction(
                amount = amount,
                currency = "IDR",
                // Only the summary states its own time; a debit card email has
                // none, so the mail's arrival stands in.
                date = receipt.date(*DATE).takeIf { summarised } ?: email.date,
                method = methodOf(email.subject),
                merchant = receipt.field(*MERCHANT)?.takeIf { summarised },
                // Jago's mail carries no note, and the subject is the same on
                // every method, so description stays null.
                description = null,
                reference = null,
            ),
        )
    }

    /**
     * A promotion from the same address states amounts too, so a bare currency
     * figure is only trusted in the two shapes known to be a receipt: the
     * summary or the debit card sentence.
     */
    private fun Receipt.transactionAmount(): Long? = when {
        lines.any { INVESTMENT.containsMatchIn(it) } -> null
        hasSummary() -> amount(*AMOUNT)
        lines.any { DEBIT_CARD_LINE in it.lowercase() } -> statedAmount()
        else -> null
    }

    private fun Receipt.hasSummary(): Boolean =
        lines.any { it.startsWith(SUMMARY, ignoreCase = true) }

    /**
     * The body never names the method. Partner is tested before payment: Jago
     * words some partner transactions as payments, and the partner is the more
     * specific fact.
     */
    private fun methodOf(vararg text: String): TransactionMethod {
        val joined = text.joinToString(" ").lowercase()
        return when {
            INCOMING_WORDS.containsMatchIn(joined) -> TRANSFER_IN
            DEBIT_CARD_LINE in joined -> DEBIT_CARD
            " via " in joined || "partner" in joined -> PARTNER
            "transfer" in joined -> TRANSFER
            "payment" in joined || "paid" in joined -> PAYMENT
            else -> OTHER
        }
    }

    private companion object {
        val PAYMENT = TransactionMethod("PAYMENT", "Payment", TransactionDirection.OUTGOING)
        val TRANSFER = TransactionMethod("TRANSFER", "Transfer", TransactionDirection.OUTGOING)
        val PARTNER = TransactionMethod("PARTNER", "Partner Transaction", TransactionDirection.OUTGOING)
        val DEBIT_CARD = TransactionMethod("DEBIT_CARD", "Debit Card Purchase", TransactionDirection.OUTGOING)
        val TRANSFER_IN = TransactionMethod("TRANSFER_IN", "Incoming Transfer", TransactionDirection.INCOMING)
        val OTHER = TransactionMethod("OTHER", "Other", TransactionDirection.OUTGOING)

        // Jago writes to its customers in English. Word start only, so a word
        // merely ending in one of these cannot flip the direction.
        val INCOMING_WORDS = Regex("\\b(received|incoming|refund|cashback)", RegexOption.IGNORE_CASE)

        const val SUMMARY = "Transaction Summary"
        const val DEBIT_CARD_LINE = "debit card"

        // Not "invest": every Jago footer says "from saving, transacting, to
        // investing", which would drop the lot.
        val INVESTMENT = Regex("investment pocket|stock", RegexOption.IGNORE_CASE)

        val AMOUNT = arrayOf("Amount")
        val DATE = arrayOf("Transaction Date")

        // "To" for a payment or transfer, the partner's name for the rest.
        val MERCHANT = arrayOf("To", "Jago partner")
    }
}
