package com.kreader.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.kreader.epub.EpubDocument
import com.kreader.epub.EpubPagination

/**
 * Draws one EPUB page: the slice of the chapter's [android.text.StaticLayout] that fits the
 * page. Using the very same layout for pagination and drawing guarantees that what was measured
 * is exactly what is shown (no overflow, no clipped lines).
 *
 * The text has its own graphics layer, so the annotations underneath can change every frame
 * during a marker stroke without the text being redrawn.
 */
@Composable
fun EpubPageView(
    vm: ReaderViewModel,
    document: EpubDocument,
    pagination: EpubPagination,
    page: Int,
    isCurrent: Boolean,
    annotations: PageAnnotations,
    marker: MarkerController,
    ink: Color,
    inverted: Boolean,
    marginLeftPx: Float,
    marginTopPx: Float,
) {
    val p = pagination.pages.getOrNull(page) ?: return
    val layout = pagination.layouts[p.chapter]
    val description = remember(pagination, page) { document.pageText(pagination, page) }
    val inkArgb = ink.toArgb()
    document.images.setInverted(inverted)

    val transform = remember(marginLeftPx, marginTopPx) { PageTransform(1f, marginLeftPx, marginTopPx) }
    if (isCurrent) {
        SideEffect {
            marker.currentTransform = { transform }
            marker.currentAnnotations = annotations
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnnotationLayer(
            annotations = annotations,
            controller = marker,
            page = page,
            transform = { transform },
            liveBoxes = {
                val s = marker.selection
                val model = if (s != null) vm.pageModel(page) else null
                if (s != null && model != null && model.scope == s.scope) model.boxes(s.start, s.end) else emptyList()
            },
        )
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .semantics { contentDescription = description },
        ) {
            val top = layout.getLineTop(p.firstLine).toFloat()
            val bottom = layout.getLineBottom(p.lastLine).toFloat()
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                layout.paint.color = inkArgb
                nc.save()
                nc.translate(marginLeftPx, marginTopPx)
                // The chapter's last line gets no extra spacing below it; let a trailing image use the page.
                val isChapterEnd = p.lastLine == layout.lineCount - 1
                val clipH = if (isChapterEnd) maxOf(bottom - top, pagination.spec.pageHeight.toFloat()) else bottom - top
                nc.clipRect(0f, 0f, pagination.spec.pageWidth.toFloat(), clipH)
                nc.translate(0f, -top)
                layout.draw(nc)
                nc.restore()
            }
        }
    }
}
