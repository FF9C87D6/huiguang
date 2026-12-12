package com.huiguang.mindmap.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.util.AppPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * U3 (N3): the app backdrop — 默认（网格光斑）/ 纯色 / 图片 + 模糊 + 暗化.
 *
 * 1.3.125: it covers **every route**, exactly like the mesh (the editor paints its own
 * opaque background on top, so the canvas itself never shows it).
 *
 * It is drawn **inside the shell's `glassPageSource`**, on top of [MeshBackground], so
 * every floating surface samples the custom backdrop instead of the mesh (that is what
 * the plan meant by "换图会改所有悬浮件观感").
 *
 * The image is decoded with Compose's own decoder from platform bytes — `:ui` never
 * touches `android.*` — and reloaded whenever [AppearancePrefs.homeBackgroundVersion]
 * changes (image replaced or removed). While the bytes are still loading, 图片 falls
 * back to the solid colour so a page never flashes the mesh through.
 *
 * 1.3.127: two independent knobs — [AppearancePrefs.homeBackgroundBlur] (wallpaper blur,
 * 0–40 dp) and [AppearancePrefs.homeBackgroundDim] (black veil, 0–70 %).
 */
@Composable
fun HomeBackgroundLayer(modifier: Modifier = Modifier) {
    val kind = AppearancePrefs.homeBackgroundKind()
    if (kind == HomeBackground.DEFAULT) return
    val version = AppearancePrefs.homeBackgroundVersion
    val dim = AppearancePrefs.homeBackgroundDim
    val blur = AppearancePrefs.homeBackgroundBlur
    val color = AppearancePrefs.homeBackgroundColor
    var image by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(kind, version) {
        if (kind != HomeBackground.IMAGE) {
            image = null
            return@LaunchedEffect
        }
        image = withContext(Dispatchers.IO) {
            AppPlatform.current.loadHomeBackground()
                ?.let { bytes -> runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val bitmap = image
        if (kind == HomeBackground.IMAGE && bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // 1.3.127: wallpaper blur, user-controlled (0 = sharp). The dim veil
                // below stays unblurred, so raising both still keeps the page readable.
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (blur > 0) {
                            Modifier.blur(blur.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                        } else {
                            Modifier
                        },
                    ),
            )
        } else {
            // Stored as 0xRRGGBB: force opaque, otherwise `Color(int)` treats the value
            // as ARGB with alpha 0 and the layer would be invisible (1.3.122 bug).
            val fill = Color(0xFF000000.toInt() or (color and 0xFFFFFF))
            Box(Modifier.fillMaxSize().background(fill))
        }
        if (dim > 0) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim / 100f)))
        }
    }
}
