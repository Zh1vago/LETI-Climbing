package ru.leti.climbing

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Light = lightColorScheme(
    primary = Color(0xFF2D624C), onPrimary = Color.White, primaryContainer = Color(0xFFC9EAD2),
    onPrimaryContainer = Color(0xFF123826), secondaryContainer = Color(0xFFE2E8CE),
    onSecondaryContainer = Color(0xFF303E24), surface = Color(0xFFF7F8F0),
    surfaceContainer = Color(0xFFEBEFE2), surfaceContainerLow = Color(0xFFF0F3E9),
    onSurface = Color(0xFF1B241D), onSurfaceVariant = Color(0xFF49574D), outlineVariant = Color(0xFFC4D0C2),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFA8D6BB), onPrimary = Color(0xFF153828), primaryContainer = Color(0xFF234D37),
    onPrimaryContainer = Color(0xFFCCEDD7), secondaryContainer = Color(0xFF36442C),
    onSecondaryContainer = Color(0xFFE0ECCF), surface = Color(0xFF141B15),
    surfaceContainer = Color(0xFF202A22), surfaceContainerLow = Color(0xFF1A231C),
    onSurface = Color(0xFFE3EDE2), onSurfaceVariant = Color(0xFFB7C7BA), outlineVariant = Color(0xFF424F43),
)
private val Forest = Color(0xFF18382E)
private val Lime = Color(0xFFDCF496)
private val Russian = Locale.forLanguageTag("ru-RU")
internal val FullDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Russian)
private val ShortDate = DateTimeFormatter.ofPattern("d MMM", Russian)

private enum class Destination(val label: String, val icon: ImageVector) {
    HOME("Главная", Icons.Default.Home),
    CALENDAR("Календарь", Icons.Default.DateRange),
    HISTORY("История", Icons.AutoMirrored.Filled.List),
    STATS("Статистика", Icons.Default.Info),
    SETTINGS("Настройки", Icons.Default.Settings),
}

@Composable
fun ClimbingScreen(model: ClimbingViewModel) {
    val data by model.data.collectAsStateWithLifecycle()
    val theme by model.theme.collectAsStateWithLifecycle()
    val dark = if (theme == AppTheme.SYSTEM) isSystemInDarkTheme() else theme == AppTheme.DARK
    val window = LocalActivity.current?.window
    SideEffect {
        window?.let {
            val bars = WindowCompat.getInsetsController(it, it.decorView)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
            if (Build.VERSION.SDK_INT >= 29) it.isNavigationBarContrastEnforced = false
        }
    }
    val busy by model.busy.collectAsStateWithLifecycle()
    val duplicate by model.duplicate.collectAsStateWithLifecycle()
    val importPreview by model.importPreview.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var route by rememberSaveable { mutableStateOf(Destination.HOME) }
    var editDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(model) { model.notifications.collect { snackbar.showSnackbar(it) } }
    BackHandler(enabled = data?.semester != null && route != Destination.HOME) { route = Destination.HOME }

    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (data?.semester != null) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Destination.entries.forEach { item ->
                            NavigationBarItem(
                                selected = route == item, onClick = { route = item },
                                icon = { Icon(item.icon, null) },
                                label = { Text(item.label, fontSize = 10.sp, maxLines = 1) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            val state = data
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                when {
                    state == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    state.semester == null -> SettingsScreen(
                        null, theme, busy, model, onSaved = { route = Destination.HOME },
                    )
                    else -> {
                        val semester = state.semester
                        val periods = remember(semester, state.visits, state.today) {
                            calculatePeriods(semester, state.visits.map { it.date }, state.today)
                        }
                        key(route) {
                            when (route) {
                                Destination.HOME -> HomeScreen(state, periods, busy, model::markToday) {
                                    route = Destination.HISTORY
                                }
                                Destination.CALENDAR -> CalendarScreen(periods, state.visits, state.today, dark)
                                Destination.HISTORY -> HistoryScreen(
                                    state, busy,
                                    onAdd = { editId = null; editDay = state.today.toEpochDay() },
                                    onEdit = { editId = it.id; editDay = it.day },
                                    onDelete = { deleteId = it.id },
                                )
                                Destination.STATS -> StatsScreen(periods, state.today, dark)
                                Destination.SETTINGS -> SettingsScreen(semester, theme, busy, model)
                            }
                        }
                    }
                }
            }
        }
        val state = data
        editDay?.let { epochDay ->
            if (state != null) {
                PickDate(
                    initial = LocalDate.ofEpochDay(epochDay), maxDate = state.today,
                    onDismiss = { editDay = null },
                    onSelected = { day ->
                        val id = editId
                        editDay = null
                        if (id == null || day.toEpochDay() != epochDay) model.saveVisit(VisitChange(id, day))
                    },
                )
            }
        }
        state?.visits?.firstOrNull { it.id == deleteId }?.let { visit ->
            Confirm(
                "Удалить посещение?", "${visit.date.format(FullDate)}. Норматив и запас будут пересчитаны.",
                "Удалить", busy, { deleteId = null },
            ) {
                model.deleteVisit(visit)
                deleteId = null
            }
        }
        duplicate?.let { change ->
            Confirm(
                "На эту дату уже есть посещение",
                "${change.date.format(FullDate)}. Подтвердите отдельное занятие в тот же день.",
                if (change.id == null) "Добавить ещё" else "Изменить дату",
                busy, { model.duplicate.value = null },
                { model.saveVisit(change, allowDuplicate = true) },
            )
        }
        importPreview?.let { backup ->
            Confirm(
                "Восстановить резервную копию?",
                "Записей в файле: ${backup.dates.size}. Текущая история и настройки семестра будут заменены.",
                "Восстановить", busy, { model.importPreview.value = null },
                { model.restore(backup) },
            )
        }
    }
}

@Composable
internal fun Page(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
internal fun PageTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun ValueRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HomeScreen(
    state: ScreenData, periods: List<AttendancePeriod>, busy: Boolean, onMark: () -> Unit, onHistory: () -> Unit,
) {
    val semester = checkNotNull(state.semester)
    val current = periods.firstOrNull { state.today in it.start..it.end }
    val inSemester = state.today in semester.start..semester.end
    Page {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(42.dp).background(Forest, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center,
                ) { Mountain(Modifier.size(27.dp), Lime) }
                Column {
                    Text("Скалолазание ЛЭТИ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(semester.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(30.dp), color = Forest, contentColor = Color.White) {
                Box(Modifier.fillMaxWidth()) {
                    Mountain(Modifier.align(Alignment.TopEnd).padding(18.dp).size(115.dp), Color(0xFF254B3C))
                    Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (current != null) {
                            Text("Учебная неделя ${semester.weekFor(state.today)}", color = Lime)
                            Text(current.weekLabel, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            val startFormat = if (current.start.year == current.end.year) ShortDate else FullDate
                            Text("${current.start.format(startFormat)} — ${current.end.format(FullDate)}")
                            val fraction = (current.available.toFloat() / current.target).coerceAtMost(1f)
                            val progress by animateFloatAsState(fraction, label = "Посещаемость")
                            Text("Прогресс периода", style = MaterialTheme.typography.labelLarge, color = Lime)
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${current.actual + current.used} / ${current.target}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                                Text("${(fraction * 100).toInt()}%", Modifier.padding(bottom = 5.dp), color = Lime)
                            }
                            LinearProgressIndicator(
                                progress = { progress }, modifier = Modifier.fillMaxWidth().height(9.dp),
                                color = Lime, trackColor = Color(0xFF456456),
                            )
                            Text(
                                if (current.met) "Норматив выполнен" else "Осталось посещений: ${current.missing}",
                                fontWeight = FontWeight.Medium, color = Lime,
                            )
                        } else {
                            Text(
                                if (state.today < semester.start) "Семестр ещё не начался" else "Семестр завершён",
                                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                            )
                            Text("${semester.start.format(FullDate)} — ${semester.end.format(FullDate)}")
                        }
                    }
                }
            }
        }
        if (current != null) {
            item {
                Panel {
                    ValueRow("Фактические посещения", "${current.actual} / ${current.target}")
                    ValueRow("Перенесено из прошлых периодов", current.incoming.toString())
                    ValueRow("Использовано из запаса", current.used.toString())
                    val reserveLabel = if (current.end == semester.end) "Остаток к концу семестра" else "Перейдёт дальше"
                    ValueRow(reserveLabel, current.outgoing.toString())
                    ValueRow("Дней до конца, включая сегодня", (current.end.toEpochDay() - state.today.toEpochDay() + 1).toString())
                }
            }
        }
        item {
            Button(
                onClick = onMark, enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Отметить посещение", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (!inSemester) item {
            Text("Сегодняшняя запись сохранится в истории вне текущего семестра.", style = MaterialTheme.typography.bodyMedium)
        }
        val recent = state.visits.firstOrNull()
        if (recent != null) item {
            TextButton(onClick = onHistory) { Text("Последняя запись · ${recent.date.format(FullDate)}") }
        }
    }
}

@Composable
private fun Mountain(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(0f, size.height * .83f)
            lineTo(size.width * .32f, size.height * .26f)
            lineTo(size.width * .49f, size.height * .54f)
            lineTo(size.width * .65f, size.height * .3f)
            lineTo(size.width, size.height * .83f)
            close()
        }
        drawPath(path, color)
        drawLine(Forest, Offset(size.width * .32f, size.height * .47f), Offset(size.width * .41f, size.height * .62f), 2.dp.toPx())
    }
}

@Composable
internal fun Confirm(
    title: String, text: String, action: String, busy: Boolean, dismiss: () -> Unit, confirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(title) }, text = { Text(text) },
        confirmButton = { Button(onClick = confirm, enabled = !busy) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Отмена") } },
    )
}
