package com.allenpeter.dailytracker.domain

import java.math.BigDecimal
import java.math.RoundingMode

/** A money movement read from a bank or wallet SMS. */
data class SmsTx(
    val type: TxType,
    val amountCents: Long,
    /** ISO code as written in the SMS ("AED", "INR" …), or null if none was given. */
    val currency: String?,
    val merchant: String?,
    val payment: Payment,
    val category: String,
)

/**
 * Reads bank, card and UPI messages such as
 *  - "Your Cr Card XX1234 was used for AED 45.50 at CARREFOUR on 13/10/2026. Avl Cr Lmt AED 9,000"
 *  - "Rs.250.00 debited from A/c XX5678 on 13-10-26 to VPA swiggy@icici (UPI Ref 1234)"
 *  - "AED 12,000.00 has been credited to your account XXX123 – Salary"
 * and ignores OTPs, promotions, bill reminders, failed and declined payments.
 * Pattern-based and fully on the phone.
 */
object BankSms {

    private val CURRENCY_WORDS = mapOf(
        "aed" to "AED", "dhs" to "AED", "dh" to "AED", "dirham" to "AED", "dirhams" to "AED",
        "inr" to "INR", "rs" to "INR", "rs." to "INR", "₹" to "INR", "rupees" to "INR",
        "usd" to "USD", "$" to "USD", "sar" to "SAR", "qar" to "QAR", "omr" to "OMR", "kwd" to "KWD", "bhd" to "BHD",
        "eur" to "EUR", "€" to "EUR", "gbp" to "GBP", "£" to "GBP",
    )

    private val CUR = "aed|dhs|dh|dirhams?|inr|rs\\.?|rupees|usd|sar|qar|omr|kwd|bhd|eur|gbp|[₹\$€£]"
    private val NUM = "(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)"

    private val IGNORE = Regex(
        "\\b(otp|one[- ]time password|verification code|passcode|do not share|never share|is your code|" +
            "declined|failed|unsuccessful|insufficient|not processed|could not|was rejected|" +
            "due date|is due|minimum amount due|min amt due|total amt due|bill of|statement|will be debited|" +
            "to be debited|request(ed)? (for|of)|requested money|collect request|offer|cashback up to|win|congratulations|" +
            "pre-?approved|apply now|emi of|loan of up to|limit increased)\\b",
    )
    private val DEBIT = Regex(
        "\\b(debited|spent|purchase|purchased|paid|withdrawn|withdrawal|sent|transferred to|debit|used for|used at|was used|" +
            "txn of|transaction of|payment of|pos|atm|for using)\\b",
    )
    private val CREDIT = Regex("\\b(credited|received|deposited|deposit|refund|refunded|reversed|reversal|cashback of|salary)\\b")
    private val BANKISH = Regex("\\b(a/c|ac|acct|account|card|upi|vpa|bank|txn|transaction|ref|imps|neft|rtgs|wallet|pos|atm|avl|available|balance)\\b")

    /**
     * [base] = the app's currency: when a message shows both ("USD 25.00 … INR 2,206.40 debited"),
     * the amount in the app's currency is the one charged, so it wins.
     */
    fun parse(body: String, base: String? = null): SmsTx? {
        val low = body.lowercase().replace('\n', ' ')
        if (ignored(low)) return null
        if (!BANKISH.containsMatchIn(low)) return parseUpiApp(body, base)
        cardBill(body, low, base)?.let { return it }
        // UPI-app wording that mentions "your bank account": "RAGAPRIYA S has sent ₹1,000 to your bank account …"
        // (money in) and "₹26,000 has been sent to monish@okicici" (money out).
        if (UPI_APP_STYLE.containsMatchIn(low)) parseUpiApp(body, base)?.let { return it }
        val isDebit = DEBIT.containsMatchIn(low)
        val isCredit = CREDIT.containsMatchIn(low)
        if (!isDebit && !isCredit) return null
        // "debited … refund" is unusual; credit words win only when there's no debit word before them.
        val type = when {
            isCredit && !isDebit -> TxType.INCOME
            isCredit && isDebit -> {
                val d = DEBIT.find(low)!!.range.first
                val c = CREDIT.find(low)!!.range.first
                if (c < d) TxType.INCOME else TxType.EXPENSE
            }
            else -> TxType.EXPENSE
        }

        val amount = findAmount(low, base) ?: return null
        val merchant = merchant(body, low, type)
        val payment = when {
            Regex("\\b(upi|vpa|gpay|phonepe|paytm|apple pay|wallet)\\b").containsMatchIn(low) -> Payment.WALLET
            Regex("\\b(card|cr card|debit card|credit card|pos)\\b").containsMatchIn(low) -> Payment.CARD
            Regex("\\b(atm|cash withdrawal)\\b").containsMatchIn(low) -> Payment.CASH
            Regex("\\b(a/c|account|neft|imps|rtgs|transfer)\\b").containsMatchIn(low) -> Payment.BANK
            else -> Payment.UNSET
        }
        val category = when {
            type == TxType.INCOME && Regex("\\b(salary|wps|payroll)\\b").containsMatchIn(low) -> "Salary"
            type == TxType.INCOME && Regex("\\b(refund|reversal|reversed|cashback)\\b").containsMatchIn(low) -> "Refund"
            Regex("\\batm\\b").containsMatchIn(low) && type == TxType.EXPENSE -> "Other"
            else -> CategoryGuess.guess(type, (merchant ?: "") + " " + low)
        }
        return SmsTx(type, amount.first, amount.second, merchant, payment, category)
    }

    /** The transaction amount — not the "available balance" or "credit limit" figures. */
    private fun findAmount(low: String, base: String? = null): Pair<Long, String?>? {
        val candidates = mutableListOf<Triple<Int, Long, String?>>()
        Regex("(?<![\\p{L}])($CUR)\\s*$NUM").findAll(low).forEach { m ->
            cents(m.groupValues[2])?.let { candidates += Triple(m.range.first, it, code(m.groupValues[1])) }
        }
        Regex("$NUM\\s*($CUR)(?![\\p{L}])").findAll(low).forEach { m ->
            cents(m.groupValues[1])?.let { candidates += Triple(m.range.first, it, code(m.groupValues[2])) }
        }
        val usable = candidates.sortedBy { it.first }.filter { (pos, _, _) ->
            val before = low.substring(maxOf(0, pos - 24), pos)
            !Regex("(bal|balance|limit|lmt|avl|available|outstanding|due)[^0-9]*$").containsMatchIn(before)
        }
        val good = (if (base != null) usable.firstOrNull { it.third == base } else null) ?: usable.firstOrNull()
        if (good != null) return good.second to good.third
        // SBI-style "A/C X1234 debited by 250.0 on 15Oct26": no currency written — it's the account's own money.
        val bare = Regex("\\b(?:debited|credited|deducted|paid|spent)\\s+(?:by|for|with|of)?\\s*$NUM(?![\\d/:-])").find(low) ?: return null
        val amount = cents(bare.groupValues[1]) ?: return null
        return amount to base

    }

    private fun code(word: String): String? = CURRENCY_WORDS[word] ?: CURRENCY_WORDS[word.trimEnd('.')]

    private fun cents(text: String): Long? = runCatching {
        BigDecimal(text.replace(",", "")).setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact()
    }.getOrNull()?.takeIf { it > 0 }

    private fun merchant(body: String, low: String, type: TxType): String? {
        val stop = "(?=\\s+on\\b|\\s+dated\\b|\\s+ref(?:no|\\b)|\\s+if\\b|\\s+not you|\\s+avl|\\s+upi\\b|\\s+via\\b|\\s+using\\b|\\s+avl\\b|\\s+txn\\b|\\s+for\\b|\\.\\s|\\. |,|;|\\(|\\s-\\s|$)"
        val patterns = buildList {
            if (type == TxType.EXPENSE) {
                // IOB: "debited for payee RAGAPRIYA S for Rs. 1500.00" / "[UPI-MONISH S]"
                add(Regex("\\bpayee\\s+([a-z0-9][a-z0-9&'. _-]{1,40}?)$stop"))
                add(Regex("\\[(?:upi|neft|imps|rtgs)[-/:]\\s*([a-z][a-z0-9&'. _-]{1,40}?)\\]"))
                add(Regex("\\bat\\s+([a-z0-9][a-z0-9&'.* _/-]{1,40}?)$stop"))
                add(Regex("\\bto\\s+(?:vpa\\s+)?(?:(?:mr|mrs|ms|dr|shri|smt|m/s)\\.?\\s+)?([a-z0-9][a-z0-9&'.@* _/-]{1,40}?)$stop"))
                // ICICI: "debited for Rs 349.00 on 15-Oct-26; NETFLIX credited."
                add(Regex("[;.]\\s*([a-z0-9][a-z0-9&'. _-]{1,30}?)\\s+credited\\b"))
                add(Regex("\\btowards\\s+([a-z0-9][a-z0-9&'. _/-]{1,40}?)$stop"))
            } else {
                add(Regex("\\bfrom\\s+(?:vpa\\s+)?(?:(?:mr|mrs|ms|dr|shri|smt|m/s)\\.?\\s+)?([a-z0-9][a-z0-9&'.@ _/-]{1,40}?)$stop"))
                add(Regex("\\bby\\s+([a-z0-9][a-z0-9&'. _/-]{1,40}?)$stop"))
            }
            add(Regex("\\binfo:?\\s*([a-z0-9][a-z0-9&'.@* _/-]{1,40}?)$stop"))
        }
        for (rx in patterns) for (m in rx.findAll(low)) {
            val g = m.groups[1] ?: continue
            val name = cleanName(body.substring(g.range.first, g.range.last + 1)) ?: continue
            return name
        }
        return null
    }

    /** Names that are really account words, amounts or a generic QR handle — not a shop or person. */
    private val NOT_A_NAME = Regex(
        "^(your|you|the|a/?c|ac|acct|account|mobile|xx|\\*+|x+\\d+|\\d|(?:rs\\.?|inr|aed|usd)(?:\\b|\\s*\\d)|₹|upi\\b|vpa\\b|bank\\b|" +
            "paytmqr|bharatpe|upiqr|qr|q\\d|gpay-|phonepe-?merchant|merchant\\b)",
        RegexOption.IGNORE_CASE,
    )

    /**
     * "swiggy@icici" → "Swiggy", "zomato.order@hdfc" → "Zomato Order", "RAVI KUMAR" → "Ravi Kumar";
     * null for "paytmqr…" QR codes, masked accounts and amounts.
     */
    internal fun cleanName(raw: String): String? {
        var name = raw.trim()
        if (name.contains('@')) {
            // A UPI id: keep the readable part, drop digits that are just phone numbers or codes.
            name = name.substringBefore('@').replace(Regex("[._-]+"), " ").replace(Regex("\\d+"), " ").replace(Regex("\\s+"), " ").trim()
        }
        // Masked phone / account numbers ("Jio 98XXXXXX12", "Card XX4321") are not part of the name.
        name = name.replace(Regex("\\b[0-9]*[xX*•]{2,}[0-9]*\\b"), " ").replace(Regex("\\s+"), " ")
        name = name.trimEnd('.', ',', ' ', '-')
        if (name.length < 2 || NOT_A_NAME.containsMatchIn(name) || name.none(Char::isLetter)) return null
        return prettify(name)
    }

    private fun prettify(name: String): String {
        val clean = name.replace(Regex("[*_]+"), " ").replace(Regex("\\s+"), " ").trim()
        // Bank SMS shout in capitals and UPI ids are lower case: "CARREFOUR MOE" → "Carrefour Moe".
        return if (clean == clean.uppercase() || clean == clean.lowercase()) {
            clean.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        } else {
            clean
        }
    }

    private val SUCCESS = Regex("\\b(successful|successfully|success|executed|completed|paid)\\b")

    /**
     * Splits a notification that lists several payments into one text per payment — on new lines
     * or "·" / "•" bullets — but only when it really has more than one amount; a normal SMS stays whole.
     */
    fun splitPayments(text: String): List<String> {
        val amounts = Regex("(?<![\\p{L}])($CUR)\\s*\\d|\\d\\s*($CUR)(?![\\p{L}])").findAll(text.lowercase()).count()
        if (amounts < 2) return listOf(text)
        val parts = text.split(Regex("\\n+|\\s*[·•]\\s+|^\\s*[·•]\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size > 1) parts else listOf(text)
    }

    /** OTPs, offers, reminders … — but "Electricity bill of ₹1,240 paid successfully" is a payment, not a bill reminder. */
    private fun ignored(low: String): Boolean {
        val success = SUCCESS.containsMatchIn(low)
        return IGNORE.findAll(low).any { !(success && it.value == "bill of") }
    }

    private val UPI_APP_STYLE = Regex("\\bhas (?:been )?(?:sent|paid|received|credited)\\b|\\b(?:paid|sent) you\\b")

    private val CARD_WORD = Regex("\\b(credit\\s*card|cr\\.?\\s*card|card\\s*bill|cc bill)\\b")
    private val CARD_PURCHASE = Regex("\\b(was used|used for|used at|spent|purchase|purchased|txn at|transaction at|pos|declined)\\b")
    private val CARD_BILL = Regex(
        "(payment|repayment).{0,70}\\b(received|credited|towards|on your|to your|successful)\\b|" +
            "\\b(received|credited)\\b.{0,40}\\bpayment\\b|\\bbill payment\\b|\\bcard bill\\b|" +
            "\\b(towards|to your|to)\\s+(?:your\\s+)?[a-z ]{0,25}credit\\s*card|\\bpaid\\b.{0,40}credit\\s*card|" +
            "\\btransferred\\b.{0,60}credit\\s*card",
    )

    /**
     * Paying a credit card bill — from the bank ("debited … towards ICICI Credit Card"), the card
     * ("Payment of AED 3,500.00 has been received on your ADCB Credit Card") or a UPI app.
     * Always money out, filed as "Card bill" so it isn't counted twice with the card purchases.
     */
    private fun cardBill(body: String, low: String, base: String?): SmsTx? {
        if (!CARD_WORD.containsMatchIn(low) || CARD_PURCHASE.containsMatchIn(low) || !CARD_BILL.containsMatchIn(low)) return null
        val amount = findAmount(low, base) ?: return null
        // "ADCB Credit Card", "ICICI Bank Credit Card", "HDFC Credit Card bill" → "ADCB credit card".
        val bank = Regex("\\b([a-z]{2,12})(?:\\s+bank)?\\s+(?:credit\\s*card|cr\\.?\\s*card)").find(low)?.groupValues?.get(1)
            ?.takeIf { it !in setOf("your", "the", "my", "a", "of", "on", "to", "towards", "for", "bank") }
        val name = (bank?.let { (if (it.length <= 5) it.uppercase() else it.replaceFirstChar(Char::uppercase)) + " credit card" }) ?: "Credit card"
        return SmsTx(TxType.EXPENSE, amount.first, amount.second, name, Payment.BANK, Categories.CARD_BILL)
    }

    /**
     * UPI app notifications (Google Pay, PhonePe, Paytm, BHIM, CRED …), which have no bank words:
     *   "Paid ₹500 to Swiggy", "₹250 paid to Zomato", "Sent Rs.120 to Ravi Kumar",
     *   "Received ₹1,000 from Anita", "Anita paid you ₹1,000", "₹500 received from Anita".
     * Needs a currency next to the amount, so ordinary chat text doesn't match.
     */
    fun parseUpiApp(text: String, base: String? = null): SmsTx? {
        val low = text.lowercase().replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        val success = SUCCESS.containsMatchIn(low)
        if (ignored(low)) return null
        if (CARD_WORD.containsMatchIn(low)) cardBill(text, low, base)?.let { return it }
        if (Regex("\\b(request|requested|requesting|collect|pending|processing|reminder|due)\\b").containsMatchIn(low)) return null
        val amt = "(?:($CUR)\\s*$NUM|$NUM\\s*($CUR)(?![\\p{L}]))"
        val name = "((?:(?:mr|mrs|ms|dr)\\.?\\s)?[\\p{L}0-9](?:[\\p{L}0-9&'@ _-]|\\.(?!\\s)){0,40}?)"
        val end = "(?=\\s*(?:$|[.,!|·•(]|\\s(?:on|via|using|for|from your|from a/c|upi|ref|txn|at \\d|successfully|successful|is|was|has|executed|paid|done)\\b))"
        // Each phrase must open a sentence, so "I paid AED 50 to him" in a chat doesn't count.
        val start = "(?:^|[.!:|·•]\\s*)"
        data class Hit(val type: TxType, val cur: String, val num: String, val who: String)
        val rules = listOf<Pair<Regex, (MatchResult) -> Hit>>(
            // "Paid ₹500 to Swiggy" / "Sent Rs.120 to Ravi" / "You paid ₹500 to …"
            Regex("$start(?:you )?(?:paid|sent|transferred)\\s+$amt\\s+(?:successfully\\s+)?to\\s+$name$end") to { m ->
                Hit(TxType.EXPENSE, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "₹250 paid to Zomato" / "₹250 sent to …"
            Regex("$start$amt\\s+(?:paid|sent|transferred)\\s+(?:successfully\\s+)?to\\s+$name$end") to { m ->
                Hit(TxType.EXPENSE, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "Received ₹1,000 from Anita" / "You received …"
            Regex("$start(?:you )?received\\s+$amt\\s+from\\s+$name$end") to { m ->
                Hit(TxType.INCOME, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "₹1,000 received from Anita"
            Regex("$start$amt\\s+received\\s+from\\s+$name$end") to { m ->
                Hit(TxType.INCOME, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // PhonePe / GPay AutoPay, bills and recharges — only when it says it went through:
            // "AutoPay of ₹199 for Netflix executed successfully", "Your AutoPay payment of ₹149 to Spotify was successful",
            // "Payment of ₹1,240 for TANGEDCO electricity bill is successful", "Recharge of ₹299 for Jio 98XX12 successful"
            Regex("$start(?:your\\s+)?(?:auto\\s?pay|bill payment|payment|recharge|[a-z]+ bill)(?:\\s+payment)?\\s+of\\s+$amt\\s+(?:for|to|towards)\\s+$name$end") to { m ->
                if (!success) Hit(TxType.EXPENSE, "", "", "") else
                Hit(TxType.EXPENSE, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "Electricity bill of ₹1,240 paid successfully for TNEB"
            Regex("$start(?:[a-z]+\\s+)?bill of\\s+$amt\\s+paid(?:\\s+successfully)?\\s+(?:for|to)\\s+$name$end") to { m ->
                Hit(TxType.EXPENSE, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "RAGAPRIYA S has sent ₹1,000 to your bank account Indian Overseas Bank-3601" — money in
            Regex("$start$name\\s+has\\s+(?:sent|paid|transferred)\\s+(?:you\\s+)?$amt(?:\\s+to\\s+your\\b|\\s*$|[.,])") to { m ->
                Hit(TxType.INCOME, m.groupValues[2] + m.groupValues[5], m.groupValues[3] + m.groupValues[4], m.groupValues[1]) },
            // "₹26,000 has been sent to monishsuresh333@okicici" — money out
            Regex("$start$amt\\s+has been\\s+(?:sent|paid|transferred)\\s+(?:successfully\\s+)?to\\s+$name$end") to { m ->
                Hit(TxType.EXPENSE, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "₹1,000 has been received from Anita" / "₹1,000 has been credited … from Anita"
            Regex("$start$amt\\s+has been\\s+(?:received|credited)(?:\\s+to your [a-z ]{0,30}?)?\\s+from\\s+$name$end") to { m ->
                Hit(TxType.INCOME, m.groupValues[1] + m.groupValues[4], m.groupValues[2] + m.groupValues[3], m.groupValues[5]) },
            // "Anita paid you ₹1,000" / "Anita sent you ₹1,000"
            Regex("$start$name\\s+(?:has\\s+)?(?:paid|sent)\\s+you\\s+$amt") to { m ->
                Hit(TxType.INCOME, m.groupValues[2] + m.groupValues[5], m.groupValues[3] + m.groupValues[4], m.groupValues[1]) },
        )
        for ((rx, make) in rules) {
            val m = rx.find(low) ?: continue
            val hit = make(m)
            val amount = cents(hit.num) ?: continue
            val currency = code(hit.cur) ?: base
            // Keep the sender's own spelling ("Chai Point", "Swiggy") where it can be found.
            val g = m.groups.drop(1).firstOrNull { it != null && it.value == hit.who }
            val original = if (g != null && text.length == low.length) text.substring(g.range.first, g.range.last + 1) else hit.who
            val who = cleanName(original)
            // "paid to him", "sent you" in a chat — a person's message, not a payment alert.
            if (Regex("^(him|her|them|me|you|us|my|his|sent|paid)\\b", RegexOption.IGNORE_CASE).containsMatchIn(hit.who.trim())) return null
            val category = CategoryGuess.guess(hit.type, (who ?: "") + " " + low)
            return SmsTx(hit.type, amount, currency, who, Payment.WALLET, category)
        }
        return null
    }

    /**
     * Tap-to-pay wallet notifications (Google Wallet, Samsung Wallet …), which put the shop in the
     * title and only the amount and card in the text:
     *   title "METRO RESTAURANT", text "AED13.00 with ADCB EasyPay Debit Mastercard ••4086".
     */
    fun parseWallet(title: String, body: String): SmsTx? {
        val low = body.lowercase().replace('\n', ' ').trim()
        val m = Regex("^(?:($CUR)\\s*)?$NUM\\s*(?:($CUR))?\\s+(?:paid )?(?:with|via|using|on)\\s+(.+)$").find(low) ?: return null
        val rest = m.groupValues[4]
        if (!Regex("\\b(card|mastercard|visa|debit|credit|amex|rupay|pay|wallet)\\b").containsMatchIn(rest)) return null
        if (IGNORE.containsMatchIn(low)) return null
        val amount = cents(m.groupValues[2]) ?: return null
        val currency = code(m.groupValues[1].ifEmpty { m.groupValues[3] })
        val shop = title.trim().trimEnd('.', '…', ' ').takeIf { it.isNotEmpty() && it.any(Char::isLetter) } ?: return null
        val merchant = prettify(shop)
        return SmsTx(TxType.EXPENSE, amount, currency, merchant, Payment.CARD, CategoryGuess.guess(TxType.EXPENSE, merchant))
    }

    /** "XX4086", "••4086", "ending 4086" → "4086": tells the same card's alerts apart from others. */
    fun cardLast4(text: String): String? =
        Regex("(?:xx+|x{2,}|\\*{2,}|•{2,}|ending(?: in| with)?)\\s?(\\d{4})\\b", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)

    /** Stable id for one SMS so it's never added twice (auto capture + import + re-import). */
    fun fingerprint(sender: String?, body: String, sentAtMillis: Long): String {
        val minute = sentAtMillis / 60_000L
        val key = "${sender.orEmpty().lowercase()}|${body.trim()}|$minute"
        return "sms:" + Integer.toHexString(key.hashCode()) + ":" + key.length
    }
}

/** Sub-tasks stored in one text column: one line per item, "1|" done or "0|" open. */
object Checklist {
    data class Item(val text: String, val done: Boolean)

    fun parse(raw: String?): List<Item> = raw.orEmpty().lines().mapNotNull { line ->
        when {
            line.startsWith("1|") -> Item(line.substring(2), true)
            line.startsWith("0|") -> Item(line.substring(2), false)
            line.isBlank() -> null
            else -> Item(line, false)
        }
    }.filter { it.text.isNotBlank() }

    fun encode(items: List<Item>): String? =
        items.filter { it.text.isNotBlank() }
            .joinToString("\n") { (if (it.done) "1|" else "0|") + it.text.replace('\n', ' ').trim() }
            .ifBlank { null }

    /** "2/5" for the task row; null when there's no checklist. */
    fun progress(raw: String?): String? {
        val items = parse(raw)
        if (items.isEmpty()) return null
        return "${items.count { it.done }}/${items.size}"
    }
}

/** Days in a row with something logged or ticked off. */
data class Streak(val current: Int, val best: Int, val lastDay: Long) {
    /** Call when the user does something on [today] (epoch day). */
    fun mark(today: Long): Streak = when {
        lastDay == today -> this
        lastDay == today - 1 -> (current + 1).let { Streak(it, maxOf(best, it), today) }
        else -> Streak(1, maxOf(best, 1), today)
    }

    /** The streak as it stands on [today]: it's still alive if the last active day was today or yesterday. */
    fun shownOn(today: Long): Int = if (lastDay >= today - 1) current else 0

    companion object {
        val NONE = Streak(0, 0, Long.MIN_VALUE / 2)
    }
}

/** Income and spending per month for the Daybook trend chart. */
data class MonthTotal(val month: java.time.YearMonth, val incomeCents: Long, val expenseCents: Long)

object MonthlyTrend {
    fun <T> of(
        items: List<T>,
        today: java.time.LocalDate,
        months: Int,
        day: (T) -> Long,
        type: (T) -> TxType,
        amount: (T) -> Long,
    ): List<MonthTotal> {
        val end = java.time.YearMonth.from(today)
        val list = (months - 1 downTo 0).map { end.minusMonths(it.toLong()) }
        val inc = HashMap<java.time.YearMonth, Long>()
        val exp = HashMap<java.time.YearMonth, Long>()
        items.forEach {
            val ym = java.time.YearMonth.from(java.time.LocalDate.ofEpochDay(day(it)))
            if (type(it) == TxType.INCOME) inc[ym] = (inc[ym] ?: 0) + amount(it) else exp[ym] = (exp[ym] ?: 0) + amount(it)
        }
        return list.map { MonthTotal(it, inc[it] ?: 0, exp[it] ?: 0) }
    }

    /** Average monthly spend over the months before the current one that have any spending. */
    fun averageSpend(totals: List<MonthTotal>): Long? {
        val past = totals.dropLast(1).filter { it.expenseCents > 0 }
        if (past.isEmpty()) return null
        return past.sumOf { it.expenseCents } / past.size
    }
}

/** The Sunday summary text. */
object WeeklySummary {
    fun text(spentCents: Long, lastWeekCents: Long, tasksDone: Int, streak: Int, fmt: (Long) -> String): String {
        val money = when {
            spentCents == 0L -> "No spending logged this week."
            lastWeekCents == 0L -> "You spent ${fmt(spentCents)} this week."
            else -> {
                val pct = ((spentCents - lastWeekCents) * 100 / lastWeekCents).toInt()
                when {
                    pct <= -1 -> "You spent ${fmt(spentCents)} — ${-pct}% less than last week."
                    pct >= 1 -> "You spent ${fmt(spentCents)} — $pct% more than last week."
                    else -> "You spent ${fmt(spentCents)}, about the same as last week."
                }
            }
        }
        val tasks = when (tasksDone) {
            0 -> ""
            1 -> " 1 task done."
            else -> " $tasksDone tasks done."
        }
        val fire = if (streak >= 2) " $streak-day streak — keep it going!" else ""
        return money + tasks + fire
    }
}
