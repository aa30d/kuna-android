package org.noelo.kuna.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.noelo.kuna.ui.screens.HomeScreen
import org.noelo.kuna.ui.screens.OptionsScreen
import org.noelo.kuna.ui.screens.PhasesScreen
import org.noelo.kuna.ui.screens.WorkbenchScreen

@Composable
fun KunaApp(vm: WorkbenchViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val openDocument = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri: Uri? ->
            if (uri != null) vm.openUri(context, uri)
        },
    )

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.consumeMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (state.screen) {
                AppScreen.HOME -> HomeScreen(
                    state = state,
                    onOpenFile = { openDocument.launch(arrayOf("*/*")) },
                    onLoadSample = { vm.openSample(context) },
                    onOpenPhases = { vm.setScreen(AppScreen.PHASES) },
                    onOpenOptions = { vm.setScreen(AppScreen.OPTIONS) },
                    onOpenRecent = { vm.selectFunction(it); vm.setScreen(AppScreen.WORKBENCH) },
                )

                AppScreen.WORKBENCH -> WorkbenchScreen(
                    state = state,
                    vm = vm,
                    onBack = { vm.setScreen(AppScreen.HOME) },
                    onOpenPhases = { vm.setScreen(AppScreen.PHASES) },
                    onOpenOptions = { vm.setScreen(AppScreen.OPTIONS) },
                )

                AppScreen.PHASES -> PhasesScreen(
                    state = state,
                    onBack = { vm.setScreen(if (state.program != null) AppScreen.WORKBENCH else AppScreen.HOME) },
                )

                AppScreen.OPTIONS -> OptionsScreen(
                    state = state,
                    onBack = { vm.setScreen(if (state.program != null) AppScreen.WORKBENCH else AppScreen.HOME) },
                    onSetOption = { name, value -> vm.setOption(name, value) },
                    onReset = { vm.resetOptions() },
                )
            }
        }
    }
}

internal fun openBytes(context: Context, uri: Uri): ByteArray? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { stream -> stream.readBytes() }
}.getOrNull()

internal fun displayName(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex("_display_name")
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull() ?: uri.lastPathSegment ?: "binary"
