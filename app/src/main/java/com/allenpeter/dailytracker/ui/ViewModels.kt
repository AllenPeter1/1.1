package com.allenpeter.dailytracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.allenpeter.dailytracker.AppContainer
import com.allenpeter.dailytracker.DailyTrackerApp

/**
 * Creates a ViewModel scoped to the current navigation destination, handing it the app's
 * dependencies and the destination's SavedStateHandle (which carries navigation arguments).
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    crossinline create: (container: AppContainer, savedState: SavedStateHandle) -> VM,
): VM {
    val container = (LocalContext.current.applicationContext as DailyTrackerApp).container
    return viewModel<VM>(
        factory = viewModelFactory {
            initializer { create(container, createSavedStateHandle()) }
        },
    )
}
