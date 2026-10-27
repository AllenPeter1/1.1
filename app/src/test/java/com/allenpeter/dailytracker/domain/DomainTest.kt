package com.allenpeter.dailytracker.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmountInputTest {

    private fun AmountInput.type(keys: String): AmountInput = keys.fold(this) { acc, k ->
        when (k) {
            '.' -> acc.decimalPoint()
            '<' -> acc.backspace()
            else -> acc.digit(k)
        }
    }

    @Test fun typesWholeNumber() {
        val a = AmountInput().type("1250")
        assertEquals("1250", a.text)
        assertEquals(125000L, a.cents)
        assertEquals("1,250", a.display())
    }

    @Test fun limitsDecimalsToCurrency() {
        assertEquals("12.34", AmountInput(maxFractionDigits = 2).type("12.345").text)
        assertEquals("125", AmountInput(maxFractionDigits = 0).type("12.5").text)
    }

    @Test fun leadingDotAndZeros() {
        assertEquals("0.5", AmountInput().type(".5").text)
        assertEquals("7", AmountInput().type("007").text)
        assertEquals(50L, AmountInput().type(".5").cents)
        assertEquals(0L, AmountInput().type("0.").cents)
        assertFalse(AmountInput().type("0.").isValidAmount)
    }

    @Test fun singleDecimalPointAndBackspace() {
        assertEquals("1.2", AmountInput().type("1..2").text)
        assertEquals("1.", AmountInput().type("1.2<").text)
        assertEquals("", AmountInput().type("1<<").text)
    }

    @Test fun maxIntegerDigits() {
        assertEquals("123456789", AmountInput().type("1234567890").text)
    }

    @Test fun fromCentsRoundTrips() {
        assertEquals("1250.5", AmountInput.fromCents(125050, 2).text)
        assertEquals("1000", AmountInput.fromCents(100000, 2).text)
        assertEquals("0.05", AmountInput.fromCents(5, 2).text)
        assertEquals("", AmountInput.fromCents(0, 2).text)
        assertEquals("1251", AmountInput.fromCents(125050, 0).text)
        for (c in listOf(1L, 99L, 100L, 123456L, 99999999999L)) {
            assertEquals(c, AmountInput.fromCents(c, 2).cents)
        }
    }

    @Test fun displayGroupsWithDecimals() {
        assertEquals("12,345.6", AmountInput().type("12345.6").display())
        assertEquals("12.345,6", AmountInput().type("12345.6").display('.', ','))
        assertEquals("0", AmountInput().display())
    }
}

class MoneyTest {
    @Test fun parse() {
        assertEquals(1250L, Money.parseToCents("12.5"))
        assertEquals(1200L, Money.parseToCents("12"))
        assertEquals(1235L, Money.parseToCents("12.345"))
        assertNull(Money.parseToCents("abc"))
        assertNull(Money.parseToCents(""))
    }

    @Test fun plainAndCompact() {
        assertEquals("1250.50", Money.plain(125050))
        assertEquals("0.05", Money.plain(5))
        assertEquals("950", Money.compact(95000))
        assertEquals("1.2K", Money.compact(123400))
        assertEquals("3.5M", Money.compact(345_000_000))
        assertEquals("120K", Money.compact(12_000_000))
    }

    @Test fun formatsPerCurrency() {
        val us = Locale.US
        assertEquals("$1,250.50", Money.format(125050, "USD", us))
        assertEquals("¥1,251", Money.format(125050, "JPY", Locale.JAPAN).replace('￥', '¥'))
        assertEquals(0, Money.fractionDigits("JPY"))
        assertEquals(2, Money.fractionDigits("INR"))
        // KWD has 3 decimals but we store 2.
        assertEquals(2, Money.fractionDigits("KWD"))
        assertTrue(Money.format(1, "XXX_BAD", us).isNotEmpty())
    }
}

class CsvTest {
    @Test fun escapes() {
        assertEquals("plain", Csv.escape("plain"))
        assertEquals("\"a,b\"", Csv.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Csv.escape("say \"hi\""))
        assertEquals("\"'=SUM(A1)\"", Csv.escape("=SUM(A1)"))
        assertEquals("-12.50", Csv.escape("-12.50"))
    }

    @Test fun buildsWithBomAndCrlf() {
        val out = Csv.build(listOf("A", "B"), listOf(listOf("1", "x,y")))
        assertEquals("﻿A,B\r\n1,\"x,y\"\r\n", out)
    }
}

class PeriodTest {
    private val today = LocalDate.of(2026, 10, 9)

    @Test fun last7DaysIsSevenDaysIncludingToday() {
        val r = Period.LAST_7_DAYS.range(today)
        assertEquals(7L, r.last - r.first + 1)
        assertEquals(today.toEpochDay(), r.last)
    }

    @Test fun thisMonthAndLast30() {
        val m = Period.THIS_MONTH.range(today)
        assertEquals(LocalDate.of(2026, 10, 1).toEpochDay(), m.first)
        assertEquals(LocalDate.of(2026, 10, 31).toEpochDay(), m.last)
        val r = Period.LAST_30_DAYS.range(today)
        assertEquals(30L, r.last - r.first + 1)
        assertTrue(LocalDate.of(1990, 1, 1).toEpochDay() in Period.ALL_TIME.range(today))
        assertEquals(Period.THIS_MONTH, Period.fromName("nope"))
    }
}

class DaybookTest {
    @Test fun totals() {
        data class T(val type: TxType, val c: Long)
        val t = Totals.of(listOf(T(TxType.INCOME, 5000), T(TxType.EXPENSE, 1200), T(TxType.EXPENSE, 300)), { it.type }, { it.c })
        assertEquals(5000L, t.incomeCents)
        assertEquals(1500L, t.expenseCents)
        assertEquals(3500L, t.netCents)
    }

    @Test fun categories() {
        assertEquals(14, Categories.expense.size)
        assertEquals(8, Categories.income.size)
        assertEquals("Loan", CategoryGuess.guess(TxType.EXPENSE, "car loan emi"))
        assertEquals("Loan", CategoryGuess.guess(TxType.INCOME, "personal loan"))
        assertEquals("Salary", Categories.find(TxType.INCOME, "Salary").name)
        assertEquals("other", Categories.find(TxType.EXPENSE, "Pets").iconKey)
        assertEquals(TxType.EXPENSE, TxType.fromName(null))
        // names must be unique within a type
        assertEquals(Categories.expense.size, Categories.expense.map { it.name }.toSet().size)
    }
}

class MotivationTest {
    @Test fun tiers() {
        assertNull(Motivation.tier(0, 0))
        assertEquals(MotivationTier.NONE, Motivation.tier(0, 4))
        assertEquals(MotivationTier.SOME, Motivation.tier(1, 4))
        assertEquals(MotivationTier.HALF, Motivation.tier(2, 4))
        assertEquals(MotivationTier.ALL, Motivation.tier(4, 4))
        MotivationTier.entries.forEach { assertTrue(Motivation.message(it).isNotBlank()) }
    }
}

class DatesTest {
    private val today = LocalDate.of(2026, 10, 9)

    @Test fun greetings() {
        assertEquals("Still up?", Dates.greeting(3))
        assertEquals("Good morning", Dates.greeting(9))
        assertEquals("Good afternoon", Dates.greeting(13))
        assertEquals("Good evening", Dates.greeting(19))
        assertEquals("Good night", Dates.greeting(22))
    }

    @Test fun labels() {
        assertEquals("Today", Dates.relativeDayLabel(today, today, Locale.UK))
        assertEquals("Tomorrow", Dates.shortBadge(today.plusDays(1), today, Locale.UK))
        assertEquals("5 Oct", Dates.shortBadge(LocalDate.of(2026, 10, 5), today, Locale.UK))
        assertEquals("October 2026", Dates.monthYear(YearMonth.of(2026, 10), Locale.UK))
        assertEquals("Friday, 9 October 2026", Dates.longDay(today, Locale.UK))
    }

    @Test fun monthGridStartsOnFirstWeekday() {
        // October 2026 starts on a Thursday.
        val sundayFirst = Dates.monthGrid(YearMonth.of(2026, 10), DayOfWeek.SUNDAY)
        assertEquals(4, sundayFirst.takeWhile { it == null }.size)
        assertEquals(0, sundayFirst.size % 7)
        val mondayFirst = Dates.monthGrid(YearMonth.of(2026, 10), DayOfWeek.MONDAY)
        assertEquals(3, mondayFirst.takeWhile { it == null }.size)
        assertEquals(31, mondayFirst.count { it != null })
        assertEquals(listOf("Sun", "Mon"), Dates.weekdayLabels(DayOfWeek.SUNDAY, Locale.UK).take(2))
    }
}

class RepeatTest {
    private fun d(s: String) = java.time.LocalDate.parse(s)

    @Test fun daily() {
        assertEquals(d("2026-10-13"), Repeat.DAILY.nextAfter(d("2026-10-12"), d("2026-10-12")))
        // overdue task finished today → next is tomorrow
        assertEquals(d("2026-10-13"), Repeat.DAILY.nextAfter(d("2026-10-01"), d("2026-10-12")))
        assertNull(Repeat.NONE.nextAfter(d("2026-10-01"), d("2026-10-12")))
    }

    @Test fun weeklyKeepsWeekday() {
        // Monday task, completed on Wednesday → next Monday
        assertEquals(d("2026-10-19"), Repeat.WEEKLY.nextAfter(d("2026-10-12"), d("2026-10-14")))
        assertEquals(d("2026-10-19"), Repeat.WEEKLY.nextAfter(d("2026-10-12"), d("2026-10-12")))
    }

    @Test fun monthlyDoesNotDrift() {
        val start = d("2026-01-31")
        val feb = Repeat.MONTHLY.nextAfter(start, start)!!
        assertEquals(d("2026-02-28"), feb)
        assertEquals(d("2026-03-31"), Repeat.MONTHLY.nextAfter(start, feb))
    }

    @Test fun weekdaysSkipWeekend() {
        // Friday 16 Oct 2026 → Monday 19 Oct
        assertEquals(d("2026-10-19"), Repeat.WEEKDAYS.nextAfter(d("2026-10-12"), d("2026-10-16")))
    }

    @Test fun beforeStartReturnsStart() {
        assertEquals(d("2026-11-01"), Repeat.MONTHLY.nextAfter(d("2026-11-01"), d("2026-10-12")))
    }

    @Test fun yearly() {
        assertEquals(d("2027-10-12"), Repeat.YEARLY.nextAfter(d("2026-10-12"), d("2026-10-12")))
        assertEquals(Repeat.NONE, Repeat.fromName("bogus"))
    }
}

class BudgetTest {
    @Test fun status() {
        val today = java.time.LocalDate.parse("2026-10-12") // 31-day month → 20 days left incl. today
        assertNull(BudgetStatus.of(0, 500, today))
        val s = BudgetStatus.of(300000, 100000, today)!!
        assertEquals(20, s.daysLeft)
        assertEquals(200000L, s.leftCents)
        assertEquals(10000L, s.perDayCents)
        assertEquals(BudgetLevel.OK, s.level)
        assertEquals(BudgetLevel.WARNING, BudgetStatus.of(1000, 850, today)!!.level)
        assertEquals(BudgetLevel.OVER, BudgetStatus.of(1000, 1001, today)!!.level)
        assertEquals(0L, BudgetStatus.of(1000, 1500, today)!!.perDayCents)
    }

    @Test fun insights() {
        val today = java.time.LocalDate.parse("2026-03-31")
        val r = Insights.sameDaysLastMonth(today)
        assertEquals(java.time.LocalDate.parse("2026-02-01").toEpochDay(), r.first)
        assertEquals(java.time.LocalDate.parse("2026-02-28").toEpochDay(), r.last)
        assertEquals(-20, Insights.percentChange(800, 1000))
        assertNull(Insights.percentChange(800, 0))
        assertEquals("You've spent 20% less than this time last month. Nice.", Insights.compareMessage(800, 1000))
        assertEquals(100L, Insights.dailyAverage(3100, today))
    }
}

class ReminderTimesTest {
    @Test fun nextDaily() {
        val now = java.time.LocalDateTime.parse("2026-10-12T21:30")
        assertEquals(java.time.LocalDateTime.parse("2026-10-13T21:00"), ReminderTimes.nextDaily(now, java.time.LocalTime.of(21, 0)))
        assertEquals(java.time.LocalDateTime.parse("2026-10-12T22:00"), ReminderTimes.nextDaily(now, java.time.LocalTime.of(22, 0)))
    }

    @Test fun shiftKeepsClockTime() {
        val zone = java.time.ZoneId.of("Asia/Dubai")
        val at = ReminderTimes.toMillis(java.time.LocalDateTime.parse("2026-10-12T09:15"), zone)
        val moved = ReminderTimes.shiftToDay(at, java.time.LocalDate.parse("2026-10-19"), zone)
        assertEquals(java.time.LocalDateTime.parse("2026-10-19T09:15"), ReminderTimes.fromMillis(moved, zone))
    }
}

class PaymentTest {
    @Test fun names() {
        assertEquals(Payment.UNSET, Payment.fromName(""))
        assertEquals(Payment.CARD, Payment.fromName("CARD"))
        assertEquals(4, Payment.choices.size)
    }
}

class NetSummaryTest {
    private val fmt: (Long) -> String = { "AED " + Money.plain(it) }

    @Test fun messages() {
        assertNull(NetSummary.message(0, 0, fmt))
        assertEquals("No income logged yet — AED 25.00 went out.", NetSummary.message(0, 2500, fmt))
        assertEquals("You kept 25% of what came in — AED 250.00 saved.", NetSummary.message(100000, 75000, fmt))
        assertEquals("You spent AED 100.00 more than you earned.", NetSummary.message(50000, 60000, fmt))
        assertEquals("You spent exactly what came in.", NetSummary.message(5000, 5000, fmt))
        assertNull(NetSummary.keptPercent(0, 10))
        assertEquals(-20, NetSummary.keptPercent(50000, 60000))
    }
}

class AutoBackupPlanTest {
    private val zone = java.time.ZoneId.of("Asia/Dubai")
    private fun ms(s: String) = java.time.LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private val now = java.time.LocalDateTime.parse("2026-10-13T02:05")

    @Test fun due() {
        assertFalse(AutoBackupPlan.isDue(BackupFrequency.OFF, 0, now, zone))
        assertTrue(AutoBackupPlan.isDue(BackupFrequency.DAILY, 0, now, zone))
        assertTrue(AutoBackupPlan.isDue(BackupFrequency.DAILY, ms("2026-10-12T02:40"), now, zone))
        assertFalse(AutoBackupPlan.isDue(BackupFrequency.DAILY, ms("2026-10-13T00:10"), now, zone))
        assertFalse(AutoBackupPlan.isDue(BackupFrequency.WEEKLY, ms("2026-10-07T02:00"), now, zone))
        assertTrue(AutoBackupPlan.isDue(BackupFrequency.WEEKLY, ms("2026-10-06T23:00"), now, zone))
        assertFalse(AutoBackupPlan.isDue(BackupFrequency.MONTHLY, ms("2026-09-14T02:00"), now, zone))
        assertTrue(AutoBackupPlan.isDue(BackupFrequency.MONTHLY, ms("2026-09-13T02:00"), now, zone))
    }

    @Test fun nextRun() {
        assertEquals(java.time.Duration.ofMinutes(23 * 60 + 55), AutoBackupPlan.delayUntilNextRun(now))
        assertEquals(java.time.Duration.ofHours(2), AutoBackupPlan.delayUntilNextRun(java.time.LocalDateTime.parse("2026-10-13T00:00")))
    }

    @Test fun labels() {
        val today = java.time.LocalDate.parse("2026-10-13")
        assertEquals("Never", AutoBackupPlan.lastLabel(0, today, true, zone))
        assertEquals("Today, 10:53", AutoBackupPlan.lastLabel(ms("2026-10-13T10:53"), today, true, zone))
        assertEquals("Yesterday, 02:00", AutoBackupPlan.lastLabel(ms("2026-10-12T02:00"), today, true, zone))
        assertEquals("1 Oct 2026, 02:00", AutoBackupPlan.lastLabel(ms("2026-10-01T02:00"), today, true, zone))
    }

    @Test fun neverOverwriteWithEmpty() {
        assertTrue(AutoBackupPlan.shouldSkipEmpty(0, 42))
        assertFalse(AutoBackupPlan.shouldSkipEmpty(0, 0))
        assertFalse(AutoBackupPlan.shouldSkipEmpty(3, 42))
    }

    @Test fun names() {
        assertEquals(BackupFrequency.OFF, BackupFrequency.fromName(null))
        assertEquals(BackupFrequency.WEEKLY, BackupFrequency.fromName("WEEKLY"))
    }
}

class SmartInputTest {
    // Tuesday 13 Oct 2026, 09:00
    private val today = LocalDate.of(2026, 10, 13)
    private val now = java.time.LocalTime.of(9, 0)
    private fun p(s: String) = SmartInput.parse(s, today, now)
    private fun money(s: String) = p(s) as SmartResult.AddMoney
    private fun task(s: String) = p(s) as SmartResult.AddTask

    @Test fun simpleExpenses() {
        money("coffee 15").let {
            assertEquals(TxType.EXPENSE, it.type); assertEquals(1500, it.amountCents)
            assertEquals("Food & Dining", it.category); assertEquals("Coffee", it.note); assertEquals(today, it.day)
        }
        money("lunch 32 card").let { assertEquals(3200, it.amountCents); assertEquals(Payment.CARD, it.payment); assertEquals("Lunch", it.note) }
        money("uber 25.50").let { assertEquals("Transport", it.category); assertEquals(2550, it.amountCents) }
        money("spent 45 on groceries at carrefour").let { assertEquals("Groceries", it.category); assertEquals("Groceries at carrefour", it.note) }
        money("AED 1,250 rent").let { assertEquals(125000, it.amountCents); assertEquals("Rent & Housing", it.category) }
        money("₹500 petrol by upi").let { assertEquals(50000, it.amountCents); assertEquals(Payment.WALLET, it.payment) }
        money("taxi 30 yesterday").let { assertEquals(today.minusDays(1), it.day) }
        money("paid dewa 420 cash").let { assertEquals("Utilities", it.category); assertEquals(Payment.CASH, it.payment) }
        money("netflix 39 monthly").let { assertEquals(Repeat.MONTHLY, it.repeat); assertEquals("Subscriptions", it.category) }
        money("5k shopping").let { assertEquals(500000, it.amountCents) }
    }

    @Test fun income() {
        money("salary 12000").let { assertEquals(TxType.INCOME, it.type); assertEquals("Salary", it.category); assertEquals(1200000, it.amountCents) }
        money("received 500 from client").let { assertEquals(TxType.INCOME, it.type); assertEquals("Freelance", it.category) }
        money("refund 80 noon").let { assertEquals(TxType.INCOME, it.type); assertEquals("Refund", it.category) }
    }

    @Test fun tasks() {
        task("call bank tomorrow 10am").let {
            assertEquals("Call bank", it.text); assertEquals(today.plusDays(1), it.day); assertEquals(java.time.LocalTime.of(10, 0), it.time)
        }
        task("buy milk").let { assertEquals("Buy milk", it.text); assertNull(it.day) }
        task("buy milk 2").let { assertEquals("Buy milk 2", it.text) }
        task("remind me to pay rent 2000 tomorrow").let { assertEquals("Pay rent 2000", it.text); assertEquals(today.plusDays(1), it.day) }
        task("meeting with ali at 5").let { assertEquals("Meeting with ali", it.text); assertEquals(java.time.LocalTime.of(17, 0), it.time); assertEquals(today, it.day) }
        task("dentist on 20th").let { assertEquals(LocalDate.of(2026, 10, 20), it.day) }
        task("pay rent every month on the 1st").let {
            assertEquals(Repeat.MONTHLY, it.repeat); assertEquals(LocalDate.of(2026, 11, 1), it.day); assertEquals("Pay rent", it.text)
        }
        task("gym every weekday 6pm #health !").let {
            assertEquals(Repeat.WEEKDAYS, it.repeat); assertEquals("Health", it.list); assertTrue(it.important)
            assertEquals(java.time.LocalTime.of(18, 0), it.time); assertEquals("Gym", it.text)
        }
        task("team call friday 3:30pm").let { assertEquals(LocalDate.of(2026, 10, 16), it.day); assertEquals(java.time.LocalTime.of(15, 30), it.time) }
        task("submit report next monday").let { assertEquals(LocalDate.of(2026, 10, 19), it.day) }
        task("water plants every sunday").let { assertEquals(Repeat.WEEKLY, it.repeat); assertEquals(LocalDate.of(2026, 10, 18), it.day) }
        task("renew visa on 25 dec").let { assertEquals(LocalDate.of(2026, 12, 25), it.day) }
        task("take medicine in 30 minutes").let { assertEquals(java.time.LocalTime.of(9, 30), it.time); assertEquals(today, it.day) }
        task("pick up kids at 7:45").let { assertEquals(java.time.LocalTime.of(7, 45), it.time); assertEquals(today.plusDays(1), it.day) }
    }

    @Test fun questions() {
        assertEquals(Question.Spent(AskPeriod.WEEK, null), (p("How much did I spend this week?") as SmartResult.Ask).question)
        assertEquals(Question.Spent(AskPeriod.MONTH, "Food & Dining"), (p("how much did i spend on food this month") as SmartResult.Ask).question)
        assertEquals(Question.Balance, (p("what's my balance") as SmartResult.Ask).question)
        assertEquals(Question.Tasks(today.plusDays(1)), (p("what are my tasks tomorrow") as SmartResult.Ask).question)
        assertEquals(Question.BudgetLeft, (p("how much budget is left") as SmartResult.Ask).question)
        assertEquals(Question.Earned(AskPeriod.MONTH), (p("how much did I earn") as SmartResult.Ask).question)
        assertEquals(SmartResult.Empty, p("   "))
    }

    @Test fun periods() {
        assertEquals(LocalDate.of(2026, 10, 12).toEpochDay()..today.toEpochDay(), AskPeriod.WEEK.range(today))
        assertEquals(LocalDate.of(2026, 9, 1).toEpochDay()..LocalDate.of(2026, 9, 30).toEpochDay(), AskPeriod.LAST_MONTH.range(today))
    }
}

class BankSmsTest {
    @Test fun uaeCard() {
        val t = BankSms.parse("Your Cr Card XX1234 was used for AED 45.50 at CARREFOUR MOE on 13/10/2026. Avl Cr Lmt AED 9,000.00")!!
        assertEquals(TxType.EXPENSE, t.type); assertEquals(4550, t.amountCents); assertEquals("AED", t.currency)
        assertEquals("Carrefour Moe", t.merchant); assertEquals(Payment.CARD, t.payment); assertEquals("Groceries", t.category)
    }

    @Test fun indiaUpi() {
        val t = BankSms.parse("Rs.250.00 debited from A/c XX5678 on 13-10-26 to VPA swiggy@icici (UPI Ref No 123456). Not you? Call 1800")!!
        assertEquals(25000, t.amountCents); assertEquals("INR", t.currency); assertEquals(Payment.WALLET, t.payment)
        assertEquals("Swiggy", t.merchant.orEmpty().replaceFirstChar { it.uppercase() }); assertEquals("Food & Dining", t.category)
    }

    @Test fun salaryCredit() {
        val t = BankSms.parse("AED 12,000.00 has been credited to your account XXX123 on 28-Oct. Info: SALARY. Avl Bal AED 15,230.10")!!
        assertEquals(TxType.INCOME, t.type); assertEquals(1200000, t.amountCents); assertEquals("Salary", t.category)
    }

    @Test fun balanceFirstIsSkipped() {
        val t = BankSms.parse("Avl Bal INR 5,000.00. INR 120.00 spent on your card XX11 at UBER INDIA on 12-10")!!
        assertEquals(12000, t.amountCents); assertEquals("Transport", t.category)
    }

    @Test fun ignored() {
        assertNull(BankSms.parse("123456 is your OTP for a transaction of AED 50 at Amazon. Do not share."))
        assertNull(BankSms.parse("Your card payment of AED 30 at NOON was declined due to insufficient balance"))
        assertNull(BankSms.parse("Get 20% cashback up to AED 100 on dining this weekend! Apply now"))
        assertNull(BankSms.parse("Your credit card statement is ready. Minimum amount due AED 500.00, due date 05-Nov"))
        assertNull(BankSms.parse("Hi, see you at 5 at the cafe"))
    }

    @Test fun fingerprintStable() {
        assertEquals(BankSms.fingerprint("HDFCBK", "x", 120_000), BankSms.fingerprint("hdfcbk", "x ", 150_000))
    }
}

class ChecklistStreakTrendTest {
    @Test fun checklist() {
        val items = listOf(Checklist.Item("Milk", true), Checklist.Item("Eggs", false), Checklist.Item(" ", false))
        val raw = Checklist.encode(items)
        assertEquals("1|Milk\n0|Eggs", raw)
        assertEquals(2, Checklist.parse(raw).size)
        assertEquals("1/2", Checklist.progress(raw))
        assertNull(Checklist.progress(null))
        assertNull(Checklist.encode(emptyList()))
    }

    @Test fun streak() {
        var s = Streak.NONE
        s = s.mark(100); assertEquals(1, s.current)
        s = s.mark(100); assertEquals(1, s.current)
        s = s.mark(101); s = s.mark(102); assertEquals(3, s.current); assertEquals(3, s.best)
        assertEquals(3, s.shownOn(103)); assertEquals(0, s.shownOn(104))
        s = s.mark(105); assertEquals(1, s.current); assertEquals(3, s.best)
    }

    @Test fun trend() {
        val today = LocalDate.of(2026, 10, 13)
        data class E(val d: LocalDate, val t: TxType, val a: Long)
        val items = listOf(E(LocalDate.of(2026, 10, 2), TxType.EXPENSE, 100), E(LocalDate.of(2026, 9, 2), TxType.EXPENSE, 300),
            E(LocalDate.of(2026, 9, 28), TxType.INCOME, 1000), E(LocalDate.of(2026, 8, 3), TxType.EXPENSE, 100))
        val m = MonthlyTrend.of(items, today, 3, { it.d.toEpochDay() }, { it.t }, { it.a })
        assertEquals(3, m.size); assertEquals(java.time.YearMonth.of(2026, 8), m[0].month)
        assertEquals(300, m[1].expenseCents); assertEquals(1000, m[1].incomeCents); assertEquals(100, m[2].expenseCents)
        assertEquals(200L, MonthlyTrend.averageSpend(m))
    }

    @Test fun weekly() {
        val f: (Long) -> String = { "AED " + Money.plain(it) }
        assertEquals("You spent AED 80.00 — 20% less than last week. 3 tasks done. 4-day streak — keep it going!",
            WeeklySummary.text(8000, 10000, 3, 4, f))
        assertEquals("No spending logged this week.", WeeklySummary.text(0, 100, 0, 1, f))
    }
}

class SpokenTest {
    @Test fun money() {
        assertEquals("32 dirhams", Spoken.money(3200, "AED"))
        assertEquals("32 dirhams 50 fils", Spoken.money(3250, "AED"))
        assertEquals("1 dirham", Spoken.money(100, "AED"))
        assertEquals("1250 rupees", Spoken.money(125000, "INR"))
        assertEquals("12 point 05 CHF", Spoken.money(1205, "CHF"))
    }

    @Test fun clean() {
        assertEquals("Added task Call bank, Tomorrow at 10 AM", Spoken.clean("Added task “Call bank” · Tomorrow at 10 AM"))
        assertEquals("Balance is 5 dirhams, everything in", Spoken.clean("Balance is 5 dirhams — everything in"))
    }
}

class ConversationTest {
    private val today = LocalDate.of(2026, 10, 13)
    private val now = java.time.LocalTime.of(9, 0)
    private fun ask(s: String, ctx: Question? = null) = (SmartInput.parse(s, today, now, ctx) as? SmartResult.Ask)?.question

    @Test fun reportsAreQuestionsNotTasks() {
        assertEquals(Question.Summary(AskPeriod.MONTH), ask("overall summary"))
        assertEquals(Question.Summary(AskPeriod.WEEK), ask("weekly report"))
        assertEquals(Question.Summary(AskPeriod.MONTH), ask("monthly report"))
        assertEquals(Question.Summary(AskPeriod.MONTH), ask("give me this month's summary"))
        assertEquals(Question.Summary(AskPeriod.LAST_WEEK), ask("summary of last week"))
        assertEquals(Question.Summary(AskPeriod.TODAY), ask("how am I doing today"))
        assertEquals(Question.TopCategories(AskPeriod.MONTH), ask("where did my money go"))
        assertEquals(Question.TopCategories(AskPeriod.WEEK), ask("top categories this week"))
        assertEquals(Question.Compare(AskPeriod.MONTH), ask("compare with last month"))
        assertEquals(Question.Compare(AskPeriod.WEEK), ask("this week vs last week"))
        // Real to-dos stay tasks.
        assertTrue(SmartInput.parse("send weekly report to boss tomorrow", today, now) is SmartResult.AddTask)
        assertTrue(SmartInput.parse("prepare monthly report", today, now) is SmartResult.AddTask)
    }

    @Test fun followUpsKeepTheTopic() {
        val week = Question.Summary(AskPeriod.WEEK)
        assertEquals(Question.Summary(AskPeriod.LAST_WEEK), ask("what about last week?", week))
        assertEquals(Question.Summary(AskPeriod.MONTH), ask("and this month", week))
        assertEquals(Question.Spent(AskPeriod.WEEK, "Food & Dining"), ask("and food?", week))
        assertEquals(Question.Spent(AskPeriod.LAST_MONTH, "Transport"), ask("what about transport last month", Question.Spent(AskPeriod.MONTH, null)))
        assertEquals(Question.TopCategories(AskPeriod.WEEK), ask("where did it go?", week).let { it ?: Question.TopCategories(AskPeriod.WEEK) })
        assertEquals(Question.Earned(AskPeriod.WEEK), ask("and income?", week))
        assertEquals(Question.Tasks(today.plusDays(1)), ask("and tomorrow?", Question.Tasks(today)))
        // A new command is not a follow-up.
        assertTrue(SmartInput.parse("coffee 15", today, now, week) is SmartResult.AddMoney)
        assertTrue(SmartInput.parse("call mom tomorrow", today, now, week) is SmartResult.AddTask)
    }

    @Test fun previousRanges() {
        assertEquals(LocalDate.of(2026, 10, 5).toEpochDay()..LocalDate.of(2026, 10, 6).toEpochDay(), AskPeriod.WEEK.previous(today))
        assertEquals(LocalDate.of(2026, 10, 5).toEpochDay()..LocalDate.of(2026, 10, 11).toEpochDay(), AskPeriod.LAST_WEEK.range(today))
    }
}

class BreakUpTest {
    private val today = LocalDate.of(2026, 10, 13)
    private val now = java.time.LocalTime.of(9, 0)
    private fun ask(s: String, ctx: Question? = null) = (SmartInput.parse(s, today, now, ctx) as? SmartResult.Ask)?.question

    @Test fun breakUp() {
        assertEquals(Question.TopCategories(AskPeriod.MONTH), ask("give me break up"))
        assertEquals(Question.TopCategories(AskPeriod.WEEK), ask("breakup for this week"))
        assertEquals(Question.TopCategories(AskPeriod.WEEK), ask("give me the break up", Question.Spent(AskPeriod.WEEK, null)))
        assertEquals(Question.Help, ask("give me something nice"))
        assertTrue(SmartInput.parse("meeting scheduled on Thursday", today, now) is SmartResult.AddTask)
    }
}

class SpokenNumbersTest {
    private val today = LocalDate.of(2026, 10, 13)
    private val now = java.time.LocalTime.of(9, 0)
    private fun p(s: String, ctx: Question? = null) = SmartInput.parse(s, today, now, ctx)

    @Test fun words() {
        assertEquals("income 1000", NumberWords.normalize("income thousand"))
        assertEquals("2500 for rent", NumberWords.normalize("two thousand five hundred for rent"))
        assertEquals("150000", NumberWords.normalize("1.5 lakh"))
        assertEquals("coffee 50", NumberWords.normalize("coffee fifty"))
        assertEquals("call one person", NumberWords.normalize("call one person"))
        assertEquals("lunch 32", NumberWords.normalize("lunch 32"))
        assertEquals("2000 salary", NumberWords.normalize("2 thousand salary"))
    }

    @Test fun spokenEntries() {
        (p("income thousand") as SmartResult.AddMoney).let { assertEquals(TxType.INCOME, it.type); assertEquals(100000, it.amountCents) }
        (p("spent two hundred fifty on groceries") as SmartResult.AddMoney).let { assertEquals(25000, it.amountCents) }
        (p("schedule a task for tomorrow morning 10:00 a.m.") as SmartResult.AddTask).let {
            assertEquals("Reminder", it.text); assertEquals(today.plusDays(1), it.day); assertEquals(java.time.LocalTime.of(10, 0), it.time)
        }
        (p("create a task to call the bank tomorrow evening 6 pm") as SmartResult.AddTask).let {
            assertEquals("Call the bank", it.text); assertEquals(java.time.LocalTime.of(18, 0), it.time)
        }
        assertEquals(Question.Spent(AskPeriod.MONTH, null), (p("what is my overall expense") as SmartResult.Ask).question)
    }
}

class SmartSplitTest {
    private val today = LocalDate.of(2026, 10, 14)
    private val now = java.time.LocalTime.of(10, 30)
    private fun all(s: String) = SmartSplit.parseAll(s, today, now)
    private fun times(s: String) = all(s).map { (it as SmartResult.AddTask).time }
    private fun at(h: Int, m: Int = 0) = java.time.LocalTime.of(h, m)

    @Test fun twoTimesMakeTwoTasks() {
        assertEquals(listOf(at(14), at(16)), times("schedule task tomorrow at 2 pm and 4 pm"))
        assertEquals(listOf(at(14), at(16)), times("meeting tomorrow 2 and 4 pm"))
        assertEquals(listOf(at(9), at(11), at(15)), times("standup at 9, 11 and 3 pm"))
        assertEquals(listOf(at(15, 30), at(17, 15)), times("pick up kids at 3:30 pm and 5:15 pm on friday"))
        assertTrue(all("schedule task tomorrow at 2 pm and 4 pm").all { (it as SmartResult.AddTask).day == today.plusDays(1) })
    }

    @Test fun twoDaysMakeTwoTasks() {
        val r = all("dinner today and tomorrow at 8pm").map { it as SmartResult.AddTask }
        assertEquals(listOf(today, today.plusDays(1)), r.map { it.day })
        val gym = all("gym every monday and thursday 6pm").map { it as SmartResult.AddTask }
        assertEquals(2, gym.size)
        assertTrue(gym.all { it.repeat == Repeat.WEEKLY })
    }

    @Test fun severalItemsInOneSentence() {
        val m = all("lunch 32 card, taxi 20 and groceries 150").map { (it as SmartResult.AddMoney).amountCents }
        assertEquals(listOf(3200L, 2000L, 15000L), m)
        val t = all("call mom at 5pm and pay bills tomorrow").map { (it as SmartResult.AddTask).text }
        assertEquals(listOf("Call mom", "Pay bills"), t)
    }

    @Test fun keepsSingleThingsTogether() {
        assertEquals(1, all("buy bread and milk tomorrow").size)
        assertEquals(1, all("meeting with john and sarah tomorrow at 3pm").size)
        assertEquals(1, all("coffee 15 and cake").size)
        assertEquals(1, all("coffee 15").size)
        assertTrue(all("how much did I spend this week").single() is SmartResult.Ask)
    }
}

class KnowledgeTest {
    private val today = LocalDate.of(2026, 10, 14)
    private val now = java.time.LocalTime.of(10, 30)
    private fun k(s: String) = Knowledge.understand(s, SmartInput.parse(s, today, now), today, now)
    private fun topic(s: String) = (k(s) as? Knowledge.Result.Help)?.topic

    @Test fun answersHowToQuestions() {
        assertEquals("add_expense", topic("how do i add an expence?"))
        assertEquals("backup", topic("can i keep backup in google drive"))
        assertEquals("reminder_problem", topic("remainder not working"))
        assertEquals("budget", topic("how to set limit for month"))
        assertEquals("add_income", topic("my salary how to add"))
        assertEquals("sms_safe", topic("is it safe to give sms permission"))
        assertEquals("backup_phone", topic("i changed my phone how to get old data"))
        assertEquals("custom_category", topic("can we make category"))
    }

    @Test fun smallTalkOffTopicAndNonsense() {
        assertTrue(k("hi") is Knowledge.Result.SmallTalk)
        assertTrue(k("thank you so much") is Knowledge.Result.SmallTalk)
        assertTrue(k("what's the weather today") is Knowledge.Result.OffTopic)
        assertTrue(k("who is the prime minister of india") is Knowledge.Result.OffTopic)
        assertTrue(k("why is the sky blue") is Knowledge.Result.OffTopic)
        assertTrue(k("asdfgh") is Knowledge.Result.Gibberish)
        assertEquals("That's 100.", k("what is 25 times 4")?.answer)
        assertTrue(k("when is my dentist appointment") is Knowledge.Result.FindTask)
    }

    @Test fun leavesCommandsAndDataQuestionsAlone() {
        for (s in listOf("coffee 15", "call mom tomorrow 6pm", "buy milk", "how much did i spend this week", "what is my balance",
            "weekly report", "gym every weekday 7am", "send backup file to boss tomorrow", "renew passport")) {
            assertNull(s, k(s))
        }
    }
}

class MoneyPlansTest {
    @Test fun budgetsGoalsAndLearnedSurviveSaving() {
        val b = mapOf("Food & Dining" to 150000L, "Transport" to 40000L)
        assertEquals(b, CategoryBudgets.decode(CategoryBudgets.encode(b)))
        val goals = listOf(Goal(1, "New phone\twith\ttabs \\ and\nlines", 300000, 120000), Goal(2, "Trip", 500000))
        assertEquals(goals, Goals.decode(Goals.encode(goals)))
        val learned = mapOf("petrol" to "Transport", "enoc" to "Transport")
        assertEquals(learned, LearnedCategories.decode(LearnedCategories.encode(learned)))
        assertEquals("petrol", LearnedCategories.keyOf("Petrol at ENOC"))
        assertEquals("enoc", LearnedCategories.keyOf("ENOC · AED 50.00"))
        assertEquals("Transport", LearnedCategories.lookup(learned, "petrol 120"))
        assertTrue(CategoryBudgets.decode(null).isEmpty())
    }

    @Test fun budgetLevels() {
        val st = CategoryBudgets.statuses(mapOf("Food & Dining" to 1000L, "Transport" to 1000L), mapOf("Food & Dining" to 850L, "Transport" to 1200L))
        assertEquals("Transport", st.first().category)
        assertEquals(BudgetLevel.OVER, st.first().level)
        assertEquals(BudgetLevel.WARNING, st[1].level)
        assertTrue(Goal(1, "x", 100, 100).done)
    }

    @Test fun encryptedBackupsNeedTheRightPassword() {
        val sealed = BackupCrypto.seal("{\"hello\":\"world\"}", "secret123")
        assertEquals("{\"hello\":\"world\"}", BackupCrypto.open(sealed, "secret123"))
        assertTrue(runCatching { BackupCrypto.open(sealed, "wrong") }.exceptionOrNull() is BackupCrypto.WrongPassword)
    }
}

class IndianMoneyTest {
    @Test fun lakhAndCroreGrouping() {
        assertEquals("₹1,23,456.50", Money.format(12345650, "INR"))
        assertEquals("₹999.00", Money.format(99900, "INR"))
        assertEquals("₹1,00,00,000.00", Money.format(1000000000, "INR"))
        assertEquals("-₹5,000.00", Money.format(-500000, "INR"))
    }
}

class FxRatesTest {
    @Test fun peggedRatesAreExact() {
        assertEquals("3.6725", FxRates.rateText(FxRates.estimate("USD", "AED")!!))
        assertTrue(FxRates.isExact("USD", "AED"))
        assertFalse(FxRates.isExact("USD", "INR"))
    }

    @Test fun convertsUsdToInr() {
        val rate = java.math.BigDecimal("88")
        assertEquals(220_000L, FxRates.convert(2_500L, rate)) // USD 25.00 -> 2,200.00
    }

    @Test fun findsUnconvertedForeignAmountInNote() {
        assertEquals("USD" to 2_500L, FxRates.foreignInNote("GOOGLEPlay · USD 25.00", "INR"))
        assertEquals("USD" to 2_500L, FxRates.foreignInNote("GOOGLEPlay · USD 25.00 @ 88", "INR"))
        assertEquals("GOOGLEPlay · USD 25.00 @ 87.2", FxRates.noteWithRate("GOOGLEPlay · USD 25.00 @ 88", java.math.BigDecimal("87.20")))
        assertNull(FxRates.foreignInNote("Lulu · AED 45.00", "AED"))
        assertEquals("GOOGLEPlay · USD 25.00 @ 88.5", FxRates.noteWithRate("GOOGLEPlay · USD 25.00", java.math.BigDecimal("88.50")))
    }

    @Test fun bankSmsPrefersAppCurrencyWhenBothShown() {
        val sms = "Your card XX1234 was used for USD 25.00 (INR 2,206.40) at GOOGLE PLAY on 14-10-26. Avl Lmt INR 50,000"
        val inr = BankSms.parse(sms, "INR")!!
        assertEquals(220_640L, inr.amountCents)
        assertEquals("INR", inr.currency)
        val noBase = BankSms.parse(sms)!!
        assertEquals("USD", noBase.currency)
    }
}

class NotificationPaymentsTest {
    @Test fun readsAdcbAppAlerts() {
        val cc = BankSms.parse("Credit Card XX5269 was used for AED27.00 on 15/10/2026 13:57:28 at MARHABA TRANSPORT, DUBAI-AE. Available limit AED4447.24", "AED")!!
        assertEquals(2_700L, cc.amountCents)
        assertEquals("Marhaba Transport", cc.merchant)
        assertEquals("5269", BankSms.cardLast4("Credit Card XX5269 was used for AED27.00"))
    }

    @Test fun readsWalletPayments() {
        val w = BankSms.parseWallet("METRO RESTAURANT", "AED13.00 with ADCB EasyPay Debit Mastercard ••4086")!!
        assertEquals(1_300L, w.amountCents)
        assertEquals("AED", w.currency)
        assertEquals(TxType.EXPENSE, w.type)
        assertEquals("4086", BankSms.cardLast4("AED13.00 with ADCB EasyPay Debit Mastercard ••4086"))
        assertNull(BankSms.parseWallet("Mom", "25 with you tomorrow"))
        assertNull(BankSms.parseWallet("Offer", "AED50 with your card — win a prize, offer ends soon"))
    }
}

/** Real-world Indian bank SMS and UPI app notifications. */
class IndiaPaymentsTest {
    private fun p(text: String) = BankSms.parse(text, "INR")

    private fun check(text: String, type: TxType, cents: Long, merchant: String?) {
        val tx = p(text)
        requireNotNull(tx) { "Not read: $text" }
        assertEquals(text, type, tx.type)
        assertEquals(text, cents, tx.amountCents)
        assertEquals(text, merchant, tx.merchant)
    }

    @Test fun banks() {
        check("Rs.500.00 debited from a/c **1234 on 15-10-26 to VPA swiggy@icici (UPI Ref No 428912345678). Not you? Call 18002586161", TxType.EXPENSE, 50000, "Swiggy")
        check("Dear UPI user A/C X1234 debited by 250.0 on date 15Oct26 trf to ZOMATO Refno 428912345678. If not u? call 1800111109. -SBI", TxType.EXPENSE, 25000, "Zomato")
        check("Your A/C XXXXX1234 Debited INR 1,200.00 on 15/10/26 -Transferred to Mr. RAVI KUMAR. Avl Balance INR 25,000.00-SBI", TxType.EXPENSE, 120000, "Ravi Kumar")
        check("ICICI Bank Acct XX123 debited for Rs 349.00 on 15-Oct-26; NETFLIX credited. UPI:428912345678. Call 18002662 for dispute.", TxType.EXPENSE, 34900, "Netflix")
        check("INR 899.00 spent on Axis Bank Card XX4321 on 15-10-26 at AMAZON. Avl Lmt: INR 45,000", TxType.EXPENSE, 89900, "Amazon")
        check("Sent Rs.150.00 from Kotak Bank AC X1234 to paytmqr@paytm on 15-10-26.UPI Ref 428912345678.", TxType.EXPENSE, 15000, null)
        check("Sent Rs.80.00 from Kotak Bank AC X1234 to ravi.kumar99@okaxis on 15-10-26.UPI Ref 428912345678.", TxType.EXPENSE, 8000, "Ravi Kumar")
        check("Your a/c no. XXXXXXXX1234 is credited by Rs.85,000.00 on 01-10-26 by a/c linked to mobile 9XXXXXX123 (IMPS Ref no 123456). -Canara", TxType.INCOME, 8500000, null)
        check("Dear SBI UPI User, ur A/cX1234 credited by Rs500 on 15Oct26 by  (Ref no 428912345678)", TxType.INCOME, 50000, null)
    }

    @Test fun upiApps() {
        check("Paid ₹500 to Swiggy", TxType.EXPENSE, 50000, "Swiggy")
        check("₹250 paid to Zomato", TxType.EXPENSE, 25000, "Zomato")
        check("Paid Rs.120 to Chai Point", TxType.EXPENSE, 12000, "Chai Point")
        check("Payment successful. ₹45 paid to Chai Wala via UPI", TxType.EXPENSE, 4500, "Chai Wala")
        check("Anita Sharma paid you ₹1,000", TxType.INCOME, 100000, "Anita Sharma")
        check("Received ₹2,000 from Rahul Verma", TxType.INCOME, 200000, "Rahul Verma")
        assertEquals(Payment.WALLET, p("Paid ₹500 to Swiggy")!!.payment)
    }

    @Test fun ignored() {
        assertNull(p("Rahul requested ₹500 from you"))
        assertNull(p("I paid 500 to him yesterday"))
        assertNull(p("Your OTP for payment of ₹500 to Swiggy is 123456"))
    }
}

/** UAE bank SMS, bank-app and wallet alerts must keep reading exactly as before. */
class UaePaymentsTest {
    private fun check(text: String, type: TxType, cents: Long, merchant: String?, payment: Payment) {
        val tx = requireNotNull(BankSms.parse(text, "AED")) { "Not read: $text" }
        assertEquals(text, type, tx.type)
        assertEquals(text, cents, tx.amountCents)
        assertEquals(text, "AED", tx.currency)
        assertEquals(text, merchant, tx.merchant)
        assertEquals(text, payment, tx.payment)
    }

    @Test fun banks() {
        check("Your debit card XXX4086 linked to acc. XXX810001 was used for AED13.00 on Oct 15 2026 10:22AM at METRO RESTAURANT,AE. Avl.Bal.AED5,000.00.", TxType.EXPENSE, 1300, "Metro Restaurant", Payment.CARD)
        check("Your Cr.Card XXX1234 was used for AED45.50 on 15/10/2026 13:45:00 at CARREFOUR MOE,DUBAI-AE. Available credit limit is AED 9,000.00", TxType.EXPENSE, 4550, "Carrefour Moe", Payment.CARD)
        check("Salary of AED 12,000.00 has been credited to your account XXX810001 on 01/10/2026. Avl.Bal AED 17,000.00", TxType.INCOME, 1200000, null, Payment.BANK)
        check("AED250.00 has been credited to your account XXX810001 via IPP transfer from RAHUL VERMA on 15/10/2026.", TxType.INCOME, 25000, "Rahul Verma", Payment.BANK)
        check("Debit card XXX4086 purchase of AED 22.00 at ENOC 1012,DUBAI-AE on 15/10/2026. Avl Bal AED 4,978.00", TxType.EXPENSE, 2200, "Enoc 1012", Payment.CARD)
        check("Credit Card XX5269 was used for AED27.00 on 15/10/2026 13:57:28 at MARHABA TRANSPORT, DUBAI-AE. Available limit AED4447.24", TxType.EXPENSE, 2700, "Marhaba Transport", Payment.CARD)
        check("Purchase of AED 54.75 with Debit Card ending 1234 at LULU HYPERMARKET, DUBAI. Avl Balance is AED 3,210.50.", TxType.EXPENSE, 5475, "Lulu Hypermarket", Payment.CARD)
        check("AED 2,000.00 has been debited from your account XXXX1234 towards DEWA. Available balance AED 1,210.50", TxType.EXPENSE, 200000, "Dewa", Payment.BANK)
        check("Your FAB Card ending 5678 was used for AED 120.00 at AMAZON.AE on 15-Oct-2026. Available balance AED 2,000.00", TxType.EXPENSE, 12000, "Amazon.ae", Payment.CARD)
        check("Thank you for using Mashreq Card ending 4321 for AED 65.00 at CAREEM on 15 OCT 2026.", TxType.EXPENSE, 6500, "Careem", Payment.CARD)
        check("Dear Customer, AED 300.00 has been withdrawn from your account XXXX5555 at DIB ATM on 15/10/2026.", TxType.EXPENSE, 30000, "Dib Atm", Payment.CASH)
    }

    @Test fun wallets() {
        val w = BankSms.parseWallet("CARREFOUR", "AED 89.25 with ADCB TouchPoints Credit Card ••1234")!!
        assertEquals(8925, w.amountCents); assertEquals("Carrefour", w.merchant)
        assertNull(BankSms.parse("AED13.00 with ADCB EasyPay Debit Mastercard ••4086", "AED"))
    }

    @Test fun ignored() {
        assertNull(BankSms.parse("Your OTP for the transaction of AED45.50 at NOON is 456789. Do not share it with anyone.", "AED"))
        assertNull(BankSms.parse("Your Cr.Card XXX1234 payment of AED 30.00 at TALABAT was declined due to insufficient limit.", "AED"))
        assertNull(BankSms.parse("I paid AED 50 to him for lunch", "AED"))
        assertNull(BankSms.parse("Sent you AED 100 for the tickets", "AED"))
    }
}

/** Credit card bills, AutoPay, bill payments and IOB's two-SMS payments. */
class BillsAndAutoPayTest {
    private fun p(text: String, base: String = "INR") = requireNotNull(BankSms.parse(text, base)) { "Not read: $text" }

    @Test fun cardBills() {
        p("Payment of AED 3,500.00 has been received on your ADCB Credit Card XXX1234. Thank you.", "AED").let {
            assertEquals(TxType.EXPENSE, it.type); assertEquals(350000, it.amountCents); assertEquals(Categories.CARD_BILL, it.category)
            assertEquals("ADCB credit card", it.merchant)
        }
        assertEquals(Categories.CARD_BILL, p("AED 3,500.00 transferred from acc. XXX810001 to your credit card XXX1234 on 15/10/2026.", "AED").category)
        assertEquals(Categories.CARD_BILL, p("Rs.25,000.00 debited from A/c XX1234 on 15-10-26 towards ICICI Bank Credit Card XX5678 payment.").category)
        p("Dear Customer, we have received payment of INR 12,500.00 on your HDFC Bank Credit Card ending 4321 on 15-10-2026.").let {
            assertEquals(TxType.EXPENSE, it.type); assertEquals(Categories.CARD_BILL, it.category)
        }
        // A card purchase is still a normal expense.
        assertEquals("Groceries", p("Your Cr.Card XXX1234 was used for AED45.50 on 15/10/2026 at CARREFOUR MOE,DUBAI-AE.", "AED").category)
        assertTrue(Categories.CARD_BILL in Categories.NOT_COUNTED)
    }

    @Test fun autoPayAndBills() {
        assertEquals(19900L, p("AutoPay of ₹199 for Netflix executed successfully").amountCents)
        assertEquals("Spotify", p("Your AutoPay payment of ₹149 to Spotify was successful").merchant)
        assertEquals(124000L, p("Electricity bill of ₹1,240 paid successfully for TNEB").amountCents)
        assertEquals("Jio", p("Recharge of ₹299 for Jio 98XXXXXX12 successful").merchant)
        assertNull(BankSms.parse("UPI-Mandate: Rs 199.00 will be debited on 16-10-26 for Netflix from A/c XX1234", "INR"))
        assertNull(BankSms.parse("Your electricity bill of ₹1,240 is due on 20 Oct", "INR"))
    }

    @Test fun iobPayee() {
        assertEquals("Monish S", p("Your a/c XXXXX01 debited for payee MONISH S for Rs. 26000.00 on 2026-10-19, ref 931740457293.If not you, report to your bank immediately-IOB.").merchant)
        assertEquals(2600000L, p("Rs.26000.00 Debited from SB-xxx3601 AcBal:99.98 CLRBal:99.98 [UPI-MONISH S] -IOB").amountCents)
    }
}

/** PhonePe "2 new completed transaction updates": two payments in one notification. */
class BundledPaymentsTest {
    @Test fun phonePeBundle() {
        val text = "· RAGAPRIYA S has sent ₹1,000 to your bank account Indian Overseas Bank-3601\n· ₹26,000 has been sent to monishsuresh333@okicici"
        val parts = BankSms.splitPayments(text)
        assertEquals(2, parts.size)
        val inMoney = BankSms.parse(parts[0], "AED")!!
        assertEquals(TxType.INCOME, inMoney.type); assertEquals(100000, inMoney.amountCents); assertEquals("Ragapriya S", inMoney.merchant)
        val outMoney = BankSms.parse(parts[1], "AED")!!
        assertEquals(TxType.EXPENSE, outMoney.type); assertEquals(2600000, outMoney.amountCents); assertEquals("Monishsuresh", outMoney.merchant)
        // A normal bank SMS with a balance is never split.
        assertEquals(1, BankSms.splitPayments("Rs.26000.00 Debited from SB-xxx3601 AcBal:99.98 CLRBal:99.98 [UPI-MONISH S] -IOB").size)
        assertEquals(1, BankSms.splitPayments("Purchase of AED 54.75 with Debit Card ending 1234 at LULU. Avl Balance is AED 3,210.50.").size)
    }
}

/** Daybook insight numbers, checked against KS's October. */
class MoneyInsightsTest {
    private val today = LocalDate.of(2026, 10, 20)
    private fun s(day: Int, cat: String, cents: Long, note: String = "") = MoneyInsights.Spend(LocalDate.of(2026, 10, day), cat, cents, note)
    private val october = listOf(
        s(1, "Loan", 350000, "ADCB Loan"), s(15, "Food & Dining", 1300, "Metro Restaurant"),
        s(17, "Entertainment", 3750, "Movie"), s(20, "Other", 4173, "Monishsuresh · INR 1000.00 @ 0.0417"),
        s(10, "Other", 50000), s(12, "Food & Dining", 1000, "Metro Restaurant"),
    )

    @Test fun fixedVsEveryday() {
        val split = MoneyInsights.split(october)
        assertEquals(350000, split.fixedCents)
        assertEquals(60223, split.everydayCents)
        assertEquals(listOf("Loan"), split.fixedNames)
        assertEquals(3011, MoneyInsights.everydayPerDay(split.everydayCents, today))  // ≈ AED30 a day, not AED203
        // Loan counted once + everyday at today's pace for 31 days.
        assertEquals(350000 + 3011L * 31, MoneyInsights.monthEnd(split, today))
    }

    @Test fun safeToSpend() {
        val safe = MoneyInsights.safeToSpend(605976, 406050, 0, today)!!
        assertEquals(12, safe.daysLeft)
        assertEquals(199926, safe.leftCents)
        assertEquals(16660, safe.perDayCents)          // ≈ AED166 a day
        assertNull(MoneyInsights.safeToSpend(0, 1000, 0, today))
        assertEquals(0, MoneyInsights.safeToSpend(1000, 5000, 0, today)!!.perDayCents)
    }

    @Test fun topPlaces() {
        val top = MoneyInsights.topPlaces(october)
        assertEquals("ADCB Loan", top[0].name)
        assertEquals("Other", top[1].name)           // no shop name → category
        val metro = MoneyInsights.topPlaces(october, limit = 5).first { it.name == "Metro Restaurant" }
        assertEquals(2, metro.count); assertEquals(2300, metro.cents)
        assertTrue(top.any { it.name == "Monishsuresh" })
        // A converted payment with no shop name falls back to its category, not "INR 12930.00 @ 0.0387".
        val fx = MoneyInsights.topPlaces(listOf(s(18, "Other", 50000, "INR 12930.00 @ 0.0387")))
        assertEquals("Other", fx[0].name)
    }

    @Test fun compareWithLastMonth() {
        val sept = listOf(MoneyInsights.Spend(LocalDate.of(2026, 9, 5), "Food & Dining", 14000), MoneyInsights.Spend(LocalDate.of(2026, 9, 2), "Loan", 350000))
        val cmp = MoneyInsights.compare(october, sept)!!
        assertEquals(14000, cmp.everydayBefore)        // the loan is left out
        assertTrue(cmp.changes.none { it.category == "Loan" })
        assertEquals(-84, cmp.changes.first { it.category == "Food & Dining" }.percent)
        assertNull(MoneyInsights.compare(october, emptyList()))
    }

    @Test fun weekdayPattern() {
        val from = today.minusDays(55)
        val spends = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }
            .map { d -> MoneyInsights.Spend(d, "Food & Dining", if (d.dayOfWeek.value in 5..6) 9000 else 2000) }.toList()
        val p = MoneyInsights.pattern(spends, from, today, Locale.ENGLISH)!!
        assertEquals(setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY), p.top)
        assertTrue(p.sentence, p.sentence.startsWith("You spend most on Fridays and Saturdays"))
        assertNull(MoneyInsights.pattern(spends.take(5), from, today, Locale.ENGLISH))
    }

    @Test fun goalForecast() {
        val plan = MoneyInsights.goalPlan(188500, listOf(199926), today)!!
        assertEquals(1, plan.months)
        assertEquals(java.time.YearMonth.of(2026, 11), plan.by)
        assertEquals(4, MoneyInsights.goalPlan(188500, listOf(50000), today)!!.months)
        assertNull(MoneyInsights.goalPlan(188500, listOf(-1000), today))
    }
}

class ChartScaleTest {
    @Test fun capsOneHugeDay() {
        // 1 Oct loan 3,500 vs ordinary days: the scale follows the ordinary days.
        assertEquals(62500, ChartScale.capped(listOf(350000, 50000, 4173, 3750, 1300)))
        assertEquals(5000, ChartScale.capped(listOf(5000, 4000, 1000)))
        assertEquals(1, ChartScale.capped(listOf(0, 0)))
        assertEquals(800, ChartScale.capped(listOf(800)))
    }

    // ---- "last expense on Saturday" and other single-entry questions ----

    @Test fun entryQuestions() {
        val tue = java.time.LocalDate.of(2026, 10, 20)
        val sat = java.time.LocalDate.of(2026, 10, 17)
        fun q(s: String, ctx: Question? = null) = (SmartInput.parse(s, tue, java.time.LocalTime.NOON, ctx).let { it as? SmartResult.Ask ?: error("$s -> $it") }).question
        assertEquals(Question.Entries(sat, sat, "on Sat 17 Oct", Question.Pick.LAST), q("what is the last expense on Saturday"))
        assertEquals(Question.Entries(sat, sat, "on Sat 17 Oct", Question.Pick.ALL), q("how much did I spend on Saturday?"))
        assertEquals(Question.Entries(sat, sat, "on Sat 17 Oct", Question.Pick.ALL), q("what did I spend on 17 Oct"))
        assertEquals(Question.Entries(sat, sat, "on Sat 17 Oct", Question.Pick.ALL), q("expenses on oct 17th?"))
        val big = q("biggest expense this month") as Question.Entries
        assertEquals(Question.Pick.BIGGEST, big.pick); assertEquals(tue.withDayOfMonth(1), big.from)
        assertEquals(Question.Pick.LAST, (q("last expense") as Question.Entries).pick)
        assertEquals(Question.Pick.LAST, (q("what was my last payment?") as Question.Entries).pick)
        val prevTue = q("what did I spend last tuesday") as Question.Entries
        assertEquals(tue.minusWeeks(1), prevTue.from); assertEquals(Question.Pick.ALL, prevTue.pick)
        assertEquals(Question.Entries(tue.minusDays(2), tue.minusDays(2), "on Sun 18 Oct", Question.Pick.ALL), q("expenses day before yesterday?"))
        val food = q("last food expense on saturday") as Question.Entries
        assertEquals(Question.Pick.LAST, food.pick)
        val fri = java.time.LocalDate.of(2026, 10, 16)
        assertEquals(Question.Entries(fri, fri, "on Fri 16 Oct", Question.Pick.LAST), q("and friday?", Question.Entries(sat, sat, "on Sat 17 Oct", Question.Pick.LAST)))
        // Totals and tasks keep working as before.
        assertEquals(Question.Spent(AskPeriod.YESTERDAY, null), q("how much did I spend yesterday"))
        assertEquals(Question.Spent(AskPeriod.LAST_MONTH, null), q("how much did I spend last month"))
        assertTrue(q("what are my tasks on saturday") is Question.Tasks)
        SmartInput.parse("paid 30 for lunch on saturday", tue, java.time.LocalTime.NOON).let { assertEquals(sat, (it as SmartResult.AddMoney).day) }
        assertEquals(sat, (SmartInput.parse("lunch 30 on saturday", tue, java.time.LocalTime.NOON) as SmartResult.AddMoney).day)
        assertTrue(SmartInput.parse("call bank on saturday", tue, java.time.LocalTime.NOON) is SmartResult.AddTask)
        assertEquals(sat.plusWeeks(1), (SmartInput.parse("pay rent 3000 on saturday at 10am", tue, java.time.LocalTime.NOON) as SmartResult.AddTask).day)
    }

    // ---- Repeat on chosen days / dates ----

    @Test fun repeatOnChosenDaysAndDates() {
        val mon = LocalDate.of(2026, 10, 26)
        val monFri = RepeatRule.parse("DAYS:1,5")
        assertEquals("DAYS:1,5", monFri.encode())
        assertEquals("Every Mon, Fri", monFri.label)
        assertEquals(
            listOf(mon, LocalDate.of(2026, 10, 30), LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 6)),
            monFri.upcoming(mon, 4),
        )
        // Ticked on Monday → Friday; ticked late on Wednesday → Friday too.
        assertEquals(LocalDate.of(2026, 10, 30), monFri.nextAfter(mon, mon))
        assertEquals(LocalDate.of(2026, 10, 30), monFri.nextAfter(mon, LocalDate.of(2026, 10, 28)))
        // Set on a Wednesday: starts on the next chosen day.
        assertEquals(LocalDate.of(2026, 10, 30), monFri.firstOnOrAfter(LocalDate.of(2026, 10, 28)))

        val d2026 = RepeatRule.parse("DATES:20,26")
        assertEquals("Every month on the 20th, 26th", d2026.label)
        assertEquals(
            listOf(mon, LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 20)),
            d2026.upcoming(mon, 4),
        )
        // The 31st falls on the last day of shorter months, then back to the 31st.
        val eom = RepeatRule.parse("DATES:31")
        assertEquals(LocalDate.of(2026, 11, 30), eom.nextAfter(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 10, 31)))
        assertEquals(LocalDate.of(2026, 12, 31), eom.nextAfter(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 30)))
        assertEquals(LocalDate.of(2027, 2, 28), eom.nextAfter(LocalDate.of(2026, 10, 31), LocalDate.of(2027, 1, 31)))

        // Old rules still read the same; nonsense reads as "Never".
        assertEquals(RepeatRule(Repeat.WEEKLY), RepeatRule.parse("WEEKLY"))
        assertEquals("WEEKLY", RepeatRule.parse("WEEKLY").encode())
        assertFalse(RepeatRule.parse("DAYS:").repeats)
        assertFalse(RepeatRule.parse("rubbish").repeats)
        assertEquals("1st 2nd 3rd 4th 11th 12th 13th 21st 22nd 31st",
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 31).joinToString(" ") { RepeatRule.ordinal(it) })
    }

    @Test fun repeatTipsUseTheTaskDate() {
        val l = Locale.ENGLISH
        val sun = LocalDate.of(2026, 11, 29)
        assertEquals("Shows once, on Sun 29 Nov — ticking it off finishes it.", RepeatText.never(sun, l))
        assertEquals("Every day from Sun 29 Nov. Tick it off and it moves to Mon 30 Nov.", RepeatText.daily(sun, l))
        assertEquals("Every Sunday from 29 Nov. Tick more days to add them — e.g. Wed & Sun.", RepeatText.weekly(sun, l))
        assertEquals(
            "On the 29th every month, from 29 Nov. Tick more dates to add them — e.g. 15th & 29th. In shorter months it falls on the last day.",
            RepeatText.monthly(sun, l),
        )
        assertEquals("Every year on 29 Nov — next one 29 Nov 2027. Good for birthdays and renewals.", RepeatText.yearly(sun, l))
        // Early in the month the second example date is two weeks later.
        assertEquals("5th & 19th", RepeatText.monthlyExample(LocalDate.of(2026, 12, 5)))
        assertEquals("Mon & Thu", RepeatText.weeklyExample(LocalDate.of(2026, 10, 26), l))
    }

    @Test fun repeatingTaskLaterDates() {
        val tue = LocalDate.of(2026, 10, 27)
        val weekly = RepeatRule(Repeat.WEEKLY)
        // A weekly task due tomorrow (Tue 27 Oct) also falls on 3, 10, 17, 24 Nov.
        assertEquals(
            listOf(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 17), LocalDate.of(2026, 11, 24)),
            weekly.laterIn(tue, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
        )
        // The due day itself is never a copy; a window before the due day is empty.
        assertEquals(emptyList<LocalDate>(), weekly.laterIn(tue, LocalDate.of(2026, 10, 1), tue))
        assertEquals(listOf(LocalDate.of(2026, 11, 10)), weekly.laterIn(tue, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 10)))
        assertEquals(emptyList<LocalDate>(), RepeatRule().laterIn(tue, tue, tue.plusDays(30)))
        assertTrue(RepeatRule(Repeat.DAILY).isFrequent)
        assertTrue(RepeatRule.parse("DAYS:1,2,3,4,5").isFrequent)
        assertFalse(RepeatRule.parse("DAYS:1,5").isFrequent)
        assertFalse(weekly.isFrequent)
    }

    @Test fun countdownPills() {
        val z = java.time.ZoneOffset.UTC
        fun at(d: Int, h: Int, m: Int) = java.time.LocalDateTime.of(2026, 10, d, h, m).toInstant(z).toEpochMilli()
        val now = at(27, 9, 46)
        val today = LocalDate.of(2026, 10, 27).toEpochDay()
        fun c(remind: Long?, day: Long? = today, done: Boolean = false) = Countdown.of(remind, day, done, now, z)
        assertEquals("in 14 min", c(at(27, 10, 0))!!.text)
        assertEquals("in 1 h 14 min", c(at(27, 11, 0))!!.text)
        assertEquals("in 2 h", c(at(27, 11, 46))!!.text)
        assertEquals("in 6 h", c(at(27, 15, 50))!!.text)
        assertEquals("in 23 h", c(at(28, 9, 0), today + 1)!!.text)
        assertEquals("tomorrow", c(at(28, 22, 0), today + 1)!!.text)
        assertEquals("in 3 days", c(at(30, 9, 0), today + 3)!!.text)
        // No time set: days only.
        assertEquals("tomorrow", c(null, today + 1)!!.text)
        assertEquals("in 4 days", c(null, today + 4)!!.text)
        assertNull(c(null, today))
        // Past, done: nothing.
        assertNull(c(at(27, 9, 0)))
        assertNull(c(at(27, 10, 0), done = true))
        // Last hour: the card fills; last 10 minutes: "soon".
        val next = c(at(27, 10, 0))!!
        assertTrue(next.fill!! > 0.7f && next.fill!! < 0.8f)
        assertFalse(next.soon)
        assertTrue(c(at(27, 9, 52))!!.soon)
        assertNull(c(at(27, 11, 0))!!.fill)
    }

    @Test fun missedLabels() {
        val z = java.time.ZoneOffset.UTC
        fun at(d: Int, h: Int, m: Int) = java.time.LocalDateTime.of(2026, 10, d, h, m).toInstant(z).toEpochMilli()
        val now = at(27, 15, 34)
        val today = LocalDate.of(2026, 10, 27).toEpochDay()
        assertEquals("34 min ago", Countdown.late(at(27, 15, 0), today, false, now, z)!!.text)
        assertEquals("4 h ago", Countdown.late(at(27, 11, 0), today, false, now, z)!!.text)
        assertEquals("yesterday", Countdown.late(null, today - 1, false, now, z)!!.text)
        assertEquals("3 days ago", Countdown.late(at(24, 9, 0), today - 3, false, now, z)!!.text)
        assertNull(Countdown.late(at(27, 16, 0), today, false, now, z))
        assertNull(Countdown.late(null, today, false, now, z))
        assertNull(Countdown.late(at(27, 11, 0), today, true, now, z))
    }

    @Test fun upNextAndPillAgree() {
        val z = java.time.ZoneOffset.UTC
        val three = java.time.LocalDateTime.of(2026, 10, 27, 15, 0).toInstant(z).toEpochMilli()
        val now = three - 80_000 // 1 min 20 s before 3:00 pm
        val pill = Countdown.of(three, LocalDate.of(2026, 10, 27).toEpochDay(), false, now, z)!!.text
        assertEquals("in 2 min", pill)
        assertEquals(pill, Countdown.until(three, now, z))
        assertEquals("now", Countdown.until(three, three, z))
    }

    @Test fun doneInfoLabels() {
        val z = java.time.ZoneOffset.UTC
        val l = Locale.ENGLISH
        fun at(d: Int, h: Int, m: Int) = java.time.LocalDateTime.of(2026, 10, d, h, m).toInstant(z).toEpochMilli()
        val now = at(27, 15, 47)
        // Added 24 Oct, due 26 Oct (no time), done today 2:41 pm.
        val a = DoneInfo.of(at(24, 10, 0), at(27, 14, 41), null, LocalDate.of(2026, 10, 26).toEpochDay(), now, z, l)
        assertEquals("Done 2:41 pm", a.done)
        assertEquals("Added 24 Oct", a.added)
        assertEquals("Took 3 days 4 h", a.took)
        assertEquals("1 day late", a.late)
        // Reminder 10:00, done 10:05 the same day it was added at 8:00.
        val b = DoneInfo.of(at(27, 8, 0), at(27, 10, 5), at(27, 10, 0), LocalDate.of(2026, 10, 27).toEpochDay(), now, z, l)
        assertEquals("Took 2 h 5 min", b.took)
        assertEquals("On time", b.late)
        assertTrue(b.onTime)
        assertEquals("Added today", b.added)
        // Reminder 9:00, done 11:30: 2 h late; done yesterday shows the day.
        val c = DoneInfo.of(at(26, 8, 0), at(26, 11, 30), at(26, 9, 0), null, now, z, l)
        assertEquals("Done yesterday, 11:30 am", c.done)
        assertEquals("2 h late", c.late)
        // Done before this version: no time known.
        val d = DoneInfo.of(at(20, 9, 0), null, null, null, now, z, l)
        assertEquals("Done", d.done)
        assertNull(d.took)
        assertNull(d.late)
    }
}
