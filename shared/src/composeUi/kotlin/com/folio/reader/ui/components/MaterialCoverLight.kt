package com.folio.reader.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private val materialBitmapLights = LinkedHashMap<String, CoverLight>(128, .75f, true)

/** Uses the already decoded manga image. Never initiates a network request or a second decode. */
@Composable
internal fun rememberMaterialCoverLight(key: String, bitmap: ImageBitmap?): CoverLight? {
    if (bitmap == null) return null
    val cacheKey = "$key:${bitmap.hashCode()}"
    var light by remember(cacheKey) { mutableStateOf(synchronized(materialBitmapLights) { materialBitmapLights[cacheKey] }) }
    LaunchedEffect(cacheKey) {
        if (light != null) return@LaunchedEffect
        val sampled = coverSampleGate.withPermit { withContext(Dispatchers.Default) { sampleLightFromBitmap(bitmap) } }
        if (sampled != null) synchronized(materialBitmapLights) {
            materialBitmapLights[cacheKey] = sampled
            while (materialBitmapLights.size > 128) materialBitmapLights.remove(materialBitmapLights.keys.first())
        }
        light = sampled
    }
    return light
}
