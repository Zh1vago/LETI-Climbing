package ru.leti.climbing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS

@Composable
internal fun SettingsScreen(
    semester: Semester?, theme: AppTheme, busy: Boolean, model: ClimbingViewModel, onSaved: () -> Unit = {},
) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::exportTo)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::inspectImport)
    }
    var name by rememberSaveable(semester) { mutableStateOf(semester?.name ?: "") }
    var startDay by rememberSaveable(semester) { mutableStateOf(semester?.start?.toEpochDay()) }
    var endDay by rememberSaveable(semester) { mutableStateOf(semester?.end?.toEpochDay()) }
    var target by rememberSaveable(semester) { mutableStateOf((semester?.target ?: 4).toString()) }
    var weeks by rememberSaveable(semester) { mutableStateOf((semester?.weeks ?: 2).toString()) }
    var reminders by rememberSaveable(semester) { mutableStateOf(semester?.reminders ?: false) }
    var selecting by rememberSaveable { mutableStateOf<String?>(null) }
    val start = startDay?.let(LocalDate::ofEpochDay)
    val end = endDay?.let(LocalDate::ofEpochDay)
    val parsedTarget = target.toIntOrNull()
    val parsedWeeks = weeks.toIntOrNull()
    val targetValid = parsedTarget != null && parsedTarget in 1..MAX_TARGET
    val weeksValid = parsedWeeks != null && parsedWeeks in 1..MAX_PERIOD_WEEKS
    val dateError = start != null && end != null && DAYS.between(start, end) !in 0 until MAX_SEMESTER_DAYS
    val valid = name.isNotBlank() && start != null && end != null && !dateError &&
        targetValid && weeksValid

    Page {
        item {
            if (semester == null) PageTitle("Скалолазание ЛЭТИ", "Укажите даты первой учебной недели и окончания семестра.")
            else PageTitle("Настройки", "Семестр, оформление и резервные копии")
        }
        item {
            Panel {
                Text("Семестр", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    name, { name = it.take(80) }, label = { Text("Название семестра") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                DateButton("Начало первой учебной недели", start) { selecting = "start" }
                DateButton("Окончание семестра", end) { selecting = "end" }
                if (dateError) Text(
                    "Окончание должно быть не раньше начала. Максимум — $MAX_SEMESTER_DAYS дней.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    target, { target = it.filter(Char::isDigit).take(3) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Минимум посещений за период") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = target.isNotEmpty() && !targetValid,
                    supportingText = { Text("От 1 до $MAX_TARGET") },
                )
                OutlinedTextField(
                    weeks, { weeks = it.filter(Char::isDigit).take(2) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Продолжительность периода, недели") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = weeks.isNotEmpty() && !weeksValid,
                    supportingText = { Text("От 1 до $MAX_PERIOD_WEEKS") },
                )
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = reminders, role = Role.Switch, onValueChange = { reminders = it },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Напоминания", style = MaterialTheme.typography.titleMedium)
                        Text("За 5 и 2 дня до конца и после завершения при недоборе.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = reminders, onCheckedChange = null)
                }
                if (semester != null) {
                    Text("При изменении дат посещения сохраняются, а периоды пересчитываются.", style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    enabled = valid && !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        model.saveSemester(Semester(name.trim(), checkNotNull(start), checkNotNull(end), checkNotNull(parsedTarget), checkNotNull(parsedWeeks), reminders))
                        if (reminders && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        onSaved()
                    },
                ) { Text(if (semester == null) "Начать учёт" else "Сохранить настройки") }
            }
        }
        item {
            Panel {
                Text("Оформление", style = MaterialTheme.typography.titleLarge)
                val labels = listOf("Система", "Светлая", "Тёмная")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    AppTheme.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = theme == option, onClick = { model.setTheme(option) }, enabled = !busy,
                            shape = SegmentedButtonDefaults.itemShape(index, AppTheme.entries.size),
                        ) { Text(labels[index]) }
                    }
                }
            }
        }
        item {
            Panel {
                Text("Резервная копия", style = MaterialTheme.typography.titleLarge)
                Text("JSON содержит даты посещений и настройки семестра.", style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(), enabled = !busy,
                    onClick = { exporter.launch("leti-climbing-${LocalDate.now()}.json") },
                ) { Text("Сохранить JSON") }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(), enabled = !busy,
                    onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                ) { Text("Восстановить из JSON") }
            }
        }
    }
    selecting?.let { field ->
        PickDate(
            initial = if (field == "start") start else end ?: start,
            onDismiss = { selecting = null },
            onSelected = {
                if (field == "start") startDay = it.toEpochDay() else endDay = it.toEpochDay()
                selecting = null
            },
        )
    }
}

@Composable
private fun DateButton(label: String, date: LocalDate?, click: () -> Unit) {
    OutlinedButton(onClick = click, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Icon(Icons.Default.DateRange, null)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(date?.format(FullDate) ?: "Выбрать дату", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDate(
    initial: LocalDate?, maxDate: LocalDate? = null, onDismiss: () -> Unit, onSelected: (LocalDate) -> Unit,
) {
    val selectable = remember(maxDate) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                maxDate == null || utcTimeMillis <= maxDate.toEpochDay() * MILLIS_PER_DAY
        }
    }
    val initialChoice = initial?.takeIf { maxDate == null || it <= maxDate }
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = initialChoice?.toEpochDay()?.times(MILLIS_PER_DAY),
        initialDisplayedMonthMillis = (initialChoice ?: maxDate ?: LocalDate.now()).toEpochDay() * MILLIS_PER_DAY,
        yearRange = 1900..2200,
        selectableDates = selectable,
    )
    val selected = picker.selectedDateMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = selected != null && (maxDate == null || selected <= maxDate),
                onClick = { selected?.let(onSelected) },
            ) { Text("Выбрать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    ) {
        DatePicker(
            state = picker,
            title = { Text("Выберите дату", Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            headline = {
                Text(
                    selected?.format(FullDate) ?: "Дата не выбрана",
                    Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
        )
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
