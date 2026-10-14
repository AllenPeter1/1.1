package com.allenpeter.dailytracker.domain

/**
 * Guesses a Daybook category from words or a shop name ("coffee", "Carrefour", "Careem").
 * Covers common words and brands in the Gulf and India; anything unknown becomes "Other".
 */
object CategoryGuess {

    private val expenseWords: List<Pair<String, List<String>>> = listOf(
        "Food & Dining" to listOf(
            "food", "dining", "eating out", "coffee", "tea", "chai", "karak", "lunch", "dinner", "breakfast", "brunch", "food", "meal", "restaurant",
            "cafe", "café", "snack", "snacks", "pizza", "burger", "shawarma", "biryani", "juice", "dessert", "bakery",
            "starbucks", "costa", "tim hortons", "mcdonald", "kfc", "subway", "domino", "talabat", "zomato", "swiggy",
            "deliveroo", "noon food", "careem food", "hotel saravana", "eat", "drinks",
        ),
        "Groceries" to listOf(
            "grocery", "groceries", "milk", "bread", "eggs", "vegetables", "veggies", "fruits", "fruit", "rice", "carrefour",
            "lulu", "spinneys", "union coop", "waitrose", "supermarket", "hypermarket", "bigbasket", "blinkit", "zepto",
            "dmart", "reliance fresh", "instamart", "kibsons", "nesto", "grandiose", "choithrams", "baqala",
        ),
        "Transport" to listOf(
            "transport", "transportation", "commute", "taxi", "cab", "uber", "careem", "metro", "bus", "tram", "fuel", "petrol", "diesel", "salik", "parking",
            "ola", "rapido", "auto", "train", "nol", "enoc", "adnoc", "eppco", "toll", "fastag", "car wash", "rta",
        ),
        "Rent & Housing" to listOf("rent", "housing", "maintenance", "landlord", "ejari", "deposit"),
        "Utilities" to listOf(
            "utilities", "utility", "dewa", "sewa", "addc", "fewa", "electricity", "water bill", "internet", "wifi", "broadband", "du", "etisalat",
            "e&", "airtel", "jio", "vodafone", "bsnl", "recharge", "mobile bill", "phone bill", "bill", "bills", "gas",
        ),
        "Shopping" to listOf(
            "shopping", "clothes", "shirt", "shoes", "dress", "amazon", "noon", "flipkart", "myntra", "ajio", "mall",
            "ikea", "h&m", "zara", "centrepoint", "max fashion", "sharaf dg", "croma", "jumbo", "gift for",
        ),
        "Health" to listOf(
            "health", "medical", "medicine", "medicines", "pharmacy", "doctor", "hospital", "clinic", "dentist", "dental", "lab test", "gym",
            "aster", "life pharmacy", "boots", "apollo", "medplus", "insurance",
        ),
        "Entertainment" to listOf("entertainment", "fun", "movie", "movies", "cinema", "vox", "reel", "pvr", "inox", "concert", "game", "games", "playstation", "outing", "park"),
        "Subscriptions" to listOf(
            "subscriptions", "netflix", "spotify", "youtube premium", "prime", "subscription", "icloud", "google one", "chatgpt", "claude",
            "osn", "shahid", "hotstar", "anghami", "apple music",
        ),
        "Education" to listOf("education", "course", "book", "books", "school", "fees", "tuition", "udemy", "coursera", "class", "exam"),
        "Travel" to listOf(
            "travel", "travelling", "flight", "flights", "ticket", "hotel", "airbnb", "visa", "emirates", "flydubai", "air arabia", "etihad",
            "indigo", "air india", "booking.com", "makemytrip", "trip", "holiday",
        ),
        "Loan" to listOf("loan", "emi", "installment", "instalment", "repayment", "mortgage", "car loan", "personal loan"),
    )

    private val incomeWords: List<Pair<String, List<String>>> = listOf(
        "Salary" to listOf("salary", "payroll", "wages", "wps", "pay day", "payday"),
        "Freelance" to listOf("freelance", "client", "project payment", "invoice", "gig"),
        "Business" to listOf("business", "sales", "shop income"),
        "Investment" to listOf("dividend", "interest", "investment", "profit", "stocks", "mutual fund"),
        "Gift" to listOf("gift", "eidi", "birthday money"),
        "Refund" to listOf("refund", "cashback", "returned", "reversal", "reimbursement"),
        "Loan" to listOf("loan", "borrowed", "loan amount", "loan disbursed", "disbursed"),
    )

    fun guess(type: TxType, text: String): String {
        val t = " " + text.lowercase().replace(Regex("[^a-z0-9&.' ]"), " ") + " "
        val table = if (type == TxType.INCOME) incomeWords else expenseWords
        // Longest keyword wins, so "noon food" beats "noon" and "water bill" beats "bill".
        var best: Pair<String, Int>? = null
        table.forEach { (category, words) ->
            words.forEach { w ->
                if (t.contains(" $w ") || (w.length >= 5 && t.contains(" $w"))) {
                    if (best == null || w.length > best!!.second) best = category to w.length
                }
            }
        }
        return best?.first ?: "Other"
    }

    /** True when [text] names something we'd file under a known category. */
    fun knows(type: TxType, text: String): Boolean = guess(type, text) != "Other"
}
