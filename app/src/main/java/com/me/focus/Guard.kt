package com.me.focus

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The distracting-app guard. While a guarded factor (or a task on it) is running and a distracting app comes to the front,
 * a full-screen block is drawn over it until the task is paused or the user goes back to PaceCheck.
 * Without the "display over other apps" permission it falls back to a pop-up alert, and never crashes.
 */
object DistractionGuard {
    private var overlay: View? = null
    private var overlayPkg: String? = null

    /** a focus session is running: it has a task, or its factor is set to block distracting apps */
    fun focusRunning(active: ActiveSession?): Boolean =
        active != null && !FactorRegistry.isBudget(active.factor) && (active.taskId != 0L || FactorRegistry.guards(active.factor))

    /** the block is switched on and a guarded session is running */
    fun isArmed(store: Store, active: ActiveSession?): Boolean =
        store.guardOn() && active != null && !FactorRegistry.isBudget(active.factor) && FactorRegistry.guards(active.factor)

    fun isShowing(): Boolean = overlay != null

    fun showingFor(): String? = overlayPkg

    /** what the running work is called, for the block screen */
    fun describe(store: Store, active: ActiveSession): String {
        val task = store.taskById(active.taskId)
        return if (task != null) "\"${task.name}\"" else active.factor
    }

    /** shows the block over [pkg]; false when it cannot be drawn (permission missing or the phone refused) */
    fun show(ctx: Context, pkg: String, appName: String, what: String): Boolean {
        if (overlay != null) {
            overlayPkg = pkg
            return true
        }
        if (!canDrawOverlay(ctx)) return false
        return try {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val view = buildView(ctx, appName, what)
            val lp = WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            wm.addView(view, lp)
            overlay = view
            overlayPkg = pkg
            true
        } catch (e: Exception) {
            overlay = null
            overlayPkg = null
            false
        }
    }

    fun hide(ctx: Context) {
        val v = overlay ?: return
        overlay = null
        overlayPkg = null
        try {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.removeView(v)
        } catch (e: Exception) {
            // the window was already gone
        }
    }

    fun openPaceCheck(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        } catch (e: Exception) {
            // Android may refuse to start the app from the background; the alert still reaches the user
        }
    }

    private fun px(ctx: Context, dp: Int): Int = (dp * ctx.resources.displayMetrics.density).toInt()

    private fun buildView(ctx: Context, appName: String, what: String): View {
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setBackgroundColor(0xF2101418.toInt())
        root.setPadding(px(ctx, 28), px(ctx, 28), px(ctx, 28), px(ctx, 28))
        root.isFocusableInTouchMode = true

        val title = TextView(ctx)
        title.text = "Back to work"
        title.textSize = 28f
        title.setTypeface(null, Typeface.BOLD)
        title.setTextColor(Color.WHITE)
        title.gravity = Gravity.CENTER
        root.addView(title)

        val body = TextView(ctx)
        body.text = "$appName is blocked while $what is running."
        body.textSize = 16f
        body.setTextColor(0xFFC9D1D9.toInt())
        body.gravity = Gravity.CENTER
        body.setPadding(0, px(ctx, 12), 0, px(ctx, 28))
        root.addView(body)

        val back = Button(ctx)
        back.text = "Back to PaceCheck"
        back.setOnClickListener {
            hide(ctx)
            openPaceCheck(ctx)
        }
        root.addView(back, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val pause = Button(ctx)
        pause.text = "Pause the task"
        pause.setOnClickListener {
            try {
                Alerts.switchFactor(ctx, Store(ctx), null)
            } catch (e: Exception) {
                // the next check closes the block anyway
            }
            hide(ctx)
        }
        root.addView(pause, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                hide(ctx)
                openPaceCheck(ctx)
                true
            } else {
                false
            }
        }
        root.requestFocus()
        return root
    }
}
