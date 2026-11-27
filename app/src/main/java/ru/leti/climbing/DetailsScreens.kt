package ru.leti.climbing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val LocaleRu = Locale.forLanguageTag("ru-RU")

private val PeriodStatus.label get() = when (this) {
    PeriodStatus.MET -> "Выполнен"
    PeriodStatus.MISSED -> "Не выполнен"
    PeriodStatus.ACTIVE -> "В процессе"
    PeriodStatus.FUTURE -> "Предстоит"
}

private fun PeriodStatus.ink(dark: Boolean) = when (this) {
    PeriodStatus.MET -> if (dark) Color(0xFFA5E5B1) else Color(0xFF245831)
    PeriodStatus.MISSED -> if (dark) Color(0xFFFFB4AE) else Color(0xFF922F2D)
    PeriodStatus.ACTIVE -> if (dark) Color(0xFFF5D17C) else Color(0xFF6A4B00)
    PeriodStatus.FUTURE -> if (dark) Color(0xFFC3CCC0) else Color(0xFF4C574B)
}

private fun PeriodStatus.tint(dark: Boolean) = when (this) {
    PeriodStatus.MET -> if (dark) Color(0xFF20432B) else Color(0xFFDCEEDD)
    PeriodStatus.MISSED -> if (dark) Color(0xFF502927) else Color(0xFFFAE1DD)
    PeriodStatus.ACTIVE -> if (dark) Color(0xFF473818) else Color(0xFFF8EDC8)
    PeriodStatus.FUTURE -> if (dark) Color(0xFF303B31) else Color(0xFFE4EAE0)
}

@Composable
private fun StatusChip(status: PeriodStatus, dark: Boolean) {
    Surface(color = status.tint(dark), contentColor = status.ink(dark), shape = RoundedCornerShape(50)) {
        Text(status.label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PeriodTitle(period: AttendancePeriod, dark: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StatusChip(period.status, dark)
        Text(period.weekLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "${period.start.format(FullDate)} — ${period.end.format(FullDate)}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun CalendarScreen(periods: List<AttendancePeriod>, visits: List<Visit>, today: LocalDate, dark: Boolean) {
    val days = remember(visits, today) { visits.map { it.date }.filter { it <= today }.groupingBy { it }.eachCount() }
    Page {
        item { PageTitle("Календарь", "Посещения и запас по учебным периодам") }
        items(periods, key = { it.start.toEpochDay() }) { period ->
            var expanded by rememberSaveable { mutableStateOf(today in period.start..period.end) }
            Panel {
                PeriodTitle(period, dark)
                HorizontalDivider()
                ValueRow("Фактические посещения", period.actual.toString())
                ValueRow("Использовано из запаса", if (period.future) "—" else period.used.toString())
                ValueRow("Остаток запаса", if (period.future) "—" else period.outgoing.toString())
                if (!period.future && period.missing > 0) {
                    ValueRow(if (period.status == PeriodStatus.MISSED) "Не хватило" else "Ещё нужно", period.missing.toString())
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Скрыть дни" else "Показать дни")
                }
                AnimatedVisibility(expanded) { DayGrid(period, days, today) }
            }
        }
    }
}

@Composable
private fun DayGrid(period: AttendancePeriod, visits: Map<LocalDate, Int>, today: LocalDate) {
    val count = (period.end.toEpochDay() - period.start.toEpochDay() + 1).toInt()
    val offset = period.start.dayOfWeek.value - 1
    val dates = List(offset + count) { index -> if (index < offset) null else period.start.plusDays((index - offset).toLong()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            java.time.DayOfWeek.values().forEach { weekday ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(weekday.getDisplayName(TextStyle.SHORT, LocaleRu), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        dates.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(7) { index ->
                    val date = week.getOrNull(index)
                    val visitsOnDay = visits[date] ?: 0
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (date != null) {
                            val label = "${date.format(FullDate)}, посещений: $visitsOnDay"
                            val background = when {
                                visitsOnDay > 0 -> MaterialTheme.colorScheme.primaryContainer
                                date == today -> MaterialTheme.colorScheme.secondaryContainer
                                else -> Color.Transparent
                            }
                            Column(
                                Modifier.fillMaxWidth().heightIn(min = 38.dp)
                                    .background(background, RoundedCornerShape(9.dp))
                                    .semantics(mergeDescendants = true) { contentDescription = label },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodySmall)
                                if (visitsOnDay > 0) Text("×$visitsOnDay", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryScreen(
    data: ScreenData, busy: Boolean, onAdd: () -> Unit, onEdit: (Visit) -> Unit, onDelete: (Visit) -> Unit,
) {
    val semester = checkNotNull(data.semester)
    Page {
        item { PageTitle("История", "Записей: ${data.visits.size}") }
        item {
            FilledTonalButton(onClick = onAdd, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 51.dp)) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Добавить за другую дату")
            }
        }
        if (data.visits.isEmpty()) item { Panel { Text("Здесь появятся отмеченные занятия.") } }
        items(data.visits, key = { it.id }) { visit ->
            val period = semester.periodFor(visit.date)
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(visit.date.format(FullDate), style = MaterialTheme.typography.titleMedium)
                        val label = period?.let { "Период $it · учебная неделя ${semester.weekFor(visit.date)}" }
                            ?: "Вне текущего семестра"
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (visit.date > data.today) Text("Дата позже сегодняшней", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onEdit(visit) }, enabled = !busy) { Icon(Icons.Default.Edit, "Изменить дату") }
                    IconButton(onClick = { onDelete(visit) }, enabled = !busy) { Icon(Icons.Default.Delete, "Удалить посещение") }
                }
            }
        }
    }
}

@Composable
internal fun StatsScreen(periods: List<AttendancePeriod>, today: LocalDate, dark: Boolean) {
    val stats = remember(periods, today) { AttendanceStats(periods, today) }
    val largest = maxOf(periods.maxOf { it.target }, periods.maxOf { it.actual + it.used })
    val actualColor = if (dark) Color(0xFF559273) else Color(0xFF30664B)
    val reserveColor = if (dark) Color(0xFFA8D6BB) else Color(0xFF9AC8AA)
    Page {
        item { PageTitle("Статистика", "Результаты за текущий семестр") }
        item {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text("Всего фактических посещений", style = MaterialTheme.typography.titleMedium)
                    Text(stats.total.toString(), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Panel {
                ValueRow("Норматив выполнен", stats.met.toString())
                ValueRow("Завершились с недобором", stats.missed.toString())
                ValueRow("Ещё не завершились", stats.unfinished.toString())
                ValueRow("Выполнение среди завершённых", stats.completionPercent?.let { "$it%" } ?: "—")
                ValueRow("Среднее за начавшийся период", stats.average?.let { String.format(LocaleRu, "%.1f", it) } ?: "—")
                ValueRow("Самый активный", stats.mostActive?.weekLabel ?: "—")
            }
        }
        item { Text("Посещения по периодам", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
        item {
            Text(
                "Тёмный сегмент — занятия, светлый — запас. Отметка показывает норматив.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        items(periods, key = { it.number }) { period ->
            Panel {
                StatusChip(period.status, dark)
                ValueRow(period.weekLabel, "${period.actual} + ${period.used}")
                val ratio by androidx.compose.animation.core.animateFloatAsState(
                    (period.actual + period.used).toFloat() / largest, label = "Посещения периода",
                )
                BoxWithConstraints(Modifier.fillMaxWidth().height(12.dp).background(period.status.tint(dark), RoundedCornerShape(6.dp))) {
                    if (ratio > 0f) {
                        val actualPart = period.actual.toFloat() / (period.actual + period.used).coerceAtLeast(1)
                        Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(reserveColor, RoundedCornerShape(6.dp))) {
                            Box(Modifier.fillMaxWidth(actualPart).fillMaxHeight().background(actualColor, RoundedCornerShape(6.dp)))
                        }
                    }
                    Box(
                        Modifier.offset(x = (maxWidth * (period.target.toFloat() / largest) - 2.dp).coerceAtLeast(0.dp))
                            .width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface),
                    )
                }
            }
        }
    }
}
