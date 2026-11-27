package ru.leti.climbing

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val model by viewModels<ClimbingViewModel>()
    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.refreshDate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClimbingScreen(model) }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
        }
        ContextCompat.registerReceiver(this, clockReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        model.refreshDate()
    }

    override fun onDestroy() {
        unregisterReceiver(clockReceiver)
        super.onDestroy()
    }
}

data class ScreenData(val semester: Semester?, val visits: List<Visit>, val today: LocalDate)
data class VisitChange(val id: Long?, val date: LocalDate)

class ClimbingViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ClimbingApp
    private val repository = app.repository
    private val today = MutableStateFlow(LocalDate.now())
    val data: StateFlow<ScreenData?> = combine(repository.semesters, repository.visits, today, ::ScreenData)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val theme = app.theme.stateIn(viewModelScope, SharingStarted.Eagerly, AppTheme.SYSTEM)
    private val messages = Channel<String>(Channel.BUFFERED)
    val notifications = messages.receiveAsFlow()
    val busy = MutableStateFlow(false)
    val duplicate = MutableStateFlow<VisitChange?>(null)
    val importPreview = MutableStateFlow<Backup?>(null)

    init {
        viewModelScope.launch {
            repository.semesters.collect { updateReminderSchedule(app, it?.reminders == true) }
        }
    }

    fun refreshDate() { today.value = LocalDate.now() }

    fun saveSemester(semester: Semester) = perform("Не удалось сохранить настройки") {
        repository.saveSemester(semester)
        messages.send("Настройки семестра сохранены")
    }

    fun setTheme(theme: AppTheme) = perform("Не удалось сохранить тему") { app.setTheme(theme) }

    fun markToday() = saveVisit(VisitChange(null, LocalDate.now()))

    fun saveVisit(change: VisitChange, allowDuplicate: Boolean = false) {
        if (duplicate.value != null && !allowDuplicate) return
        perform("Не удалось сохранить посещение") {
            refreshDate()
            if (repository.saveVisit(change.id, change.date, allowDuplicate, today.value)) {
                duplicate.value = null
                messages.send(if (change.id == null) "Посещение записано" else "Дата посещения изменена")
            } else {
                duplicate.value = change
            }
        }
    }

    fun deleteVisit(visit: Visit) = perform("Не удалось удалить посещение") {
        repository.deleteVisit(visit.id)
        messages.send("Посещение удалено")
    }

    fun exportTo(uri: Uri) = perform("Не удалось сохранить резервную копию") {
        val snapshot = repository.snapshot()
        withContext(Dispatchers.IO) {
            val stream = checkNotNull(app.contentResolver.openOutputStream(uri, "wt"))
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(BackupJson.encode(snapshot)) }
        }
        messages.send("Резервная копия сохранена")
    }

    fun inspectImport(uri: Uri) = perform("Файл не удалось прочитать как резервную копию приложения") {
        importPreview.value = withContext(Dispatchers.IO) {
            val bytes = checkNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= BackupJson.MAX_BYTES)
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            BackupJson.decode(bytes.toString(Charsets.UTF_8))
        }
    }

    fun restore(backup: Backup) = perform("Не удалось восстановить данные") {
        repository.restore(backup)
        importPreview.value = null
        messages.send("Восстановлено записей: ${backup.dates.size}")
    }

    private fun perform(errorMessage: String, action: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                messages.send(errorMessage)
            } finally {
                busy.value = false
            }
        }
    }
}
