package com.example.overlay

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.CodeZeroApp
import com.example.MainActivity
import com.example.R
import com.example.core.AgentState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Compact, draggable Skydive-style floating assistant orb rendered over other apps.
 * Features expandable controls, live state indicator, screen-sharing badge, mic toggle,
 * immediate Stop control, and minimize toggle.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var orbView: FrameLayout? = null
    private var panelView: LinearLayout? = null
    private var stateText: TextView? = null
    private var taskText: TextView? = null
    private var shareBadge: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var cursorView: ActionCursorView? = null
    private var expanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        startOverlayForeground()
        buildAndAttachOverlay()
        observeCoordinatorState()
        (application as? CodeZeroApp)?.container?.coordinator?.setOverlayRunning(true)
    }

    private fun startOverlayForeground() {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, CodeZeroApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Code_Zero Floating Orb")
            .setContentText("Tap the floating orb anytime for hands-free control")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) }
                .onFailure { startForeground(NOTIF_ID, notification) }
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildAndAttachOverlay() {
        windowManager = getSystemService(WindowManager::class.java)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(180)
        }
        params = lp

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }

        // Compact floating orb (56dp touch target)
        val orb = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0D1524"))
                setStroke(dp(2), Color.parseColor("#22D3EE"))
            }
            elevation = dp(10).toFloat()
            contentDescription = getString(R.string.overlay_expand_desc)
        }
        val icon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher_round)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        orb.addView(icon, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        orbView = orb

        // Expandable controls panel
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#EE0B111C"))
                setStroke(dp(1), Color.parseColor("#4422D3EE"))
            }
            elevation = dp(12).toFloat()
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Ready"
            setTextColor(Color.parseColor("#E2F1FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        stateText = title
        val share = TextView(this).apply {
            text = "LIVE"
            setTextColor(Color.parseColor("#22D3EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            visibility = View.GONE
        }
        shareBadge = share
        headerRow.addView(title)
        headerRow.addView(share)

        val task = TextView(this).apply {
            text = "Tap Start or speak"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 2
            setPadding(0, dp(4), 0, dp(10))
        }
        taskText = task

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val coord = (application as? CodeZeroApp)?.container?.coordinator
        btnRow.addView(makeChipButton("Mic", "#0E2A3A", "#22D3EE") {
            coord?.toggleMicListen()
        })
        btnRow.addView(makeSpacer())
        btnRow.addView(makeChipButton("Stop", "#3B1220", "#FB7185") {
            coord?.stopActiveTask()
        })
        btnRow.addView(makeSpacer())
        btnRow.addView(makeChipButton("Open", "#172033", "#E2E8F0") {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            togglePanel(false)
        })
        btnRow.addView(makeSpacer())
        btnRow.addView(makeChipButton("—", "#172033", "#94A3B8") {
            togglePanel(false)
        })

        panel.addView(headerRow)
        panel.addView(task)
        panel.addView(btnRow)
        panelView = panel

        // Draggable touch handler on orb
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        orb.setOnTouchListener { _, ev ->
            val p = params ?: return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = p.x
                    initialY = p.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - touchX).toInt()
                    val dy = (ev.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    val maxX = (resources.displayMetrics.widthPixels - dp(60)).coerceAtLeast(0)
                    val maxY = (resources.displayMetrics.heightPixels - dp(120)).coerceAtLeast(0)
                    p.x = (initialX + dx).coerceIn(0, maxX)
                    p.y = (initialY + dy).coerceIn(dp(28), maxY)
                    runCatching { windowManager?.updateViewLayout(container, p) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel(!expanded)
                    true
                }
                else -> false
            }
        }

        container.addView(orb, LinearLayout.LayoutParams(dp(56), dp(56)))
        val panelLp = LinearLayout.LayoutParams(dp(248), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        }
        container.addView(panel, panelLp)
        rootView = container
        runCatching { windowManager?.addView(container, lp) }

        // Dedicated non-touchable animated cursor layer for tap/swipe visual feedback
        val cursor = ActionCursorView(this)
        val cursorLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        cursorView = cursor
        runCatching { windowManager?.addView(cursor, cursorLp) }
    }

    private fun observeCoordinatorState() {
        val coord = (application as? CodeZeroApp)?.container?.coordinator ?: return
        scope.launch {
            combine(
                coord.agentState,
                coord.activeTaskLabel,
                coord.statusSubtitle,
                coord.isScreenSharing
            ) { state, task, sub, sharing ->
                Quad(state, task, sub, sharing)
            }.collect { (state, task, sub, sharing) ->
                stateText?.text = state.label
                taskText?.text = task.ifBlank { sub }.take(64)
                shareBadge?.visibility = if (sharing) View.VISIBLE else View.GONE
                val strokeColor = when (state) {
                    AgentState.LISTENING -> "#22D3EE"
                    AgentState.THINKING -> "#818CF8"
                    AgentState.SPEAKING -> "#34D399"
                    AgentState.ACTING -> "#F59E0B"
                    AgentState.AWAITING_CONFIRMATION -> "#FBBF24"
                    AgentState.ERROR -> "#FB7185"
                    else -> "#38BDF8"
                }
                (orbView?.background as? GradientDrawable)?.setStroke(dp(2), Color.parseColor(strokeColor))
                // Keep screen awake over other apps while Code_Zero session is active
                val lp = params
                val rv = rootView
                if (lp != null && rv != null) {
                    val active = state != AgentState.IDLE
                    val hasFlag = (lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
                    if (active && !hasFlag) {
                        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        runCatching { windowManager?.updateViewLayout(rv, lp) }
                    } else if (!active && hasFlag) {
                        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
                        runCatching { windowManager?.updateViewLayout(rv, lp) }
                    }
                }
            }
        }
        scope.launch {
            coord.actionCursorEvent.collect { ev ->
                if (ev == null) {
                    cursorView?.clear()
                } else {
                    cursorView?.showAction(ev)
                }
            }
        }
    }

    private fun togglePanel(show: Boolean) {
        expanded = show
        panelView?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun makeChipButton(label: String, bgHex: String, fgHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(fgHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            minHeight = dp(48)
            minWidth = dp(48)
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor(bgHex))
            }
            setOnClickListener { onClick() }
        }

    private fun makeSpacer(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(6), dp(1))
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    override fun onDestroy() {
        (application as? CodeZeroApp)?.container?.coordinator?.setOverlayRunning(false)
        scope.cancel()
        rootView?.let { runCatching { windowManager?.removeView(it) } }
        cursorView?.let { runCatching { windowManager?.removeView(it) } }
        rootView = null
        cursorView = null
        super.onDestroy()
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        private const val NOTIF_ID = 4202

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingOverlayService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }
}
