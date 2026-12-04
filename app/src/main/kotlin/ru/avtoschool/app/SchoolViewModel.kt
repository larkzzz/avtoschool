package ru.avtoschool.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.avtoschool.app.data.SchoolRepository
import ru.avtoschool.shared.Catalog
import ru.avtoschool.shared.Change
import ru.avtoschool.shared.Snapshot

internal enum class DataState(val label: String) {
    LOADING("Загрузка"), LOCAL("Локальная база Room")
}

internal data class SchoolState(
    val snapshot: Snapshot? = null,
    val mode: DataState = DataState.LOADING,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

internal class SchoolViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SchoolRepository(application)

    var state by mutableStateOf(SchoolState())
        private set

    init {
        launch {
            val snapshot = repository.loadOrInstallDemo()
            state = state.copy(snapshot = snapshot, mode = DataState.LOCAL)
        }
    }

    fun save(catalog: Catalog, change: Change, success: () -> Unit) = launch {
        val snapshot = repository.save(catalog, change)
        state = state.copy(snapshot = snapshot, message = "Запись сохранена в локальной базе.")
        success()
    }

    fun clearNotices() {
        state = state.copy(message = null, error = null)
    }

    private fun launch(work: suspend () -> Unit) {
        if (state.busy) return
        state = state.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            try {
                work()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val detail = if (error is IllegalArgumentException) error.message else null
                state = state.copy(error = detail ?: "Не удалось обработать данные в локальной базе. Повторите попытку.")
            } finally {
                state = state.copy(busy = false)
            }
        }
    }
}
