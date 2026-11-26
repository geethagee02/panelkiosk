package io.github.geethagee02.panelkiosk

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.geethagee02.panelkiosk.kiosk.Kiosk
import io.github.geethagee02.panelkiosk.ui.PanelScreen
import io.github.geethagee02.panelkiosk.ui.PanelViewModel
import io.github.geethagee02.panelkiosk.ui.theme.PanelTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PanelViewModel by viewModels {
        viewModelFactory {
            initializer {
                val c = (application as PanelApp).container
                PanelViewModel(c.machine, c.events)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            PanelTheme {
                val state by viewModel.ui.collectAsStateWithLifecycle()
                PanelScreen(
                    state = state,
                    onStart = viewModel::start,
                    onStop = viewModel::stop,
                    onMaintenance = viewModel::toggleMaintenance,
                    onResetAlarm = viewModel::resetAlarm,
                    onRaiseAlarm = viewModel::raiseAlarm,
                    onAddNote = viewModel::addNote,
                    onClearError = viewModel::clearInputError,
                    onEnterKiosk = { Kiosk.start(this@MainActivity); refreshKiosk() },
                    onExitKiosk = { Kiosk.stop(this@MainActivity); refreshKiosk() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // A device-owner install goes straight into lock task mode.
        if (Kiosk.isDeviceOwner(this) && !Kiosk.isActive(this)) Kiosk.start(this)
        refreshKiosk()
    }

    private fun refreshKiosk() {
        window.decorView.postDelayed({ viewModel.setKioskActive(Kiosk.isActive(this)) }, 300)
    }
}
