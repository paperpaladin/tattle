// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.paperpaladin.tattle.monitor.MonitorState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The lifecycle, saved-state and view-model owners a ComposeView looks for. There is no Activity
 * behind an overlay window, so this stands in for one. It is created and destroyed together with
 * the window and holds nothing else.
 */
private class OverlayOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)
    override val viewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performAttach()
        controller.performRestore(null)
    }

    fun resume() { registry.currentState = Lifecycle.State.RESUMED }

    fun destroy() {
        // A registry that never started cannot be moved straight to DESTROYED.
        if (registry.currentState != Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

/**
 * Shows and hides the floating overlay. The window lives in this process, so if Android kills the
 * process the overlay is gone and nothing restarts it. While it is shown it holds [MonitorState],
 * so the sampling service runs for exactly as long as the overlay does.
 *
 * Call [show] and [hide] from any thread: they run on the main thread. Showing needs the special
 * access "Display over other apps"; without it nothing is added and nothing is requested.
 */
internal object OverlayController {
    private const val PREFS = "overlay"
    private const val KEY_X = "x"
    private const val KEY_Y = "y"
    private const val KEY_SIZE = "size"
    private const val KEY_OPACITY = "opacity"
    private const val UNSET = Int.MIN_VALUE

    private val main = Handler(Looper.getMainLooper())

    // Touched on the main thread only.
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var params: WindowManager.LayoutParams? = null
    private var loaded = false

    private val shownFlow = MutableStateFlow(false)
    private val sizeFlow = MutableStateFlow(OverlayLogic.DEFAULT_SIZE_STEP)
    private val opacityFlow = MutableStateFlow(OverlayLogic.DEFAULT_OPACITY_STEP)
    private val failureFlow = MutableStateFlow<String?>(null)

    val isShown: Boolean get() = shownFlow.value

    /** For the controls to follow. */
    val shown: StateFlow<Boolean> = shownFlow.asStateFlow()

    /** The chosen text size step, 0 to 2. Loaded from the preferences by [load]. */
    val sizeStep: StateFlow<Int> = sizeFlow.asStateFlow()

    /** The chosen opacity step, 0 to 2. Loaded from the preferences by [load]. */
    val opacityStep: StateFlow<Int> = opacityFlow.asStateFlow()

    /** The exception text when Android refused to add the window, or null. */
    val failure: StateFlow<String?> = failureFlow.asStateFlow()

    fun canDraw(context: Context): Boolean =
        try { Settings.canDrawOverlays(context) } catch (e: Exception) { false }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads the saved size and opacity once. Safe to call again. */
    fun load(context: Context) = onMain {
        if (loaded) return@onMain
        loaded = true
        val p = prefs(context)
        sizeFlow.value = OverlayLogic.clampStep(p.getInt(KEY_SIZE, OverlayLogic.DEFAULT_SIZE_STEP))
        opacityFlow.value = OverlayLogic.clampStep(p.getInt(KEY_OPACITY, OverlayLogic.DEFAULT_OPACITY_STEP))
    }

    fun setSizeStep(context: Context, step: Int) {
        sizeFlow.value = OverlayLogic.clampStep(step)
        prefs(context).edit().putInt(KEY_SIZE, sizeFlow.value).apply()
    }

    fun setOpacityStep(context: Context, step: Int) {
        opacityFlow.value = OverlayLogic.clampStep(step)
        prefs(context).edit().putInt(KEY_OPACITY, opacityFlow.value).apply()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(context: Context) = onMain {
        if (view != null) return@onMain
        val app = context.applicationContext
        load(app)
        failureFlow.value = null
        if (!canDraw(app)) return@onMain
        val created = OverlayOwner()
        val composeView = ComposeView(app)
        try {
            val wm = app.getSystemService(WindowManager::class.java)
            composeView.setViewTreeLifecycleOwner(created)
            composeView.setViewTreeViewModelStoreOwner(created)
            composeView.setViewTreeSavedStateRegistryOwner(created)
            composeView.setContent { OverlayContent() }
            val p = windowParams(app)
            composeView.setOnTouchListener(DragListener(app, wm, p))
            // A rotation or a size change can leave the box past an edge: pull it back.
            composeView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> keepOnScreen(app, v) }
            created.resume()
            wm.addView(composeView, p)
            view = composeView
            owner = created
            params = p
            // Held only once the window is in. The service stops when hide releases it.
            MonitorState.acquire(app)
            shownFlow.value = true
        } catch (e: Exception) {
            // BadTokenException or InvalidDisplayException: the window was not added, so undo what was set up.
            failureFlow.value = "${e.javaClass.simpleName}: ${e.message}"
            composeView.disposeComposition()
            created.destroy()
        }
    }

    fun hide(context: Context) = onMain {
        val v = view ?: return@onMain
        val app = context.applicationContext
        try {
            app.getSystemService(WindowManager::class.java).removeViewImmediate(v)
        } catch (e: Exception) {
            // The window is already gone, for example after the permission was taken away.
        }
        v.disposeComposition()
        owner?.destroy()
        view = null
        owner = null
        params = null
        shownFlow.value = false
        MonitorState.release(app)
    }

    private fun windowParams(app: Context): WindowManager.LayoutParams {
        val p = prefs(app)
        val density = app.resources.displayMetrics.density
        return WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Never takes focus or keys, and touches outside the box go to the app underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val savedX = p.getInt(KEY_X, UNSET)
            val savedY = p.getInt(KEY_Y, UNSET)
            x = if (savedX == UNSET) (16 * density).toInt() else savedX
            y = if (savedY == UNSET) (96 * density).toInt() else savedY
        }
    }

    /** Re-measures after a text size change, so the window grows or shrinks with its content. */
    private fun relayout() {
        val v = view ?: return
        val p = params ?: return
        try {
            v.context.getSystemService(WindowManager::class.java).updateViewLayout(v, p)
        } catch (e: Exception) {
            // The window was removed under us; hide() will tidy up.
        }
    }

    private fun keepOnScreen(app: Context, v: View) {
        val p = params ?: return
        if (v.width == 0 || v.height == 0) return
        val screen = app.resources.displayMetrics
        val fixed = OverlayLogic.clampPosition(p.x, p.y, v.width, v.height, screen.widthPixels, screen.heightPixels)
        if (fixed.x != p.x || fixed.y != p.y) {
            p.x = fixed.x
            p.y = fixed.y
            // Posted: changing the layout inside a layout pass would recurse.
            main.post { relayout() }
        }
    }

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }

    /** Moves the window with the finger, using raw screen coordinates so the moving window does not skew them. */
    private class DragListener(
        private val app: Context,
        private val wm: WindowManager,
        private val p: WindowManager.LayoutParams,
    ) : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0

        // The box has nothing to click, so it needs no performClick for accessibility.
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = p.x
                    startY = p.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val screen = app.resources.displayMetrics
                    val at = OverlayLogic.clampPosition(
                        startX + (event.rawX - downRawX).toInt(), startY + (event.rawY - downRawY).toInt(),
                        v.width, v.height, screen.widthPixels, screen.heightPixels,
                    )
                    p.x = at.x
                    p.y = at.y
                    try {
                        wm.updateViewLayout(v, p)
                    } catch (e: Exception) {
                        // The window was removed mid-drag.
                    }
                }
                MotionEvent.ACTION_UP -> {
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_X, p.x).putInt(KEY_Y, p.y).apply()
                }
            }
            return true
        }
    }
}
