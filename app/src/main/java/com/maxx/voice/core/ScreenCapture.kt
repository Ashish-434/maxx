/* Optional user-authorized MediaProjection screen capture */
package com.maxx.voice.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import com.maxx.voice.*
import com.maxx.voice.ui.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Foreground service required by Android 10+ (and foregroundServiceType="mediaProjection" on Android 14+)
 * whenever the user explicitly authorizes MediaProjection visual screen capture.
 */
class MediaProjectionForegroundService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Maxx Visual Screen Capture")
            .setContentText("Authorized for on-demand screen recognition when accessibility data is limited.")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Maxx Screen Capture",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "maxx_media_projection"
        private const val NOTIFICATION_ID = 4102
    }
}

/**
 * Manages user-consented MediaProjection for on-demand single-frame screen capture.
 * Never captures continuously or without explicit user permission.
 */
class ScreenCaptureManager(private val context: Context) {

    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    private var mediaProjection: MediaProjection? = null

    private val _isAuthorized = MutableStateFlow(false)
    val isAuthorized: StateFlow<Boolean> = _isAuthorized.asStateFlow()

    fun createConsentIntent(): Intent = projectionManager.createScreenCaptureIntent()

    fun onPermissionGranted(resultCode: Int, data: Intent) {
        context.startForegroundService(Intent(context, MediaProjectionForegroundService::class.java))
        mediaProjection?.stop()
        val projection = projectionManager.getMediaProjection(resultCode, data)
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    mediaProjection = null
                    _isAuthorized.value = false
                    context.stopService(Intent(context, MediaProjectionForegroundService::class.java))
                }
            },
            Handler(Looper.getMainLooper())
        )
        mediaProjection = projection
        _isAuthorized.value = true
    }

    fun revoke() {
        mediaProjection?.stop()
        mediaProjection = null
        _isAuthorized.value = false
        context.stopService(Intent(context, MediaProjectionForegroundService::class.java))
    }

    suspend fun captureSingleFrameBase64(): String? = withContext(Dispatchers.IO) {
        val projection = mediaProjection ?: return@withContext null
        val metrics = context.resources.displayMetrics
        val width = (metrics.widthPixels / 2).coerceAtLeast(360)
        val height = (metrics.heightPixels / 2).coerceAtLeast(640)
        val density = metrics.densityDpi

        val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val virtualDisplay = projection.createVirtualDisplay(
            "MaxxSingleCapture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface,
            null,
            null
        )

        return@withContext try {
            delay(250L)
            val image = imageReader.acquireLatestImage() ?: return@withContext null
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val fullBitmap = Bitmap.createBitmap(
                    width + rowPadding / pixelStride,
                    height,
                    Bitmap.Config.ARGB_8888
                )
                fullBitmap.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(fullBitmap, 0, 0, width, height)
                fullBitmap.recycle()

                val out = ByteArrayOutputStream()
                cropped.compress(Bitmap.CompressFormat.JPEG, 70, out)
                cropped.recycle()
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                image.close()
            }
        } catch (_: Exception) {
            null
        } finally {
            virtualDisplay?.release()
            imageReader.close()
        }
    }
}
