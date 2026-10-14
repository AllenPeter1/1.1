package com.allenpeter.dailytracker.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.AmountInput
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Payment
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.TxType
import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EntryUiState(
    val loading: Boolean = true,
    val isEditing: Boolean = false,
    val currencyCode: String = "USD",
    val type: TxType = TxType.EXPENSE,
    val amount: AmountInput = AmountInput(),
    val category: String = "",
    val date: LocalDate = LocalDate.now(),
    val note: String = "",
    val payment: Payment = Payment.CASH,
    val repeat: Repeat = Repeat.NONE,
    val saving: Boolean = false,
    val error: String? = null,
    /**
     * The currency the amount is typed in when it isn't the main one (₹100 on an AED app). On save
     * it is converted to the main currency at [entryRate]; the original stays in the note.
     */
    val entryCurrency: String? = null,
    /** 1 [entryCurrency] = this many of the main currency. */
    val entryRate: java.math.BigDecimal? = null,
) {
    /** The currency this entry is in. */
    val shownCurrency: String get() = entryCurrency ?: currencyCode
}

sealed interface EntryEvent {
    data class Saved(val message: String) : EntryEvent
    data class Deleted(val tx: TxEntity) : EntryEvent
}

class EntryViewModel(
    savedState: SavedStateHandle,
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val txId: Long = savedState.get<Long>(ARG_ID)?.takeIf { it > 0 } ?: -1L
    private val presetDay: Long? = savedState.get<Long>(ARG_DAY)?.takeIf { it != NO_DAY }
    private val presetType: TxType? = savedState.get<String>(ARG_TYPE)?.takeIf { it.isNotBlank() }?.let(TxType::fromName)
    private var original: TxEntity? = null

    private val _state = MutableStateFlow(EntryUiState(isEditing = txId > 0))
    val state: StateFlow<EntryUiState> = _state.asStateFlow()

    private val _events = Channel<EntryEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val currency = settingsRepository.settings.first().currencyCode
            val digits = Money.fractionDigits(currency)
            val existing = if (txId > 0) repository.getTx(txId) else null
            original = existing
            if (existing != null) {
                _state.update {
                    it.copy(
                        loading = false,
                        currencyCode = currency,
                        type = TxType.fromName(existing.type),
                        amount = AmountInput.fromCents(existing.amountCents, digits),
                        category = existing.category,
                        date = LocalDate.ofEpochDay(existing.epochDay),
                        note = existing.note,
                        payment = Payment.fromName(existing.payment),
                        repeat = Repeat.fromName(existing.repeatRule),
                    )
                }
            } else {
                val type = presetType ?: TxType.EXPENSE
                val category = defaultCategory(type)
                val today = LocalDate.now()
                val day = presetDay?.let(LocalDate::ofEpochDay)?.takeIf { !it.isAfter(today) } ?: today
                val payment = Payment.fromName(repository.lastPayment()).let { if (it == Payment.UNSET) Payment.CASH else it }
                _state.update {
                    it.copy(
                        loading = false,
                        currencyCode = currency,
                        type = type,
                        amount = AmountInput(maxFractionDigits = digits),
                        category = category,
                        date = day,
                        payment = payment,
                    )
                }
            }
        }
    }

    /** Always start on the first category (Food / Salary): the list opens at its start, so the user picks from there. */
    @Suppress("RedundantSuspendModifier")
    private suspend fun defaultCategory(type: TxType): String = Categories.forType(type).first().name

    fun onType(type: TxType) {
        if (type == _state.value.type) return
        viewModelScope.launch {
            val category = defaultCategory(type)
            _state.update { it.copy(type = type, category = category, error = null) }
        }
    }

    fun onDigit(d: Char) = _state.update { it.copy(amount = it.amount.digit(d), error = null) }
    fun onDecimal() = _state.update { it.copy(amount = it.amount.decimalPoint(), error = null) }
    fun onBackspace() = _state.update { it.copy(amount = it.amount.backspace()) }
    fun onClear() = _state.update { it.copy(amount = it.amount.clear()) }
    fun onCategory(name: String) = _state.update { it.copy(category = name, error = null) }
    fun onDate(date: LocalDate) = _state.update { it.copy(date = date) }
    fun onNote(note: String) = _state.update { it.copy(note = note.take(MAX_NOTE)) }
    fun onCurrency(code: String, rate: java.math.BigDecimal?) = _state.update {
        val other = code.takeIf { c -> c != it.currencyCode }
        it.copy(entryCurrency = other, entryRate = if (other != null) rate else null, error = null)
    }

    /** A foreign-currency payment converted to the app's currency; the note keeps "USD 25.00 @ 88". */
    fun applyConversion(cents: Long, note: String) = _state.update {
        it.copy(amount = AmountInput.fromCents(cents, Money.fractionDigits(it.currencyCode)), note = note.take(MAX_NOTE), error = null)
    }
    fun onPayment(p: Payment) = _state.update { it.copy(payment = p) }
    fun onRepeat(r: Repeat) = _state.update { it.copy(repeat = r) }

    fun save() {
        val s = _state.value
        if (s.saving || s.loading) return
        if (!s.amount.isValidAmount) {
            _state.update { it.copy(error = "Enter an amount") }
            return
        }
        if (s.entryCurrency != null && s.entryRate == null) {
            _state.update { it.copy(error = "Set the exchange rate for ${s.entryCurrency}") }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val base = original
            // Typed in another currency: one book — convert to the main currency, keep the original in the note.
            val foreignCode = s.entryCurrency
            val foreignRate = s.entryRate
            val savedCents = if (foreignCode != null && foreignRate != null) {
                com.allenpeter.dailytracker.domain.FxRates.convert(s.amount.cents, foreignRate)
            } else {
                s.amount.cents
            }
            val savedNote = if (foreignCode != null && foreignRate != null) {
                listOf(s.note.trim(), "$foreignCode ${Money.plain(s.amount.cents)} @ ${com.allenpeter.dailytracker.domain.FxRates.rateText(foreignRate)}")
                    .filter { it.isNotBlank() }.joinToString(" · ")
            } else {
                s.note.trim()
            }
            val entity = TxEntity(
                id = base?.id ?: 0L,
                type = s.type.name,
                amountCents = savedCents,
                category = s.category,
                epochDay = s.date.toEpochDay(),
                note = savedNote,
                createdAt = base?.createdAt ?: System.currentTimeMillis(),
                payment = s.payment.name,
                repeatRule = s.repeat.name,
                repeatNext = base?.repeatNext,
                source = base?.source,
                externalId = base?.externalId,
            )
            repository.saveTx(entity)
            // Learn from the user: if they correct a category (or pick one Daysum couldn't guess),
            // entries starting with the same word get that category from now on.
            val note = entity.note
            if (note.isNotBlank()) {
                val fixed = base != null && base.category != entity.category
                val taught = base == null && com.allenpeter.dailytracker.domain.CategoryGuess.guess(s.type, note) == "Other" && entity.category != "Other"
                if (fixed || taught) runCatching { settingsRepository.learnCategory(note, entity.category) }
            }
            val amount = Money.format(entity.amountCents, s.currencyCode)
            val message = when {
                base != null -> "Entry updated"
                s.repeat != Repeat.NONE -> "Saved — repeats ${s.repeat.label.lowercase()}"
                s.type == TxType.INCOME -> "Income added — $amount"
                else -> "Expense added — $amount"
            }
            _events.send(EntryEvent.Saved(message))
        }
    }

    fun delete() {
        val existing = original ?: return
        viewModelScope.launch {
            repository.deleteTx(existing)
            _events.send(EntryEvent.Deleted(existing))
        }
    }

    fun restore(tx: TxEntity) {
        // Runs after this screen closes, so use a scope that outlives the ViewModel's clear.
        kotlinx.coroutines.MainScope().launch { repository.restoreTx(tx) }
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_DAY = "day"
        const val ARG_TYPE = "type"
        const val NO_DAY = Long.MIN_VALUE
        const val MAX_NOTE = 120
    }
}
