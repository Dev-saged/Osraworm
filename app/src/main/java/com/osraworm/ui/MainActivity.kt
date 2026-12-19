package com.osraworm.ui

import android.Manifest
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import com.osraworm.OsraWormApp
import com.osraworm.data.screen.ScreenCaptureManager
import com.osraworm.ui.theme.OsraWormTheme

/**
 * Single activity: requests permissions, collects the MediaProjection consent
 * result, and hosts the Compose UI. All agent logic lives in the service and
 * the orchestrator, so this stays thin.
 */
class MainActivity : ComponentActivity() {

    private val container by lazy { (application as OsraWormApp).container }

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* checked again when the voice service starts */ }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    private val projectionConsent = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            ScreenCaptureManager.projectionResultCode = result.resultCode
            ScreenCaptureManager.projectionData = result.data
            container.screenCapture.start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Runtime permissions up front: mic (required), SMS (used only when
        // the model asks to send one), notifications (API 33+).
        micPermission.launch(arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.SEND_SMS,
        ))
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            OsraWormTheme {
                val vm: MainViewModel = viewModel()
                HomeScreen(
                    viewModel = vm,
                    onEnableScreenContext = { requestScreenCapture() },
                )
            }
        }
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        projectionConsent.launch(manager.createScreenCaptureIntent())
    }
}
