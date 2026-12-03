package com.brendan.taverndeck.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import com.brendan.taverndeck.TavernDeckApplication
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class HearthstoneAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var autoScanJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == HEARTHSTONE_PACKAGE && !_isHearthstoneForeground.value) {
            _isHearthstoneForeground.value = true
            startOverlayIfPermitted()
        }
    }

    override fun onInterrupt() {
        stopAutoScan()
    }

    override fun onDestroy() {
        stopAutoScan()
        recognizer.close()
        _isConnected.value = false
        instance = null
        super.onDestroy()
    }

    private fun startOverlayIfPermitted() {
        if (android.provider.Settings.canDrawOverlays(this)) {
            val intent = Intent(this, DeckOverlayService::class.java)
            startForegroundService(intent)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun captureAndScanCollectionPage(onComplete: (Int, Int) -> Unit = { _, _ -> }) {
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val hwBuffer = screenshot.hardwareBuffer
                    val colorSpace = screenshot.colorSpace
                    val rawBmp = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                    val softBmp = rawBmp?.copy(Bitmap.Config.ARGB_8888, false)
                    hwBuffer.close()
                    if (softBmp == null) {
                        onComplete(0, 0)
                        return
                    }
                    val image = InputImage.fromBitmap(softBmp, 0)
                    recognizer.process(image)
                        .addOnSuccessListener { visionText ->
                            scope.launch {
                                val repo = (application as TavernDeckApplication).repository
                                val detected = repo.ocrMatcher.matchCollectionScreen(visionText)
                                val addedOrUpdated = repo.applyOcrDetections(detected)
                                _lastScanSummary.value =
                                    "Detected ${detected.size} cards (${addedOrUpdated} new/updated)"
                                onComplete(detected.size, addedOrUpdated)
                                softBmp.recycle()
                            }
                        }
                        .addOnFailureListener {
                            softBmp.recycle()
                            onComplete(0, 0)
                        }
                }

                override fun onFailure(errorCode: Int) {
                    _lastScanSummary.value = "Screenshot failed (code $errorCode)"
                    onComplete(0, 0)
                }
            }
        )
    }

    fun startAutoScan(intervalMs: Long = 2200L) {
        if (autoScanJob?.isActive == true) return
        _isAutoScanning.value = true
        autoScanJob = scope.launch {
            while (isActive) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    captureAndScanCollectionPage()
                }
                delay(intervalMs)
            }
        }
    }

    fun stopAutoScan() {
        autoScanJob?.cancel()
        autoScanJob = null
        _isAutoScanning.value = false
    }

    companion object {
        const val HEARTHSTONE_PACKAGE = "com.blizzard.wtcg.hearthstone"

        @Volatile
        private var instance: HearthstoneAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _isHearthstoneForeground = MutableStateFlow(false)
        val isHearthstoneForeground: StateFlow<Boolean> = _isHearthstoneForeground.asStateFlow()

        private val _isAutoScanning = MutableStateFlow(false)
        val isAutoScanning: StateFlow<Boolean> = _isAutoScanning.asStateFlow()

        private val _lastScanSummary = MutableStateFlow("Ready to scan Hearthstone Collection")
        val lastScanSummary: StateFlow<String> = _lastScanSummary.asStateFlow()

        fun triggerSingleScan() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                instance?.captureAndScanCollectionPage()
            }
        }

        fun toggleAutoScan() {
            val svc = instance ?: return
            if (_isAutoScanning.value) svc.stopAutoScan() else svc.startAutoScan()
        }
    }
}
