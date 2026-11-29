package com.pulseboard.analytics.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.GhostButton
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.PrimaryButton
import com.pulseboard.analytics.ui.components.PulseLogo
import com.pulseboard.analytics.ui.components.PulseTextField
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.theme.pulseColors

@Composable
fun AuthScreen(container: AppContainer) {
    val vm = appViewModel(container) { AuthViewModel(it) }
    val state = vm.state
    val c = pulseColors()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        c.accent.copy(alpha = if (c.isDark) 0.16f else 0.10f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))
            PulseLogo(size = 56.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (state.mode == AuthMode.LOGIN) "Every channel. One pulse." else state.mode.title,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (state.mode == AuthMode.LOGIN) {
                    "Views, followers, engagement and revenue for every platform you create on — in one private dashboard."
                } else {
                    state.mode.subtitle
                },
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 380.dp),
            )
            Spacer(Modifier.height(24.dp))

            SurfaceCard(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.mode != AuthMode.LOGIN) {
                        Text(
                            state.mode.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    if (state.error != null) {
                        InfoBanner(
                            title = "Couldn't continue",
                            message = state.error,
                            tint = c.negative,
                            icon = Icons.Filled.Lock,
                        )
                    }
                    if (state.notice != null) {
                        InfoBanner(
                            title = "Check this",
                            message = state.notice,
                            tint = c.positive,
                        )
                    }

                    if (state.mode == AuthMode.SIGNUP) {
                        PulseTextField(
                            value = state.displayName,
                            onValueChange = vm::setDisplayName,
                            label = "Name or creator handle",
                            leadingIcon = Icons.Filled.Badge,
                            imeAction = ImeAction.Next,
                        )
                    }

                    if (state.mode != AuthMode.RESET) {
                        PulseTextField(
                            value = state.email,
                            onValueChange = vm::setEmail,
                            label = "Email",
                            placeholder = "you@example.com",
                            leadingIcon = Icons.Filled.AlternateEmail,
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        )
                    }

                    if (state.mode == AuthMode.RESET) {
                        PulseTextField(
                            value = state.resetCode,
                            onValueChange = vm::setResetCode,
                            label = "Reset code",
                            leadingIcon = Icons.Filled.VpnKey,
                            imeAction = ImeAction.Next,
                        )
                    }

                    if (state.mode != AuthMode.FORGOT) {
                        PulseTextField(
                            value = state.password,
                            onValueChange = vm::setPassword,
                            label = if (state.mode == AuthMode.RESET) "New password" else "Password",
                            leadingIcon = Icons.Filled.Lock,
                            isPassword = true,
                            imeAction = if (state.mode == AuthMode.SIGNUP) ImeAction.Next else ImeAction.Done,
                            onImeAction = vm::submit,
                        )
                    }

                    if (state.mode == AuthMode.SIGNUP) {
                        PulseTextField(
                            value = state.confirmPassword,
                            onValueChange = vm::setConfirmPassword,
                            label = "Confirm password",
                            leadingIcon = Icons.Filled.Lock,
                            isPassword = true,
                            imeAction = ImeAction.Done,
                            onImeAction = vm::submit,
                        )
                    }

                    Spacer(Modifier.height(2.dp))
                    PrimaryButton(
                        text = when (state.mode) {
                            AuthMode.LOGIN -> "Sign in"
                            AuthMode.SIGNUP -> "Create account"
                            AuthMode.FORGOT -> "Send reset code"
                            AuthMode.RESET -> "Set new password"
                        },
                        onClick = vm::submit,
                        loading = state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        when (state.mode) {
                            AuthMode.LOGIN -> {
                                Text(
                                    "New to Pulseboard? ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                )
                                Text(
                                    "Create an account",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = c.accent,
                                    modifier = Modifier.clickable { vm.switchMode(AuthMode.SIGNUP) },
                                )
                            }
                            AuthMode.SIGNUP -> {
                                Text(
                                    "Already have an account? ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                )
                                Text(
                                    "Sign in",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = c.accent,
                                    modifier = Modifier.clickable { vm.switchMode(AuthMode.LOGIN) },
                                )
                            }
                            AuthMode.FORGOT, AuthMode.RESET -> {
                                Text(
                                    "Back to sign in",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = c.accent,
                                    modifier = Modifier.clickable { vm.switchMode(AuthMode.LOGIN) },
                                )
                            }
                        }
                    }

                    if (state.mode == AuthMode.LOGIN) {
                        Text(
                            "Forgot your password?",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.switchMode(AuthMode.FORGOT) },
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (state.mode == AuthMode.FORGOT) {
                        Text(
                            "Already have a reset code?",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.switchMode(AuthMode.RESET) },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GhostButton(
                    text = if (state.editingServer) "Cancel server change" else "Server: ${state.serverUrl}",
                    onClick = vm::toggleServerEditor,
                    icon = Icons.Filled.Dns,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.editingServer) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.card)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Point the app at your Pulseboard backend. Platform tokens never leave that server.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                        PulseTextField(
                            value = state.serverDraft,
                            onValueChange = vm::setServerDraft,
                            label = "Server URL",
                            placeholder = "https://analytics.example.com/",
                            leadingIcon = Icons.Filled.Dns,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                            onImeAction = vm::saveServerUrl,
                        )
                        PrimaryButton(
                            text = "Save server URL",
                            onClick = vm::saveServerUrl,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = c.textTertiary,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.size(5.dp))
                    Text(
                        "Social accounts connect through official OAuth. We never ask for your passwords.",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
