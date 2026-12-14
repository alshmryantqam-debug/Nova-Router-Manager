package com.saifnet.routermanager.ui.alerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saifnet.routermanager.data.alerts.AlertSeverity
import com.saifnet.routermanager.data.alerts.NetworkHealthSnapshot
import com.saifnet.routermanager.data.alerts.RouterConnectionConfig
import com.saifnet.routermanager.data.alerts.SmartAlert
import com.saifnet.routermanager.data.api.MikroTikAlertsApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SmartAlertsUiState(
    val alerts: List<SmartAlert> = emptyList(),
    val dismissedIds: Set<String> = emptySet(),
    val health: NetworkHealthSnapshot = NetworkHealthSnapshot(),
    val selectedFilter: AlertSeverity? = null,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val isExecutingAction: Boolean = false,
    val liveWatchEnabled: Boolean = true,
    val lastUpdated: String = "--:--:--",
    val errorMessage: String? = null,
    val feedbackMessage: String? = null
) {
    val visibleAlerts: List<SmartAlert>
        get() = alerts.filter { alert ->
            if (alert.id in dismissedIds) return@filter false
            val matchesSeverity = selectedFilter == null || alert.severity == selectedFilter
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                alert.title.lowercase().contains(q) ||
                alert.subtitle.lowercase().contains(q) ||
                (alert.entityTag?.lowercase()?.contains(q) == true) ||
                alert.rawMessage.lowercase().contains(q)
            matchesSeverity && matchesQuery
        }

    val unreadCriticalCount: Int
        get() = alerts.count { it.id !in dismissedIds && it.severity == AlertSeverity.CRITICAL }
}

class SmartAlertsViewModel(
    private val api: MikroTikAlertsApi = MikroTikAlertsApi()
) : ViewModel() {

    private val _uiState = MutableStateFlow(SmartAlertsUiState())
    val uiState: StateFlow<SmartAlertsUiState> = _uiState.asStateFlow()

    private var currentConfig: RouterConnectionConfig? = null
    private var watchJob: Job? = null
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun attachRouter(config: RouterConnectionConfig) {
        currentConfig = config
        refreshNow()
        restartLiveWatchIfNeeded()
    }

    fun refreshNow() {
        val config = currentConfig ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            api.fetchAndAnalyzeLogs(config)
                .onSuccess { bundle ->
                    _uiState.update {
                        it.copy(
                            alerts = bundle.alerts,
                            health = bundle.health,
                            isLoading = false,
                            lastUpdated = timeFormat.format(Date())
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "تعذر الاتصال بالراوتر"
                        )
                    }
                }
        }
    }

    fun toggleLiveWatch() {
        val newState = !_uiState.value.liveWatchEnabled
        _uiState.update { it.copy(liveWatchEnabled = newState) }
        if (newState) restartLiveWatchIfNeeded() else watchJob?.cancel()
    }

    private fun restartLiveWatchIfNeeded() {
        watchJob?.cancel()
        if (!_uiState.value.liveWatchEnabled || currentConfig == null) return
        watchJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000L) // فحص تلقائي كل 10 ثوانٍ
                if (_uiState.value.liveWatchEnabled && !_uiState.value.isLoading) {
                    refreshNow()
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleFilter(severity: AlertSeverity?) {
        _uiState.update {
            it.copy(selectedFilter = if (it.selectedFilter == severity) null else severity)
        }
    }

    fun acknowledgeAlert(alertId: String) {
        _uiState.update {
            it.copy(
                dismissedIds = it.dismissedIds + alertId,
                feedbackMessage = "تمت أرشفة التنبيه وإخفاؤه"
            )
        }
    }

    fun blockIp(ip: String, timeout: String?) {
        val config = currentConfig ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingAction = true) }
            api.blockAttackerIp(config, ip, timeout)
                .onSuccess { msg ->
                    _uiState.update { it.copy(isExecutingAction = false, feedbackMessage = msg) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isExecutingAction = false, feedbackMessage = err.message ?: "فشل الحظر")
                    }
                }
        }
    }

    fun kickPppoe(username: String) {
        val config = currentConfig ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingAction = true) }
            api.kickPppoeUser(config, username)
                .onSuccess { msg ->
                    _uiState.update { it.copy(isExecutingAction = false, feedbackMessage = msg) }
                    refreshNow()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isExecutingAction = false, feedbackMessage = err.message ?: "فشل فصل الجلسة")
                    }
                }
        }
    }

    fun inspectInterface(ifaceName: String) {
        val config = currentConfig ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingAction = true) }
            api.inspectInterface(config, ifaceName)
                .onSuccess { report ->
                    _uiState.update { it.copy(isExecutingAction = false, feedbackMessage = report) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isExecutingAction = false, feedbackMessage = err.message ?: "فشل فحص المنفذ")
                    }
                }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    override fun onCleared() {
        watchJob?.cancel()
        super.onCleared()
    }
}
