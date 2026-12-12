package com.kreader.reader

import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import com.kreader.render.RenderedPage
import kotlinx.coroutines.delay
import kotlin.math.max

/**
 * One PDF page, rendered in grayscale and fitted into [viewport].
 *
 * The page bitmap is an ALPHA_8 "ink" mask drawn tinted with [ink] over [paper]; that's what
 * makes the content strictly black/white/gray and lets dark mode invert it at no cost.
 *
 * The current page supports pinch-to-zoom (1×–4×) and panning; once the gesture settles, the
 * visible region is re-rendered at full resolution so text stays sharp.
 */
@Composable
fun PdfPageView(
    vm: ReaderViewModel,
    page: Int,
    isCurrent: Boolean,
    viewport: IntSize,
    crop: Boolean,
    highContrast: Boolean,
    ink: Color,
    paper: Color,
    pageLabel: String,
    annotations: PageAnnotations,
    marker: MarkerController,
    onZoomChanged: (Boolean) -> Unit,
) {
    if (viewport.width <= 0 || viewport.height <= 0) return
    val key = vm.pdfKey(page, viewport.width, viewport.height, crop, highContrast)
    var rendered by remember(key) { mutableStateOf(vm.cachedPdfPage(key)) }
    LaunchedEffect(key) {
        if (rendered == null) rendered = vm.renderPdfPage(key)
    }
    LaunchedEffect(key, isCurrent) {
        if (isCurrent) vm.preloadAround(page, viewport.width, viewport.height, crop, highContrast)
    }

    // Zoom state (only meaningful for the current page).
    var scale by remember(key) { mutableFloatStateOf(1f) }
    var tx by remember(key) { mutableFloatStateOf(0f) }
    var ty by remember(key) { mutableFloatStateOf(0f) }
    var hiRes by remember(key) { mutableStateOf<HiRes?>(null) }

    LaunchedEffect(isCurrent) {
        if (!isCurrent && scale != 1f) {
            scale = 1f; tx = 0f; ty = 0f; hiRes = null
        }
    }
    LaunchedEffect(scale > 1.01f) { onZoomChanged(scale > 1.01f) }

    val r = rendered
    val image: ImageBitmap? = remember(r) { r?.bitmap?.asImageBitmap() }
    val tint = remember(ink) { ColorFilter.tint(ink) }

    // PDF points to screen pixels, taking the crop, the fit and the zoom into account.
    val transform: () -> PageTransform = {
        val g = r?.geometry
        if (g == null) {
            PageTransform(1f, 0f, 0f)
        } else {
            val cx = viewport.width / 2f
            val cy = viewport.height / 2f
            val ox = ((viewport.width - g.width) / 2f).toInt()
            val oy = ((viewport.height - g.height) / 2f).toInt()
            PageTransform(
                scale = g.scale * scale,
                dx = (ox - g.clip.left * g.scale - cx) * scale + cx + tx,
                dy = (oy - g.clip.top * g.scale - cy) * scale + cy + ty,
            )
        }
    }
    if (isCurrent) {
        SideEffect {
            marker.currentTransform = transform
            marker.currentAnnotations = annotations
        }
    }

    // Re-render the visible region at native resolution after zoom/pan settles.
    LaunchedEffect(r, scale, tx, ty, highContrast) {
        if (r == null || scale <= 1.01f) {
            hiRes = null
            return@LaunchedEffect
        }
        delay(180)
        val g = r.geometry
        val cx = viewport.width / 2f
        val cy = viewport.height / 2f
        val ox = (viewport.width - g.width) / 2f
        val oy = (viewport.height - g.height) / 2f
        val m = Matrix().apply {
            postTranslate(-g.clip.left, -g.clip.top)
            postScale(g.scale * scale, g.scale * scale)
            postTranslate((ox - cx) * scale + cx + tx, (oy - cy) * scale + cy + ty)
        }
        val bmp = vm.renderPdfRegion(page, viewport.width, viewport.height, m, highContrast)
        if (bmp != null) hiRes = HiRes(bmp.asImageBitmap(), scale, tx, ty)
    }

    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = pageLabel }
            .then(
                if (isCurrent && r != null) {
                    Modifier.pointerInput(r) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = event.changes.count { it.pressed }
                                // During a marker stroke the finger is drawing, not moving the page.
                                if (!marker.tracking && (pressed >= 2 || scale > 1.01f)) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    val c = Offset(size.width / 2f, size.height / 2f)
                                    val ratio = newScale / scale
                                    var nx = (centroid.x - c.x) * (1 - ratio) + tx * ratio + pan.x
                                    var ny = (centroid.y - c.y) * (1 - ratio) + ty * ratio + pan.y
                                    val maxX = max(0f, (r.geometry.width * newScale - size.width) / 2f)
                                    val maxY = max(0f, (r.geometry.height * newScale - size.height) / 2f)
                                    nx = nx.coerceIn(-maxX, maxX)
                                    ny = ny.coerceIn(-maxY, maxY)
                                    scale = newScale
                                    if (newScale <= 1.01f) { nx = 0f; ny = 0f }
                                    tx = nx
                                    ty = ny
                                    if (pressed >= 2 || zoom != 1f || pan != Offset.Zero) {
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (image != null && r != null) {
            val g = r.geometry
            // The page is a transparent "ink" mask, so what's painted below shows through the paper.
            AnnotationLayer(
                annotations = annotations,
                controller = marker,
                page = page,
                transform = transform,
                liveBoxes = {
                    val s = marker.selection
                    val model = if (s != null) vm.pageModel(page) else null
                    if (s != null && model != null && model.scope == s.scope) model.boxes(s.start, s.end) else emptyList()
                },
            )
            val hi = hiRes
            if (hi != null && hi.scale == scale && hi.tx == tx && hi.ty == ty) {
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(hi.image, colorFilter = tint)
                }
            } else {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = tx
                            translationY = ty
                        },
                ) {
                    val ox = ((size.width - g.width) / 2f).toInt()
                    val oy = ((size.height - g.height) / 2f).toInt()
                    drawImage(
                        image = image,
                        dstOffset = IntOffset(ox, oy),
                        dstSize = IntSize(g.width, g.height),
                        colorFilter = tint,
                    )
                }
            }
        } else {
            // Still rendering: keep the screen calm (just paper) with a tiny label.
            Text(
                text = "${page + 1}",
                color = ink.copy(alpha = 0.25f),
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (isCurrent && scale > 1.01f) {
            SmallFloatingActionButton(
                onClick = { scale = 1f; tx = 0f; ty = 0f; hiRes = null },
                shape = CircleShape,
                containerColor = paper,
                contentColor = ink,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
            ) {
                Icon(Icons.Filled.ZoomOutMap, contentDescription = "Ajustar página à tela")
            }
        }
    }
}

private class HiRes(val image: ImageBitmap, val scale: Float, val tx: Float, val ty: Float)

