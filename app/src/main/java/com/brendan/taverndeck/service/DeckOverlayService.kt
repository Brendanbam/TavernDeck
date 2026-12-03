package com.brendan.taverndeck.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.brendan.taverndeck.MainActivity
import com.brendan.taverndeck.TavernDeckApplication
import com.brendan.taverndeck.data.DeckCardState
import com.brendan.taverndeck.data.DeckstringCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DeckOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: LinearLayout
    private lateinit var cardsContainer: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var statusLine: TextView
    private lateinit var scanToggleBtn: Button
    private lateinit var bodyContainer: LinearLayout

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collapsed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, createNotification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        buildOverlayView()
        observeState()
    }

    private fun createNotification(): Notification {
        val channelId = "taverndeck_overlay"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "TavernDeck Overlay", NotificationManager.IMPORTANCE_LOW)
        )
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("TavernDeck Overlay Active")
            .setContentText("Floating deck tracker & collection OCR scanner")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    private fun buildOverlayView() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val params = WindowManager.LayoutParams(
            dp(210),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(8)
            y = dp(48)
        }

        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(228, 12, 16, 23))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.rgb(40, 51, 71))
            }
        }

        // Draggable Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerTitle = TextView(this).apply {
            text = "TavernDeck"
            setTextColor(Color.rgb(224, 176, 75))
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnCollapse = TextView(this).apply {
            text = "—"
            setTextColor(Color.LTGRAY)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener {
                collapsed = !collapsed
                bodyContainer.visibility = if (collapsed) View.GONE else View.VISIBLE
                text = if (collapsed) "+" else "—"
            }
        }
        val btnClose = TextView(this).apply {
            text = "✕"
            setTextColor(Color.rgb(248, 113, 113))
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener { stopSelf() }
        }
        header.addView(headerTitle)
        header.addView(btnCollapse)
        header.addView(btnClose)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y
                    touchX = ev.rawX; touchY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX - (ev.rawX - touchX).toInt()
                    params.y = startY + (ev.rawY - touchY).toInt()
                    windowManager.updateViewLayout(overlayView, params)
                    true
                }
                else -> false
            }
        }
        overlayView.addView(header)

        // Collapsible Body
        bodyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        statusLine = TextView(this).apply {
            text = "Ready"
            setTextColor(Color.rgb(148, 163, 184))
            textSize = 10f
            setPadding(0, dp(2), 0, dp(4))
        }
        bodyContainer.addView(statusLine)

        // OCR & Controls Row
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnScanNow = Button(this).apply {
            text = "Scan"
            textSize = 10f
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnClickListener { HearthstoneAccessibilityService.triggerSingleScan() }
        }
        scanToggleBtn = Button(this).apply {
            text = "Auto"
            textSize = 10f
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnClickListener { HearthstoneAccessibilityService.toggleAutoScan() }
        }
        val btnEditApp = Button(this).apply {
            text = "Edit"
            textSize = 10f
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnClickListener {
                startActivity(Intent(this@DeckOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        }
        btnRow.addView(btnScanNow)
        btnRow.addView(scanToggleBtn)
        btnRow.addView(btnEditApp)
        bodyContainer.addView(btnRow)

        // Scrollable Deck Card List
        cardsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(320))
            addView(cardsContainer)
        }
        bodyContainer.addView(scroll)

        // Undo / Reset footer
        val footer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val repo = (application as TavernDeckApplication).repository
        footer.addView(Button(this).apply {
            text = "Undo"
            textSize = 10f
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnClickListener { repo.undoLastDraw() }
        })
        footer.addView(Button(this).apply {
            text = "Reset"
            textSize = 10f
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnClickListener { repo.resetActiveDeck() }
        })
        bodyContainer.addView(footer)

        overlayView.addView(bodyContainer)
        windowManager.addView(overlayView, params)
    }

    private fun observeState() {
        val repo = (application as TavernDeckApplication).repository
        scope.launch {
            combine(
                repo.liveTrackerCards,
                HearthstoneAccessibilityService.isAutoScanning,
                HearthstoneAccessibilityService.lastScanSummary
            ) { cards, scanning, summary -> Triple(cards, scanning, summary) }
                .collect { (cards, scanning, summary) ->
                    renderCards(cards)
                    scanToggleBtn.text = if (scanning) "Stop" else "Auto"
                    val rem = cards.sumOf { it.remaining }
                    val tot = cards.sumOf { it.total }
                    headerTitle.text = "TavernDeck ($rem/$tot)"
                    statusLine.text = summary
                }
        }
    }

    private fun renderCards(cards: List<DeckCardState>) {
        val repo = (application as TavernDeckApplication).repository
        val totalRem = cards.sumOf { it.remaining }
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        cardsContainer.removeAllViews()
        val ordered = cards.filter { it.remaining > 0 } + cards.filter { it.remaining == 0 }
        for (c in ordered) {
            val prob = DeckstringCodec.hypergeometricDrawProb(c.remaining, totalRem, 1)
            val row = TextView(this).apply {
                text = "[${c.cost}] ${c.name}  x${c.remaining}  ${String.format("%.0f%%", prob)}"
                textSize = 11f
                setPadding(dp(6), dp(5), dp(6), dp(5))
                setTextColor(if (c.remaining > 0) Color.WHITE else Color.rgb(100, 116, 139))
                setBackgroundColor(if (c.remaining > 0) Color.rgb(27, 35, 50) else Color.rgb(15, 20, 30))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(2), 0, 0) }
                layoutParams = lp
                setOnClickListener { repo.markCardDrawn(c.dbfId) }
                setOnLongClickListener {
                    repo.putCardBack(c.dbfId)
                    true
                }
            }
            cardsContainer.addView(row)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        if (::overlayView.isInitialized) windowManager.removeView(overlayView)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4401
    }
}
