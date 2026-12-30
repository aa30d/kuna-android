package org.noelo.kuna.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import org.noelo.kuna.ui.theme.KunaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: WorkbenchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        openSharedBinary(intent)
        setContent {
            KunaTheme {
                KunaApp(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openSharedBinary(intent)
    }

    /**
     * A binary handed over by a file manager (VIEW) or the share sheet (SEND) is analysed on
     * launch, so Kuna appears with the workbench already open on that file.
     */
    private fun openSharedBinary(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java,
            )
            else -> null
        } ?: return
        viewModel.openUri(this, uri)
    }
}
