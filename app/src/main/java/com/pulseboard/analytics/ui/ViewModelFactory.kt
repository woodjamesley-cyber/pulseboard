package com.pulseboard.analytics.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulseboard.analytics.AppContainer

@Composable
inline fun <reified T : ViewModel> appViewModel(
    container: AppContainer,
    crossinline create: (AppContainer) -> T,
): T {
    return viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create(container) as VM
        },
    )
}
