package com.pulseboard.analytics.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.UserDto
import kotlinx.coroutines.launch

class ShellViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository

    var user by mutableStateOf<UserDto?>(null)
        private set
    var connectedCount by mutableStateOf(0)
        private set

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            when (val me = repo.me()) {
                is ApiResult.Ok -> user = me.data
                is ApiResult.Err -> if (me.status == 401) container.session.clear()
            }
            when (val connections = repo.connections()) {
                is ApiResult.Ok -> connectedCount = connections.data.count { it.status == "CONNECTED" }
                is ApiResult.Err -> Unit
            }
        }
    }

    fun updateUser(next: UserDto) {
        user = next
    }

    suspend fun logout() {
        repo.logout()
        user = null
        connectedCount = 0
    }
}
