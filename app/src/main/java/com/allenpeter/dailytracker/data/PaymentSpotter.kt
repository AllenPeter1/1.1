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

    fun mode(context: Context): Mode = if (prefs(context).getString("mode", "notify") == "quiet") Mode.QUIET else Mode.NOTIFY
    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit().putString("mode", if (mode == Mode.QUIET) "quiet" else "notify").apply()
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
    fun offer(context: Context, id: String, tx: SmsTx, at: Long): Pending? {
        load(context)
        synchronized(lock) {
            val seen = seen(context)
            if (id in seen) return null
            val p = Pending(id, tx.type, tx.amountCents, tx.currency, tx.merchant, tx.payment, tx.category, at)
            _items.value = (listOf(p) + _items.value).take(MAX_PENDING)
            prefs(context).edit()
                .putString("seen", (listOf(id) + seen).take(MAX_SEEN).joinToString("\n"))
                .apply()
            save(context)
            return p
        }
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
            if (repo.addFromSms(entity) != null) added++
            Notifications.cancel(context, notificationId(p.id))
        }
        remove(context, chosen.map { it.id }.toSet())
        runCatching { TodayWidget.refresh(context) }
        return added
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

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        val context = applicationContext
        if (n.packageName == context.packageName || n.packageName in SKIP_APPS) return
        if (n.isOngoing || (n.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (!PaymentSpotter.on(context)) return
        val extras = n.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n").orEmpty()
        val bodies = listOf(text, lines).filter { it.isNotBlank() }
        if (bodies.isEmpty()) return
        scope.launch {
            val appCurrency = runCatching { (context as DailyTrackerApp).container.settingsRepository.current().currencyCode }.getOrNull()
            for (body in bodies) {
                val parsed = BankSms.parse(body, appCurrency) ?: continue
                // The same alert is often posted again (updated, re-grouped): one id per message per day.
                val day = n.postTime / 86_400_000L
                val id = "ntf:" + Integer.toHexString("${title.lowercase()}|${body.trim()}|$day".hashCode()) + ":" + body.length
                val pending = PaymentSpotter.offer(context, id, parsed, n.postTime) ?: continue
                if (PaymentSpotter.mode(context) == PaymentSpotter.Mode.NOTIFY) {
                    val currency = appCurrency ?: pending.currency ?: "AED"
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
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Chat and social apps: a friend writing "paid 50 by card" is not a bank alert. */
        val SKIP_APPS = setOf(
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
