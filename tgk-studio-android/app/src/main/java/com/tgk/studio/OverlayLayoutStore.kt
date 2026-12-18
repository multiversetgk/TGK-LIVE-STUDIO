package com.tgk.studio

import android.content.Context
import com.tgk.studio.domain.creator.AnimatedTextStyle
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.OverlayLayouts
import com.tgk.studio.domain.studio.OverlayMediaType
import com.tgk.studio.domain.studio.OverlayTransitionType
import com.tgk.studio.domain.studio.StudioOverlayService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps the 16:9 and 9:16 overlay layouts between app launches, so layers do not have to be set up again every time.
 * Stored as one small JSON file in the app's private storage (no keys or tokens are ever part of an overlay). Saves are debounced.
 */
@Singleton
class OverlayLayoutStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val overlayService: StudioOverlayService,
) {
    private val file: File get() = File(context.filesDir, FILE_NAME)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Loads the saved layouts (if any), then saves every later change. Call once from Application.onCreate. */
    @OptIn(FlowPreview::class)
    fun start() {
        runCatching {
            val saved = load()
            if (saved != null) overlayService.restore(saved.landscape, saved.portrait)
        }
        scope.launch {
            overlayService.layouts.debounce(SAVE_DELAY_MS).collect { layouts -> runCatching { save(layouts) } }
        }
    }

    private fun load(): OverlayLayouts? {
        val f = file
        if (!f.exists()) return null
        val root = JSONObject(f.readText())
        return OverlayLayouts(
            landscape = readList(root.optJSONArray("landscape")),
            portrait = readList(root.optJSONArray("portrait")),
        )
    }

    private fun save(layouts: OverlayLayouts) {
        val root = JSONObject()
            .put("version", 1)
            .put("landscape", writeList(layouts.landscape))
            .put("portrait", writeList(layouts.portrait))
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(root.toString())
            tmp.delete()
        }
    }

    private fun writeList(list: List<OverlayLayerModel>): JSONArray = JSONArray().also { arr ->
        list.forEach { l ->
            arr.put(
                JSONObject()
                    .put("id", l.id)
                    .put("title", l.title)
                    .put("mediaType", l.mediaType.name)
                    .put("textContent", l.textContent)
                    .put("subtext", l.subtext)
                    .put("assetUri", l.assetUri ?: JSONObject.NULL)
                    .put("x", l.positionXPercent.toDouble())
                    .put("y", l.positionYPercent.toDouble())
                    .put("opacity", l.opacity.toDouble())
                    .put("scale", l.scale.toDouble())
                    .put("rotation", l.rotationDegrees.toDouble())
                    .put("transition", l.transition.name)
                    .put("visible", l.visible)
                    .put("w", l.widthPercent.toDouble())
                    .put("h", l.heightPercent.toDouble())
                    .put("webSource", l.webSource)
                    .put("locked", l.locked)
                    .put("textStyle", l.textStyle?.name ?: JSONObject.NULL),
            )
        }
    }

    private fun readList(arr: JSONArray?): List<OverlayLayerModel> {
        if (arr == null) return emptyList()
        val out = ArrayList<OverlayLayerModel>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = runCatching { OverlayMediaType.valueOf(o.getString("mediaType")) }.getOrNull() ?: continue
            val asset = if (o.isNull("assetUri")) null else o.optString("assetUri").ifBlank { null }
            // A picture whose file is gone would only draw nothing; drop the layer instead of keeping a ghost.
            if (asset != null && asset.startsWith("/") && !File(asset).exists()) continue
            out += OverlayLayerModel(
                id = o.getString("id"),
                title = o.optString("title"),
                mediaType = type,
                textContent = o.optString("textContent"),
                subtext = o.optString("subtext"),
                assetUri = asset,
                positionXPercent = o.optDouble("x", 8.0).toFloat(),
                positionYPercent = o.optDouble("y", 8.0).toFloat(),
                opacity = o.optDouble("opacity", 1.0).toFloat(),
                scale = o.optDouble("scale", 1.0).toFloat(),
                rotationDegrees = o.optDouble("rotation", 0.0).toFloat(),
                transition = runCatching { OverlayTransitionType.valueOf(o.getString("transition")) }
                    .getOrDefault(OverlayTransitionType.FADE),
                visible = o.optBoolean("visible", true),
                widthPercent = o.optDouble("w", 28.0).toFloat(),
                heightPercent = o.optDouble("h", 16.0).toFloat(),
                webSource = o.optString("webSource"),
                locked = o.optBoolean("locked", false),
                textStyle = if (o.isNull("textStyle")) null
                else runCatching { AnimatedTextStyle.valueOf(o.getString("textStyle")) }.getOrNull(),
            )
        }
        return out
    }

    private companion object {
        const val FILE_NAME = "overlay_layouts.json"
        const val SAVE_DELAY_MS = 600L
    }
}
