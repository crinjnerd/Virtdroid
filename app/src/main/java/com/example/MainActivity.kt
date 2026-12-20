package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.core.images.ImageInspector
import com.example.core.probe.HostProbeEngine
import com.example.core.runtime.HybridRuntimeAdapter
import com.example.data.local.ArmVirtDatabase
import com.example.data.repository.ArmVirtRepository
import com.example.ui.ArmVirtApp
import com.example.ui.theme.ArmVirtTheme
import com.example.ui.viewmodel.ArmVirtViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: ArmVirtViewModel by viewModels {
        val appContext = applicationContext
        val db = ArmVirtDatabase.getInstance(appContext)
        val probeEngine = HostProbeEngine(appContext)
        val inspector = ImageInspector(appContext)
        val repository = ArmVirtRepository(
            vmProfileDao = db.vmProfileDao(),
            diskImageDao = db.diskImageDao(),
            imageInspector = inspector
        )
        val runtimeAdapter = HybridRuntimeAdapter(appContext)
        ArmVirtViewModel.Factory(probeEngine, repository, runtimeAdapter)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            ArmVirtTheme {
                ArmVirtApp(viewModel = viewModel)
            }
        }
    }
}
