package cc.limy.plan.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

val WEEKDAYS_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
val WEEKDAYS_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")

fun weekStartOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun weekDays(start: LocalDate): List<LocalDate> = (0..6).map { start.plusDays(it.toLong()) }

fun monthCells(year: Int, month: Int): List<LocalDate> {
    val first = LocalDate.of(year, month, 1)
    val start = weekStartOf(first)
    val offset = java.time.temporal.ChronoUnit.DAYS.between(start, first).toInt()
    val needed = offset + YearMonth.of(year, month).lengthOfMonth()
    val weeks = (needed + 6) / 7
    return (0 until weeks * 7).map { start.plusDays(it.toLong()) }
}

fun monthName(month: Int): String = "${month}月"

fun weekdayCn(date: LocalDate): String = WEEKDAYS_CN[date.dayOfWeek.value - 1]

fun weekRangeLabel(start: LocalDate): String {
    val end = start.plusDays(6)
    return "${start.monthValue}月${start.dayOfMonth}日 – ${end.monthValue}月${end.dayOfMonth}日"
}

fun yearMonthTitle(year: Int, month: Int): String = "$year 年 $month 月"

fun relativeLabel(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        today.minusDays(1) -> "昨天"
        else -> if (date.year == today.year) "${date.monthValue}月${date.dayOfMonth}日"
        else "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
    }
}

fun isoWeekNumber(date: LocalDate): Int {
    val weekFields = java.time.temporal.WeekFields.ISO
    return date.get(weekFields.weekOfWeekBasedYear())
}

fun monthOfYearOptions(year: Int): List<YearMonth> = (1..12).map { YearMonth.of(year, it) }
