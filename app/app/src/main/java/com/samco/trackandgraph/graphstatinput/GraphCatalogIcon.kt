package com.samco.trackandgraph.graphstatinput

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.samco.trackandgraph.R
import com.samco.trackandgraph.graphstatinput.catalog.CatalogGraphIcon
import com.samco.trackandgraph.data.lua.dto.LuaValueAccessor
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.lua.ui.LuaCanvas
import com.samco.trackandgraph.ui.ui.largeIconSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Canvas instructions are generated after measurement, not on scrolling or recomposition. */
@Composable
internal fun GraphCatalogIcon(
    icon: CatalogGraphIcon?,
    modifier: Modifier,
    callCanvas: suspend (LuaValueHandle, LuaValueAccessor) -> LuaValueHandle,
) {
    var failed by remember(icon) { mutableStateOf(false) }
    if (icon == null || failed) {
        Icon(painterResource(R.drawable.chart_data), contentDescription = null, modifier = modifier)
        return
    }
    when (icon) {
        is CatalogGraphIcon.Canvas -> {
            LuaCanvas(
                draw = icon.draw,
                call = callCanvas,
                modifier = modifier.clipToBounds(),
                onError = {
                    Timber.w(it, "Could not draw graph icon")
                    failed = true
                },
            )
        }
        is CatalogGraphIcon.Image -> {
            val targetSize = with(LocalDensity.current) { largeIconSize.roundToPx() }.coerceAtLeast(1)
            val bitmap by produceState<ImageBitmap?>(null, icon, targetSize) {
                value = withContext(Dispatchers.IO) { decodeGraphIcon(icon.bytes, targetSize) }
            }
            val image = bitmap
            if (image != null) Image(image, contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
            else Icon(painterResource(R.drawable.chart_data), contentDescription = null, modifier = modifier)
        }
    }
}

private fun decodeGraphIcon(bytes: ByteArray, targetSize: Int): ImageBitmap? = try {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth > 0 && options.outHeight > 0) {
        options.inSampleSize = 1
        // Decode near the display size rather than allocating a full-resolution texture for a tile.
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > targetSize * 2) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    } else null
} catch (e: Exception) {
    Timber.w(e, "Could not decode graph icon")
    null
}
