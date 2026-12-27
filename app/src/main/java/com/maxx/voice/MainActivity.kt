/* Main activity and permission handlers */
package com.maxx.voice

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.maxx.voice.core.*
import com.maxx.voice.ui.*

class MainActivity : ComponentActivity() {

    private val hasMicPermission = mutableStateOf(false)
    private val hasOverlayPermission = mutableStateOf(false)

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission.value = granted
        if (granted) {
            (application as MaxxApp).orchestrator.toggleListening()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            (application as MaxxApp).screenCaptureManager.onPermissionGranted(result.resultCode, data)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshPermissions()
        requestNotificationPermissionIfNeeded()

        val app = application as MaxxApp

        setContent {
            MaxxTheme {
                MaxxRootScreen(
                    orchestrator = app.orchestrator,
                    hasMicPermission = hasMicPermission.value,
                    hasOverlayPermission = hasOverlayPermission.value,
                    onRequestMicPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRequestOverlayPermission = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    },
                    onToggleFloatingMic = { enable ->
                        if (enable) {
                            if (!hasMicPermission.value) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (!Settings.canDrawOverlays(this)) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                                startActivity(intent)
                            } else {
                                FloatingMicService.start(this)
                            }
                        } else {
                            FloatingMicService.stop(this)
                        }
                    },
                    onRequestScreenCapture = {
                        mediaProjectionLauncher.launch(app.screenCaptureManager.createConsentIntent())
                    },
                    onRevokeScreenCapture = {
                        app.screenCaptureManager.revoke()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    private fun refreshPermissions() {
        hasMicPermission.value = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        hasOverlayPermission.value = Settings.canDrawOverlays(this)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
