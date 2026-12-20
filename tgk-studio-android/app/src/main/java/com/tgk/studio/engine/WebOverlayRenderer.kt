package com.tgk.studio.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayMediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * Renders HTML/URL overlays ("browser source") with an offscreen WebView and publishes a PNG snapshot
 * about once per second. The snapshot file is what the GL overlay renderer draws, in the stream and the preview.
 * Only runs while a broadcast/preview scene is running. Not suited to video-rate animation (about 1 fps).
 */
@Singleton
class WebOverlayRenderer @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private class Slot(
        val webView: WebView,
        var source: String,
        var w: Int,
        var h: Int,
        var seq: Int = 0,
        var lastFile: File? = null,
        var attached: Boolean = false,
    )

    private val windowManager: WindowManager by lazy { context.getSystemService(Context.WINDOW_SERVICE) as WindowManager }
    private val density: Float get() = context.resources.displayMetrics.density.coerceAtLeast(1f)

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val slots = HashMap<String, Slot>() // main thread only
    private val _snapshots = MutableStateFlow<Map<String, String>>(emptyMap())
    val snapshots: StateFlow<Map<String, String>> = _snapshots

    @Volatile private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            slots.forEach { (id, slot) -> snapshot(id, slot) }
            main.postDelayed(this, SNAPSHOT_PERIOD_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        main.post(tick)
    }

    fun stop() {
        running = false
        main.post {
            main.removeCallbacks(tick)
            slots.values.forEach { destroySlot(it) }
            slots.clear()
            _snapshots.value = emptyMap()
        }
    }

    /** Creates, updates or removes WebViews so they match the current WEB layers. */
    fun sync(layers: List<OverlayLayerModel>) {
        main.post {
            if (!running) return@post
            val web = layers.filter { it.mediaType == OverlayMediaType.WEB && it.visible && it.webSource.isNotBlank() }
            val ids = web.map { it.id }.toSet()
            (slots.keys - ids).toList().forEach { id ->
                slots.remove(id)?.let { destroySlot(it) }
                _snapshots.value = _snapshots.value - id
            }
            web.forEach { l ->
                val (w, h) = sizeFor(l)
                val existing = slots[l.id]
                if (existing == null) {
                    val slot = Slot(createWebView(l.webSource, w, h), l.webSource, w, h)
                    slot.attached = attach(slot.webView, w, h)
                    slots[l.id] = slot
                } else if (existing.source != l.webSource || existing.w != w || existing.h != h) {
                    existing.source = l.webSource
                    existing.w = w
                    existing.h = h
                    layout(existing.webView, w, h)
                    if (existing.attached) resizeWindow(existing.webView, w, h)
                    load(existing.webView, l.webSource)
                }
            }
        }
    }

    private fun sizeFor(l: OverlayLayerModel): Pair<Int, Int> {
        // Layer box is widthPercent x heightPercent of a 16:9 frame; render at 640 css px wide with the same aspect.
        val aspect = (l.heightPercent * 9f) / (l.widthPercent * 16f)
        return RENDER_WIDTH to (RENDER_WIDTH * aspect).roundToInt().coerceIn(48, 1080)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(source: String, w: Int, h: Int): WebView =
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            setBackgroundColor(Color.TRANSPARENT)
            layout(this, w, h)
            load(this, source)
        }

    /** [w] x [h] are CSS pixels: the view is laid out in device pixels so the page sees a [w] px wide viewport. */
    private fun layout(view: View, w: Int, h: Int) {
        val pw = (w * density).roundToInt()
        val ph = (h * density).roundToInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, pw, ph)
    }

    /**
     * An un-attached WebView often draws nothing (Chromium only renders views that live in a window), so when the
     * overlay permission exists the view is hosted in an invisible, touch-through window. Without it we fall back
     * to the detached view.
     */
    private fun attach(view: WebView, w: Int, h: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return false
        return runCatching {
            val params = windowParams(w, h)
            windowManager.addView(view, params)
            true
        }.getOrDefault(false)
    }

    private fun windowParams(w: Int, h: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            (w * density).roundToInt(),
            (h * density).roundToInt(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = 0f
        }

    private fun resizeWindow(view: WebView, w: Int, h: Int) {
        runCatching { windowManager.updateViewLayout(view, windowParams(w, h)) }
    }

    private fun destroySlot(slot: Slot) {
        if (slot.attached) runCatching { windowManager.removeViewImmediate(slot.webView) }
        runCatching { slot.webView.destroy() }
    }

    private fun load(view: WebView, source: String) {
        val s = source.trim()
        if (s.startsWith("http://") || s.startsWith("https://")) {
            view.loadUrl(s)
        } else {
            view.loadDataWithBaseURL("https://tgk.local/", s, "text/html", "utf-8", null)
        }
    }

    private fun snapshot(id: String, slot: Slot) {
        val bmp = runCatching {
            Bitmap.createBitmap(slot.w, slot.h, Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                // The view is laid out in device pixels; the snapshot is in CSS pixels.
                canvas.scale(1f / density, 1f / density)
                slot.webView.draw(canvas)
            }
        }.getOrNull() ?: return
        slot.seq += 1
        val seq = slot.seq
        io.execute {
            runCatching {
                val dir = File(context.filesDir, "overlays/web").apply { mkdirs() }
                val file = File(dir, "web_${id}_$seq.png")
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                if (!running) {
                    file.delete()
                    return@runCatching
                }
                _snapshots.value = _snapshots.value + (id to file.absolutePath)
                main.post {
                    slot.lastFile?.takeIf { it != file }?.let { old ->
                        // Keep it a moment longer: the GL thread may still be decoding the previous snapshot.
                        io.execute { Thread.sleep(1500); old.delete() }
                    }
                    slot.lastFile = file
                }
            }
        }
    }

    private companion object {
        const val RENDER_WIDTH = 640
        const val SNAPSHOT_PERIOD_MS = 1000L
    }
}
