package com.example.hartest

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {

    private lateinit var controller: HarController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = HarController(applicationContext)
        setContent {
            val dark = isSystemInDarkTheme()
            LaunchedEffect(dark) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val ui by controller.ui.collectAsState()
            LaunchedEffect(ui.busy) {
                if (ui.busy) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            HarTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    HarApp(
                        ui = ui,
                        onSelectModel = controller::selectModel,
                        onSelectTruth = controller::selectTruth,
                        onTargetChange = controller::setTargetInput,
                        onTargetStep = controller::bumpTarget,
                        onStart = controller::start,
                        onStop = controller::stop,
                        onResetSession = controller::resetSession,
                        onResetSummary = controller::resetSummary,
                        onExport = ::shareCsv,
                    )
                }
            }
        }
    }

    override fun onStop() {
        controller.stop()
        super.onStop()
    }

    override fun onDestroy() {
        controller.shutdown()
        super.onDestroy()
    }

    private fun shareCsv() {
        val uri = try {
            controller.exportCsv()
        } catch (t: Throwable) {
            return
        } ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Catatan sesi HAR")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Bagikan CSV"))
    }
}
