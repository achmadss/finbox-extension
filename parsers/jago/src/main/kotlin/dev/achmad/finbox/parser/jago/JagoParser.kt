package dev.achmad.finbox.parser.jago

import dev.achmad.finbox.parser.Email
import dev.achmad.finbox.parser.EmailParser
import dev.achmad.finbox.parser.EmailQuery
import dev.achmad.finbox.parser.ParsedTransaction
import dev.achmad.finbox.parser.Parser
import dev.achmad.finbox.parser.TransactionDirection
import dev.achmad.finbox.parser.TransactionMethod
import dev.achmad.finbox.lib.Receipt

/**
 * Parser for Bank Jago notifications.
 *
 * Jago writes a "Transaction Summary" with the label on its own line and the
 * value on the next:
 * ```
 * Transaction Summary
 * To
 * BEl Shop
 * Amount
 * Rp 2.000
 * Transaction Date
 * 05 August 2026, 13:23 WIB
 * ```
 * A debit card purchase is the odd one out: no summary at all, just a sentence
 * stating the amount, and no date or merchant either.
 *
 * Investment Pocket mails are ignored — a stock buy or sale moves money between
 * the user's own pockets, not out of them — and nothing Jago sends carries a
 * reference number, so the app falls back to the thread for identity.
 */
@Parser
class JagoParser : EmailParser {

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
                // Only the summary states a time of its own; a debit card email
                // has none, so the mail's own arrival has to stand in.
                date = receipt.date(*DATE).takeIf { summarised } ?: email.date,
                // The subject names it: "made a payment to", "made a transfer".
                method = methodOf(email.subject),
                merchant = receipt.field(*MERCHANT)?.takeIf { summarised },
                // Jago's mail carries no note: a partner receipt states the
                // partner, the amount and the date, and a debit card one states
                // only an amount. The subject is boilerplate, and putting it
                // here made a row with nothing in it look like a row with
                // something in it.
                description = null,
                reference = null,
            ),
        )
    }

    /**
     * What was spent, or null when the email is not a transaction at all.
     *
     * The two shapes are kept apart on purpose: a promotion from the same
     * address states amounts too ("Rp50.000 cashback"), so a bare currency
     * figure is only trusted in the one sentence known to be a receipt.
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
     * Which method a transaction used, from the subject — the body never names it.
     *
     * A partner transaction ("via GoPay") is checked before a payment: Jago
     * words some of them as payments too, and the partner is the more specific
     * fact.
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
