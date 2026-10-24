package com.allenpeter.dailytracker.data

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.domain.BankSms
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Payment
import com.allenpeter.dailytracker.domain.SmsTx
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.reminders.Notifications
import com.allenpeter.dailytracker.widget.TodayWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Spot bank payments": when a bank SMS or a bank app's alert shows up as a notification, Daysum
 * reads that one notification (with the user's "Notification access"), and if it is a completed
 * payment or credit it is offered to the user — as a notification with Add / Ignore, or quietly in
 * the Daybook's "To review" card. Nothing is saved as an entry until the user says so, and only
 * the parsed payment (amount, shop, type) is kept while it waits — never the message itself.
 * No SMS permission is used.
 */
object PaymentSpotter {

    enum class Mode { NOTIFY, QUIET }

    data class Pending(
        val id: String,
        val type: TxType,
        val amountCents: Long,
        val currency: String?,
        val merchant: String?,
        val payment: Payment,
        val category: String,
        val at: Long,
    ) {
        val tx: SmsTx get() = SmsTx(type, amountCents, currency, merchant, payment, category)
    }

    private const val PREFS = "payment_spotter"
    private const val MAX_PENDING = 50
    private const val MAX_SEEN = 300
    private const val KEEP_DAYS = 30L

    private val _items = MutableStateFlow<List<Pending>>(emptyList())
    /** Payments waiting for the user, newest first. */
    val items: StateFlow<List<Pending>> = _items
    private var loaded = false
    private val lock = Any()

    // ---- Settings ----

    /** The user turned the feature on inside Daysum (Android's Notification access is separate). */
    fun on(context: Context): Boolean = prefs(context).getBoolean("on", false)
    fun setOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("on", on).apply()
        if (!on) clear(context)
    }

    // ---- What happens when a payment is spotted (any mix; at least one stays on) ----

    /** A notification for each payment (Add / Edit / Ignore, or "Added · Undo" when adding automatically). */
    fun notifyOn(context: Context): Boolean = prefs(context).getBoolean("act_notify", mode(context) == Mode.NOTIFY)
    /** Kept in the Daybook's "to review" card until the user adds or dismisses it. */
    fun reviewOn(context: Context): Boolean = !autoAddOn(context) && prefs(context).getBoolean("act_review", true)
    /** Added to the Daybook straight away — no review (duplicates are still skipped). */
    fun autoAddOn(context: Context): Boolean = prefs(context).getBoolean("act_auto", false)

    /**
     * Ticks one action on or off, keeping the choices sensible: adding automatically leaves nothing
     * to review (so that one switches off), and at least one action always stays on.
     */
    fun setAction(context: Context, notify: Boolean? = null, review: Boolean? = null, auto: Boolean? = null) {
        var n = notifyOn(context)
        var r = prefs(context).getBoolean("act_review", true)
        var a = autoAddOn(context)
        notify?.let { n = it }
        review?.let { r = it; if (it) a = false }
        auto?.let { a = it; if (it) r = false }
        if (!n && !r && !a) return // at least one must stay on
        prefs(context).edit().putBoolean("act_notify", n).putBoolean("act_review", r).putBoolean("act_auto", a).apply()
    }

    fun mode(context: Context): Mode = if (prefs(context).getString("mode", "notify") == "quiet") Mode.QUIET else Mode.NOTIFY
    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit().putString("mode", if (mode == Mode.QUIET) "quiet" else "notify").apply()
    }

    /** Where payments are read from — the user can tick any mix of these in Settings. */
    enum class Source(val label: String, val detail: String) {
        SMS("Bank SMS", "Messages from your bank in your SMS app"),
        BANK_APP("Bank app alerts", "Notifications from bank apps — ADCB, ENBD, HDFC …"),
        WALLET("Wallet & UPI apps", "Google Pay, PhonePe, Paytm, BHIM, CRED, Google Wallet, Samsung Wallet"),
    }

    fun sourceOn(context: Context, source: Source): Boolean = prefs(context).getBoolean("src_" + source.name, true)
    fun setSource(context: Context, source: Source, on: Boolean) {
        prefs(context).edit().putBoolean("src_" + source.name, on).apply()
    }

    internal val WALLET_APPS = setOf(
        "com.google.android.apps.walletnfcrel", "com.samsung.android.spay", "com.samsung.android.samsungpay.gear",
        "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm",
        // More UPI apps in India: BHIM, CRED, MobiKwik, Navi, Jupiter, Fi.
        "in.org.npci.upiapp", "com.dreamplug.androidapp", "com.mobikwik_new", "com.naviapp", "money.jupiter", "com.epifi.paisa",
    )
    private val SMS_APPS = setOf(
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging",
        "com.oneplus.mms", "com.coloros.mms", "com.miui.mms", "com.truecaller", "com.microsoft.android.smsorganizer",
    )

    /** Which kind of source a notification's app is: the phone's SMS app, a wallet, or (anything else) a bank app. */
    fun sourceOf(context: Context, packageName: String): Source = when {
        packageName in WALLET_APPS -> Source.WALLET
        packageName in SMS_APPS ||
            packageName == runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull() -> Source.SMS
        else -> Source.BANK_APP
    }

    /** Android's "Notification access" is allowed for Daysum. */
    fun accessGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun active(context: Context): Boolean = on(context) && accessGranted(context)

    /** Opens Android's Notification access screen — straight to Daysum's switch where possible. */
    fun openAccessSettings(context: Context) {
        val component = ComponentName(context, PaymentListener::class.java).flattenToString()
        val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
        } else {
            null
        }
        val list = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
        for (i in listOfNotNull(detail, list)) {
            val ok = runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
    }

    // ---- The waiting list ----

    fun load(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val raw = prefs(context).getString("pending", null) ?: return
            val cutoff = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
            _items.value = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i -> fromJson(arr.getJSONObject(i)) }.filter { it.at >= cutoff }
            }.getOrDefault(emptyList())
        }
    }

    /** A new bank alert. Returns the waiting item, or null if it was seen before. */
    fun offer(context: Context, id: String, tx: SmsTx, at: Long, last4: String? = null, again: Boolean = false): Pending? {
        load(context)
        synchronized(lock) {
            val seen = seen(context)
            if (again && id in seen) {
                // Seen before but not in the Daybook any more: offer it again — once, and not if the
                // same payment (or its twin from another app) is already waiting for review.
                if (_items.value.any { it.id == id }) return null
                val waitingTwin = _items.value.any {
                    it.amountCents == tx.amountCents && it.type == tx.type && kotlin.math.abs(it.at - at) <= TWIN_WINDOW_MS
                }
                if (waitingTwin) return null
                val p = Pending(id, tx.type, tx.amountCents, tx.currency, tx.merchant, tx.payment, tx.category, at)
                _items.value = (listOf(p) + _items.value).take(MAX_PENDING)
                save(context)
                rememberSpotted(context, p)
                return p
            }
            if (id in seen) return null
            // One payment often shows up twice — the bank's alert and the wallet's ("AED 13.00 with
            // Debit Mastercard ••4086"). Same amount, same card, minutes apart: keep just one, and
            // take the shop name from whichever had it.
            val recent = recent(context)
            val twin = recent.firstOrNull { r ->
                r.amount == tx.amountCents && r.type == tx.type.name && kotlin.math.abs(r.at - at) <= TWIN_WINDOW_MS &&
                    (r.last4 == null || last4 == null || r.last4 == last4)
            }
            val sig = Recent(id, tx.amountCents, tx.type.name, last4 ?: twin?.last4, at)
            prefs(context).edit()
                .putString("seen", (listOf(id) + seen).take(MAX_SEEN).joinToString("\n"))
                .putString("recent", (listOf(sig) + recent).take(MAX_RECENT).joinToString("\n") { it.encode() })
                .apply()
            if (twin != null) {
                val existing = _items.value.firstOrNull { it.id == twin.id }
                if (existing != null && existing.merchant == null && tx.merchant != null) {
                    _items.value = _items.value.map { if (it.id == twin.id) it.copy(merchant = tx.merchant, category = tx.category) else it }
                    save(context)
                }
                return null
            }
            val p = Pending(id, tx.type, tx.amountCents, tx.currency, tx.merchant, tx.payment, tx.category, at)
            _items.value = (listOf(p) + _items.value).take(MAX_PENDING)
            save(context)
            rememberSpotted(context, p)
            return p
        }
    }

    private const val TWIN_WINDOW_MS = 15 * 60_000L
    private const val MAX_RECENT = 60

    private data class Recent(val id: String, val amount: Long, val type: String, val last4: String?, val at: Long) {
        fun encode() = listOf(id, amount, type, last4 ?: "", at).joinToString("|")
    }

    private fun recent(context: Context): List<Recent> =
        prefs(context).getString("recent", null)?.split('\n')?.mapNotNull { line ->
            val f = line.split('|')
            if (f.size < 5) null else runCatching { Recent(f[0], f[1].toLong(), f[2], f[3].ifBlank { null }, f[4].toLong()) }.getOrNull()
        }.orEmpty()

    /**
     * "Check notifications now": looks through the notifications already in the shade (bank app
     * alerts, wallet payments, bank SMS) and offers any payments not seen yet. Returns how many were
     * found, or -1 when Daysum isn't allowed to read notifications (or the feature is off).
     */
    suspend fun scanNow(context: Context): Int {
        if (!active(context)) return -1
        val listener = PaymentListener.instance
        if (listener == null) {
            runCatching {
                NotificationListenerService.requestRebind(ComponentName(context, PaymentListener::class.java))
            }
            return -1
        }
        // A manual check also brings back payments seen before but no longer in the Daybook
        // (ignored, deleted, or lost by restoring an older backup).
        return listener.scan(notify = false, again = true)
    }

    /** Adds the chosen payments to the Daybook. Returns how many were added. */
    suspend fun add(context: Context, ids: Collection<String>): Int {
        load(context)
        val app = context.applicationContext as? DailyTrackerApp ?: return 0
        val capture = app.container.smsCapture
        val repo = app.container.repository
        val chosen = _items.value.filter { it.id in ids }
        var added = 0
        chosen.forEach { p ->
            val entity = capture.toEntity(p.tx, p.id, p.at, SmsCapture.SOURCE_SMS)
            // Never twice: the same payment may already be in the Daybook (pasted into the assistant,
            // shared from Messages, or spotted from another app) — same amount, same day, same shop,
            // within half an hour.
            if (!repo.hasSimilar(entity, p.at)) {
                if (repo.addFromSms(entity) != null) added++
            }
            Notifications.cancel(context, notificationId(p.id))
        }
        remove(context, chosen.map { it.id }.toSet())
        runCatching { TodayWidget.refresh(context) }
        return added
    }

    /** Adds one spotted payment right away ("Add automatically"); the new entry's id, or null if it was a duplicate. */
    suspend fun addNow(context: Context, p: Pending): Long? {
        val app = context.applicationContext as? DailyTrackerApp ?: return null
        val entity = app.container.smsCapture.toEntity(p.tx, p.id, p.at, SmsCapture.SOURCE_SMS)
        val repo = app.container.repository
        val id = if (repo.hasSimilar(entity, p.at)) null else repo.addFromSms(entity)
        remove(context, setOf(p.id))
        runCatching { TodayWidget.refresh(context) }
        return id
    }

    /** The user corrected a spotted payment (amount, or the currency the bank wrote it in). */
    fun update(context: Context, p: Pending) {
        load(context)
        synchronized(lock) {
            _items.value = _items.value.map { if (it.id == p.id) p else it }
            save(context)
        }
    }

    fun dismiss(context: Context, ids: Collection<String>) {
        load(context)
        ids.forEach { Notifications.cancel(context, notificationId(it)) }
        remove(context, ids.toSet())
    }

    private fun remove(context: Context, ids: Set<String>) {
        synchronized(lock) {
            _items.value = _items.value.filterNot { it.id in ids }
            save(context)
        }
    }

    private fun clear(context: Context) {
        load(context)
        _items.value.forEach { Notifications.cancel(context, notificationId(it.id)) }
        synchronized(lock) {
            _items.value = emptyList()
            save(context)
        }
    }

    fun notificationId(id: String): Int = 1_500_000_000 + (id.hashCode() and 0x0FFFFFFF) % 500_000_000

    /** "AED 45.00 · Lulu Hypermarket" — shared by the notification and the Daybook card. */
    /** Paid in a currency that isn't one of the user's own — so it is converted to the main one. */
    @Suppress("UNUSED_PARAMETER")
    fun isForeign(p: Pending, appCurrency: String, context: Context? = null) = p.currency != null && p.currency != appCurrency

    /** "−₹2,200.00" — converted when the payment was in another currency (and a rate is known). */
    fun amountText(context: Context, p: Pending, appCurrency: String): String {
        val sign = if (p.type == TxType.INCOME) "+" else "−"
        if (!isForeign(p, appCurrency, context)) return sign + Money.format(p.amountCents, appCurrency)
        val rate = FxStore.rate(context, p.currency!!, appCurrency)
            ?: return sign + "${p.currency} ${Money.plain(p.amountCents)}"
        return sign + Money.format(com.allenpeter.dailytracker.domain.FxRates.convert(p.amountCents, rate.value), appCurrency)
    }

    /** "USD 25.00" — the amount as paid, for a foreign payment. */
    fun originalText(p: Pending): String = "${p.currency} ${Money.plain(p.amountCents)}"

    fun detailText(p: Pending): String = listOfNotNull(
        p.category,
        when (p.payment) {
            Payment.CARD -> "Card"
            Payment.WALLET -> "UPI / wallet"
            Payment.BANK -> "Bank transfer"
            Payment.CASH -> "Cash"
            else -> null
        },
    ).joinToString(" · ")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun seen(context: Context): List<String> =
        prefs(context).getString("seen", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    // ---- Every payment spotted in the last 30 days, so a removed or ignored one can be brought back ----

    private const val MAX_HISTORY = 150

    private fun history(context: Context): List<Pending> {
        val raw = prefs(context).getString("history", null) ?: return emptyList()
        val since = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { fromJson(arr.getJSONObject(it)) }.filter { it.at >= since }
        }.getOrDefault(emptyList())
    }

    private fun rememberSpotted(context: Context, p: Pending) {
        val list = (listOf(p) + history(context).filterNot { it.id == p.id }).take(MAX_HISTORY)
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs(context).edit().putString("history", arr.toString()).apply()
    }

    /**
     * Payments spotted in the last 30 days that are neither waiting for review nor in the Daybook —
     * ignored, dismissed, or deleted by mistake. Newest first.
     */
    suspend fun notInDaybook(context: Context): List<Pending> {
        load(context)
        val app = context.applicationContext as? DailyTrackerApp ?: return emptyList()
        val capture = app.container.smsCapture
        val repo = app.container.repository
        val waiting = _items.value.map { it.id }.toSet()
        return history(context)
            .filter { it.id !in waiting }
            .filter { p -> !repo.hasSimilar(capture.toEntity(p.tx, p.id, p.at, SmsCapture.SOURCE_SMS), p.at) }
            .sortedByDescending { it.at }
    }

    // ---- Alerts that looked like a payment but weren't offered, with the reason (shown in Bring back) ----

    data class Skipped(val key: String, val title: String, val text: String, val reason: String, val at: Long)

    private const val MAX_SKIPPED = 20
    private const val SKIPPED_DAYS = 3L

    /** Money words next to an amount — enough to say "this looked like a payment". */
    private val LOOKS_LIKE_PAYMENT = Regex(
        "(?i)(aed|inr|rs\\.?|usd|sar|qar|omr|kwd|bhd|eur|gbp|[₹\$€£])\\s?\\d|\\d\\s?(aed|inr|dhs?)\\b",
    )
    private val PAYMENT_WORD = Regex(
        "(?i)\\b(card|a/c|acct|account|debited|credited|paid|spent|purchase|used for|used at|transaction|txn|upi|withdrawn|received|sent)\\b",
    )

    fun looksLikePayment(text: String) = LOOKS_LIKE_PAYMENT.containsMatchIn(text) && PAYMENT_WORD.containsMatchIn(text)

    fun wasSeen(context: Context, id: String): Boolean = id in seen(context)

    fun skipped(context: Context): List<Skipped> {
        val raw = prefs(context).getString("skipped", null) ?: return emptyList()
        val since = System.currentTimeMillis() - SKIPPED_DAYS * 86_400_000L
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                Skipped(it.getString("key"), it.optString("title"), it.getString("text"), it.getString("reason"), it.getLong("at"))
            }.filter { it.at >= since }
        }.getOrDefault(emptyList())
    }

    private fun saveSkipped(context: Context, list: List<Skipped>) {
        val arr = JSONArray()
        list.take(MAX_SKIPPED).forEach {
            arr.put(JSONObject().put("key", it.key).put("title", it.title).put("text", it.text).put("reason", it.reason).put("at", it.at))
        }
        prefs(context).edit().putString("skipped", arr.toString()).apply()
    }

    fun recordSkipped(context: Context, key: String, title: String, text: String, reason: String, at: Long) {
        synchronized(lock) {
            val list = skipped(context).filterNot { it.key == key }
            saveSkipped(context, listOf(Skipped(key, title, text.take(400), reason, at)) + list)
        }
    }

    fun forgetSkipped(context: Context, key: String) {
        synchronized(lock) { saveSkipped(context, skipped(context).filterNot { it.key == key }) }
    }

    /** Skipped alerts that still aren't in the Daybook. */
    suspend fun skippedNotInDaybook(context: Context, currency: String?): List<Skipped> {
        val app = context.applicationContext as? DailyTrackerApp ?: return emptyList()
        return skipped(context).filter { s ->
            val tx = BankSms.parse(s.text, currency) ?: BankSms.parseWallet(s.title, s.text) ?: return@filter true
            !app.container.repository.hasSimilar(app.container.smsCapture.toEntity(tx, "skip:" + s.key, s.at, SmsCapture.SOURCE_SMS), s.at)
        }.sortedByDescending { it.at }
    }

    /**
     * "Add anyway": puts a skipped alert in the Daybook. True if added; false if Daysum can't read
     * an amount from it (then the user adds it by hand).
     */
    suspend fun addAnyway(context: Context, s: Skipped, currency: String?): Boolean {
        val tx = BankSms.parse(s.text, currency) ?: BankSms.parseWallet(s.title, s.text) ?: return false
        val p = Pending("skip:" + s.key, tx.type, tx.amountCents, tx.currency, tx.merchant, tx.payment, tx.category, s.at)
        rememberSpotted(context, p)
        forgetSkipped(context, s.key)
        return bringBack(context, p)
    }

    // ---- "What Daysum read": the last bank-looking notifications and what happened, for fixing misses ----

    data class AlertLog(val app: String, val title: String, val text: String, val outcome: String, val at: Long)

    private val BANK_APP_HINT = Regex(
        "(?i)(bank|adcb|enbd|emiratesnbd|fab|mashreq|rakbank|dib|cbd|adib|hsbc|citi|hdfc|icici|sbi|axis|kotak|yesbank|idfc|indusind|" +
            "federal|canara|pnb|baroda|wallet|pay|upi|card)",
    )

    /** An app whose name suggests money (bank, wallet, pay …) — its notifications are logged even when they aren't payments. */
    fun bankLikeApp(pkg: String, name: String) = BANK_APP_HINT.containsMatchIn(pkg) || BANK_APP_HINT.containsMatchIn(name)

    private const val MAX_LOG = 30
    private const val LOG_HOURS = 48L

    private val SECRET = Regex("(?i)\\b(otp|one[- ]time password|verification code|passcode|is your code|pin)\\b")

    fun logAlert(context: Context, pkg: String, app: String, title: String, rawText: String, outcome: String, at: Long) {
        // Codes are never kept, not even here.
        val text = if (SECRET.containsMatchIn(rawText) || SECRET.containsMatchIn(title)) "(a code or OTP — not kept)" else rawText
        synchronized(lock) {
            val keep = alertLog(context).filterNot { it.at == at && it.text == text.take(300) && it.app == app }
            val arr = JSONArray()
            (listOf(AlertLog(app, title, text.take(300), outcome, at)) + keep).take(MAX_LOG).forEach {
                arr.put(JSONObject().put("app", it.app).put("title", it.title).put("text", it.text).put("outcome", it.outcome).put("at", it.at))
            }
            prefs(context).edit().putString("alert_log", arr.toString()).apply()
        }
    }

    /** Newest first; kept on the phone only, for 2 days. */
    fun alertLog(context: Context): List<AlertLog> {
        val raw = prefs(context).getString("alert_log", null) ?: return emptyList()
        val since = System.currentTimeMillis() - LOG_HOURS * 3_600_000L
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                AlertLog(it.optString("app"), it.optString("title"), it.optString("text"), it.optString("outcome"), it.getLong("at"))
            }.filter { it.at >= since }
        }.getOrDefault(emptyList())
    }

    fun clearAlertLog(context: Context) {
        prefs(context).edit().remove("alert_log").apply()
    }

    /** Puts a removed payment back in the Daybook. True if it was added. */
    suspend fun bringBack(context: Context, p: Pending): Boolean {
        load(context)
        synchronized(lock) {
            if (_items.value.none { it.id == p.id }) _items.value = listOf(p) + _items.value
            save(context)
        }
        return add(context, listOf(p.id)) > 0
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        _items.value.forEach { arr.put(toJson(it)) }
        prefs(context).edit().putString("pending", arr.toString()).apply()
    }

    private fun toJson(p: Pending) = JSONObject()
        .put("id", p.id).put("type", p.type.name).put("amount", p.amountCents)
        .put("currency", p.currency ?: "").put("merchant", p.merchant ?: "")
        .put("payment", p.payment.name).put("category", p.category).put("at", p.at)

    private fun fromJson(o: JSONObject): Pending? = runCatching {
        Pending(
            id = o.getString("id"),
            type = TxType.fromName(o.getString("type")),
            amountCents = o.getLong("amount"),
            currency = o.optString("currency").ifBlank { null },
            merchant = o.optString("merchant").ifBlank { null },
            payment = runCatching { Payment.valueOf(o.getString("payment")) }.getOrDefault(Payment.UNSET),
            category = o.getString("category"),
            at = o.getLong("at"),
        )
    }.getOrNull()
}

/**
 * Sees each new notification for a moment, and keeps only bank payment alerts (see
 * [PaymentSpotter]). Chats, OTPs, offers and everything else are ignored and never stored.
 */
class PaymentListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        // Payments already sitting in the shade (posted before access was given): offer them quietly.
        scope.launch { runCatching { scan(notify = false) } }
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        scope.launch { runCatching { handle(n, notify = true) } }
    }

    /** Every notification now in the shade; returns how many new payments were found. */
    suspend fun scan(notify: Boolean, again: Boolean = false): Int {
        val list = runCatching { activeNotifications?.toList() }.getOrNull().orEmpty()
        var found = 0
        list.sortedBy { it.postTime }.forEach { if (handle(it, notify, again)) found++ }
        return found
    }

    /** Reads one notification: a bank SMS, a bank app's alert or a wallet payment. True if it was new. */
    private suspend fun handle(n: StatusBarNotification, notify: Boolean, again: Boolean = false): Boolean {
        val context = applicationContext
        if (n.packageName == context.packageName || n.packageName in SKIP_APPS) return false
        if (!PaymentSpotter.on(context)) return false
        val extras = n.notification.extras ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        // Some bank apps keep the full alert only in the expanded text, some only in the short one,
        // and a few only in the ticker: read them all (duplicates are dropped below).
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val shortText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val ticker = n.notification.tickerText?.toString().orEmpty()
        // Several SMS at once: Messages bundles them in one notification. Read every message in it
        // (MessagingStyle), every line of an inbox-style summary, and the latest text.
        val messages = runCatching {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { (it as? android.os.Bundle)?.getCharSequence("text")?.toString() }
        }.getOrNull().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()
        // One notification can list several payments ("2 new completed transaction updates" in PhonePe:
        // "· RAGAPRIYA S has sent ₹1,000 …  · ₹26,000 has been sent to …"): read each one on its own.
        val texts = (messages + lines + bigText + shortText).filter { it.isNotBlank() }
            .let { t -> if (t.isEmpty()) listOf(ticker) else t }
            // The short text is usually the start of the long one: keep only the longest version.
            .let { t -> t.filterNot { a -> t.any { b -> b.length > a.length && b.startsWith(a.trimEnd('…', '.', ' ')) } } }
        val bodies = texts
            .flatMap { BankSms.splitPayments(it) }
            .map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val outcomes = ArrayList<String>()
        val appName = runCatching {
            context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(n.packageName, 0)).toString()
        }.getOrDefault(n.packageName)
        fun log(outcome: String) = PaymentSpotter.logAlert(context, n.packageName, appName, title, texts.joinToString(" | "), outcome, n.postTime)
        // Media players, downloads, navigation …: ongoing and never a payment.
        if (n.isOngoing && bodies.none { PaymentSpotter.looksLikePayment(it) }) return false
        if (bodies.isEmpty()) {
            if (PaymentSpotter.bankLikeApp(n.packageName, appName)) log("No text Daysum could read in this notification")
            return false
        }
        val appCurrency = runCatching { (context as DailyTrackerApp).container.settingsRepository.current().currencyCode }.getOrNull()
        var foundAny = false
        for (body in bodies) {
            // A bank SMS or bank-app alert ("Debit Card XX4086 … was used for AED13.00 at …"),
            // or a wallet payment ("AED13.00 with ADCB EasyPay Debit Mastercard ••4086", shop in the title).
            // UPI apps often put the payment in the title ("₹500 paid to Swiggy") and only "UPI ID …" in the text.
            val bank = BankSms.parse(body, appCurrency)
                ?: (if (title.isNotBlank() && n.packageName in PaymentSpotter.WALLET_APPS) BankSms.parseUpiApp("$title. $body", appCurrency) else null)
            val wallet = if (bank == null) BankSms.parseWallet(title, body) else null
            // The same alert is often posted again (updated, re-grouped): one id per message per day.
            val day = n.postTime / 86_400_000L
            // Keyed on the message itself (not the title), so the same SMS seen alone and inside a
            // bundled "2 new messages" notification counts once. Wallet alerts keep the title (the shop).
            val key = (if (wallet != null) title.lowercase() + "|" else "") + body.trim()
            val id = "ntf:" + Integer.toHexString("$key|$day".hashCode()) + ":" + body.length
            val parsed = bank ?: wallet
            if (parsed == null) {
                // Looked like a payment but couldn't be read: keep it so the user can see it and add it.
                if (PaymentSpotter.looksLikePayment(body)) {
                    PaymentSpotter.recordSkipped(context, id, title, body, "Daysum couldn't read this message", n.postTime)
                    outcomes += "Couldn't read the amount"
                } else {
                    outcomes += "Not a payment"
                }
                continue
            }
            // Only from the sources the user ticked (Bank SMS / Bank app alerts / Wallet payments).
            val source = if (wallet != null) PaymentSpotter.Source.WALLET else PaymentSpotter.sourceOf(context, n.packageName)
            if (!PaymentSpotter.sourceOn(context, source)) {
                PaymentSpotter.recordSkipped(context, id, title, body, "\"${source.label}\" is switched off in Settings → Spot bank payments", n.postTime)
                outcomes += "Skipped — \"${source.label}\" is switched off"
                continue
            }
            if (again) {
                // Already in the Daybook (e.g. restored from a backup)? Then there's nothing to bring back.
                val app = context as? DailyTrackerApp
                val entity = app?.container?.smsCapture?.toEntity(parsed, id, n.postTime, SmsCapture.SOURCE_SMS)
                if (entity != null && app.container.repository.hasSimilar(entity, n.postTime)) {
                    outcomes += "Already in your Daybook"
                    continue
                }
            }
            val seenBefore = PaymentSpotter.wasSeen(context, id)
            val pending = PaymentSpotter.offer(context, id, parsed, n.postTime, BankSms.cardLast4(body), again)
            if (pending == null) {
                // Not seen before and still not offered: taken as the same payment as another alert
                // minutes earlier. Usually right — but show it in Bring back in case it wasn't.
                if (!seenBefore) {
                    PaymentSpotter.recordSkipped(context, id, title, body, "Taken as the same payment as another alert a few minutes earlier", n.postTime)
                    outcomes += "Skipped — same amount as another alert minutes earlier"
                } else {
                    outcomes += "Already spotted (same alert posted again)"
                }
                continue
            }
            foundAny = true
            val currency = appCurrency ?: pending.currency ?: "AED"
            outcomes += "Spotted ✓ " + PaymentSpotter.amountText(context, pending, currency).drop(1)
            if (PaymentSpotter.autoAddOn(context)) {
                // "Add automatically": straight into the Daybook, with an "Added · Undo" notification.
                val txId = PaymentSpotter.addNow(context, pending) ?: continue
                if (notify && PaymentSpotter.notifyOn(context)) {
                    Notifications.showSmsAdded(
                        context,
                        txId,
                        (if (pending.type == TxType.INCOME) "Added income " else "Added ") + PaymentSpotter.amountText(context, pending, currency).drop(1),
                        listOfNotNull(pending.merchant, pending.category).distinct().joinToString(" · ") + " · from a bank alert",
                    )
                }
                continue
            }
            if (notify && PaymentSpotter.notifyOn(context)) {
                Notifications.showPaymentSpotted(
                    context,
                    pending,
                    title = (if (pending.type == TxType.INCOME) "Money received: " else "Payment spotted: ") +
                        PaymentSpotter.amountText(context, pending, currency).drop(1) +
                        if (PaymentSpotter.isForeign(pending, currency, context)) " (" + PaymentSpotter.originalText(pending) + ")" else "",
                    text = listOfNotNull(pending.merchant, PaymentSpotter.detailText(pending).ifBlank { null }).joinToString(" · "),
                )
            }
        }
        if (outcomes.any { it != "Not a payment" } || PaymentSpotter.bankLikeApp(n.packageName, appName)) {
            log(outcomes.distinct().joinToString("; ").ifEmpty { "Nothing found" })
        }
        return foundAny
    }

    companion object {
        /** The running listener (set while Android has it connected), for "Check notifications now". */
        @Volatile
        var instance: PaymentListener? = null
            private set

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Chat and social apps: a friend writing "paid 50 by card" is not a bank alert. */
        private val SKIP_APPS = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
            "com.facebook.orca", "com.facebook.katana", "com.instagram.android", "com.snapchat.android",
            "com.twitter.android", "com.discord", "com.slack", "com.microsoft.teams", "com.google.android.apps.dynamite",
            "com.viber.voip", "com.imo.android.imoim", "com.botim.me", "im.thebot.messenger",
        )
    }
}

/** The Add / Ignore buttons on a "Payment spotted" notification. */
class PaymentActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_ADD -> PaymentSpotter.add(context, listOf(id))
                    ACTION_IGNORE -> PaymentSpotter.dismiss(context, listOf(id))
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ADD = "com.allenpeter.dailytracker.PAYMENT_ADD"
        const val ACTION_IGNORE = "com.allenpeter.dailytracker.PAYMENT_IGNORE"
        const val EXTRA_ID = "payment_id"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
