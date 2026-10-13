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
        assertEquals(8, Categories.expense.size)
        assertEquals(5, Categories.income.size)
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
