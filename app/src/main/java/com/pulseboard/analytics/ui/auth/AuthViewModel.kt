package com.pulseboard.analytics.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.UserDto
import kotlinx.coroutines.launch

enum class AuthMode(val title: String, val subtitle: String) {
    LOGIN("Welcome back", "Sign in to pick up where your channels left off."),
    SIGNUP("Create your account", "One private workspace for every channel you run."),
    FORGOT("Reset your password", "We'll send a one-time reset code to your inbox."),
    RESET("Choose a new password", "Enter the reset code from your email and a new password."),
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val displayName: String = "",
    val resetCode: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val serverUrl: String = "",
    val editingServer: Boolean = false,
    val serverDraft: String = "",
)

class AuthViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository

    var state by mutableStateOf(
        AuthUiState(serverUrl = repo.currentServerUrl(), serverDraft = repo.currentServerUrl())
    )
        private set

    fun setEmail(value: String) {
        state = state.copy(email = value, error = null)
    }

    fun setPassword(value: String) {
        state = state.copy(password = value, error = null)
    }

    fun setConfirmPassword(value: String) {
        state = state.copy(confirmPassword = value, error = null)
    }

    fun setDisplayName(value: String) {
        state = state.copy(displayName = value, error = null)
    }

    fun setResetCode(value: String) {
        state = state.copy(resetCode = value, error = null)
    }

    fun switchMode(mode: AuthMode) {
        state = state.copy(mode = mode, error = null, notice = null, password = "", confirmPassword = "")
    }

    fun toggleServerEditor() {
        state = state.copy(editingServer = !state.editingServer, serverDraft = state.serverUrl, error = null)
    }

    fun setServerDraft(value: String) {
        state = state.copy(serverDraft = value)
    }

    fun saveServerUrl() {
        val draft = state.serverDraft.trim()
        if (draft.isBlank()) {
            state = state.copy(error = "Enter the URL of your Pulseboard backend.")
            return
        }
        repo.setServerUrl(draft)
        state = state.copy(
            serverUrl = repo.currentServerUrl(),
            editingServer = false,
            error = null,
            notice = "Server set to ${repo.currentServerUrl()}",
        )
    }

    fun submit() {
        val current = state
        if (current.loading) return
        val validation = validate(current)
        if (validation != null) {
            state = current.copy(error = validation)
            return
        }
        state = current.copy(loading = true, error = null, notice = null)
        viewModelScope.launch {
            when (current.mode) {
                AuthMode.LOGIN -> handleAuth(repo.login(current.email, current.password))
                AuthMode.SIGNUP -> handleAuth(repo.register(current.email, current.password, current.displayName))
                AuthMode.FORGOT -> when (val result = repo.forgotPassword(current.email)) {
                    is ApiResult.Ok -> state = state.copy(
                        loading = false,
                        mode = AuthMode.RESET,
                        notice = result.data.message
                            ?: "If that email is registered, a reset code has been sent.",
                    )
                    is ApiResult.Err -> state = state.copy(loading = false, error = result.message)
                }
                AuthMode.RESET -> when (val result = repo.resetPassword(current.resetCode, current.password)) {
                    is ApiResult.Ok -> state = state.copy(
                        loading = false,
                        mode = AuthMode.LOGIN,
                        password = "",
                        confirmPassword = "",
                        resetCode = "",
                        notice = "Password updated. Sign in with your new password.",
                    )
                    is ApiResult.Err -> state = state.copy(loading = false, error = result.message)
                }
            }
        }
    }

    private fun handleAuth(result: ApiResult<UserDto>) {
        when (result) {
            is ApiResult.Ok -> state = state.copy(loading = false, password = "", confirmPassword = "")
            is ApiResult.Err -> state = state.copy(loading = false, error = result.message)
        }
    }

    private fun validate(s: AuthUiState): String? = when (s.mode) {
        AuthMode.LOGIN -> when {
            !s.email.looksLikeEmail() -> "Enter the email address you signed up with."
            s.password.length < 8 -> "Your password must be at least 8 characters."
            else -> null
        }
        AuthMode.SIGNUP -> when {
            s.displayName.trim().length < 2 -> "Tell us your name or creator handle."
            !s.email.looksLikeEmail() -> "That email address doesn't look right."
            s.password.length < 8 -> "Use at least 8 characters for your password."
            s.password != s.confirmPassword -> "Those passwords don't match."
            else -> null
        }
        AuthMode.FORGOT -> if (!s.email.looksLikeEmail()) "Enter the email address on your account." else null
        AuthMode.RESET -> when {
            s.resetCode.trim().length < 4 -> "Paste the reset code from your email."
            s.password.length < 8 -> "Use at least 8 characters for your new password."
            else -> null
        }
    }
}

private fun String.looksLikeEmail(): Boolean {
    val trimmed = trim()
    if (trimmed.length < 5 || trimmed.contains(" ")) return false
    val at = trimmed.indexOf('@')
    if (at <= 0 || at == trimmed.lastIndex) return false
    val domain = trimmed.substring(at + 1)
    return domain.contains('.') && !domain.endsWith(".")
}
