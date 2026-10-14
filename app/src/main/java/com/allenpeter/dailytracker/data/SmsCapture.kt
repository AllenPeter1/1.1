package com.allenpeter.dailytracker.data

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.BankSms
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.SmsTx
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.reminders.Notifications
import com.allenpeter.dailytracker.widget.TodayWidget
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Turns bank / card / UPI SMS into Daybook entries, entirely on the phone.
 * Only messages that look like a completed payment or credit are used; everything else
 * (personal chats, OTPs, offers) is ignored and never stored.
 */
class SmsCapture(
    private val context: Context,
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
) {
    fun canReceive(): Boolean = granted(Manifest.permission.RECEIVE_SMS)
    fun canRead(): Boolean = granted(Manifest.permission.READ_SMS)

    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    /** Builds the entry for a parsed SMS. Foreign-currency amounts keep their currency in the note. */
    suspend fun toEntity(parsed: SmsTx, externalId: String, sentAt: Long, source: String = SOURCE_SMS): TxEntity {
        val appCurrency = settingsRepository.current().currencyCode
        // An alert from the user's other account (INR in India on an AED app) stays in that currency.
        val ownOther = parsed.currency != null && parsed.currency != appCurrency && parsed.currency in MyCurrencies.extras(context)
        val foreign = parsed.currency != null && parsed.currency != appCurrency && !ownOther
        // Paid in another currency (USD 25.00 on an INR app): convert with the user's rate, or the
        // built-in one, and keep the original amount and rate in the note ("USD 25.00 @ 88").
        val rate = if (foreign) FxStore.rate(context, parsed.currency!!, appCurrency) else null
        val amountCents = if (rate != null) com.allenpeter.dailytracker.domain.FxRates.convert(parsed.amountCents, rate.value) else parsed.amountCents
        val original = if (foreign) "${parsed.currency} ${Money.plain(parsed.amountCents)}" +
            (rate?.let { " @ " + com.allenpeter.dailytracker.domain.FxRates.rateText(it.value) } ?: "") else null
        val note = listOfNotNull(parsed.merchant, original).joinToString(" · ")
        val day = Instant.ofEpochMilli(if (sentAt > 0) sentAt else System.currentTimeMillis())
            .atZone(ZoneId.systemDefault()).toLocalDate()
        return TxEntity(
            type = parsed.type.name,
            amountCents = amountCents,
            currency = if (ownOther) parsed.currency else null,
            // A shop the user already re-categorised (e.g. ENOC → Transport) keeps that category.
            category = com.allenpeter.dailytracker.domain.LearnedCategories.lookup(settingsRepository.current().learnedCategories, note)
                ?.takeIf { c -> com.allenpeter.dailytracker.domain.Categories.forType(parsed.type).any { it.name == c } }
                ?: parsed.category,
            epochDay = day.toEpochDay(),
            note = note,
            payment = parsed.payment.name,
            source = source,
            externalId = externalId,
        )
    }

    /** A new SMS just arrived. Adds it if it's a bank message and auto-capture is on. */
    suspend fun handleIncoming(sender: String?, body: String, sentAt: Long) {
        if (!settingsRepository.current().smsAuto) return
        val parsed = BankSms.parse(body, settingsRepository.current().currencyCode) ?: return
        val entity = toEntity(parsed, BankSms.fingerprint(sender, body, sentAt), sentAt)
        val id = repository.addFromSms(entity) ?: return
        val currency = settingsRepository.current().currencyCode
        val amount = Money.format(parsed.amountCents, currency)
        val title = if (parsed.type == TxType.INCOME) "Added income $amount" else "Added $amount"
        val text = listOfNotNull(parsed.merchant, parsed.category).distinct().joinToString(" · ") + " · from your bank SMS"
        Notifications.showSmsAdded(context, id, title, text)
        runCatching { TodayWidget.refresh(context) }
    }

    /** Reads the inbox for the last [days] days and adds any bank messages not added before. */
    suspend fun importRecent(days: Int = 30): Int = withContext(Dispatchers.IO) {
        if (!canRead()) throw BackupException("Allow SMS access first.")
        val since = System.currentTimeMillis() - days * 86_400_000L
        var added = 0
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(since.toString()),
            "${Telephony.Sms.DATE} ASC",
        ) ?: return@withContext 0
        cursor.use { c ->
            while (c.moveToNext()) {
                val sender = c.getString(0)
                val body = c.getString(1) ?: continue
                val date = c.getLong(2)
                val parsed = BankSms.parse(body, settingsRepository.current().currencyCode) ?: continue
                val entity = toEntity(parsed, BankSms.fingerprint(sender, body, date), date)
                if (repository.addFromSms(entity) != null) added++
            }
        }
        runCatching { TodayWidget.refresh(context) }
        added
    }

    companion object {
        const val SOURCE_SMS = "SMS"
        const val SOURCE_VOICE = "VOICE"
        const val SOURCE_QUICK = "QUICK"
    }
}

/** Listens for incoming SMS (only when the user turned on "Add bank SMS automatically"). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as? DailyTrackerApp ?: return
        val messages = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        if (messages.isEmpty()) return
        // A long SMS arrives in parts; join them per sender.
        val bySender = messages.filterNotNull().groupBy { it.displayOriginatingAddress }
        val pending = goAsync()
        scope.launch {
            try {
                bySender.forEach { (sender, parts) ->
                    val body = parts.joinToString("") { it.displayMessageBody.orEmpty() }
                    val sentAt = parts.first().timestampMillis
                    runCatching { app.container.smsCapture.handleIncoming(sender, body, sentAt) }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
